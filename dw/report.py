"""가상 화주의 Data Mart 결과를 공개용 정적 페이지 1장으로 만든다. 웹에 등록된 다른 화주는 넣지 않는다.
 사용법: python dw/report.py site/index.html"""
import html
import sys
from pathlib import Path

from etl import connect
from simulate import OWNER

CSS = """
.viz{color-scheme:light;--bg:#fff;--soft:#f5f5f3;--line:#e2e2de;--ink:#191919;--sub:#666;--in:#257de0;--out:#f47230}
@media(prefers-color-scheme:dark){.viz{color-scheme:dark;--bg:#191919;--soft:#242424;--line:#3a3a3a;--ink:#efefef;--sub:#a5a5a5;--in:#338ced;--out:#e76624}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.6 Pretendard,"Apple SD Gothic Neo","Malgun Gothic","Noto Sans KR",sans-serif;word-break:keep-all}
main{max-width:960px;margin:0 auto;padding:40px 16px 64px}h1{font-size:28px;line-height:1.3;margin:0 0 8px}h2{font-size:20px;margin:40px 0 4px}p{margin:0 0 12px}.sub{color:var(--sub);font-size:14px}
.tiles{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;margin-top:24px}.tile{background:var(--soft);border-radius:12px;padding:16px}.tile b{display:block;font-size:26px;line-height:1.3}
.scroll{overflow-x:auto}table{border-collapse:collapse;width:100%;font-size:15px}th,td{padding:9px 10px;border-bottom:1px solid var(--line);text-align:right;white-space:nowrap}th{color:var(--sub);font-weight:600;font-size:14px}.l{text-align:left}td{font-variant-numeric:tabular-nums}
.key{display:inline-block;width:10px;height:10px;border-radius:3px;margin:0 6px 0 0}.legend span+span{margin-left:16px}svg{display:block;width:100%;min-width:640px;height:auto}svg text{fill:var(--sub);font-size:12px}
.hit{fill:transparent}.hit:hover{fill:var(--ink);fill-opacity:.07}details{margin-top:12px}summary{cursor:pointer;color:var(--sub);font-size:14px}
@media(max-width:640px){.tiles{grid-template-columns:repeat(2,1fr)}h1{font-size:24px}}
"""
ICON = {"부족": "▼ 부족", "주의": "! 주의", "정상": "✓ 정상"}
esc = lambda v: html.escape(str(v))
num = lambda v: "-" if v is None else f"{v:,}"


def table(heads, rows, left=1):
    cls = lambda i: ' class="l"' if i < left else ""
    th = "".join(f"<th{cls(i)}>{h}</th>" for i, h in enumerate(heads))
    tr = "".join("<tr>" + "".join(f"<td{cls(i)}>{esc(c)}</td>" for i, c in enumerate(r)) + "</tr>" for r in rows)
    return f'<div class="scroll"><table><thead><tr>{th}</tr></thead><tbody>{tr}</tbody></table></div>'


def bar(x, y, w, h, color):
    r = min(3, h)
    return (f'<path fill="var(--{color})" d="M{x:.1f} {y + h:.1f}V{y + r:.1f}q0 -{r} {r} -{r}h{w - 2 * r:.1f}q{r} 0 {r} {r}V{y + h:.1f}z"/>'
            if h > 0 else "")


def chart(rows):
    """날짜별 입고·출고 막대. 값은 마우스를 올리거나 아래 표에서 볼 수 있다."""
    w, h, left, bottom, top = 920, 260, 48, 24, 10
    peak = max(max(i, o) for _, i, o in rows) or 1
    step = next(s for s in (50, 100, 200, 500, 1000, 2000, 5000, 10000) if peak / s <= 5 or s == 10000)
    ymax = (peak // step + 1) * step
    scale = (h - bottom - top) / ymax
    slot = (w - left) / len(rows)
    out = []
    for v in range(0, ymax + 1, step):
        y = h - bottom - v * scale
        out.append(f'<line x1="{left}" x2="{w}" y1="{y:.1f}" y2="{y:.1f}" stroke="var(--line)"/><text x="{left - 8}" y="{y + 4:.1f}" text-anchor="end">{v:,}</text>')
    bw = min(12, (slot - 8) / 2)
    for n, (d, i, o) in enumerate(rows):
        x = left + n * slot + (slot - 2 * bw - 2) / 2
        for k, (v, c) in enumerate(((i, "in"), (o, "out"))):
            out.append(bar(x + k * (bw + 2), h - bottom - v * scale, bw, v * scale, c))
        if (len(rows) - 1 - n) % 5 == 0:
            out.append(f'<text x="{left + (n + .5) * slot:.1f}" y="{h - 6}" text-anchor="middle">{d.month}/{d.day}</text>')
        out.append(f'<rect class="hit" x="{left + n * slot:.1f}" y="{top}" width="{slot:.1f}" height="{h - bottom - top}"><title>{d} 입고 {i:,} / 출고 {o:,}</title></rect>')
    return f'<div class="scroll"><svg viewBox="0 0 {w} {h}" role="img" aria-label="날짜별 입고와 출고 수량">{"".join(out)}</svg></div>'


def build(conn):
    q = lambda sql, *a: conn.execute(sql, a).fetchall()
    day = q("SELECT max(base_date) FROM dw.mart_stock_status")[0][0]
    stock = q("""SELECT p.name, p.category, m.closing_qty, m.safety_stock, m.avg_outbound, m.days_of_supply, m.status
                 FROM dw.mart_stock_status m JOIN dw.dim_product p USING (product_id) WHERE m.base_date = %s AND p.owner_code = %s
                 ORDER BY array_position(ARRAY['부족','주의','정상'], m.status::text), m.days_of_supply""", day, OWNER)
    flow = q("""SELECT base_date, sum(inbound_qty)::int, sum(outbound_qty)::int FROM dw.fact_inventory_daily
                JOIN dw.dim_product p USING (product_id)
                WHERE base_date > %s::date - 30 AND p.owner_code = %s GROUP BY 1 ORDER BY 1""", day, OWNER)
    bad = q("""SELECT d.base_date, p.name, d.expected_qty, d.actual_qty, d.diff_qty FROM dw.dq_stock_mismatch d
               JOIN dw.dim_product p USING (product_id) WHERE d.base_date > %s::date - 30 AND p.owner_code = %s ORDER BY 1 DESC, 2""", day, OWNER)
    runs = q("""SELECT base_date, status, to_char(finished_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI')
                FROM dw.etl_run ORDER BY run_id DESC LIMIT 7""")
    low = sum(s[6] != "정상" for s in stock)
    tiles = [("전체 재고", num(sum(s[2] for s in stock))), ("부족·주의 상품", f"{low} / {len(stock)}"),
             (f"{day.month}/{day.day} 출고", num(flow[-1][2])), ("30일 재고 불일치", f"{len(bad)}건")]
    return f"""<!DOCTYPE html><html lang="ko"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>재고 데이터마트</title><style>{CSS}</style></head><body class="viz"><main>
<h1>재고 데이터마트</h1><p>{day} 마감 기준입니다. 매일 새벽 물류관리 웹 DB에서 재고와 입출고 이력을 모아 자동으로 다시 만듭니다.</p>
<p class="sub">가상 데이터로 만든 개인 프로젝트입니다. 상품과 수량은 실제 회사와 관계가 없습니다.</p>
<div class="tiles">{"".join(f'<div class="tile"><span class="sub">{a}</span><b>{b}</b></div>' for a, b in tiles)}</div>
<h2>먼저 확인할 상품</h2><p class="sub">안전재고보다 적으면 부족, 최근 7일 출고 속도로 3일을 못 버티면 주의입니다.</p>
{table(["상품", "구분", "상태", "현재 재고", "안전재고", "하루 평균 출고", "남은 일수"], [(s[0], s[1], ICON[s[6]], num(s[2]), num(s[3]), num(s[4]), num(s[5])) for s in stock], 3)}
<h2>최근 30일 입고와 출고</h2><p class="sub legend"><span><i class="key" style="background:var(--in)"></i>입고</span><span><i class="key" style="background:var(--out)"></i>출고</span></p>
{chart(flow)}<details><summary>날짜별 수량 표로 보기</summary>{table(["날짜", "입고", "출고"], [(d, num(i), num(o)) for d, i, o in reversed(flow)])}</details>
<h2>재고가 맞지 않은 상품</h2><p class="sub">전날 재고에 입출고 이력을 더하고 뺀 값과 실제 재고를 비교했습니다. 이력 없이 재고만 바뀐 경우가 여기에 잡힙니다.</p>
{table(["날짜", "상품", "이력으로 계산한 재고", "실제 재고", "차이"], [(d, n, num(e), num(a), f"{x:+,}") for d, n, e, a, x in bad], 2) if bad else "<p>최근 30일 동안 불일치가 없습니다.</p>"}
<h2>실행 기록</h2>{table(["기준일", "결과", "실행 시각"], [(d, "성공" if s == "SUCCESS" else "실패", t) for d, s, t in runs], 2)}
</main></body></html>"""


if __name__ == "__main__":
    target = Path(sys.argv[1] if len(sys.argv) > 1 else "site/index.html")
    target.parent.mkdir(parents=True, exist_ok=True)
    with connect() as c:
        target.write_text(build(c), encoding="utf-8")
    print(f"{target} 생성")
