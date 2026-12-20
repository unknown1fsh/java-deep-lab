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
Write-Host (Get-JdlMessage "Java Deep Lab · database setup ($($db.Host):$($db.Port))" "Java Deep Lab · veritabanı kurulumu ($($db.Host):$($db.Port))") -ForegroundColor Cyan

$psql = Find-Psql
if (-not $psql) {
    Write-Fail (Get-JdlMessage 'psql was not found.' 'psql bulunamadı.')
    Write-Hint (Get-JdlMessage 'Add the PostgreSQL bin directory to PATH (e.g. C:\Program Files\PostgreSQL\18\bin).' 'PostgreSQL bin klasörünü PATH''e ekle (ör. C:\Program Files\PostgreSQL\18\bin).')
    exit 1
}

if (-not (Test-TcpPort $db.Host $db.Port)) {
    $service = Get-PostgresServiceHint
    Write-Fail (Get-JdlMessage "PostgreSQL is unreachable at $($db.Host):$($db.Port) (service: $($service.Status))." "PostgreSQL $($db.Host):$($db.Port) adresinde cevap vermiyor (servis: $($service.Status)).")
    Write-Hint $service.Start
    exit 1
}

if ([string]::IsNullOrEmpty($env:PGPASSWORD)) {
    $secure = Read-Host -AsSecureString (Get-JdlMessage "  '$SuperUser' superuser password" "  '$SuperUser' süper kullanıcı parolası")
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { $superPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
} else {
    Write-Host (Get-JdlMessage '  Using PGPASSWORD from the environment.' '  PGPASSWORD ortam değişkeni kullanılıyor.') -ForegroundColor DarkGray
    $superPassword = $env:PGPASSWORD
}

function Invoke-Admin([string]$Sql, [string]$Database = 'postgres') {
    $result = Invoke-Psql -Psql $psql -HostName $db.Host -Port $db.Port -User $SuperUser -Password $superPassword -Database $Database -Sql $Sql
    if ($result.ExitCode -ne 0) {
        Write-Fail (Get-JdlMessage "psql error: $($result.Output)" "psql hatası: $($result.Output)")
        if ($result.Output -match 'password authentication failed|parola doğrulaması') {
            Write-Hint (Get-JdlMessage "'$SuperUser' password was rejected. Run again with the correct password." "'$SuperUser' parolası yanlış. Tekrar çalıştır ve doğru parolayı gir.")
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
    Write-Fail (Get-JdlMessage "Test database name ('$($db.TestName)') must differ from the application database name." "Test veritabanı adı ('$($db.TestName)') uygulama veritabanıyla aynı olamaz.")
    Write-Hint (Get-JdlMessage 'JDL_TEST_DB_NAME must specify a different name (default: <JDL_DB_NAME>_test).' 'JDL_TEST_DB_NAME farklı bir ad vermelidir (varsayılan: <JDL_DB_NAME>_test).')
    exit 1
}

try {
    $null = Invoke-Admin 'SELECT 1'
    Write-Ok (Get-JdlMessage "'$SuperUser' connected successfully." "'$SuperUser' ile bağlanıldı.")

    $roleExists = (Invoke-Admin "SELECT count(*) FROM pg_roles WHERE rolname = $roleLiteral") -eq '1'
    if (-not $roleExists) {
        $null = Invoke-Admin "CREATE ROLE $roleIdent LOGIN PASSWORD $passwordLiteral"
        Write-Ok (Get-JdlMessage "Role '$($db.User)' was created." "Rol '$($db.User)' oluşturuldu.")
    } elseif ($ResetPassword) {
        $null = Invoke-Admin "ALTER ROLE $roleIdent WITH LOGIN PASSWORD $passwordLiteral"
        Write-Ok (Get-JdlMessage "Role '$($db.User)' already existed. Updated its password from JDL_DB_PASSWORD." "Rol '$($db.User)' zaten vardı; parolası JDL_DB_PASSWORD ile güncellendi.")
    } else {
        Write-Ok (Get-JdlMessage "Role '$($db.User)' already exists." "Rol '$($db.User)' zaten var, dokunulmadı.")
    }

    $dbExists = (Invoke-Admin "SELECT count(*) FROM pg_database WHERE datname = $dbLiteral") -eq '1'
    if (-not $dbExists) {
        $null = Invoke-Admin "CREATE DATABASE $dbIdent OWNER $roleIdent ENCODING 'UTF8' TEMPLATE template0"
        Write-Ok (Get-JdlMessage "Database '$($db.Name)' was created (owner '$($db.User)')." "Veritabanı '$($db.Name)' oluşturuldu (sahibi '$($db.User)').")
    } else {
        $owner = Invoke-Admin "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = $dbLiteral"
        if ($owner -eq $db.User) {
            Write-Ok (Get-JdlMessage "Database '$($db.Name)' already exists." "Veritabanı '$($db.Name)' zaten var, dokunulmadı.")
        } else {
            Write-Warn (Get-JdlMessage "Database '$($db.Name)' exists but is owned by '$owner'. Flyway may be unable to create tables." "Veritabanı '$($db.Name)' var ama sahibi '$owner'. Flyway tablo oluşturamayabilir.")
            Write-Hint "Gerekirse: ALTER DATABASE $dbIdent OWNER TO $roleIdent;"
        }
    }
    # Issue #5: separate database for Dockerless backend tests (./mvnw test -Plocal-db).
    $testDbLiteral = ConvertTo-SqlLiteral $db.TestName
    $testDbIdent = ConvertTo-SqlIdentifier $db.TestName
    $testDbExists = (Invoke-Admin "SELECT count(*) FROM pg_database WHERE datname = $testDbLiteral") -eq '1'
    if (-not $testDbExists) {
        $null = Invoke-Admin "CREATE DATABASE $testDbIdent OWNER $roleIdent ENCODING 'UTF8' TEMPLATE template0"
        Write-Ok (Get-JdlMessage "Test database '$($db.TestName)' was created (owner '$($db.User)')." "Test veritabanı '$($db.TestName)' oluşturuldu (sahibi '$($db.User)').")
    } else {
        Write-Ok (Get-JdlMessage "Test database '$($db.TestName)' already exists." "Test veritabanı '$($db.TestName)' zaten var, dokunulmadı.")
    }
} finally {
    $superPassword = $null
}

$check = Invoke-Psql -Psql $psql -HostName $db.Host -Port $db.Port -User $db.User -Password $db.Password -Database $db.Name -Sql 'SELECT current_user'
if ($check.ExitCode -eq 0) {
    Write-Ok (Get-JdlMessage "'$($db.User)' → '$($db.Name)' login succeeded." "'$($db.User)' ile '$($db.Name)' veritabanına giriş çalışıyor.")
    Write-Host ''
    Write-Host (Get-JdlMessage 'Ready. Flyway creates tables on backend startup. To test without Docker: .\mvnw test -Plocal-db' 'Hazır. Tabloları backend açılışında Flyway kurar. Docker olmadan test için: .\mvnw test -Plocal-db') -ForegroundColor Cyan
    Write-Host (Get-JdlMessage 'To check: .\scripts\doctor.ps1' 'Kontrol için: .\scripts\doctor.ps1') -ForegroundColor Cyan
    exit 0
}
Write-Fail (Get-JdlMessage "'$($db.User)' login failed: $($check.Output)" "'$($db.User)' ile giriş başarısız: $($check.Output)")
Write-Hint (Get-JdlMessage 'The role may have been created with another password: .\scripts\setup-db.ps1 -ResetPassword' 'Rol önceden farklı bir parolayla oluşturulmuş olabilir: .\scripts\setup-db.ps1 -ResetPassword')
exit 1
