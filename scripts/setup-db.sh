#!/usr/bin/env bash
# Creates the Java Deep Lab database role and database in a local PostgreSQL (idempotent).
#
# Creates the role and the databases if they are missing, leaves them untouched if they exist.
# Also creates <JDL_DB_NAME>_test for Dockerless backend tests (./mvnw test -Plocal-db, issue #5;
# JDL_TEST_DB_NAME overrides, but it must differ from JDL_DB_NAME).
# Names and the application password come from JDL_DB_HOST / JDL_DB_PORT / JDL_DB_NAME / JDL_DB_USER /
# JDL_DB_PASSWORD with the backend's defaults. The superuser password is asked without echo, or taken from
# PGPASSWORD when set (automation). No password is printed, logged, written to a file or put on a command line.
#
# Usage: scripts/setup-db.sh [--superuser postgres] [--reset-password]
set -euo pipefail
. "$(dirname "$0")/lib/common.sh"

SUPERUSER=postgres
RESET_PASSWORD=false
while [ $# -gt 0 ]; do
  case "$1" in
    --superuser) SUPERUSER="$2"; shift 2 ;;
    --reset-password) RESET_PASSWORD=true; shift ;;
    -h|--help) sed -n '2,10p' "$0"; exit 0 ;;
    *) echo "Bilinmeyen seçenek: $1" >&2; exit 2 ;;
  esac
done

head_ "Java Deep Lab · veritabanı kurulumu ($DB_HOST_:$DB_PORT_)"

if [ "$TEST_DB_NAME_" = "$DB_NAME_" ]; then
  fail "Test veritabanı adı ('$TEST_DB_NAME_') uygulama veritabanıyla aynı olamaz."
  hint 'JDL_TEST_DB_NAME farklı bir ad vermelidir (varsayılan: <JDL_DB_NAME>_test).'
  exit 1
fi

if ! PSQL="$(find_psql)"; then
  fail 'psql bulunamadı.'
  hint 'PostgreSQL istemcisini kur ve psql komutunu PATH içine ekle.'
  exit 1
fi

if ! tcp_open "$DB_HOST_" "$DB_PORT_"; then
  fail "PostgreSQL $DB_HOST_:$DB_PORT_ adresinde cevap vermiyor."
  hint "$(postgres_start_hint)"
  exit 1
fi

if [ -z "${PGPASSWORD:-}" ]; then
  read -rsp "  '$SUPERUSER' süper kullanıcı parolası: " SUPER_PASSWORD
  echo
else
  printf '  %sPGPASSWORD ortam değişkeni kullanılıyor.%s\n' "$C_DIM" "$C_END"
  SUPER_PASSWORD="$PGPASSWORD"
fi
trap 'SUPER_PASSWORD=' EXIT

admin() {
  local out
  if ! out="$(run_psql "$SUPERUSER" "$SUPER_PASSWORD" "${2:-postgres}" "$1")"; then
    # stderr: callers capture or discard stdout, the error must still reach the terminal
    fail "psql hatası: $out" >&2
    case "$out" in
      *"password authentication failed"*|*"parola doğrulaması"*) hint "'$SUPERUSER' parolası yanlış. Tekrar çalıştır ve doğru parolayı gir." >&2 ;;
    esac
    exit 1
  fi
  printf '%s' "$out"
}

ROLE_LIT="$(sql_literal "$DB_USER_")"; ROLE_ID="$(sql_ident "$DB_USER_")"
DB_LIT="$(sql_literal "$DB_NAME_")";   DB_ID="$(sql_ident "$DB_NAME_")"
PASS_LIT="$(sql_literal "$DB_PASSWORD_")"

admin 'SELECT 1' >/dev/null
ok "'$SUPERUSER' ile bağlanıldı."

ROLE_COUNT="$(admin "SELECT count(*) FROM pg_roles WHERE rolname = $ROLE_LIT")"
if [ "$ROLE_COUNT" != 1 ]; then
  admin "CREATE ROLE $ROLE_ID LOGIN PASSWORD $PASS_LIT" >/dev/null
  ok "Rol '$DB_USER_' oluşturuldu."
elif [ "$RESET_PASSWORD" = true ]; then
  admin "ALTER ROLE $ROLE_ID WITH LOGIN PASSWORD $PASS_LIT" >/dev/null
  ok "Rol '$DB_USER_' zaten vardı; parolası JDL_DB_PASSWORD ile güncellendi."
else
  ok "Rol '$DB_USER_' zaten var, dokunulmadı."
fi

DB_COUNT="$(admin "SELECT count(*) FROM pg_database WHERE datname = $DB_LIT")"
if [ "$DB_COUNT" != 1 ]; then
  admin "CREATE DATABASE $DB_ID OWNER $ROLE_ID ENCODING 'UTF8' TEMPLATE template0" >/dev/null
  ok "Veritabanı '$DB_NAME_' oluşturuldu (sahibi '$DB_USER_')."
else
  OWNER="$(admin "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = $DB_LIT")"
  if [ "$OWNER" = "$DB_USER_" ]; then
    ok "Veritabanı '$DB_NAME_' zaten var, dokunulmadı."
  else
    warn "Veritabanı '$DB_NAME_' var ama sahibi '$OWNER'. Flyway tablo oluşturamayabilir."
    hint "Gerekirse: ALTER DATABASE $DB_ID OWNER TO $ROLE_ID;"
  fi
fi
# Issue #5: separate database for Dockerless backend tests (./mvnw test -Plocal-db).
# Runs before SUPER_PASSWORD is cleared: admin() still needs it.
TEST_DB_LIT="$(sql_literal "$TEST_DB_NAME_")"; TEST_DB_ID="$(sql_ident "$TEST_DB_NAME_")"
TEST_DB_COUNT="$(admin "SELECT count(*) FROM pg_database WHERE datname = $TEST_DB_LIT")"
if [ "$TEST_DB_COUNT" != 1 ]; then
  admin "CREATE DATABASE $TEST_DB_ID OWNER $ROLE_ID ENCODING 'UTF8' TEMPLATE template0" >/dev/null
  ok "Test veritabanı '$TEST_DB_NAME_' oluşturuldu (sahibi '$DB_USER_')."
else
  ok "Test veritabanı '$TEST_DB_NAME_' zaten var, dokunulmadı."
fi

SUPER_PASSWORD=

if out="$(run_psql "$DB_USER_" "$DB_PASSWORD_" "$DB_NAME_" 'SELECT current_user')"; then
  ok "'$DB_USER_' ile '$DB_NAME_' veritabanına giriş çalışıyor."
  printf '\n%sHazır. Tabloları backend açılışında Flyway kurar. Docker olmadan test için: ./mvnw test -Plocal-db%s\n' "$C_HEAD" "$C_END"
  printf '%sKontrol için: scripts/doctor.sh%s\n' "$C_HEAD" "$C_END"
  exit 0
fi
fail "'$DB_USER_' ile giriş başarısız: $out"
hint 'Rol önceden farklı bir parolayla oluşturulmuş olabilir: scripts/setup-db.sh --reset-password'
exit 1
