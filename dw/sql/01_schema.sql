-- 분석용 테이블. 운영 테이블(public)과 섞이지 않게 dw 스키마에 따로 둔다.
CREATE SCHEMA IF NOT EXISTS dw;

-- [1] 스테이징: 운영 DB에서 가져온 그날의 원본. 다시 계산할 때 여기서부터 시작한다.
CREATE TABLE IF NOT EXISTS dw.stg_inventory (
    base_date  date    NOT NULL,
    product_id bigint  NOT NULL,
    quantity   integer NOT NULL,
    PRIMARY KEY (base_date, product_id)
);
CREATE TABLE IF NOT EXISTS dw.stg_movement (
    log_id     bigint PRIMARY KEY,           -- 운영 inventory_log.id, 같은 이력이 두 번 쌓이지 않게 한다
    base_date  date        NOT NULL,
    product_id bigint      NOT NULL,
    type       varchar(20) NOT NULL,
    quantity   integer     NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_stg_movement_date ON dw.stg_movement (base_date);

-- [2] DW: 기준 정보(dim)와 날짜별 실적(fact)
CREATE TABLE IF NOT EXISTS dw.dim_product (
    product_id   bigint PRIMARY KEY,
    sku          varchar(255) NOT NULL,
    name         varchar(255),
    category     varchar(255),
    safety_stock integer NOT NULL DEFAULT 0
);
-- 화주 정보. 이미 만들어진 테이블에도 적용되도록 열을 따로 추가한다.
ALTER TABLE dw.dim_product ADD COLUMN IF NOT EXISTS account_id bigint;
ALTER TABLE dw.dim_product ADD COLUMN IF NOT EXISTS owner_code varchar(255);
ALTER TABLE dw.dim_product ADD COLUMN IF NOT EXISTS owner_name varchar(255);
CREATE TABLE IF NOT EXISTS dw.fact_inventory_daily (   -- 상품 × 날짜 1행
    base_date    date    NOT NULL,
    product_id   bigint  NOT NULL REFERENCES dw.dim_product,
    opening_qty  integer NOT NULL,           -- 전날 마감 재고
    inbound_qty  integer NOT NULL,
    outbound_qty integer NOT NULL,
    adjust_qty   integer NOT NULL,
    closing_qty  integer NOT NULL,           -- 운영 DB의 실제 재고
    PRIMARY KEY (base_date, product_id)
);

-- [3] Data Mart: 바로 보고 판단할 수 있는 표
CREATE TABLE IF NOT EXISTS dw.mart_stock_status (
    base_date      date    NOT NULL,
    product_id     bigint  NOT NULL REFERENCES dw.dim_product,
    closing_qty    integer NOT NULL,
    safety_stock   integer NOT NULL,
    avg_outbound   numeric(10,1) NOT NULL,   -- 최근 7일 하루 평균 출고
    days_of_supply numeric(10,1),            -- 지금 재고로 버틸 수 있는 날. 출고가 없으면 비움
    status         varchar(20) NOT NULL,     -- 부족 / 주의 / 정상
    PRIMARY KEY (base_date, product_id)
);

-- [4] 정합성 검증 결과와 실행 기록
CREATE TABLE IF NOT EXISTS dw.dq_stock_mismatch (
    base_date    date    NOT NULL,
    product_id   bigint  NOT NULL REFERENCES dw.dim_product,
    expected_qty integer NOT NULL,           -- 전날 재고 + 입고 - 출고 + 조정
    actual_qty   integer NOT NULL,
    diff_qty     integer NOT NULL,
    PRIMARY KEY (base_date, product_id)
);
CREATE TABLE IF NOT EXISTS dw.etl_run (
    run_id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    base_date   date        NOT NULL,
    status      varchar(20) NOT NULL,        -- SUCCESS / FAILED
    movements   integer,
    mismatches  integer,
    message     text,
    finished_at timestamptz NOT NULL DEFAULT now()
);
