$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$projectRoot = Split-Path -Parent $PSScriptRoot
$destination = Join-Path $projectRoot 'android\band-link\libs\xms-wearable-lib_1.4_release.aar'
$expectedSha256 = '9c40fd1c5409bb948523d503af71e2978ae522c35636afe7d64f474c0f6bc195'
$downloadUrl = 'https://cdn.cnbj3-fusion.fds.api.mi-img.com/quickapp-vela/interconnect_dev_test_demo.zip'
$archiveEntryPath = 'interconnect_dev_test_demo/libs/xms-wearable-lib_1.4_release.aar'

if (Test-Path -LiteralPath $destination -PathType Leaf) {
    $existingSha256 = (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash
    if ($existingSha256 -eq $expectedSha256) {
        Write-Output 'Xiaomi SDK already verified.'
        return
    }

    throw "A different file already exists at '$destination'; it was left unchanged."
}

$temporaryRoot = Join-Path ([IO.Path]::GetTempPath()) ('hevy-xiaomi-sdk-' + [Guid]::NewGuid().ToString('N'))
$archivePath = Join-Path $temporaryRoot 'interconnect_dev_test_demo.zip'
$extractedAarPath = Join-Path $temporaryRoot 'xms-wearable-lib_1.4_release.aar'

try {
    New-Item -ItemType Directory -Path $temporaryRoot -Force | Out-Null
    Invoke-WebRequest -UseBasicParsing -Uri $downloadUrl -OutFile $archivePath

    $archive = [IO.Compression.ZipFile]::OpenRead($archivePath)
    try {
        $entry = $archive.GetEntry($archiveEntryPath)
        if ($null -eq $entry) {
            throw "The official example archive does not contain '$archiveEntryPath'."
        }

        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $extractedAarPath, $false)
    }
    finally {
        $archive.Dispose()
    }

    $actualSha256 = (Get-FileHash -LiteralPath $extractedAarPath -Algorithm SHA256).Hash
    if ($actualSha256 -ne $expectedSha256) {
        throw "Xiaomi SDK SHA-256 mismatch. Expected $expectedSha256; got $actualSha256. No AAR was copied."
    }

    New-Item -ItemType Directory -Path (Split-Path -Parent $destination) -Force | Out-Null
    Copy-Item -LiteralPath $extractedAarPath -Destination $destination
    Write-Output 'Official Xiaomi SDK downloaded and verified.'
}
finally {
    if (Test-Path -LiteralPath $temporaryRoot) {
        Remove-Item -LiteralPath $temporaryRoot -Recurse -Force
    }
}
