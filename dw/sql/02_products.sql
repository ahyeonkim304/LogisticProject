-- 운영 DB → 스테이징. 웹에 등록된 모든 화주의 상품을 가져온다. 고객 이름 같은 개인정보는 가져오지 않는다.
INSERT INTO dw.dim_product (product_id, sku, name, category, safety_stock, account_id, owner_code, owner_name)
SELECT p.id, p.sku, p.name, p.category, COALESCE(p.safety_stock, 0),
       a.id, a.username, COALESCE(NULLIF(a.company_name, ''), a.username)
FROM product p LEFT JOIN account a ON a.id = p.account_id
WHERE p.deleted IS NOT TRUE
ON CONFLICT (product_id) DO UPDATE
SET sku = EXCLUDED.sku, name = EXCLUDED.name, category = EXCLUDED.category, safety_stock = EXCLUDED.safety_stock,
    account_id = EXCLUDED.account_id, owner_code = EXCLUDED.owner_code, owner_name = EXCLUDED.owner_name;
