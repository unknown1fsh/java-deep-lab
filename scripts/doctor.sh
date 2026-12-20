#!/usr/bin/env bash
# Checks that this machine can run Java Deep Lab and says how to fix what is missing.
#
# JDK, Node.js, psql, PostgreSQL reachability, the application database login, ports 8080 / 5173 and
# environment variables that would silently override the backend configuration. Each check prints ✔ / ✖ / !
# with a fix. Exit code: number of failed checks (0 = ready). Passwords are never printed.
#
# Usage: scripts/doctor.sh
set -uo pipefail
. "$(dirname "$0")/lib/common.sh"

FAILURES=0
problem() { FAILURES=$((FAILURES + 1)); fail "$1"; [ -n "${2:-}" ] && hint "$2"; return 0; }

# port_owner PORT: process listening on the port, if the platform can tell
port_owner() {
  if command -v lsof >/dev/null 2>&1; then
    lsof -nP -iTCP:"$1" -sTCP:LISTEN 2>/dev/null | awk 'NR==2 {print $1 " (PID " $2 ")"}'
  elif command -v ss >/dev/null 2>&1; then
    ss -ltnpH "sport = :$1" 2>/dev/null | sed -n 's/.*users:(("\([^"]*\)",pid=\([0-9]*\).*/\1 (PID \2)/p' | head -1
  elif command -v netstat >/dev/null 2>&1; then
    local pid
    pid="$(netstat -ano 2>/dev/null | awk -v p=":$1" '$2 ~ p"$" && $4 == "LISTENING" {print $5; exit}')"
    if [ -n "$pid" ]; then
      local name
      name="$(tasklist //FI "PID eq $pid" //FO CSV //NH 2>/dev/null | head -1 | cut -d, -f1 | tr -d '"' | sed 's/\.exe$//')"
      echo "${name:-?} (PID $pid)"
    fi
  fi
}

http_ok() { command -v curl >/dev/null 2>&1 && curl -fsS -m 3 -o /dev/null "$1"; }

head_ "$(jdl_message 'Java Deep Lab · environment doctor' 'Java Deep Lab · ortam doktoru')"

head_ "$(jdl_message 'Tools' 'Araçlar')"
if command -v java >/dev/null 2>&1; then
  JAVA_MAJOR="$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
  if [ -z "$JAVA_MAJOR" ]; then problem "$(jdl_message 'Could not read the JDK version' 'JDK sürümü okunamadı')" "$(jdl_message 'Install JDK 25 and configure JAVA_HOME and PATH.' 'JDK 25 kur ve JAVA_HOME / PATH ayarla.')"
  elif [ "$JAVA_MAJOR" -ge 25 ]; then ok "JDK $JAVA_MAJOR"
  elif [ "$JAVA_MAJOR" -ge 21 ]; then warn "$(jdl_message "JDK $JAVA_MAJOR: works (jdk-below-25 profile). JDK 25 is recommended." "JDK $JAVA_MAJOR: çalışır (profil jdk-below-25), önerilen 25.")"
  else problem "$(jdl_message "JDK $JAVA_MAJOR is too old" "JDK $JAVA_MAJOR çok eski")" "$(jdl_message 'Install JDK 25 (minimum 21) and put it first on PATH.' 'JDK 25 (en az 21) kur ve PATH içinde önce onu göster.')"
  fi
else
  problem "$(jdl_message 'java was not found' 'java bulunamadı')" "$(jdl_message 'Install JDK 25 (e.g. Temurin) and configure PATH and JAVA_HOME.' 'JDK 25 kur (ör. Temurin) ve PATH / JAVA_HOME ayarla.')"
fi

if command -v node >/dev/null 2>&1; then
  NODE_VERSION="$(node -v | sed 's/^v//')"; NODE_MAJOR="${NODE_VERSION%%.*}"
  if [ "$NODE_MAJOR" -ge 24 ]; then ok "Node.js $NODE_VERSION"
  elif [ "$NODE_MAJOR" -ge 20 ]; then warn "$(jdl_message "Node.js $NODE_VERSION: CI uses Node 24. Node 24 LTS is recommended." "Node.js $NODE_VERSION: CI 24 kullanıyor, 24 LTS önerilir.")"
  else problem "$(jdl_message "Node.js $NODE_VERSION is too old" "Node.js $NODE_VERSION çok eski")" "$(jdl_message 'Install Node.js 24 LTS.' 'Node.js 24 LTS kur.')"
  fi
else
  problem "$(jdl_message 'node was not found' 'node bulunamadı')" "$(jdl_message 'Install Node.js 24 LTS (for the frontend).' 'Node.js 24 LTS kur (frontend için).')"
fi

if PSQL="$(find_psql)"; then ok "psql: $PSQL"
else PSQL=''; problem "$(jdl_message 'psql was not found' 'psql bulunamadı')" "$(jdl_message 'Install the PostgreSQL client and add psql to PATH.' 'PostgreSQL istemcisini kur ve psql komutunu PATH içine ekle.')"
fi

head_ "$(jdl_message "PostgreSQL ($DB_HOST_:$DB_PORT_, db '$DB_NAME_', user '$DB_USER_')" "PostgreSQL ($DB_HOST_:$DB_PORT_, db '$DB_NAME_', kullanıcı '$DB_USER_')")"
if tcp_open "$DB_HOST_" "$DB_PORT_"; then
  ok "$(jdl_message "PostgreSQL is listening on $DB_HOST_:$DB_PORT_." "PostgreSQL $DB_HOST_:$DB_PORT_ adresinde dinliyor.")"
  if [ -n "$PSQL" ]; then
    if out="$(run_psql "$DB_USER_" "$DB_PASSWORD_" "$DB_NAME_" 'SELECT 1')"; then
      ok "$(jdl_message "'$DB_USER_' → '$DB_NAME_' login succeeded." "'$DB_USER_' ile '$DB_NAME_' veritabanına giriş çalışıyor.")"
      if count="$(run_psql "$DB_USER_" "$DB_PASSWORD_" "$DB_NAME_" 'SELECT count(*) FROM flyway_schema_history WHERE success')"; then
        ok "$(jdl_message "Flyway: $count migrations applied." "Flyway: $count migration uygulanmış.")"
      else
        warn "$(jdl_message 'Flyway tables will be created on first backend startup.' 'Flyway tabloları henüz yok: ilk backend açılışında kurulur.')"
      fi
      # Informational (issue #5): Docker'sız backend testleri bu veritabanını kullanır.
      if [ "$(run_psql "$DB_USER_" "$DB_PASSWORD_" "$DB_NAME_" "SELECT count(*) FROM pg_database WHERE datname = $(sql_literal "$TEST_DB_NAME_")")" = 1 ]; then
        ok "$(jdl_message "Test database '$TEST_DB_NAME_' exists for ./mvnw test -Plocal-db." "Test veritabanı '$TEST_DB_NAME_' mevcut (./mvnw test -Plocal-db için).")"
      else
        warn "$(jdl_message "Test database '$TEST_DB_NAME_' is missing. Docker-free tests require it." "Test veritabanı '$TEST_DB_NAME_' yok: Docker'sız testler (./mvnw test -Plocal-db) çalışmaz.")"
        hint "$(jdl_message 'scripts/setup-db.sh creates the test database as well.' 'scripts/setup-db.sh çalıştır; test veritabanını da oluşturur.')"
      fi
    else
      case "$out" in
        *"password authentication failed"*|*"parola doğrulaması"*|*"does not exist"*|*"mevcut değil"*)
          problem "$(jdl_message "'$DB_USER_' login failed: $out" "'$DB_USER_' girişi başarısız: $out")" "$(jdl_message 'scripts/setup-db.sh (use this option to update an existing role'\''s password: --reset-password).' 'scripts/setup-db.sh çalıştır (rol varsa parolayı eşitlemek için: --reset-password).')" ;;
        *) problem "$(jdl_message "'$DB_USER_' login failed: $out" "'$DB_USER_' girişi başarısız: $out")" "$(jdl_message 'backend/LOCAL_POSTGRES.md → "Troubleshooting".' 'backend/LOCAL_POSTGRES.md → "Sık karşılaşılanlar".')" ;;
      esac
    fi
  fi
else
  problem "$(jdl_message "PostgreSQL is unreachable at $DB_HOST_:$DB_PORT_." "PostgreSQL $DB_HOST_:$DB_PORT_ adresinde cevap vermiyor.")" "$(postgres_start_hint)"
fi

head_ "$(jdl_message 'Ports' 'Portlar')"
BACKEND_PORT="${SERVER_PORT:-8080}"
check_port() { # PORT NAME EXPECTED_PROCESS HEALTH_URL CONFLICT_HINT
  if ! tcp_open 127.0.0.1 "$1" && ! tcp_open localhost "$1"; then ok "$(jdl_message "$1 is free. Start $2 when ready." "$1 boş: $2 başlatılabilir.")"; return; fi
  local owner; owner="$(port_owner "$1")"
  if http_ok "$4"; then
    ok "$(jdl_message "$1: $2 is already running${owner:+ ($owner)}." "$1: $2 zaten çalışıyor${owner:+ ($owner)}.")"
  elif [ -n "$owner" ] && [ "${owner#"$3"}" = "$owner" ]; then
    problem "$(jdl_message "$1 is in use by another application: $owner" "$1 başka bir uygulama tarafından kullanılıyor: $owner")" "$5"
  else
    warn "$(jdl_message "Port $1 is in use${owner:+ ($owner)}, but $4 does not respond." "$1 dolu${owner:+ ($owner)} ama $4 cevap vermiyor.")"
    hint "$(jdl_message 'Check for a stuck process and stop it.' 'Takılı kalmış bir süreç olabilir; o süreci kapat.')"
  fi
}
check_port "$BACKEND_PORT" 'Backend' java "http://localhost:$BACKEND_PORT/actuator/health" "$(jdl_message 'Stop the other application or set SERVER_PORT=8090 for the backend.' 'O uygulamayı kapat ya da backend için SERVER_PORT=8090 ver.')"
check_port 5173 'Frontend (Vite)' node 'http://127.0.0.1:5173' "$(jdl_message 'Stop the other application. Vite requires port 5173 (strictPort).' 'O uygulamayı kapat; Vite 5173 portunu sabit kullanır (strictPort).')"

head_ "$(jdl_message 'Environment variables' 'Ortam değişkenleri')"
OVERRIDES=''
for name in SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD SPRING_PROFILES_ACTIVE; do
  if [ -n "${!name:-}" ]; then OVERRIDES=1; warn "$(jdl_message "$name overrides application.yml (value hidden)." "$name tanımlı: application.yml içindeki değeri ezer (değer gösterilmiyor).")"; fi
done
if [ -n "$OVERRIDES" ]; then hint "$(jdl_message 'Remove unintentional overrides. The project uses JDL_DB_* for its database connection.' 'Bilerek tanımlamadıysan kaldır; proje bağlantı için yalnızca JDL_DB_* okur.')"
else ok "$(jdl_message 'No SPRING_DATASOURCE_* or SPRING_PROFILES_ACTIVE overrides.' 'Backend ayarlarını ezen SPRING_DATASOURCE_* / SPRING_PROFILES_ACTIVE yok.')"
fi
FOREIGN=''
for name in DB_HOST DB_PORT DB_NAME DB_USER DB_PASSWORD; do [ -n "${!name:-}" ] && FOREIGN="$FOREIGN $name"; done
[ -n "$FOREIGN" ] && printf "$(jdl_message '      %sVariables from other projects:%s (this project uses the JDL_ prefix).%s\n' '      %sBaşka projelere ait%s tanımlı: bu projeyi etkilemez (JDL_ öneki).%s\n')" "$C_DIM" "$FOREIGN" "$C_END"

echo
if [ "$FAILURES" -eq 0 ]; then printf "$(jdl_message '%sEverything is ready.%s\n' '%sHer şey hazır.%s\n')" "$C_OK" "$C_END"
else printf "$(jdl_message '%s%s issues found. Follow the hints above and run again.%s\n' '%s%s sorun bulundu. Yukarıdaki → önerilerini uygula ve tekrar çalıştır.%s\n')" "$C_FAIL" "$FAILURES" "$C_END"
fi
exit "$FAILURES"
