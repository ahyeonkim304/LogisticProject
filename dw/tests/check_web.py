"""시험용 DB로 켠 웹에서 입고하고, 일 배치를 돌린 뒤 데이터마트 API와 화면을 확인한다."""
import json
import os
import subprocess
import sys
import urllib.request
from datetime import timedelta
from http.cookiejar import CookieJar
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parents[1]))
import etl  # noqa: E402

BASE = "http://localhost:9000"
assert "localhost" in os.environ["DB_URL"]


def client(user, password):
    op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(CookieJar()))

    def call(path, body=None):
        req = urllib.request.Request(BASE + path, data=json.dumps(body).encode() if body is not None else None,
                                     headers={"Content-Type": "application/json"})
        return op.open(req).read().decode()
    call("/api/auth/login", {"username": user, "password": password})
    return call


admin, shipper = client("admin", "admin1234"), client("client1", "client1234")
assert json.loads(admin("/api/datamart"))["baseDate"] is None, "배치 전에는 빈 화면이어야 한다"

with etl.connect() as c:   # 웹과 같은 모양의 입고 이력을 어제 날짜로 넣는다
    c.autocommit = True
    pid, loc = c.execute("SELECT i.product_id, i.location_id FROM inventory i JOIN product p ON p.id = i.product_id "
                         "JOIN account a ON a.id = p.account_id WHERE a.username = 'client1' AND p.sku = 'SKU-001'").fetchone()
    from datetime import datetime
    from zoneinfo import ZoneInfo
    day = datetime.now(ZoneInfo("Asia/Seoul")).date() - timedelta(days=1)
    c.execute("UPDATE inventory SET quantity = quantity + 7 WHERE product_id = %s", (pid,))
    c.execute("INSERT INTO inventory_log (id, product_id, location_id, type, quantity, reference_type, created_at) "
              "VALUES (nextval('hibernate_sequence'), %s, %s, 'INBOUND', 7, 'MANUAL', %s)", (pid, loc, f"{day} 03:00"))

subprocess.run([sys.executable, str(Path(etl.__file__))], check=True)

everyone, mine = json.loads(admin("/api/datamart")), json.loads(shipper("/api/datamart?accountId=1"))
assert everyone["baseDate"] == str(day) and len(everyone["owners"]) == 3
assert len(everyone["stock"]) == 15 and len(everyone["flow"]) == 30
assert len(mine["stock"]) == 3 and "owners" not in mine, "일반 계정은 자기 상품만 봐야 한다"
assert mine["flow"][-1]["inbound"] == 7
assert next(s for s in mine["stock"] if s["sku"] == "SKU-001")["closing_qty"] == 57
one = json.loads(admin(f"/api/datamart?accountId={everyone['owners'][0]['account_id']}"))
assert 0 < len(one["stock"]) < 15
assert 'href="/datamart"' in admin("/datamart") and "재고 데이터마트" in admin("/datamart")
Path("datamart.json").write_text(json.dumps(everyone, ensure_ascii=False), encoding="utf-8")
print("웹 확인 완료")
