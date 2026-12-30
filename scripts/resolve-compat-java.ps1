# Shared by the isolated JEI client and the tooltip Gradle checks.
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
