# Keep machine-specific files outside the source folder, even when the whole folder is shared.
$replierRoot = Split-Path $PSScriptRoot -Parent
$replierWork = Join-Path $env:LOCALAPPDATA 'TextReplierPrivate'
$replierArtifacts = Join-Path $replierWork 'artifacts\app'
New-Item -ItemType Directory -Force -Path $replierWork | Out-Null

function Invoke-ReplierTool([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe exited with code $LASTEXITCODE" }
}

function Initialize-ReplierBuild([string]$SdkPath) {
    $sdkRecord = Join-Path $replierWork 'sdk-path.txt'
    if (-not $SdkPath -and (Test-Path -LiteralPath $sdkRecord)) { $SdkPath = (Get-Content -LiteralPath $sdkRecord -Raw).Trim() }
    if (-not $SdkPath) { $SdkPath = $env:ANDROID_HOME }
    if (-not $SdkPath) { $SdkPath = $env:ANDROID_SDK_ROOT }
    if (-not $SdkPath) { $SdkPath = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $sdk = (Resolve-Path -LiteralPath $SdkPath -ErrorAction Stop).Path
    if (-not (Test-Path -LiteralPath (Join-Path $sdk 'platforms\android-35'))) { throw 'Install Android SDK Platform 35 in the selected SDK.' }
    $env:ANDROID_HOME = $sdk
    $env:ANDROID_SDK_ROOT = $sdk
    Set-Content -LiteralPath $sdkRecord -Encoding UTF8 -Value $sdk
    $key = Join-Path $replierWork 'prototype.keystore'
    if (-not (Test-Path -LiteralPath $key)) {
        $javaBin = Split-Path (Get-Command java.exe -ErrorAction Stop).Source -Parent
        Invoke-ReplierTool (Join-Path $javaBin 'keytool.exe') @('-genkeypair','-keystore',$key,'-storepass','android','-keypass','android','-alias','prototype','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=Text Replier Local Prototype')
    }
}

function Invoke-ReplierGradle([string]$Project, [string[]]$Tasks) {
    $cacheName = if ((Resolve-Path -LiteralPath $Project).Path -eq (Resolve-Path -LiteralPath $replierRoot).Path) { 'app' } else { 'recorder' }
    Invoke-ReplierTool 'java' (@('-jar',(Join-Path $replierRoot 'gradle\wrapper\gradle-wrapper.jar'),'-p',$Project,'--project-cache-dir',(Join-Path $replierWork ('gradle\'+$cacheName)),'--no-daemon','--console=plain') + $Tasks)
}
