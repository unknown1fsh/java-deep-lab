# Shared helpers for setup-db.ps1 and doctor.ps1 (Windows PowerShell 5.1 and PowerShell 7).
# Dot-source it: . "$PSScriptRoot\lib\common.ps1"

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

function Get-EnvOrDefault([string]$Name, [string]$Default) {
    $value = [Environment]::GetEnvironmentVariable($Name)
    if ([string]::IsNullOrEmpty($value)) { return $Default }
    return $value
}

# Same variables and defaults as backend/src/main/resources/application.yml.
# TestName is the database for Dockerless backend tests (./mvnw test -Plocal-db, issue #5); it must differ
# from Name — the backend's LocalTestDatabase guard enforces the same rule.
function Get-JdlDbConfig {
    $name = Get-EnvOrDefault 'JDL_DB_NAME' 'javadeeplab'
    [pscustomobject]@{
        Host     = Get-EnvOrDefault 'JDL_DB_HOST' 'localhost'
        Port     = [int](Get-EnvOrDefault 'JDL_DB_PORT' '5432')
        Name     = $name
        TestName = Get-EnvOrDefault 'JDL_TEST_DB_NAME' ($name + '_test')
        User     = Get-EnvOrDefault 'JDL_DB_USER' 'javadeeplab'
        Password = Get-EnvOrDefault 'JDL_DB_PASSWORD' 'javadeeplab'
    }
}

function Write-Ok([string]$Message)   { Write-Host "  ✔ $Message" -ForegroundColor Green }
function Write-Fail([string]$Message) { Write-Host "  ✖ $Message" -ForegroundColor Red }
function Write-Warn([string]$Message) { Write-Host "  ! $Message" -ForegroundColor Yellow }
function Write-Hint([string]$Message) { Write-Host "      → $Message" -ForegroundColor DarkGray }

# psql from PATH, otherwise the newest C:\Program Files\PostgreSQL\<version>\bin\psql.exe
function Find-Psql {
    $command = Get-Command psql -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    $roots = @($env:ProgramFiles, ${env:ProgramFiles(x86)}) | Where-Object { $_ }
    foreach ($root in $roots) {
        $dirs = Get-ChildItem -Path (Join-Path $root 'PostgreSQL') -Directory -ErrorAction SilentlyContinue |
            Sort-Object { [int]($_.Name -replace '\D', '') } -Descending
        foreach ($dir in $dirs) {
            $candidate = Join-Path $dir.FullName 'bin\psql.exe'
            if (Test-Path $candidate) { return $candidate }
        }
    }
    return $null
}

function Test-TcpPort([string]$HostName, [int]$Port, [int]$TimeoutMs = 1500) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect($HostName, $Port, $null, $null)
        if (-not $async.AsyncWaitHandle.WaitOne($TimeoutMs)) { return $false }
        $client.EndConnect($async)
        return $true
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

# Runs psql with the password only in this process's PGPASSWORD for the duration of the call.
# The password is never put on the command line, so it does not show up in process listings or logs.
function Invoke-Psql {
    param(
        [string]$Psql, [string]$HostName, [int]$Port, [string]$User, [string]$Password,
        [string]$Database, [string]$Sql
    )
    $previous = $env:PGPASSWORD
    # PowerShell 5.1 turns native stderr into terminating errors under 'Stop'; psql's message is wanted as text.
    $ErrorActionPreference = 'Continue'
    try {
        $env:PGPASSWORD = $Password
        $output = & $Psql -h $HostName -p $Port -U $User -d $Database -w -X -q -t -A -v ON_ERROR_STOP=1 -c $Sql 2>&1
        [pscustomobject]@{ ExitCode = $LASTEXITCODE; Output = (($output | ForEach-Object { "$_" }) -join "`n").Trim() }
    } finally {
        $env:PGPASSWORD = $previous
    }
}

function ConvertTo-SqlLiteral([string]$Value) { "'" + $Value.Replace("'", "''") + "'" }
function ConvertTo-SqlIdentifier([string]$Value) { '"' + $Value.Replace('"', '""') + '"' }

function Get-PostgresServiceHint {
    $service = Get-Service -Name 'postgresql*' -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
    if ($service -and "$($service.Status)" -eq 'Running') {
        return [pscustomobject]@{
            Name   = $service.Name
            Status = 'Running'
            Start  = (Get-JdlMessage 'The service is running but this address is unreachable. Check JDL_DB_HOST and JDL_DB_PORT against postgresql.conf.' 'Servis çalışıyor ama bu adresten cevap yok: JDL_DB_HOST / JDL_DB_PORT ve postgresql.conf içindeki port aynı mı?')
        }
    }
    if ($service) {
        return [pscustomobject]@{
            Name   = $service.Name
            Status = "$($service.Status)"
            Start  = (Get-JdlMessage "In an administrator PowerShell: Start-Service $($service.Name)   (see backend/LOCAL_POSTGRES.md)" "Yönetici PowerShell'de: Start-Service $($service.Name)   (ayrıntı: backend/LOCAL_POSTGRES.md)")
        }
    }
    return [pscustomobject]@{
        Name   = $null
        Status = (Get-JdlMessage 'not found' 'bulunamadı')
        Start  = (Get-JdlMessage 'Start the PostgreSQL service or run pg_ctl -D <data-directory> start (see backend/LOCAL_POSTGRES.md)' 'PostgreSQL servisini başlat ya da pg_ctl -D <data klasörü> start (ayrıntı: backend/LOCAL_POSTGRES.md)')
    }
}

function Get-JdlMessage([string]$English, [string]$Turkish) {
    if ($env:JDL_LANG -eq 'tr') { return $Turkish }
    return $English
}
