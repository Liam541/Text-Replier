param([string]$Avd, [string]$EmulatorSdkPath, [switch]$SkipBuild,
      [ValidateSet('auto','host','software','swiftshader')][string]$Gpu='auto', [switch]$ColdBoot)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'local-workspace.ps1')
$root = Split-Path $PSScriptRoot -Parent
function Run([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe exited with code $LASTEXITCODE" }
}
if (-not $EmulatorSdkPath) {
    $candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android\Sdk'))
    $EmulatorSdkPath = $candidates | Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ 'emulator\emulator.exe')) } | Select-Object -First 1
}
if (-not $EmulatorSdkPath) { throw 'Install Android Emulator and an x86_64 virtual device in Android Studio Device Manager, or supply -EmulatorSdkPath.' }
$emulator = Join-Path $EmulatorSdkPath 'emulator\emulator.exe'
$adb = Join-Path $EmulatorSdkPath 'platform-tools\adb.exe'
$avds = @(& $emulator -list-avds | Where-Object { $_.Trim() })
if (-not $Avd) {
    if ($avds.Count -ne 1) { throw "Choose a virtual device with -Avd. Available: $($avds -join ', ')" }
    $Avd = $avds[0].Trim()
}
if ($Avd -notin $avds) { throw "Unknown virtual device: $Avd" }
function FindEmulator {
    foreach ($line in (& $adb devices)) {
        if ($line -match '^(emulator-\d+)\s+device$') {
            $serial = $Matches[1]
            $name = @(& $adb -s $serial emu avd name)
            if ($name -contains $Avd) { return $serial }
        }
    }
}
$device = FindEmulator
if (-not $device) {
    Run $emulator @('-accel-check')
    $logs = Join-Path $replierWork 'logs\emulator'
    New-Item -ItemType Directory -Force -Path $logs | Out-Null
    # The display is rendered by VS Code's Emulator Dock panel.
    $launchArgs = @('-avd', $Avd, '-qt-hide-window', '-grpc-use-token', '-cores', '4', '-gpu', $Gpu)
    if ($ColdBoot) { $launchArgs += '-no-snapshot-load' }
    Start-Process -FilePath $emulator -ArgumentList $launchArgs -WindowStyle Hidden -RedirectStandardOutput (Join-Path $logs 'stdout.log') -RedirectStandardError (Join-Path $logs 'stderr.log') | Out-Null
    Write-Output "Starting virtual device $Avd..."
}
$deadline = (Get-Date).AddMinutes(3)
do {
    if (-not $device) { $device = FindEmulator }
    if ($device) {
        $booted = (& $adb -s $device shell getprop sys.boot_completed 2>$null)
        if ($booted -and $booted.Trim() -eq '1') { break }
    }
    if ((Get-Date) -gt $deadline) { throw 'Emulator boot timed out. See TextReplierPrivate/logs/emulator under LOCALAPPDATA.' }
    Start-Sleep -Seconds 2
} while ($true)
if ($device -notmatch '^emulator-\d+$') { throw 'Preview may only target a virtual device.' }
$abis = (& $adb -s $device shell getprop ro.product.cpu.abilist)
if ($abis -notmatch 'x86_64') { throw 'This preview build requires an x86_64 virtual device.' }
if (-not $SkipBuild) {
    Initialize-ReplierBuild
    Invoke-ReplierGradle $root @(':app:exportPrototype')
}
$apk = Join-Path $replierArtifacts 'prototype\text-replier.apk'
if (-not (Test-Path -LiteralPath $apk)) { throw 'Prototype APK is missing. Run without -SkipBuild first.' }
Run $adb @('-s', $device, 'install', '-r', $apk)
Run $adb @('-s', $device, 'shell', 'am', 'start', '-n', 'com.aphrodite.textreplier.prototype/com.aphrodite.textreplier.MainActivity')
Write-Output 'Preview ready. In VS Code, run Android Emulator: Open Emulator Beside Editor.'
