param([Parameter(Mandatory=$true)][string]$Device,[string]$SdkPath="$env:LOCALAPPDATA\Android\Sdk")
$ErrorActionPreference='Stop'
$adb=Join-Path $SdkPath 'platform-tools\adb.exe'
$project=Split-Path $PSScriptRoot -Parent
. (Join-Path (Split-Path $project -Parent) 'scripts\local-workspace.ps1')
$apk=Join-Path $replierWork 'artifacts\recorder\release\call-recorder.apk'
if(!(Test-Path -LiteralPath $apk)){throw 'Run build.ps1 in this folder first.'}
$state=& $adb -s $Device get-state
if($LASTEXITCODE -ne 0 -or $state -ne 'device'){throw 'Connect and authorize the phone.'}
$calls=& $adb -s $Device shell dumpsys telephony.registry
if($LASTEXITCODE -ne 0){throw 'Could not check call state.'}
if($calls -match 'mCallState=[12]'){throw 'Finish the current call before probing.'}
$remote='/data/local/tmp/call-recorder-probe.apk'
try{
    & $adb -s $Device push $apk $remote
    if($LASTEXITCODE -ne 0){throw 'Could not copy diagnostic code.'}
    $output=& $adb -s $Device shell "CLASSPATH=$remote app_process /system/bin com.aphrodite.callrecorder.CallAudioHelper --probe"
    $exitCode=$LASTEXITCODE
    $output | Write-Output
    if($exitCode -ne 0 -or "$output" -notmatch 'VOICE_CALL prepared; no audio captured'){throw 'Audio-source preparation failed.'}
    Write-Output 'PASS: separate recorder prepared and released VOICE_CALL. No app installed; no audio captured. Both voices still require a live call test.'
}finally{
    & $adb -s $Device shell rm -f /data/local/tmp/call-recorder-probe.apk /data/local/tmp/call-recorder-probe.m4a
}
