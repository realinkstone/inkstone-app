// The Mac video engine for Inkstone: AVPlayer behind a small C interface the desktop app loads with JNA.
// Frames come out as BGRA pixels the app draws itself, so the player sits inside the Compose window like any other picture.

import AppKit
import AVFoundation
import AVKit
import CoreVideo
import Foundation
import QuartzCore

final class InkPlayer {
    let player: AVPlayer = {
        let p = AVPlayer()
        // AirPlay sends the stream itself to the other screen; the frames here stop while it plays there.
        p.allowsExternalPlayback = true
        return p
    }()
    var output: AVPlayerItemVideoOutput?
    var item: AVPlayerItem?
    var lastError: String?
    var ended = false
    var endObserver: NSObjectProtocol?
    var latest: CVPixelBuffer?

    func load(url: URL, headers: [String: String], start: Double) {
        stop()
        // The headers key is the documented-in-practice way to send Referer, Origin and cookies with every request of the asset.
        let options: [String: Any] = headers.isEmpty ? [:] : ["AVURLAssetHTTPHeaderFieldsKey": headers]
        let asset = AVURLAsset(url: url, options: options)
        let item = AVPlayerItem(asset: asset)
        let output = AVPlayerItemVideoOutput(pixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
        ])
        item.add(output)
        self.item = item
        self.output = output
        ended = false
        lastError = nil
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: nil
        ) { [weak self] _ in self?.ended = true }
        player.replaceCurrentItem(with: item)
        if start > 0 { player.seek(to: CMTime(seconds: start, preferredTimescale: 600)) }
        player.play()
    }

    func stop() {
        player.pause()
        if let observer = endObserver { NotificationCenter.default.removeObserver(observer) }
        endObserver = nil
        player.replaceCurrentItem(with: nil)
        item = nil
        output = nil
        latest = nil
    }

    func group(_ kind: Int32) -> AVMediaSelectionGroup? {
        let characteristic: AVMediaCharacteristic = kind == 0 ? .audible : .legible
        return item?.asset.mediaSelectionGroup(forMediaCharacteristic: characteristic)
    }
}

private var players: [Int64: InkPlayer] = [:]
private var nextHandle: Int64 = 1
private let lock = NSLock()

private func find(_ handle: Int64) -> InkPlayer? {
    lock.lock()
    defer { lock.unlock() }
    return players[handle]
}

/// The text the app frees with ink_av_free.
private func cString(_ text: String) -> UnsafeMutablePointer<CChar> { strdup(text)! }

@_cdecl("ink_av_create")
public func inkAvCreate() -> Int64 {
    lock.lock()
    defer { lock.unlock() }
    let handle = nextHandle
    nextHandle += 1
    players[handle] = InkPlayer()
    return handle
}

@_cdecl("ink_av_destroy")
public func inkAvDestroy(_ handle: Int64) {
    lock.lock()
    let player = players.removeValue(forKey: handle)
    lock.unlock()
    player?.stop()
}

/// Headers come as lines of "Name: value".
@_cdecl("ink_av_load")
public func inkAvLoad(_ handle: Int64, _ url: UnsafePointer<CChar>, _ headers: UnsafePointer<CChar>, _ start: Double) {
    guard let player = find(handle), let address = URL(string: String(cString: url)) else { return }
    var fields: [String: String] = [:]
    for line in String(cString: headers).split(separator: "\n") {
        guard let colon = line.firstIndex(of: ":") else { continue }
        let name = line[..<colon].trimmingCharacters(in: .whitespaces)
        let value = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
        if !name.isEmpty { fields[name] = value }
    }
    player.load(url: address, headers: fields, start: start)
}

@_cdecl("ink_av_play")
public func inkAvPlay(_ handle: Int64, _ rate: Float) {
    guard let player = find(handle) else { return }
    if player.ended { player.player.seek(to: .zero); player.ended = false }
    player.player.rate = rate
}

@_cdecl("ink_av_pause")
public func inkAvPause(_ handle: Int64) { find(handle)?.player.pause() }

@_cdecl("ink_av_seek")
public func inkAvSeek(_ handle: Int64, _ seconds: Double) {
    guard let player = find(handle) else { return }
    player.ended = false
    player.player.seek(to: CMTime(seconds: max(0, seconds), preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
}

@_cdecl("ink_av_set_rate")
public func inkAvSetRate(_ handle: Int64, _ rate: Float) {
    guard let player = find(handle) else { return }
    player.player.defaultRate = rate
    if player.player.rate != 0 { player.player.rate = rate }
}

/// Fills out with: position, duration, buffered end (seconds), playing, buffering, ended, failed (1 or 0).
@_cdecl("ink_av_state")
public func inkAvState(_ handle: Int64, _ out: UnsafeMutablePointer<Double>) {
    guard let player = find(handle) else { return }
    let av = player.player
    let item = player.item
    let duration = item?.duration.seconds ?? 0
    let buffered = item?.loadedTimeRanges.map { $0.timeRangeValue.end.seconds }.max() ?? 0
    var failed = false
    if let error = item?.error ?? av.error {
        failed = true
        player.lastError = error.localizedDescription
    }
    out[0] = av.currentTime().seconds.isFinite ? av.currentTime().seconds : 0
    out[1] = duration.isFinite ? duration : 0
    out[2] = buffered.isFinite ? buffered : 0
    out[3] = av.timeControlStatus == .playing ? 1 : 0
    out[4] = av.timeControlStatus == .waitingToPlayAtSpecifiedRate || (item?.status == .unknown && !failed) ? 1 : 0
    out[5] = player.ended ? 1 : 0
    out[6] = failed ? 1 : 0
    out[7] = av.isExternalPlaybackActive ? 1 : 0
    out[8] = Double(av.volume)
}

@_cdecl("ink_av_set_volume")
public func inkAvSetVolume(_ handle: Int64, _ volume: Float) {
    find(handle)?.player.volume = max(0, min(1, volume))
}

// The system's AirPlay list lives in AVRoutePickerView, which only opens from a click on itself. A tiny see-through panel holds one
// where the pointer is, and its button is clicked for the viewer, so the list opens next to the button they pressed.
private var pickerPanel: NSPanel?

@_cdecl("ink_av_pick_route")
public func inkAvPickRoute(_ handle: Int64) {
    guard let player = find(handle) else { return }
    DispatchQueue.main.async {
        let at = NSEvent.mouseLocation
        let frame = NSRect(x: at.x - 12, y: at.y - 12, width: 24, height: 24)
        let panel = pickerPanel ?? NSPanel(contentRect: frame, styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: false)
        panel.setFrame(frame, display: false)
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.level = .popUpMenu
        panel.hasShadow = false
        let picker = AVRoutePickerView(frame: NSRect(x: 0, y: 0, width: 24, height: 24))
        picker.player = player.player
        picker.alphaValue = 0.01
        panel.contentView = picker
        panel.orderFrontRegardless()
        pickerPanel = panel
        func button(in view: NSView) -> NSButton? {
            if let b = view as? NSButton { return b }
            for sub in view.subviews { if let b = button(in: sub) { return b } }
            return nil
        }
        button(in: picker)?.performClick(nil)
    }
}

@_cdecl("ink_av_error")
public func inkAvError(_ handle: Int64) -> UnsafeMutablePointer<CChar>? {
    guard let text = find(handle)?.lastError else { return nil }
    return cString(text)
}

@_cdecl("ink_av_free")
public func inkAvFree(_ text: UnsafeMutablePointer<CChar>?) { free(text) }

/// Copies the frame due now into buffer as tightly packed BGRA rows when there is a new one. Returns 1 when copied, 0 when the
/// Takes the newest decoded frame, if there is one since the last call, and writes its width and height to out. A frame can be
/// bigger than the presentation size (decoders pad to whole blocks), so the copy is sized from the frame itself.
@_cdecl("ink_av_next")
public func inkAvNext(_ handle: Int64, _ out: UnsafeMutablePointer<Int32>) -> Int32 {
    guard let player = find(handle), let output = player.output else { return 0 }
    let time = output.itemTime(forHostTime: CACurrentMediaTime())
    guard output.hasNewPixelBuffer(forItemTime: time),
          let pixels = output.copyPixelBuffer(forItemTime: time, itemTimeForDisplay: nil) else { return 0 }
    player.latest = pixels
    out[0] = Int32(CVPixelBufferGetWidth(pixels))
    out[1] = Int32(CVPixelBufferGetHeight(pixels))
    return 1
}

/// Copies the frame ink_av_next took into buffer, BGRA rows of width * 4 bytes. Returns 0 when the sizes do not match.
@_cdecl("ink_av_copy")
public func inkAvCopy(_ handle: Int64, _ buffer: UnsafeMutableRawPointer, _ width: Int32, _ height: Int32) -> Int32 {
    guard let player = find(handle), let pixels = player.latest else { return 0 }
    CVPixelBufferLockBaseAddress(pixels, .readOnly)
    defer { CVPixelBufferUnlockBaseAddress(pixels, .readOnly) }
    let w = CVPixelBufferGetWidth(pixels)
    let h = CVPixelBufferGetHeight(pixels)
    guard w == Int(width), h == Int(height), let base = CVPixelBufferGetBaseAddress(pixels) else { return 0 }
    let stride = CVPixelBufferGetBytesPerRow(pixels)
    let row = w * 4
    for y in 0..<h {
        memcpy(buffer.advanced(by: y * row), base.advanced(by: y * stride), row)
    }
    return 1
}

/// The audio (kind 0) or subtitle (kind 1) options as lines of names, the chosen one marked with a leading "*".
@_cdecl("ink_av_tracks")
public func inkAvTracks(_ handle: Int64, _ kind: Int32) -> UnsafeMutablePointer<CChar> {
    guard let player = find(handle), let item = player.item, let group = player.group(kind) else { return cString("") }
    let chosen = item.currentMediaSelection.selectedMediaOption(in: group)
    let lines = group.options.map { option in (option == chosen ? "*" : "") + option.displayName }
    return cString(lines.joined(separator: "\n"))
}

/// Picks option index of the audio (kind 0) or subtitle (kind 1) group; a negative index turns subtitles off.
@_cdecl("ink_av_select")
public func inkAvSelect(_ handle: Int64, _ kind: Int32, _ index: Int32) {
    guard let player = find(handle), let item = player.item, let group = player.group(kind) else { return }
    if index < 0 {
        if group.allowsEmptySelection { item.select(nil, in: group) }
        return
    }
    guard Int(index) < group.options.count else { return }
    item.select(group.options[Int(index)], in: group)
}
