<#
  Builds dist\Boundless-Setup.exe, the small web setup that downloads and installs the real Reader MSI.

  It is C# on .NET Framework 4.8 with WPF, compiled with the Roslyn compiler of the Visual Studio Build Tools (there is no dotnet SDK
  in the loop). The sources are in installer\websetup. The exe is a few hundred KB; dist\ is ignored by git.

  Usage (PowerShell, from anywhere):   .\scripts\build-websetup.ps1 [-Out dist\Boundless-Setup.exe] [-Csc <path to csc.exe>]
#>
param(
  [string]$Out = '',
  [string]$Csc = ''
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
$src = Join-Path $root 'installer\websetup'
$obj = Join-Path $root 'build\websetup'
if (-not $Out) { $Out = Join-Path $root 'dist\Boundless-Setup.exe' }
New-Item -ItemType Directory -Force -Path $obj, (Split-Path -Parent $Out) | Out-Null

# the compiler
if (-not $Csc) {
  $candidates = @(
    "${env:ProgramFiles(x86)}\Microsoft Visual Studio\2022\BuildTools\MSBuild\Current\Bin\Roslyn\csc.exe",
    "${env:ProgramFiles}\Microsoft Visual Studio\2022\Community\MSBuild\Current\Bin\Roslyn\csc.exe",
    "${env:ProgramFiles}\Microsoft Visual Studio\2022\Professional\MSBuild\Current\Bin\Roslyn\csc.exe",
    "${env:ProgramFiles}\Microsoft Visual Studio\2022\Enterprise\MSBuild\Current\Bin\Roslyn\csc.exe",
    "${env:ProgramFiles(x86)}\Microsoft Visual Studio\2019\BuildTools\MSBuild\Current\Bin\Roslyn\csc.exe",
    "${env:ProgramFiles(x86)}\MSBuild\14.0\Bin\csc.exe"
  )
  $Csc = $candidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
}
if (-not $Csc -or -not (Test-Path -LiteralPath $Csc)) { throw 'csc.exe not found. Install the Visual Studio Build Tools (MSBuild workload) or pass -Csc <path>.' }

$fw = Join-Path $env:SystemRoot 'Microsoft.NET\Framework64\v4.0.30319'
$wpf = Join-Path $fw 'WPF'
foreach ($d in $fw, $wpf) { if (-not (Test-Path -LiteralPath $d)) { throw "Missing $d (.NET Framework 4.x runtime)." } }

# the version: 3.4.<build>, the same numbers as the MSI (desktopApp\build.gradle.kts)
$gradle = Get-Content -LiteralPath (Join-Path $root 'desktopApp\build.gradle.kts') -Raw
$appVersion = [regex]::Match($gradle, 'val appVersion = "([^"]+)"').Groups[1].Value
$appBuild = [regex]::Match($gradle, 'val appBuild = (\d+)').Groups[1].Value
if (-not $appVersion -or -not $appBuild) { throw 'appVersion or appBuild not found in desktopApp\build.gradle.kts' }
$parts = $appVersion.Split('.')
$productVersion = "$($parts[0]).$($parts[1]).$appBuild"

$info = @"
using System.Reflection;
using System.Runtime.Versioning;
[assembly: AssemblyTitle("Reader Setup")]
[assembly: AssemblyDescription("Reader web setup: downloads and installs Reader")]
[assembly: AssemblyCompany("Boundless")]
[assembly: AssemblyProduct("Reader")]
[assembly: AssemblyCopyright("Boundless")]
[assembly: AssemblyVersion("$productVersion.0")]
[assembly: AssemblyFileVersion("$productVersion.0")]
[assembly: AssemblyInformationalVersion("$productVersion")]
[assembly: TargetFramework(".NETFramework,Version=v4.7.2", FrameworkDisplayName = ".NET Framework 4.7.2")]
"@
$infoFile = Join-Path $obj 'AssemblyInfo.g.cs'
[IO.File]::WriteAllText($infoFile, $info, (New-Object Text.UTF8Encoding $false))

# a small icon: 256 as PNG (from icon.png) plus the 16 to 64 pixel bitmaps of icon.ico
$icoIn = [IO.File]::ReadAllBytes((Join-Path $root 'desktopApp\src\main\resources\icon.ico'))
$count = [BitConverter]::ToUInt16($icoIn, 4)
$entries = @()
for ($i = 0; $i -lt $count; $i++) {
  $o = 6 + 16 * $i
  $w = $icoIn[$o]
  if ($w -ge 16 -and $w -le 64) {
    $size = [BitConverter]::ToUInt32($icoIn, $o + 8); $off = [BitConverter]::ToUInt32($icoIn, $o + 12)
    $entries += , @{ Dir = $icoIn[$o..($o + 15)]; Data = $icoIn[$off..($off + $size - 1)] }
  }
}
$png = New-Object IO.MemoryStream
$srcImg = [Drawing.Image]::FromFile((Join-Path $root 'desktopApp\src\main\resources\icon.png'))
$bmp = New-Object Drawing.Bitmap 256, 256
$g = [Drawing.Graphics]::FromImage($bmp)
$g.InterpolationMode = 'HighQualityBicubic'; $g.SmoothingMode = 'HighQuality'; $g.PixelOffsetMode = 'HighQuality'
$g.DrawImage($srcImg, 0, 0, 256, 256); $g.Dispose(); $srcImg.Dispose()
$bmp.Save($png, [Drawing.Imaging.ImageFormat]::Png); $bmp.Dispose()
$pngBytes = $png.ToArray()
$all = @(@{ Dir = $null; Data = $pngBytes }) + $entries
$ms = New-Object IO.MemoryStream
$bw = New-Object IO.BinaryWriter $ms
$bw.Write([uint16]0); $bw.Write([uint16]1); $bw.Write([uint16]$all.Count)
$offset = 6 + 16 * $all.Count
foreach ($e in $all) {
  if ($null -eq $e.Dir) { $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([uint16]1); $bw.Write([uint16]32) }
  else { $bw.Write([byte[]]$e.Dir[0..7]) }
  $bw.Write([uint32]$e.Data.Length); $bw.Write([uint32]$offset)
  $offset += $e.Data.Length
}
foreach ($e in $all) { $bw.Write([byte[]]$e.Data) }
$bw.Flush()
$icoFile = Join-Path $obj 'icon.ico'
[IO.File]::WriteAllBytes($icoFile, $ms.ToArray())

# the app typeface (Bricolage Grotesque SemiBold, SIL OFL) as a compressed resource
$ttf = [IO.File]::ReadAllBytes((Join-Path $root 'desktopApp\src\main\resources\fonts\bricolage_grotesque_semibold.ttf'))
$fontFile = Join-Path $obj 'bricolage.ttf.deflate'
$fs = [IO.File]::Create($fontFile)
$ds = New-Object IO.Compression.DeflateStream $fs, ([IO.Compression.CompressionLevel]::Optimal)
$ds.Write($ttf, 0, $ttf.Length); $ds.Close(); $fs.Close()

# the app icon (the gold R) at 128 pixels, shown in the window header
$iconPng = Join-Path $obj 'icon-128.png'
$iconSrc = [Drawing.Image]::FromFile((Join-Path $root 'desktopApp\src\main\resources\icon.png'))
$iconBmp = New-Object Drawing.Bitmap 128, 128
$ig = [Drawing.Graphics]::FromImage($iconBmp)
$ig.InterpolationMode = 'HighQualityBicubic'; $ig.SmoothingMode = 'HighQuality'; $ig.PixelOffsetMode = 'HighQuality'
$ig.DrawImage($iconSrc, 0, 0, 128, 128); $ig.Dispose(); $iconSrc.Dispose()
$iconBmp.Save($iconPng, [Drawing.Imaging.ImageFormat]::Png); $iconBmp.Dispose()

$refs = @('mscorlib', 'System', 'System.Core', 'System.Xml', 'System.Xml.Linq', 'System.Web.Extensions', 'System.Management') |
  ForEach-Object { "/r:$(Join-Path $fw "$_.dll")" }
$refs += @('WindowsBase', 'PresentationCore', 'PresentationFramework') | ForEach-Object { "/r:$(Join-Path $wpf "$_.dll")" }
$refs += "/r:$(Join-Path $fw 'System.Xaml.dll')"

$sources = Get-ChildItem -LiteralPath $src -Filter *.cs | ForEach-Object { $_.FullName }
$cscArgs = @(
  '/nologo', '/noconfig', '/nostdlib+', '/target:winexe', '/platform:anycpu', '/optimize+', '/debug-', '/deterministic', '/filealign:512',
  '/langversion:latest', '/warn:4', '/highentropyva+',
  "/out:$Out", "/win32icon:$icoFile", "/win32manifest:$(Join-Path $src 'app.manifest')",
  "/resource:$fontFile,bricolage.ttf.deflate", "/resource:$iconPng,icon.png"
) + $refs + @($infoFile) + $sources

Write-Host "csc: $Csc"
& $Csc @cscArgs
if ($LASTEXITCODE -ne 0) { throw "csc failed with exit code $LASTEXITCODE" }
$item = Get-Item -LiteralPath $Out
Write-Host ("built {0}  {1:N0} bytes ({2:N0} KB), version {3}" -f $item.FullName, $item.Length, ($item.Length / 1KB), $productVersion)
