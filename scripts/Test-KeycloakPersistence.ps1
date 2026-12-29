param([string]$Project = 'safepay-validation', [string]$KeycloakUrl = 'http://localhost:28099')
$ErrorActionPreference = 'Stop'
if ($Project -notmatch '^safepay-validation[a-z0-9-]*$') { throw 'Projet isole uniquement' }
$repo = Split-Path $PSScriptRoot -Parent
$realm = Get-Content (Join-Path $repo 'Backend/microservices/user-service/keycloak/SafePay-realm.json') -Raw | ConvertFrom-Json
$oauth = $realm.clients | Where-Object clientId -eq 'user-service'
function Claims([string]$Account) {
    $user = $realm.users | Where-Object username -eq $Account
    $response = Invoke-RestMethod "$KeycloakUrl/realms/SafePay/protocol/openid-connect/token" -Method Post -Body @{
        grant_type='password'; client_id=$oauth.clientId; client_secret=$oauth.secret
        username=$user.username; password=$user.credentials[0].value
    } -TimeoutSec 10
    $part = $response.access_token.Split('.')[1].Replace('-', '+').Replace('_', '/')
    $part = $part.PadRight($part.Length + (4 - $part.Length % 4) % 4, '=')
    $claims = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($part)) | ConvertFrom-Json
    return @{sub=$claims.sub; roles=(@($claims.realm_access.roles) | Sort-Object) -join ','}
}
$accounts = @('client@safepay.tn', 'analyste@safepay.tn', 'admin@safepay.tn', 'receiver@safepay.tn')
$before = @{}
foreach ($account in $accounts) { $before[$account] = Claims $account }
docker restart "$Project-keycloak" | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Redemarrage Keycloak impossible' }
$ready = $false
foreach ($i in 1..45) {
    $health = docker inspect "$Project-keycloak" --format '{{.State.Health.Status}}'
    if ($health -eq 'healthy') { $ready=$true; break }
    Start-Sleep -Seconds 2
}
if (!$ready) { throw 'Keycloak ne redemarre pas' }
foreach ($account in $accounts) {
    $after = Claims $account
    if ($after.sub -ne $before[$account].sub -or $after.roles -ne $before[$account].roles) {
        throw "Identite ou roles modifies pour $account"
    }
}
Write-Output 'Keycloak : 4 identites et leurs roles conserves apres redemarrage ; nouvelles connexions OK'
