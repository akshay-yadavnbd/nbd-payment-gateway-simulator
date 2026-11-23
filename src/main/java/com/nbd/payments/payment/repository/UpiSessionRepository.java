package com.nbd.payments.payment.repository;

import com.nbd.payments.payment.entity.UpiSession;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UpiSessionRepository
        extends JpaRepository<UpiSession, Long> {

    Optional<UpiSession> findBySessionId(String sessionId);

    Optional<UpiSession> findByTokenHash(String tokenHash);

    Optional<UpiSession> findByPayment_Id(Long paymentId);

    @Query(value = """
            SELECT *
            FROM upi_sessions
            WHERE status = 'PENDING'
              AND completes_at <= CURRENT_TIMESTAMP
            ORDER BY completes_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UpiSession> findDueSessionsForUpdate(
            @Param("batchSize") int batchSize
    );
}
