[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Serial,
    [Parameter(Mandatory)][string]$EvidenceName,
    [switch]$Review,
    [ValidatePattern('^content://[A-Za-z0-9_.-]+/[A-Za-z0-9_./%~:+-]+$')][string]$AudioUri
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
if ($EvidenceName -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Use a plain evidence name.' }
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$adb = (Get-Command adb -CommandType Application -ErrorAction Stop).Source
$devices = & $adb devices
if (-not ($devices -match ('^' + [regex]::Escape($Serial) + '\s+device\b'))) {
    throw 'The explicitly selected test device is not online.'
}
$apkDir = Join-Path $projectRoot 'android\app\lite\build\outputs\apk\androidTest\nowearModern\debug'
$metadata = Join-Path $apkDir 'output-metadata.json'
if (-not (Test-Path -LiteralPath $metadata)) { throw 'Build the local instrumentation APK first.' }
$files = @((Get-Content -LiteralPath $metadata -Encoding UTF8 -Raw | ConvertFrom-Json).elements.outputFile)
if ($files.Count -ne 1 -or $files[0] -notmatch '^[A-Za-z0-9._-]+\.apk$') { throw 'Expected a single test APK.' }
$testApk = Get-Item -LiteralPath (Join-Path $apkDir $files[0])
$evidence = Join-Path $projectRoot 'artifacts\device-qa'
[IO.Directory]::CreateDirectory($evidence) | Out-Null
& $adb -s $Serial install -r -t $testApk.FullName
if ($LASTEXITCODE -ne 0) { throw 'Test APK installation failed.' }
if ($Review) {
    $result = & $adb -s $Serial shell am instrument -w -e phase review143 local.dlsound.player.test/com.github.anrimian.musicplayer.qa.LearningSmokeInstrumentation
    $result | Set-Content -LiteralPath (Join-Path $evidence "$EvidenceName-review143.txt") -Encoding utf8
    if (($result -join "`n") -notmatch 'PASS sparse ordered and shuffled queue, move, undo and clear') { throw ($result -join "`n") }
    $result
    $result = & $adb -s $Serial shell am instrument -w -e phase review local.dlsound.player.test/com.github.anrimian.musicplayer.qa.LearningSmokeInstrumentation
    $result | Set-Content -LiteralPath (Join-Path $evidence "$EvidenceName-review.txt") -Encoding utf8
    foreach ($required in @('isolated subtitle bindings and cache removed', 'temporary review playlist removed', '19 offset safe-integer boundary')) {
        if (($result -join "`n") -notmatch "PASS $required") { throw ($result -join "`n") }
    }
    $result
    return
}
# Supply the same granted document for all three launches, including failure recovery.
$audioArgs = @()
if ($AudioUri) { $audioArgs = @('-e', 'audioUri', $AudioUri) }
$phaseError = $null
try {
    foreach ($phase in @('edit', 'verify')) {
        $result = & $adb -s $Serial shell am instrument -w -e phase $phase @audioArgs local.dlsound.player.test/com.github.anrimian.musicplayer.qa.LearningSmokeInstrumentation
        $result | Set-Content -LiteralPath (Join-Path $evidence "$EvidenceName-$phase.txt") -Encoding utf8
        if (($result -join "`n") -notmatch "PASS reading correction $phase") { throw ($result -join "`n") }
        Write-Output "PASS $phase"
    }
} catch {
    $phaseError = $_
}
try {
    $result = & $adb -s $Serial shell am instrument -w -e phase restore @audioArgs local.dlsound.player.test/com.github.anrimian.musicplayer.qa.LearningSmokeInstrumentation
    $result | Set-Content -LiteralPath (Join-Path $evidence "$EvidenceName-restore.txt") -Encoding utf8
    if (($result -join "`n") -notmatch 'PASS reading correction restore') { throw ($result -join "`n") }
    Write-Output 'PASS restore'
} catch {
    if ($phaseError) { throw "$phaseError / Restore failed: $_" }
    throw
}
if ($phaseError) { throw $phaseError }
