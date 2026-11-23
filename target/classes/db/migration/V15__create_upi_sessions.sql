CREATE TABLE upi_sessions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    session_id VARCHAR(40) NOT NULL UNIQUE,

    payment_id BIGINT NOT NULL UNIQUE,

    token_hash VARCHAR(64) NOT NULL UNIQUE,

    simulated_outcome VARCHAR(10) NOT NULL,

    error_code VARCHAR(100),

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    qr_expires_at TIMESTAMPTZ NOT NULL,

    completes_at TIMESTAMPTZ NOT NULL,

    completed_at TIMESTAMPTZ,

    CONSTRAINT fk_upi_sessions_payment
        FOREIGN KEY (payment_id)
        REFERENCES payments(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_upi_simulated_outcome
        CHECK (simulated_outcome IN ('SUCCESS', 'FAIL')),

    CONSTRAINT chk_upi_session_status
        CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED')),

    CONSTRAINT chk_upi_session_outcome_error
        CHECK (
            (simulated_outcome = 'SUCCESS' AND error_code IS NULL)
            OR
            (simulated_outcome = 'FAIL' AND error_code IS NOT NULL)
        ),

    CONSTRAINT chk_upi_session_completion
        CHECK (
            (status = 'PENDING' AND completed_at IS NULL)
            OR
            (status IN ('SUCCESS', 'FAILED') AND completed_at IS NOT NULL)
        ),

    CONSTRAINT chk_upi_session_timing
        CHECK (
            qr_expires_at > created_at
            AND completes_at > qr_expires_at
        )
);

CREATE INDEX idx_upi_sessions_due
    ON upi_sessions (completes_at)
    WHERE status = 'PENDING';