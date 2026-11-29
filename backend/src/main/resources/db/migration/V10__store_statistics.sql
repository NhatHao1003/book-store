-- Run after V8/V9 on the selected database; does not reset business data.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS completed_at DATETIME(6) NULL;

-- Only use recorded delivery evidence. A creation date is not a completion date.
UPDATE orders o
SET completed_at = (SELECT MIN(h.changed_at) FROM order_status_history h
                    WHERE h.order_id=o.id AND h.status='DELIVERED')
WHERE o.status='DELIVERED' AND o.completed_at IS NULL;

UPDATE orders
SET paid_at=completed_at
WHERE payment_method='COD' AND payment_status='PAID' AND status='DELIVERED'
  AND paid_at IS NULL AND completed_at IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_orders_statistics_completed ON orders(status,payment_status,completed_at);
CREATE INDEX IF NOT EXISTS idx_orders_statistics_paid ON orders(payment_status,paid_at);
