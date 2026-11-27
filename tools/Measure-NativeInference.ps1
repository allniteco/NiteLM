param(
    [Parameter(Mandatory)][string]$Model,
    [string]$Serial,
    [string]$OutputPath,
    [switch]$Offline,
    [switch]$Stress
)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
$deviceArgs = @()
if ($Serial) { $deviceArgs = @('-s', $Serial) }
function Invoke-Device {
    & $adb @deviceArgs @args
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $args" }
}
$expected = 'bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517'
if ((Get-FileHash -LiteralPath $Model).Hash -ne $expected) { throw 'Reference model SHA-256 mismatch' }
$package = 'com.allniteco.nitelm'
$staging = '/data/local/tmp/nitelm-phase2-fixture.gguf'
$privateFile = 'files/phase2-fixture.gguf'
$airplane = (Invoke-Device shell settings get global airplane_mode_on).Trim()
$changedConnectivity = $false
$changedWifi = $false
$wifi = (Invoke-Device shell settings get global wifi_on).Trim()
try {
    Invoke-Device push $Model $staging
    Invoke-Device shell "run-as $package mkdir -p files"
    Invoke-Device shell "run-as $package cp $staging $privateFile"
    if ($Offline -and $airplane -ne '1') {
        Invoke-Device shell cmd connectivity airplane-mode enable
        $changedConnectivity = $true
    }
    if ($Offline) {
        if ($wifi -eq '1') {
            Invoke-Device shell svc wifi disable
            $changedWifi = $true
        }
        Invoke-Device shell settings get global airplane_mode_on
        $routes = @(Invoke-Device shell ip route) + @(Invoke-Device shell ip -6 route)
        $routes | Write-Output
        for ($attempt = 0; $attempt -lt 10; $attempt++) {
            $defaultNetwork = Invoke-Device shell dumpsys connectivity | Select-String '^Active default network:'
            if ($defaultNetwork -match 'Active default network: none') { break }
            Start-Sleep -Milliseconds 500
        }
        $defaultNetwork | Write-Output
        if ($routes -match '^default ' -or $defaultNetwork -notmatch 'Active default network: none') {
            throw 'A network default route is still present'
        }
    }
    Invoke-Device shell am force-stop $package
    Invoke-Device shell "run-as $package rm -f files/phase2-benchmark.json"
    $stressValue = if ($Stress) { "true" } else { "false" }
    $output = Invoke-Device shell am instrument -w -r -e stress $stressValue -e class "$package.NativeInferenceTest#realModelLifecycle" "$package.test/androidx.test.runner.AndroidJUnitRunner"
    $output | Write-Output
    $json = Invoke-Device shell "run-as $package cat files/phase2-benchmark.json"
    if (!$OutputPath) {
        $name = if ($Stress) { 'PHASE_2_STRESS_RAW.json' } else { 'PHASE_2_BENCHMARK_RAW.json' }
        $OutputPath = Join-Path $PSScriptRoot "../docs/$name"
    }
    $json | Set-Content -Encoding utf8 $OutputPath
    if ($output -match 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_STATUS_CODE: -[12]' -or
        ($output -join "`n") -notmatch 'OK \(1 test\)') { throw 'Native inference instrumentation did not pass' }
} finally {
    if ($changedConnectivity) { Invoke-Device shell cmd connectivity airplane-mode disable }
    if ($changedWifi) { Invoke-Device shell svc wifi enable }
    Invoke-Device shell rm -f $staging
    Invoke-Device shell "run-as $package rm -f $privateFile"
}
