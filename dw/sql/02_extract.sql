-- 입출고 이력. 웹 서버 시계는 UTC라서 9시간을 더해 한국 날짜로 바꾼다. 가상 데이터는 처음부터 한국 시간이다.
INSERT INTO dw.stg_movement (log_id, base_date, product_id, type, quantity)
SELECT l.id, %(d)s, l.product_id, l.type, l.quantity
FROM inventory_log l JOIN dw.dim_product d ON d.product_id = l.product_id
WHERE (l.created_at + CASE WHEN l.reference_type = %(sim)s THEN interval '0 hours' ELSE interval '9 hours' END)::date = %(d)s
ON CONFLICT (log_id) DO NOTHING;

-- 그날 마감 재고. 배치는 다음 날 새벽에 돌기 때문에, 지금 재고에서 마감 이후의 입출고를 되돌려 계산한다.
INSERT INTO dw.stg_inventory (base_date, product_id, quantity)
SELECT %(d)s, p.id, COALESCE(i.qty, 0) - COALESCE(l.net, 0)
FROM product p
LEFT JOIN (SELECT product_id, SUM(quantity) AS qty FROM inventory GROUP BY product_id) i ON i.product_id = p.id
LEFT JOIN (
    SELECT product_id, SUM(CASE WHEN type = 'OUTBOUND' THEN -quantity ELSE quantity END) AS net
    FROM inventory_log
    WHERE (created_at + CASE WHEN reference_type = %(sim)s THEN interval '0 hours' ELSE interval '9 hours' END)::date > %(d)s
    GROUP BY product_id
) l ON l.product_id = p.id
WHERE p.deleted IS NOT TRUE
ON CONFLICT (base_date, product_id) DO UPDATE SET quantity = EXCLUDED.quantity;
