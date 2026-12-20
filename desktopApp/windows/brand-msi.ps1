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

# The Windows Installer object has no type library PowerShell can read, so every call goes through InvokeMember. The comma keeps
# PowerShell from unrolling a returned object that happens to be enumerable.
function Invoke-Com($target, [string]$name, [object[]]$arguments) {
  $result = $target.GetType().InvokeMember($name, [Reflection.BindingFlags]::InvokeMethod, $null, $target, $arguments)
  if ($null -eq $result) { return $null }
  return , $result
}
function Get-ComProperty($target, [string]$name, [object[]]$arguments) {
  $result = $target.GetType().InvokeMember($name, [Reflection.BindingFlags]::GetProperty, $null, $target, $arguments)
  if ($null -eq $result) { return $null }
  return , $result
}

$Msi = (Resolve-Path -LiteralPath $Msi).Path
$pictures = [ordered]@{
  'WixUI_Bmp_Banner' = (Resolve-Path -LiteralPath $Banner).Path
  'WixUI_Bmp_Dialog' = (Resolve-Path -LiteralPath $Dialog).Path
}
$installer = New-Object -ComObject WindowsInstaller.Installer

# 1 opens the database for changes that Commit writes.
$db = Invoke-Com $installer 'OpenDatabase' @($Msi, 1)
foreach ($name in $pictures.Keys) {
  $view = Invoke-Com $db 'OpenView' @("SELECT ``Name``, ``Data`` FROM ``Binary`` WHERE ``Name`` = '$name'")
  [void](Invoke-Com $view 'Execute' @())
  $record = Invoke-Com $view 'Fetch' @()
  if ($null -eq $record) { throw "$name is not in the Binary table of $Msi" }
  [void](Invoke-Com $record 'SetStream' @(2, $pictures[$name]))
  # 2 is msiViewModifyUpdate: write the fetched row back.
  [void](Invoke-Com $view 'Modify' @(2, $record))
  [void](Invoke-Com $view 'Close' @())
}
[void](Invoke-Com $db 'Commit' @())
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($db)
$db = $null
[GC]::Collect()
[GC]::WaitForPendingFinalizers()

# Read them back: each stream must now be as long as its picture.
$check = Invoke-Com $installer 'OpenDatabase' @($Msi, 0)
foreach ($name in $pictures.Keys) {
  $view = Invoke-Com $check 'OpenView' @("SELECT ``Name``, ``Data`` FROM ``Binary`` WHERE ``Name`` = '$name'")
  [void](Invoke-Com $view 'Execute' @())
  $record = Invoke-Com $view 'Fetch' @()
  $size = Get-ComProperty $record 'DataSize' @(2)
  $want = (Get-Item -LiteralPath $pictures[$name]).Length
  [void](Invoke-Com $view 'Close' @())
  if ($size -ne $want) { throw "$name holds $size bytes after the change, expected $want" }
  Write-Host "$name <- $($pictures[$name]) ($want bytes)"
}
[void][Runtime.InteropServices.Marshal]::ReleaseComObject($check)
$check = $null
[GC]::Collect()
[GC]::WaitForPendingFinalizers()
Write-Host "branded $Msi"
