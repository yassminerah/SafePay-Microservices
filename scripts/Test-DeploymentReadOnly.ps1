param(
    [string]$BaseUrl = 'http://localhost:18090',
    [string]$KeycloakUrl = 'http://localhost:8099',
    [string]$UserUrl = 'http://localhost:18086',
    [string]$EurekaUrl = 'http://localhost:18761',
    [string]$FrontendUrl = 'http://localhost:4200'
)
# Comptes de demonstration du realm local ; aucune operation financiere n'est creee.
$ErrorActionPreference='Stop'
$repo = Split-Path $PSScriptRoot -Parent
$r=Get-Content (Join-Path $repo 'Backend/microservices/user-service/keycloak/SafePay-realm.json') -Raw|ConvertFrom-Json
$o=$r.clients|Where-Object clientId -eq 'user-service'
function Headers($account) {
$u=$r.users|Where-Object username -eq $account
$t=Invoke-RestMethod "$KeycloakUrl/realms/SafePay/protocol/openid-connect/token" -Method Post -Body @{grant_type='password';client_id=$o.clientId;client_secret=$o.secret;username=$u.username;password=$u.credentials[0].value}
return @{Authorization="Bearer $($t.access_token)"}
}
function Check($path,$code,$headers=@{}) {
$res=Invoke-WebRequest "$BaseUrl$path" -Headers $headers -SkipHttpErrorCheck -TimeoutSec 12
if($res.StatusCode -ne $code) {throw "$path attendu $code obtenu $($res.StatusCode)"}
Write-Output "$code $path"
}
$c=Headers 'client@safepay.tn'; $a=Headers 'admin@safepay.tn'; $f=Headers 'analyste@safepay.tn'
Check '/api/users/me' 401
Check '/api/users/me' 401 @{Authorization='Bearer invalid-token'}
Check '/api/admin/users' 403 $c
Check '/api/admin/fraud/alerts' 403 $c
Check '/api/admin/users' 200 $a
Check '/api/admin/fraud/alerts' 200 $f
$p=Invoke-RestMethod "$BaseUrl/api/users/me" -Headers $c
$viaFrontend=Invoke-RestMethod "$FrontendUrl/api/users/me" -Headers $c -TimeoutSec 12
if($viaFrontend.id -ne $p.id) {throw 'Profil incoherent via Nginx'}
Write-Output '200 API User via le proxy Nginx du frontend'
Check "/api/wallets/me?userId=$($p.id)" 200 $c
Check "/api/payments?userId=$($p.id)" 200 $c
Check '/api/cards' 200 $c
Check '/api/fraud/alerts/me' 200 $c
Check '/swagger-ui.html' 200
foreach($svc in @('user','wallet','payment','card','fraud')) {Check "/v3/api-docs/services/$svc" 200}
$svc=$r.clients|Where-Object clientId -eq 'wallet-service'
$t=Invoke-RestMethod "$KeycloakUrl/realms/SafePay/protocol/openid-connect/token" -Method Post -Body @{grant_type='client_credentials';client_id=$svc.clientId;client_secret=$svc.secret}
$check=Invoke-WebRequest "$UserUrl/internal/users/$($p.id)/eligibility" -Headers @{Authorization="Bearer $($t.access_token)"} -SkipHttpErrorCheck
if($check.StatusCode -ne 200) {throw 'JWT Wallet vers User refuse'}
Write-Output '200 JWT de service Wallet vers User'
$registry=Invoke-RestMethod "$EurekaUrl/eureka/apps" -Headers @{Accept='application/json'}
$names=@($registry.applications.application|ForEach-Object name)
foreach($name in @('USER-SERVICE','WALLET-SERVICE','PAYMENT-SERVICE','CARD','FRAUD-SERVICE')) {if($name -notin $names) {throw "Absent Eureka: $name"}}
Write-Output '5 domaines presents dans Eureka'
