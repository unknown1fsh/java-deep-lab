English · [Türkçe](DEPLOYMENT.tr.md)

# Deployment (public demo)

The public demo runs on Heroku as **one dyno and one PostgreSQL database**. The frontend is built into the Spring Boot jar, so the browser talks to a single origin: no CORS, and Server-Sent Events and the WebSocket channel stay inside the CSP's `connect-src 'self'`.

| Piece | What it is |
| --- | --- |
| Image | `Dockerfile` at the repo root (Heroku uses the Dockerfile's folder as the build context), built by Heroku from `heroku.yml` (container stack). Local development needs no Docker. |
| Profile | `public-demo` ([SECURITY.md](../SECURITY.md#public-demo)): trace isolation, rate limits, scheduled data reset. |
| Database | Heroku Postgres. `DATABASE_URL` becomes the JDBC settings at startup (`DatabaseUrlEnvironmentPostProcessor`, TLS required). |
| Port | Heroku sets `PORT`; `application.yml` reads it. |
| Memory | `-Xmx256m -XX:+UseSerialGC`: a fixed heap, because a RAM percentage overshot the 512 MB quota on Heroku (R14). |

## Cost

| Resource | Plan | Monthly ceiling |
| --- | --- | --- |
| Dyno | Basic (never sleeps, custom domain, automatic TLS) | $7 |
| Database | Heroku Postgres Essential-0 | $5 |
| **Total** | | **$12** |

Heroku prices each resource by the second with a monthly ceiling, so traffic does not raise the bill; only adding resources or scaling does. The GitHub Student Developer Pack credit ($13 a month) covers this. Rules for this deployment:

- Add no other add-on and do not scale the dyno: third-party add-ons are not covered by the student credit.
- Do not choose the Eco plan: it sleeps when idle, so the first visitor waits for a cold start.

## One-time setup

Run with the [Heroku CLI](https://devcenter.heroku.com/articles/heroku-cli) logged in. `APP` is the Heroku app name.

```bash
heroku apps:create APP --region eu
heroku stack:set container -a APP
heroku addons:create heroku-postgresql:essential-0 -a APP
heroku config:set -a APP \
  LAB_JWT_SECRET="$(openssl rand -base64 48)" \
  LAB_CORS_ALLOWED_ORIGINS=https://javadeeplab.dev \
  LAB_DEMO_PASSWORD="<demo password shown in the README>"
heroku ps:type web=basic -a APP
```

Custom domain:

```bash
heroku domains:add javadeeplab.dev -a APP   # prints the DNS target
heroku certs:auto:enable -a APP              # automatic TLS (ACM)
```

At the DNS provider, point the apex `javadeeplab.dev` at the printed DNS target with an `ANAME`/`ALIAS` record (an apex cannot hold a `CNAME`). `.dev` is HSTS-preloaded: browsers only open it over HTTPS, which ACM provides once DNS resolves.

## Continuous deployment

The `Deploy to Heroku` job in `.github/workflows/ci.yml` runs on `main` after every other check, including the deploy image job, is green. It pushes the commit to Heroku, waits for `/actuator/health`, then runs the live smoke test (`frontend/e2e-live`) against the demo. Repository settings it needs:

| Kind | Name | Value |
| --- | --- | --- |
| Secret | `HEROKU_API_KEY` | `heroku authorizations:create -d "GitHub Actions deploy"` |
| Variable | `HEROKU_APP_NAME` | the Heroku app name |
| Variable | `DEMO_URL` | `https://javadeeplab.dev` |

Without them the job skips the deploy, so forks stay green.

## Checks

- **In CI, on every pull request:** the deploy image is built and started with only `DATABASE_URL` and `PORT` in a 512 MB container, the live smoke test runs against it, and OWASP ZAP scans it.
- **Live smoke test by hand:** `cd frontend && E2E_BASE_URL=https://javadeeplab.dev npx playwright test -c playwright.live.config.ts`. It fails on uncaught errors and on any CSP violation.
- **Rollback:** `heroku releases -a APP`, then `heroku releases:rollback vNN -a APP`.

## Measurements

| Measurement | Value | Where |
| --- | --- | --- |
| Startup (jar with frontend, `public-demo`, `DATABASE_URL`) | 7–9 s | local, JDK 21 |
| Memory after a scenario run, 300 MB heap | about 360 MB working set | local |
| Startup on the Basic dyno | 11–14 s (Spring), up about 12 s after the process starts | Heroku, 2026-12-23 |
| Memory on the Basic dyno, 256 MB heap | 362 MB idle, 381 MB after the live smoke, quota 512 MB | Heroku `log-runtime-metrics` |
