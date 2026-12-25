# Makes the release signing key for MusiX Mod.
#
# Run it from the project root:
#   powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts/make-keystore.ps1
#
# You type the password once. Input is hidden. The script writes:
#   MusiX-mod-release.jks  - the key (gitignored)
#   keystore.properties   - the key's name and password (gitignored)
#
# Keep a backup of both files. Without them you cannot update an installed copy.

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$keystore = Join-Path $root "MusiX-mod-release.jks"
$props = Join-Path $root "keystore.properties"
$alias = "MusiX-mod"

if ((Test-Path $keystore) -or (Test-Path $props)) {
    Write-Host "A key or keystore.properties already exists. Nothing was changed." -ForegroundColor Yellow
    Write-Host "Delete both files first if you really want a new key."
    exit 1
}

$javaHome = $env:JAVA_HOME
if (-not $javaHome -or -not (Test-Path (Join-Path $javaHome "bin/keytool.exe"))) {
    $javaHome = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
}
$keytool = Join-Path $javaHome "bin/keytool.exe"
if (-not (Test-Path $keytool)) {
    Write-Host "keytool not found. Set JAVA_HOME to your JDK 17 folder and run again." -ForegroundColor Red
    exit 1
}

Write-Host "Type the password for the new key. It is not shown."
$secure = Read-Host -AsSecureString "Password"
$plain = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
if ($plain.Length -lt 6) {
    Write-Host "Use at least 6 characters." -ForegroundColor Red
    exit 1
}
$again = Read-Host -AsSecureString "Type it again"
$plainAgain = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($again))
if ($plain -ne $plainAgain) {
    Write-Host "The two passwords are different. Run the script again." -ForegroundColor Red
    exit 1
}

& $keytool -genkeypair -v -keystore $keystore -alias $alias `
    -keyalg RSA -keysize 2048 -validity 10000 `
    -dname "CN=MusiX Mod, OU=Personal, O=Personal, L=Local, ST=Local, C=IN" `
    -storepass $plain -keypass $plain
if ($LASTEXITCODE -ne 0) {
    Write-Host "keytool failed. Nothing was written." -ForegroundColor Red
    exit 1
}

@"
storeFile=MusiX-mod-release.jks
storePassword=$plain
keyAlias=$alias
keyPassword=$plain
"@ | Set-Content -Path $props -Encoding ASCII

Write-Host ""
Write-Host "Key made: $keystore"
Write-Host "Settings written: $props"
Write-Host "Back up both files. They are already ignored by git."
