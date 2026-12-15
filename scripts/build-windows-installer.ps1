$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

$MvnCmd = if (Get-Command mvn -ErrorAction SilentlyContinue) {
    "mvn"
} elseif (Test-Path "$env:USERPROFILE\.m2\apache-maven-3.9.9\bin\mvn.cmd") {
    "$env:USERPROFILE\.m2\apache-maven-3.9.9\bin\mvn.cmd"
} else {
    throw "Apache Maven was not found on PATH or in $env:USERPROFILE\.m2\apache-maven-3.9.9"
}

if (-not (Get-Command candle.exe -ErrorAction SilentlyContinue)) {
    $WixDir = "$env:USERPROFILE\.m2\wix314"
    if (Test-Path $WixDir) {
        $env:PATH = "$WixDir;$env:PATH"
    } else {
        throw "WiX Toolset (candle.exe / light.exe) is required for jpackage Windows installer generation."
    }
}

Write-Host "Building DataForge Studio JAR and runtime dependencies..."
& $MvnCmd clean package -DskipTests
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$InputDir = Join-Path $ProjectRoot "target\jpackage-input"
$OutputDir = Join-Path $ProjectRoot "dist"
$MainJar = Join-Path $ProjectRoot "target\dataforge-studio-1.0.0.jar"
$IconPath = Join-Path $ProjectRoot "src\main\resources\icons\dataforge.ico"

Copy-Item $MainJar $InputDir -Force

if (Test-Path $OutputDir) {
    Remove-Item $OutputDir -Recurse -Force
}
New-Item -ItemType Directory -Path $OutputDir | Out-Null

Write-Host "Packaging Windows installer via jpackage..."
& jpackage `
    --type exe `
    --name "DataForge Studio" `
    --app-version "1.0.0" `
    --vendor "maniraja7806-afk" `
    --description "Professional Database Management and SQL Development Environment" `
    --copyright "Copyright (c) 2026 maniraja7806-afk" `
    --input $InputDir `
    --dest $OutputDir `
    --main-jar "dataforge-studio-1.0.0.jar" `
    --main-class "com.dataforge.studio.app.DataForgeLauncher" `
    --icon $IconPath `
    --license-file (Join-Path $ProjectRoot "LICENSE") `
    --win-menu `
    --win-shortcut `
    --win-shortcut-prompt `
    --win-dir-chooser `
    --win-per-user-install

if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "Windows installer created in $OutputDir"
Get-ChildItem $OutputDir
