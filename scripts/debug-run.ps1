<#
.SYNOPSIS
    Build (optional), install the fresh client jar into ~/.valkaw/minecraft/<profile>/mods/,
    and launch Minecraft directly via scripts/run-client.py for fast debugging.

.EXAMPLE
    .\scripts\debug-run.ps1 -Version 26.2 -Profile vk -Build
    .\scripts\debug-run.ps1 -Version 1.21.11 -Profile gl -Build
    .\scripts\debug-run.ps1 -Version 26.2 -Profile vk -DryRun
#>
param(
    [ValidateSet("1.21.11", "26.1.2", "26.2", "26.3")]
    [string]$Version = "26.2",

    [ValidateSet("gl", "vk", "sodium", "vulkan")]
    [string]$Profile = "vk",

    [switch]$Build,
    [switch]$DryRun,
    [switch]$Wait
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $PSScriptRoot
$Variant = if ($Profile -in @("vk", "vulkan")) { "vulkan" } else { "sodium" }
$LauncherProfile = if ($Variant -eq "vulkan") { "vk" } else { "gl" }

if ($Version -eq "26.3" -and $Variant -eq "vulkan") {
    throw "26.3 only supports the sodium/gl profile."
}

$ClientDir = Join-Path $Root "$Version\valkaw-client"
$PropsPath = Join-Path $ClientDir "gradle.properties"
$BuildGradle = Join-Path $ClientDir "build.gradle"
$ClientVer = (Get-Content $PropsPath | Where-Object { $_ -match "^version=" } | Select-Object -First 1) -replace "^version=", ""

if (-not $ClientVer) {
    throw "Could not read version from $PropsPath"
}

$Jdk25 = Join-Path $env:LOCALAPPDATA "Programs\Eclipse Adoptium\jdk-25.0.5.1+2"
if (Test-Path $Jdk25) {
    $env:JAVA_HOME = $Jdk25
}

if ($Build) {
    $Task = if (Select-String -Path $BuildGradle -Pattern "fabric-loom-remap" -Quiet) { "remapJar" } else { "jar" }
    Write-Host "==> Building $Version ($Variant) with :$Task ..." -ForegroundColor Cyan
    Push-Location $ClientDir
    try {
        & .\gradlew.bat $Task "-Pvalkaw_variant=$Variant" --no-daemon --no-configuration-cache --no-parallel
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle build failed with exit code $LASTEXITCODE"
        }
    } finally {
        Pop-Location
    }
}

$BuiltJar = Join-Path $ClientDir "build\libs\valkawclient-$ClientVer-$Variant.jar"
if (-not (Test-Path $BuiltJar)) {
    throw "Built jar not found: $BuiltJar (run with -Build first)"
}

$ModsDir = Join-Path $env:USERPROFILE ".valkaw\minecraft\$Variant\mods"
$DestJar = Join-Path $ModsDir "valkawclient.jar"
if (-not $DryRun) {
    New-Item -ItemType Directory -Force -Path $ModsDir | Out-Null
    Copy-Item -Path $BuiltJar -Destination $DestJar -Force
    Write-Host "==> Copied $BuiltJar -> $DestJar" -ForegroundColor Green
} else {
    Write-Host "==> [DryRun] Would copy $BuiltJar -> $DestJar" -ForegroundColor Yellow
}

$RunArgs = @((Join-Path $Root "scripts\run-client.py"), "--version", $Version, "--profile", $LauncherProfile)
if ($DryRun) {
    $RunArgs += "--dry-run"
}
if ($Wait) {
    $RunArgs += "--wait"
}

Write-Host "==> Launching $Version ($LauncherProfile) ..." -ForegroundColor Cyan
& python @RunArgs
