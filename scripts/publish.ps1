<#
.SYNOPSIS
    Builds every Skaldoria application into dist/ — runnable JAR, portable ZIP, MSI, and EXE.

.DESCRIPTION
    The short path to something you can install, unzip, or double-click. It compiles the four
    desktop applications, collects their artifacts into one folder, and writes SHA-256 checksums.

    This is deliberately *not* package_release.ps1. There are no tests, no concurrent-build guard,
    no clean rebuild, and no publishing step — use scripts\release.ps1 when you want a real release
    off a verified tree. What you get here is the same set of artifacts, built faster, from
    whatever is currently in your working directory.

    Existing release output is left alone: dist\windows and dist\linux belong to the full pipeline,
    and -Clean only removes the loose artifacts and checksum file this script itself wrote.

.PARAMETER OutputDirectory
    Where artifacts land, relative to the repository root unless absolute. Defaults to dist.

.PARAMETER SkipInstallers
    Builds the runnable JAR and portable ZIP but skips MSI and EXE, which are the slow part.

.PARAMETER Clean
    Removes previously published artifacts first, so a version bump does not leave the old version
    sitting in the folder looking current.

.EXAMPLE
    .\scripts\publish.ps1
    .\scripts\publish.ps1 -Clean
    .\scripts\publish.ps1 -SkipInstallers
#>

[CmdletBinding()]
param(
    [string]$OutputDirectory = 'dist',
    [switch]$SkipInstallers,
    [switch]$Clean
)

$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$ChecksumFileName = 'checksums-jars-sha256.txt'

# Product is the display name used in artifact files; Package is the packageName each module
# declares, which is what jpackage names the installed application directory. Dir is the module's
# folder, which no longer matches its Gradle name since modules moved under apps/ and core/.
$Applications = @(
    [pscustomobject]@{ Module = 'skaldoria-presentation'; Dir = 'apps\presentation'; Product = 'Skaldoria';       Package = 'Skaldoria' },
    [pscustomobject]@{ Module = 'skaldoria-writer';       Dir = 'apps\writer';       Product = 'SkaldoriaWriter'; Package = 'SkaldoriaWriter' },
    [pscustomobject]@{ Module = 'skaldoria-canvas';       Dir = 'apps\canvas';       Product = 'SkaldoriaCanvas'; Package = 'SkaldoriaCanvas' },
    [pscustomobject]@{ Module = 'skaldoria-cv';           Dir = 'apps\cv';           Product = 'SkaldoriaCV';     Package = 'SkaldoriaCV' }
)

# MSI and EXE are Windows-only. PowerShell 7 runs happily on Linux, so say so rather than letting
# Gradle fail halfway through with something less obvious. scripts/build_linux.sh owns DEB/RPM.
$CanBuildInstallers = -not $SkipInstallers -and ($null -eq $IsWindows -or $IsWindows)

function Invoke-Gradle {
    param([string[]]$Tasks)

    Push-Location $ProjectRoot
    try {
        & .\gradlew.bat @Tasks --console=plain
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle failed with exit code $LASTEXITCODE."
        }
    } finally {
        Pop-Location
    }
}

# The build is the single version authority. Reading it back rather than defaulting one here is
# what stops this script from confidently stamping a version the artifacts do not have.
function Get-ProjectVersion {
    Push-Location $ProjectRoot
    try {
        $output = & .\gradlew.bat -q printVersion --console=plain 2>&1
        if ($LASTEXITCODE -ne 0) {
            throw "Could not read the project version from Gradle:`n$output"
        }
        $version = $output | Where-Object { $_ -match '^\d+\.\d+\.\d+' } | Select-Object -Last 1
        if (-not $version) {
            throw "Gradle did not report a semantic version. Output was:`n$output"
        }
        $version.Trim()
    } finally {
        Pop-Location
    }
}

function Resolve-OutputDirectory {
    param([string]$Path)

    $resolved = if ([IO.Path]::IsPathRooted($Path)) {
        [IO.Path]::GetFullPath($Path)
    } else {
        [IO.Path]::GetFullPath((Join-Path $ProjectRoot $Path))
    }

    # Refuses to write outside the checkout, so a mistyped path cannot scatter build output across
    # the filesystem — the same rule package_release.ps1 applies.
    $projectPrefix = $ProjectRoot.TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    if (-not $resolved.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase)) {
        throw "OutputDirectory must be inside the repository: $resolved"
    }
    $resolved
}

function Copy-Artifact {
    param(
        [string]$SourceDirectory,
        [string]$Filter,
        [string]$TargetName,
        [string]$Destination
    )

    $source = Get-ChildItem -Path $SourceDirectory -Filter $Filter -File -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTimeUtc -Descending |
        Select-Object -First 1
    if (-not $source) {
        throw "Expected artifact '$Filter' was not produced in '$SourceDirectory'."
    }
    Copy-Item -LiteralPath $source.FullName -Destination (Join-Path $Destination $TargetName) -Force
    Write-Host "  -> $TargetName" -ForegroundColor DarkCyan
}

$Version = Get-ProjectVersion
$Destination = Resolve-OutputDirectory $OutputDirectory

Write-Host "Publishing Skaldoria $Version" -ForegroundColor Cyan
Write-Host "  -> $Destination" -ForegroundColor DarkGray
if (-not $CanBuildInstallers) {
    Write-Host '  installers: skipped' -ForegroundColor DarkGray
}
Write-Host ''

New-Item -ItemType Directory -Path $Destination -Force | Out-Null

if ($Clean) {
    Write-Host '[1/4] Removing previously published artifacts...' -ForegroundColor Yellow
    # Files only, never the windows\ and linux\ subfolders holding full-release output, and never
    # dist\checksums-sha256.txt, which is that release's manifest rather than ours.
    Get-ChildItem -Path $Destination -File -ErrorAction SilentlyContinue |
        Where-Object { $_.Extension -in '.jar', '.msi', '.exe' -or $_.Name -like '*-portable.zip' -or $_.Name -eq $ChecksumFileName } |
        Remove-Item -Force
} else {
    Write-Host '[1/4] Keeping existing artifacts (pass -Clean to remove old ones).' -ForegroundColor Yellow
}

Write-Host "`n[2/4] Building applications..." -ForegroundColor Yellow
$buildTasks = foreach ($app in $Applications) {
    ":$($app.Module):createDistributable"
    ":$($app.Module):packageUberJarForCurrentOS"
}
Invoke-Gradle $buildTasks

if ($CanBuildInstallers) {
    Write-Host "`n[3/4] Building installers..." -ForegroundColor Yellow
    # Compose's installer tasks share and clean jpackage temporary inputs, so running MSI and EXE
    # in one invocation lets the first format invalidate the second's inputs. Each format gets its
    # own task graph — the same split package_release.ps1 makes, for the same reason.
    Invoke-Gradle ($Applications | ForEach-Object { ":$($_.Module):packageMsi" })
    Invoke-Gradle ($Applications | ForEach-Object { ":$($_.Module):packageExe" })
} else {
    Write-Host "`n[3/4] Installers skipped." -ForegroundColor DarkYellow
}

Write-Host "`n[4/4] Collecting artifacts..." -ForegroundColor Yellow
$publishedCount = 0
foreach ($app in $Applications) {
    $composeDir = Join-Path $ProjectRoot "$($app.Dir)\build\compose"
    $jarDirectory = Join-Path $composeDir 'jars'

    # Compose names the JAR <Product>-<os>-<arch>-<version>.jar. Reading the platform back off the
    # file keeps every artifact name honest instead of hardcoding "windows-x64".
    $pattern = "^$([regex]::Escape($app.Product))-(?<platform>[a-z]+-[a-z0-9]+)-$([regex]::Escape($Version))\.jar$"
    $jar = Get-ChildItem -Path $jarDirectory -Filter '*.jar' -File -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -match $pattern } |
        Sort-Object LastWriteTimeUtc -Descending |
        Select-Object -First 1
    if (-not $jar) {
        throw "No $($app.Product) $Version JAR was produced in '$jarDirectory'."
    }
    $platform = [regex]::Match($jar.Name, $pattern).Groups['platform'].Value
    $stem = "$($app.Product)-v$Version-$platform"

    Copy-Item -LiteralPath $jar.FullName -Destination (Join-Path $Destination "$stem.jar") -Force
    Write-Host "  -> $stem.jar" -ForegroundColor DarkCyan
    $publishedCount++

    $appDirectory = Join-Path $composeDir "binaries\main\app\$($app.Package)"
    if (Test-Path -LiteralPath $appDirectory -PathType Container) {
        $zipPath = Join-Path $Destination "$stem-portable.zip"
        Compress-Archive -Path (Join-Path $appDirectory '*') -DestinationPath $zipPath -CompressionLevel Optimal -Force
        Write-Host "  -> $stem-portable.zip" -ForegroundColor DarkCyan
    }

    if ($CanBuildInstallers) {
        Copy-Artifact -SourceDirectory (Join-Path $composeDir 'binaries\main\msi') `
            -Filter '*.msi' -TargetName "$stem.msi" -Destination $Destination
        Copy-Artifact -SourceDirectory (Join-Path $composeDir 'binaries\main\exe') `
            -Filter '*.exe' -TargetName "$stem-setup.exe" -Destination $Destination
    }
}

$checksumPath = Join-Path $Destination $ChecksumFileName
Get-ChildItem -Path $Destination -File |
    Where-Object { $_.Extension -in '.jar', '.msi', '.exe' -or $_.Name -like '*-portable.zip' } |
    Sort-Object Name |
    ForEach-Object {
        "$((Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant())  $($_.Name)"
    } |
    Set-Content -LiteralPath $checksumPath -Encoding utf8

Write-Host "  -> $ChecksumFileName" -ForegroundColor DarkCyan
Write-Host "`nPublished $publishedCount applications to $Destination" -ForegroundColor Green
