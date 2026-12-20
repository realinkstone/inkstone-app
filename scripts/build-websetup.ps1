<#
  Builds dist\Inkstone-Setup.exe, the small setup program that downloads, checks and installs the Inkstone MSI.

  It is C# on .NET Framework 4.8 with WPF, compiled with the Roslyn csc.exe of Visual Studio or its Build Tools (no dotnet SDK in the
  loop). The sources are in installer\websetup. The program carries the Inkstone icon, the window (Window.xaml) and the app's two
  typefaces, Instrument Serif and Inter (SIL Open Font License, licences included), compressed. dist\ is ignored by git.

  Usage (PowerShell, from anywhere):   .\scripts\build-websetup.ps1 [-Out dist\Inkstone-Setup.exe] [-Csc <path to csc.exe>]
  Any compile error stops the script with a non zero exit code.
#>
param(
  [string]$Out = '',
  [string]$Csc = ''
)
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$src = Join-Path $root 'installer\websetup'
$obj = Join-Path $root 'build\websetup'
if (-not $Out) { $Out = Join-Path $root 'dist\Inkstone-Setup.exe' }
$Out = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Out)
New-Item -ItemType Directory -Force -Path $obj, (Split-Path -Parent $Out) | Out-Null

# The compiler: the one given, else the Roslyn csc that vswhere finds, else the usual Visual Studio folders.
if (-not $Csc) {
  $vswhere = Join-Path ${env:ProgramFiles(x86)} 'Microsoft Visual Studio\Installer\vswhere.exe'
  if (Test-Path -LiteralPath $vswhere) {
    $found = & $vswhere -latest -products * -requires Microsoft.Component.MSBuild -find 'MSBuild\**\Bin\Roslyn\csc.exe' | Select-Object -First 1
    if ($found -and (Test-Path -LiteralPath $found)) { $Csc = $found }
  }
}
if (-not $Csc) {
  $candidates = @()
  foreach ($vs in '18', '2022', '2019') {
    foreach ($edition in 'BuildTools', 'Community', 'Professional', 'Enterprise') {
      foreach ($pf in ${env:ProgramFiles}, ${env:ProgramFiles(x86)}) {
        $candidates += "$pf\Microsoft Visual Studio\$vs\$edition\MSBuild\Current\Bin\Roslyn\csc.exe"
      }
    }
  }
  $Csc = $candidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
}
$fw = Join-Path $env:SystemRoot 'Microsoft.NET\Framework64\v4.0.30319'
# Last resort: the C# 5 compiler that ships inside .NET Framework itself. It builds the same program, only not byte for byte the same.
$roslyn = $true
if (-not $Csc -and (Test-Path -LiteralPath (Join-Path $fw 'csc.exe'))) { $Csc = Join-Path $fw 'csc.exe'; $roslyn = $false }
if (-not $Csc -or -not (Test-Path -LiteralPath $Csc)) { throw 'csc.exe not found. Install the Visual Studio Build Tools (MSBuild workload) or pass -Csc <path>.' }

$wpf = Join-Path $fw 'WPF'
foreach ($d in $fw, $wpf) { if (-not (Test-Path -LiteralPath $d)) { throw "Missing $d (.NET Framework 4.x runtime)." } }

# The version, from the same two numbers as the MSI (desktopApp\build.gradle.kts): the file version is the MSI's major.minor.build.
$gradle = Get-Content -LiteralPath (Join-Path $root 'desktopApp\build.gradle.kts') -Raw
$appVersion = [regex]::Match($gradle, 'val appVersion = "([^"]+)"').Groups[1].Value
$appBuild = [regex]::Match($gradle, 'val appBuild = (\d+)').Groups[1].Value
if (-not $appVersion -or -not $appBuild) { throw 'appVersion or appBuild not found in desktopApp\build.gradle.kts' }
$parts = $appVersion.Split('.')
$productVersion = "$($parts[0]).$($parts[1]).$appBuild"

$info = @"
using System.Reflection;
using System.Runtime.Versioning;
[assembly: AssemblyTitle("Inkstone Setup")]
[assembly: AssemblyDescription("Downloads, checks and installs Inkstone")]
[assembly: AssemblyCompany("Inkstone")]
[assembly: AssemblyProduct("Inkstone")]
[assembly: AssemblyCopyright("Inkstone, GPL-3.0")]
[assembly: AssemblyVersion("$productVersion.0")]
[assembly: AssemblyFileVersion("$productVersion.0")]
[assembly: AssemblyInformationalVersion("$appVersion+$appBuild")]
[assembly: TargetFramework(".NETFramework,Version=v4.7.2", FrameworkDisplayName = ".NET Framework 4.7.2")]
"@
$infoFile = Join-Path $obj 'AssemblyInfo.g.cs'
[IO.File]::WriteAllText($infoFile, $info, (New-Object Text.UTF8Encoding $false))

# The exe's own icon: the app's icon.ico, the Inkstone mark in every size Windows asks for.
$icoFile = Join-Path $root 'desktopApp\src\main\resources\icon.ico'
if (-not (Test-Path -LiteralPath $icoFile)) { throw "Missing $icoFile" }

# The app's typefaces, deflated, and their licences.
Add-Type -AssemblyName System.IO.Compression
$fonts = Join-Path $root 'ui\ink\src\commonMain\composeResources\font'
$licenses = Join-Path $root 'ui\ink\licenses'
$resources = @()
foreach ($pair in @(@('instrument_serif.ttf', 'serif.ttf.deflate'), @('inter_regular.ttf', 'inter.ttf.deflate'), @('inter_semibold.ttf', 'inter-semibold.ttf.deflate'))) {
  $ttf = [IO.File]::ReadAllBytes((Join-Path $fonts $pair[0]))
  $packed = Join-Path $obj $pair[1]
  $fs = [IO.File]::Create($packed)
  $ds = New-Object IO.Compression.DeflateStream $fs, ([IO.Compression.CompressionLevel]::Optimal)
  $ds.Write($ttf, 0, $ttf.Length); $ds.Close(); $fs.Close()
  $resources += "/resource:$packed,$($pair[1])"
}
foreach ($name in 'InstrumentSerif-OFL.txt', 'Inter-OFL.txt') {
  $file = Join-Path $licenses $name
  if (-not (Test-Path -LiteralPath $file)) { throw "Missing $file" }
  $resources += "/resource:$file,$name"
}
$resources += "/resource:$(Join-Path $src 'Window.xaml'),Window.xaml"

$refs = @('mscorlib', 'System', 'System.Core', 'System.Xml', 'System.Xml.Linq', 'System.Web.Extensions', 'System.Management', 'System.IO.Compression', 'System.IO.Compression.FileSystem') |
  ForEach-Object { "/r:$(Join-Path $fw "$_.dll")" }
$refs += @('WindowsBase', 'PresentationCore', 'PresentationFramework') | ForEach-Object { "/r:$(Join-Path $wpf "$_.dll")" }
$refs += "/r:$(Join-Path $fw 'System.Xaml.dll')"

# C# 5 keeps the sources buildable by any csc, the one in the .NET Framework folder included.
$sources = Get-ChildItem -LiteralPath $src -Filter *.cs | ForEach-Object { $_.FullName }
$cscArgs = @(
  '/nologo', '/noconfig', '/nostdlib+', '/target:winexe', '/platform:anycpu', '/optimize+', '/debug-', '/filealign:512',
  '/langversion:5', '/warn:4', '/highentropyva+',
  "/out:$Out", "/win32icon:$icoFile", "/win32manifest:$(Join-Path $src 'app.manifest')"
) + $resources + $refs + @($infoFile) + $sources
if ($roslyn) { $cscArgs = @('/deterministic') + $cscArgs }

Write-Host "csc: $Csc"
& $Csc @cscArgs
if ($LASTEXITCODE -ne 0) { throw "csc failed with exit code $LASTEXITCODE" }
$item = Get-Item -LiteralPath $Out
Write-Host ("built {0}  {1:N0} bytes ({2:N0} KB), version {3} ({4} build {5})" -f $item.FullName, $item.Length, ($item.Length / 1KB), $productVersion, $appVersion, $appBuild)
