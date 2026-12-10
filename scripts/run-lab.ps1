param([ValidateSet('smoke','standard','full','reliability')][string]$Profile='standard',[string]$ReportDirectory='')
$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$root=(Get-Location).Path
foreach($tool in @('docker','java','git','python')){if(!(Get-Command $tool -ErrorAction SilentlyContinue)){throw "$tool is required"}}
if(!$ReportDirectory){$ReportDirectory=Join-Path $root ("reports\lab-$Profile-"+(Get-Date).ToUniversalTime().ToString('yyyyMMddTHHmmssZ'))}
New-Item -ItemType Directory -Force $ReportDirectory | Out-Null
$out=(Resolve-Path -LiteralPath $ReportDirectory).Path
if(Get-ChildItem -LiteralPath $out -Force | Select-Object -First 1){throw "Evidence directory must be empty: $out"}
$env:COMPOSE_PROJECT_NAME='orderflow-'+[guid]::NewGuid().ToString('N').Substring(0,12)
$commit=(git rev-parse HEAD);if($LASTEXITCODE -ne 0){throw 'Git revision unavailable'}
$dirty=[bool](git status --porcelain --untracked-files=normal)
& "$PSScriptRoot\init-env.ps1"
$allowed=@('POSTGRES_PASSWORD','DB_ORDER_PASSWORD','DB_INVENTORY_PASSWORD','DB_PAYMENT_PASSWORD','DB_DELIVERY_PASSWORD','DB_NOTIFICATION_PASSWORD','DB_READER_PASSWORD','ALICE_PASSWORD','BOB_PASSWORD','OPS_PASSWORD','GRAFANA_PASSWORD')
foreach($line in Get-Content '.env'){
    if($line -match '^([A-Z_]+)=([0-9a-f]{48})$' -and $Matches[1] -in $allowed){[Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process')}
}
$groups=@{smoke='smoke';standard='functional,integration,contract,auth';full='functional,integration,contract,e2e,async,data,resilience,auth';reliability='resilience'}[$Profile]
foreach($p in @('tests\target\failsafe-reports','tests\target\allure-results','tests\target\scenario-results.json','contracts\pact\target\failsafe-reports')){if(Test-Path -LiteralPath $p){Remove-Item -LiteralPath $p -Recurse -Force}}
$started=$false;$mavenExit='not_run';$pactExit='not_run';$status=1;$begin=Get-Date
try {
    docker compose up --build -d --wait --wait-timeout 240 2>&1 | Tee-Object -FilePath (Join-Path $out 'compose-setup.log')
    if($LASTEXITCODE -ne 0){throw 'Lab startup failed'}
    $started=$true
    # Keep the actual smoke result separate from the required full run.
    if($Profile -ne 'smoke'){
        $preflight=Join-Path $out 'preflight'; New-Item -ItemType Directory -Force $preflight | Out-Null
        & .\mvnw.cmd -B -ntp -pl tests -am clean verify '-Dorderflow.groups=smoke' "-Dorderflow.project=$root" 2>&1 | Tee-Object -FilePath (Join-Path $preflight 'maven.log')
        $preflightExit=$LASTEXITCODE
        if(Test-Path 'tests\target\failsafe-reports'){Copy-Item 'tests\target\failsafe-reports\*' $preflight -Recurse -Force}
        if(Test-Path 'tests\target\scenario-results.json'){Copy-Item 'tests\target\scenario-results.json' $preflight}
        foreach($p in @('tests\target\failsafe-reports','tests\target\allure-results','tests\target\scenario-results.json')){if(Test-Path -LiteralPath $p){Remove-Item -LiteralPath $p -Recurse -Force}}
        if($preflightExit -ne 0){throw 'Real business smoke preflight failed'}
    }
    & .\mvnw.cmd -B -ntp -pl tests -am clean verify "-Dorderflow.groups=$groups" "-Dorderflow.project=$root" 2>&1 | Tee-Object -FilePath (Join-Path $out 'maven.log')
    $mavenExit=$LASTEXITCODE;if($mavenExit -ne 0){throw 'Test execution failed'}
    if($Profile -in @('standard','full')){
        & .\mvnw.cmd -B -ntp -pl contracts/pact -am verify -Ppact-provider 2>&1 | Tee-Object -FilePath (Join-Path $out 'pact-provider.log')
        $pactExit=$LASTEXITCODE;if($pactExit -ne 0){throw 'Pact verification failed'}
    }
    $status=0
} finally {
    docker compose ps 2>&1 | Out-File (Join-Path $out 'compose-ps.txt')
    docker compose logs --no-color 2>&1 | Out-File (Join-Path $out 'compose.log')
    $ids=@(docker compose ps -q);if($ids.Count -gt 0){docker stats --no-stream $ids 2>&1 | Out-File (Join-Path $out 'compose-stats.txt')}
    if($started){
        if(Test-Path 'tests\target\failsafe-reports'){Copy-Item 'tests\target\failsafe-reports\*' $out -Recurse -Force}
        if(Test-Path 'tests\target\scenario-results.json'){Copy-Item 'tests\target\scenario-results.json' $out -Force}
        if(Test-Path 'tests\target\allure-results'){Copy-Item 'tests\target\allure-results' $out -Recurse -Force}
        if(Test-Path (Join-Path $out 'allure-results')){
            python scripts/generate-allure.py $out 2>&1 | Out-File (Join-Path $out 'allure-generation.log')
            if($LASTEXITCODE -ne 0){$status=1}
        } elseif($mavenExit -eq 0){$status=1}
        python scripts/collect-observability.py $out 2>&1 | Out-File (Join-Path $out 'observability.log')
        if($LASTEXITCODE -ne 0){$status=1}
        if(Test-Path 'contracts/pact/target/failsafe-reports'){
            Copy-Item 'contracts/pact/target/failsafe-reports' (Join-Path $out 'pact-provider') -Recurse -Force
        }
        foreach($module in @('core','automation-framework')){
            $p=Join-Path $root "$module\target\site\jacoco\jacoco.xml"
            if(Test-Path $p){Copy-Item $p (Join-Path $out "jacoco-$module.xml")}
        }
    }
    docker compose down --volumes --remove-orphans 2>&1 | Out-File (Join-Path $out 'compose-teardown.log')
    if($LASTEXITCODE -ne 0){$status=1}
    $meta=@{commit=$commit;dirty=$dirty;profile=$Profile;maven_exit=$mavenExit;pact_exit=$pactExit;exit_code=$status;elapsed_seconds=[int]((Get-Date)-$begin).TotalSeconds;compose_project=$env:COMPOSE_PROJECT_NAME}
    [IO.File]::WriteAllText((Join-Path $out 'run-meta.json'),($meta|ConvertTo-Json),(New-Object Text.UTF8Encoding($false)))
}
if($status -ne 0){exit $status}
