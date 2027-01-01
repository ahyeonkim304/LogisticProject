-- 운영 DB → 스테이징. 지정한 화주(owner) 상품만, 고객 이름 같은 개인정보는 가져오지 않는다.
INSERT INTO dw.dim_product (product_id, sku, name, category, safety_stock)
SELECT p.id, p.sku, p.name, p.category, COALESCE(p.safety_stock, 0)
FROM product p JOIN account a ON a.id = p.account_id
WHERE a.username = %(owner)s
ON CONFLICT (product_id) DO UPDATE
SET sku = EXCLUDED.sku, name = EXCLUDED.name,
    category = EXCLUDED.category, safety_stock = EXCLUDED.safety_stock;

INSERT INTO dw.stg_inventory (base_date, product_id, quantity)
SELECT %(d)s, d.product_id, COALESCE(SUM(i.quantity), 0)
FROM dw.dim_product d LEFT JOIN inventory i ON i.product_id = d.product_id
GROUP BY d.product_id
ON CONFLICT (base_date, product_id) DO UPDATE SET quantity = EXCLUDED.quantity;

INSERT INTO dw.stg_movement (log_id, base_date, product_id, type, quantity)
SELECT l.id, %(d)s, l.product_id, l.type, l.quantity
FROM inventory_log l JOIN dw.dim_product d ON d.product_id = l.product_id
WHERE l.created_at >= %(d)s::date AND l.created_at < %(d)s::date + 1
ON CONFLICT (log_id) DO NOTHING;
