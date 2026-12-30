#Requires -Version 5.1
[CmdletBinding()]
param([string] $JavaHome = "")

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'resolve-compat-java.ps1')
$JavaHome = Resolve-CompatJavaHome $JavaHome

# Use the node's actual compile classpath for the JEI and client-side fixtures.
$tasks = @(
    ':1.20.1-forge:runTooltipCaptureContextTest'
    ':1.20.1-forge:runTooltipBuildGateTest'
    ':1.20.1-forge:runTooltipSearchIndexTest'
    ':1.20.1-forge:runTooltipPipelineTest'
    ':1.20.1-forge:runTooltipUiRefreshBatchTest'
    ':1.20.1-forge:runTooltipDeferredStorageTest'
    ':1.20.1-forge:runTooltipMineColoniesAttributesTest'
)
$previousJavaHome = $env:JAVA_HOME
Push-Location -LiteralPath $root
try {
    $env:JAVA_HOME = $JavaHome
    & (Join-Path $root 'gradlew.bat') @tasks
    if ($LASTEXITCODE -ne 0) { throw 'Tooltip checks failed' }
} finally {
    $env:JAVA_HOME = $previousJavaHome
    Pop-Location
}
