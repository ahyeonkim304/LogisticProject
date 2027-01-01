"""화주 계정 생성 → 로케이션 → 상품 → 재고 → 입고 → 주문 → 주문 입고 → 팔레트 출고 → 데이터마트를 실제 화면에서 눌러 확인한다.
시험용 DB로 켠 웹에서만 쓴다."""
import os
import re
import subprocess
import sys
from datetime import date, datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

import openpyxl
import zxingcpp
from PIL import Image
from playwright.sync_api import sync_playwright
from pypdf import PdfReader

sys.path.insert(0, str(Path(__file__).parents[1]))
import etl  # noqa: E402

BASE, OUT, PW = "http://localhost:9000", Path("flow-out"), "flow-test-1"
OUT.mkdir(exist_ok=True)
assert "localhost" in os.environ["DB_URL"]


def db(sql, *args):
    with etl.connect() as c:
        c.autocommit = True
        cur = c.execute(sql, args)
        return cur.fetchall() if cur.description else None


def stock(user, sku):
    return db("SELECT COALESCE(sum(i.quantity), 0) FROM inventory i JOIN product p ON p.id = i.product_id "
              "JOIN account a ON a.id = p.account_id WHERE a.username = %s AND p.sku = %s", user, sku)[0][0]


with sync_playwright() as p:
    browser = p.chromium.launch()
    problems = []   # 화면을 눌렀을 때 난 JS 오류와 서버 오류(500), 없는 주소(404)

    class User:
        def __init__(self, name, password):
            self.pg = browser.new_context(viewport={"width": 1440, "height": 900}, locale="ko-KR", accept_downloads=True).new_page()
            self.pg.set_default_timeout(7000)
            self.pg.on("pageerror", lambda e: problems.append(f"{self.pg.url} JS {e}"))
            self.pg.on("response", lambda r: r.status in (404, 405, 500) and "favicon" not in r.url and problems.append(f"{r.status} {r.request.method} {r.url}"))
            self.pg.on("dialog", lambda d: d.accept("시험 사유" if d.type == "prompt" else ""))
            self.pg.goto(BASE + "/login")
            self.pg.fill("#username", name)
            self.pg.fill("#password", password)
            self.pg.click("#submit-btn")
            self.pg.wait_for_url(BASE + "/")

        def idle(self):   # 누른 뒤 요청이 시작될 시간을 주고, 끝날 때까지 기다린다
            self.pg.wait_for_timeout(250)
            self.pg.wait_for_load_state("networkidle")

        def go(self, path):
            self.pg.goto(BASE + path)
            self.idle()

        def toast(self, expected):
            self.pg.locator(".toast-message", has_text=expected).first.wait_for()
            self.pg.evaluate("document.querySelectorAll('.toast-message').forEach(t => t.remove())")
            self.idle()

        def pick(self, sel, text):
            value = self.pg.locator(f"{sel} option", has_text=text).first.get_attribute("value")
            self.pg.select_option(sel, value)
            self.idle()

        def open(self, button):
            self.pg.click(f"text={button}")
            self.pg.locator("#side-panel.open").wait_for()

        def save(self, expected):
            self.pg.click("#panel-submit")
            self.toast(expected)

        def rows(self, body="#list-body"):
            return [re.sub(r"\s+", " ", t).strip() for t in self.pg.locator(f"{body} tr").all_inner_texts()]

        def row(self, text, body="#list-body"):
            return self.pg.locator(f"{body} tr", has_text=text).first

        def press(self, text, label, expected=None, body="#list-body"):
            self.row(text, body).get_by_role("button", name=label, exact=True).click()
            if expected:
                self.toast(expected)

        def scan(self, sel, code, expected, ok=True):   # 스캐너처럼 글자를 빠르게 치고 Enter
            self.pg.fill(sel, "")
            self.pg.locator(sel).press_sequentially(code)
            self.pg.press(sel, "Enter")
            self.pg.locator(f"{sel}-msg.{'ok' if ok else 'bad'}", has_text=expected).wait_for()
            assert self.pg.input_value(sel) == ""

        def barcode(self, text, expected):   # 화면에 그린 바코드를 사진처럼 읽어 본다
            self.press(text, "바코드")
            self.pg.locator("#barcode-dialog svg").screenshot(path=OUT / "barcode.png")
            read = [(b.format.name, b.text) for b in zxingcpp.read_barcodes(Image.open(OUT / "barcode.png"))]
            assert read == [("Code128", expected)], (read, expected)
            self.shot(f"바코드_{expected}")
            self.pg.locator("#barcode-dialog").get_by_text("닫기").click()

        def shot(self, name):
            self.pg.wait_for_timeout(200)
            self.pg.screenshot(path=OUT / f"{name}.png", full_page=True)

        def api(self, method, path, body=None):
            return self.pg.evaluate("""async ([m, p, d]) => { const r = await fetch('/api' + p, { method: m, headers: { 'Content-Type': 'application/json' }, body: d ? JSON.stringify(d) : undefined });
              const t = await r.text(); let j = null; try { j = JSON.parse(t); } catch {} return [r.status, j]; }""", [method, path, body])

    admin = User("admin", "admin1234")
    assert "초기 비밀번호" in admin.pg.locator(".sidebar").inner_text()

    assert re.search(r"/js/app-[0-9a-f]+\.js", admin.pg.content()), "배포하면 화면 파일 주소가 바뀌어야 한다"

    # 1. 화주별 계정 생성
    for name, company in [("flow1", "한빛식품"), ("flow2", "새봄푸드")]:
        admin.go("/admin/accounts")
        admin.open("+ 계정 등록")
        admin.pg.fill("#p-username", name)
        admin.pg.fill("#p-password", "1")
        admin.pg.fill("#p-company", company)
        admin.save("8자 이상")
        admin.pg.fill("#p-password", PW)
        admin.save("계정이 등록되었습니다")
    admin.shot("01_계정")
    assert db("SELECT count(*) FROM account WHERE password NOT LIKE '$2%%' AND username NOT LIKE 'dw_demo%%'")[0][0] == 0, "모든 비밀번호가 암호화되어야 한다"
    one, two = User("flow1", PW), User("flow2", PW)

    # 2. 로케이션 등록: 1번 화주는 직접, 2번 화주는 관리자가
    for who, company in [(one, None), (admin, "새봄푸드")]:
        who.go("/locations")
        for kind, code, parent in [("창고", "WH-1", None), ("존", "Z-A", "WH-1"), ("랙", "R-1", "Z-A"), ("빈", "B-1", "R-1"), ("빈", "B-2", "R-1")]:
            who.open("+ 로케이션 등록")
            if company:
                who.pick("#p-shipper", company)
            who.pick("#p-type", kind)
            if parent:
                who.pick("#p-parent", parent)   # 새로고침 없이 방금 만든 상위가 보여야 한다
            who.pg.fill("#p-code", code)
            who.pg.fill("#p-name", f"{code} 이름")
            who.save("등록되었습니다")
    one.press("R-1 이름", "삭제", "하위 로케이션이 있어")
    assert any("B-1 이름 빈 R-1 활성" in r for r in one.rows()), one.rows()
    admin.shot("02_로케이션")

    # 3. 화주별 상품 등록: 두 화주가 같은 SKU를 쓴다
    for who, company, sku, name in [(one, None, "FD-001", "두부"), (one, None, "FD-002", "생면"), (admin, "새봄푸드", "FD-001", "만두")]:
        who.go("/products")
        who.open("+ 상품 등록")
        if company:
            who.pick("#p-shipper", company)
        who.pg.fill("#p-sku", sku)
        who.pg.fill("#p-name", name)
        who.pg.fill("#p-category", "신선")
        who.pg.fill("#p-unit", "EA")
        who.pg.fill("#p-safety", "30")
        who.save("상품이 등록되었습니다")
    one.press("두부", "수정")
    one.pg.fill("#p-barcode", "fd-002")
    one.save("다른 상품이 쓰는 바코드")
    one.pg.fill("#p-barcode", "8801234567893")
    one.save("상품이 수정되었습니다")
    one.press("두부", "수정")
    assert one.pg.input_value("#p-barcode") == "8801234567893"
    one.save("상품이 수정되었습니다")
    one.barcode("두부", "8801234567893")
    one.barcode("생면", "FD-002")
    assert any("FD-001 두부 신선 EA 30 0" in r for r in one.rows()), one.rows()   # 그대로 저장해도 정보가 남아야 한다
    admin.shot("03_상품")

    # 4. 재고 등록과 로케이션 연결
    def register(who, product, loc, qty, expected="재고가 등록되었습니다", company=None):
        who.go("/inventory")
        who.open("+ 재고 등록")
        if company:
            who.pick("#p-shipper", company)
        who.pick("#p-product", product)
        who.pick("#p-loc", loc)
        who.pg.fill("#p-qty", str(qty))
        who.save(expected)
    register(one, "두부", "B-1", 100)
    register(one, "두부", "B-2", 0)
    register(one, "생면", "B-1", 50)
    register(admin, "만두", "B-1", 70, company="새봄푸드")
    assert (stock("flow1", "FD-001"), stock("flow2", "FD-001")) == (100, 70)
    one.open("± 재고 조정")
    one.pick("#p-product", "생면")
    one.pick("#p-loc", "B-1")
    one.pg.fill("#p-qty", "-2")
    one.pg.fill("#p-memo", "파손")
    one.save("재고가 조정되었습니다")
    assert stock("flow1", "FD-002") == 48

    # 5. 상품 입고
    one.go("/receiving")
    one.open("+ 입고 등록")
    one.scan("#p-scan", "B-2", "로케이션 B-2")
    one.scan("#p-scan", "NOPE", "등록되지 않은 바코드", ok=False)
    one.scan("#p-scan", "8801234567893", "두부 1개")
    one.scan("#p-scan", "ㄹㅇ-001", "두부 2개")   # 한글 입력 상태
    one.scan("#p-scan", "FD-002", "지금 상품을 먼저", ok=False)
    assert one.pg.input_value("#p-qty") == "2"
    one.pg.fill("#p-qty", "20")
    one.pg.fill("#p-memo", "1차 입고")
    one.shot("05_상품입고_스캔")
    one.save("20개를 입고했습니다")
    one.scan("#p-scan", "FD-002", "생면 1개")   # 빈을 다시 찍지 않고 다음 상품으로 이어진다
    assert "B-2" in one.pg.locator("#p-loc option:checked").inner_text()
    one.pg.get_by_role("button", name="취소", exact=True).click()
    admin.go("/receiving")
    admin.open("+ 입고 등록")
    admin.scan("#p-scan", "FD-001", "화주를 먼저", ok=False)
    assert any("FD-001 두부 B-2 20 1차 입고" in r for r in one.rows()), one.rows()
    now = datetime.now(ZoneInfo("Asia/Seoul"))
    assert any(r.startswith((now.strftime("%Y-%m-%d %H"), (now - timedelta(hours=1)).strftime("%Y-%m-%d %H"))) for r in one.rows()), "한국 시간으로 보여야 한다"
    one.shot("05_상품입고")
    one.go("/location-inventory")
    one.pg.locator(".tree-node", has_text="WH-1").click()
    one.idle()
    assert len(one.rows("#detail-body")) == 3, one.rows("#detail-body")
    one.shot("04_로케이션별재고")
    one.go("/inventory/history")
    assert len(one.rows()) == 4 and any("파손" in r for r in one.rows()), one.rows()
    one.pg.select_option("#filter-type", "ADJUSTMENT")
    one.idle()
    assert len(one.rows()) == 1
    one.pg.select_option("#filter-type", "")
    one.pg.fill("#filter-to", "2020-01-02")
    one.pg.dispatch_event("#filter-to", "change")
    one.idle()
    assert one.rows() == ["이력이 없습니다."], one.rows()

    # 6. 주문 인입: 화면과 엑셀
    def order(who, customer, items, expected="주문이 등록되었습니다", company=None):
        who.go("/orders")
        who.open("+ 주문 등록")
        if company:
            who.pick("#p-shipper", company)
        who.pg.fill("#p-customer", customer)
        for product, qty in items:
            who.pick("#p-product", product)
            who.pg.fill("#p-qty", str(qty))
            who.pg.get_by_role("button", name="추가", exact=True).click()
        who.pg.fill("#p-memo", "문 앞")
        who.save(expected)
    order(one, "김하나", [("두부", 110), ("생면", 3)])
    order(one, "부족이", [("두부", 11)], "가용재고가 부족합니다")
    order(admin, "박둘", [("만두", 20)], company="새봄푸드")
    book = openpyxl.Workbook()
    for r in [["고객명", "SKU", "수량", "메모"], ["최셋", "FD-002", 5, ""], ["없음", "NOPE", 1, ""], ["음수", "FD-002", -5, ""], ["많음", "FD-002", 999, ""], ["정넷", "FD-001", 1, "빠르게"]]:
        book.active.append(r)
    book.save(OUT / "orders.xlsx")
    one.go("/orders")
    one.open("엑셀 업로드")
    one.pg.set_input_files("#p-file", str(OUT / "orders.xlsx"))
    one.pg.click("#panel-submit")
    one.pg.locator("#upload-result:not([hidden])").wait_for()
    assert "등록 2건, 실패 3건" in one.pg.inner_text("#upload-result"), one.pg.inner_text("#upload-result")
    one.idle()
    one.shot("06_주문")
    one.press("정넷", "수정")
    one.idle()
    one.pg.fill("#item-list input", "2")
    one.save("주문이 수정되었습니다")
    one.press("정넷", "보류", "보류 처리되었습니다")
    one.press("정넷", "재개", "재개되었습니다")
    one.press("정넷", "삭제", "삭제되었습니다")
    assert len(one.rows()) == 2, one.rows()

    one.barcode("최셋", db("SELECT order_no FROM orders WHERE customer_name = '최셋'")[0][0])
    one.go("/locations")
    one.barcode("B-1 이름", "B-1")

    # 7. 주문 입고 처리
    no = {r[0]: r[1] for r in db("SELECT customer_name, order_no FROM orders WHERE customer_name IN ('김하나', '박둘', '최셋')")}
    two.go("/inbound")
    assert len(two.rows()) == 1 and "만두" in two.rows()[0], two.rows()   # 다른 화주의 주문은 보이지 않는다
    one.go("/inbound")
    one.scan("#order-scan", "ORD-99999999", "주문을 찾을 수 없습니다", ok=False)
    one.scan("#order-scan", no["박둘"], "주문을 찾을 수 없습니다", ok=False)   # 다른 화주의 주문
    one.pg.locator("#order-scan").press_sequentially(no["김하나"])
    one.pg.press("#order-scan", "Enter")
    one.pg.locator("#side-panel.open").wait_for()
    one.idle()
    one.scan("#f-scan", "WRONG", "이 주문에 없는 상품", ok=False)
    for i in range(3):
        one.scan("#f-scan", "fd-002", f"생면 {i + 1} / 3")
    one.scan("#f-scan", "FD-002", "모두 찍었습니다", ok=False)
    one.save("두부 수량이 주문과 다릅니다")
    one.scan("#f-scan", "8801234567893", "두부 1 / 110")
    one.pg.fill("[aria-label='두부 확인한 수량']", "109")
    one.scan("#f-scan", "8801234567893", "모두 맞습니다")
    kim = db("SELECT id FROM orders WHERE customer_name = '김하나'")[0][0]
    assert one.api("POST", f"/inbound/{kim}/scan", {"counts": {}})[0] == 400, "서버도 수량을 확인해야 한다"
    one.pg.fill("#f-weight", "3.5")
    one.shot("07_주문입고")
    one.save("입고 완료했습니다")
    one.press("최셋", "스캔 없이 완료", "입고 완료했습니다")
    two.press("박둘", "스캔")
    for i in range(20):
        two.scan("#f-scan", "FD-001", "모두 맞습니다" if i == 19 else f"만두 {i + 1} / 20")
    two.save("입고 완료했습니다")
    two.scan("#order-scan", no["박둘"], "입고 완료 상태라", ok=False)
    assert stock("flow1", "FD-001") == 120, "주문 입고는 재고를 바꾸지 않는다"

    # 8~9. 팔레트에 담고 출고 확정하면 재고가 자동으로 빠진다
    one.go("/pallets")
    one.open("+ 팔레트 등록")
    one.pg.fill("#p-name", "새벽배송 1호")
    one.save("등록되었습니다")
    for customer in ("김하나", "최셋"):
        one.pick("#add-order", no[customer])
        one.pg.get_by_role("button", name="담기", exact=True).click()
        one.toast("주문을 담았습니다")
    one.shot("08_팔레트")
    oid, pid = (db("SELECT id FROM orders WHERE customer_name = '김하나'")[0][0], db("SELECT max(id) FROM pallet")[0][0])
    assert one.api("POST", f"/outbound/{oid}/start")[0] == 400, "팔레트에 담긴 주문은 따로 출고할 수 없다"
    one.pg.click("#ship-btn")
    one.toast("재고가 자동으로 차감되었습니다")
    assert (stock("flow1", "FD-001"), stock("flow1", "FD-002"), stock("flow2", "FD-001")) == (10, 40, 70)
    one.pg.locator("text=자동 차감 내역").wait_for()
    one.shot("09_출고완료")
    assert one.api("POST", f"/pallets/{pid}/outbound")[0] == 400 and stock("flow1", "FD-001") == 10, "두 번 출고되면 안 된다"
    assert db("SELECT count(*) FROM orders WHERE customer_name IN ('김하나', '최셋') AND status = 'SHIPPED'")[0][0] == 2
    two.go("/outbound")   # 팔레트 없이 한 건씩 출고
    two.press("박둘", "출고 시작", "출고 대기로 넘겼습니다")
    two.pg.click("text=출고 대기")
    two.press("박둘", "출고 완료", "재고를 차감했습니다")
    two.pg.locator(".tab-btn", has_text="출고 완료").click()
    two.press("박둘", "출하", "출하 완료했습니다")
    assert stock("flow2", "FD-001") == 50

    # 권한: 다른 화주의 데이터는 보거나 바꿀 수 없다
    product, loc = db("SELECT i.product_id, i.location_id FROM inventory i JOIN product p ON p.id = i.product_id JOIN account a ON a.id = p.account_id WHERE a.username = 'flow1' LIMIT 1")[0]
    for method, path, body in [
            ("POST", "/inventory/receive", {"productId": product, "locationId": loc, "quantity": 5}), ("POST", "/inventory/register", {"productId": product, "locationId": loc, "quantity": 5}),
            ("POST", "/inventory/adjust", {"productId": product, "locationId": loc, "quantity": -1, "reason": "x"}), ("PUT", f"/products/{product}", {"sku": "x", "name": "x"}), ("DELETE", f"/products/{product}", None),
            ("PATCH", f"/locations/{loc}/toggle", None), ("GET", f"/location-inventory/location/{loc}", None), ("GET", f"/orders/{oid}", None), ("DELETE", f"/orders/{oid}", None),
            ("POST", f"/inbound/{oid}/complete", None), ("POST", f"/outbound/{oid}/start", None), ("GET", f"/pallets/{pid}", None), ("POST", f"/pallets/{pid}/outbound", None),
            ("POST", "/orders", {"customerName": "x", "items": [{"productId": product, "quantity": 1}]})]:
        status, answer = two.api(method, path, body)
        assert status == 400, (method, path, status, answer)
    flow1 = db("SELECT id FROM account WHERE username = 'flow1'")[0][0]
    assert {o["customerName"] for o in two.api("GET", f"/orders?accountId={flow1}")[1]["content"]} == {"박둘"}
    assert all(r["accountId"] != flow1 for r in two.api("GET", f"/products?accountId={flow1}")[1]["content"])
    assert two.api("GET", "/admin/accounts")[0] == 403
    assert two.api("POST", "/orders", {"customerName": "x", "items": []})[0] == 400
    assert one.api("POST", "/inventory/receive", {"productId": product, "locationId": db("SELECT l.id FROM location l JOIN account a ON a.id = l.account_id WHERE a.username = 'flow1' AND l.code = 'Z-A'")[0][0], "quantity": 1})[0] == 400, "빈이 아니면 재고를 넣을 수 없다"

    # 10. 데이터마트: 오늘 한 일을 어제로 옮겨 배치를 돌리고 기간·일별·PDF를 확인한다
    yesterday = (now - timedelta(days=1)).date()
    db("UPDATE inventory_log l SET created_at = l.created_at - interval '1 day' FROM product p JOIN account a ON a.id = p.account_id WHERE p.id = l.product_id AND a.username LIKE 'flow%%'")
    subprocess.run([sys.executable, str(Path(etl.__file__)), "--refresh"], check=True)
    one.go("/datamart")
    text = re.sub(r"\s+", " ", one.pg.inner_text("#mart"))
    assert "두부 FD-001 한빛식품 부족 0 120 110 0 10 30" in text, text[:900]
    assert "새봄푸드" not in text
    one.shot("10_데이터마트_기간")
    one.pg.select_option("#mode", "day")
    one.idle()
    assert one.pg.input_value("#day") == str(yesterday) and "하루 결과" in one.pg.inner_text("#mart")
    one.shot("11_데이터마트_일별")
    with one.pg.expect_download() as got:
        one.pg.click("#pdf")
    assert got.value.suggested_filename == f"재고 데이터마트_한빛식품_{yesterday}.pdf", got.value.suggested_filename
    got.value.save_as(OUT / "day.pdf")
    pdf = re.sub(r"\s+", " ", " ".join(page.extract_text() for page in PdfReader(OUT / "day.pdf").pages))
    for word in ("한빛식품", "평균 출고", "날짜별 입고와 출고", "재고가 맞지 않은 상품", "실행 기록", "성공"):
        assert word in pdf, f"PDF에 '{word}'가 없다"
    admin.go("/datamart")
    assert "새봄푸드" in admin.pg.inner_text("#owner")
    admin.shot("12_데이터마트_관리자")
    with admin.pg.expect_download() as got:
        admin.pg.click("#pdf")
    got.value.save_as(OUT / "range.pdf")
    assert (OUT / "range.pdf").read_bytes()[:4] == b"%PDF"
    assert admin.api("GET", "/datamart?from=2026-12-31&to=2026-12-01")[0] == 400
    future = admin.api("GET", "/datamart?from=2099-01-01&to=2099-01-01")[1]
    assert future["from"] == future["to"] == str(yesterday), (future["from"], future["to"])

    # 집계 전 날짜를 고르면 이유를 알려준다
    today = str(now.date())
    one.go("/datamart")
    one.pg.fill("#from", today)
    one.pg.dispatch_event("#from", "change")
    one.pg.locator(".mart-wait", has_text=f"{today}은 아직 집계 전입니다").wait_for()
    one.idle()
    one.shot("13_데이터마트_집계전")
    # 해가 바뀐 기간: 2027년 1월 4일까지 집계한 뒤, 연도를 한 글자씩 쳐서 조회한다
    etl.main(today=max(now.date() + timedelta(days=1), date(2027, 1, 5)), argv=[])
    r = one.api("GET", "/datamart?from=2026-12-20&to=2027-01-04")[1]
    assert [f["base_date"] for f in r["flow"]][-5:] == ["2026-12-31", "2027-01-01", "2027-01-02", "2027-01-03", "2027-01-04"], r["flow"]
    one.go("/datamart")
    one.pg.locator("#from").click(position={"x": 20, "y": 10})
    one.pg.keyboard.type("01012027", delay=120)   # 시험용 브라우저는 월/일/연도 순서다
    one.pg.wait_for_timeout(900)
    one.idle()
    one.shot("14_데이터마트_2027")
    typed = one.pg.input_value("#from")
    assert typed == "2027-01-01", typed
    assert "2027-01-01부터 2027-01-04까지" in one.pg.inner_text("#mart"), one.pg.inner_text("#mart")[:200]

    # 스캐너 없이 목록에서 골라 입고하는 방법도 그대로 쓸 수 있다
    before = stock("flow1", "FD-001")
    one.go("/receiving")
    one.open("+ 입고 등록")
    one.pick("#p-product", "두부")
    one.pick("#p-loc", "B-1")
    one.pg.fill("#p-qty", "5")
    one.save("5개를 입고했습니다")
    one.pg.locator("#side-panel:not(.open)").wait_for(state="attached")
    assert stock("flow1", "FD-001") == before + 5

    # 나머지 화면도 오류 없이 열리는지, 로그아웃과 비밀번호 변경이 되는지 확인한다
    for path in ["/", "/admin/accounts", "/locations", "/location-inventory", "/products", "/inventory", "/inventory/history", "/receiving", "/orders", "/inbound", "/outbound", "/pallets"]:
        admin.go(path)
        assert "undefined" not in admin.pg.inner_text("body") and "불러오는 중" not in admin.pg.inner_text("body"), path
        admin.shot("관리자" + path.replace("/", "_"))
    two.go("/password")
    two.pg.fill("#current", PW)
    two.pg.fill("#next", PW + "2")
    two.pg.fill("#again", PW + "2")
    two.pg.get_by_role("button", name="변경", exact=True).click()
    two.toast("비밀번호가 변경되었습니다")
    two.go("/")
    two.pg.locator("form .logout-btn").click()
    two.pg.wait_for_url(BASE + "/login")
    User("flow2", PW + "2")
    one.pg.set_viewport_size({"width": 390, "height": 844})
    for path in ["/orders", "/pallets", "/datamart", "/receiving", "/inbound"]:
        one.go(path)
        assert one.pg.evaluate("document.documentElement.scrollWidth <= innerWidth + 1"), f"{path} 휴대폰 화면이 옆으로 넘친다"
        one.shot("휴대폰" + path.replace("/", "_"))
    assert not problems, "\n".join(problems)
print("전체 흐름 확인 완료")
