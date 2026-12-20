English · [Türkçe](CONTRIBUTING.tr.md)

# Contributing

English is the default for the UI, theory, and mentor notes. Keep Turkish translations complete. Use English for code identifiers and comments.

## Start here

Read the [roadmap](https://github.com/unknown1fsh/java-deep-lab/issues/32), check issues labeled `good first issue` or `help wanted`, and coordinate substantial changes on the relevant issue. Follow the [code of conduct](CODE_OF_CONDUCT.md) and use the [private security reporting process](SECURITY.md) for vulnerabilities.

## Set up and test

Follow the [local setup guide](docs/LOCAL_SETUP.md) for JDK 25 (21 also works), Node.js 24, and PostgreSQL 18. Keep credentials and `.env` out of commits.

| Check | Command |
| --- | --- |
| Backend with Testcontainers | `cd backend && ./mvnw verify` |
| Backend with local PostgreSQL | `cd backend && ./mvnw verify -Plocal-db` |
| Java formatting | `cd backend && ./mvnw spotless:check` |
| Frontend types and unit tests | `cd frontend && npm run typecheck && npm test` |
| Frontend lint and formatting | `cd frontend && npm run lint && npm run format:check` |
| Browser tests against PostgreSQL | `cd frontend && npm run e2e` |

## Submit a pull request

Branch from current `main` and use [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/), for example `fix(frontend): render SQL parameters`. Reference the issue, explain the change, and include test evidence. Attach screenshots for UI changes. Keep UTF-8 and existing line endings. Address review feedback in follow-up commits.

Trace contract changes must update Java and TypeScript models and the exported fixtures together. See the [trace contract guide](contract/trace/README.md).

## Add a laboratory

1. Use the **New laboratory proposal** issue form to describe learning objectives and scenarios.
2. Add an English definition under `backend/src/main/resources/laboratories/labs/` and register it in `catalog.json`. See the [Product CRUD definition](backend/src/main/resources/laboratories/labs/product-crud.json) for scenario kinds, parameters, request steps, and expected statuses.
3. Add Turkish text under `labs/i18n/<lab-id>.tr.json` and translate any catalog additions in `catalog.tr.json`. Overlays map JSON Pointers to text and cover every translatable field. Keep paths, bodies, and statuses in the base definition. Requests select language through `?lang=`, then `Accept-Language`. Backend message bundles live alongside the application resources.
4. Keep seed data synthetic and add it under `laboratories/seed/`. Back scenarios with integration tests and cover critical user paths in Playwright.
5. Update the [catalog guide](docs/LABORATORY_CATALOG.md).

Follow the [architecture](docs/ARCHITECTURE.md) and use controller → service/impl → repository boundaries. Mark evidence according to its provenance. Use `OBSERVED` for runtime hooks, `INFERRED` for deductions from observed events, and `SIMULATED` for teaching illustrations.

Contributions are published under the [MIT license](LICENSE).

## Refresh the README visuals

Start the local education backend and Vite with the development database. The capture resets the synthetic Product CRUD Lab data. Install Chromium (`npx playwright install chromium`) and make FFmpeg available on PATH. From `frontend`, set `JDL_CAPTURE_README=1` and run `npx playwright test readme-capture --retries=0`. This produces the English and Turkish GIFs and screenshots in `docs/images/`. Run `python scripts/check-readme.py` from the repository root to verify the bilingual outline and asset budget.
