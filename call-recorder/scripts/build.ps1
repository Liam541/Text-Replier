param([switch]$Tests,[string]$SdkPath)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
. (Join-Path (Split-Path $project -Parent) 'scripts\local-workspace.ps1')
Initialize-ReplierBuild $SdkPath
$tasks=@(':app:exportRelease')
if($Tests){$tasks+=@(':app:exportDebug',':app:exportTests')}
Invoke-ReplierGradle $project $tasks
Write-Output ('Built separate recorder: '+(Join-Path $replierWork 'artifacts\recorder\release\call-recorder.apk')+'. Nothing was installed.')
