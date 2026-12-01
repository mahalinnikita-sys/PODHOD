# Sign the Gradle-aligned unsigned APK from this checkout.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$KeyStore,
    [Parameter(Mandatory = $true)][string]$KeyAlias,
    [Parameter(Mandatory = $true)][ValidatePattern('^(?:[0-9a-fA-F]{64}|(?:[0-9a-fA-F]{2}:){31}[0-9a-fA-F]{2})$')]
    [string]$CertificateSha256,
    [string]$BuildTools = "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0"
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$inputApk = Join-Path $root 'app/build/outputs/apk/release/app-release-unsigned.apk'
$apksigner = Join-Path $BuildTools 'apksigner.bat'
$zipalign = Join-Path $BuildTools 'zipalign.exe'
$aapt = Join-Path $BuildTools 'aapt.exe'
foreach ($path in $KeyStore, $inputApk, $apksigner, $zipalign, $aapt) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "File missing: $path" }
}

$metadata = & $aapt dump badging $inputApk
if ($LASTEXITCODE -ne 0 -or !($metadata -match "^package: name='ru\.podhod\.app' versionCode='2' versionName='0\.1\.0-beta\.1'")) {
    throw 'Unexpected application ID or beta version.'
}
if ($metadata -match "^uses-permission: name='android\.permission\.INTERNET'") {
    throw 'The release APK must work offline.'
}
& $zipalign -c -P 16 4 $inputApk
if ($LASTEXITCODE -ne 0) { throw 'The unsigned APK failed alignment verification.' }

$releaseDir = Join-Path $root 'app/build/outputs/apk/release'
$tempDir = Join-Path $releaseDir ([Guid]::NewGuid().ToString())
$null = New-Item -ItemType Directory -Path $tempDir
$tempApk = Join-Path $tempDir 'podhod-release.apk'
try {
    & $apksigner sign --ks $KeyStore --ks-key-alias $KeyAlias --v4-signing-enabled false --out $tempApk $inputApk
    if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
    $verification = & $apksigner verify --verbose --print-certs $tempApk
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    $digests = @($verification | ForEach-Object {
        if ($_ -match '^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-f]{64})$') { $Matches[1] }
    })
    if ($digests.Count -ne 1 -or $digests[0] -ne ($CertificateSha256 -replace ':', '')) {
        throw 'The APK signer certificate does not match the expected SHA-256.'
    }
    & $zipalign -c -P 16 4 $tempApk
    if ($LASTEXITCODE -ne 0) { throw 'The signed APK failed alignment verification.' }
    $hash = (Get-FileHash -LiteralPath $tempApk -Algorithm SHA256).Hash.ToLowerInvariant()
    $checksumFile = Join-Path $tempDir 'SHA256SUMS.txt'
    "$hash  podhod-release.apk" | Set-Content -LiteralPath $checksumFile -Encoding Ascii
    Move-Item -LiteralPath $tempApk -Destination $releaseDir -Force
    Move-Item -LiteralPath $checksumFile -Destination $releaseDir -Force
    $verification
    Get-Item -LiteralPath (Join-Path $releaseDir 'podhod-release.apk'), (Join-Path $releaseDir 'SHA256SUMS.txt')
    $hash
} finally {
    if (Test-Path -LiteralPath $tempApk) { Remove-Item -LiteralPath $tempApk }
    $checksumFile = Join-Path $tempDir 'SHA256SUMS.txt'
    if (Test-Path -LiteralPath $checksumFile) { Remove-Item -LiteralPath $checksumFile }
    Remove-Item -LiteralPath $tempDir
}
