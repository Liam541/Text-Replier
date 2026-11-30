param([string]$SdkPath, [string]$Device)
$ErrorActionPreference = 'Stop'
if (-not $SdkPath) { $SdkPath = $env:ANDROID_HOME }
if (-not $SdkPath) { $SdkPath = $env:ANDROID_SDK_ROOT }
if (-not $SdkPath) { $SdkPath = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
& (Join-Path $PSScriptRoot 'build.ps1') -SdkPath $SdkPath -Device $Device -Debug -Install
& (Join-Path $PSScriptRoot 'build.ps1') -SdkPath $SdkPath -Device $Device -Instrumentation -Install
$adbArgs = @(); if ($Device) { $adbArgs += @('-s',$Device) }
$adb = Join-Path $SdkPath 'platform-tools\adb.exe'
$output = & $adb @adbArgs shell am instrument -w com.aphrodite.textreplier.test/com.aphrodite.textreplier.DeviceTests
$code = $LASTEXITCODE
$output | Write-Output
if ($code -ne 0 -or -not (($output -join "`n") -match 'PASS: \d+ Android assertions')) { throw 'Android instrumentation failed' }
& $adb @adbArgs uninstall com.aphrodite.textreplier.test
if ($LASTEXITCODE -ne 0) { throw 'Tests passed, but test APK cleanup failed' }
