-- 시험용: 물류관리 웹의 엔티티(Account, Location, Product, Inventory, InventoryLog)와 같은 구조
CREATE SEQUENCE hibernate_sequence;
CREATE SEQUENCE account_seq;
CREATE TABLE account (id bigint PRIMARY KEY, username varchar(255) NOT NULL UNIQUE, password varchar(255) NOT NULL,
  role varchar(255), status varchar(255), company_name varchar(255), deleted boolean, created_at timestamp);
CREATE TABLE location (id bigint PRIMARY KEY, account_id bigint REFERENCES account, code varchar(255) NOT NULL, name varchar(255),
  parent_id bigint REFERENCES location, type varchar(255), active boolean, UNIQUE (account_id, code));
CREATE TABLE product (id bigint PRIMARY KEY, sku varchar(255) NOT NULL, name varchar(255), category varchar(255), unit varchar(255),
  description varchar(1000), safety_stock integer, deleted boolean, account_id bigint REFERENCES account, UNIQUE (sku, account_id));
CREATE TABLE inventory (id bigint PRIMARY KEY, product_id bigint NOT NULL REFERENCES product, location_id bigint NOT NULL REFERENCES location,
  quantity integer, version bigint, UNIQUE (product_id, location_id));
CREATE TABLE inventory_log (id bigint PRIMARY KEY, product_id bigint REFERENCES product, location_id bigint REFERENCES location,
  type varchar(255), quantity integer, reference_type varchar(255), reference_id bigint, created_at timestamp);
-- 웹에서 쓰던 화주: 이력 없이 처음부터 재고 50개가 있다
INSERT INTO account VALUES (nextval('account_seq'), 'other', 'x', 'CLIENT', 'APPROVED', '다른 화주', false, now());
INSERT INTO location VALUES (nextval('hibernate_sequence'), 1, 'BN-1', '빈', NULL, 'BIN', true);
INSERT INTO product VALUES (nextval('hibernate_sequence'), 'WEB-1', '웹 상품', NULL, 'EA', NULL, 5, false, 1);
INSERT INTO inventory VALUES (nextval('hibernate_sequence'), 2, 1, 50, 0);
