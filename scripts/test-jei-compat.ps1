#Requires -Version 5.1
<#
.SYNOPSIS
    Launch the dev client against a specific JEI build and shut it down automatically.

.DESCRIPTION
    Starts `runClient` with quick-play into a world, watches run/logs/latest.log until JEI reports
    "Starting JEI took", waits a few more seconds so late log lines land, then kills the whole
    process tree. The client is always terminated: the kill lives in a `finally`, so a crash, a
    hang, a parse error or Ctrl-C still leaves no orphaned Minecraft window behind. A plain JEI
    version override resolves Maven's complete default jar instead of a standalone-incomplete
    `-unshaded` Gradle variant.

.PARAMETER JeiVersion
    JEI build to resolve at runtime, e.g. 15.48.0.179. Omit to use the version from gradle.properties.

.PARAMETER NeoForgeVersion
    NeoForge build to resolve for a NeoForge compatibility run. Omit to use the configured version.

.PARAMETER MezzConfigVersion
    MezzConfig build to add for a NeoForge compatibility run when the selected JEI requires it.

.PARAMETER JavaHome
    Gradle JDK directory. Defaults to JAVA_HOME when it points to JDK 21 or newer, then
    checks installed JDKs under Program Files\Java, preferring JDK 21.

.PARAMETER KeepConfig
    Do not overwrite run/config/justenoughthreads-client.toml. Use this to test a hand-written config.

.PARAMETER RunDirectory
    Workspace-relative isolated run directory with prepared config and a test world copy.

.PARAMETER RequireTooltipShadow
    Require a successful tooltip shadow comparison as well as JEI startup; fail on skipped diagnostics.

.PARAMETER RequireTooltipIndex
    Require optimized tooltip query validation and client publication; reject native bypass/fallback.

.PARAMETER RuntimeModJars
    Local mod jars to remap and add only to this compatibility run. They are never packaged.

.PARAMETER MinecraftVersion
    Select a target explicitly. NeoForge defaults to 1.21.1; use 26.1.2 for the Java 25 target.

.PARAMETER RequireSidebar
    Require the inventory sidebar to render and complete 120 search calls.

.PARAMETER ReloadDuringIndex
    Reload resources during deferred indexing, verify search and cache membership and require
    the sidebar benchmark. Use a small ingredientFilterBudgetMs for small test worlds.

.PARAMETER Label
    Optional file-name suffix for keeping separate logs from different mod combinations.

.EXAMPLE
    .\scripts\test-jei-compat.ps1 -JeiVersion 15.48.0.179

.EXAMPLE
    .\scripts\test-jei-compat.ps1 -Loader neoforge -KeepConfig

.EXAMPLE
    .\scripts\test-jei-compat.ps1 -Loader neoforge -JeiVersion 19.56.0.441 -NeoForgeVersion 21.1.238 -MezzConfigVersion 0.5.6
#>
[CmdletBinding()]
param(
    [string] $JeiVersion = "",
    [ValidateSet("forge", "neoforge")]
    [string] $Loader = "forge",
    [ValidateSet("", "1.20.1", "1.21.1", "26.1.2")]
    [string] $MinecraftVersion = "",
    [string] $World = "",
    [switch] $RequireSidebar,
    [switch] $ReloadDuringIndex,
    [switch] $KeepConfig,
    [string] $RunDirectory = "",
    [switch] $RequireTooltipShadow,
    [switch] $RequireTooltipIndex,
    [string[]] $RuntimeModJars = @(),
    [string] $Label = "",
    [string] $NeoForgeVersion = "",
    [string] $MezzConfigVersion = "",
    [int] $TimeoutSeconds = 300,
    [int] $PostJeiWaitSeconds = 12,
    [string] $JavaHome = ""
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $RepoRoot

function Resolve-CompatJavaHome([string] $Requested) {
    if ($Requested) {
        if (!(Test-Path -LiteralPath (Join-Path $Requested 'bin\java.exe') -PathType Leaf)) {
            throw "Java executable not found under -JavaHome '$Requested'."
        }
        return (Resolve-Path -LiteralPath $Requested).Path
    }

    $candidates = @($env:JAVA_HOME)
    $candidates += @(Get-ChildItem -LiteralPath (Join-Path $env:ProgramFiles 'Java') -Directory -ErrorAction SilentlyContinue |
        Sort-Object @{Expression = { $_.Name -notmatch '^(open)?jdk-21(\D|$)' }}, Name |
        Select-Object -ExpandProperty FullName)
    foreach ($candidate in $candidates) {
        if (!$candidate -or !(Test-Path -LiteralPath (Join-Path $candidate 'bin\javac.exe') -PathType Leaf) -or
            !(Test-Path -LiteralPath (Join-Path $candidate 'bin\java.exe') -PathType Leaf)) { continue }
        $release = Get-Content -LiteralPath (Join-Path $candidate 'release') -Raw -ErrorAction SilentlyContinue
        if ($release -match '(?m)^JAVA_VERSION="(\d+)' -and [int] $Matches[1] -ge 21) {
            return (Resolve-Path -LiteralPath $candidate).Path
        }
    }
    throw "Could not locate JDK 21 or newer. Pass its installation directory with -JavaHome."
}

if ($MinecraftVersion -eq "26.1.2") {
    if ($Loader -ne "neoforge") { throw "Minecraft 26.1.2 requires -Loader neoforge" }
    $GradleProject = ":26.1.2-neoforge"
    $McVersion = "26.1.2"
    $ClientLaunchTarget = "clientRun"
    $RunDir = Join-Path $RepoRoot "versions/26.1.2-neoforge/run"
    if (-not $World) { $World = "port-test" }
} elseif ($Loader -eq "forge") {
    $GradleProject = ":1.20.1-forge"
    $McVersion = "1.20.1"
    $ClientLaunchTarget = "forgeclientuserdev"
    # 1.20.1-forge is the active Stonecutter version, so Loom points it at the shared run dir.
    $RunDir = Join-Path $RepoRoot "run"
    if (-not $World) { $World = "sstt" }
} else {
    $GradleProject = ":1.21.1-neoforge"
    $McVersion = "1.21.1"
    $ClientLaunchTarget = "forgeclientdev"
    $RunDir = Join-Path $RepoRoot "versions\1.21.1-neoforge\run"
    if (-not $World) { $World = "v121" }
}

if ($MinecraftVersion -and $MinecraftVersion -ne $McVersion) {
    throw "Selected loader does not support Minecraft $MinecraftVersion"
}
if ($ReloadDuringIndex) { $RequireSidebar = $true }
if ($RunDirectory) {
    $RunDir = [System.IO.Path]::GetFullPath((Join-Path $RepoRoot $RunDirectory))
    if (!$RunDir.StartsWith($RepoRoot + [System.IO.Path]::DirectorySeparatorChar, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw 'Compatibility test run directory must stay inside the workspace'
    }
}

# Check the launcher before touching the test config or previous logs.
$JavaHome = Resolve-CompatJavaHome $JavaHome
$ConfigPath = Join-Path $RunDir "config\justenoughthreads-client.toml"
$RunLogPath = Join-Path $RunDir "logs\latest.log"
$RunDebugLogPath = Join-Path $RunDir "logs\debug.log"
$OutDir = Join-Path $RepoRoot "build\benchmarks\jei-compat"
$Tag = "$Loader-" + $(if ($JeiVersion) { $JeiVersion } else { "default" })
if ($McVersion -eq "26.1.2") { $Tag = "$McVersion-$Tag" }
if ($Label) { $Tag += ".$Label" }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Stop-ProcessTree($ProcessId) {
    foreach ($child in @(Get-CimInstance Win32_Process -Filter "ParentProcessId = $ProcessId" -ErrorAction SilentlyContinue)) {
        Stop-ProcessTree -ProcessId $child.ProcessId
    }
    try { Stop-Process -Id $ProcessId -Force -ErrorAction Stop } catch { }
}

function Get-DescendantProcesses($ProcessId) {
    foreach ($child in @(Get-CimInstance Win32_Process -Filter "ParentProcessId = $ProcessId" -ErrorAction SilentlyContinue)) {
        $child
        Get-DescendantProcesses -ProcessId $child.ProcessId
    }
}

function Read-LogShared($Path) {
    if (!(Test-Path $Path)) { return "" }
    try {
        $stream = [System.IO.File]::Open((Resolve-Path $Path).Path, 'Open', 'Read', 'ReadWrite')
        try {
            $reader = New-Object System.IO.StreamReader($stream)
            try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
        } finally { $stream.Dispose() }
    } catch [System.IO.IOException] { return "" }
}

function Get-JeiRuntimeJarName($Text) {
    $matches = [regex]::Matches($Text, '(?m)Found mod file "?(?<jar>[^"\r\n]*?jei[^"\r\n]*?\.jar)')
    if ($matches.Count -eq 0) {
        $newPath = Get-JeiRuntimeJarPath $Text
        if ($newPath) { return [IO.Path]::GetFileName($newPath) }
        return ""
    }
    return $matches[$matches.Count - 1].Groups['jar'].Value.Trim()
}

function Get-JeiRuntimeJarPath($Text) {
    $matches = [regex]::Matches($Text, '(?m)Generating PackInfo named mod:jei for mod file (?<path>.+?\.jar)\r?$')
    if ($matches.Count -eq 0) {
        $matches = [regex]::Matches(
            $Text,
            '(?m)Found META-INF/neoforge\.mods\.toml mod of type null: (?<path>.+?[\\/]jei-[^\r\n]*?\.jar)\r?$'
        )
    }
    if ($matches.Count -eq 0) {
        $matches = [regex]::Matches($Text, '(?m)^\s*- jei \(jar\((?<path>.+?\.jar)\)\)')
    }
    if ($matches.Count -eq 0) { return "" }
    return $matches[$matches.Count - 1].Groups['path'].Value.Trim()
}

function Test-ZipEntry($Path, $EntryName) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try { return $null -ne $archive.GetEntry($EntryName) } finally { $archive.Dispose() }
}

function Test-JeiSearchRuntime($Path) {
    if (Test-ZipEntry $Path 'mezz/jei/common/search/LuceneSearchStorage.class') {
        return (Test-ZipEntry $Path 'mezz/jei/modshade/org/apache/lucene/index/IndexWriter.class')
    }
    if (Test-ZipEntry $Path 'mezz/jei/common/search/BakedSubstringIndexSearchStorage.class') {
        return (Test-ZipEntry $Path 'mezz/jei/modshade/net/mezzdev/bakedsubstring/BakedSubstringIndex.class')
    }
    return (Test-ZipEntry $Path 'mezz/jei/core/search/suffixtree/GeneralizedSuffixTree.class')
}

if (-not $KeepConfig) {
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $ConfigPath) | Out-Null
    $configText = "[general]`r`nenabled = true`r`n"
    if ($ReloadDuringIndex) { $configText += "[async]`r`ningredientFilterBudgetMs = 1`r`ningredientFilterChunkSize = 50`r`n" }
    [System.IO.File]::WriteAllText($ConfigPath, $configText, $utf8NoBom)
}

for ($attempt = 0; $attempt -lt 60 -and (Test-Path $RunLogPath); $attempt++) {
    try { Remove-Item $RunLogPath -Force -ErrorAction Stop } catch { Start-Sleep -Milliseconds 500 }
}
if (Test-Path $RunLogPath) { throw "$RunLogPath is still locked; a previous client has not exited" }
if (Test-Path $RunDebugLogPath) { Remove-Item $RunDebugLogPath -Force }

$oldJavaHome = $env:JAVA_HOME
$oldPath = $env:Path
$process = $null
$status = "timeout"
$loaderFailurePattern = 'Missing or unsupported mandatory dependencies:|Failed to start FML:|ModLoadingException: Loading errors encountered'
$runtimeFailurePattern = 'Caught an error from mod plugin:|JEI failed to start|Mixin apply failed|MixinApplyError|InvalidInjectionException|InjectionError|NoSuchMethodError|NoClassDefFoundError|ClassMetadataNotFoundException|IncompatibleClassChangeError|AbstractMethodError|IllegalAccessError|VerifyError|keeping the original recipe'
$stopwatch = [System.Diagnostics.Stopwatch]::StartNew()

try {
    $env:JAVA_HOME = $JavaHome
    $env:Path = "$JavaHome\bin;$oldPath"

    if ($McVersion -eq "26.1.2") {
        $gradleArgs = "--no-daemon $GradleProject`:runClient `"-PcompatTest.world=$World`""
    } else {
        $gradleArgs = "--no-daemon $GradleProject`:runClient --args=`"--quickPlaySingleplayer $World`""
    }
    if ($RequireSidebar) { $gradleArgs += ' "-PcompatTest.benchmark=true"' }
    if ($ReloadDuringIndex) { $gradleArgs += ' "-PcompatTest.reloadDuringIndex=true"' }
    if ($RunDirectory) {
        $gradleArgs += " `"-PcompatTest.runDirectory.$McVersion=$RunDir`""
    }
    if ($JeiVersion) { $gradleArgs += " -Pjei.runtime.$McVersion=$JeiVersion" }
    if ($Loader -eq "neoforge" -and $NeoForgeVersion) {
        $gradleArgs += " -Pneoforge.runtime.$McVersion=$NeoForgeVersion"
    }
    if ($Loader -eq "neoforge" -and $MezzConfigVersion) {
        $gradleArgs += " -PmezzConfig.runtime.$McVersion=$MezzConfigVersion"
    }
    if ($RuntimeModJars.Count -gt 0) {
        $resolvedModJars = $RuntimeModJars | ForEach-Object { (Resolve-Path $_).Path }
        $gradleArgs += " `"-PcompatTest.runtimeModJars.$McVersion=$($resolvedModJars -join ',')`""
    }

    Write-Host "running $Loader client (JEI $(if ($JeiVersion) { $JeiVersion } else { 'default' }), world '$World'), auto-exit within $TimeoutSeconds s ..."
    $process = Start-Process -FilePath (Join-Path $RepoRoot 'gradlew.bat') `
        -ArgumentList $gradleArgs -WorkingDirectory $RepoRoot -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $OutDir "$Tag.stdout.log") `
        -RedirectStandardError (Join-Path $OutDir "$Tag.stderr.log")

    $hardDeadline = [DateTime]::UtcNow.AddSeconds($TimeoutSeconds)
    while ([DateTime]::UtcNow -lt $hardDeadline) {
        if ($process.HasExited) {
            $finalText = Read-LogShared $RunLogPath
            if ($RequireSidebar -and $finalText -match 'Starting JEI took' -and
                $finalText -match 'JET benchmark sidebar drawn:' -and $finalText -match 'JET benchmark complete: queries=120' -and
                (!$RequireTooltipShadow -or $finalText -match 'JEI tooltip shadow passed:') -and
                (!$RequireTooltipIndex -or ($finalText -match 'JEI tooltip optimized validation passed:' -and
                    $finalText -match 'JEI tooltip filter published on client thread:'))) {
                $status = "jei-started"
            } else { $status = "process-exited" }
            break
        }

        $text = Read-LogShared $RunLogPath
        if ($text -match $loaderFailurePattern) {
            # A loader error screen can stay open indefinitely without ever starting JEI.
            $status = "loader-error"
            break
        }
        if ($text -match $runtimeFailurePattern) {
            $status = "runtime-error"
            break
        }
        if ($text -match '(?m)Found mod file [^\r\n]*jei[^\r\n]*-unshaded\.jar') {
            $status = "invalid-jei-runtime"
            break
        }
        if ($RequireTooltipShadow -and $text -match 'JEI tooltip shadow (stopped|skipped|disabled)') {
            $status = "tooltip-shadow-failed"
            break
        }
        if ($RequireTooltipIndex -and $text -match 'JEI tooltip index bypass|JEI tooltip indexing fell back|JEI tooltip shadow disabled') {
            $status = "tooltip-index-failed"
            break
        }
        if ($RequireTooltipIndex -and $text -match 'Starting JEI took' -and
            $text -notmatch 'JEI tooltip filter published on client thread:') {
            $status = "tooltip-index-not-built"
            break
        }
        if ($text -match "Starting JEI took" -and (!$RequireTooltipShadow -or $text -match 'JEI tooltip shadow passed:') -and
            (!$RequireTooltipIndex -or ($text -match 'JEI tooltip optimized validation passed:' -and $text -match 'JEI tooltip filter published on client thread:')) -and
            (!$RequireSidebar -or ($text -match 'JET benchmark sidebar drawn:' -and $text -match 'JET benchmark complete: queries=120'))) {
            $status = "jei-started"
            $wait = [DateTime]::UtcNow.AddSeconds($PostJeiWaitSeconds)
            if ($wait -gt $hardDeadline) { $wait = $hardDeadline }
            while (!$process.HasExited -and [DateTime]::UtcNow -lt $wait) { [void] $process.WaitForExit(500) }
            break
        }
        if ($text -match "---- Minecraft Crash Report ----|Failed to complete lifecycle event|Crash report saved to") {
            $status = "crashed"
            break
        }

        [void] $process.WaitForExit(1000)
    }
} finally {
    if ($null -ne $process -and !$process.HasExited) {
        if ($status -eq "timeout") {
            $javaProcess = Get-DescendantProcesses -ProcessId $process.Id |
                Where-Object { $_.Name -eq "java.exe" -and $_.CommandLine -like "*$ClientLaunchTarget*" } |
                Select-Object -First 1
            $jcmd = Join-Path $JavaHome "bin\jcmd.exe"
            if ($null -ne $javaProcess -and (Test-Path $jcmd)) {
                $threadDumpPath = Join-Path $OutDir "$Tag.thread-dump.txt"
                & $jcmd $javaProcess.ProcessId Thread.print -l | Out-File $threadDumpPath -Encoding utf8
                Write-Host "timeout thread dump: $threadDumpPath"
            }
        }
        Stop-ProcessTree -ProcessId $process.Id
        [void] $process.WaitForExit(20000)
    }
    if (Test-Path $RunLogPath) { Copy-Item $RunLogPath (Join-Path $OutDir "$Tag.latest.log") -Force }
    if (Test-Path $RunDebugLogPath) { Copy-Item $RunDebugLogPath (Join-Path $OutDir "$Tag.debug.log") -Force }
    $env:JAVA_HOME = $oldJavaHome
    $env:Path = $oldPath
}

$CapturedLogPath = Join-Path $OutDir "$Tag.latest.log"
$CapturedDebugLogPath = Join-Path $OutDir "$Tag.debug.log"
# A failed Gradle launch can leave only a previous run's archived logs under the same label.
$capturedLog = if (Test-Path -LiteralPath $RunLogPath) { Read-LogShared $CapturedLogPath } else { "" }
$capturedDebugLog = if (Test-Path -LiteralPath $RunDebugLogPath) { Read-LogShared $CapturedDebugLogPath } else { "" }
$runtimeJarName = Get-JeiRuntimeJarName $capturedLog
$runtimeJarPath = Get-JeiRuntimeJarPath $capturedDebugLog
$runtimeValidationError = ""

if ($capturedLog -match $loaderFailurePattern) {
    $status = "loader-error"
    $dependency = [regex]::Match($capturedLog, '(?im)^[ \t]*(Mod ID:[^\r\n]*Requested by:[^\r\n]*Expected range:[^\r\n]*)')
    $reason = if ($dependency.Success) { $dependency.Groups[1].Value } else { "See the loader errors" }
    $runtimeValidationError = "Mod loading failed before JEI could start. $reason ($CapturedLogPath)"
} elseif ($status -eq "jei-started" -and $ReloadDuringIndex -and $capturedLog -notmatch 'JET benchmark index verified:') {
    $status = "index-unverified"
    $runtimeValidationError = "The resource reload did not verify the published index in $CapturedLogPath"
} elseif ($status -eq "jei-started" -and $capturedLog -match $runtimeFailurePattern) {
    $status = "runtime-error"
    $runtimeValidationError = "JEI reported completion after a plugin, Mixin, or linkage failure; inspect $CapturedLogPath"
} elseif ($runtimeJarName -match '-unshaded\.jar$') {
    $status = "invalid-jei-runtime"
    $runtimeValidationError = "Standalone compatibility run resolved incomplete JEI artifact: $runtimeJarName"
} elseif ($status -eq "jei-started" -and $JeiVersion) {
    if (!$runtimeJarName) {
        $status = "invalid-jei-runtime"
        $runtimeValidationError = "JEI runtime artifact could not be identified in $CapturedLogPath"
    } elseif ($JeiVersion -match '^\d+(\.\d+)+$' -and !$runtimeJarName.EndsWith("-$JeiVersion.jar")) {
        $status = "invalid-jei-runtime"
        $runtimeValidationError = "Expected JEI $JeiVersion, but loaded $runtimeJarName"
    } elseif (!$runtimeJarPath -or !(Test-Path $runtimeJarPath)) {
        $status = "invalid-jei-runtime"
        $runtimeValidationError = "JEI runtime artifact path could not be verified from $CapturedDebugLogPath"
    } elseif ($Loader -eq "forge" -and $McVersion -eq "1.20.1" -and
        !(Test-JeiSearchRuntime $runtimeJarPath)) {
        $status = "invalid-jei-runtime"
        $runtimeValidationError = "JEI runtime artifact is missing its search implementation or required shaded dependency: $runtimeJarPath"
    }
}

if ($runtimeJarPath -and (Test-Path $runtimeJarPath)) {
    $artifactSha256 = (Get-FileHash $runtimeJarPath -Algorithm SHA256).Hash
    $configSha256 = if (Test-Path $ConfigPath) {
        (Get-FileHash $ConfigPath -Algorithm SHA256).Hash
    } else {
        ""
    }
    @(
        "loader=$Loader"
        "minecraft=$McVersion"
        "requestedJei=$(if ($JeiVersion) { $JeiVersion } else { 'default' })"
        "requestedNeoForge=$(if ($NeoForgeVersion) { $NeoForgeVersion } else { 'default' })"
        "requestedMezzConfig=$(if ($MezzConfigVersion) { $MezzConfigVersion } else { 'default' })"
        "runtimeJar=$runtimeJarName"
        "runtimePath=$runtimeJarPath"
        "runtimeSha256=$artifactSha256"
        "configSha256=$configSha256"
        "javaHome=$JavaHome"
    ) | Set-Content (Join-Path $OutDir "$Tag.runtime.txt") -Encoding UTF8
}

Write-Host ("loader={0} jei={1} status={2} seconds={3} log={4}" -f `
    $Loader, $(if ($JeiVersion) { $JeiVersion } else { "default" }), $status,
    [int] $stopwatch.Elapsed.TotalSeconds, (Join-Path $OutDir "$Tag.latest.log"))

if ($runtimeValidationError) { Write-Error $runtimeValidationError }
if ($status -ne "jei-started") { exit 1 }
