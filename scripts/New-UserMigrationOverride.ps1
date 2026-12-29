param(
    [Parameter(Mandatory)][string]$Snapshot,
    [string]$Output = '.local/user-migration.json'
)
$ErrorActionPreference = 'Stop'
$file = (Resolve-Path -LiteralPath $Snapshot).Path
$users = Get-Content -LiteralPath $file -Raw | ConvertFrom-Json
if (@($users).Count -eq 0 -or !$users[0].id) { throw 'Snapshot User invalide' }
$override = @{services=@{'user-service'=@{
    environment=@{USER_MIGRATION_FILE='/migration/users.json'; SAFEPAY_SEED_ENABLED='false'}
    volumes=@(@{type='bind'; source=$file; target='/migration/users.json'; read_only=$true})
}}}
$directory = Split-Path $Output -Parent
if ($directory) { New-Item -ItemType Directory -Path $directory -Force | Out-Null }
$override | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $Output -Encoding utf8NoBOM
Write-Output (Resolve-Path -LiteralPath $Output).Path
