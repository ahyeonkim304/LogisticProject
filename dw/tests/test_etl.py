"""빈 시험용 DB에서만 실행한다. 운영 DB를 지우지 않도록 localhost가 아니면 중단한다."""
import os
import sys
from datetime import date, timedelta
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).parents[1]))
import etl  # noqa: E402

TODAY = date(2027, 1, 2)


@pytest.fixture()
def db():
    assert any(h in os.environ["DB_URL"] for h in ("localhost", "127.0.0.1")), "시험은 로컬 DB에서만 실행합니다"
    with etl.connect() as c:
        c.autocommit = True
        c.execute("DROP SCHEMA IF EXISTS dw CASCADE; DROP SCHEMA public CASCADE; CREATE SCHEMA public;")
        c.execute((Path(__file__).parent / "source_schema.sql").read_text(encoding="utf-8"))
        yield c


def marts(c):
    return [c.execute(f"SELECT * FROM dw.{t} ORDER BY 1, 2").fetchall()
            for t in ("fact_inventory_daily", "mart_stock_status", "dq_stock_mismatch")]


def test_first_run_loads_30_days(db):
    etl.main(TODAY, [])
    days, lo, hi = db.execute("SELECT count(DISTINCT base_date), min(base_date), max(base_date) FROM dw.fact_inventory_daily").fetchone()
    assert (days, lo, hi) == (30, TODAY - timedelta(days=30), TODAY - timedelta(days=1))
    assert db.execute("SELECT count(*) FROM dw.dim_product WHERE sku LIKE 'OTHER%'").fetchone()[0] == 0
    assert db.execute("SELECT min(quantity) FROM inventory").fetchone()[0] >= 0


def test_rerun_and_rebuild_give_same_result(db):
    etl.main(TODAY, [])
    before = marts(db)
    etl.main(TODAY, [])
    assert marts(db) == before
    etl.main(TODAY, ["--rebuild"])
    assert marts(db) == before


def test_catches_up_missed_days(db):
    etl.main(TODAY, [])
    etl.main(TODAY + timedelta(days=4), [])
    assert db.execute("SELECT count(DISTINCT base_date) FROM dw.fact_inventory_daily").fetchone()[0] == 34


def test_finds_change_without_log(db):
    etl.main(TODAY, [])
    pid = db.execute("SELECT product_id FROM dw.dim_product WHERE sku = 'DW-008'").fetchone()[0]
    db.execute("UPDATE inventory SET quantity = quantity + 1000 WHERE product_id = %s", (pid,))
    etl.main(TODAY + timedelta(days=1), [])
    diff = db.execute("SELECT diff_qty FROM dw.dq_stock_mismatch WHERE base_date = %s AND product_id = %s", (TODAY, pid)).fetchone()
    assert diff is not None and 990 <= diff[0] <= 1000


def test_failed_day_is_rolled_back(db, monkeypatch):
    etl.main(TODAY, [])
    logs = db.execute("SELECT count(*) FROM inventory_log").fetchone()[0]
    monkeypatch.setattr(etl, "transform", lambda *a: 1 / 0)
    with pytest.raises(ZeroDivisionError):
        etl.main(TODAY + timedelta(days=1), [])
    assert db.execute("SELECT count(*) FROM inventory_log").fetchone()[0] == logs
    assert db.execute("SELECT status FROM dw.etl_run ORDER BY run_id DESC LIMIT 1").fetchone()[0] == "FAILED"
    monkeypatch.undo()
    etl.main(TODAY + timedelta(days=1), [])
    assert db.execute("SELECT max(base_date) FROM dw.fact_inventory_daily").fetchone()[0] == TODAY
