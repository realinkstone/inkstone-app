package moe.boundless.desktop.update

import app.inkstone.ui.app.update.InstallStart
import app.inkstone.ui.app.update.UpdateAction
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Base64
import java.util.concurrent.TimeUnit

/** Hands a verified installer to the system. On Windows and macOS it starts a helper and closes Inkstone. */
internal interface UpdateHandOff {
    val action: UpdateAction

    fun start(file: Path): InstallStart
}

/**
 * Windows: a hidden PowerShell helper waits for Inkstone to close, installs the MSI quietly (a per user install, so no administrator
 * is asked for; its major upgrade replaces the older install), and opens the installed Inkstone again. The helper is started through WMI, so it
 * is not a child of this process and outlives it.
 */
internal class WindowsHandOff(
    private val exe: Path,
    private val quit: () -> Unit,
    private val pid: Long = ProcessHandle.current().pid(),
    private val systemRoot: String = System.getenv("SystemRoot") ?: "C:\\Windows",
) : UpdateHandOff {
    override val action: UpdateAction = UpdateAction.Restart

    override fun start(file: Path): InstallStart {
        val powershell = WindowsUpdateScript.powershell(systemRoot)
        val helper = WindowsUpdateScript.helper(pid, file, exe, file.resolveSibling("install.log"), systemRoot)
        val launcher = WindowsUpdateScript.launcher(powershell, helper)
        val process =
            ProcessBuilder(powershell, "-NoProfile", "-NonInteractive", "-EncodedCommand", WindowsUpdateScript.encode(launcher))
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start()
        if (!process.waitFor(LAUNCH_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return InstallStart.Failed
        }
        if (process.exitValue() != 0) return InstallStart.Failed
        quit()
        return InstallStart.Started
    }

    private companion object {
        const val LAUNCH_SECONDS = 30L
    }
}

/** The PowerShell of the Windows hand off. Pure text, so it is tested on any system. */
internal object WindowsUpdateScript {
    /** Seconds the helper waits for Inkstone to close before it gives up and installs nothing. */
    const val WAIT_SECONDS = 120

    fun powershell(systemRoot: String): String = "$systemRoot\\System32\\WindowsPowerShell\\v1.0\\powershell.exe"

    /** [text] as a PowerShell string in single quotes. Every kind of single quote PowerShell knows is doubled. */
    fun quote(text: String): String {
        val out = StringBuilder("'")
        for (ch in text) {
            out.append(ch)
            if (ch in SINGLE_QUOTES) out.append(ch)
        }
        return out.append('\'').toString()
    }

    /** What `-EncodedCommand` takes: the script in UTF-16LE, in base64. */
    fun encode(script: String): String = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))

    /**
     * The helper: waits for [pid] to end, installs [msi] quietly with a log at [log], then opens the installed Inkstone. No install
     * folder is passed: the MSI's own (Programs\Inkstone under the user's local app data) applies, and its major upgrade removes
     * only the files the older install put there, never the library beside them. The new app is looked for where the uninstall entry
     * says, then in Programs\Inkstone, then at the old [exe].
     */
    fun helper(
        pid: Long,
        msi: Path,
        exe: Path,
        log: Path,
        systemRoot: String,
    ): String =
        """
        |${'$'}ErrorActionPreference = 'SilentlyContinue'
        |${'$'}appPid = $pid
        |${'$'}msi = ${quote(msi.toString())}
        |${'$'}oldExe = ${quote(exe.toString())}
        |${'$'}log = ${quote(log.toString())}
        |${'$'}msiexec = ${quote("$systemRoot\\System32\\msiexec.exe")}
        |${'$'}tries = 0
        |while (Get-Process -Id ${'$'}appPid -ErrorAction SilentlyContinue) {
        |    ${'$'}tries++
        |    if (${'$'}tries -gt ${WAIT_SECONDS * 2}) { exit 1 }
        |    Start-Sleep -Milliseconds 500
        |}
        |${'$'}arguments = '/i "' + ${'$'}msi + '" /qn /norestart /l*v "' + ${'$'}log + '"'
        |Start-Process -FilePath ${'$'}msiexec -ArgumentList ${'$'}arguments -Wait
        |${'$'}candidates = @()
        |${'$'}entries = Get-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*'
        |foreach (${'$'}entry in ${'$'}entries) {
        |    if (${'$'}entry.DisplayName -eq 'Inkstone' -and ${'$'}entry.InstallLocation) {
        |        ${'$'}candidates += (Join-Path ${'$'}entry.InstallLocation 'Inkstone.exe')
        |    }
        |}
        |${'$'}candidates += (Join-Path ${'$'}env:LOCALAPPDATA 'Programs\Inkstone\Inkstone.exe')
        |${'$'}candidates += ${'$'}oldExe
        |foreach (${'$'}candidate in ${'$'}candidates) {
        |    if (Test-Path -LiteralPath ${'$'}candidate -PathType Leaf) {
        |        Start-Process -FilePath ${'$'}candidate
        |        exit 0
        |    }
        |}
        |exit 1
        |
        """.trimMargin()

    /**
     * The launcher: starts [helper] hidden through WMI, so the helper is not a child of Inkstone, and falls back to Start-Process
     * when WMI is not available. It exits 0 once the helper runs.
     */
    fun launcher(
        powershell: String,
        helper: String,
    ): String {
        val arguments = "-NoProfile -NonInteractive -WindowStyle Hidden -EncodedCommand ${encode(helper)}"
        return """
            |${'$'}ErrorActionPreference = 'Stop'
            |${'$'}ps = ${quote(powershell)}
            |${'$'}arguments = ${quote(arguments)}
            |try {
            |    ${'$'}startup = New-CimInstance -ClassName Win32_ProcessStartup -ClientOnly -Property @{ ShowWindow = [uint16]0 }
            |    ${'$'}made = Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{
            |        CommandLine = '"' + ${'$'}ps + '" ' + ${'$'}arguments
            |        ProcessStartupInformation = ${'$'}startup
            |    }
            |    if (${'$'}made.ReturnValue -ne 0) { throw "Win32_Process.Create returned ${'$'}(${'$'}made.ReturnValue)" }
            |} catch {
            |    Start-Process -FilePath ${'$'}ps -ArgumentList ${'$'}arguments -WindowStyle Hidden
            |}
            |exit 0
            |
            """.trimMargin()
    }

    private val SINGLE_QUOTES = setOf('\'', '\u2018', '\u2019', '\u201A', '\u201B')
}

/**
 * macOS: a detached shell script waits for Inkstone to quit, mounts the disk image, checks that the new app is signed by the same
 * team with the same id, puts it in place of [bundle] and opens it. Where the app's folder is not writable, the disk image opens
 * instead, for the person to drag the new app over.
 */
internal class MacHandOff(
    private val bundle: Path,
    private val quit: () -> Unit,
    private val pid: Long = ProcessHandle.current().pid(),
) : UpdateHandOff {
    override val action: UpdateAction = if (canReplace(bundle)) UpdateAction.Restart else UpdateAction.OpenDiskImage

    override fun start(file: Path): InstallStart {
        if (action == UpdateAction.OpenDiskImage || !canReplace(bundle)) {
            ProcessBuilder("/usr/bin/open", file.toString()).start()
            return InstallStart.Started
        }
        val script = file.resolveSibling("swap.sh")
        Files.writeString(script, MacUpdateScript.SCRIPT)
        ProcessBuilder("/bin/sh", script.toString(), pid.toString(), file.toString(), bundle.toString())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(file.resolveSibling("swap.log").toFile()))
            .start()
        quit()
        return InstallStart.Started
    }

    companion object {
        /** Whether the app at [bundle] can be swapped for a new one: it and its folder are writable by this user. */
        fun canReplace(bundle: Path): Boolean {
            val parent = bundle.parent ?: return false
            return Files.isDirectory(bundle) && Files.isWritable(bundle) && Files.isWritable(parent)
        }
    }
}

/** The script of the macOS swap. */
internal object MacUpdateScript {
    /** usage: swap.sh PID DMG APP. The paths are arguments, so none needs quoting in the text. */
    val SCRIPT: String =
        """
        |#!/bin/sh
        |# Puts the new Inkstone from DMG in place of APP once process PID has quit, then opens it.
        |PID="${'$'}1"; DMG="${'$'}2"; APP="${'$'}3"
        |DIR=${'$'}(dirname "${'$'}APP")
        |STAGE="${'$'}DIR/.Inkstone-update.app"
        |BACK="${'$'}DIR/.Inkstone-previous.app"
        |MNT=""
        |n=0
        |while kill -0 "${'$'}PID" 2>/dev/null; do
        |  n=${'$'}((n + 1)); [ "${'$'}n" -gt 240 ] && exit 1
        |  sleep 0.5
        |done
        |detach() {
        |  [ -n "${'$'}MNT" ] || return 0
        |  /usr/bin/hdiutil detach "${'$'}MNT" -quiet -force 2>/dev/null
        |  rmdir "${'$'}MNT" 2>/dev/null
        |  MNT=""
        |}
        |give_up() { echo "update stopped: ${'$'}1"; detach; rm -rf "${'$'}STAGE"; /usr/bin/open "${'$'}APP"; exit 1; }
        |MNT=${'$'}(mktemp -d "${'$'}{TMPDIR:-/tmp}/inkstone-update.XXXXXX") || give_up "no mount point"
        |if ! /usr/bin/hdiutil attach -nobrowse -readonly -noautoopen -mountpoint "${'$'}MNT" "${'$'}DMG" >/dev/null; then
        |  rmdir "${'$'}MNT"; MNT=""; give_up "attach failed"
        |fi
        |SRC=${'$'}(find "${'$'}MNT" -maxdepth 1 -name '*.app' -type d | head -n 1)
        |[ -n "${'$'}SRC" ] || give_up "no app in the disk image"
        |team() { /usr/bin/codesign -dv "${'$'}1" 2>&1 | sed -n 's/^TeamIdentifier=//p'; }
        |ident() { /usr/bin/codesign -dv "${'$'}1" 2>&1 | sed -n 's/^Identifier=//p'; }
        |/usr/bin/codesign --verify --deep --strict "${'$'}SRC" || give_up "the new app's signature does not verify"
        |[ "${'$'}(team "${'$'}SRC")" = "${'$'}(team "${'$'}APP")" ] || give_up "the new app is signed by another team"
        |[ "${'$'}(ident "${'$'}SRC")" = "${'$'}(ident "${'$'}APP")" ] || give_up "the new app has another id"
        |rm -rf "${'$'}STAGE" "${'$'}BACK"
        |/usr/bin/ditto "${'$'}SRC" "${'$'}STAGE" || give_up "copy failed"
        |detach
        |/usr/bin/xattr -dr com.apple.quarantine "${'$'}STAGE" 2>/dev/null
        |if mv "${'$'}APP" "${'$'}BACK"; then
        |  if mv "${'$'}STAGE" "${'$'}APP"; then rm -rf "${'$'}BACK"; else mv "${'$'}BACK" "${'$'}APP"; rm -rf "${'$'}STAGE"; fi
        |else
        |  rm -rf "${'$'}STAGE"
        |fi
        |/usr/bin/open "${'$'}APP"
        |
        """.trimMargin()
}

/** Linux: the .deb opens in the system's installer, which asks for the person's password. Inkstone keeps running. */
internal class LinuxHandOff : UpdateHandOff {
    override val action: UpdateAction = UpdateAction.OpenInstaller

    override fun start(file: Path): InstallStart {
        ProcessBuilder("xdg-open", file.toString())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()
        return InstallStart.Started
    }
}

/** Where this install of Inkstone lives, from the launcher path jpackage passes. Null for a run from the sources. */
internal object InstalledApp {
    fun launcher(properties: java.util.Properties = System.getProperties()): Path? =
        properties
            .getProperty("jpackage.app-path")
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Paths.get(it) }.getOrNull() }
            ?.takeIf { Files.isRegularFile(it) }
}
