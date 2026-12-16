param(
    [string]$ContainerName = "ma-ecommerce-postgres",
    [string]$DbUser = "ma_admin",
    [string]$DbPassword = "ma_secret_password_2026",
    [string]$VerifyDbName = "ma_flyway_verify",
    [int]$DbPort = 5432
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$backendDir = Split-Path -Parent $scriptDir
$verifySqlPath = Join-Path $scriptDir "verify-schema.sql"

Write-Host "Checking PostgreSQL container '$ContainerName'..."
$containerRunning = docker inspect -f "{{.State.Running}}" $ContainerName 2>$null
if ($LASTEXITCODE -ne 0 -or $containerRunning -ne "true") {
    throw "Container '$ContainerName' is not running. Start local infrastructure with 'docker compose up -d' first."
}

$env:DB_URL = "jdbc:postgresql://localhost:$DbPort/$VerifyDbName"
$env:DB_USERNAME = $DbUser
$env:DB_PASSWORD = $DbPassword

try {
    Write-Host "Creating clean disposable database '$VerifyDbName'..."
    docker exec $ContainerName psql -U $DbUser -d postgres -v ON_ERROR_STOP=1 -c "DROP DATABASE IF EXISTS $VerifyDbName;"
    if ($LASTEXITCODE -ne 0) { throw "Failed to drop pre-existing verify database" }

    docker exec $ContainerName psql -U $DbUser -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE $VerifyDbName;"
    if ($LASTEXITCODE -ne 0) { throw "Failed to create verify database" }

    Push-Location $backendDir
    try {
        Write-Host "Pass 1: Running Spring Boot with Flyway + Hibernate ddl-auto=validate on clean DB..."
        .\mvnw.cmd -q test-compile
        if ($LASTEXITCODE -ne 0) { throw "Maven compile failed" }

        $bootCmd = "spring-boot:run"
        $proc1 = Start-Process -FilePath ".\mvnw.cmd" -ArgumentList $bootCmd, "-Dspring-boot.run.arguments=--server.port=0" -PassThru -NoNewWindow
        $deadline = (Get-Date).AddSeconds(90)
        $migrated = $false
        while ((Get-Date) -lt $deadline) {
            Start-Sleep -Seconds 3
            $count = docker exec $ContainerName psql -U $DbUser -d $VerifyDbName -tAc "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true;" 2>$null
            if ($LASTEXITCODE -eq 0 -and [int]$count -ge 10) {
                $migrated = $true
                break
            }
            if ($proc1.HasExited) {
                throw "Spring Boot exited early during Pass 1 with code $($proc1.ExitCode)"
            }
        }
        if (-not $proc1.HasExited) { Stop-Process -Id $proc1.Id -Force }
        if (-not $migrated) { throw "Timed out waiting for Flyway migrations on Pass 1" }

        Write-Host "Pass 2: Re-running Spring Boot to verify second startup does not rerun or fail migrations..."
        $proc2 = Start-Process -FilePath ".\mvnw.cmd" -ArgumentList $bootCmd, "-Dspring-boot.run.arguments=--server.port=0" -PassThru -NoNewWindow
        Start-Sleep -Seconds 15
        if ($proc2.HasExited -and $proc2.ExitCode -ne 0) {
            throw "Second startup failed with exit code $($proc2.ExitCode)"
        }
        if (-not $proc2.HasExited) { Stop-Process -Id $proc2.Id -Force }
    } finally {
        Pop-Location
    }

    Write-Host "Running SQL schema & constraint verification assertions..."
    Get-Content $verifySqlPath -Raw | docker exec -i $ContainerName psql -U $DbUser -d $VerifyDbName -v ON_ERROR_STOP=1
    if ($LASTEXITCODE -ne 0) { throw "SQL verification assertions failed" }

    Write-Host "Flyway migration and constraint verification PASSED on '$VerifyDbName'."
} finally {
    Write-Host "Cleaning up disposable database '$VerifyDbName'..."
    docker exec $ContainerName psql -U $DbUser -d postgres -c "DROP DATABASE IF EXISTS $VerifyDbName WITH (FORCE);" 2>$null | Out-Null
}
