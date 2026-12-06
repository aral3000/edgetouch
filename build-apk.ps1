param(
    [ValidateSet("Debug", "Release")]
    [string]$BuildType = "Debug"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$rustDir = Join-Path $root "rust-core"
$jniLibs = Join-Path $root "app\src\main\jniLibs"

if (-not (Get-Command "cargo-ndk" -ErrorAction SilentlyContinue)) {
    Write-Error "cargo-ndk belum terpasang. Jalankan: cargo install cargo-ndk; rustup target add aarch64-linux-android"
}

Write-Host "[1/2] Building Rust core (arm64-v8a)..." -ForegroundColor Cyan
Push-Location $rustDir
try {
    cargo ndk -t arm64-v8a -o $jniLibs build --release
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}

Write-Host "[2/2] Building Android APK ($BuildType)..." -ForegroundColor Cyan
$gradleCmd = if (Test-Path (Join-Path $root "gradlew.bat")) { ".\gradlew.bat" } else { "gradle" }
$task = if ($BuildType -eq "Release") { "assembleRelease" } else { "assembleDebug" }

Push-Location $root
try {
    & $gradleCmd $task
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}

$apkPattern = if ($BuildType -eq "Release") { "app\build\outputs\apk\release\*.apk" } else { "app\build\outputs\apk\debug\*.apk" }
Get-ChildItem (Join-Path $root $apkPattern) | ForEach-Object {
    $kb = [math]::Round($_.Length / 1KB, 1)
    Write-Host "APK siap: $($_.FullName) ($kb KB)" -ForegroundColor Green
}
