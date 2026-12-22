param(
    [ValidateSet("docker", "supabase")]
    [string]$Target = "docker",
    [string]$ContainerName = "ma-ecommerce-postgres",
    [string]$DbUser = "ma_admin",
    [string]$DbName = "ma_ecommerce_db",
    [string]$EnvFile = ".env"
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Split-Path -Parent (Split-Path -Parent $scriptDir)
$seedSqlPath = Join-Path $scriptDir "seed-dev-catalog.sql"

if (-not (Test-Path $seedSqlPath)) {
    throw "Seed SQL file not found at '$seedSqlPath'."
}

$countSql = @"
SELECT 'departments' AS table_name, COUNT(*) AS rows FROM departments
UNION ALL SELECT 'categories', COUNT(*) FROM categories
UNION ALL SELECT 'subcategories', COUNT(*) FROM subcategories
UNION ALL SELECT 'products', COUNT(*) FROM products
UNION ALL SELECT 'product_images', COUNT(*) FROM product_images
UNION ALL SELECT 'product_variants', COUNT(*) FROM product_variants
UNION ALL SELECT 'home_banners', COUNT(*) FROM home_banners
UNION ALL SELECT 'promotions', COUNT(*) FROM promotions
UNION ALL SELECT 'store_settings', COUNT(*) FROM store_settings
UNION ALL SELECT 'users', COUNT(*) FROM users
UNION ALL SELECT 'user_addresses', COUNT(*) FROM user_addresses
UNION ALL SELECT 'user_wishlist', COUNT(*) FROM user_wishlist
UNION ALL SELECT 'user_cart_items', COUNT(*) FROM user_cart_items
UNION ALL SELECT 'orders', COUNT(*) FROM orders
UNION ALL SELECT 'order_items', COUNT(*) FROM order_items
UNION ALL SELECT 'payment_transactions', COUNT(*) FROM payment_transactions
UNION ALL SELECT 'refund_requests', COUNT(*) FROM refund_requests
UNION ALL SELECT 'product_reviews', COUNT(*) FROM product_reviews;
"@

if ($Target -eq "docker") {
    Write-Host "Checking PostgreSQL container '$ContainerName'..."
    $containerRunning = docker inspect -f "{{.State.Running}}" $ContainerName 2>$null
    if ($LASTEXITCODE -ne 0 -or $containerRunning -ne "true") {
        throw "Container '$ContainerName' is not running. Start local infrastructure with 'docker compose up -d' first."
    }

    Write-Host "Seeding development data into Docker database '$DbName'..."
    Get-Content $seedSqlPath -Raw | docker exec -i $ContainerName psql -U $DbUser -d $DbName -v ON_ERROR_STOP=1
    if ($LASTEXITCODE -ne 0) {
        throw "Development seed SQL execution failed with exit code $LASTEXITCODE."
    }

    Write-Host "Current row counts ($Target):"
    $countSql | docker exec -i $ContainerName psql -U $DbUser -d $DbName -v ON_ERROR_STOP=1
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to query seeded row counts."
    }
} else {
    $resolvedEnvPath = if ([System.IO.Path]::IsPathRooted($EnvFile)) {
        $EnvFile
    } else {
        Join-Path $repoRoot $EnvFile
    }

    $envVars = @{}
    if (Test-Path $resolvedEnvPath) {
        Get-Content $resolvedEnvPath | ForEach-Object {
            if ($_ -match '^\s*([^#][^=]*?)\s*=\s*(.*)\s*$') {
                $envVars[$matches[1].Trim()] = $matches[2].Trim().Trim('"').Trim("'")
            }
        }
    }

    function Get-Setting([string]$Key, [string]$DefaultValue = "") {
        $procVal = [Environment]::GetEnvironmentVariable($Key, "Process")
        if (-not [string]::IsNullOrWhiteSpace($procVal)) { return $procVal }
        if ($envVars.ContainsKey($Key) -and -not [string]::IsNullOrWhiteSpace($envVars[$Key])) {
            return $envVars[$Key]
        }
        return $DefaultValue
    }

    $sbHost = Get-Setting "SUPABASE_DB_HOST"
    $sbPort = Get-Setting "SUPABASE_DB_PORT" "5432"
    $sbName = Get-Setting "SUPABASE_DB_NAME" "postgres"
    $sbUser = Get-Setting "SUPABASE_DB_USER"
    $sbPass = Get-Setting "SUPABASE_DB_PASSWORD"

    foreach ($req in @(
        @("SUPABASE_DB_HOST", $sbHost),
        @("SUPABASE_DB_USER", $sbUser),
        @("SUPABASE_DB_PASSWORD", $sbPass)
    )) {
        if ([string]::IsNullOrWhiteSpace($req[1])) {
            throw "Missing required setting '$($req[0])' in '$resolvedEnvPath' or environment."
        }
    }

    $psqlCmd = Get-Command psql -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -First 1
    if (-not $psqlCmd) {
        $psqlCmd = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending |
            Select-Object -ExpandProperty FullName -First 1
    }
    if (-not $psqlCmd) {
        throw "psql.exe not found in PATH or under 'C:\Program Files\PostgreSQL\*\bin\'."
    }

    $prevPwd = $env:PGPASSWORD
    $prevSsl = $env:PGSSLMODE
    try {
        $env:PGPASSWORD = $sbPass
        $env:PGSSLMODE = "require"

        Write-Host "Seeding development data into Supabase PostgreSQL ($sbHost`:$sbPort/$sbName)..."
        Get-Content $seedSqlPath -Raw | & $psqlCmd -h $sbHost -p $sbPort -U $sbUser -d $sbName -v ON_ERROR_STOP=1
        if ($LASTEXITCODE -ne 0) {
            throw "Supabase seed SQL execution failed with exit code $LASTEXITCODE."
        }

        Write-Host "Current row counts ($Target):"
        $countSql | & $psqlCmd -h $sbHost -p $sbPort -U $sbUser -d $sbName -v ON_ERROR_STOP=1
        if ($LASTEXITCODE -ne 0) {
            throw "Failed to query seeded row counts from Supabase."
        }
    } finally {
        $env:PGPASSWORD = $prevPwd
        $env:PGSSLMODE = $prevSsl
    }
}

Write-Host "Development catalog seed complete."
