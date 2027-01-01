"""화주 계정 생성부터 데이터마트까지 실제 화면을 눌러 보고 이상한 점을 기록한다. 시험용 DB에서만 쓴다."""
import json
import os
import re
import subprocess
import sys
from pathlib import Path

import openpyxl
from playwright.sync_api import sync_playwright

sys.path.insert(0, "dw")
import etl  # noqa: E402

B = "http://localhost:9000"
OUT = Path("qa-out")
OUT.mkdir(exist_ok=True)
assert "localhost" in os.environ["DB_URL"]


def say(step, msg):
    print(f"[{step}] {msg}", flush=True)


def db(q):
    with etl.connect() as c:
        return c.execute(q).fetchall()


with sync_playwright() as p:
    br = p.chromium.launch()

    def session(name, user, pw):
        pg = br.new_context(viewport={"width": 1440, "height": 900}, locale="ko-KR", timezone_id="Asia/Seoul").new_page()
        pg.set_default_timeout(5000)
        pg.on("pageerror", lambda e: say(name, f"JS오류 {pg.url.replace(B, '')} {str(e)[:150]}"))
        pg.on("response", lambda r: r.status >= 400 and say(name, f"HTTP {r.status} {r.request.method} {r.url.replace(B, '')}"))
        pg.on("dialog", lambda d: d.accept())
        pg.goto(B + "/login")
        pg.fill("#username", user)
        pg.fill("#password", pw)
        pg.click("#submit-btn")
        pg.wait_for_url(B + "/")
        pg.wait_for_load_state("networkidle")
        return pg

    def go(pg, path):
        pg.goto(B + path)
        pg.wait_for_load_state("networkidle")

    def shot(pg, name):
        pg.wait_for_timeout(300)
        pg.screenshot(path=OUT / f"{name}.png")

    def toast(pg):
        pg.wait_for_timeout(700)
        return " / ".join(pg.locator(".toast-message").all_inner_texts()) or "(알림 없음)"

    def api(pg, m, path, data=None):
        return pg.evaluate("""async([m,p,d])=>{const r=await fetch('/api'+p,{method:m,headers:{'Content-Type':'application/json'},body:d?JSON.stringify(d):undefined});
          const t=await r.text();let j=null;try{j=JSON.parse(t)}catch{} return {s:r.status,j,t:t.slice(0,160)}}""", [m, path, data])

    def brief(r):
        return f"{r['s']} {r['t']}"

    def rows(pg, sel):
        return [re.sub(r"\s+", " ", t).strip() for t in pg.locator(sel + " tr").all_inner_texts()]

    def save(pg):
        pg.locator("#side-panel .drawer-footer .btn-primary").click()
        return toast(pg)

    def labels(pg):
        return [t for t in pg.locator("#side-panel .form-label").all_inner_texts() if t]

    def step(name, fn):
        try:
            fn()
        except Exception as e:
            say(name, "막힘: " + " ".join(str(e).split("\n")[:4])[:350])

    ad = session("관리자", "admin", "admin1234")

    def accounts():
        for u, co in [("qa1", "한빛식품"), ("qa2", "새봄푸드")]:
            go(ad, "/admin/accounts")
            ad.click("text=+ 계정 등록")
            ad.fill("#p-username", u)
            ad.fill("#p-password", "qa-pass-1")
            ad.fill("#p-company", co)
            say("1계정", f"{u}: {save(ad)}")
        say("1계정", rows(ad, "#account-body")[:3])
        shot(ad, "01_accounts")
        ad.fill("#filter-kw", "한빛")
        ad.click("button:text-is('검색')")
        ad.wait_for_timeout(600)
        say("1계정", f"검색 '한빛' → {rows(ad, '#account-body')}")
        say("1계정", "비밀번호 1자리 생성 → " + brief(api(ad, "POST", "/admin/accounts", {"username": "x", "password": "1"})))

    step("1계정", accounts)
    s1, s2 = session("화주1", "qa1", "qa-pass-1"), session("화주2", "qa2", "qa-pass-1")
    d = api(s1, "GET", "/dashboard")["j"]
    say("0대시보드", f"재고가 없는 새 화주에게 총재고={d['totalStock']}")

    def locations():
        for pg, n in [(s1, "화주1"), (s2, "화주2")]:
            go(pg, "/locations")
            for code, name, typ, parent in [("WH-1", "이천창고", "WAREHOUSE", None), ("Z-A", "A존", "ZONE", "WH-1"),
                                            ("R-1", "1랙", "RACK", "Z-A"), ("B-1", "1빈", "BIN", "R-1"), ("B-2", "2빈", "BIN", "R-1")]:
                for attempt in (1, 2):
                    pg.click("text=+ 로케이션 등록")
                    pg.fill("#p-code", code)
                    pg.fill("#p-name", name)
                    pg.select_option("#p-type", typ)
                    opts = pg.locator("#p-parent option").all_inner_texts()
                    hit = [o for o in opts if parent and o.startswith(parent + " ")]
                    if not parent or hit:
                        break
                    say("2로케이션", f"{n} {code}: 방금 만든 상위 {parent}가 목록에 없음 → 새로고침")
                    go(pg, "/locations")
                if parent:
                    pg.select_option("#p-parent", label=hit[0])
                say("2로케이션", f"{n} {code}: {save(pg)}")
        say("2로케이션", rows(s1, "#loc-body"))
        shot(s1, "03_locations")
        s1.locator("#loc-body tr", has_text="B-1").get_by_text("수정").click()
        say("2로케이션", "B-1(BIN) 수정 창의 유형 = " + s1.input_value("#p-type"))
        shot(s1, "04_location_edit")
        rack = loc(s1, "R-1")
        say("2로케이션", "하위가 있는 랙 삭제 → " + brief(api(s1, "DELETE", f"/locations/{rack}")))
        go(ad, "/locations")
        say("2로케이션", f"관리자 목록 {rows(ad, '#loc-body')[:4]}")
        shot(ad, "05_locations_admin")
        ad.click("text=+ 로케이션 등록")
        say("2로케이션", f"관리자 등록 항목 {labels(ad)}")

    def loc(pg, code):
        return [x for x in api(pg, "GET", "/locations")["j"] if x["code"] == code][0]["id"]

    def prod(pg, sku):
        return [x for x in api(pg, "GET", "/products/all")["j"] if x["sku"] == sku][0]["id"]

    def orders_of(pg):
        return api(pg, "GET", "/orders?size=50")["j"]["content"]

    step("2로케이션", locations)

    def products():
        for pg, names in [(s1, [("FD-001", "두부"), ("FD-002", "생면")]), (s2, [("FD-001", "만두")])]:
            go(pg, "/products")
            for sku, name in names:
                pg.click("text=+ 상품 등록")
                pg.fill("#p-sku", sku)
                pg.fill("#p-name", name)
                pg.fill("#p-category", "신선")
                pg.fill("#p-unit", "EA")
                say("3상품", f"{sku} {name}: {save(pg)}")
        say("3상품", f"등록 항목 {labels(s1)} 목록 {rows(s1, '#product-body')}")
        shot(s1, "06_products")
        api(s1, "PUT", f"/products/{prod(s1, 'FD-001')}", {"sku": "FD-001", "name": "두부", "category": "신선", "unit": "EA", "safetyStock": 30})
        q = "select p.sku,p.category,p.unit,p.safety_stock from product p join account a on a.id=p.account_id where a.username='qa1' order by 1"
        say("3상품", f"안전재고 30으로 저장해 둔 상태 {db(q)}")
        go(s1, "/products")
        s1.locator("#product-body tr", has_text="FD-001").get_by_text("수정").click()
        say("3상품", f"수정 창 카테고리='{s1.input_value('#p-category')}' 단위='{s1.input_value('#p-unit')}'")
        say("3상품", f"아무것도 안 바꾸고 저장 {save(s1)} → {db(q)}")
        go(ad, "/products")
        ad.click("text=+ 상품 등록")
        say("3상품", f"관리자 등록 항목 {labels(ad)}")
        ad.fill("#p-sku", "ADM-1")
        ad.fill("#p-name", "관리자등록")
        say("3상품", f"관리자가 등록 {save(ad)} 화주={db('select account_id from product where sku=' + chr(39) + 'ADM-1' + chr(39))}")
        shot(ad, "07_products_admin")

    step("3상품", products)

    def stock():
        def add(pg, sku, qty, lo):
            go(pg, "/inventory")
            pg.click("text=+ 재고 입력")
            pg.fill("#p-sku", sku)
            pg.fill("#p-qty", str(qty))
            pg.fill("#p-loc", str(lo))
            return save(pg)
        say("4재고", "로케이션에 'B-1' 입력 → " + add(s1, "FD-002", 50, "B-1"))
        shot(s1, "08_inventory_form")
        say("4재고", "화주1 FD-002 50개(번호로) → " + add(s1, "FD-002", 50, loc(s1, "B-1")))
        say("4재고", "화주1 FD-001 100개(화주2와 같은 SKU) → " + add(s1, "FD-001", 100, loc(s1, "B-1")))
        shot(s1, "09_inventory_same_sku")
        say("4재고", "화주2 FD-001 70개 → " + add(s2, "FD-001", 70, loc(s2, "B-1")))
        say("4재고", "빈이 아닌 존에 재고 넣기 → " + add(s1, "FD-002", 1, loc(s1, "Z-A")))
        say("4재고", "화주2가 화주1 상품 재고 입력 → " + add(s2, "FD-002", 5, loc(s1, "B-1")))
        say("4재고", "화주2가 화주1 재고 차감 → " + brief(api(s2, "POST", "/inventory/adjust", {"productSku": "FD-002", "quantity": -1, "reason": "x"})))
        go(s2, "/inventory")
        s2.click("text=변동 이력")
        s2.wait_for_timeout(500)
        say("4재고", f"화주2 변동 이력 {rows(s2, '#log-body')}")
        shot(s2, "10_log_other_shipper")
        for pg, q in [(s1, 100), (s2, 70)]:   # 막혔으면 뒤 흐름을 위해 같은 모양으로 채운다
            pid, lid = prod(pg, "FD-001"), loc(pg, "B-1")
            if not db(f"select 1 from inventory where product_id={pid}"):
                with etl.connect() as c:
                    c.autocommit = True
                    c.execute("INSERT INTO inventory(id,product_id,location_id,quantity,version) VALUES (nextval('hibernate_sequence'),%s,%s,%s,0)", (pid, lid, q))
                    c.execute("INSERT INTO inventory_log(id,product_id,location_id,type,quantity,reference_type,created_at) VALUES (nextval('hibernate_sequence'),%s,%s,'INBOUND',%s,'MANUAL',now() at time zone 'utc')", (pid, lid, q))
                say("4재고", f"막혀서 시험용으로 FD-001 {q}개를 DB에 직접 넣음")

    step("4재고", stock)

    def search():
        go(s1, "/location-inventory")
        say("5재고조회", "트리 " + s1.locator("#tree-root").inner_text().replace("\n", " "))
        s1.locator(".tree-node", has_text="B-1").last.click()
        say("5재고조회", f"B-1 클릭 {toast(s1)} {rows(s1, '#detail-body')} {s1.inner_text('#detail-meta')}")
        shot(s1, "12_loc_detail")
        go(s1, "/inventory/history")
        say("5재고조회", f"이력 {rows(s1, '#hist-body')[:3]}")
        for label, typ, sku, a, b in [("유형=출고", "OUTBOUND", "", "", ""), ("SKU=없는것", "", "NOPE", "", ""), ("2020년", "", "", "2020-01-01", "2020-01-02")]:
            s1.select_option("#filter-type", typ)
            s1.fill("#filter-sku", sku)
            s1.fill("#filter-from", a)
            s1.fill("#filter-to", b)
            s1.click("button:text-is('검색')")
            s1.wait_for_timeout(600)
            say("5재고조회", f"이력 필터 {label} → {len(rows(s1, '#hist-body'))}줄 {rows(s1, '#hist-body')[:1]}")
        shot(s1, "13_history_2020")

    step("5재고조회", search)

    def orders():
        for pg, n, q in [(s1, "화주1", 10), (s2, "화주2", 20)]:
            go(pg, "/orders")
            pg.click("text=+ 주문 등록")
            pg.select_option("#sku-select", "FD-001")
            pg.fill("#item-qty", str(q))
            pg.click("button:text-is('추가')")
            pg.fill("#p-memo-create", "경비실")
            shot(pg, "14_order_form")
            say("6주문", f"{n}: {save(pg)}")
        say("6주문", f"화주1 목록 {rows(s1, '#order-body')}")
        wb = openpyxl.Workbook()
        for r in [["고객명", "SKU", "수량"], ["김하나", "FD-001", 3], ["박둘", "NOPE", 2], ["최셋", "FD-001", -5], ["정넷", "FD-002", 2]]:
            wb.active.append(r)
        wb.save(OUT / "orders.xlsx")
        s1.set_input_files("#excel-input", str(OUT / "orders.xlsx"))
        s1.wait_for_timeout(800)
        say("6주문", f"엑셀 4행(없는 SKU 1, 수량 -5 1) → {toast(s1)} {rows(s1, '#order-body')}")
        shot(s1, "15_orders_excel")
        fd = prod(s1, "FD-001")
        say("6주문", "재고 초과 99999개 → " + str(api(s1, "POST", "/orders", {"items": [{"productId": fd, "quantity": 99999}]})["s"]))
        say("6주문", "상품 없는 주문 → " + str(api(s1, "POST", "/orders", {"items": []})["s"]))
        say("6주문", "남의 상품으로 주문 → " + str(api(s1, "POST", "/orders", {"items": [{"productId": prod(s2, "FD-001"), "quantity": 1}]})["s"]))
        go(ad, "/orders")
        say("6주문", f"관리자 머리글 {ad.locator('thead th').all_inner_texts()}")
        shot(ad, "16_orders_admin")
        ad.click("text=+ 주문 등록")
        o = ad.locator("#sku-select option").all_inner_texts()
        say("6주문", f"관리자 상품 선택지 {o}")
        ad.select_option("#sku-select", index=[i for i, t in enumerate(o) if "만두" in t][0])
        ad.click("button:text-is('추가')")
        say("6주문", "관리자가 만두를 골랐을 때 담긴 것 → " + ad.locator("#item-list").inner_text().replace("\n", " "))
        say("6주문", "관리자 등록 후 화주 → " + save(ad) + str(db("select account_id from orders order by id desc limit 1")))

    step("6주문", orders)

    def inbound():
        go(s1, "/inbound")
        say("7주문입고", f"화주1 화면 {rows(s1, '#inbound-body')}")
        shot(s1, "17_inbound")
        say("7주문입고", f"화주2가 볼 수 있는 주문의 화주 {api(s2, 'GET', '/inbound/pending')['j']['totalElements']}건, 본인 것 {len(orders_of(s2))}건")
        os1 = orders_of(s1)
        byqty = {o["items"][0]["quantity"]: o["id"] for o in os1 if o["items"]}
        say("7주문입고", "화주2가 화주1 주문 완료 처리 → " + str(api(s2, "POST", f"/inbound/{byqty[10]}/complete")["s"]))
        tot = "select coalesce(sum(quantity),0) from inventory"
        b = db(tot)[0][0]
        o2 = orders_of(s2)[0]["id"]
        go(s2, "/inbound")
        s2.locator("#inbound-body tr", has_text=f"#{o2}").get_by_text("스캔").click()
        s2.fill("#f-barcode", "WRONG-BARCODE")
        s2.fill("#f-weight", "1.5")
        shot(s2, "18_scan")
        s2.click("text=스캔 확인")
        say("7주문입고", f"틀린 바코드 스캔 → {toast(s2)}, 총재고 {b} → {db(tot)[0][0]}")
        for q in (99999, -5):
            if q in byqty:
                say("7주문입고", f"{q}개 주문 완료 → " + brief(api(s1, "POST", f"/inbound/{byqty[q]}/complete"))[:130])
        go(s1, "/inbound")
        s1.locator(".tab-bar button", has_text="완료").click()
        s1.wait_for_timeout(500)
        say("7주문입고", f"완료 탭 {rows(s1, '#inbound-body')}")

    step("7주문입고", inbound)
    stockq = "select a.username,p.sku,i.quantity from inventory i join product p on p.id=i.product_id join account a on a.id=p.account_id where a.username like 'qa%' order by 1,2"
    statq = "select a.username,o.id,o.status from orders o join account a on a.id=o.account_id where a.username like 'qa%' order by 2"

    def pallet():
        go(s1, "/pallets")
        s1.click("text=+ 팔레트 등록")
        s1.fill("#p-code", "PLT-QA")
        say("8팔레트", "등록 " + save(s1))
        say("8팔레트", f"목록 {rows(s1, '#pallet-body')} / 서버 {api(s1, 'GET', '/pallets')['t']}")
        shot(s1, "20_pallets")
        pid = api(s1, "GET", "/pallets")["j"][-1]["id"]
        s1.evaluate(f"openOrders({pid},'PLT-QA')")
        o1 = [o for o in orders_of(s1) if o["status"] == "INBOUND_COMPLETED" and o["items"][0]["quantity"] == 10][0]["id"]
        s1.fill("#om-outbound-id", str(o1))
        s1.click("#order-modal button:text-is('추가')")
        say("8팔레트", "(창을 강제로 열고) 주문 추가 → " + toast(s1))
        shot(s1, "21_pallet_orders")
        say("8팔레트", "서버 기능으로 직접 추가 → " + str(api(s1, "POST", f"/pallets/{pid}/orders/{o1}")["s"]))
        o2 = orders_of(s2)[0]["id"]
        say("8팔레트", "다른 화주 주문도 같은 팔레트에 → " + str(api(s1, "POST", f"/pallets/{pid}/orders/{o2}")["s"]))
        say("8팔레트", "피킹 목록 " + json.dumps(api(s1, "GET", f"/pallets/{pid}")["j"]["pickingList"], ensure_ascii=False))
        s1.evaluate("refreshOrderList()")
        s1.wait_for_timeout(500)
        say("8팔레트", "창에 보이는 담긴 주문 → " + s1.locator("#om-order-list").inner_text())
        say("9출고", f"출고 전 {db(stockq)}")
        s1.click("#order-modal >> text=출고 시작")
        say("9출고", f"팔레트 출고 {toast(s1)} → {db(stockq)} {db(statq)}")
        ids = [o["id"] for o in orders_of(s1) if o["status"] == "INBOUND_PENDING" and o["items"] and o["items"][0]["quantity"] == 3]
        i = ids[0]
        api(s1, "POST", f"/inbound/{i}/complete")
        p2 = api(s1, "POST", "/pallets", {"code": "P2"})["j"]["id"]
        api(s1, "POST", f"/pallets/{p2}/orders/{i}")
        b = db(stockq)
        r = [api(s1, "POST", x)["s"] for x in (f"/outbound/{i}/start", f"/outbound/{i}/complete")]
        m = db(stockq)
        r.append(api(s1, "POST", f"/pallets/{p2}/outbound")["s"])
        say("9출고", f"팔레트에 담긴 3개 주문을 출고 화면에서 먼저 출고 후 팔레트 출고 {r}: {b} → {m} → {db(stockq)}")
        say("9출고", f"팔레트 수정 {api(s1, 'PUT', f'/pallets/{pid}', {'code': 'a'})['s']} 삭제 {api(s1, 'DELETE', f'/pallets/{pid}')['s']} 주문 수정 {api(s1, 'PUT', f'/orders/{o1}', {'quantity': 1})['s']}")

    step("8팔레트", pallet)

    def outbound():
        go(s1, "/outbound")
        say("9출고", f"출고 대기(화주1) {rows(s1, '#outbound-body')}")
        shot(s1, "23_outbound")
        s1.click("button:text-is('처리 중')")
        s1.wait_for_timeout(500)
        say("9출고", f"처리 중(화주1) {rows(s1, '#outbound-body')}")
        go(s1, "/orders")
        shot(s1, "25_orders_after")
        say("9출고", f"주문 목록 {rows(s1, '#order-body')}")

    step("9출고", outbound)

    def mart():
        r = subprocess.run([sys.executable, "dw/etl.py"], capture_output=True, text=True)
        say("10마트", "일 배치 " + (r.stdout + r.stderr)[-200:])
        go(s1, "/datamart")
        shot(s1, "26_datamart")
        say("10마트", s1.locator("#mart").inner_text()[:500].replace("\n", " "))
        say("10마트", f"날짜 선택 {s1.locator('.mart-page input[type=date]').count()}개, PDF {s1.locator('text=/PDF/i').count()}개")
        go(ad, "/datamart")
        say("10마트", f"관리자 화주 목록 {ad.locator('#owner option').all_inner_texts()}")
        go(ad, "/")
        shot(ad, "28_dashboard_admin")
        say("0대시보드", ad.locator(".content-body").inner_text().replace("\n", " ")[:600])

    step("10마트", mart)

    def etc():
        ad.locator(".logout-btn").click()
        ad.wait_for_timeout(600)
        say("기타", f"로그아웃 → {ad.url.replace(B, '')} {ad.locator('body').inner_text()[:80]}")
        shot(ad, "29_logout")
        s1.set_viewport_size({"width": 390, "height": 844})
        go(s1, "/orders")
        shot(s1, "30_mobile")
        say("기타", f"비밀번호가 글자 그대로 저장됨 = {db(chr(115) + 'elect password = ' + chr(39) + 'qa-pass-1' + chr(39) + ' from account where username = ' + chr(39) + 'qa1' + chr(39))}")

    step("기타", etc)
say("끝", "점검 완료")
