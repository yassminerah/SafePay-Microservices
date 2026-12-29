param(
    [string]$BaseUrl = 'http://localhost:18086',
    [Parameter(Mandatory)][string]$Destination
)
$ErrorActionPreference = 'Stop'
# Lecture interactive : le jeton ne figure ni dans les arguments du processus ni dans le fichier de sauvegarde.
$token = Read-Host 'Jeton Bearer administrateur, sans le prefixe Bearer' -AsSecureString
$plainToken = [System.Net.NetworkCredential]::new('', $token).Password
try {
    $users = Invoke-RestMethod ($BaseUrl.TrimEnd('/') + '/api/admin/users') -Headers @{
        Authorization = "Bearer $plainToken"
    } -TimeoutSec 15
    if (@($users).Count -eq 0) { throw 'Aucun profil exporté, export annulé.' }
    @($users) | ConvertTo-Json -Depth 10 -AsArray | Set-Content -LiteralPath $Destination -Encoding utf8NoBOM
    Get-FileHash -LiteralPath $Destination -Algorithm SHA256 | Select-Object Hash, Path
    Write-Output "$(@($users).Count) profils exportés."
} finally {
    $plainToken = $null
}
