# ==============================================================================
# FinCore Nexus - Start All Microservices & Infrastructure
# ==============================================================================
param (
    [switch]$NoFrontend,
    [switch]$NoGateway,
    [switch]$Help
)

if ($Help) {
    Write-Host @"
FinCore Nexus Multi-Service Launcher
Usage:
  .\start-all.ps1               # Starts infra, all 5 microservices, API Gateway, and Frontend
  .\start-all.ps1 -NoFrontend   # Starts infra and all backend microservices only
  .\start-all.ps1 -NoGateway    # Starts microservices without API Gateway
"@
    exit 0
}

$RootDir = $PSScriptRoot
$JavaHome = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.8-hotspot"
if (Test-Path $JavaHome) {
    $env:JAVA_HOME = $JavaHome
    $env:PATH = "$JavaHome\bin;" + $env:PATH
}

# Load optional .env variables (keeps credentials local and out of Git)
$envFile = Join-Path $RootDir ".env"
if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line -match "^([A-Za-z_][A-Za-z0-9_]*)=(.*)$") {
            $k = $matches[1].Trim()
            $v = $matches[2].Trim()
            if (-not [Environment]::GetEnvironmentVariable($k, "Process")) {
                [Environment]::SetEnvironmentVariable($k, $v, "Process")
            }
        }
    }
}

# If Gmail SMTP credentials are not configured, fall back automatically to local Mailpit (port 1025 / UI 8025)
if (-not $env:MAIL_USERNAME -or -not $env:MAIL_PASSWORD) {
    if (-not $env:MAIL_HOST -or $env:MAIL_HOST -eq "smtp.gmail.com") {
        $env:MAIL_HOST = "localhost"
        $env:MAIL_PORT = "1025"
        $env:MAIL_SMTP_AUTH = "false"
        $env:MAIL_STARTTLS = "false"
        $env:MAIL_STARTTLS_REQUIRED = "false"
        if (-not $env:MAIL_FROM) { $env:MAIL_FROM = "no-reply@fincore-nexus.local" }
    }
}

Write-Host "==================================================================" -ForegroundColor Cyan
Write-Host "          FinCore Nexus - Starting All Microservices              " -ForegroundColor Cyan
Write-Host "==================================================================" -ForegroundColor Cyan

# ------------------------------------------------------------------------------
# 1. Start Infrastructure via Docker (PostgreSQL, Redis, Kafka)
# ------------------------------------------------------------------------------
Write-Host "`n[1/3] Checking Docker Infrastructure (Postgres, Redis, Kafka)..." -ForegroundColor Yellow
$dockerRunning = $false
try {
    $null = docker info 2>&1
    if ($LASTEXITCODE -eq 0) {
        $dockerRunning = $true
    }
} catch {
    $dockerRunning = $false
}

if ($dockerRunning) {
    $runningNames = @(docker ps --format "{{.Names}}" 2>&1 | ForEach-Object { "$_".Trim() })
    $requiredContainers = @("fincore-postgres", "fincore-redis", "fincore-kafka", "fincore-mailpit")
    
    $needsStart = $false
    foreach ($name in $requiredContainers) {
        if ($runningNames -notcontains $name) {
            $needsStart = $true
            break
        }
    }

    if (-not $needsStart) {
        Write-Host "  -> [OK] Postgres, Redis, Kafka, and Mailpit containers are already running and healthy." -ForegroundColor Green
    } else {
        Write-Host "  -> Launching backing services via Docker Compose..." -ForegroundColor Cyan
        $composeOutput = docker compose up -d --remove-orphans postgres db-init redis kafka mailpit 2>&1
        if ($LASTEXITCODE -ne 0) {
            Write-Host "  -> Conflict detected ($composeOutput). Recreating stale containers..." -ForegroundColor Yellow
            docker rm -f fincore-postgres fincore-db-init fincore-redis fincore-kafka fincore-mailpit 2>&1 | Out-Null
            docker compose up -d postgres db-init redis kafka mailpit
        }
    }

    # Ensure all microservice PostgreSQL databases are created and ready
    Write-Host "  -> Verifying microservice database health..." -ForegroundColor Cyan
    $pgReady = $false
    for ($i = 0; $i -lt 15; $i++) {
        $null = docker exec fincore-postgres pg_isready -U fincore -d fincore 2>&1
        if ($LASTEXITCODE -eq 0) {
            $pgReady = $true
            break
        }
        Start-Sleep -Seconds 1
    }

    if ($pgReady) {
        $dbs = @("fincore_loan", "fincore_payment", "fincore_kyc", "fincore_notification")
        foreach ($db in $dbs) {
            $exists = docker exec fincore-postgres psql -U fincore -d fincore -tc "SELECT 1 FROM pg_database WHERE datname = '$db'" 2>&1
            if ($exists -notmatch "1") {
                Write-Host "     Creating microservice database: $db..." -ForegroundColor DarkCyan
                docker exec fincore-postgres psql -U fincore -d fincore -c "CREATE DATABASE $db;" 2>&1 | Out-Null
            }
        }
        Write-Host "  -> [OK] All 4 microservice databases verified (fincore_loan, fincore_payment, fincore_kyc, fincore_notification)." -ForegroundColor Green
    }
} else {
    Write-Host "  -> [NOTICE] Docker is not running or not accessible in current context." -ForegroundColor DarkYellow
    Write-Host "     If Postgres/Redis/Kafka are running locally or in background, services will connect." -ForegroundColor Gray
}

# ------------------------------------------------------------------------------
# Helper: Check if a TCP port is in use
# ------------------------------------------------------------------------------
function Test-PortInUse([int]$Port) {
    try {
        $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction Stop
        return ($null -ne $conn)
    } catch {
        $netstatMatch = netstat -ano 2>$null | Select-String ":$Port\s+.*LISTENING"
        return ($null -ne $netstatMatch)
    }
}

# ------------------------------------------------------------------------------
# 2. Launch Backend Spring Boot Microservices
# ------------------------------------------------------------------------------
Write-Host "`n[2/3] Launching Backend Spring Boot Microservices..." -ForegroundColor Yellow

$services = @(
    @{ Name = "Core Banking Service";   Dir = "services\core-banking-services"; Port = 8081 },
    @{ Name = "Loan Management";        Dir = "services\loan-service";          Port = 8082 },
    @{ Name = "Payment Orchestration";  Dir = "services\payment-service";       Port = 8083 },
    @{ Name = "KYC & Compliance";       Dir = "services\kyc-service";           Port = 8084 },
    @{ Name = "Notification Service";   Dir = "services\notification-service";  Port = 8085 }
)

if (-not $NoGateway) {
    $services += @{ Name = "API Gateway"; Dir = "services\api-gateway"; Port = 8080 }
}

foreach ($svc in $services) {
    $svcName = $svc.Name
    $svcPort = $svc.Port
    $svcPath = Join-Path $RootDir $svc.Dir

    if (Test-PortInUse -Port $svcPort) {
        Write-Host "  [SKIP] $svcName is ALREADY running on port $svcPort." -ForegroundColor DarkGray
        continue
    }

    Write-Host "  [START] Starting $svcName on port $svcPort..." -ForegroundColor Cyan

    $svcScript = @"
try { [Console]::Title = 'FinCore [$svcPort] $svcName' } catch {}
`$env:JAVA_HOME = '$JavaHome'
if (Test-Path '$JavaHome') {
    `$env:PATH = '$JavaHome\bin;' + `$env:PATH
}
Set-Location '$svcPath'
Write-Host '==================================================================' -ForegroundColor Cyan
Write-Host ' [FinCore] Starting $svcName on Port $svcPort... ' -ForegroundColor Cyan
Write-Host '==================================================================' -ForegroundColor Cyan
if (Test-Path '.\mvnw.cmd') {
    .\mvnw.cmd spring-boot:run
} else {
    mvn spring-boot:run
}
"@
    $bytes = [System.Text.Encoding]::Unicode.GetBytes($svcScript)
    $encoded = [System.Convert]::ToBase64String($bytes)
    Start-Process powershell -ArgumentList "-NoExit", "-EncodedCommand", $encoded
    Start-Sleep -Milliseconds 800
}

# ------------------------------------------------------------------------------
# 3. Launch Frontend (Vite)
# ------------------------------------------------------------------------------
if (-not $NoFrontend) {
    Write-Host "`n[3/3] Launching Frontend Development Server..." -ForegroundColor Yellow
    if (Test-PortInUse -Port 5173) {
        Write-Host "  [SKIP] Frontend is ALREADY running on port 5173." -ForegroundColor DarkGray
    } else {
        $frontendPath = Join-Path $RootDir "frontend"
        Write-Host "  [START] Starting React 19 Frontend on port 5173..." -ForegroundColor Cyan
        $frontendScript = @"
try { [Console]::Title = 'FinCore [5173] React Frontend' } catch {}
Set-Location '$frontendPath'
Write-Host '==================================================================' -ForegroundColor Cyan
Write-Host ' [FinCore] Starting React 19 Frontend on Port 5173... ' -ForegroundColor Cyan
Write-Host '==================================================================' -ForegroundColor Cyan
npm run dev
"@
        $bytes = [System.Text.Encoding]::Unicode.GetBytes($frontendScript)
        $encoded = [System.Convert]::ToBase64String($bytes)
        Start-Process powershell -ArgumentList "-NoExit", "-EncodedCommand", $encoded
    }
} else {
    Write-Host "`n[3/3] Skipping frontend (-NoFrontend passed)." -ForegroundColor Gray
}

Write-Host "`n==================================================================" -ForegroundColor Green
Write-Host " All services have been launched in dedicated terminal windows!   " -ForegroundColor Green
Write-Host "==================================================================" -ForegroundColor Green
Write-Host " Services map:"
Write-Host "  - Frontend:             http://localhost:5173" -ForegroundColor White
Write-Host "  - API Gateway:          http://localhost:8080" -ForegroundColor White
Write-Host "  - Core Banking:         http://localhost:8081" -ForegroundColor White
Write-Host "  - Loan Management:      http://localhost:8082" -ForegroundColor White
Write-Host "  - Payment Service:      http://localhost:8083" -ForegroundColor White
Write-Host "  - KYC Service:          http://localhost:8084" -ForegroundColor White
Write-Host "  - Notification Service: http://localhost:8085" -ForegroundColor White
Write-Host "  - Mailpit Web Inbox:    http://localhost:8025 (SMTP: $($env:MAIL_HOST):$($env:MAIL_PORT))" -ForegroundColor White
Write-Host "`nTo stop all services at any time, run: .\stop-all.ps1" -ForegroundColor Yellow
