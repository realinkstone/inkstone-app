package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.platform.ReaderDevice

/**
 * How the reader asks the window to look and turn. It is one decision for every platform, so it lives here and each platform has
 * one effect that applies it: Android `ReaderWindowEffect` (insets controller, cutout mode, keep screen on, requested
 * orientation), and on Apple a `ReaderWindowControlling` (`apply(plan:)`): `UIKitWindowController` on iPhone and iPad (status bar,
 * home indicator, idle timer, geometry request) and `MacWindowController` on the Mac (full screen, the assertion that keeps the
 * display awake). A platform that cannot do one part ignores that field.
 */
public data class WindowPlan(
    /** Hide the system bars: sticky immersive on Android, no status bar and no home indicator on Apple. */
    val immersive: Boolean,
    /** Draw the pages into the display cutout. Comics only, and only while [immersive]. */
    val contentInCutout: Boolean,
    /** Hold the screen awake: the setting, or an auto scroll that is running. */
    val keepAwake: Boolean,
    /** The orientation to ask for. Automatic where a lock means nothing (iPad, Mac). */
    val orientation: RotationLock,
) {
    /** The plan of each reader. */
    public companion object {
        /** The plan for [kind] with the settings in force. [sessionRotation] is what Rotate Screen holds, ahead of the setting. */
        public fun of(
            kind: ReaderKind,
            comic: ComicReaderSettings,
            novel: NovelReaderSettings,
            sessionRotation: RotationLock?,
            device: ReaderDevice,
            autoScrolling: Boolean,
        ): WindowPlan {
            val fullScreen: Boolean
            val keepScreenOn: Boolean
            val lock: RotationLock
            when (kind) {
                ReaderKind.Comic -> {
                    fullScreen = comic.fullScreen
                    keepScreenOn = comic.keepScreenOn
                    lock = comic.rotationLock
                }

                ReaderKind.Novel -> {
                    fullScreen = novel.fullScreen
                    keepScreenOn = novel.keepScreenOn
                    lock = novel.rotationLock
                }
            }
            return WindowPlan(
                immersive = fullScreen,
                contentInCutout = kind == ReaderKind.Comic && fullScreen && comic.showContentInCutout,
                keepAwake = keepScreenOn || autoScrolling,
                orientation = if (device.rotationLockIgnored) RotationLock.Automatic else sessionRotation ?: lock,
            )
        }

        /** The plan of the reader on screen, or null before a title has opened and the kind is known. */
        public fun of(
            state: ReaderUiState,
            device: ReaderDevice,
        ): WindowPlan? {
            val kind = state.kind ?: return null
            return of(kind, state.comicSettings, state.novelSettings, state.sessionRotation, device, state.autoScroll.playing)
        }
    }
}
