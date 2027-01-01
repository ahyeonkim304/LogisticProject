"""가상 화주의 하루치 입출고를 운영 테이블에 만든다. (실제 회사·고객 데이터가 아님)

같은 날짜는 항상 같은 값이 나오고, 이미 만든 날짜는 건너뛴다.
"""
import random
import secrets
from datetime import datetime, time

OWNER = "dw_demo"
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


def _ensure_master(cur, day):
    """가상 화주·창고·상품을 처음 한 번만 만든다."""
    row = cur.execute("SELECT id FROM account WHERE username = %s", (OWNER,)).fetchone()
    if row:
        return
    acc = cur.execute("SELECT nextval('account_seq')").fetchone()[0]
    # 로그인에 쓰지 않는 계정: 무작위 비밀번호 + REJECTED 상태
    cur.execute(
        "INSERT INTO account (id, username, password, role, status, company_name, deleted, created_at) "
        "VALUES (%s, %s, %s, 'CLIENT', 'REJECTED', '가상 화주', false, %s)",
        (acc, OWNER, secrets.token_urlsafe(32), day))
    loc = _next_id(cur)
    cur.execute("INSERT INTO location (id, account_id, code, name, type, active) "
                "VALUES (%s, %s, 'DW-BIN-01', '가상 창고', 'BIN', true)", (loc, acc))
    for sku, name, category, safety, _ in PRODUCTS:
        pid = _next_id(cur)
        cur.execute("INSERT INTO product (id, account_id, sku, name, category, unit, safety_stock, deleted) "
                    "VALUES (%s, %s, %s, %s, %s, 'EA', %s, false)", (pid, acc, sku, name, category, safety))
        cur.execute("INSERT INTO inventory (id, product_id, location_id, quantity, version) "
                    "VALUES (%s, %s, %s, 0, 0)", (_next_id(cur), pid, loc))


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
    _ensure_master(cur, day)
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
            "JOIN inventory i ON i.product_id = p.id WHERE a.username = %s AND p.sku = %s", (OWNER, sku)).fetchone()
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
