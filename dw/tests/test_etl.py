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


def web_move(c, kind, qty, utc):
    """웹처럼 재고를 바꾸고 UTC 시각으로 이력을 남긴다."""
    c.execute("UPDATE inventory SET quantity = quantity + %s WHERE product_id = 2", (-qty if kind == "OUTBOUND" else qty,))
    c.execute("INSERT INTO inventory_log VALUES (nextval('hibernate_sequence'), 2, 1, %s, %s, 'MANUAL', NULL, %s)", (kind, qty, utc))


def web_rows(c):
    return c.execute("SELECT base_date, opening_qty, inbound_qty, outbound_qty, closing_qty FROM dw.fact_inventory_daily "
                     "WHERE product_id = 2 ORDER BY 1 DESC LIMIT 2").fetchall()


def test_web_data_uses_korean_date_and_closing_stock(db):
    etl.main(TODAY, [])
    web_move(db, "INBOUND", 20, "2027-01-01 15:30")   # 한국 1/2 00:30
    web_move(db, "OUTBOUND", 8, "2027-01-02 14:59")   # 한국 1/2 23:59
    web_move(db, "OUTBOUND", 5, "2027-01-02 15:10")   # 한국 1/3 00:10, 배치 전에 일어난 다음 날 출고
    etl.main(TODAY + timedelta(days=1), [])
    assert web_rows(db) == [(TODAY, 50, 20, 8, 62), (TODAY - timedelta(days=1), 50, 0, 0, 50)]
    etl.main(TODAY + timedelta(days=2), [])
    assert web_rows(db)[0] == (TODAY + timedelta(days=1), 62, 0, 5, 57)
    assert db.execute("SELECT count(*) FROM dw.dq_stock_mismatch WHERE product_id = 2").fetchone()[0] == 0


def test_refresh_picks_up_late_web_data(db):
    etl.main(TODAY, [])
    web_move(db, "INBOUND", 30, "2027-01-01 03:00")
    etl.main(TODAY, [])
    assert web_rows(db)[0][2] == 0
    etl.main(TODAY, ["--refresh"])
    assert web_rows(db)[0] == (TODAY - timedelta(days=1), 50, 30, 0, 80)


def test_public_page_has_only_virtual_owner(db):
    import report
    etl.main(TODAY, [])
    page = report.build(db)
    assert "두부 300g" in page and "웹 상품" not in page and "다른 화주" not in page


def test_public_page_shows_chosen_date(db, tmp_path):
    import report
    from playwright.sync_api import sync_playwright
    etl.main(TODAY, [])
    first, last = TODAY - timedelta(days=30), TODAY - timedelta(days=1)
    chosen = TODAY - timedelta(days=5)
    total = db.execute("SELECT sum(closing_qty) FROM dw.fact_inventory_daily JOIN dw.dim_product p USING (product_id) "
                       "WHERE base_date = %s AND p.owner_code LIKE 'dw_demo%%'", (chosen,)).fetchone()[0]
    frozen = db.execute("SELECT sum(closing_qty) FROM dw.fact_inventory_daily JOIN dw.dim_product p USING (product_id) "
                        "WHERE base_date = %s AND p.owner_code = 'dw_demo_frozen'", (chosen,)).fetchone()[0]
    page = tmp_path / "index.html"
    page.write_text(report.build(db), encoding="utf-8")
    with sync_playwright() as p:
        pg = p.chromium.launch().new_page()
        errors = []
        pg.on("pageerror", lambda e: errors.append(str(e)))
        pg.goto(page.as_uri())
        assert pg.input_value("#date") == str(last) and pg.is_disabled("#next")
        pg.click("#prev")
        assert f"{last - timedelta(days=1)} 마감 재고" in pg.inner_text("#result")
        pg.fill("#date", str(chosen))
        pg.wait_for_function(f"document.title.endsWith('{chosen}')")
        assert f"{total:,}" in pg.locator(".tile").first.inner_text()
        assert pg.locator("#result table").first.locator("tbody tr").count() == 10
        assert pg.locator("#owner option").all_inner_texts() == ["전체 화주", "가상 냉장식품", "가상 냉동식품", "가상 상온식품"]
        pg.select_option("#owner", label="가상 냉동식품")
        assert f"{frozen:,}" in pg.locator(".tile").first.inner_text() and pg.title().endswith(f"가상 냉동식품_{chosen}")
        assert pg.locator("#result table").first.locator("tbody tr").count() == 3 and "두부" not in pg.inner_text("#result")
        pg.reload()
        assert pg.input_value("#owner") == "1" and pg.input_value("#date") == str(chosen), "주소로 같은 화면을 다시 열 수 있어야 한다"
        pg.goto(page.as_uri() + "#2000-01-01")
        pg.wait_for_function(f"document.title.endsWith('{first}')")
        assert pg.is_disabled("#prev") and not errors


def test_one_virtual_owner_is_split_without_losing_history(db):
    """화주가 하나였던 운영 DB도 상품 소속만 바뀌고 수량과 지난 결과는 그대로다."""
    etl.main(TODAY, [])
    db.execute("UPDATE product SET account_id = (SELECT id FROM account WHERE username = 'dw_demo') WHERE sku LIKE 'DW-%'")
    old = "(SELECT l.id FROM location l JOIN account a ON a.id = l.account_id WHERE a.username = 'dw_demo')"
    for t in ("inventory", "inventory_log"):
        db.execute(f"UPDATE {t} SET location_id = {old} WHERE product_id IN (SELECT id FROM product WHERE sku LIKE 'DW-%')")
    db.execute("DELETE FROM location WHERE account_id IN (SELECT id FROM account WHERE username IN ('dw_demo_frozen', 'dw_demo_dry'))")
    db.execute("DELETE FROM account WHERE username IN ('dw_demo_frozen', 'dw_demo_dry')")
    db.execute("UPDATE account SET company_name = '가상 화주' WHERE username = 'dw_demo'")
    quantity = "SELECT product_id, sum(quantity) FROM inventory GROUP BY 1 ORDER BY 1"
    before, stock = marts(db), db.execute(quantity).fetchall()
    etl.main(TODAY, [])
    assert marts(db) == before and db.execute(quantity).fetchall() == stock
    assert dict(db.execute("SELECT owner_name, count(*) FROM dw.dim_product WHERE sku LIKE 'DW-%' GROUP BY 1").fetchall()) == {"가상 냉장식품": 4, "가상 냉동식품": 3, "가상 상온식품": 3}
    assert db.execute("SELECT count(*) FROM inventory i JOIN product p ON p.id = i.product_id JOIN location l ON l.id = i.location_id WHERE l.account_id <> p.account_id").fetchone()[0] == 0
