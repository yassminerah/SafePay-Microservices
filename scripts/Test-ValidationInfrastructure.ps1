param(
    [string]$Project = 'safepay-validation',
    [string]$BaseUrl = 'http://localhost:28090',
    [string]$KeycloakUrl = 'http://localhost:28099'
)
$ErrorActionPreference = 'Stop'
if ($Project -notmatch '^safepay-validation[a-z0-9-]*$') { throw 'Utiliser uniquement un projet de validation.' }
$repo = Split-Path $PSScriptRoot -Parent
$realm = Get-Content (Join-Path $repo 'Backend/microservices/user-service/keycloak/SafePay-realm.json') -Raw | ConvertFrom-Json
$oauthClient = $realm.clients | Where-Object clientId -eq 'user-service'
function Token([string]$Account) {
    $user = $realm.users | Where-Object username -eq $Account
    $response = Invoke-RestMethod "$KeycloakUrl/realms/SafePay/protocol/openid-connect/token" -Method Post -Body @{
        grant_type='password'; client_id=$oauthClient.clientId; client_secret=$oauthClient.secret
        username=$user.username; password=$user.credentials[0].value
    } -TimeoutSec 10
    if (!$response.access_token) { throw 'Jeton absent' }
    return @{ Authorization="Bearer $($response.access_token)" }
}
function Expect([string]$Path, [int]$Code, [hashtable]$Headers = @{}) {
    $response = Invoke-WebRequest "$BaseUrl$Path" -Headers $Headers -SkipHttpErrorCheck -TimeoutSec 12
    if ($response.StatusCode -ne $Code) { throw "$Path attendu $Code obtenu $($response.StatusCode)" }
    Write-Output "$Code $Path"
}
$client = Token 'client@safepay.tn'
$admin = Token 'admin@safepay.tn'
$analyst = Token 'analyste@safepay.tn'
$userProfile = Invoke-RestMethod "$BaseUrl/api/users/me" -Headers $client
Expect '/api/users/me' 401
Expect '/api/admin/users' 403 $client
Expect '/api/admin/fraud/alerts' 403 $client
Expect '/api/admin/users' 200 $admin
Expect '/api/admin/fraud/alerts' 200 $analyst
Expect "/api/wallets/me?userId=$($userProfile.id)" 200 $client
Expect "/api/payments?userId=$($userProfile.id)" 200 $client
Expect '/api/cards' 200 $client
Expect '/api/fraud/alerts/me' 200 $client
Expect '/swagger-ui.html' 200
foreach ($service in @('user','wallet','payment','card','fraud')) {
    Expect "/v3/api-docs/services/$service" 200
}
$before = Invoke-RestMethod "$BaseUrl/api/admin/users" -Headers $admin
$phone = $userProfile.phoneNumber
$marker = '+21629001234'
$null = Invoke-RestMethod "$BaseUrl/api/users/me" -Headers $client -Method Patch -ContentType application/json -Body (
    @{phoneNumber=$marker} | ConvertTo-Json
)
try {
    docker restart "$Project-user-service" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Redemarrage User impossible' }
    $ready = $false
    foreach ($i in 1..60) {
        try {
            $state = docker inspect "$Project-user-service" --format '{{.State.Health.Status}}'
            if ($state -eq 'healthy') { $ready=$true; break }
        } catch {}
        Start-Sleep -Seconds 2
    }
    if (!$ready) { throw 'User non disponible apres redemarrage' }
    $direct = 'http://localhost:28086'
    $after = Invoke-RestMethod "$direct/api/users/me" -Headers $client
    if ($after.id -ne $userProfile.id -or $after.keycloakId -ne $userProfile.keycloakId -or $after.phoneNumber -ne $marker) {
        throw 'Persistance User non conforme'
    }
    Write-Output 'Persistance apres redemarrage User OK'
    docker restart "$Project-user-mysql" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Redemarrage MySQL impossible' }
    $persisted = $false
    foreach ($i in 1..60) {
        try {
            $after = Invoke-RestMethod "$direct/api/users/me" -Headers $client -TimeoutSec 4
            if ($after.phoneNumber -eq $marker) { $persisted=$true; break }
        } catch {}
        Start-Sleep -Seconds 2
    }
    if (!$persisted) { throw 'Persistance apres redemarrage MySQL non conforme' }
    Write-Output 'Persistance apres redemarrage MySQL OK'
} finally {
    $null = Invoke-RestMethod 'http://localhost:28086/api/users/me' -Headers $client -Method Patch -ContentType application/json -Body (
        @{phoneNumber=$phone} | ConvertTo-Json
    )
}
$afterUsers = Invoke-RestMethod 'http://localhost:28086/api/admin/users' -Headers $admin
if (@($before).Count -ne @($afterUsers).Count) { throw 'Nombre de profils modifie' }
Write-Output 'Profils et identifiants conserves'
