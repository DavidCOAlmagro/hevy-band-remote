$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName System.IO.Compression

$testRoot = Join-Path ([IO.Path]::GetTempPath()) ('hevy-sdk-test-' + [Guid]::NewGuid().ToString('N'))
$toolsPath = Join-Path $testRoot 'tools'
$destination = Join-Path $testRoot 'android\band-link\libs\xms-wearable-lib_1.4_release.aar'
$sourceScript = Join-Path $PSScriptRoot 'fetch-xiaomi-sdk.ps1'
$fixtureArchive = Join-Path $testRoot 'fixture.zip'
$aarEntryPath = 'interconnect_dev_test_demo/libs/xms-wearable-lib_1.4_release.aar'
$fixtureBytes = [Text.Encoding]::UTF8.GetBytes('fixture Xiaomi SDK archive content')

function Assert-True {
    param([bool]$Condition, [string]$Message)
    if (-not $Condition) { throw $Message }
}

function Invoke-Downloader {
    param([string]$ScriptPath)
    $windowsPowerShell = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $stdoutPath = Join-Path $testRoot 'test-stdout.txt'
    $stderrPath = Join-Path $testRoot 'test-stderr.txt'
    $process = Start-Process -FilePath $windowsPowerShell `
        -ArgumentList @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $ScriptPath) `
        -Wait -PassThru -NoNewWindow -RedirectStandardOutput $stdoutPath -RedirectStandardError $stderrPath
    return $process.ExitCode
}

try {
    if (-not (Test-Path -LiteralPath $sourceScript -PathType Leaf)) {
        throw "Downloader script not found: $sourceScript"
    }

    New-Item -ItemType Directory -Path $toolsPath -Force | Out-Null
    $zip = [IO.Compression.ZipFile]::Open($fixtureArchive, [IO.Compression.ZipArchiveMode]::Create)
    try {
        $entry = $zip.CreateEntry($aarEntryPath)
        $stream = $entry.Open()
        try { $stream.Write($fixtureBytes, 0, $fixtureBytes.Length) }
        finally { $stream.Dispose() }
    } finally { $zip.Dispose() }

    $expectedHash = [BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash($fixtureBytes)).Replace('-', '')
    $originalScript = [IO.File]::ReadAllText($sourceScript)
    $downloadStatement = 'Invoke-WebRequest -UseBasicParsing -Uri $downloadUrl -OutFile $archivePath'
    Assert-True ($originalScript.Contains($downloadStatement)) 'Downloader source no longer has the expected download statement.'

    $testScript = Join-Path $toolsPath 'fetch-xiaomi-sdk.ps1'
    $fixtureDownload = "Copy-Item -LiteralPath '$fixtureArchive' -Destination `$archivePath"
    $successScript = $originalScript.Replace($downloadStatement, $fixtureDownload)
    $successScript = [regex]::Replace($successScript, "(?m)\`$expectedSha256\s*=\s*'[^']+'", "`$expectedSha256 = '$expectedHash'")
    [IO.File]::WriteAllText($testScript, $successScript)

    $successExit = Invoke-Downloader $testScript
    Assert-True ($successExit -eq 0) 'Correct SHA-256 did not install the fixture AAR.'
    Assert-True (Test-Path -LiteralPath $destination -PathType Leaf) 'Correct SHA-256 did not produce the AAR.'
    Assert-True ([Convert]::ToBase64String([IO.File]::ReadAllBytes($destination)) -eq [Convert]::ToBase64String($fixtureBytes)) 'Installed AAR bytes differ from the fixture.'

    $repeatExit = Invoke-Downloader $testScript
    Assert-True ($repeatExit -eq 0) 'Running again with the same verified AAR should succeed.'

    Remove-Item -LiteralPath $destination -Force
    $badHash = ('0' * 64)
    $badScript = [regex]::Replace($successScript, "(?m)\`$expectedSha256\s*=\s*'[^']+'", "`$expectedSha256 = '$badHash'")
    [IO.File]::WriteAllText($testScript, $badScript)
    $badHashExit = Invoke-Downloader $testScript
    Assert-True ($badHashExit -ne 0) 'Incorrect SHA-256 unexpectedly succeeded.'
    Assert-True (-not (Test-Path -LiteralPath $destination)) 'Incorrect SHA-256 left an AAR in the destination.'

    $existingBytes = [Text.Encoding]::UTF8.GetBytes('pre-existing different AAR')
    New-Item -ItemType Directory -Path (Split-Path -Parent $destination) -Force | Out-Null
    [IO.File]::WriteAllBytes($destination, $existingBytes)
    [IO.File]::WriteAllText($testScript, $successScript)
    $conflictExit = Invoke-Downloader $testScript
    Assert-True ($conflictExit -ne 0) 'Different pre-existing AAR was unexpectedly accepted.'
    Assert-True ([Convert]::ToBase64String([IO.File]::ReadAllBytes($destination)) -eq [Convert]::ToBase64String($existingBytes)) 'Different pre-existing AAR was modified.'

    Remove-Item -LiteralPath $destination -Force
    $createConflict = "[IO.File]::WriteAllBytes(`$destination, [Convert]::FromBase64String('$([Convert]::ToBase64String($existingBytes))'))"
    $conflictDuringDownload = $successScript.Replace($fixtureDownload, "$fixtureDownload`n$createConflict")
    [IO.File]::WriteAllText($testScript, $conflictDuringDownload)
    $lateConflictExit = Invoke-Downloader $testScript
    Assert-True ($lateConflictExit -ne 0) 'A different AAR created during the download was unexpectedly accepted.'
    Assert-True ([Convert]::ToBase64String([IO.File]::ReadAllBytes($destination)) -eq [Convert]::ToBase64String($existingBytes)) 'The AAR created during the download was modified.'

    Write-Output 'PASS: valid hash installs and reuses the verified AAR.'
    Write-Output 'PASS: invalid hash fails without an AAR in the destination.'
    Write-Output 'PASS: a different existing AAR is preserved and causes failure.'
    Write-Output 'PASS: a different AAR created during the download is preserved and causes failure.'
}
finally {
    if (Test-Path -LiteralPath $testRoot) { Remove-Item -LiteralPath $testRoot -Recurse -Force }
}
