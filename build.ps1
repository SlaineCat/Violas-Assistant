param([string]$Game = (Join-Path $PSScriptRoot '..\jre'))
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    $vanilla = Join-Path $Game 'vanilla.jar'
    $desktop = Join-Path $Game 'desktop.jar'
    if (!(Test-Path -LiteralPath $vanilla)) { throw "Missing $vanilla" }
    $out = 'build/release'
    if (Test-Path -LiteralPath $out) { Remove-Item -Recurse -Force -LiteralPath $out }
    New-Item -ItemType Directory -Force -Path $out, 'build/checks', 'dist' | Out-Null
    $sources = (Get-ChildItem -LiteralPath 'src/viola' -Filter '*.java').FullName
    & javac --release 17 -encoding UTF-8 -classpath $vanilla -d $out $sources
    if ($LASTEXITCODE) { throw 'Compile failed' }
    $checks = (Get-ChildItem -LiteralPath 'tests' -File -Filter '*Checks.java').FullName
    & javac --release 17 -encoding UTF-8 -classpath "$vanilla;$out" -d build/checks $checks
    if ($LASTEXITCODE) { throw 'Test compile failed' }
    foreach ($runtime in @($vanilla, $desktop)) {
        if (Test-Path -LiteralPath $runtime) {
            Write-Host "Testing $runtime"
            & java -cp "$runtime;$out;build/checks" viola.Checks
            if ($LASTEXITCODE) { throw "Test failed: $runtime" }
            & java -cp "$runtime;$out;build/checks" viola.SectorRoundChecks
            if ($LASTEXITCODE) { throw "Sector snapshot test failed: $runtime" }
            foreach ($suite in 'WarningChecks','ProcessorRoundChecks','ErekirHealthChecks','FogSwitchChecks','TurretAmmoChecks') {
                & java -ea -cp "$runtime;$out;build/checks" "viola.$suite"
                if ($LASTEXITCODE) { throw "$suite failed: $runtime" }
            }
            foreach ($suite in 'BattleChecks','BattleStatsChecks','BattleTargetsChecks','BattleFireChecks','BattleTrafficChecks','PassageChecks','BattleForecastChecks','BattleHudChecks','BattleRouteChecks','TurretRangesChecks','TurretLayerChecks') {
                & java -ea -cp "$runtime;$out;build/checks" "viola.$suite"
                if ($LASTEXITCODE) { throw "$suite failed: $runtime" }
            }
            foreach ($suite in 'CoverageChecks','CoverageRingsChecks','CourierChecks','CourierProcessorChecks','CourierAirspaceChecks','CourierBlueprintChecks','LaunchChecks','LaunchNetworkChecks','LaunchBatchChecks','LaunchProcessorChecks','LaunchUIChecks','PlacementFadeChecks','ViolaMenuChecks','HudLanguageChecks','ChallengeBrowserChecks','ChallengeTechChecks','ChallengePreviewChecks','ChallengeDifficultyChecks','ChallengeChecks') {
                & java -ea -cp "$runtime;$out;build/checks" "viola.$suite"
                if ($LASTEXITCODE) { throw "$suite failed: $runtime" }
            }
        }
    }
    & jar --create --file dist/Violas-Assistant.jar -C $out . mod.json icon.png bundles LICENSE NOTICE
    if ($LASTEXITCODE) { throw 'Packaging failed' }
    Get-FileHash -LiteralPath dist/Violas-Assistant.jar
} finally { Pop-Location }
