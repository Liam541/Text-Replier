param([string]$Device, [string]$EmulatorSdkPath)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'local-workspace.ps1')
$root = Split-Path $PSScriptRoot -Parent
if (-not $EmulatorSdkPath) { $EmulatorSdkPath = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$adb = Join-Path $EmulatorSdkPath 'platform-tools\adb.exe'
function Run([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe exited with code $LASTEXITCODE" }
}
if (-not $Device) {
    $devices = @(& $adb devices | ForEach-Object { if ($_ -match '^(emulator-\d+)\s+device$') { $Matches[1] } })
    if ($devices.Count -ne 1) { throw 'Start one emulator with scripts/preview.ps1, or select one with -Device emulator-PORT.' }
    $Device = $devices[0]
}
if ($Device -notmatch '^emulator-\d+$') { throw 'This test task only accepts emulator serials.' }
Initialize-ReplierBuild
Invoke-ReplierGradle $root @('-PdeviceTestVariant=prototype', ':app:exportPrototype', ':app:exportTests')
Run $adb @('-s', $Device, 'install', '-r', (Join-Path $replierArtifacts 'prototype\text-replier.apk'))
Run $adb @('-s', $Device, 'install', '-r', (Join-Path $replierArtifacts 'instrumentation\text-replier.apk'))
try {
    $output = & $adb -s $Device shell am instrument -w com.aphrodite.textreplier.prototype.test/com.aphrodite.textreplier.DeviceTests
    $code = $LASTEXITCODE
    $output | Tee-Object -FilePath (Join-Path $replierWork 'emulator-test-results.txt')
    if ($code -ne 0 -or -not (($output -join "`n") -match 'PASS: \d+ Android assertions')) { throw 'Emulator instrumentation failed' }
} finally {
    Run $adb @('-s', $Device, 'uninstall', 'com.aphrodite.textreplier.prototype.test')
    Run $adb @('-s', $Device, 'shell', 'am', 'start', '-n', 'com.aphrodite.textreplier.prototype/com.aphrodite.textreplier.MainActivity')
}
