package com.nbd.payments.merchant.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "merchant_api_keys")
public class MerchantApiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "merchant_id",
        referencedColumnName = "id",
        nullable = false
    )
    private Merchant merchant;

    @Column(
        name = "key_hash",
        nullable = false,
        unique = true,
        length = 64
    )
    private String keyHash;

    @Column(
        name = "key_prefix",
        length = 24
    )
    private String keyPrefix;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    private OffsetDateTime createdAt;

    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "last_used_at")
    private OffsetDateTime lastUsedAt;

    protected MerchantApiKey() {
        // Required by JPA
    }

    public MerchantApiKey(
            Merchant merchant,
            String keyHash,
            String keyPrefix
    ) {
        this.merchant = merchant;
        this.keyHash = keyHash;
        this.keyPrefix = keyPrefix;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }

    public Long getId() {
        return id;
    }

    public Merchant getMerchant() {
        return merchant;
    }

    public String getKeyHash() {
        return keyHash;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public OffsetDateTime getRevokedAt() {
        return revokedAt;
    }

    public OffsetDateTime getLastUsedAt() {
        return lastUsedAt;
    }

    public void setExpiresAt(OffsetDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public void revoke() {
        this.revokedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public void markUsed() {
        this.lastUsedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public boolean isExpired() {
        return expiresAt != null &&
                !expiresAt.isAfter(OffsetDateTime.now(ZoneOffset.UTC));
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isActive() {
        return !isExpired() && !isRevoked();
    }
}