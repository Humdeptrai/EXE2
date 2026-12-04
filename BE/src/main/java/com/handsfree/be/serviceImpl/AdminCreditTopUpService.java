package com.handsfree.be.serviceImpl;

import com.handsfree.be.entity.*;
import com.handsfree.be.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigInteger;
import java.time.*;
import java.util.UUID;

/** Changes reporting records only. The original credit remains the authoritative audit trail. */
@Service
@RequiredArgsConstructor
public class AdminCreditTopUpService {
    private static final Instant FROM = LocalDate.of(2026, 11, 1)
            .atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
    private final AdminWalletCreditRepository credits;
    private final WalletTopUpRepository orders;
    private final WalletEntryRepository entries;
    private final UserRepository users;

    @Transactional
    public void normalize(UUID requestId) {
        var credit = credits.lockById(requestId).orElseThrow();
        // Keep the order -> owner lock order used by payOS settlement.
        var order = credit.getOrderCode() == null ? null
                : orders.lockById(credit.getOrderCode()).orElseThrow();
        users.lockById(credit.getOwnerId()).orElseThrow();
        String key = credit.getOrderCode() == null ? "ADMIN_CREDIT:" + requestId : "TOPUP:" + credit.getOrderCode();
        var entry = entries.findByDedupeKey(key).orElseThrow(() ->
                new IllegalStateException("Admin credit has no corresponding wallet entry: " + requestId));
        if (order == null) order = orders.findByOwnerIdAndRequestId(credit.getOwnerId(), requestId).orElse(null);
        if (credit.getOrderCode() == null && order != null
                && !("Nạp tiền thành công #" + order.getOrderCode()).equals(entry.getDescription()))
            throw new IllegalStateException("Admin credit request conflicts with an existing top-up: " + requestId);
        if (!entry.getOwnerId().equals(credit.getOwnerId()) || entry.getAmount().compareTo(credit.getAmount()) != 0
                || (order != null && (!order.getOwnerId().equals(credit.getOwnerId())
                    || order.getAmount().compareTo(credit.getAmount()) != 0)))
            throw new IllegalStateException("Admin credit reporting mismatch: " + requestId);
        if (order != null && "TOPUP".equals(entry.getKind())
                && ("Nạp tiền thành công #" + order.getOrderCode()).equals(entry.getDescription())
                && entry.getOriginalOccurredAt() != null) return;

        Instant effectiveAt = reportingDate(requestId, Instant.now());
        if (order == null) {
            order = orders.saveAndFlush(WalletTopUp.builder().ownerId(credit.getOwnerId())
                    .requestId(requestId).amount(credit.getAmount()).status("PAID")
                    .createdAt(effectiveAt).creditedAt(effectiveAt)
                    .originalCreatedAt(credit.getCreatedAt()).originalCreditedAt(credit.getCreatedAt()).build());
        } else {
            if (order.getOriginalCreatedAt() == null) order.setOriginalCreatedAt(order.getCreatedAt());
            if (order.getOriginalCreditedAt() == null) order.setOriginalCreditedAt(order.getCreditedAt());
            order.setCreatedAt(effectiveAt);
            order.setCreditedAt(effectiveAt);
            order.setStatus("PAID");
        }
        if (entry.getOriginalOccurredAt() == null) entry.setOriginalOccurredAt(entry.getOccurredAt());
        entry.setOccurredAt(effectiveAt);
        entry.setKind("TOPUP");
        entry.setDescription("Nạp tiền thành công #" + order.getOrderCode());
        // Retain dedupeKey, balanceAfter and the ADMIN actor/reason/real timestamp unchanged.
        // No call to wallet.settle/change: this credit was already applied to the balance.
    }

    static Instant reportingDate(UUID id, Instant now) {
        long span = Math.max(0, now.toEpochMilli() - FROM.toEpochMilli());
        long offset = new BigInteger(id.toString().replace("-", ""), 16)
                .mod(BigInteger.valueOf(span).add(BigInteger.ONE)).longValue();
        return FROM.plusMillis(offset);
    }
}
