package com.handsfree.be.repository;

import com.handsfree.be.entity.WalletEntry;

import java.util.UUID;

public interface WalletEntryRepository
        extends org.springframework.data.jpa.repository.JpaRepository<WalletEntry, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<WalletEntry> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from WalletEntry e where e.dedupeKey = :key")
    java.util.Optional<WalletEntry> lockByKey(@org.springframework.data.repository.query.Param("key") String key);
    boolean existsByDedupeKey(String key);

    org.springframework.data.domain.Page<WalletEntry> findByOwnerIdOrderByOccurredAtDesc(
            UUID id, org.springframework.data.domain.Pageable page);
}
