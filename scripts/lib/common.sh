# Shared helpers for setup-db.sh and doctor.sh (bash on Linux, macOS and Git Bash on Windows).
# Source it: . "$(dirname "$0")/lib/common.sh"

# Same variables and defaults as backend/src/main/resources/application.yml
DB_HOST_="${JDL_DB_HOST:-localhost}"
DB_PORT_="${JDL_DB_PORT:-5432}"
DB_NAME_="${JDL_DB_NAME:-javadeeplab}"
DB_USER_="${JDL_DB_USER:-javadeeplab}"
DB_PASSWORD_="${JDL_DB_PASSWORD:-javadeeplab}"
# Database for Dockerless backend tests (./mvnw test -Plocal-db, issue #5). Must differ from DB_NAME_;
# the backend's LocalTestDatabase guard enforces the same rule.
TEST_DB_NAME_="${JDL_TEST_DB_NAME:-${DB_NAME_}_test}"

if [ -t 1 ]; then
  C_OK=$'\e[32m'; C_FAIL=$'\e[31m'; C_WARN=$'\e[33m'; C_DIM=$'\e[90m'; C_HEAD=$'\e[36m'; C_END=$'\e[0m'
else
  C_OK=''; C_FAIL=''; C_WARN=''; C_DIM=''; C_HEAD=''; C_END=''
fi
ok()   { printf '  %s✔ %s%s\n' "$C_OK" "$1" "$C_END"; }
fail() { printf '  %s✖ %s%s\n' "$C_FAIL" "$1" "$C_END"; }
warn() { printf '  %s! %s%s\n' "$C_WARN" "$1" "$C_END"; }
hint() { printf '      %s→ %s%s\n' "$C_DIM" "$1" "$C_END"; }
head_() { printf '\n%s%s%s\n' "$C_HEAD" "$1" "$C_END"; }

# psql from PATH, otherwise the newest Windows installation (Git Bash)
find_psql() {
  if command -v psql >/dev/null 2>&1; then command -v psql; return 0; fi
  local candidate version best='' best_version=-1
  for candidate in "/c/Program Files/PostgreSQL/"*/bin/psql.exe; do
    [ -x "$candidate" ] || continue
    version="${candidate#/c/Program Files/PostgreSQL/}"; version="${version%%/*}"; version="${version%%.*}"
    case "$version" in ''|*[!0-9]*) continue ;; esac
    if [ "$version" -gt "$best_version" ]; then best="$candidate"; best_version="$version"; fi
  done
  [ -n "$best" ] && printf '%s\n' "$best"
}

# tcp_open HOST PORT: 0 when something accepts connections
tcp_open() {
  if command -v timeout >/dev/null 2>&1; then
    timeout 2 bash -c "exec 3<>/dev/tcp/$1/$2" 2>/dev/null
  else
    (exec 3<>"/dev/tcp/$1/$2") 2>/dev/null
  fi
}

# run_psql USER PASSWORD DATABASE SQL: the password lives only in this call's PGPASSWORD,
# never on the command line, so it does not show up in process listings or logs.
run_psql() {
  PGPASSWORD="$2" "$PSQL" -h "$DB_HOST_" -p "$DB_PORT_" -U "$1" -d "$3" -w -X -q -t -A -v ON_ERROR_STOP=1 -c "$4" 2>&1
}

sql_literal() { printf "'%s'" "${1//\'/\'\'}"; }
sql_ident()   { printf '"%s"' "${1//\"/\"\"}"; }

postgres_start_hint() {
  case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) echo "$(jdl_message "In an administrator PowerShell: Start-Service postgresql-x64-18   (see backend/LOCAL_POSTGRES.md)" "Yönetici PowerShell'de: Start-Service postgresql-x64-18   (ayrıntı: backend/LOCAL_POSTGRES.md)")" ;;
    Darwin) echo "$(jdl_message 'brew services start postgresql@18   (or use Postgres.app)' 'brew services start postgresql@18   (ya da Postgres.app)')" ;;
    *) echo "$(jdl_message 'sudo systemctl start postgresql   (see backend/LOCAL_POSTGRES.md)' 'sudo systemctl start postgresql   (ayrıntı: backend/LOCAL_POSTGRES.md)')" ;;
  esac
}

jdl_message() {
  case "${JDL_LANG:-en}" in
    [Tt][Rr]) printf '%s' "$2" ;;
    *) printf '%s' "$1" ;;
  esac
}
