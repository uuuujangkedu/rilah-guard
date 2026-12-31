param(
    [Parameter(Mandatory=$true)][int]$VersionCode,
    [Parameter(Mandatory=$true)][string]$VersionName,
    [Parameter(Mandatory=$true)][string]$Changelog,
    [string]$SshHost = "rilah"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$proj = Join-Path $root "android"

Write-Output "=== 1. Building APK v$VersionName (code=$VersionCode) ==="
Push-Location $proj
cmd /c ".\gradlew.bat assembleDebug --no-daemon"
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "Gradle build failed" }
Pop-Location

$apkSrc = Join-Path $proj "app\build\outputs\apk\debug\app-debug.apk"
$apkOut = Join-Path $root "RilahGuard-v$VersionName-debug.apk"
Copy-Item -Force $apkSrc $apkOut

$hash = (Get-FileHash -Path $apkOut -Algorithm SHA256).Hash.ToLower()
$size = (Get-Item $apkOut).Length

$meta = [ordered]@{
    version_code   = $VersionCode
    version_name   = $VersionName
    changelog      = $Changelog
    sha256         = $hash
    apk_size_bytes = $size
    released_at    = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")
} | ConvertTo-Json -Depth 3

$metaFile = Join-Path $root "latest.json"
[System.IO.File]::WriteAllText($metaFile, $meta, [System.Text.UTF8Encoding]::new($false))

Write-Output "=== 2. Uploading APK ($([math]::Round($size/1MB,2)) MB) & latest.json to ${SshHost} ==="
scp -o BatchMode=yes "$apkOut" "${SshHost}:/home/ubuntu/rilah-guard-api/releases/RilahGuard-latest.apk"
if ($LASTEXITCODE -ne 0) { throw "SCP APK failed" }
scp -o BatchMode=yes "$metaFile" "${SshHost}:/home/ubuntu/rilah-guard-api/releases/latest.json"
if ($LASTEXITCODE -ne 0) { throw "SCP latest.json failed" }

Write-Output "=== DONE: OTA v$VersionName published (sha256=$hash) ==="
