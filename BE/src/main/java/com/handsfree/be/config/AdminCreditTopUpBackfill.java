package com.handsfree.be.config;

import com.handsfree.be.repository.AdminWalletCreditRepository;
import com.handsfree.be.serviceImpl.AdminCreditTopUpService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Resume safely on every startup; normalized credits keep their assigned reporting dates. */
@Component
@RequiredArgsConstructor
public class AdminCreditTopUpBackfill implements ApplicationRunner {
    private final AdminWalletCreditRepository credits;
    private final AdminCreditTopUpService topups;

    @Override
    public void run(ApplicationArguments args) {
        credits.findAll().forEach(credit -> topups.normalize(credit.getRequestId()));
    }
}
