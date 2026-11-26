package com.nbd.payments.payment.service;

import com.nbd.payments.payment.repository.PaymentRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Component
public class PaymentExpirationScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentExpirationScheduler.class);

    private static final long PAYMENT_EXPIRY_MINUTES = 15;

    private final PaymentRepository paymentRepository;

    // Constructor injection
    public PaymentExpirationScheduler(
            PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Scheduled(fixedDelay = 30000)
    public void expirePendingPayments() {

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        OffsetDateTime expiresBefore =
                now.minusMinutes(PAYMENT_EXPIRY_MINUTES);

        int expiredCount =
                paymentRepository.expirePendingPayments(expiresBefore, now);

        if (expiredCount > 0) {
            log.info("{} pending payments expired automatically", expiredCount);
        }
    }
}