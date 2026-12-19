<#
.SYNOPSIS
    Creates the Java Deep Lab database role and database in a local PostgreSQL (idempotent).

.DESCRIPTION
    Connects as a PostgreSQL superuser, creates the role and the database if they are missing and leaves them
    untouched if they already exist. Safe to run any number of times. Also creates <JDL_DB_NAME>_test for
    Dockerless backend tests (.\mvnw test -Plocal-db, issue #5; JDL_TEST_DB_NAME overrides, but it must differ from JDL_DB_NAME).

    Names and the application password come from the same variables the backend reads (JDL_DB_HOST, JDL_DB_PORT,
    JDL_DB_NAME, JDL_DB_USER, JDL_DB_PASSWORD) with the same defaults (localhost, 5432, javadeeplab x3).

    The superuser password is asked without echo. If PGPASSWORD is already set it is used instead (for automation).
    No password is printed, logged, written to a file or passed on a command line.

.EXAMPLE
    .\scripts\setup-db.ps1
.EXAMPLE
    .\scripts\setup-db.ps1 -SuperUser postgres -ResetPassword
#>
[CmdletBinding()]
param(
    [string]$SuperUser = 'postgres',
    # Also sets the role's password to JDL_DB_PASSWORD when the role already exists.
    [switch]$ResetPassword
)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\lib\common.ps1"

$db = Get-JdlDbConfig
Write-Host ''
Write-Host "Java Deep Lab · veritabanı kurulumu ($($db.Host):$($db.Port))" -ForegroundColor Cyan

$psql = Find-Psql
if (-not $psql) {
    Write-Fail 'psql bulunamadı.'
    Write-Hint 'PostgreSQL bin klasörünü PATH''e ekle (ör. C:\Program Files\PostgreSQL\18\bin).'
    exit 1
}

if (-not (Test-TcpPort $db.Host $db.Port)) {
    $service = Get-PostgresServiceHint
    Write-Fail "PostgreSQL $($db.Host):$($db.Port) adresinde cevap vermiyor (servis: $($service.Status))."
    Write-Hint $service.Start
    exit 1
}

if ([string]::IsNullOrEmpty($env:PGPASSWORD)) {
    $secure = Read-Host -AsSecureString "  '$SuperUser' süper kullanıcı parolası"
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { $superPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
} else {
    Write-Host '  PGPASSWORD ortam değişkeni kullanılıyor.' -ForegroundColor DarkGray
    $superPassword = $env:PGPASSWORD
}

function Invoke-Admin([string]$Sql, [string]$Database = 'postgres') {
    $result = Invoke-Psql -Psql $psql -HostName $db.Host -Port $db.Port -User $SuperUser -Password $superPassword -Database $Database -Sql $Sql
    if ($result.ExitCode -ne 0) {
        Write-Fail "psql hatası: $($result.Output)"
        if ($result.Output -match 'password authentication failed|parola doğrulaması') {
            Write-Hint "'$SuperUser' parolası yanlış. Tekrar çalıştır ve doğru parolayı gir."
        }
        exit 1
    }
    return $result.Output
}

$roleLiteral = ConvertTo-SqlLiteral $db.User
$roleIdent = ConvertTo-SqlIdentifier $db.User
$dbLiteral = ConvertTo-SqlLiteral $db.Name
$dbIdent = ConvertTo-SqlIdentifier $db.Name
$passwordLiteral = ConvertTo-SqlLiteral $db.Password

# Issue #5: separate database for Dockerless backend tests (./mvnw test -Plocal-db).
if ($db.TestName -eq $db.Name) {
    Write-Fail "Test veritabanı adı ('$($db.TestName)') uygulama veritabanıyla aynı olamaz."
    Write-Hint 'JDL_TEST_DB_NAME farklı bir ad vermelidir (varsayılan: <JDL_DB_NAME>_test).'
    exit 1
}

try {
    $null = Invoke-Admin 'SELECT 1'
    Write-Ok "'$SuperUser' ile bağlanıldı."

    $roleExists = (Invoke-Admin "SELECT count(*) FROM pg_roles WHERE rolname = $roleLiteral") -eq '1'
    if (-not $roleExists) {
        $null = Invoke-Admin "CREATE ROLE $roleIdent LOGIN PASSWORD $passwordLiteral"
        Write-Ok "Rol '$($db.User)' oluşturuldu."
    } elseif ($ResetPassword) {
        $null = Invoke-Admin "ALTER ROLE $roleIdent WITH LOGIN PASSWORD $passwordLiteral"
        Write-Ok "Rol '$($db.User)' zaten vardı; parolası JDL_DB_PASSWORD ile güncellendi."
    } else {
        Write-Ok "Rol '$($db.User)' zaten var, dokunulmadı."
    }

    $dbExists = (Invoke-Admin "SELECT count(*) FROM pg_database WHERE datname = $dbLiteral") -eq '1'
    if (-not $dbExists) {
        $null = Invoke-Admin "CREATE DATABASE $dbIdent OWNER $roleIdent ENCODING 'UTF8' TEMPLATE template0"
        Write-Ok "Veritabanı '$($db.Name)' oluşturuldu (sahibi '$($db.User)')."
    } else {
        $owner = Invoke-Admin "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = $dbLiteral"
        if ($owner -eq $db.User) {
            Write-Ok "Veritabanı '$($db.Name)' zaten var, dokunulmadı."
        } else {
            Write-Warn "Veritabanı '$($db.Name)' var ama sahibi '$owner'. Flyway tablo oluşturamayabilir."
            Write-Hint "Gerekirse: ALTER DATABASE $dbIdent OWNER TO $roleIdent;"
        }
    }
    # Issue #5: separate database for Dockerless backend tests (./mvnw test -Plocal-db).
    $testDbLiteral = ConvertTo-SqlLiteral $db.TestName
    $testDbIdent = ConvertTo-SqlIdentifier $db.TestName
    $testDbExists = (Invoke-Admin "SELECT count(*) FROM pg_database WHERE datname = $testDbLiteral") -eq '1'
    if (-not $testDbExists) {
        $null = Invoke-Admin "CREATE DATABASE $testDbIdent OWNER $roleIdent ENCODING 'UTF8' TEMPLATE template0"
        Write-Ok "Test veritabanı '$($db.TestName)' oluşturuldu (sahibi '$($db.User)')."
    } else {
        Write-Ok "Test veritabanı '$($db.TestName)' zaten var, dokunulmadı."
    }
} finally {
    $superPassword = $null
}

$check = Invoke-Psql -Psql $psql -HostName $db.Host -Port $db.Port -User $db.User -Password $db.Password -Database $db.Name -Sql 'SELECT current_user'
if ($check.ExitCode -eq 0) {
    Write-Ok "'$($db.User)' ile '$($db.Name)' veritabanına giriş çalışıyor."
    Write-Host ''
    Write-Host 'Hazır. Tabloları backend açılışında Flyway kurar. Docker olmadan test için: .\mvnw test -Plocal-db' -ForegroundColor Cyan
    Write-Host 'Kontrol için: .\scripts\doctor.ps1' -ForegroundColor Cyan
    exit 0
}
Write-Fail "'$($db.User)' ile giriş başarısız: $($check.Output)"
Write-Hint 'Rol önceden farklı bir parolayla oluşturulmuş olabilir: .\scripts\setup-db.ps1 -ResetPassword'
exit 1
