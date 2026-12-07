
package com.nbd.payments.merchant.repository;

import com.nbd.payments.merchant.entity.Merchant;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

@Repository
public interface MerchantRepository
        extends JpaRepository<Merchant, Long> {

    Optional<Merchant> findByMerchantId(String merchantId);

    Optional<Merchant> findByEmailIgnoreCase(String email);

    boolean existsByMerchantId(String merchantId);

    boolean existsByEmailIgnoreCase(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Merchant m WHERE m.merchantId = :merchantId")
    Optional<Merchant> findByMerchantIdForUpdate(
            @Param("merchantId") String merchantId
    );
}
