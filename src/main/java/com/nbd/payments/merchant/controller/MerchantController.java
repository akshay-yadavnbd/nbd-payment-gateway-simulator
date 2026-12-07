package com.nbd.payments.merchant.controller;

import com.nbd.payments.merchant.dto.MerchantLoginRequest;
import com.nbd.payments.merchant.dto.MerchantLoginResponse;
import com.nbd.payments.merchant.dto.MerchantRegistrationRequest;
import com.nbd.payments.merchant.dto.MerchantRegistrationResponse;
import com.nbd.payments.merchant.entity.Merchant;
import com.nbd.payments.merchant.entity.MerchantApiKey;
import com.nbd.payments.merchant.service.MerchantApiKeyService;
import com.nbd.payments.merchant.service.MerchantService;
import com.nbd.payments.payment.dto.PaymentResponse;
import com.nbd.payments.payment.service.PaymentService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;

@RestController 
@RequestMapping("/api/v1/merchants")
public class MerchantController {

        private final MerchantService merchantService;
        private final MerchantApiKeyService merchantApiKeyService;
        private final PaymentService paymentService;

        @Value("${app.security.cookie-secure:false}")
        private boolean secureCookie;

        public MerchantController(
                MerchantService merchantService,
                MerchantApiKeyService merchantApiKeyService,
                PaymentService paymentService
        ){
                this.merchantService = merchantService;
                this.merchantApiKeyService = merchantApiKeyService;
                this.paymentService = paymentService;
        }

        @PostMapping 
        public ResponseEntity<MerchantRegistrationResponse> registerMerchant(
                @Valid  @RequestBody  MerchantRegistrationRequest request,
                @CookieValue(
                        name = "NBD_REGISTRATION_AUTH",
                        required = false
                ) String authorizationToken,
                HttpServletResponse response
        ){
                Merchant merchant = merchantService.registerMerchant(
                        request.businessName(),
                        request.email(),
                        request.password(),
                        authorizationToken
                );

                ResponseCookie cookie = ResponseCookie
                        .from("NBD_REGISTRATION_AUTH", "")
                        .httpOnly(true)
                        .secure(secureCookie)
                        .path("/")
                        .sameSite("Lax")
                        .maxAge(Duration.ZERO)
                        .build();
                
                response.addHeader(
                        org.springframework.http.HttpHeaders.SET_COOKIE, 
                        cookie.toString()
                );

                MerchantRegistrationResponse registrationResponse = 
                new MerchantRegistrationResponse(
                        merchant.getMerchantId(),
                        merchant.getBusinessName(),
                        merchant.getEmail(),
                        merchant.getStatus(),
                        merchant.getCreatedAt()
                );

                return ResponseEntity
                        .status(HttpStatus.CREATED)
                        .body(registrationResponse);
        }
                
        @PostMapping("/login")
        public ResponseEntity<MerchantLoginResponse> loginMerchant(
                @Valid @RequestBody MerchantLoginRequest request,
                HttpServletRequest httpRequest,
                jakarta.servlet.http.HttpServletResponse httpResponse
        ) {

                Merchant merchant = merchantService.loginMerchant(
                        request.email(),
                        request.password()
                );

                if (httpRequest.getSession(false) != null) {
                httpRequest.changeSessionId();
                } else {
                httpRequest.getSession(true);
                }

                var authentication =
                        new UsernamePasswordAuthenticationToken(
                                merchant.getMerchantId(),
                                null,
                                java.util.List.of(
                                new org.springframework.security.core.authority
                                        .SimpleGrantedAuthority("ROLE_MERCHANT")
                                )
                        );

                SecurityContext context =
                        SecurityContextHolder.createEmptyContext();

                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);

                new HttpSessionSecurityContextRepository()
                        .saveContext(
                        context,
                        httpRequest,
                        httpResponse
                        );

                return ResponseEntity.ok(
                        new MerchantLoginResponse(
                                merchant.getMerchantId(),
                                merchant.getBusinessName(),
                                merchant.getStatus(),
                                "Login successful"
                        )
                );
        }
                
        @PostMapping("/api-key")
        public ResponseEntity<?> generateApiKey(
                Authentication authentication
        ) {
                if (!isMerchant(authentication)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
                }

                String apiKey = merchantApiKeyService.generateApiKey(
                        authentication.getName()
                );

                return ResponseEntity.status(HttpStatus.CREATED).body(
                        Map.of(
                                "apiKey", apiKey,
                                "message", "Store this key securely. It will not be shown again."
                        )
                );
        }

        // List API key metadata. Never expose key hashes.
        @GetMapping("/api-keys")
        public ResponseEntity<?> getApiKeys(
                Authentication authentication
        ) {
                if (!isMerchant(authentication)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
                }

                List<ApiKeyResponse> keys = merchantApiKeyService
                        .getApiKeys(authentication.getName())
                        .stream()
                        .map(this::toApiKeyResponse)
                        .toList();

                return ResponseEntity.ok(keys);
        }

        // Rotate keys. The service applies the 24-hour grace period.
        @PostMapping("/api-key/rotate")
        public ResponseEntity<?> rotateApiKey(
                Authentication authentication
        ) {
                if (!isMerchant(authentication)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
                }

                String apiKey = merchantApiKeyService.rotateApiKey(
                        authentication.getName()
                );

                return ResponseEntity.status(HttpStatus.CREATED).body(
                        Map.of(
                                "apiKey", apiKey,
                                "message", "API key rotated. Previous active keys have a 24-hour grace period."
                        )
                );
        }

        // Revoke one key belonging to the authenticated merchant.
        @DeleteMapping("/api-keys/{keyId}")
        public ResponseEntity<?> revokeApiKey(
                @PathVariable Long keyId,
                Authentication authentication
        ) {
                if (!isMerchant(authentication)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
                }

                merchantApiKeyService.revokeApiKey(
                        authentication.getName(),
                        keyId
                );

                return ResponseEntity.noContent().build();
        }

        private boolean isMerchant(Authentication authentication) {
                return authentication != null
                        && authentication.isAuthenticated()
                        && authentication.getAuthorities().stream()
                                .anyMatch(authority ->
                                        "ROLE_MERCHANT".equals(authority.getAuthority())
                                );
        }

        private ApiKeyResponse toApiKeyResponse(MerchantApiKey key) {
                return new ApiKeyResponse(
                        key.getId(),
                        key.getKeyPrefix(),
                        key.getCreatedAt(),
                        key.getExpiresAt(),
                        key.getRevokedAt(),
                        key.getLastUsedAt(),
                        key.isActive()
                );
        }

        // Safe response DTO: deliberately excludes keyHash.
        public record ApiKeyResponse(
                Long id,
                String keyPrefix,
                OffsetDateTime createdAt,
                OffsetDateTime expiresAt,
                OffsetDateTime revokedAt,
                OffsetDateTime lastUsedAt,
                boolean active
        ) {}
        
        @GetMapping("/csrf")
        public ResponseEntity<Map<String, String>> csrf(
                org.springframework.security.web.csrf.CsrfToken csrfToken
        ) {
                return ResponseEntity.ok(
                        Map.of(
                                "headerName", csrfToken.getHeaderName(),
                                "token", csrfToken.getToken()
                        )
                );
        }
                
        @GetMapping("/transactions")
        public ResponseEntity<List<PaymentResponse>> transactions(
                Authentication authentication
        ) {

                Merchant merchant = merchantService.getActiveMerchant(
                        authentication.getName()
                );

                return ResponseEntity.ok(
                        paymentService.getMerchantTransactions(merchant)
                );
        }
                
        @GetMapping("/balance")
        public ResponseEntity<Map<String, Object>> balance(
                Authentication authentication
        ) {

                Merchant merchant = merchantService.getActiveMerchant(
                        authentication.getName()
                );

                Long balancePaise =
                        paymentService.getMerchantBalance(merchant);

                return ResponseEntity.ok(
                        Map.of(
                                "merchantId", merchant.getMerchantId(),
                                "currency", "INR",
                                "balancePaise", balancePaise
                        )
                );
        }
                
        @PostMapping("/refunds/{paymentId}")
        public ResponseEntity<PaymentResponse> refund(
                @PathVariable String paymentId,
                Authentication authentication
        ) {

                Merchant merchant = merchantService.getActiveMerchant(
                        authentication.getName()
                );

                return ResponseEntity.ok(
                        paymentService.refundPayment(
                                merchant,
                                paymentId
                        )
                );
        }
}
