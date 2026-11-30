param([string]$SdkPath,[switch]$Install,[switch]$Instrumentation,[switch]$Debug,[string]$Device)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'local-workspace.ps1')
Initialize-ReplierBuild $SdkPath
$variant=if($Instrumentation){'instrumentation'}elseif($Debug){'debug'}else{'release'}
$task=if($Instrumentation){':app:exportTests'}elseif($Debug){':app:exportDebug'}else{':app:exportRelease'}
Invoke-ReplierGradle $replierRoot @($task)
$apk=Join-Path $replierArtifacts "$variant\text-replier.apk"
if(-not (Test-Path -LiteralPath $apk)){throw 'Gradle did not export the APK'}
Write-Output ("Built {0} ({1:N0} bytes)" -f $apk,(Get-Item -LiteralPath $apk).Length)
if($Install){
    $adbArgs=@();if($Device){$adbArgs+=@('-s',$Device)}
    Invoke-ReplierTool (Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe') ($adbArgs+@('install','-r',$apk))
}
