package com.handsfree.be.repository;
import com.handsfree.be.entity.AdminWalletCredit;
import java.util.UUID;
public interface AdminWalletCreditRepository extends org.springframework.data.jpa.repository.JpaRepository<AdminWalletCredit,UUID> {
 @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
 @org.springframework.data.jpa.repository.Query("select c from AdminWalletCredit c where c.requestId=:id")
 java.util.Optional<AdminWalletCredit> lockById(UUID id);
}
