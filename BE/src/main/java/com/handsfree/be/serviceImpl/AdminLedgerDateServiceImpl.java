package com.handsfree.be.serviceImpl;

import com.handsfree.be.constant.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.exception.*;
import com.handsfree.be.properties.BusinessProperties;
import com.handsfree.be.repository.*;
import com.handsfree.be.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AdminLedgerDateServiceImpl implements AdminLedgerDateService {
    private final AccountAccess access;
    private final WalletEntryRepository entries;
    private final WalletTopUpRepository topups;
    private final JobMatchRepository matches;
    private final ConnectionPaymentRepository payments;
    private final AdminWalletCreditRepository credits;
    private final AdminOperationsService operations;
    private final AdminConnectionDateService connections;
    private final ManagementService audit;
    private final BusinessProperties business;

    private AppException mismatch() { return new AppException(ErrorCode.PAYMENT_MISMATCH); }
    private Info info(WalletEntry entry) {
        return new Info(entry.getId(), entry.getKind(), entry.getAmount(),
                LocalDateTime.ofInstant(entry.getOccurredAt(), business.zoneId()).withNano(0),
                entry.getOccurredAt(), entry.getOriginalOccurredAt(), business.zoneId().getId());
    }

    @Override @Transactional(readOnly = true)
    public Info get(UUID actor, UUID id) {
        access.operator(actor, true);
        return info(entries.findById(id).orElseThrow(this::mismatch));
    }

    private UUID matchId(WalletEntryRepository.DateTarget target, String prefix) {
        String key = target.getDedupeKey();
        try {
            UUID id = UUID.fromString(key.split(":")[1]);
            if (!key.equals(prefix + ":" + id + ":" + target.getOwnerId())) throw mismatch();
            return id;
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) { throw mismatch(); }
    }

    private WalletEntry lock(UUID id, WalletEntryRepository.DateTarget target, Change request) {
        var entry = entries.lockByKey(target.getDedupeKey()).orElseThrow(this::mismatch);
        if (!id.equals(entry.getId()) || !target.getOwnerId().equals(entry.getOwnerId())
                || !target.getKind().equals(entry.getKind())) throw mismatch();
        if (!entry.getOccurredAt().equals(request.expectedOccurredAt())) throw new AppException(ErrorCode.DATA_CONFLICT);
        return entry;
    }

    @Override @Transactional
    public Info update(UUID actor, UUID id, Change request) {
        access.operator(actor, true);
        if (request.transactionAt() == null || request.expectedOccurredAt() == null || request.reason() == null
                || request.reason().isBlank() || request.reason().length() > 500)
            throw new AppException(ErrorCode.VALIDATION_FAILED);
        var target = entries.dateTarget(id).orElseThrow(this::mismatch);
        // Always lock the parent before the entry, matching payment/settlement/refund lock order.
        return switch (target.getKind()) {
            case "TOPUP" -> topup(actor, id, target, request);
            case "CONNECTION_FEE" -> fee(actor, id, target, request);
            case "REFUND" -> refund(actor, id, target, request);
            case "ADMIN_CREDIT" -> credit(actor, id, target, request);
            default -> throw new AppException(ErrorCode.VALIDATION_FAILED);
        };
    }

    private Info topup(UUID actor, UUID id, WalletEntryRepository.DateTarget target, Change request) {
        long code;
        try { code = Long.parseLong(target.getDedupeKey().substring("TOPUP:".length())); }
        catch (IllegalArgumentException | IndexOutOfBoundsException e) { throw mismatch(); }
        if (!target.getDedupeKey().equals("TOPUP:" + code)) throw mismatch();
        var order = topups.lockById(code).orElseThrow(this::mismatch);
        var entry = lock(id, target, request);
        operations.changeDate(actor, code, new AdminOperationsService.DateRequest(
                request.transactionAt(), order.getCreditedAt(), request.reason()));
        return info(entry);
    }

    private Info fee(UUID actor, UUID id, WalletEntryRepository.DateTarget target, Change request) {
        UUID matchId = matchId(target, "CONNECT");
        var match = matches.lockForAdmin(matchId).orElseThrow(this::mismatch);
        var entry = lock(id, target, request);
        boolean consumer = target.getOwnerId().equals(match.getConsumer().getId());
        if (!consumer && !target.getOwnerId().equals(match.getProvider().getId())) throw mismatch();
        var current = connections.get(actor, matchId);
        connections.update(actor, matchId, new AdminConnectionDateService.Change(
                consumer ? request.transactionAt() : current.consumerAt(),
                consumer ? current.providerAt() : request.transactionAt(),
                current.expectedConsumerAt(), current.expectedProviderAt(), request.reason()));
        return info(entry);
    }

    private void move(WalletEntry entry, Change request) {
        Instant time = request.transactionAt().equals(LocalDateTime.ofInstant(entry.getOccurredAt(), business.zoneId()).withNano(0))
                ? entry.getOccurredAt() : request.transactionAt().atZone(business.zoneId()).toInstant();
        if (time.equals(entry.getOccurredAt())) return;
        if (entry.getOriginalOccurredAt() == null) entry.setOriginalOccurredAt(entry.getOccurredAt());
        entry.setOccurredAt(time);
        entries.save(entry);
    }

    private Info refund(UUID actor, UUID id, WalletEntryRepository.DateTarget target, Change request) {
        UUID matchId = matchId(target, "REFUND");
        var match = matches.lockForAdmin(matchId).orElseThrow(this::mismatch);
        var payment = payments.findByJobMatch_Id(matchId).orElseThrow(this::mismatch);
        if (payment.getStatus() != PaymentStatus.REFUNDED) throw mismatch();
        var entry = lock(id, target, request);
        boolean consumer = target.getOwnerId().equals(match.getConsumer().getId());
        if (!consumer && !target.getOwnerId().equals(match.getProvider().getId())) throw mismatch();
        var sideStatus = consumer ? payment.getConsumerPaymentStatus() : payment.getProviderPaymentStatus();
        var amount = consumer ? payment.getConsumerFee() : payment.getProviderFee();
        if (sideStatus != PaymentStatus.REFUNDED || amount.compareTo(entry.getAmount()) != 0) throw mismatch();
        Instant old = entry.getOccurredAt();
        move(entry, request);
        if (old.equals(entry.getOccurredAt())) return info(entry);
        // refundedAt represents the completion of the batch, not one payer's refund.
        Instant completed = entry.getOccurredAt();
        for (boolean side : List.of(true, false)) {
            if ((side ? payment.getConsumerPaymentStatus() : payment.getProviderPaymentStatus()) != PaymentStatus.REFUNDED) continue;
            UUID owner = (side ? match.getConsumer() : match.getProvider()).getId();
            var other = entries.lockByKey("REFUND:" + matchId + ":" + owner).orElseThrow(this::mismatch);
            if (!"REFUND".equals(other.getKind()) || !owner.equals(other.getOwnerId())
                    || (side ? payment.getConsumerFee() : payment.getProviderFee()).compareTo(other.getAmount()) != 0) throw mismatch();
            if (other.getOccurredAt().isAfter(completed)) completed = other.getOccurredAt();
        }
        payment.setRefundedAt(completed);
        payments.save(payment);
        log(actor, entry, old, request.reason());
        return info(entry);
    }

    private Info credit(UUID actor, UUID id, WalletEntryRepository.DateTarget target, Change request) {
        UUID requestId;
        try { requestId = UUID.fromString(target.getDedupeKey().substring("ADMIN_CREDIT:".length())); }
        catch (IllegalArgumentException | IndexOutOfBoundsException e) { throw mismatch(); }
        if (!target.getDedupeKey().equals("ADMIN_CREDIT:" + requestId)) throw mismatch();
        var credit = credits.lockById(requestId).orElseThrow(this::mismatch);
        var entry = lock(id, target, request);
        if (credit.getOrderCode() != null || !credit.getOwnerId().equals(entry.getOwnerId())
                || credit.getAmount().compareTo(entry.getAmount()) != 0) throw mismatch();
        Instant old = entry.getOccurredAt();
        move(entry, request);
        if (!old.equals(entry.getOccurredAt())) {
            credit.setCreatedAt(entry.getOccurredAt());
            credits.save(credit);
            log(actor, entry, old, request.reason());
        }
        return info(entry);
    }

    private void log(UUID actor, WalletEntry entry, Instant old, String reason) {
        audit.log(actor, "LEDGER_DATE_CHANGE", "entry=" + entry.getId() + " user=" + entry.getOwnerId()
                + " oldDate=" + old + " newDate=" + entry.getOccurredAt() + " reason=" + reason.trim());
    }
}
