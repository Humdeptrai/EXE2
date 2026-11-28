package com.handsfree.be.repository;

import com.handsfree.be.entity.AdminAudit;

import java.util.UUID;

public interface AdminAuditRepository
        extends org.springframework.data.jpa.repository.JpaRepository<AdminAudit, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<AdminAudit> {
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query("delete from AdminAudit a where a.action in :actions")
    int deleteRetiredDateEvents(@org.springframework.data.repository.query.Param("actions") java.util.Collection<String> actions);
}
