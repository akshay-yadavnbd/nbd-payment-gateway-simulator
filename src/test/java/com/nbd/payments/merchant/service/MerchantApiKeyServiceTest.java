
package com.nbd.payments.merchant.service;

import com.nbd.payments.merchant.entity.Merchant;
import com.nbd.payments.merchant.entity.MerchantApiKey;
import com.nbd.payments.merchant.repository.MerchantRepository;
import com.nbd.payments.merchant.repository.MerchantApiKeyRepository;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.DisabledException;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MerchantApiKeyServiceTest {

    private MerchantRepository merchantRepository;
    private MerchantApiKeyRepository apiKeyRepository;
    private MerchantApiKeyService apiKeyService;

    @BeforeEach
    void setUp() {

        merchantRepository = mock(MerchantRepository.class);
        apiKeyRepository = mock(MerchantApiKeyRepository.class);

        apiKeyService = new MerchantApiKeyService(
                merchantRepository,
                apiKeyRepository
        );
    }

    @Test
    void shouldGenerateAndHashApiKey() {

        Merchant merchant = new Merchant(
                "MER-TEST001",
                "Demo Merchant",
                "demo@example.test"
        );

        merchant.setStatus("ACTIVE");

        when(merchantRepository.findByMerchantId("MER-TEST001"))
                .thenReturn(Optional.of(merchant));

        when(merchantRepository.findByMerchantIdForUpdate("MER-TEST001"))
                        .thenReturn(Optional.of(merchant));

        String apiKey = apiKeyService.generateApiKey("MER-TEST001");

        assertTrue(apiKey.startsWith("nbd_test_"));
        assertEquals(73, apiKey.length());

        verify(apiKeyRepository)
                .saveAndFlush(any(MerchantApiKey.class));

                ArgumentCaptor<MerchantApiKey> keyCaptor =
        ArgumentCaptor.forClass(MerchantApiKey.class);

        verify(apiKeyRepository).saveAndFlush(keyCaptor.capture());

        MerchantApiKey savedKey = keyCaptor.getValue();

        assertNotEquals(apiKey, savedKey.getKeyHash());
        assertEquals(64, savedKey.getKeyHash().length());
        assertTrue(savedKey.getKeyPrefix().startsWith("nbd_test_"));
    }

    

    @Test
    void shouldRejectInactiveMerchant() {

        Merchant merchant = new Merchant(
                "MER-TEST002",
                "Pending Merchant",
                "pending@example.test"
        );

        when(merchantRepository.findByMerchantIdForUpdate("MER-TEST002"))
                .thenReturn(Optional.of(merchant));

        assertThrows(
                DisabledException.class,
                () -> apiKeyService.generateApiKey("MER-TEST002")
        );

        verify(apiKeyRepository, never())
                .saveAndFlush(any(MerchantApiKey.class));
    }

    @Test
    void shouldGenerateConsistentHash() {

        String apiKey = "nbd_test_example";

        String hash1 = apiKeyService.hashApiKey(apiKey);
        String hash2 = apiKeyService.hashApiKey(apiKey);

        assertEquals(hash1, hash2);
        assertEquals(64, hash1.length());
    }

        @Test
        void shouldRejectRevokedApiKey() {

        String apiKey = "nbd_test_" + "a".repeat(64);
        String keyHash = apiKeyService.hashApiKey(apiKey);

        Merchant merchant = new Merchant(
                "MER-TEST003",
                "Revoked Key Merchant",
                "revoked@example.test"
        );

        merchant.setStatus("ACTIVE");

        MerchantApiKey revokedKey =
                new MerchantApiKey(merchant, keyHash, "nbd_test_aaaaaaaa");

        revokedKey.revoke();

        when(apiKeyRepository.findByKeyHash(keyHash))
                .thenReturn(Optional.of(revokedKey));

        assertThrows(
                BadCredentialsException.class,
                () -> apiKeyService.authenticateApiKey(apiKey)
        );
        }
}
