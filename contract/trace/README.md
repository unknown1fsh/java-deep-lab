# Trace contract

The JSON shape of the trace engine's output (`TraceEvent`, `TraceSummary` and their enums) is a
contract between the backend and the frontend. These files make it testable on both sides.

| File | Content |
|---|---|
| `enums.json` | Allowed values of `eventType`, `layer`, `status`, `observationType` |
| `fixtures/*.json` | Real trace exports (`GET /api/v1/traces/{id}/export`, format `java-deep-lab-trace/v1`) of Product CRUD Lab scenarios. The frontend's import tests (TE-02) round-trip these files through `parseImportedTrace`. |

| Side | Test | Fails when |
|---|---|---|
| Backend | `backend/src/test/java/com/javadeeplab/trace/contract/TraceContractTest.java` | A record's JSON no longer round-trips to the fixtures exactly (field renamed, removed, added or retyped) or a Java enum differs from `enums.json` |
| Frontend | `frontend/src/types/trace.contract.test.ts` | A fixture object has a field the TypeScript type lacks (or vice versa), a value of the wrong type, or a TS enum array differs from `enums.json`; changing a field's TS type without its spec fails `npm run typecheck` |

## Changing the contract on purpose

1. Change the Java record / enum.
2. Update `enums.json` if an enum changed.
3. Start the backend and regenerate the fixtures: `python scripts/contract/generate-trace-fixtures.py`
   (standard library only; the PATCH scenario changes product 3's price in your local database).
4. Update `frontend/src/types/trace.ts` and the specs in `trace.contract.test.ts`.
5. Both test suites must be green in the same commit.
