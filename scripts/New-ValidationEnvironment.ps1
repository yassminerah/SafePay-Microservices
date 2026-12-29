param([string]$Project = 'safepay-validation')
$ErrorActionPreference = 'Stop'
if ($Project -notmatch '^safepay-validation[a-z0-9-]*$') { throw 'Nom de projet de validation invalide.' }
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $output = Join-Path $repo '.local/validation'
    New-Item -ItemType Directory -Path $output -Force | Out-Null
    $config = docker compose -f docker-compose.yml config --format json | ConvertFrom-Json -AsHashtable
    if ($LASTEXITCODE -ne 0) { throw 'Configuration Compose invalide.' }
    $config.name = $Project
    foreach ($volume in $config.volumes.Values) { $volume.Remove('name') }
    foreach ($network in $config.networks.Values) { $network.Remove('name') }
    foreach ($name in $config.services.Keys) {
        $service = $config.services[$name]
        $service.container_name = "$Project-$name"
        $service.Remove('ports')
        if ($service.build) { $service.image = "$Project/$name" + ':local' }
        if ($service.environment) {
            foreach ($key in @($service.environment.Keys)) {
                if ($service.environment[$key] -is [string]) {
                    $service.environment[$key] = $service.environment[$key].Replace('http://localhost:8099', 'http://localhost:28099')
                }
            }
            if ($service.environment.Contains('JAVA_TOOL_OPTIONS')) {
                $service.environment.JAVA_TOOL_OPTIONS = '-Xms32m -Xmx192m -XX:MaxMetaspaceSize=160m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC'
            }
        }
    }
    # Tous les ports internes restent identiques ; seules les publications de cette copie sont distinctes.
    $ports = @{
        frontend = '24200:80'; keycloak = '28099:8099'; 'api-gateway' = '28090:8090'
        'user-service' = '28086:8086'; 'wallet-service' = '28088:8088'
        'payment-service' = '28087:8087'; card = '28084:8084'; 'fraud-service' = '28085:8085'
        'eureka-server' = '28761:8761'; 'config-server' = '28888:8888'
    }
    foreach ($name in $ports.Keys) { $config.services[$name].ports = @('127.0.0.1:' + $ports[$name]) }
    $config.services.mysqldb.command = @('--innodb-buffer-pool-size=64M', '--max-connections=40', '--performance-schema=OFF')
    $config.services.keycloak.environment.JAVA_OPTS_KC_HEAP = '-Xms64m -Xmx256m'
    $realm = Join-Path $output 'SafePay-realm.json'
    $realmSource = Get-Content -LiteralPath $config.services.keycloak.volumes[0].source -Raw
    $realmSource.Replace('localhost:4200', 'localhost:24200').Replace('127.0.0.1:4200', '127.0.0.1:24200') |
        Set-Content -LiteralPath $realm -Encoding utf8NoBOM
    $config.services.keycloak.volumes[0].source = $realm
    $config.services.'api-gateway'.environment.SAFEPAY_CORS_ALLOWED_ORIGINS = 'http://localhost:24200'
    $runtime = Join-Path $output 'runtime-config.js'
    "window.__SAFEPAY_KEYCLOAK_URL__ = 'http://localhost:28099';" | Set-Content -LiteralPath $runtime -Encoding utf8NoBOM
    $config.services.frontend.volumes = @(@{
        type = 'bind'; source = $runtime; target = '/usr/share/nginx/html/runtime-config.js'; read_only = $true
    })
    $file = Join-Path $output 'compose.json'
    $config | ConvertTo-Json -Depth 60 | Set-Content -LiteralPath $file -Encoding utf8NoBOM
    Write-Output $file
} finally { Pop-Location }
