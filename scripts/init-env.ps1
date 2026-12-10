$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
if(Test-Path '.env') { Write-Output '.env already exists; not overwriting'; exit 0 }
$keys = @('POSTGRES_PASSWORD','DB_ORDER_PASSWORD','DB_INVENTORY_PASSWORD','DB_PAYMENT_PASSWORD','DB_DELIVERY_PASSWORD','DB_NOTIFICATION_PASSWORD','DB_READER_PASSWORD','ALICE_PASSWORD','BOB_PASSWORD','OPS_PASSWORD','GRAFANA_PASSWORD')
$generator=[System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $lines=foreach($key in $keys){ $bytes=New-Object byte[] 24; $generator.GetBytes($bytes); "$key=$([BitConverter]::ToString($bytes).Replace('-','').ToLowerInvariant())" }; [IO.File]::WriteAllLines((Join-Path (Get-Location) '.env'),$lines,[Text.Encoding]::ASCII) } finally { $generator.Dispose() }
