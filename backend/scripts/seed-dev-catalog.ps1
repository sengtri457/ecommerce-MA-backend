param(
    [string]$ContainerName = "ma-ecommerce-postgres",
    [string]$DbUser = "ma_admin",
    [string]$DbName = "ma_ecommerce_db"
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$seedSqlPath = Join-Path $scriptDir "seed-dev-catalog.sql"

if (-not (Test-Path $seedSqlPath)) {
    throw "Seed SQL file not found at '$seedSqlPath'."
}

Write-Host "Checking PostgreSQL container '$ContainerName'..."
$containerRunning = docker inspect -f "{{.State.Running}}" $ContainerName 2>$null
if ($LASTEXITCODE -ne 0 -or $containerRunning -ne "true") {
    throw "Container '$ContainerName' is not running. Start local infrastructure with 'docker compose up -d' first."
}

Write-Host "Seeding development catalog into '$DbName'..."
Get-Content $seedSqlPath -Raw | docker exec -i $ContainerName psql -U $DbUser -d $DbName -v ON_ERROR_STOP=1
if ($LASTEXITCODE -ne 0) {
    throw "Development seed SQL execution failed with exit code $LASTEXITCODE."
}

Write-Host "Current seeded row counts:"
$countSql = @"
SELECT 'departments' AS table_name, COUNT(*) AS rows FROM departments
UNION ALL SELECT 'categories', COUNT(*) FROM categories
UNION ALL SELECT 'subcategories', COUNT(*) FROM subcategories
UNION ALL SELECT 'products', COUNT(*) FROM products
UNION ALL SELECT 'product_variants', COUNT(*) FROM product_variants
UNION ALL SELECT 'home_banners', COUNT(*) FROM home_banners
UNION ALL SELECT 'promotions', COUNT(*) FROM promotions;
"@
$countSql | docker exec -i $ContainerName psql -U $DbUser -d $DbName -v ON_ERROR_STOP=1
if ($LASTEXITCODE -ne 0) {
    throw "Failed to query seeded row counts."
}

Write-Host "Development catalog seed complete."
