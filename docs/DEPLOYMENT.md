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

Heroku prices each resource by the second with a monthly ceiling, so traffic does not raise the bill; only adding resources or scaling does. The GitHub Student Developer Pack credit covers this: $312 (24 × $13), valid until 2028-11-30. Rules for this deployment:

- Add no other add-on and do not scale the dyno: third-party add-ons are not covered by the student credit.
- Do not choose the Eco plan: it sleeps when idle, so the first visitor waits for a cold start.

### Cost guard

Heroku has no spending cap, so [`scripts/heroku_cost_guard.py`](../scripts/heroku_cost_guard.py) is the cap. It reads the account through the Platform API (apps, dyno formation, add-ons and their prices, the credit balance and expiry, the open invoice) and fails closed: an unknown price counts as a trip.

| Trigger | Action |
| --- | --- |
| Another app, another process type, more than 1 web dyno, a size other than Basic | Stop |
| A paid add-on other than Postgres Essential-0, or an add-on without a price | Stop, and the add-on is flagged |
| Projected month above $12 | Stop |
| This month heading above $12.50: charges so far plus the rest of the month at the current rate (the $13 monthly credit minus a 50¢ margin, because anything above it goes to the card) | Stop; purge if even the database alone would cross it |
| Credit (minus the open invoice) below 2 months of the projected cost, or expiring within 45 days | Stop |
| Credit below 1 month, expiring within 10 days, or no credit left | Purge |

- **Stop:** maintenance mode on, so visitors see Heroku's maintenance page, and every dyno of every app scaled to 0. Dyno charges end.
- **Purge:** stop, then delete the paid add-ons (the database keeps billing while the dynos are off). It deletes only when the repository variable `COST_GUARD_DELETE_PAID_ADDONS` is `true`; otherwise the failed run asks for it to be done by hand. The demo database holds only synthetic data.

It runs every hour ([`cost-guard.yml`](../.github/workflows/cost-guard.yml)) and before every deploy. A trip fails the run, so GitHub emails the owner. A stopped demo stays stopped: the guard never restarts it, and the deploy job refuses to deploy over it (exit code 3). To restart after fixing the cause, run `heroku maintenance:off -a APP` and `heroku ps:scale web=1:basic -a APP`. Run `python3 scripts/heroku_cost_guard.py --dry-run` to see what it would do.

GitHub pauses scheduled workflows in a repository with no activity for 60 days. The repository page then shows a banner; re-enable the workflow from the Actions tab.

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
