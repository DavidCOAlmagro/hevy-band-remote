#Requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$OutputDirectory,

    [Security.SecureString]$Password
)

$ErrorActionPreference = 'Stop'

function Assert-NoReparsePoint {
    param([IO.DirectoryInfo]$Directory)

    for ($ancestor = $Directory; $null -ne $ancestor; $ancestor = $ancestor.Parent) {
        if ($ancestor.Exists -and ($ancestor.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "Signing paths cannot traverse a junction or symbolic link: $($ancestor.FullName)"
        }
    }
}

function Invoke-OpenSsl {
    param(
        [string]$Arguments,
        [Security.SecureString]$ExportPassword
    )

    $process = [Diagnostics.Process]::new()
    try {
        $process.StartInfo.FileName = $openssl.Source
        $process.StartInfo.Arguments = $Arguments
        $process.StartInfo.WorkingDirectory = $stagingDirectory
        $process.StartInfo.UseShellExecute = $false
        $process.StartInfo.RedirectStandardError = $true
        $process.StartInfo.RedirectStandardInput = $null -ne $ExportPassword
        if ($null -ne $ExportPassword) {
            $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($ExportPassword)
            try {
                $passwordText = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
                if ($passwordText -cnotmatch '\A[\x20-\x7E]{6,128}\z') {
                    throw 'Use a PKCS#12 password of 6 to 128 printable ASCII characters.'
                }
                [void]$process.Start()
                $process.StandardInput.WriteLine($passwordText)
                $process.StandardInput.Close()
            }
            finally {
                $passwordText = $null
                [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer)
            }
        }
        else {
            [void]$process.Start()
        }
        $null = $process.StandardError.ReadToEnd()
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) {
            throw "OpenSSL $($Arguments.Split(' ')[0]) failed (exit $($process.ExitCode))."
        }
    }
    finally {
        $process.Dispose()
    }
}

$output = [IO.DirectoryInfo]::new($ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory))
if ($null -eq $output.Parent -or -not $output.Parent.Exists) {
    throw 'The parent of the output directory must already exist.'
}
Assert-NoReparsePoint $output.Parent
for ($ancestor = $output.Parent; $null -ne $ancestor; $ancestor = $ancestor.Parent) {
    if (Test-Path -LiteralPath (Join-Path $ancestor.FullName '.git')) {
        throw 'The output directory must be outside Git checkouts.'
    }
}
if (Test-Path -LiteralPath $output.FullName) {
    throw "Refusing to overwrite an existing output path: $($output.FullName)"
}

$repoRoot = Split-Path -Parent $PSScriptRoot
$signPaths = @(
    'wearable/sign/debug/private.pem'
    'wearable/sign/debug/certificate.pem'
    'wearable/sign/release/private.pem'
    'wearable/sign/release/certificate.pem'
)
$ignoredPaths = @(git -C $repoRoot check-ignore -- $signPaths)
if ($LASTEXITCODE -ne 0 -or $ignoredPaths.Count -ne $signPaths.Count) {
    throw 'All wearable signing paths must be ignored by Git.'
}
foreach ($relativePath in $signPaths) {
    $destination = Join-Path $repoRoot $relativePath
    Assert-NoReparsePoint ([IO.FileInfo]::new($destination).Directory)
    if (Test-Path -LiteralPath $destination) {
        throw "Refusing to overwrite an existing signing path: $destination"
    }
}

$openssl = Get-Command openssl -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if ($null -eq $openssl) {
    throw 'OpenSSL must be installed and available on PATH.'
}
if ($null -eq $Password) {
    $Password = Read-Host -Prompt 'New PKCS#12 password' -AsSecureString
}

$stagingDirectory = Join-Path $output.Parent.FullName ('.hevy-signing-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stagingDirectory | Out-Null
$copies = [Collections.Generic.List[string]]::new()
try {
    Invoke-OpenSsl 'req -new -x509 -newkey rsa:2048 -sha256 -days 10000 -nodes -subj "/CN=Hevy Band Remote" -keyout private.pem -out certificate.pem'
    Invoke-OpenSsl 'pkcs12 -export -inkey private.pem -in certificate.pem -name hevy-band-remote -out hevy-band-remote.p12 -passout stdin' $Password
    foreach ($relativePath in $signPaths) {
        $destination = Join-Path $repoRoot $relativePath
        $source = Join-Path $stagingDirectory (Split-Path -Leaf $destination)
        $signDirectory = Split-Path -Parent $destination
        [void][IO.Directory]::CreateDirectory($signDirectory)
        $stagedPem = Join-Path $signDirectory ('.hevy-signing-' + [Guid]::NewGuid().ToString('N') + '.pem')
        $stagedStream = [IO.File]::Open($stagedPem, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
        try {
            try {
                $sourceStream = [IO.File]::OpenRead($source)
                try { $sourceStream.CopyTo($stagedStream) }
                finally { $sourceStream.Dispose() }
            }
            finally { $stagedStream.Dispose() }
            [IO.File]::Move($stagedPem, $destination)
            $copies.Add($destination)
        }
        finally {
            [IO.File]::Delete($stagedPem)
        }
    }
    [IO.Directory]::Move($stagingDirectory, $output.FullName)
}
catch {
    foreach ($destination in $copies) {
        [IO.File]::Delete($destination)
    }
    throw
}
finally {
    if ([IO.Directory]::Exists($stagingDirectory)) {
        foreach ($name in @('private.pem', 'certificate.pem', 'hevy-band-remote.p12')) {
            [IO.File]::Delete((Join-Path $stagingDirectory $name))
        }
        [IO.Directory]::Delete($stagingDirectory)
    }
}

Write-Output "Created the shared signing identity in $($output.FullName)."
Write-Output 'Copied the PEM pair to wearable/sign/debug and wearable/sign/release.'
