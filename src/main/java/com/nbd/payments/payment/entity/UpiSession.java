package com.nbd.payments.payment.entity;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "upi_sessions")
public class UpiSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false, unique = true, length = 40)
    private String sessionId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "payment_id",
        nullable = false,
        unique = true,
        foreignKey = @ForeignKey(name = "fk_upi_sessions_payment")
    )
    private Payment payment;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "simulated_outcome", nullable = false, length = 10)
    private String simulatedOutcome;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "qr_expires_at", nullable = false)
    private OffsetDateTime qrExpiresAt;

    @Column(name = "completes_at", nullable = false)
    private OffsetDateTime completesAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    protected UpiSession() {
    }

    public UpiSession(
        String sessionId,
        Payment payment,
        String tokenHash,
        String simulatedOutcome,
        String errorCode,
        OffsetDateTime createdAt,
        OffsetDateTime qrExpiresAt,
        OffsetDateTime completesAt
    ) {
        this.sessionId = sessionId;
        this.payment = payment;
        this.tokenHash = tokenHash;
        this.simulatedOutcome = simulatedOutcome;
        this.errorCode = errorCode;
        this.createdAt = createdAt;
        this.qrExpiresAt = qrExpiresAt;
        this.completesAt = completesAt;

        validateOutcome();
    }

    private void validateOutcome() {
        if ("SUCCESS".equals(simulatedOutcome)) {
            if (errorCode != null) {
                throw new IllegalArgumentException(
                    "Successful UPI sessions cannot have an error code"
                );
            }
            return;
        }

        if ("FAIL".equals(simulatedOutcome)) {
            if (errorCode == null || errorCode.isBlank()) {
                throw new IllegalArgumentException(
                    "Failed UPI sessions require an error code"
                );
            }
            return;
        }

        throw new IllegalArgumentException(
            "Supported UPI outcomes are SUCCESS and FAIL"
        );
    }

    public void complete() {
        if (!"PENDING".equals(this.status)) {
            throw new IllegalStateException(
                "Only pending UPI sessions can be completed"
            );
        }

        this.status = "SUCCESS".equals(this.simulatedOutcome)
            ? "SUCCESS"
            : "FAILED";

        this.completedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() {
        return id;
    }

    public String getSessionId() {
        return sessionId;
    }

    public Payment getPayment() {
        return payment;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public String getSimulatedOutcome() {
        return simulatedOutcome;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getQrExpiresAt() {
        return qrExpiresAt;
    }

    public OffsetDateTime getCompletesAt() {
        return completesAt;
    }

    public OffsetDateTime getCompletedAt() {
        return completedAt;
    }
}