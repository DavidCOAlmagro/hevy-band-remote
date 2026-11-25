#Requires -Version 5.1
$ErrorActionPreference = 'Stop'

function Assert-True {
    param([bool]$Condition, [string]$Message)

    if (-not $Condition) { throw $Message }
}

function Assert-Refusal {
    param([string]$Path, [Security.SecureString]$InputPassword, [string]$ExpectedError)

    try {
        $null = & $scriptPath -OutputDirectory $Path -Password $InputPassword
    }
    catch {
        $message = $_.Exception.Message
        Assert-True (-not $message.Contains($testPassword)) 'A refusal disclosed the password.'
        Assert-True (-not $ExpectedError -or $message.Contains($ExpectedError)) 'The script refused for an unexpected reason.'
        return
    }
    throw 'The script accepted an invalid or conflicting path or password.'
}

function Read-PublicKey {
    param([string[]]$Arguments)

    $lines = & openssl @Arguments
    Assert-True ($LASTEXITCODE -eq 0) 'OpenSSL failed to read a public key.'
    return ($lines -join "`n")
}

$tempParent = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
$testRoot = Join-Path $tempParent ('hevy signing test ' + [Guid]::NewGuid().ToString('N'))
$repoRoot = Join-Path $testRoot 'checkout'
$scriptPath = Join-Path $repoRoot 'tools\new-signing-identity.ps1'
$outputDirectory = Join-Path $testRoot 'private identity'
$testPassword = [Guid]::NewGuid().ToString('N') + ' !&^%"'
$securePassword = ConvertTo-SecureString $testPassword -AsPlainText -Force
$invalidPassword = ConvertTo-SecureString 'short' -AsPlainText -Force

New-Item -ItemType Directory -Path $testRoot | Out-Null
try {
    New-Item -ItemType Directory -Path (Split-Path -Parent $scriptPath) | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'new-signing-identity.ps1') -Destination $scriptPath
    $sourceRepo = Split-Path -Parent $PSScriptRoot
    Copy-Item -LiteralPath (Join-Path $sourceRepo '.gitignore') -Destination $repoRoot
    git -C $repoRoot init --quiet
    Assert-True ($LASTEXITCODE -eq 0) 'Could not initialize the isolated checkout.'
    git -C $repoRoot -c core.autocrlf=false add -- .gitignore tools/new-signing-identity.ps1
    Assert-True ($LASTEXITCODE -eq 0) 'Could not stage the fixture checkout.'
    git -C $repoRoot -c user.name=Test -c user.email=test@example.invalid -c commit.gpgsign=false commit --quiet -m fixture
    Assert-True ($LASTEXITCODE -eq 0) 'Could not commit the fixture checkout.'

    $insideRepo = Join-Path $repoRoot 'identity'
    Assert-Refusal $insideRepo $securePassword 'outside Git checkouts'
    $existingOutput = Join-Path $testRoot 'existing'
    New-Item -ItemType Directory -Path $existingOutput | Out-Null
    Assert-Refusal $existingOutput $securePassword 'existing output path'
    Assert-Refusal $outputDirectory $invalidPassword 'printable ASCII'
    Assert-True (-not (Test-Path -LiteralPath $outputDirectory)) 'An invalid password left an identity behind.'
    Assert-True (@(Get-ChildItem -LiteralPath $testRoot -Force -Filter '.hevy-signing-*').Count -eq 0) 'Staging material was left behind.'
    Write-Output 'PASS: unsafe output paths and invalid passwords are rejected and staging is cleaned up.'

    $originalScript = [IO.File]::ReadAllText($scriptPath)
    $moveStatement = '[IO.File]::Move($stagedPem, $destination)'
    Assert-True ($originalScript.Contains($moveStatement)) 'The fixture could not locate PEM promotion.'
    $collisionAndMove = @'
if ($relativePath -eq 'wearable/sign/release/private.pem') {
    [IO.File]::WriteAllText($destination, 'existing fixture')
}
[IO.File]::Move($stagedPem, $destination)
'@
    [IO.File]::WriteAllText($scriptPath, $originalScript.Replace($moveStatement, $collisionAndMove))
    try { Assert-Refusal $outputDirectory $securePassword }
    finally { [IO.File]::WriteAllText($scriptPath, $originalScript) }

    $signDirectory = Join-Path $repoRoot 'wearable\sign'
    $debugDirectory = Join-Path $signDirectory 'debug'
    $releaseDirectory = Join-Path $signDirectory 'release'
    $collisionPath = Join-Path $releaseDirectory 'private.pem'
    Assert-True ([IO.Directory]::Exists($debugDirectory)) 'The failure did not exercise debug installation.'
    Assert-True (@(Get-ChildItem -LiteralPath $debugDirectory -Force).Count -eq 0) 'Failed release installation left debug PEMs or staging files.'
    Assert-True ([IO.File]::ReadAllText($collisionPath) -ceq 'existing fixture') 'Failed release installation changed a conflicting PEM.'
    Assert-True (@(Get-ChildItem -LiteralPath $releaseDirectory -Force).Count -eq 1) 'Failed release installation left extra files.'
    Assert-True (-not (Test-Path -LiteralPath $outputDirectory)) 'Failed installation published the external identity.'
    Assert-True (@(Get-ChildItem -LiteralPath $testRoot -Force -Filter '.hevy-signing-*').Count -eq 0) 'Failed installation left external staging material.'
    [IO.File]::Delete($collisionPath)
    Write-Output 'PASS: a late release collision preserves the conflicting file and rolls back debug PEMs and staging.'

    $transcript = (& $scriptPath -OutputDirectory $outputDirectory -Password $securePassword *>&1 | Out-String)
    Assert-True (-not $transcript.Contains($testPassword)) 'The script output disclosed the password.'
    Assert-True (-not $transcript.Contains('-----BEGIN')) 'The script output disclosed PEM contents.'

    $privatePem = Join-Path $outputDirectory 'private.pem'
    $certificatePem = Join-Path $outputDirectory 'certificate.pem'
    $p12 = Join-Path $outputDirectory 'hevy-band-remote.p12'
    $p12Pem = Join-Path $testRoot 'unpacked-fixture.pem'
    $testPassword | & openssl pkcs12 -in $p12 -passin stdin -nodes -out $p12Pem
    Assert-True ($LASTEXITCODE -eq 0) 'The password does not open the PKCS#12.'
    $pemPublicKey = Read-PublicKey @('pkey', '-in', $privatePem, '-pubout')
    $certPublicKey = Read-PublicKey @('x509', '-in', $certificatePem, '-pubkey', '-noout')
    $p12PublicKey = Read-PublicKey @('pkey', '-in', $p12Pem, '-pubout')
    $p12Certificate = & openssl x509 -in $p12Pem -outform PEM
    Assert-True ($LASTEXITCODE -eq 0) 'The PKCS#12 is missing the certificate.'
    Assert-True ($pemPublicKey -ceq $certPublicKey -and $pemPublicKey -ceq $p12PublicKey) 'The artifacts use different keys.'
    Assert-True (($p12Certificate -join "`n") -ceq ((Get-Content -LiteralPath $certificatePem) -join "`n")) 'The certificates differ.'
    Write-Output 'PASS: the password opens the PKCS#12 and its private key and certificate match the PEM pair.'

    $keytool = Get-Command keytool -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($keytool) {
        $request = Join-Path $testRoot 'fixture.csr'
        & {
            $ErrorActionPreference = 'Continue'
            $testPassword | & $keytool.Source -certreq -storetype PKCS12 -keystore $p12 -alias hevy-band-remote -file $request 2>$null
        }
        Assert-True ($LASTEXITCODE -eq 0 -and [IO.File]::Exists($request)) 'The JDK could not sign with the PKCS#12 key.'
        Write-Output 'PASS: JDK keytool signs a certificate request using the PKCS#12 alias hevy-band-remote.'
    }

    $files = @($p12, $privatePem, $certificatePem)
    foreach ($variant in @('debug', 'release')) {
        foreach ($pem in @($privatePem, $certificatePem)) {
            $name = Split-Path -Leaf $pem
            $copy = Join-Path $repoRoot "wearable\sign\$variant\$name"
            Assert-True ((Get-FileHash -LiteralPath $copy).Hash -eq (Get-FileHash -LiteralPath $pem).Hash) 'A wearable PEM copy differs from the original.'
            $files += $copy
        }
    }
    $hashes = (Get-FileHash -LiteralPath $files).Hash -join ','
    Assert-Refusal $outputDirectory $securePassword 'existing output path'
    $secondOutput = Join-Path $testRoot 'second identity'
    Assert-Refusal $secondOutput $securePassword 'existing signing path'
    Assert-True (-not (Test-Path -LiteralPath $secondOutput)) 'A conflicting wearable PEM left a new identity behind.'
    Assert-True (((Get-FileHash -LiteralPath $files).Hash -join ',') -ceq $hashes) 'A repeat attempt changed signing files.'
    Write-Output 'PASS: debug and release PEMs match and repeat attempts preserve all signing files.'

    $status = git -C $repoRoot status --porcelain
    Assert-True ($LASTEXITCODE -eq 0 -and -not $status) 'The signing files made the checkout dirty.'
    Write-Output 'PASS: git status --porcelain is empty and script output excludes passwords and PEM contents.'
}
finally {
    if ((Split-Path -Parent $testRoot).TrimEnd('\') -eq $tempParent.TrimEnd('\')) {
        Remove-Item -LiteralPath $testRoot -Recurse -Force
    }
}
