param(
    [switch]$Apply,
    [switch]$VerifyOnTestDatabase,
    [string]$MariaDbClient = 'D:/MariaDB 13.0.2/bin/mariadb.exe'
)
$ErrorActionPreference = 'Stop'
$backendRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$settings = @{ DB_URL='jdbc:mariadb://localhost:3306/ecobook_db'; DB_USERNAME='root'; DB_PASSWORD='' }
$envFile = Join-Path $backendRoot '.env'
if (Test-Path -LiteralPath $envFile) {
    Get-Content -LiteralPath $envFile | ForEach-Object {
        if ($_ -match '^\s*(DB_URL|DB_USERNAME|DB_PASSWORD)\s*=(.*)$') {
            $settings[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
        }
    }
}
foreach ($settingName in @('DB_URL','DB_USERNAME','DB_PASSWORD')) {
    $environmentValue = [Environment]::GetEnvironmentVariable($settingName)
    if ($null -ne $environmentValue) { $settings[$settingName] = $environmentValue }
}
$dbUri = [uri]($settings.DB_URL -replace '^jdbc:', '')
if ($dbUri.Host -notin @('localhost','127.0.0.1','::1')) { throw 'This helper only operates on a local MariaDB instance.' }
$sourceDatabase = $dbUri.AbsolutePath.Trim('/')
if ($sourceDatabase -notmatch '^[A-Za-z0-9_]+$') { throw 'Invalid database name.' }
$dbPort = if ($dbUri.Port -gt 0) { $dbUri.Port } else { 3306 }
if (-not (Test-Path -LiteralPath $MariaDbClient)) { throw 'Pass -MariaDbClient with the path to mariadb.exe.' }
$savedMysqlPassword = $env:MYSQL_PWD
$savedOutputEncoding = $OutputEncoding
try {
    $env:MYSQL_PWD = $settings.DB_PASSWORD
    $OutputEncoding = [System.Text.UTF8Encoding]::new($false)
    function Invoke-ReviewSql([string]$Database, [string]$Sql) {
        $Sql | & $MariaDbClient "--host=$($dbUri.Host)" "--port=$dbPort" "--user=$($settings.DB_USERNAME)" "--database=$Database" --default-character-set=utf8mb4 --batch --connect-timeout=10
        if ($LASTEXITCODE -ne 0) { throw "MariaDB operation failed in $Database. Inspect the SQL error above before retrying." }
    }
    $targetDatabase = $sourceDatabase
    if ($VerifyOnTestDatabase) {
        $targetDatabase = 'ecobook_reviews_check_' + (Get-Date -Format 'yyyyMMdd_HHmmss')
        Invoke-ReviewSql $sourceDatabase "CREATE DATABASE $targetDatabase CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
        foreach ($tableName in @('books','accounts','reviews','orders','order_items','order_status_history')) {
            Invoke-ReviewSql $targetDatabase "CREATE TABLE $tableName LIKE $sourceDatabase.$tableName;"
        }
        # Only public catalog data; do not copy customers, passwords or real orders.
        Invoke-ReviewSql $targetDatabase "INSERT INTO books SELECT * FROM $sourceDatabase.books;
INSERT INTO accounts(id,full_name,email,phone,password_hash,role,status) VALUES(1,'Khách cũ kiểm thử','legacy-review@sample.invalid','0000000000','!disabled-test','CUSTOMER','BLOCKED');
INSERT INTO reviews(account_id,book_id,rating,comment) SELECT 1,id,5,'Đánh giá cũ kiểm thử chuyển đổi' FROM books WHERE id=1;"
        Write-Output "Isolated verification database: $targetDatabase"
    }
    if ($Apply -or $VerifyOnTestDatabase) {
        $migrationSql = [System.IO.File]::ReadAllText((Join-Path $backendRoot 'src/main/resources/db/migration/V4__book_reviews.sql'))
        $seedSql = [System.IO.File]::ReadAllText((Join-Path $backendRoot 'src/main/resources/db/seed/book_reviews_demo.sql'))
        Invoke-ReviewSql $targetDatabase $migrationSql
        Invoke-ReviewSql $targetDatabase $seedSql
        if ($VerifyOnTestDatabase) {
            Write-Output 'Rerunning migration and seed to verify idempotency...'
            Invoke-ReviewSql $targetDatabase $migrationSql
            Invoke-ReviewSql $targetDatabase $seedSql
        }
    }
    Invoke-ReviewSql $targetDatabase "SELECT DATABASE() AS database_name;
SELECT COUNT(*) AS all_reviews, SUM(status='VISIBLE') AS visible_reviews FROM book_reviews;
SELECT COUNT(*) AS incorrect_aggregates FROM books b LEFT JOIN (SELECT book_id,ROUND(AVG(rating),2) AS avg_rating,COUNT(*) AS cnt FROM book_reviews WHERE status='VISIBLE' GROUP BY book_id) r ON r.book_id=b.id WHERE b.review_count<>COALESCE(r.cnt,0) OR b.rating_average<>COALESCE(r.avg_rating,0);
SELECT COUNT(*) AS verified_demo_reviews FROM book_reviews r JOIN accounts a ON a.id=r.account_id WHERE a.email='review-demo.a@sample.invalid' AND EXISTS(SELECT 1 FROM orders o JOIN order_items i ON i.order_id=o.id WHERE o.account_id=r.account_id AND i.book_id=r.book_id AND o.status='DELIVERED' AND i.quantity>0);"
} finally {
    $env:MYSQL_PWD = $savedMysqlPassword
    $OutputEncoding = $savedOutputEncoding
}
