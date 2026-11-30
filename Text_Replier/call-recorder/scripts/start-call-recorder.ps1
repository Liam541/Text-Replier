param([Parameter(Mandatory=$true)][string]$Device, [string]$SdkPath = "$env:LOCALAPPDATA\Android\Sdk")
$ErrorActionPreference = 'Stop'
$adb = Join-Path $SdkPath 'platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { throw 'Android platform-tools are required.' }
$state = & $adb -s $Device get-state 2>&1
if ($LASTEXITCODE -ne 0 -or $state -ne 'device') { throw 'Unlock the phone and authorize USB debugging, then try again.' }
$installed = & $adb -s $Device shell pm path com.aphrodite.callrecorder
$apk = ($installed | Where-Object { $_ -match '^package:.*/base\.apk$' } | Select-Object -First 1) -replace '^package:', ''
$apk = "$apk".Trim()
if ($apk -notmatch '^/data/app/[A-Za-z0-9/_.=+~\-]+/base\.apk$') { throw 'Install Call Recorder first. Its APK path was not recognized.' }
$callState = & $adb -s $Device shell dumpsys telephony.registry
if ($callState -match 'mCallState=[12]') { throw 'Finish the current call before restarting the recorder helper.' }
& $adb -s $Device shell am start -n com.aphrodite.callrecorder/.MainActivity --es tab Calls | Out-Null
$processes = & $adb -s $Device shell pidof call_recorder_audio
foreach ($processId in ("$processes" -split '\s+')) {
    if ($processId -match '^\d+$') { & $adb -s $Device shell kill $processId }
}
# Only this APK is executed; the path above is allowlisted before shell interpolation.
$command = "CLASSPATH='$apk' nohup app_process /system/bin --nice-name=call_recorder_audio com.aphrodite.callrecorder.CallAudioHelper > /data/local/tmp/call-recorder-audio.log 2>&1 < /dev/null &"
& $adb -s $Device shell $command
for ($attempt = 0; $attempt -lt 15; $attempt++) {
    Start-Sleep -Milliseconds 1000
    $running = & $adb -s $Device shell pidof call_recorder_audio
    $startup = & $adb -s $Device shell cat /data/local/tmp/call-recorder-audio.log
    if ($running -and "$startup" -match 'recorder ready') { break }
}
if (!$running -or "$startup" -notmatch 'recorder ready') { Write-Host "$startup"; throw 'Recorder helper did not start.' }
& $adb -s $Device shell cat /data/local/tmp/call-recorder-audio.log
Write-Host 'Ready. You may unplug USB. Open Call Recorder to record an agreed test call.'
