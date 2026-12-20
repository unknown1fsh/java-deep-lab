English · [Türkçe](LOCAL_POSTGRES.tr.md)

# Local PostgreSQL

Use PostgreSQL 18 on port 5432. Windows installations often register the service as `postgresql-x64-18`.

Start it from an administrator PowerShell:

```powershell
Start-Service postgresql-x64-18
```

For a cluster you own and manage directly, use `pg_ctl -D <data-directory> start`. Add the PostgreSQL `bin` directory to PATH so the setup scripts can find `psql`.

Run `./scripts/setup-db.ps1` in PowerShell or `bash scripts/setup-db.sh` in Bash from the repository root. Supply the PostgreSQL administrative password when prompted. The scripts create `javadeeplab` and `javadeeplab_test` and leave existing roles and databases in place by default. Local development uses `javadeeplab` as the default role and password. Flyway creates tables when the backend starts.

Set `JDL_DB_HOST`, `JDL_DB_PORT`, `JDL_DB_NAME`, `JDL_DB_USER`, and `JDL_DB_PASSWORD` to use different development settings. For Docker-free tests, run `./mvnw verify -Plocal-db` from `backend`. The test profile requires a dedicated database with the `_test` suffix and can clean its schema.

| Symptom | Check |
| --- | --- |
| Connection refused | Check PostgreSQL is running and listening on the configured host and port. |
| Password authentication failed | Check the configured role and `JDL_DB_PASSWORD`. The application uses `JDL_DB_*` settings. |
| Windows service access denied | Start PowerShell as administrator to manage the service. |
| Port 8080 occupied | Free the backend port or change `SERVER_PORT` and update the frontend proxy target. |

See the [local setup guide](../docs/LOCAL_SETUP.md) for the rest of the stack.
