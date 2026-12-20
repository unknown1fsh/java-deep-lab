English · [Türkçe](LOCAL_SETUP.tr.md)

# Local setup

Use JDK 25 or later, PostgreSQL 18, and Node.js 24 LTS. JDK 21 also works through the Maven `jdk-below-25` profile. The backend and frontend run as separate processes.

## Start PostgreSQL and prepare the databases

Start PostgreSQL on port 5432 and run the appropriate commands from the repository root.

| Shell | Create the development and test databases | Check setup |
| --- | --- | --- |
| PowerShell | `./scripts/setup-db.ps1` | `./scripts/doctor.ps1` |
| Bash | `bash scripts/setup-db.sh` | `bash scripts/doctor.sh` |

Both scripts default to English. Set `JDL_LANG=tr` for Turkish output. See [local PostgreSQL](../backend/LOCAL_POSTGRES.md) for connection variables and Windows startup help.

## Run the application

In IntelliJ IDEA, open `backend/pom.xml` as a Maven project and use **Backend (education)**. From a terminal, run:

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=education
```

On Windows, use `mvnw.cmd` in place of `./mvnw`. Flyway applies migrations on startup.

Open a second terminal at the repository root:

```bash
cd frontend
npm ci
npm run dev
```

VS Code can also use the checked-in Edge and Chrome launch configurations. Open [Vite](http://127.0.0.1:5173), choose **Product CRUD Lab**, run **PATCH**, and inspect the SQL and timeline. The backend listens on port 8080.

## Demo users and tests

The local education profile seeds `admin`, `manager`, `customer`, `auditor`, and `locked.user`. Admin can reset the lab. Manager can create and update products. Customer and auditor have read access. The locked account illustrates rejected login. See the [README demo users](../README.md) for the synthetic password.

Use **Backend tests (local DB)** in IntelliJ or run `./mvnw verify -Plocal-db` from `backend` to test with `javadeeplab_test`. The default backend test profile uses Testcontainers and requires Docker.
