-- 스테이징 → DW → Data Mart. 그날 결과를 지우고 다시 넣으므로 여러 번 실행해도 결과가 같다.
DELETE FROM dw.fact_inventory_daily WHERE base_date = %(d)s;
INSERT INTO dw.fact_inventory_daily
SELECT s.base_date, s.product_id,
       -- DW에 처음 들어온 상품은 전날 기록이 없으므로, 마감 재고에서 그날 입출고를 되돌려 시작 재고로 삼는다
       COALESCE(prev.quantity, s.quantity - COALESCE(SUM(CASE WHEN m.type = 'OUTBOUND' THEN -m.quantity ELSE m.quantity END), 0)),
       COALESCE(SUM(m.quantity) FILTER (WHERE m.type = 'INBOUND'), 0),
       COALESCE(SUM(m.quantity) FILTER (WHERE m.type = 'OUTBOUND'), 0),
       COALESCE(SUM(m.quantity) FILTER (WHERE m.type = 'ADJUSTMENT'), 0),
       s.quantity
FROM dw.stg_inventory s
LEFT JOIN dw.stg_inventory prev ON prev.product_id = s.product_id AND prev.base_date = s.base_date - 1
LEFT JOIN dw.stg_movement m     ON m.product_id = s.product_id    AND m.base_date = s.base_date
WHERE s.base_date = %(d)s
GROUP BY s.base_date, s.product_id, prev.quantity, s.quantity;

-- 정합성 검증: 이력으로 계산한 재고와 실제 재고가 다른 상품을 찾는다.
DELETE FROM dw.dq_stock_mismatch WHERE base_date = %(d)s;
INSERT INTO dw.dq_stock_mismatch
SELECT base_date, product_id, expected, closing_qty, closing_qty - expected
FROM (SELECT *, opening_qty + inbound_qty - outbound_qty + adjust_qty AS expected
      FROM dw.fact_inventory_daily WHERE base_date = %(d)s) f
WHERE closing_qty <> expected;

-- 재고 현황: 안전재고보다 적으면 부족, 3일 안에 떨어질 것 같으면 주의.
DELETE FROM dw.mart_stock_status WHERE base_date = %(d)s;
INSERT INTO dw.mart_stock_status
SELECT base_date, product_id, closing_qty, safety_stock, ROUND(avg_out, 1),
       ROUND(closing_qty / NULLIF(avg_out, 0), 1),
       CASE WHEN closing_qty < safety_stock THEN '부족'
            WHEN closing_qty < avg_out * 3  THEN '주의'
            ELSE '정상' END
FROM (
    SELECT f.base_date, f.product_id, f.closing_qty, p.safety_stock,
           AVG(f.outbound_qty) OVER (PARTITION BY f.product_id ORDER BY f.base_date
                                     ROWS BETWEEN 6 PRECEDING AND CURRENT ROW) AS avg_out
    FROM dw.fact_inventory_daily f JOIN dw.dim_product p USING (product_id)
    WHERE f.base_date BETWEEN %(d)s::date - 6 AND %(d)s::date
) t
WHERE base_date = %(d)s;
