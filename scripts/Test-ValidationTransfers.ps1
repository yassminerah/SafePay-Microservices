param([string]$BaseUrl = 'http://localhost:28090', [string]$KeycloakUrl = 'http://localhost:28099')
$ErrorActionPreference = 'Stop'
if ($BaseUrl -ne 'http://localhost:28090' -or $KeycloakUrl -ne 'http://localhost:28099') {
    throw 'Ce test cree des donnees et est reserve a la copie isolee.'
}
$repo = Split-Path $PSScriptRoot -Parent
$realm = Get-Content (Join-Path $repo 'Backend/microservices/user-service/keycloak/SafePay-realm.json') -Raw | ConvertFrom-Json
$oauth = $realm.clients | Where-Object clientId -eq 'user-service'
function Session([string]$Account) {
    $user = $realm.users | Where-Object username -eq $Account
    $token = Invoke-RestMethod "$KeycloakUrl/realms/SafePay/protocol/openid-connect/token" -Method Post -Body @{
        grant_type='password'; client_id=$oauth.clientId; client_secret=$oauth.secret
        username=$user.username; password=$user.credentials[0].value
    }
    return @{Authorization="Bearer $($token.access_token)"}
}
function Wallet([hashtable]$Headers) {
    $userProfile = Invoke-RestMethod "$BaseUrl/api/users/me" -Headers $Headers
    $list = Invoke-RestMethod "$BaseUrl/api/wallets/me?userId=$($userProfile.id)" -Headers $Headers
    $wallet = $list | Where-Object currency -eq TND | Select-Object -First 1
    if (!$wallet) {
        $wallet = Invoke-RestMethod "$BaseUrl/api/wallets" -Headers $Headers -Method Post -ContentType application/json -Body (
            @{userId=$userProfile.id; currency='TND'} | ConvertTo-Json
        )
    }
    return @{profile=$userProfile; wallet=$wallet}
}
$client = Session 'client@safepay.tn'
$receiver = Session 'receiver@safepay.tn'
$source = Wallet $client
$target = Wallet $receiver
$funded = Invoke-RestMethod "$BaseUrl/api/wallets/$($source.wallet.id)/top-up" -Headers $client -Method Post -ContentType application/json -Body (
    @{operationId=[guid]::NewGuid().ToString(); amount=20} | ConvertTo-Json
)
$startTarget = Invoke-RestMethod "$BaseUrl/api/wallets/$($target.wallet.id)/balance" -Headers $receiver
$payload = @{
    userId=$source.profile.id; sourceWalletId=$source.wallet.id; destinationWalletId=$target.wallet.id
    paymentType='TRANSFER'; amount=1; currency='TND'; country='TN'; deviceId='validation-device-001'
    idempotencyKey=[guid]::NewGuid().ToString()
} | ConvertTo-Json
$paid = Invoke-RestMethod "$BaseUrl/api/transfers" -Headers $client -Method Post -ContentType application/json -Body $payload
if ($paid.status -ne 'COMPLETED') { throw "Statut inattendu : $($paid.status)" }
$replayed = Invoke-RestMethod "$BaseUrl/api/transfers" -Headers $client -Method Post -ContentType application/json -Body $payload
if ($replayed.id -ne $paid.id) { throw 'Identite du paiement non conservee au rejeu' }
$endSource = Invoke-RestMethod "$BaseUrl/api/wallets/$($source.wallet.id)/balance" -Headers $client
$endTarget = Invoke-RestMethod "$BaseUrl/api/wallets/$($target.wallet.id)/balance" -Headers $receiver
if ([decimal]$endSource.balance -ne ([decimal]$funded.balance - 1) -or
    [decimal]$endTarget.balance -ne ([decimal]$startTarget.balance + 1)) { throw 'Soldes incoherents ou double debit' }
Write-Output 'Transfert 1 TND COMPLETED ; controles User/Fraud/Wallet avec JWT ; rejeu sans double debit OK'
$other = Invoke-WebRequest "$BaseUrl/api/wallets/$($target.wallet.id)/balance" -Headers $client -SkipHttpErrorCheck
if ($other.StatusCode -ne 403) { throw 'Acces au portefeuille tiers non refuse' }
Write-Output '403 consultation du portefeuille du destinataire par le client'
