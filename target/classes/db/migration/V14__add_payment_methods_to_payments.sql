ALTER TABLE payments
ADD COLUMN allowed_payment_methods VARCHAR(20) NOT NULL DEFAULT 'CARD',
ADD COLUMN payment_method VARCHAR(10);

ALTER TABLE payments
ADD CONSTRAINT chk_payments_allowed_methods
CHECK (
    allowed_payment_methods IN ('CARD', 'UPI', 'CARD,UPI')
);

ALTER TABLE payments
ADD CONSTRAINT chk_payments_selected_method
CHECK (
    payment_method IS NULL
    OR payment_method IN ('CARD', 'UPI')
);