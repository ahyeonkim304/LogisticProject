"""가상 화주의 하루치 입출고를 운영 테이블에 만든다. (실제 회사·고객 데이터가 아님)

같은 날짜는 항상 같은 값이 나오고, 이미 만든 날짜는 건너뛴다.
"""
import random
import secrets
from datetime import datetime, time

# 보관 구분 → 화주 아이디, 회사명
OWNERS = {"냉장": ("dw_demo", "가상 냉장식품"), "냉동": ("dw_demo_frozen", "가상 냉동식품"), "상온": ("dw_demo_dry", "가상 상온식품")}
OWNER_CODES = [code for code, _ in OWNERS.values()]
REF = "DW_SIM"

# SKU, 상품명, 보관 구분, 안전재고, 하루 평균 출고
PRODUCTS = [
    ("DW-001", "두부 300g", "냉장", 150, 90),
    ("DW-002", "콩나물 250g", "냉장", 130, 80),
    ("DW-003", "생면 2인분", "냉장", 80, 45),
    ("DW-004", "어묵 500g", "냉장", 70, 38),
    ("DW-005", "왕만두 1kg", "냉동", 90, 50),
    ("DW-006", "볶음밥 4인분", "냉동", 60, 32),
    ("DW-007", "피자 2판", "냉동", 45, 24),
    ("DW-008", "간장 1L", "상온", 40, 18),
    ("DW-009", "김 20봉", "상온", 60, 35),
    ("DW-010", "생수 2L 6입", "상온", 110, 70),
]
MISSING_LOG_RATE = 0.12  # 하루에 한 건, 이력 없이 재고만 바뀌는 상황을 만들 확률


def _next_id(cur):
    return cur.execute("SELECT nextval('hibernate_sequence')").fetchone()[0]


def ensure_master(cur, day):
    """가상 화주·창고·상품을 만든다. 이미 있으면 빠진 것만 채우고, 상품은 보관 구분에 맞는 화주로 옮긴다."""
    for category, (code, company) in OWNERS.items():
        row = cur.execute("SELECT id FROM account WHERE username = %s", (code,)).fetchone()
        acc = row[0] if row else cur.execute("SELECT nextval('account_seq')").fetchone()[0]
        if row:
            cur.execute("UPDATE account SET company_name = %s WHERE id = %s AND company_name <> %s", (company, acc, company))
        else:
            # 로그인에 쓰지 않는 계정: 무작위 비밀번호 + REJECTED 상태
            cur.execute(
                "INSERT INTO account (id, username, password, role, status, company_name, deleted, created_at) "
                "VALUES (%s, %s, %s, 'CLIENT', 'REJECTED', %s, false, %s)",
                (acc, code, secrets.token_urlsafe(32), company, day))
        row = cur.execute("SELECT id FROM location WHERE account_id = %s AND code = 'DW-BIN-01'", (acc,)).fetchone()
        loc = row[0] if row else _next_id(cur)
        if not row:
            cur.execute("INSERT INTO location (id, account_id, code, name, type, active) "
                        "VALUES (%s, %s, 'DW-BIN-01', '가상 창고', 'BIN', true)", (loc, acc))
        for sku, name, kind, safety, _ in PRODUCTS:
            if kind != category:
                continue
            row = cur.execute("SELECT p.id, p.account_id FROM product p JOIN account a ON a.id = p.account_id "
                              "WHERE a.username = ANY(%s) AND p.sku = %s", (OWNER_CODES, sku)).fetchone()
            if not row:
                pid = _next_id(cur)
                cur.execute("INSERT INTO product (id, account_id, sku, name, category, unit, safety_stock, deleted) "
                            "VALUES (%s, %s, %s, %s, %s, 'EA', %s, false)", (pid, acc, sku, name, category, safety))
                cur.execute("INSERT INTO inventory (id, product_id, location_id, quantity, version) "
                            "VALUES (%s, %s, %s, 0, 0)", (_next_id(cur), pid, loc))
            elif row[1] != acc:
                cur.execute("UPDATE product SET account_id = %s WHERE id = %s", (acc, row[0]))
                cur.execute("UPDATE inventory SET location_id = %s WHERE product_id = %s", (loc, row[0]))
                cur.execute("UPDATE inventory_log SET location_id = %s WHERE product_id = %s", (loc, row[0]))


def _move(cur, pid, loc, kind, qty, at, write_log=True):
    """앱과 같은 규칙으로 재고를 바꾸고 이력을 남긴다."""
    delta = qty if kind == "INBOUND" else -qty
    cur.execute("UPDATE inventory SET quantity = quantity + %s, version = version + 1 "
                "WHERE product_id = %s AND location_id = %s", (delta, pid, loc))
    if write_log:
        cur.execute("INSERT INTO inventory_log (id, product_id, location_id, type, quantity, reference_type, "
                    "reference_id, created_at) VALUES (%s, %s, %s, %s, %s, %s, %s, %s)",
                    (_next_id(cur), pid, loc, kind, qty, REF, int(at.strftime("%Y%m%d")), at))


def simulate_day(cur, day):
    done = cur.execute("SELECT 1 FROM inventory_log WHERE reference_type = %s AND reference_id = %s LIMIT 1",
                       (REF, int(day.strftime("%Y%m%d")))).fetchone()
    if done:
        return False

    rnd = random.Random(day.toordinal())
    weekday = [1.1, 1.0, 1.0, 1.05, 1.2, 0.6, 0.35][day.weekday()]
    broken_sku = rnd.choice(PRODUCTS)[0] if rnd.random() < MISSING_LOG_RATE else None

    for sku, _, _, safety, avg in PRODUCTS:
        pid, loc, qty = cur.execute(
            "SELECT p.id, i.location_id, i.quantity FROM product p JOIN account a ON a.id = p.account_id "
            "JOIN inventory i ON i.product_id = p.id WHERE a.username = ANY(%s) AND p.sku = %s", (OWNER_CODES, sku)).fetchone()
        # 재고가 안전재고의 2배보다 적으면 오전에 5일치 입고. 가끔 입고가 밀린다.
        if qty < safety * 2 and (qty == 0 or rnd.random() > 0.35):
            inbound = round(avg * 5 * rnd.uniform(0.9, 1.1) / 10) * 10
            _move(cur, pid, loc, "INBOUND", inbound, datetime.combine(day, time(9, 0)))
            qty += inbound
        outbound = min(qty, max(0, round(avg * weekday * rnd.gauss(1, 0.15))))
        if outbound:
            _move(cur, pid, loc, "OUTBOUND", outbound, datetime.combine(day, time(15, 0)))
            qty -= outbound
        if sku == broken_sku and qty > 10:
            _move(cur, pid, loc, "OUTBOUND", rnd.randint(3, 10), datetime.combine(day, time(17, 0)), write_log=False)
    return True
