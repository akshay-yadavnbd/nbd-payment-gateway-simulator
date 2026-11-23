package com.nbd.payments.payment.service;

import com.nbd.payments.payment.entity.Payment;
import com.nbd.payments.payment.entity.PaymentAttempt;
import com.nbd.payments.payment.entity.UpiSession;
import com.nbd.payments.payment.repository.PaymentAttemptRepository;
import com.nbd.payments.payment.repository.PaymentRepository;
import com.nbd.payments.payment.repository.UpiSessionRepository;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Component
public class UpiSessionProcessor {

    private static final int BATCH_SIZE = 50;

    private final UpiSessionRepository upiSessionRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;

    public UpiSessionProcessor(
            UpiSessionRepository upiSessionRepository,
            PaymentRepository paymentRepository,
            PaymentAttemptRepository paymentAttemptRepository
    ) {
        this.upiSessionRepository = upiSessionRepository;
        this.paymentRepository = paymentRepository;
        this.paymentAttemptRepository = paymentAttemptRepository;
    }

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void processDueSessions() {

        List<UpiSession> dueSessions =
                upiSessionRepository.findDueSessionsForUpdate(BATCH_SIZE);

        for (UpiSession session : dueSessions) {

            Payment payment = paymentRepository
                    .findWithLockByCheckoutToken(
                            session.getPayment().getCheckoutToken()
                    )
                    .orElseThrow(() -> new IllegalStateException(
                            "Payment not found for UPI session: "
                                    + session.getSessionId()
                    ));

            if (!"PENDING".equals(session.getStatus())) {
                continue;
            }

            if (!"PENDING".equals(payment.getStatus())
                    || !"UPI".equals(payment.getPaymentMethod())) {
                throw new IllegalStateException(
                        "Payment is not eligible for UPI finalization: "
                                + payment.getPaymentId()
                );
            }

            long existingAttempts =
                    paymentAttemptRepository.countByPayment(payment);

            if (existingAttempts != 0) {
                throw new IllegalStateException(
                        "An attempt already exists for UPI payment: "
                                + payment.getPaymentId()
                );
            }

            boolean successful =
                    "SUCCESS".equals(session.getSimulatedOutcome());

            String finalStatus = successful ? "SUCCESS" : "FAILED";
            String errorCode = successful ? null : session.getErrorCode();

            PaymentAttempt attempt = new PaymentAttempt(
                    generateAttemptId(),
                    payment,
                    (short) 1,
                    payment.getAmountPaise(),
                    finalStatus,
                    errorCode
            );

            paymentAttemptRepository.save(attempt);

            if (successful) {
                payment.markSuccess();
            } else {
                payment.markFailed(errorCode);
            }

            session.complete();

            paymentRepository.save(payment);
            upiSessionRepository.save(session);
        }
    }

    private String generateAttemptId() {
        return "ATT-" +
                UUID.randomUUID()
                        .toString()
                        .replace("-", "")
                        .toUpperCase();
    }
}