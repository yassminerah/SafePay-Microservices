param([string]$Project = 'safepay-validation-phase3', [switch]$DownloadDependencies, [switch]$IncludeInfrastructure)
$ErrorActionPreference = 'Stop'
if ($Project -notmatch '^safepay-validation-[a-z0-9-]+$') { throw 'Projet de validation uniquement' }
$repo = Split-Path $PSScriptRoot -Parent
$modules = @(
    @{Service='user-service'; Path='Backend/microservices/user-service'; Image='user-service'},
    @{Service='wallet-service'; Path='Backend/microservices/wallet'; Image='wallet-service'},
    @{Service='card'; Path='Backend/microservices/card'; Image='card-service'},
    @{Service='payment-service'; Path='Backend/microservices/payment-service'; Image='payment-service'},
    @{Service='api-gateway'; Path='Backend/gateway'; Image='gateway'}
)
if ($IncludeInfrastructure) {
    $modules += @{Service='eureka-server'; Path='Backend/discovery'; Image='eureka'}
    $modules += @{Service='config-server'; Path='Backend/config-server'; Image='config-server'}
}
$priorMavenOpts = $env:MAVEN_OPTS
try {
    $env:MAVEN_OPTS = '-Xmx256m -XX:ActiveProcessorCount=2'
    foreach ($module in $modules) {
        Push-Location (Join-Path $repo $module.Path)
        try {
            $mavenArgs = @('-q', '-DskipTests', 'package')
            if (!$DownloadDependencies) { $mavenArgs += '-o' }
            & mvn @mavenArgs
            if ($LASTEXITCODE -ne 0) { throw "Package impossible : $($module.Service)" }
            $jars = @(Get-ChildItem target/*.jar | Where-Object Name -NotLike '*.original')
            if ($jars.Count -ne 1) { throw 'Artefact Java ambigu' }
            $output = Join-Path $repo ".local/runtime/$($module.Service)"
            New-Item -ItemType Directory -Path $output -Force | Out-Null
            Copy-Item -LiteralPath $jars[0].FullName -Destination (Join-Path $output 'app.jar')
            # Base runtime locale deja utilisee et validee ; aucun pull demande.
            $baseImage = "yassminerah/safepay-$($module.Image):1.0"
            $null = & docker image inspect $baseImage --format '{{.Id}}'
            if ($LASTEXITCODE -ne 0) { throw 'Image runtime locale absente' }
            "FROM $baseImage`nCOPY app.jar /app/app.jar`n" | Set-Content (Join-Path $output 'Dockerfile') -Encoding utf8NoBOM
            & docker build --pull=false --network=none -t "$Project/$($module.Service):local" $output
            if ($LASTEXITCODE -ne 0) { throw "Image impossible : $($module.Service)" }
        } finally { Pop-Location }
    }
    Push-Location $repo
    try {
        & docker build -t "$Project/fraud-service:local" Backend/microservices/fraud-service
        if ($LASTEXITCODE -ne 0) { throw 'Image Fraud impossible' }
    } finally { Pop-Location }
} finally { $env:MAVEN_OPTS = $priorMavenOpts }
