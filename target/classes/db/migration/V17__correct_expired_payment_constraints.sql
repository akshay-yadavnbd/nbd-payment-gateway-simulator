-- Allow EXPIRED as a valid payment status
ALTER TABLE payments
DROP CONSTRAINT chk_payment_status;

ALTER TABLE payments
ADD CONSTRAINT chk_payment_status
CHECK (
    status IN (
        'PENDING',
        'SUCCESS',
        'FAILED',
        'REFUNDED',
        'EXPIRED'
    )
);

-- Preserve settlement rules and allow EXPIRED payments
ALTER TABLE payments
DROP CONSTRAINT chk_payment_settlement_consistency;

ALTER TABLE payments
ADD CONSTRAINT chk_payment_settlement_consistency
CHECK (
    (
        status = 'SUCCESS'
        AND settled_amount_paise = amount_paise
        AND error_code IS NULL
    )
    OR
    (
        status IN ('PENDING', 'FAILED', 'REFUNDED', 'EXPIRED')
        AND settled_amount_paise = 0
    )
);