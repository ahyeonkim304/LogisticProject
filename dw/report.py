"""가상 화주의 Data Mart 결과를 공개용 정적 페이지 1장으로 만든다. 웹에 등록된 다른 화주는 넣지 않는다.
날짜별 결과를 페이지 안에 함께 담아, 서버 없이도 지난 날짜를 고를 수 있다.
 사용법: python dw/report.py site/index.html"""
import json
import sys
from pathlib import Path

from etl import connect
from simulate import OWNER_CODES

KEEP_DAYS = 90    # 고를 수 있는 날짜 수
TREND_DAYS = 30   # 그래프와 불일치 목록에 보여줄 기간


def collect(conn):
    q = lambda sql, *a: conn.execute(sql, a).fetchall()
    last = q("SELECT max(base_date) FROM dw.mart_stock_status")[0][0]
    days = {}
    for day, *row in q("""SELECT m.base_date::text, array_position(%s::text[], p.owner_code::text) - 1, p.name, p.category, m.status, f.inbound_qty, f.outbound_qty, m.closing_qty,
                                 m.safety_stock, m.avg_outbound::float, m.days_of_supply::float
                          FROM dw.mart_stock_status m JOIN dw.dim_product p USING (product_id)
                          JOIN dw.fact_inventory_daily f USING (base_date, product_id)
                          WHERE m.base_date > %s::date - %s::int AND p.owner_code = ANY(%s)
                          ORDER BY 1, array_position(ARRAY['부족','주의','정상'], m.status::text), m.days_of_supply""", OWNER_CODES, last, KEEP_DAYS, OWNER_CODES):
        days.setdefault(day, []).append(row)
    names = dict(q("SELECT DISTINCT owner_code, owner_name FROM dw.dim_product WHERE owner_code = ANY(%s)", OWNER_CODES))
    period = (OWNER_CODES, last, KEEP_DAYS + TREND_DAYS, OWNER_CODES)
    return {
        "trendDays": TREND_DAYS,
        "owners": [[code, names[code]] for code in OWNER_CODES],
        "days": days,   # 날짜 → [화주 순번, 상품, 구분, 상태, 입고, 출고, 마감, 안전재고, 평균 출고, 남은 일수]
        "flow": q("""SELECT base_date::text, array_position(%s::text[], p.owner_code::text) - 1, sum(inbound_qty)::int, sum(outbound_qty)::int FROM dw.fact_inventory_daily
                     JOIN dw.dim_product p USING (product_id)
                     WHERE base_date > %s::date - %s::int AND p.owner_code = ANY(%s) GROUP BY 1, 2 ORDER BY 1, 2""", *period),
        "mismatches": q("""SELECT d.base_date::text, array_position(%s::text[], p.owner_code::text) - 1, p.name, d.expected_qty, d.actual_qty, d.diff_qty FROM dw.dq_stock_mismatch d
                           JOIN dw.dim_product p USING (product_id)
                           WHERE d.base_date > %s::date - %s::int AND p.owner_code = ANY(%s) ORDER BY 1 DESC, 3""", *period),
        "runs": q("""SELECT base_date::text, status, to_char(finished_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI')
                     FROM dw.etl_run ORDER BY run_id DESC LIMIT 7"""),
    }


def build(conn):
    data = json.dumps(collect(conn), ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c")
    return (Path(__file__).parent / "report.html").read_text(encoding="utf-8").replace("/*DATA*/null", data)


if __name__ == "__main__":
    target = Path(sys.argv[1] if len(sys.argv) > 1 else "site/index.html")
    target.parent.mkdir(parents=True, exist_ok=True)
    with connect() as c:
        target.write_text(build(c), encoding="utf-8")
    print(f"{target} 생성")
