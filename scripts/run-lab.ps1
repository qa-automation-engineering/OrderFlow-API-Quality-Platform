param([ValidateSet('smoke','standard','full','reliability')][string]$Profile='standard')
$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$root=(Get-Location).Path
if(!(Get-Command docker -ErrorAction SilentlyContinue) -or !(Get-Command mvn -ErrorAction SilentlyContinue)){throw 'Docker and Maven are required'}
& "$PSScriptRoot\init-env.ps1"
foreach($line in Get-Content '.env') { if($line -match '^([A-Z_]+)=([0-9a-f]{48})$'){ [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process') } }
$groups=@{smoke='smoke';standard='functional,integration,contract,auth';full='functional,integration,contract,e2e,async,data,resilience,auth';reliability='resilience'}[$Profile]
$out=Join-Path $root "reports\lab-$Profile";New-Item -ItemType Directory -Force $out | Out-Null
try {
    docker compose down --volumes --remove-orphans; if($LASTEXITCODE -ne 0){throw 'Initial teardown failed'}
    docker compose up --build -d --wait --wait-timeout 240; if($LASTEXITCODE -ne 0){throw 'Lab startup failed'}
    mvn -B -ntp -pl tests -am clean verify "-Dorderflow.groups=$groups" "-Dorderflow.project=$root"; if($LASTEXITCODE -ne 0){throw 'Test execution failed'}
    if($Profile -in @("standard","full")) { mvn -B -ntp -pl contracts/pact -am verify -Ppact-provider; if($LASTEXITCODE -ne 0){throw "Pact verification failed"} }
} finally {
    docker compose ps | Out-File (Join-Path $out 'compose-ps.txt')
    docker compose logs --no-color | Out-File (Join-Path $out 'compose.log')
    if(Test-Path 'tests\target\failsafe-reports'){Copy-Item 'tests\target\failsafe-reports\*' $out -Recurse -Force}
    if(Test-Path 'tests\target\scenario-results.json'){Copy-Item 'tests\target\scenario-results.json' $out -Force}
    if(Test-Path 'tests\target\allure-results'){Copy-Item 'tests\target\allure-results' $out -Recurse -Force}
    docker compose down --volumes --remove-orphans
}
