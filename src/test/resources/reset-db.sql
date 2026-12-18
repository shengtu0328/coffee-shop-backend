DELETE FROM idempotency_records;
DELETE FROM order_lines;
DELETE FROM orders;
ALTER SEQUENCE order_number_seq RESTART WITH 1001;

UPDATE menu_items SET available_stock = 10, price_minor = 450 WHERE id = 'cappuccino';
UPDATE menu_items SET available_stock = 8, price_minor = 350 WHERE id = 'croissant';
UPDATE menu_items SET available_stock = 12, price_minor = 250 WHERE id = 'cookie';
UPDATE combo_offers SET bundle_price_minor = 700, active = TRUE WHERE id = 'coffee-pastry';
