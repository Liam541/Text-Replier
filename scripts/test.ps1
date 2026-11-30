$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'local-workspace.ps1')
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $replierWork 'unit-tests'
New-Item -ItemType Directory -Force -Path $out | Out-Null
$src = Join-Path $root 'app\src\main\java\com\aphrodite\textreplier'
& javac -encoding UTF-8 -d $out (Join-Path $src 'Rule.java') (Join-Path $src 'RuleEngine.java') (Join-Path $src 'ReplyPolicy.java') (Join-Path $src 'PersonalReplies.java') (Join-Path $root 'tests\java\com\aphrodite\textreplier\RuleEngineTest.java')
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
& java -cp $out com.aphrodite.textreplier.RuleEngineTest
if ($LASTEXITCODE -ne 0) { throw 'Tests failed' }
