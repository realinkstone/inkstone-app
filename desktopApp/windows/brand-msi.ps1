<#
  Puts the Inkstone art into a finished MSI: WiX keeps the pictures of its dialogs in the MSI's Binary table, the dialog picture of the
  first and last page as WixUI_Bmp_Dialog and the strip along the top of the others as WixUI_Bmp_Banner. This replaces those two
  streams with msi-dialog.bmp and msi-banner.bmp (24-bit BMP, 493 by 312 and 493 by 58) and reads them back to check.

  desktopApp/build.gradle.kts runs it after packageMsi and packageReleaseMsi on Windows.
  Usage: brand-msi.ps1 -Msi <file.msi> -Banner <msi-banner.bmp> -Dialog <msi-dialog.bmp>
#>
param(
  [Parameter(Mandatory = $true)][string]$Msi,
  [Parameter(Mandatory = $true)][string]$Banner,
  [Parameter(Mandatory = $true)][string]$Dialog
)
$ErrorActionPreference = 'Stop'

# msi.dll is called directly: the Windows Installer COM object hides the real error code behind a generic exception.
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;

public static class MsiTable {
    [DllImport("msi.dll", CharSet = CharSet.Unicode)] static extern uint MsiOpenDatabase(string path, IntPtr persist, out IntPtr db);
    [DllImport("msi.dll", CharSet = CharSet.Unicode)] static extern uint MsiDatabaseOpenView(IntPtr db, string query, out IntPtr view);
    [DllImport("msi.dll")] static extern uint MsiViewExecute(IntPtr view, IntPtr record);
    [DllImport("msi.dll")] static extern uint MsiViewFetch(IntPtr view, out IntPtr record);
    [DllImport("msi.dll")] static extern uint MsiViewModify(IntPtr view, int mode, IntPtr record);
    [DllImport("msi.dll")] static extern uint MsiViewClose(IntPtr view);
    [DllImport("msi.dll", CharSet = CharSet.Unicode)] static extern uint MsiRecordSetStream(IntPtr record, uint field, string path);
    [DllImport("msi.dll")] static extern uint MsiRecordDataSize(IntPtr record, uint field);
    [DllImport("msi.dll")] static extern uint MsiDatabaseCommit(IntPtr db);
    [DllImport("msi.dll")] static extern uint MsiCloseHandle(IntPtr handle);

    static void Ok(uint code, string what) {
        if (code != 0) throw new Exception(what + " failed with Windows error " + code);
    }

    static IntPtr Open(string msi, bool write) {
        IntPtr db;
        // 1 opens for changes that Commit writes, 0 opens read only.
        Ok(MsiOpenDatabase(msi, new IntPtr(write ? 1 : 0), out db), "opening " + msi);
        return db;
    }

    static IntPtr Row(IntPtr db, string name, out IntPtr view) {
        Ok(MsiDatabaseOpenView(db, "SELECT `Name`, `Data` FROM `Binary` WHERE `Name` = '" + name + "'", out view), "reading " + name);
        Ok(MsiViewExecute(view, IntPtr.Zero), "reading " + name);
        IntPtr record;
        if (MsiViewFetch(view, out record) != 0) throw new Exception(name + " is not in the Binary table");
        return record;
    }

    public static void Replace(string msi, string[] names, string[] files) {
        IntPtr db = Open(msi, true);
        try {
            for (int i = 0; i < names.Length; i++) {
                IntPtr view;
                IntPtr record = Row(db, names[i], out view);
                Ok(MsiRecordSetStream(record, 2, files[i]), "loading " + files[i]);
                // 2 writes the fetched row back.
                Ok(MsiViewModify(view, 2, record), "writing " + names[i]);
                MsiCloseHandle(record);
                MsiViewClose(view);
                MsiCloseHandle(view);
            }
            Ok(MsiDatabaseCommit(db), "saving " + msi);
        } finally {
            MsiCloseHandle(db);
        }
    }

    public static uint Size(string msi, string name) {
        IntPtr db = Open(msi, false);
        try {
            IntPtr view;
            IntPtr record = Row(db, name, out view);
            uint size = MsiRecordDataSize(record, 2);
            MsiCloseHandle(record);
            MsiViewClose(view);
            MsiCloseHandle(view);
            return size;
        } finally {
            MsiCloseHandle(db);
        }
    }
}
'@

$Msi = (Resolve-Path -LiteralPath $Msi).Path
$names = @('WixUI_Bmp_Banner', 'WixUI_Bmp_Dialog')
$files = @((Resolve-Path -LiteralPath $Banner).Path, (Resolve-Path -LiteralPath $Dialog).Path)

# A freshly written MSI can be read only, or briefly held by a virus scan, so clear the flag and try a few times.
Set-ItemProperty -LiteralPath $Msi -Name IsReadOnly -Value $false
for ($try = 1; ; $try++) {
  try {
    [MsiTable]::Replace($Msi, [string[]]$names, [string[]]$files)
    break
  } catch {
    if ($try -ge 5) { throw }
    Write-Host "try $try failed: $($_.Exception.Message)"
    Start-Sleep -Seconds 3
  }
}

# Read them back: each stream must now be as long as its picture.
for ($i = 0; $i -lt $names.Count; $i++) {
  $size = [MsiTable]::Size($Msi, $names[$i])
  $want = (Get-Item -LiteralPath $files[$i]).Length
  if ($size -ne $want) { throw "$($names[$i]) holds $size bytes after the change, expected $want" }
  Write-Host "$($names[$i]) <- $($files[$i]) ($want bytes)"
}
Write-Host "branded $Msi"
