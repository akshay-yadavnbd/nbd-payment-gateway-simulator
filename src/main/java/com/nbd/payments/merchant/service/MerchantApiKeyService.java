package com.nbd.payments.merchant.service;

import com.nbd.payments.merchant.entity.Merchant;
import com.nbd.payments.merchant.entity.MerchantApiKey;
import com.nbd.payments.merchant.repository.MerchantRepository;
import com.nbd.payments.merchant.repository.MerchantApiKeyRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;

@Service
public class MerchantApiKeyService {

    private static final String KEY_PREFIX = "nbd_test_";
    private static final int KEY_BYTES = 32;
    private static final int ROTATION_GRACE_HOURS = 24;

    private final MerchantRepository merchantRepository;
    private final MerchantApiKeyRepository apiKeyRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public MerchantApiKeyService(
            MerchantRepository merchantRepository,
            MerchantApiKeyRepository apiKeyRepository
    ) {
        this.merchantRepository = merchantRepository;
        this.apiKeyRepository = apiKeyRepository;
    }

    /**
     * Generates an additional API key without invalidating existing keys.
     * The plaintext key is returned only once.
     */

    @Transactional
    public String generateApiKey(String merchantId) {

        Merchant merchant = getLockedActiveMerchant(merchantId);

        return createApiKey(merchant);
    }

    /**
     * Creates a replacement key and gives existing active keys
     * a 24-hour overlap period.
     */
    @Transactional
    public String rotateApiKey(String merchantId) {

        Merchant merchant = getLockedActiveMerchant(merchantId);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime graceExpiry =
                now.plusHours(ROTATION_GRACE_HOURS);

        List<MerchantApiKey> existingKeys =
                apiKeyRepository.findAllByMerchant_IdAndRevokedAtIsNull(
                        merchant.getId()
                );

        for (MerchantApiKey existingKey : existingKeys) {

            if (existingKey.isActive()) {

                OffsetDateTime currentExpiry =
                        existingKey.getExpiresAt();

                if (currentExpiry == null ||
                        currentExpiry.isAfter(graceExpiry)) {
                    existingKey.setExpiresAt(graceExpiry);
                }
            }
        }

        apiKeyRepository.flush();

        return createApiKey(merchant);
    }

    /**
     *Returns metadata only. Never returns stored hashes or plaintext keys.
     */

    @Transactional(readOnly = true)
    public List<MerchantApiKey> getApiKeys(String merchantId) {

        Merchant merchant = getActiveMerchant(merchantId);

        return apiKeyRepository
                .findAllByMerchant_IdOrderByCreatedAtDesc(
                        merchant.getId()
                );
    }

    /**
     *Immediately revokes one key belonging to the authenticated merchant.
     */
    @Transactional
    public void revokeApiKey(String merchantId, Long keyId) {

        Merchant merchant = getLockedActiveMerchant(merchantId);

        MerchantApiKey apiKey = apiKeyRepository
                .findByIdAndMerchant_Id(keyId, merchant.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "API key not found"
                ));

        if (apiKey.isRevoked()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "API key is already revoked"
            );
        }

        apiKey.revoke();
    }

    /**
     *Authenticates a key and records its last-used timestamp.
     */
    @Transactional
    public Merchant authenticateApiKey(String apiKey) {

        if (apiKey == null ||
                !apiKey.matches("nbd_test_[0-9a-f]{64}")) {
            throw new BadCredentialsException("Invalid API key");
        }

        String keyHash = hashApiKey(apiKey);

        MerchantApiKey storedKey = apiKeyRepository
                .findByKeyHash(keyHash)
                .orElseThrow(() ->
                        new BadCredentialsException("Invalid API key")
                );

        if (!storedKey.isActive()) {
            throw new BadCredentialsException(
                    "API key is expired or revoked"
            );
        }

        Merchant merchant = storedKey.getMerchant();

        if (!"ACTIVE".equals(merchant.getStatus())) {
            throw new DisabledException(
                    "Merchant account is not active"
            );
        }

        storedKey.markUsed();

        return merchant;
    }

    private String createApiKey(Merchant merchant) {

        byte[] randomBytes = new byte[KEY_BYTES];
        secureRandom.nextBytes(randomBytes);

        String secret = HexFormat.of().formatHex(randomBytes);
        String apiKey = KEY_PREFIX + secret;

        String keyHash = hashApiKey(apiKey);
        String keyPrefix = KEY_PREFIX + secret.substring(0, 8);

        MerchantApiKey entity = new MerchantApiKey(
                merchant,
                keyHash,
                keyPrefix
        );

        apiKeyRepository.saveAndFlush(entity);

        return apiKey;
    }

    private Merchant getLockedActiveMerchant(String merchantId) {

        Merchant merchant = merchantRepository
                .findByMerchantIdForUpdate(merchantId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Merchant not found")
                );

        if (!"ACTIVE".equals(merchant.getStatus())) {
            throw new DisabledException("Merchant must be ACTIVE");
        }

        return merchant;
    }

    private Merchant getActiveMerchant(String merchantId) {

        Merchant merchant = merchantRepository
                .findByMerchantId(merchantId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Merchant not found")
                );

        if (!"ACTIVE".equals(merchant.getStatus())) {
            throw new DisabledException("Merchant must be ACTIVE");
        }

        return merchant;
    }

    public String hashApiKey(String apiKey) {

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    apiKey.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(
                    "SHA-256 algorithm unavailable",
                    ex
            );
        }
    }
}