package com.handsfree.be.config;

import com.handsfree.be.repository.AdminAuditRepository;
import com.handsfree.be.serviceImpl.AdminAuditPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Idempotent cleanup requested when admin date editing was retired. */
@Component
@RequiredArgsConstructor
@Slf4j
public class RetiredDateAuditCleanup implements ApplicationRunner {
    private final AdminAuditRepository audits;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int removed = audits.deleteRetiredDateEvents(AdminAuditPolicy.RETIRED_DATE_ACTIONS);
        if (removed > 0) log.info("Removed {} retired date-edit audit records", removed);
    }
}
