<#
.SYNOPSIS
    Checks that this machine can run Java Deep Lab and says how to fix what is missing.

.DESCRIPTION
    JDK, Node.js, psql, PostgreSQL reachability, the application database login, ports 8080 / 5173 and
    environment variables that would silently override the backend configuration. Each check prints ✔ / ✖ / !
    with a fix. Exit code: number of failed checks (0 = ready). Reads JDL_DB_* like the backend does.
    Passwords are never printed.

.EXAMPLE
    .\scripts\doctor.ps1
#>
[CmdletBinding()]
param()

. "$PSScriptRoot\lib\common.ps1"

$script:failures = 0
function Fail([string]$Message, [string]$Hint) {
    $script:failures++
    Write-Fail $Message
    if ($Hint) { Write-Hint $Hint }
}

function Get-MajorVersion([string]$Text) {
    if ($Text -match '(\d+)(\.\d+)*') { return [int]$Matches[1] }
    return $null
}

function Get-PortOwner([int]$Port) {
    $connection = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $connection) { return $null }
    $process = Get-Process -Id $connection.OwningProcess -ErrorAction SilentlyContinue
    if ($process) { return "$($process.ProcessName) (PID $($process.Id))" }
    return "PID $($connection.OwningProcess)"
}

$db = Get-JdlDbConfig
Write-Host ''
Write-Host 'Java Deep Lab · ortam doktoru' -ForegroundColor Cyan

# --- JDK ------------------------------------------------------------------------------------------------
Write-Host ''
Write-Host 'Araçlar'
if (Get-Command java -ErrorAction SilentlyContinue) {
    $javaVersion = (& java -version 2>&1 | Select-Object -First 1 | ForEach-Object { "$_" })
    $javaMajor = $null
    if ($javaVersion -match 'version "(\d+)') { $javaMajor = [int]$Matches[1] }
    if ($null -eq $javaMajor) {
        Fail "JDK sürümü okunamadı: $javaVersion" 'JDK 25 kur ve JAVA_HOME / PATH ayarla.'
    } elseif ($javaMajor -ge 25) {
        Write-Ok "JDK $javaMajor"
    } elseif ($javaMajor -ge 21) {
        Write-Warn "JDK ${javaMajor}: çalışır (profil jdk-below-25), önerilen 25."
    } else {
        Fail "JDK $javaMajor çok eski" 'JDK 25 (en az 21) kur ve PATH''te önce onu göster.'
    }
} else {
    Fail 'java bulunamadı' 'JDK 25 kur (ör. Temurin) ve PATH / JAVA_HOME ayarla.'
}

# --- Node -----------------------------------------------------------------------------------------------
if (Get-Command node -ErrorAction SilentlyContinue) {
    $nodeVersion = (& node -v) -replace '^v', ''
    $nodeMajor = Get-MajorVersion $nodeVersion
    if ($nodeMajor -ge 24) {
        Write-Ok "Node.js $nodeVersion"
    } elseif ($nodeMajor -ge 20) {
        Write-Warn "Node.js ${nodeVersion}: CI 24 kullanıyor, 24 LTS önerilir."
    } else {
        Fail "Node.js $nodeVersion çok eski" 'Node.js 24 LTS kur.'
    }
} else {
    Fail 'node bulunamadı' 'Node.js 24 LTS kur (frontend için).'
}

$psql = Find-Psql
if ($psql) {
    Write-Ok "psql: $psql"
} else {
    Fail 'psql bulunamadı' 'PostgreSQL bin klasörünü PATH''e ekle (ör. C:\Program Files\PostgreSQL\18\bin).'
}

# --- PostgreSQL -------------------------------------------------------------------------------------------
Write-Host ''
Write-Host "PostgreSQL ($($db.Host):$($db.Port), db '$($db.Name)', kullanıcı '$($db.User)')"
$service = Get-PostgresServiceHint
$pgUp = Test-TcpPort $db.Host $db.Port
if ($pgUp) {
    Write-Ok "PostgreSQL $($db.Host):$($db.Port) adresinde dinliyor."
} else {
    Fail "PostgreSQL $($db.Host):$($db.Port) adresinde cevap vermiyor (servis $($service.Name): $($service.Status))." $service.Start
}

if ($pgUp -and $psql) {
    $login = Invoke-Psql -Psql $psql -HostName $db.Host -Port $db.Port -User $db.User -Password $db.Password -Database $db.Name -Sql 'SELECT 1'
    if ($login.ExitCode -eq 0) {
        Write-Ok "'$($db.User)' ile '$($db.Name)' veritabanına giriş çalışıyor."
        $flyway = Invoke-Psql -Psql $psql -HostName $db.Host -Port $db.Port -User $db.User -Password $db.Password -Database $db.Name `
            -Sql "SELECT count(*) FROM flyway_schema_history WHERE success"
        if ($flyway.ExitCode -eq 0) {
            Write-Ok "Flyway: $($flyway.Output) migration uygulanmış."
        } else {
            Write-Warn 'Flyway tabloları henüz yok: ilk backend açılışında kurulur.'
        }
        # Informational (issue #5): Docker'sız backend testleri bu veritabanını kullanır.
        $testDb = Invoke-Psql -Psql $psql -HostName $db.Host -Port $db.Port -User $db.User -Password $db.Password -Database $db.Name `
            -Sql "SELECT count(*) FROM pg_database WHERE datname = $(ConvertTo-SqlLiteral $db.TestName)"
        if ($testDb.ExitCode -eq 0 -and $testDb.Output -eq '1') {
            Write-Ok "Test veritabanı '$($db.TestName)' mevcut (./mvnw test -Plocal-db için)."
        } else {
            Write-Warn "Test veritabanı '$($db.TestName)' yok: Docker'sız testler (./mvnw test -Plocal-db) çalışmaz."
            Write-Hint '.\scripts\setup-db.ps1 çalıştır; test veritabanını da oluşturur.'
        }
    } elseif ($login.Output -match 'password authentication failed|parola doğrulaması|does not exist|mevcut değil') {
        Fail "'$($db.User)' girişi başarısız: $($login.Output)" '.\scripts\setup-db.ps1 çalıştır (rol varsa parolayı eşitlemek için: -ResetPassword).'
    } else {
        Fail "'$($db.User)' girişi başarısız: $($login.Output)" 'backend/LOCAL_POSTGRES.md → "Sık karşılaşılanlar".'
    }
}

# --- Ports ----------------------------------------------------------------------------------------------
Write-Host ''
Write-Host 'Portlar'
$backendPort = [int](Get-EnvOrDefault 'SERVER_PORT' '8080')
foreach ($entry in @(
        @{ Port = $backendPort; Name = 'Backend'; Expect = 'java'; Health = "http://localhost:$backendPort/actuator/health" },
        @{ Port = 5173; Name = 'Frontend (Vite)'; Expect = 'node'; Health = 'http://127.0.0.1:5173' })) {
    $owner = Get-PortOwner $entry.Port
    if (-not $owner) {
        Write-Ok "$($entry.Port) boş: $($entry.Name) başlatılabilir."
    } elseif ($owner -like "$($entry.Expect)*") {
        $alive = $false
        try { $alive = (Invoke-WebRequest -UseBasicParsing -TimeoutSec 3 $entry.Health).StatusCode -eq 200 } catch { $alive = $false }
        if ($alive) {
            Write-Ok "$($entry.Port): $($entry.Name) zaten çalışıyor ($owner)."
        } else {
            Write-Warn "$($entry.Port) $owner tarafından tutuluyor ama $($entry.Health) cevap vermiyor."
            Write-Hint 'Takılı kalmış bir süreç olabilir: Stop-Process -Id <PID>'
        }
    } else {
        $hint = if ($entry.Port -eq $backendPort) { 'O uygulamayı kapat ya da backend için SERVER_PORT=8090 ver.' } else { 'O uygulamayı kapat; Vite 5173 portunu sabit kullanır (strictPort).' }
        Fail "$($entry.Port) başka bir uygulama tarafından kullanılıyor: $owner" $hint
    }
}

# --- Environment ------------------------------------------------------------------------------------------
Write-Host ''
Write-Host 'Ortam değişkenleri'
$overrides = @('SPRING_DATASOURCE_URL', 'SPRING_DATASOURCE_USERNAME', 'SPRING_DATASOURCE_PASSWORD', 'SPRING_PROFILES_ACTIVE') |
    Where-Object { -not [string]::IsNullOrEmpty([Environment]::GetEnvironmentVariable($_)) }
if ($overrides) {
    foreach ($name in $overrides) {
        Write-Warn "$name tanımlı: application.yml'deki değeri ezer (değer gösterilmiyor)."
    }
    Write-Hint 'Bilerek tanımlamadıysan kaldır; proje bağlantı için yalnızca JDL_DB_* okur.'
} else {
    Write-Ok 'Backend ayarlarını ezen SPRING_DATASOURCE_* / SPRING_PROFILES_ACTIVE yok.'
}
$jdl = @('JDL_DB_HOST', 'JDL_DB_PORT', 'JDL_DB_NAME', 'JDL_DB_USER', 'JDL_DB_PASSWORD') |
    Where-Object { -not [string]::IsNullOrEmpty([Environment]::GetEnvironmentVariable($_)) }
if ($jdl) { Write-Host "      JDL_* tanımlı: $($jdl -join ', ')" -ForegroundColor DarkGray }
$foreign = @('DB_HOST', 'DB_PORT', 'DB_NAME', 'DB_USER', 'DB_PASSWORD') |
    Where-Object { -not [string]::IsNullOrEmpty([Environment]::GetEnvironmentVariable($_)) }
if ($foreign) {
    Write-Host "      Başka projelere ait $($foreign -join ', ') tanımlı: bu projeyi etkilemez (JDL_ öneki)." -ForegroundColor DarkGray
}

Write-Host ''
if ($script:failures -eq 0) {
    Write-Host 'Her şey hazır.' -ForegroundColor Green
} else {
    Write-Host "$($script:failures) sorun bulundu. Yukarıdaki → önerilerini uygula ve tekrar çalıştır." -ForegroundColor Red
}
exit $script:failures
