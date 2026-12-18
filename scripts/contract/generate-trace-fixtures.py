#!/usr/bin/env python3
"""Regenerate the trace contract fixtures from a running backend.

The fixtures in contract/trace/fixtures/ are real exports (GET /api/v1/traces/{id}/export) of
Product CRUD Lab scenarios. Both the backend (TraceContractTest) and the frontend
(trace.contract.test.ts) test against them, so a change to TraceEvent / TraceSummary on either
side breaks a test until the other side and the fixtures are updated together.

Usage (backend running on the education profile, default http://localhost:8080):

    python scripts/contract/generate-trace-fixtures.py [--base-url URL]

Standard library only. The lab data is reset first (as admin) so that the PATCH really changes
the price and the fixture contains the UPDATE statement and the PostUpdate entity event.
"""
import argparse
import json
import time
import urllib.error
import urllib.request
from pathlib import Path

SESSION = "contract-fixtures"
LAB = "product-crud"
OUT = Path(__file__).resolve().parents[2] / "contract" / "trace" / "fixtures"


def call(base, method, path, *, token=None, body=None, scenario=None):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(base + path, data=data, method=method)
    req.add_header("Accept", "application/json")
    if data is not None:
        req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    if scenario:
        req.add_header("X-Lab-Session", SESSION)
        req.add_header("X-Lab-Id", LAB)
        req.add_header("X-Lab-Scenario", scenario)
    try:
        with urllib.request.urlopen(req) as res:
            return res.status, res.headers, json.loads(res.read() or b"null")
    except urllib.error.HTTPError as err:
        payload = err.read()
        return err.code, err.headers, (json.loads(payload) if payload else None)


def token_for(base, username):
    status, _, body = call(base, "POST", "/api/v1/auth/demo-login", body={"username": username})
    assert status == 200, f"demo-login {username} -> {status}"
    return body["accessToken"]


def export(base, trace_id):
    # The trace completes asynchronously right after the response; wait until it is marked complete.
    for _ in range(50):
        status, _, body = call(base, "GET", f"/api/v1/traces/{trace_id}/export")
        if status == 200 and body["summary"]["completed"]:
            return body
        time.sleep(0.1)
    raise SystemExit(f"trace {trace_id} did not complete")


def record(base, name, method, path, expected, *, token=None, body=None):
    status, headers, _ = call(base, method, path, token=token, body=body, scenario=name)
    assert status == expected, f"{name}: expected {expected}, got {status}"
    trace = export(base, headers["X-Trace-Id"])
    OUT.mkdir(parents=True, exist_ok=True)
    target = OUT / f"{name}.json"
    target.write_text(json.dumps(trace, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"{target.relative_to(OUT.parents[2])}: {len(trace['events'])} events")


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--base-url", default="http://localhost:8080")
    base = parser.parse_args().base_url.rstrip("/")

    status, _, _ = call(base, "POST", f"/api/v1/laboratories/{LAB}/reset", token=token_for(base, "admin"))
    if status != 200:
        raise SystemExit(f"lab reset failed: HTTP {status}")

    manager = token_for(base, "manager")
    _, _, product = call(base, "GET", "/api/v1/products/3", token=manager)

    record(base, "patch-product", "PATCH", "/api/v1/products/3", 200, token=manager,
           body={"price": 775.25, "version": product["version"]})
    record(base, "create-product-duplicate-sku", "POST", "/api/v1/products", 409, token=manager,
           body={"sku": "JDL-BOOK-001", "name": "Kopya ürün", "description": None, "price": 10,
                 "currency": "TRY", "stockQuantity": 1, "categoryId": 1, "status": "DRAFT"})
    record(base, "create-product-invalid", "POST", "/api/v1/products", 400, token=manager,
           body={"sku": "bad sku!", "name": "", "price": -5, "currency": "tl", "stockQuantity": -1,
                 "categoryId": None})
    record(base, "delete-product-forbidden", "DELETE", "/api/v1/products/3", 403, token=manager)
    record(base, "unauthenticated-request", "GET", "/api/v1/products", 401)


if __name__ == "__main__":
    main()
