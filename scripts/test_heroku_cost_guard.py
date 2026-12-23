"""Tests for the Heroku cost guard's decisions (no network). Run: python -m unittest scripts/test_heroku_cost_guard.py"""

import os
import sys
import unittest
from datetime import datetime, timezone

sys.path.insert(0, os.path.dirname(__file__))

from heroku_cost_guard import Config, Snapshot, _this_month_charges, decide, is_stopped  # noqa: E402

NOW = datetime(2026, 12, 23, tzinfo=timezone.utc)
CFG = Config.from_env({"HEROKU_APP_NAME": "javadeeplab"})


def snap(**overrides) -> Snapshot:
    base = dict(
        apps=[{"name": "javadeeplab", "maintenance": False}],
        formations={"javadeeplab": [{"type": "web", "quantity": 1, "size": "Basic"}]},
        addons=[{"id": "pg", "app": "javadeeplab", "plan": "heroku-postgresql:essential-0", "cents": 500}],
        dyno_cents={"basic": 700, "standard-1x": 2500, "performance-m": 25000},
        credits=[{"balance": 31200, "expires_at": "2028-11-30T00:00:00Z"}],
        open_charges_cents=0,
        now=NOW,
    )
    base.update(overrides)
    return Snapshot(**base)


class DecideTest(unittest.TestCase):
    def test_approved_setup_is_healthy(self):
        d = decide(CFG, snap())
        self.assertEqual(d.stage, 0, d.reasons)
        self.assertEqual(d.monthly_cents, 1200)

    def test_a_second_dyno_stops_the_demo(self):
        d = decide(CFG, snap(formations={"javadeeplab": [{"type": "web", "quantity": 2, "size": "Basic"}]}))
        self.assertEqual(d.stage, 1)
        self.assertIn("javadeeplab/web: 2 x Basic, approved 1 x basic", d.reasons)

    def test_a_bigger_dyno_stops_the_demo(self):
        d = decide(CFG, snap(formations={"javadeeplab": [{"type": "web", "quantity": 1, "size": "Standard-1X"}]}))
        self.assertEqual(d.stage, 1)
        self.assertTrue(any("above the budget" in r for r in d.reasons))

    def test_an_unknown_process_type_stops_the_demo(self):
        d = decide(CFG, snap(formations={"javadeeplab": [
            {"type": "web", "quantity": 1, "size": "Basic"}, {"type": "worker", "quantity": 1, "size": "Basic"}]}))
        self.assertEqual(d.stage, 1)

    def test_an_unknown_dyno_price_fails_closed(self):
        d = decide(CFG, snap(formations={"javadeeplab": [{"type": "web", "quantity": 1, "size": "dyno-2c-1gb"}]}))
        self.assertEqual(d.stage, 1)

    def test_another_app_stops_the_demo(self):
        d = decide(CFG, snap(apps=[{"name": "javadeeplab", "maintenance": False}, {"name": "other", "maintenance": False}],
                             formations={"javadeeplab": [{"type": "web", "quantity": 1, "size": "Basic"}], "other": []}))
        self.assertEqual(d.stage, 1)

    def test_an_unapproved_paid_addon_is_flagged(self):
        extra = {"id": "r", "app": "javadeeplab", "plan": "heroku-redis:mini", "cents": 300}
        d = decide(CFG, snap(addons=snap().addons + [extra]))
        self.assertEqual(d.stage, 1)
        self.assertEqual(d.unexpected_addons, [extra])

    def test_a_free_addon_is_allowed(self):
        free = {"id": "s", "app": "javadeeplab", "plan": "scheduler:standard", "cents": 0}
        self.assertEqual(decide(CFG, snap(addons=snap().addons + [free])).stage, 0)

    def test_an_addon_without_a_price_fails_closed(self):
        d = decide(CFG, snap(addons=[{"id": "x", "app": "javadeeplab", "plan": "mystery:plan", "cents": None}]))
        self.assertEqual(d.stage, 1)

    def test_low_runway_stops_the_demo(self):
        d = decide(CFG, snap(credits=[{"balance": 2300, "expires_at": "2028-11-30T00:00:00Z"}]))
        self.assertEqual(d.stage, 1)

    def test_open_charges_count_against_the_credit(self):
        d = decide(CFG, snap(credits=[{"balance": 3000, "expires_at": "2028-11-30T00:00:00Z"}], open_charges_cents=700))
        self.assertEqual(d.stage, 1)
        self.assertEqual(d.remaining_cents, 2300)

    def test_less_than_a_month_of_credit_purges(self):
        d = decide(CFG, snap(credits=[{"balance": 1100, "expires_at": "2028-11-30T00:00:00Z"}]))
        self.assertEqual(d.stage, 2)

    def test_expiry_soon_stops_then_purges(self):
        self.assertEqual(decide(CFG, snap(credits=[{"balance": 31200, "expires_at": "2027-01-30T00:00:00Z"}])).stage, 1)
        self.assertEqual(decide(CFG, snap(credits=[{"balance": 31200, "expires_at": "2027-01-01T00:00:00Z"}])).stage, 2)

    def test_no_credit_purges(self):
        self.assertEqual(decide(CFG, snap(credits=[])).stage, 2)
        self.assertEqual(decide(CFG, snap(credits=[{"balance": 31200, "expires_at": "2026-12-01T00:00:00Z"}])).stage, 2)

    def test_stopped_demo_only_counts_the_database(self):
        s = snap(apps=[{"name": "javadeeplab", "maintenance": True}],
                 formations={"javadeeplab": [{"type": "web", "quantity": 0, "size": "Basic"}]})
        self.assertTrue(is_stopped(s))
        d = decide(CFG, s)
        self.assertEqual((d.stage, d.monthly_cents), (0, 500))


class MonthlyCreditTest(unittest.TestCase):
    """The card is charged once a calendar month costs more than its $13 credit."""

    def test_a_full_month_of_the_approved_setup_fits(self):
        d = decide(CFG, snap(now=datetime(2026, 12, 1, tzinfo=timezone.utc)))
        self.assertEqual(d.stage, 0, d.reasons)
        self.assertEqual(d.month_end_cents, 1200)

    def test_charges_heading_over_the_monthly_credit_stop_the_demo(self):
        # 23 December: 10 USD already charged + 9/31 of a 12 USD month = 13.48 USD > 12.50 USD
        d = decide(CFG, snap(open_charges_cents=1000))
        self.assertEqual(d.stage, 1)
        self.assertTrue(any("monthly credit" in r for r in d.reasons), d.reasons)

    def test_over_the_monthly_credit_even_with_dynos_off_purges(self):
        # 12 USD so far + 9/31 of the 5 USD database = 13.45 USD > 12.50 USD
        self.assertEqual(decide(CFG, snap(open_charges_cents=1200)).stage, 2)

    def test_the_stopped_demo_fits_the_month(self):
        s = snap(apps=[{"name": "javadeeplab", "maintenance": True}],
                 formations={"javadeeplab": [{"type": "web", "quantity": 0, "size": "Basic"}]}, open_charges_cents=1000)
        self.assertEqual(decide(CFG, s).stage, 0)

    def test_only_the_current_month_invoice_counts(self):
        invoices = [{"period_start": "2026-11-01", "charges_total": 1200},
                    {"period_start": "2026-12-01", "charges_total": 300}]
        self.assertEqual(_this_month_charges(invoices, NOW), 300)


if __name__ == "__main__":
    unittest.main()
