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

head_ 'Java Deep Lab · ortam doktoru'

head_ 'Araçlar'
if command -v java >/dev/null 2>&1; then
  JAVA_MAJOR="$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
  if [ -z "$JAVA_MAJOR" ]; then problem 'JDK sürümü okunamadı' 'JDK 25 kur ve JAVA_HOME / PATH ayarla.'
  elif [ "$JAVA_MAJOR" -ge 25 ]; then ok "JDK $JAVA_MAJOR"
  elif [ "$JAVA_MAJOR" -ge 21 ]; then warn "JDK $JAVA_MAJOR: çalışır (profil jdk-below-25), önerilen 25."
  else problem "JDK $JAVA_MAJOR çok eski" 'JDK 25 (en az 21) kur ve PATH içinde önce onu göster.'
  fi
else
  problem 'java bulunamadı' 'JDK 25 kur (ör. Temurin) ve PATH / JAVA_HOME ayarla.'
fi

if command -v node >/dev/null 2>&1; then
  NODE_VERSION="$(node -v | sed 's/^v//')"; NODE_MAJOR="${NODE_VERSION%%.*}"
  if [ "$NODE_MAJOR" -ge 24 ]; then ok "Node.js $NODE_VERSION"
  elif [ "$NODE_MAJOR" -ge 20 ]; then warn "Node.js $NODE_VERSION: CI 24 kullanıyor, 24 LTS önerilir."
  else problem "Node.js $NODE_VERSION çok eski" 'Node.js 24 LTS kur.'
  fi
else
  problem 'node bulunamadı' 'Node.js 24 LTS kur (frontend için).'
fi

if PSQL="$(find_psql)"; then ok "psql: $PSQL"
else PSQL=''; problem 'psql bulunamadı' 'PostgreSQL istemcisini kur ve psql komutunu PATH içine ekle.'
fi

head_ "PostgreSQL ($DB_HOST_:$DB_PORT_, db '$DB_NAME_', kullanıcı '$DB_USER_')"
if tcp_open "$DB_HOST_" "$DB_PORT_"; then
  ok "PostgreSQL $DB_HOST_:$DB_PORT_ adresinde dinliyor."
  if [ -n "$PSQL" ]; then
    if out="$(run_psql "$DB_USER_" "$DB_PASSWORD_" "$DB_NAME_" 'SELECT 1')"; then
      ok "'$DB_USER_' ile '$DB_NAME_' veritabanına giriş çalışıyor."
      if count="$(run_psql "$DB_USER_" "$DB_PASSWORD_" "$DB_NAME_" 'SELECT count(*) FROM flyway_schema_history WHERE success')"; then
        ok "Flyway: $count migration uygulanmış."
      else
        warn 'Flyway tabloları henüz yok: ilk backend açılışında kurulur.'
      fi
      # Informational (issue #5): Docker'sız backend testleri bu veritabanını kullanır.
      if [ "$(run_psql "$DB_USER_" "$DB_PASSWORD_" "$DB_NAME_" "SELECT count(*) FROM pg_database WHERE datname = $(sql_literal "$TEST_DB_NAME_")")" = 1 ]; then
        ok "Test veritabanı '$TEST_DB_NAME_' mevcut (./mvnw test -Plocal-db için)."
      else
        warn "Test veritabanı '$TEST_DB_NAME_' yok: Docker'sız testler (./mvnw test -Plocal-db) çalışmaz."
        hint 'scripts/setup-db.sh çalıştır; test veritabanını da oluşturur.'
      fi
    else
      case "$out" in
        *"password authentication failed"*|*"parola doğrulaması"*|*"does not exist"*|*"mevcut değil"*)
          problem "'$DB_USER_' girişi başarısız: $out" 'scripts/setup-db.sh çalıştır (rol varsa parolayı eşitlemek için: --reset-password).' ;;
        *) problem "'$DB_USER_' girişi başarısız: $out" 'backend/LOCAL_POSTGRES.md → "Sık karşılaşılanlar".' ;;
      esac
    fi
  fi
else
  problem "PostgreSQL $DB_HOST_:$DB_PORT_ adresinde cevap vermiyor." "$(postgres_start_hint)"
fi

head_ 'Portlar'
BACKEND_PORT="${SERVER_PORT:-8080}"
check_port() { # PORT NAME EXPECTED_PROCESS HEALTH_URL CONFLICT_HINT
  if ! tcp_open 127.0.0.1 "$1" && ! tcp_open localhost "$1"; then ok "$1 boş: $2 başlatılabilir."; return; fi
  local owner; owner="$(port_owner "$1")"
  if http_ok "$4"; then
    ok "$1: $2 zaten çalışıyor${owner:+ ($owner)}."
  elif [ -n "$owner" ] && [ "${owner#"$3"}" = "$owner" ]; then
    problem "$1 başka bir uygulama tarafından kullanılıyor: $owner" "$5"
  else
    warn "$1 dolu${owner:+ ($owner)} ama $4 cevap vermiyor."
    hint 'Takılı kalmış bir süreç olabilir; o süreci kapat.'
  fi
}
check_port "$BACKEND_PORT" 'Backend' java "http://localhost:$BACKEND_PORT/actuator/health" 'O uygulamayı kapat ya da backend için SERVER_PORT=8090 ver.'
check_port 5173 'Frontend (Vite)' node 'http://127.0.0.1:5173' 'O uygulamayı kapat; Vite 5173 portunu sabit kullanır (strictPort).'

head_ 'Ortam değişkenleri'
OVERRIDES=''
for name in SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD SPRING_PROFILES_ACTIVE; do
  if [ -n "${!name:-}" ]; then OVERRIDES=1; warn "$name tanımlı: application.yml içindeki değeri ezer (değer gösterilmiyor)."; fi
done
if [ -n "$OVERRIDES" ]; then hint 'Bilerek tanımlamadıysan kaldır; proje bağlantı için yalnızca JDL_DB_* okur.'
else ok 'Backend ayarlarını ezen SPRING_DATASOURCE_* / SPRING_PROFILES_ACTIVE yok.'
fi
FOREIGN=''
for name in DB_HOST DB_PORT DB_NAME DB_USER DB_PASSWORD; do [ -n "${!name:-}" ] && FOREIGN="$FOREIGN $name"; done
[ -n "$FOREIGN" ] && printf '      %sBaşka projelere ait%s tanımlı: bu projeyi etkilemez (JDL_ öneki).%s\n' "$C_DIM" "$FOREIGN" "$C_END"

echo
if [ "$FAILURES" -eq 0 ]; then printf '%sHer şey hazır.%s\n' "$C_OK" "$C_END"
else printf '%s%s sorun bulundu. Yukarıdaki → önerilerini uygula ve tekrar çalıştır.%s\n' "$C_FAIL" "$FAILURES" "$C_END"
fi
exit "$FAILURES"
