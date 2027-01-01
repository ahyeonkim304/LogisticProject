"""운영 DB(물류관리 웹) → DW → Data Mart 일 배치.

  python dw/etl.py              어제까지 빠진 날짜를 모두 처리 (처음에는 30일치)
  python dw/etl.py --refresh    마지막 날짜를 웹 DB에서 다시 가져와 계산
  python dw/etl.py --rebuild    스테이징에 저장된 원본으로 전체 다시 계산

접속 정보는 웹과 같은 환경변수를 쓴다: DB_URL, DB_USERNAME, DB_PASSWORD
"""
import argparse
import os
import sys
from datetime import date, datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

import psycopg

from simulate import REF, ensure_master, simulate_day

SQL = Path(__file__).parent / "sql"
FIRST_RUN_DAYS = 30


def connect():
    missing = [k for k in ("DB_URL", "DB_USERNAME", "DB_PASSWORD") if not os.environ.get(k)]
    if missing:
        sys.exit(f"환경변수가 없습니다: {', '.join(missing)}")
    url = os.environ["DB_URL"].strip().removeprefix("jdbc:").split("?")[0]
    local = "localhost" in url or "127.0.0.1" in url
    # prepare_threshold=None: Supabase 연결 풀러(트랜잭션 모드)에서 prepared statement 충돌 방지
    return psycopg.connect(url, user=os.environ["DB_USERNAME"].strip(), password=os.environ["DB_PASSWORD"].strip(),
                           sslmode="prefer" if local else "require", connect_timeout=30, prepare_threshold=None)


def run_sql(cur, name, params=None):
    """파일 안의 문장을 하나씩 실행한다. (주석에는 세미콜론을 쓰지 않는다)"""
    for stmt in (SQL / name).read_text(encoding="utf-8").split(";"):
        if stmt.strip():
            cur.execute(stmt, params)


def extract(cur, day):
    run_sql(cur, "02_products.sql")
    run_sql(cur, "02_extract.sql", {"d": day, "sim": REF})


def transform(cur, day):
    run_sql(cur, "03_transform.sql", {"d": day})
    moves = cur.execute("SELECT count(*) FROM dw.stg_movement WHERE base_date = %s", (day,)).fetchone()[0]
    bad = cur.execute("SELECT count(*) FROM dw.dq_stock_mismatch WHERE base_date = %s", (day,)).fetchone()[0]
    return moves, bad


def log_run(conn, day, status, moves=None, bad=None, message=None):
    conn.execute("INSERT INTO dw.etl_run (base_date, status, movements, mismatches, message) "
                 "VALUES (%s, %s, %s, %s, %s)", (day, status, moves, bad, message))


def process_day(conn, day):
    """하루치를 한 트랜잭션으로 처리한다. 중간에 실패하면 그날 작업은 모두 취소된다."""
    try:
        with conn.transaction():
            cur = conn.cursor()
            simulate_day(cur, day)
            extract(cur, day)
            moves, bad = transform(cur, day)
            log_run(conn, day, "SUCCESS", moves, bad)
    except Exception as e:
        log_run(conn, day, "FAILED", message=type(e).__name__)
        raise
    print(f"{day}  입출고 {moves}건, 불일치 {bad}건")


def main(today=None, argv=None):
    ap = argparse.ArgumentParser()
    mode = ap.add_mutually_exclusive_group()
    mode.add_argument("--refresh", action="store_true")
    mode.add_argument("--rebuild", action="store_true")
    args = ap.parse_args(argv)
    today = today or datetime.now(ZoneInfo("Asia/Seoul")).date()
    yesterday = today - timedelta(days=1)

    with connect() as conn:
        conn.autocommit = True
        with conn.transaction():
            run_sql(conn.cursor(), "01_schema.sql")
            ensure_master(conn.cursor(), yesterday)
            run_sql(conn.cursor(), "02_products.sql")
        if args.rebuild:
            days = [r[0] for r in conn.execute("SELECT DISTINCT base_date FROM dw.stg_inventory ORDER BY 1")]
            with conn.transaction():
                for d in days:
                    transform(conn.cursor(), d)
            print(f"{len(days)}일치를 다시 계산했습니다.")
            return
        last = conn.execute("SELECT max(base_date) FROM dw.etl_run WHERE status = 'SUCCESS'").fetchone()[0]
        day = last + timedelta(days=1) if last else yesterday - timedelta(days=FIRST_RUN_DAYS - 1)
        if day > yesterday:
            print("이미 최신 상태입니다.")
            if args.refresh:
                process_day(conn, last)
        while day <= yesterday:
            process_day(conn, day)
            day += timedelta(days=1)


if __name__ == "__main__":
    main()
