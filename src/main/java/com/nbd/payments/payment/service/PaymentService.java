package com.nbd.payments.payment.service;

import com.nbd.payments.merchant.entity.Merchant;
import com.nbd.payments.payment.dto.CardPaymentRequest;
import com.nbd.payments.payment.dto.PaymentResponse;
import com.nbd.payments.payment.dto.UpiSessionStatusResponse;
import com.nbd.payments.payment.entity.Payment;
import com.nbd.payments.payment.repository.PaymentRepository;
import com.nbd.payments.payment.repository.PaymentAttemptRepository;
import com.nbd.payments.payment.entity.PaymentAttempt;
import com.nbd.payments.payment.dto.CardPaymentResponse;
import com.nbd.payments.payment.dto.MerchantPaymentStatusResponse;
import com.nbd.payments.payment.entity.UpiSession;
import com.nbd.payments.payment.repository.UpiSessionRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;

import java.net.URI;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Objects;
import java.util.Set;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final PaymentScenarioSimulator simulator;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final TransactionTemplate transactionTemplate;
    private final UpiSessionRepository upiSessionRepository;
    private final UpiScenarioSimulator upiScenarioSimulator;
    
        public PaymentService(
                PaymentRepository paymentRepository,
                PaymentScenarioSimulator simulator,
                PaymentAttemptRepository paymentAttemptRepository,
                TransactionTemplate transactionTemplate,
                UpiSessionRepository upiSessionRepository,
                UpiScenarioSimulator upiScenarioSimulator
        ) {
                this.paymentRepository = paymentRepository;
                this.simulator = simulator;
                this.paymentAttemptRepository = paymentAttemptRepository;
                this.transactionTemplate = transactionTemplate;
                this.upiSessionRepository = upiSessionRepository;
                this.upiScenarioSimulator = upiScenarioSimulator;

                this.transactionTemplate.setPropagationBehavior(
                        org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW
                );
        }

        private String generateAttemptId(){
                return "ATT-" +
                        UUID.randomUUID()
                                .toString()
                                .replace("-", "")
                                .toUpperCase();
        }

        //@Transactional
        public PaymentResponse createPayment(
                Merchant merchant,
                Long amountPaise,
                String idempotencyKey,
                String returnUrl,
                List<String> paymentMethods
        ) {

                if (merchant == null || !"ACTIVE".equals(merchant.getStatus())) {
                throw new IllegalArgumentException(
                        "Merchant is not active"
                );
                }
                validatePaymentMethods(paymentMethods);
                String effectiveReturnUrl = resolveReturnUrl(merchant, returnUrl);

                if (amountPaise == null || amountPaise < 100L) {
                        throw new IllegalArgumentException(
                                "Enter a valid payment amount, minimum amount is ₹1.00"
                        );
                }

                if (idempotencyKey == null ||
                        idempotencyKey.isBlank() ||
                        idempotencyKey.length()>100
                ) {
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Valid Idempotency-key header is required"
                        );
                }

                var existingPayment = paymentRepository
                                .findByMerchant_IdAndIdempotencyKey(
                                        merchant.getId(), 
                                        idempotencyKey
                                );
                if (existingPayment.isPresent()) {
                Payment payment = existingPayment.get();

                if (!payment.getAmountPaise().equals(amountPaise) ||
                        !"INR".equals(payment.getCurrency())) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Idempotency key already used with different payment details"
                        );
                }

                if (!Objects.equals(payment.getReturnUrl(), effectiveReturnUrl)) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Idempotency key was already used with a different return URL"
                        );
                }

                if (!payment.getAllowedPaymentMethods().equals(
                        normalizePaymentMethods(paymentMethods)
                )) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Idempotency key was already used with different payment method"
                        );
                        
                }

                return PaymentResponse.from(payment);
                }

                //generating unique payment ID
                String paymentId = "PAY-" +
                        UUID.randomUUID()
                                .toString()
                                .replace("-", "")
                                .toUpperCase();

                //generating secure checkout token 
                byte[] randomBytes = new byte[32];
                secureRandom.nextBytes(randomBytes);

                String checkoutToken = HexFormat.of()
                        .formatHex(randomBytes);

                try{
                        return transactionTemplate.execute(status -> {
                                ////payment creation
                                Payment payment = new Payment(
                                paymentId,
                                merchant,
                                checkoutToken,
                                amountPaise
                        );

                        payment.setIdempotencyKey(idempotencyKey);
                        payment.setReturnUrl(effectiveReturnUrl); 
                        payment.setAllowedPaymentMethods(
                                normalizePaymentMethods(paymentMethods)
                        );    
                              
                        Payment savedPayment = 
                                        paymentRepository.saveAndFlush(payment);
                        return PaymentResponse.from(savedPayment);
                        });

                }catch (DataIntegrityViolationException exception){
                        return findExistingPayment(
                                                merchant.getId(), 
                                                idempotencyKey, 
                                                amountPaise,
                                                effectiveReturnUrl,
                                                paymentMethods
                                        );
                }

        }

        private void validatePaymentMethods(List<String> paymentMethods) {

                Set<String> allowedMethods = Set.of("CARD", "UPI");

                if (paymentMethods == null || paymentMethods.isEmpty()) {
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "At least one payment method is required"
                        );
                }

                if (paymentMethods.stream().anyMatch(
                        method -> method == null || !allowedMethods.contains(method)
                )) {
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Supported payment methods are CARD and UPI"
                        );
                }

                if (paymentMethods.size() != paymentMethods.stream().distinct().count()) {
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Duplicate payment methods are not allowed"
                        );
                }
        }

        private List<String> normalizePaymentMethods(List<String> paymentMethods) {

        boolean cardEnabled = paymentMethods.contains("CARD");
        boolean upiEnabled = paymentMethods.contains("UPI");

        if (cardEnabled && upiEnabled) {
                return List.of("CARD", "UPI");
        }

        if (upiEnabled) {
                return List.of("UPI");
        }

        return List.of("CARD");
        }

        //Updated this method from PaymentResponse to CardPaymentResponse

        @Transactional
        public CardPaymentResponse processCardPayment(
                String checkoutToken,
                CardPaymentRequest request
        ) {

        Payment payment = paymentRepository
                .findWithLockByCheckoutToken(checkoutToken)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Checkout not found"
                        )
                );

        if ("EXPIRED".equals(payment.getStatus())) {
                throw new ResponseStatusException(
                        HttpStatus.GONE,
                        "Checkout expired"
                );
        }        

        if (!"PENDING".equals(payment.getStatus())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Payment is no longer available"
                );
        }

        if (payment.getCreatedAt().isBefore(
                OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(15)
        )) {
                throw new ResponseStatusException(
                        HttpStatus.GONE,
                        "Checkout expired"
                );
        }

        if (!"ACTIVE".equals(payment.getMerchant().getStatus())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Merchant is not active"
                );
        }

        if (!payment.getAllowedPaymentMethods().contains("CARD")) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Card payments are not enabled for this payment"
                );
        }

        if (payment.getPaymentMethod() != null
                && !"CARD".equals(payment.getPaymentMethod())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A different payment method has already been selected"
                );
        }

        long existingAttempts =
                paymentAttemptRepository.countByPayment(payment);

        if (existingAttempts >= 5) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Maximum payment attempts reached"
                );
        }

        payment.setPaymentMethod("CARD");

        short attemptNumber = (short) (existingAttempts + 1);

        String result = simulator.evaluate(
                request.cardNumber(),
                request.expiry(),
                request.cvv()
        );

        String attemptStatus =
                "SUCCESS".equals(result)
                        ? "SUCCESS"
                        : "AUTHENTICATION_FAILED".equals(result)
                                ? "AUTHENTICATION_FAILED"
                                : "FAILED";

        String errorCode =
                "SUCCESS".equals(result) ? null : result;

        PaymentAttempt attempt = new PaymentAttempt(
                generateAttemptId(),
                payment,
                attemptNumber,
                payment.getAmountPaise(),
                attemptStatus,
                errorCode
        );

        paymentAttemptRepository.save(attempt);

        if ("SUCCESS".equals(result)) {

                payment.markSuccess();

        } else if (attemptNumber == 5) {

                payment.markFailed(result);

        } else {

                payment.recordFailedAttempt(result);
        }

        paymentRepository.saveAndFlush(payment);

        paymentAttemptRepository.flush();

        String message = simulator.messageFor(result);

        if (!"SUCCESS".equals(result) && attemptNumber == 5) {
                message += ". Maximum attempts reached. Please request a new payment link.";
        }

        return new CardPaymentResponse(
                        payment.getPaymentId(),
                        attempt.getAttemptId(),
                        payment.getStatus(),
                        attempt.getStatus(),
                        errorCode,
                        message,
                        attemptNumber,
                        5 - attemptNumber
                );
        }

        @Transactional (readOnly = true)
        public List<PaymentResponse> getMerchantTransactions(
                Merchant merchant
        ){
                return paymentRepository
                        .findByMerchant_IdOrderByCreatedAtDesc(merchant.getId())
                        .stream()
                        .map(PaymentResponse::from)
                        .toList();
        }

        @Transactional (readOnly = true)
        public Long getMerchantBalance(Merchant merchant){
                return  paymentRepository.calculateMerchantBalance(
                merchant.getId()
                );
        }
        
        @Transactional
        public PaymentResponse refundPayment(
                Merchant merchant,
                String paymentId
        ) {

                Payment payment = paymentRepository
                        .findForRefund(paymentId, merchant.getId())
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Payment not found"
                                )
                        );

                if (!"SUCCESS".equals(payment.getStatus())) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Only successful payments can be refunded"
                        );
                }

                payment.markRefunded();

                return PaymentResponse.from(
                        paymentRepository.saveAndFlush(payment)
                );
        }
        
        @Transactional(readOnly = true)
        public List<PaymentResponse> getAllTransactions() {
                return paymentRepository
                        .findAllByOrderByCreatedAtDesc()
                        .stream()
                        .map(PaymentResponse::from)
                        .toList();
        }

        // Merchant name and payment amount on checkout page          
        @Transactional(readOnly = true)
        public Map<String, Object> getCheckoutDetails(String checkoutToken) {

                Payment payment = paymentRepository
                                .findByCheckoutToken(checkoutToken)
                                .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Checkout not found"
                                )
                        );

                if ("EXPIRED".equals(payment.getStatus())) {
                        throw new ResponseStatusException(
                                HttpStatus.GONE,
                                "Checkout expired"
                        );
                }
                        
                if (!"PENDING".equals(payment.getStatus())) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Checkout is no longer available"
                        );
                }

                if (payment.getCreatedAt().isBefore(
                        OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(15)
                )) {
                        throw new ResponseStatusException(
                                HttpStatus.GONE,
                                "Checkout expired"
                        );
                }

                if (!"ACTIVE".equals(payment.getMerchant().getStatus())) {
                        throw new ResponseStatusException(
                                HttpStatus.FORBIDDEN,
                                "Merchant is not active"
                        );
                }

                long attemptsUsed =
                        paymentAttemptRepository.countByPayment(payment);
                        
                Map<String, Object> checkoutDetails = new HashMap<>();

                checkoutDetails.put("merchantName", payment.getMerchant().getBusinessName());
                checkoutDetails.put("amountPaise", payment.getAmountPaise());
                checkoutDetails.put("currency", payment.getCurrency());
                checkoutDetails.put("paymentMethods", payment.getAllowedPaymentMethods());
                checkoutDetails.put("paymentId", payment.getPaymentId());
                checkoutDetails.put("attemptsUsed", attemptsUsed);
                checkoutDetails.put("attemptsRemaining", Math.max(0, 5 - attemptsUsed));

                if (payment.getReturnUrl() != null && !payment.getReturnUrl().isBlank()) {
                checkoutDetails.put("returnUrl", payment.getReturnUrl());
                }

                return checkoutDetails;
        }

        private  PaymentResponse findExistingPayment(
                Long merchantId,
                String idempotencyKey,
                Long amountPaise,
                String effectiveReturnUrl,
                List<String> paymentMethods
        ){
                Payment payment = paymentRepository
                        .findByMerchant_IdAndIdempotencyKey(
                                merchantId,
                                idempotencyKey
                        )
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Payment creation conflict. Retry using the same Idempotency-key"
                                )        
                );

                if (!payment.getAmountPaise().equals(amountPaise) ||
                        !"INR".equals(payment.getCurrency())) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Idempotency key already used with different payment details"
                        );
                }
                if (!Objects.equals(payment.getReturnUrl(), effectiveReturnUrl)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Idempotency key was already used with a different return URL"
                );
                }

                if (!payment.getAllowedPaymentMethods().equals(
                        normalizePaymentMethods(paymentMethods))) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Idempotency key was already used with different payment methods"
                );
                }

                return PaymentResponse.from(payment);
        }
        @Transactional(readOnly = true)
        public MerchantPaymentStatusResponse getMerchantPaymentStatus(
                Merchant merchant,
                String paymentId
        ) {
        Payment payment = paymentRepository
                .findByPaymentIdAndMerchant_Id(paymentId, merchant.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found"
                ));

        return MerchantPaymentStatusResponse.from(payment);
        }

        private String resolveReturnUrl(Merchant merchant, String requestedReturnUrl) {
        String registeredReturnUrl = merchant.getReturnUrl();

        // Preserve compatibility for existing integrations that do not use return URLs.
        if (requestedReturnUrl == null || requestedReturnUrl.isBlank()) {
                return registeredReturnUrl;
        }

        String requested = requestedReturnUrl.trim();

        if (registeredReturnUrl == null || registeredReturnUrl.isBlank()
                || !requested.equals(registeredReturnUrl.trim())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Return URL is not registered for this merchant"
                );
        }

        try {
                URI uri = URI.create(requested);

                boolean secureHttps =
                        "https".equalsIgnoreCase(uri.getScheme());

                boolean localHttp =
                        "http".equalsIgnoreCase(uri.getScheme())
                        && (
                                "localhost".equalsIgnoreCase(uri.getHost())
                                || "127.0.0.1".equals(uri.getHost())
                        );

                if ((!secureHttps && !localHttp)
                        || uri.getHost() == null
                        || uri.getUserInfo() != null
                        || uri.getFragment() != null) {
                throw new IllegalArgumentException("Invalid return URL");
                }
        } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid return URL"
                );
        }

        return requested;
        }

        //UPI payment method 

        @Transactional
        public Map<String, Object> createUpiSession(
                String checkoutToken,
                String selectedOutcome
        ) {

        Payment payment = paymentRepository
                .findWithLockByCheckoutToken(checkoutToken)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Checkout not found"
                ));

        if (!"PENDING".equals(payment.getStatus())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Payment is no longer available"
                );
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if ("EXPIRED".equals(payment.getStatus())) {
                throw new ResponseStatusException(
                        HttpStatus.GONE,
                        "Checkout expired"
                );
        }

        if (payment.getCreatedAt().isBefore(now.minusMinutes(15))) {
                throw new ResponseStatusException(
                        HttpStatus.GONE,
                        "Checkout expired"
                );
        }

        if (!"ACTIVE".equals(payment.getMerchant().getStatus())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Merchant is not active"
                );
        }

        if (!payment.getAllowedPaymentMethods().contains("UPI")) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "UPI payments are not enabled for this payment"
                );
        }

        if (payment.getPaymentMethod() != null) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A payment method has already been selected"
                );
        }

        if (upiSessionRepository.findByPayment_Id(payment.getId()).isPresent()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "UPI session has already been created for this payment"
                );
        }

        if (!upiScenarioSimulator.isSupported(selectedOutcome)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unsupported UPI payment outcome"
                );
        }

        String simulatedOutcome =
                upiScenarioSimulator.simulatedOutcomeFor(selectedOutcome);

        String errorCode =
                upiScenarioSimulator.errorCodeFor(selectedOutcome);

        String sessionId = "UPI-" +
                UUID.randomUUID()
                        .toString()
                        .replace("-", "")
                        .toUpperCase();

        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);

        String rawToken = HexFormat.of().formatHex(tokenBytes);

        String tokenHash;

        try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");

                tokenHash = HexFormat.of().formatHex(
                        digest.digest(rawToken.getBytes(StandardCharsets.UTF_8))
                );

        } catch (NoSuchAlgorithmException exception) {
                throw new IllegalStateException(
                        "SHA-256 algorithm is unavailable",
                        exception
                );
        }

        OffsetDateTime qrExpiresAt = now.plusSeconds(10);
        OffsetDateTime completesAt = now.plusSeconds(15);

        UpiSession upiSession = new UpiSession(
                sessionId,
                payment,
                tokenHash,
                simulatedOutcome,
                errorCode,
                now,
                qrExpiresAt,
                completesAt
        );

        payment.setPaymentMethod("UPI");

        paymentRepository.saveAndFlush(payment);

        UpiSession savedSession =
                upiSessionRepository.saveAndFlush(upiSession);

        Map<String, Object> response = new HashMap<>();

        response.put("sessionId", savedSession.getSessionId());
        response.put("qrToken", rawToken);
        response.put("amountPaise", payment.getAmountPaise());
        response.put("currency", payment.getCurrency());
        response.put("status", savedSession.getStatus());
        response.put("qrExpiresAt", savedSession.getQrExpiresAt());
        response.put("completesAt", savedSession.getCompletesAt());

        return response;
        }

        @Transactional(readOnly = true)
        public UpiSessionStatusResponse getUpiSessionStatus(String sessionId) {

        UpiSession session = upiSessionRepository
                .findBySessionId(sessionId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "UPI session not found"
                ));

        return new UpiSessionStatusResponse(
                session.getSessionId(),
                session.getStatus(),
                "FAILED".equals(session.getStatus())
                        ? session.getErrorCode()
                        : null,
                session.getCompletedAt()
        );
        }

}
