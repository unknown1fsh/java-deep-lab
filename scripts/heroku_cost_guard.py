#!/usr/bin/env python3
"""Heroku cost guard for the public demo (#37).

Heroku has no spending cap, so this script is the cap. It reads the account through the Platform
API and stops the demo before a charge can reach the card:

* stage 1 (stop): maintenance mode on (Heroku serves its maintenance page) and every dyno of every
  app scaled to 0, so dyno charges stop.
* stage 2 (purge, only with COST_GUARD_DELETE_PAID_ADDONS=true): paid add-ons are deleted, because
  an add-on keeps billing while the dynos are off. The demo database holds only synthetic data.

It trips on anything outside the approved setup (another app, another dyno size or count, another
paid add-on, a projected month above the budget) and when the credit runs low or is about to expire.
It fails closed: an unknown price or an API error counts as a trip.

Exit codes: 0 healthy or already stopped, 1 tripped in this run, 2 the account could not be read,
3 healthy but stopped with --require-running (the deploy job uses it so it never restarts a stopped demo).
Usage: heroku_cost_guard.py [--dry-run] [--require-running]   (env: HEROKU_API_KEY, HEROKU_APP_NAME, see Config)
"""

from __future__ import annotations

import json
import os
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from datetime import datetime, timezone

API = "https://api.heroku.com"


@dataclass(frozen=True)
class Config:
    app: str
    allowed_formation: dict[str, tuple[int, str]]  # process type -> (max quantity, size, lower case)
    allowed_addons: frozenset[str]  # plan names
    max_monthly_cents: int
    monthly_credit_cents: int  # the free credit each calendar month; above it the card is charged
    monthly_margin_cents: int  # kept unused below that credit (the guard runs hourly)
    min_runway_months: float  # stage 1 when the credit covers fewer months than this
    stop_days_before_expiry: int  # stage 1 this many days before the credit expires
    purge_days_before_expiry: int  # stage 2 this many days before the credit expires
    delete_paid_addons: bool

    @staticmethod
    def from_env(env: dict[str, str]) -> "Config":
        formation: dict[str, tuple[int, str]] = {}
        for item in env.get("COST_GUARD_FORMATION", "web:1:basic").split(","):
            kind, qty, size = item.strip().split(":")
            formation[kind] = (int(qty), size.lower())
        return Config(
            app=env["HEROKU_APP_NAME"],
            allowed_formation=formation,
            allowed_addons=frozenset(
                p.strip() for p in env.get("COST_GUARD_ADDONS", "heroku-postgresql:essential-0").split(",") if p.strip()
            ),
            max_monthly_cents=int(env.get("COST_GUARD_MAX_MONTHLY_CENTS", "1200")),
            monthly_credit_cents=int(env.get("COST_GUARD_MONTHLY_CREDIT_CENTS", "1300")),
            monthly_margin_cents=int(env.get("COST_GUARD_MONTHLY_MARGIN_CENTS", "50")),
            min_runway_months=float(env.get("COST_GUARD_MIN_RUNWAY_MONTHS", "2")),
            stop_days_before_expiry=int(env.get("COST_GUARD_STOP_DAYS", "45")),
            purge_days_before_expiry=int(env.get("COST_GUARD_PURGE_DAYS", "10")),
            delete_paid_addons=env.get("COST_GUARD_DELETE_PAID_ADDONS", "false").lower() == "true",
        )


@dataclass
class Snapshot:
    """What the account looks like; built from the API or by hand in tests."""

    apps: list[dict]  # {"name", "maintenance"}
    formations: dict[str, list[dict]]  # app -> [{"type", "quantity", "size"}]
    addons: list[dict]  # {"id", "app", "plan", "cents"} (cents None = unknown price)
    dyno_cents: dict[str, int | None]  # size (lower case) -> monthly cents
    credits: list[dict]  # {"balance", "expires_at"}
    open_charges_cents: int  # charges so far this calendar month (the current month's invoice)
    now: datetime


@dataclass
class Decision:
    stage: int = 0  # 0 healthy, 1 stop, 2 purge
    reasons: list[str] = field(default_factory=list)
    unexpected_addons: list[dict] = field(default_factory=list)
    monthly_cents: int = 0
    remaining_cents: int = 0
    month_end_cents: int = 0  # this month's charges so far plus the rest of the month at the current rate

    def trip(self, stage: int, reason: str) -> None:
        self.stage = max(self.stage, stage)
        self.reasons.append(reason)


def decide(cfg: Config, s: Snapshot) -> Decision:
    d = Decision()

    for app in s.apps:
        if app["name"] != cfg.app:
            d.trip(1, f"unexpected app '{app['name']}' on the account")

    monthly = 0
    for app_name, procs in s.formations.items():
        for p in procs:
            if p["quantity"] <= 0:
                continue
            size = p["size"].lower()
            cents = s.dyno_cents.get(size)
            if cents is None:
                d.trip(1, f"{app_name}/{p['type']}: unknown price for dyno size '{p['size']}'")
            else:
                monthly += cents * p["quantity"]
            allowed = cfg.allowed_formation.get(p["type"]) if app_name == cfg.app else None
            if allowed is None:
                d.trip(1, f"{app_name}/{p['type']}: process type is not approved")
            elif p["quantity"] > allowed[0] or size != allowed[1]:
                d.trip(1, f"{app_name}/{p['type']}: {p['quantity']} x {p['size']}, approved {allowed[0]} x {allowed[1]}")

    for a in s.addons:
        if a["cents"] is None:
            d.trip(1, f"add-on {a['plan']}: unknown price")
            d.unexpected_addons.append(a)
            continue
        monthly += a["cents"]
        if a["cents"] > 0 and (a["app"] != cfg.app or a["plan"] not in cfg.allowed_addons):
            d.trip(1, f"add-on {a['plan']} on {a['app']} is not approved ({a['cents']} cents/month)")
            d.unexpected_addons.append(a)

    d.monthly_cents = monthly
    if monthly > cfg.max_monthly_cents:
        d.trip(1, f"projected month {monthly} cents is above the budget of {cfg.max_monthly_cents} cents")

    # The monthly cap: the card is charged as soon as one calendar month costs more than that month's credit.
    rest = _rest_of_month(s.now)
    addons_only = sum(a["cents"] or 0 for a in s.addons)
    d.month_end_cents = s.open_charges_cents + round(monthly * rest)
    cap = cfg.monthly_credit_cents - cfg.monthly_margin_cents
    if s.open_charges_cents + round(addons_only * rest) > cap:
        d.trip(2, f"this month would exceed the monthly credit even with every dyno off "
                  f"({s.open_charges_cents} cents so far)")
    elif d.month_end_cents > cap:
        d.trip(1, f"this month is heading for {d.month_end_cents} cents, above the monthly credit of "
                  f"{cfg.monthly_credit_cents} cents minus a {cfg.monthly_margin_cents} cent margin")

    live = [c for c in s.credits if c["balance"] > 0 and _parse(c["expires_at"]) > s.now]
    d.remaining_cents = sum(c["balance"] for c in live) - s.open_charges_cents
    if not live:
        d.trip(2, "no usable credit on the account")
    else:
        days_left = (min(_parse(c["expires_at"]) for c in live) - s.now).days
        if days_left <= cfg.purge_days_before_expiry:
            d.trip(2, f"credit expires in {days_left} days")
        elif days_left <= cfg.stop_days_before_expiry:
            d.trip(1, f"credit expires in {days_left} days")
        if monthly > 0 and d.remaining_cents < monthly:
            d.trip(2, f"remaining credit {d.remaining_cents} cents covers less than one month ({monthly} cents)")
        elif monthly > 0 and d.remaining_cents < monthly * cfg.min_runway_months:
            d.trip(1, f"remaining credit {d.remaining_cents} cents covers less than {cfg.min_runway_months} months")
    return d


def _rest_of_month(now: datetime) -> float:
    """Fraction of the current calendar month (UTC) still ahead."""
    start = now.replace(day=1, hour=0, minute=0, second=0, microsecond=0)
    nxt = start.replace(year=start.year + 1, month=1) if start.month == 12 else start.replace(month=start.month + 1)
    return (nxt - now) / (nxt - start)


def _parse(ts: str) -> datetime:
    return datetime.fromisoformat(ts.replace("Z", "+00:00"))


def _this_month_charges(invoices: list[dict], now: datetime) -> int:
    """Charges on the invoice of the current calendar month (amounts are in cents, like credit balances)."""
    month = now.strftime("%Y-%m")
    return sum(int(i["charges_total"]) for i in invoices if str(i["period_start"]).startswith(month))


def is_stopped(s: Snapshot) -> bool:
    return all(a["maintenance"] for a in s.apps) and all(
        p["quantity"] == 0 for procs in s.formations.values() for p in procs
    )


class Heroku:
    def __init__(self, key: str):
        self.key = key

    def call(self, method: str, path: str, body: dict | None = None):
        req = urllib.request.Request(
            API + path,
            method=method,
            data=json.dumps(body).encode() if body is not None else None,
            headers={
                "Authorization": f"Bearer {self.key}",
                "Accept": "application/vnd.heroku+json; version=3",
                "Content-Type": "application/json",
            },
        )
        attempts = 3 if method == "GET" else 1  # reads are safe to repeat after a dropped connection
        for attempt in range(1, attempts + 1):
            try:
                with urllib.request.urlopen(req, timeout=30) as resp:
                    return json.loads(resp.read() or b"null")
            except urllib.error.URLError as e:
                if attempt == attempts or (isinstance(e, urllib.error.HTTPError) and e.code < 500):
                    raise
                time.sleep(2 * attempt)

    def snapshot(self) -> Snapshot:
        apps = self.call("GET", "/apps")
        formations = {a["name"]: self.call("GET", f"/apps/{a['name']}/formation") for a in apps}
        invoices = self.call("GET", "/account/invoices")
        now = datetime.now(timezone.utc)
        return Snapshot(
            apps=[{"name": a["name"], "maintenance": a["maintenance"]} for a in apps],
            formations={
                n: [{"type": p["type"], "quantity": p["quantity"], "size": p["size"]} for p in f]
                for n, f in formations.items()
            },
            addons=[
                {
                    "id": a["id"],
                    "app": a["app"]["name"],
                    "plan": a["plan"]["name"],
                    "cents": (a.get("billed_price") or {}).get("cents"),
                }
                for a in self.call("GET", "/addons")
            ],
            dyno_cents={d["name"].lower(): (d.get("cost") or {}).get("cents") for d in self.call("GET", "/dyno-sizes")},
            credits=[{"balance": c["balance"], "expires_at": c["expires_at"]} for c in self.call("GET", "/account/credits")],
            open_charges_cents=_this_month_charges(invoices, now),
            now=now,
        )

    def stop(self, s: Snapshot) -> list[str]:
        done = []
        for app in s.apps:
            self.call("PATCH", f"/apps/{app['name']}", {"maintenance": True})
            procs = s.formations.get(app["name"], [])
            if procs:
                self.call("PATCH", f"/apps/{app['name']}/formation",
                          {"updates": [{"type": p["type"], "quantity": 0} for p in procs]})
            done.append(f"{app['name']}: maintenance on, all dynos scaled to 0")
        return done

    def delete_addons(self, addons: list[dict]) -> list[str]:
        done = []
        for a in addons:
            self.call("DELETE", f"/apps/{a['app']}/addons/{a['id']}")
            done.append(f"deleted add-on {a['plan']} from {a['app']}")
        return done


def main(argv: list[str]) -> int:
    dry_run = "--dry-run" in argv
    cfg = Config.from_env(dict(os.environ))
    api = Heroku(os.environ["HEROKU_API_KEY"])
    out: list[str] = []
    try:
        snap = api.snapshot()
        d = decide(cfg, snap)
        stopped = is_stopped(snap)
        out.append(f"Projected month: {d.monthly_cents / 100:.2f} USD; credit left after open charges: "
                   f"{d.remaining_cents / 100:.2f} USD; this month heading for {d.month_end_cents / 100:.2f} USD "
                   f"of the {cfg.monthly_credit_cents / 100:.2f} USD monthly credit")
        out += [f"- {r}" for r in d.reasons]
        if d.stage == 0:
            if not stopped:
                out.append("Healthy: nothing outside the approved setup, enough credit.")
                return _finish(out, 0)
            out.append("Healthy, but the demo is stopped (maintenance on, 0 dynos). Restart it by hand.")
            return _finish(out, 3 if "--require-running" in argv else 0)

        actions: list[str] = []
        if not stopped:
            actions += ["(dry run) would stop every app"] if dry_run else api.stop(snap)
        targets = [a for a in snap.addons if (a["cents"] or 0) > 0 or a["cents"] is None] if d.stage == 2 \
            else d.unexpected_addons
        if targets and cfg.delete_paid_addons:
            actions += [f"(dry run) would delete {a['plan']}" for a in targets] if dry_run else api.delete_addons(targets)
        elif targets:
            out.append("Paid add-ons keep billing while the dynos are off; COST_GUARD_DELETE_PAID_ADDONS is not "
                       "true, so delete them by hand: " + ", ".join(f"{a['plan']} ({a['app']})" for a in targets))
        out += [f"* {a}" for a in actions]
        if stopped and not (targets and cfg.delete_paid_addons):
            out.append("Already stopped in an earlier run.")
            return _finish(out, 3 if "--require-running" in argv else 0)
        return _finish(out, 1)
    except (urllib.error.URLError, KeyError, ValueError) as e:
        out.append(f"Could not read the Heroku account ({type(e).__name__}): {e}")
        return _finish(out, 2)


def _finish(lines: list[str], code: int) -> int:
    text = "\n".join(lines)
    print(text)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write("## Heroku cost guard\n\n" + text + "\n")
    return code


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
