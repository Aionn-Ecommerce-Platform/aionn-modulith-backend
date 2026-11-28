-- Multi-merchant checkout stores the group id in orders.parent_order_id. The
-- group itself is a virtual aggregate (there is no parent order row), so the
-- 1:1 self-reference constraint from the original schema must be removed.
ALTER TABLE orders DROP CONSTRAINT IF EXISTS fk_orders_parent;
