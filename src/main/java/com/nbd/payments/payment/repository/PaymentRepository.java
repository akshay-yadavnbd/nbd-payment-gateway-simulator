package com.nbd.payments.payment.repository;

import com.nbd.payments.payment.entity.Payment;

import jakarta.persistence.LockModeType;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {

        Optional<Payment> findByPaymentId(String paymentId);
        Optional<Payment> findByPaymentIdAndMerchant_Id(
                String paymentId,
                Long merchantId
                );

        Optional<Payment> findByCheckoutToken(String checkoutToken);
                
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("SELECT p FROM Payment p WHERE p.checkoutToken = :token")
        Optional<Payment> findWithLockByCheckoutToken(
                @Param("token") String token
        );

        List<Payment> findByMerchant_IdOrderByCreatedAtDesc(Long merchantId);

        List<Payment> findAllByOrderByCreatedAtDesc();

        @Query("""
                SELECT COALESCE(SUM(p.settledAmountPaise), 0)
                FROM Payment p
                WHERE p.merchant.id = :merchantId
                """)
        Long calculateMerchantBalance(
                @Param("merchantId") Long merchantId
        );

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("""
                SELECT p FROM Payment p
                WHERE p.paymentId = :paymentId
                AND p.merchant.id = :merchantId
                """)
        Optional<Payment> findForRefund(
                @Param("paymentId") String paymentId,
                @Param("merchantId") Long merchantId
        );

        Optional<Payment> findByMerchant_IdAndIdempotencyKey(
                Long merchantId,
                String idempotencyKey
        );


        @Modifying(clearAutomatically = true, flushAutomatically = true)
        @Transactional
        @Query("""
        UPDATE Payment p
        SET p.status = 'EXPIRED',
                p.updatedAt = :now
        WHERE p.status = 'PENDING'
        AND p.createdAt < :expiresBefore
        """)
        int expirePendingPayments(
        @Param("expiresBefore") OffsetDateTime expiresBefore,
        @Param("now") OffsetDateTime now
        );

}

