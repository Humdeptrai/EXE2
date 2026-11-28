package com.handsfree.be.management;

import com.handsfree.be.constant.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.exception.*;
import com.handsfree.be.properties.BusinessProperties;
import com.handsfree.be.repository.*;
import com.handsfree.be.service.*;
import com.handsfree.be.serviceImpl.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminLedgerDateTest {
    AccountAccess access = mock(AccountAccess.class);
    WalletEntryRepository entries = mock(WalletEntryRepository.class);
    WalletTopUpRepository topups = mock(WalletTopUpRepository.class);
    JobMatchRepository matches = mock(JobMatchRepository.class);
    ConnectionPaymentRepository payments = mock(ConnectionPaymentRepository.class);
    AdminWalletCreditRepository credits = mock(AdminWalletCreditRepository.class);
    AdminOperationsService operations = mock(AdminOperationsService.class);
    AdminConnectionDateService connections = mock(AdminConnectionDateService.class);
    ManagementService audit = mock(ManagementService.class);
    AdminLedgerDateService service = new AdminLedgerDateServiceImpl(access, entries, topups, matches, payments, credits, operations, connections, audit, new BusinessProperties("Asia/Ho_Chi_Minh"));
    UUID actor = UUID.randomUUID(), id = UUID.randomUUID(), owner = UUID.randomUUID(), matchId = UUID.randomUUID();
    Instant old = Instant.parse("2026-11-28T01:00:00Z");
    LocalDateTime target = LocalDateTime.parse("2026-10-01T08:00:00");
    AdminLedgerDateService.Change request() { return new AdminLedgerDateService.Change(target, old, "Điều chỉnh ngày giao dịch"); }

    WalletEntry entry(String kind, String key, long amount) {
        var metadata = mock(WalletEntryRepository.DateTarget.class);
        when(metadata.getKind()).thenReturn(kind); when(metadata.getDedupeKey()).thenReturn(key); when(metadata.getOwnerId()).thenReturn(owner);
        when(entries.dateTarget(id)).thenReturn(Optional.of(metadata));
        var entry = WalletEntry.builder().id(id).ownerId(owner).amount(BigDecimal.valueOf(amount)).balanceAfter(BigDecimal.valueOf(70000)).kind(kind).dedupeKey(key).occurredAt(old).build();
        when(entries.lockByKey(key)).thenReturn(Optional.of(entry));
        return entry;
    }

    JobMatch match() {
        var match = JobMatch.builder().id(matchId).consumer(User.builder().id(owner).build()).provider(User.builder().id(UUID.randomUUID()).build()).status(MatchStatus.DISCONNECTED).build();
        when(matches.lockForAdmin(matchId)).thenReturn(Optional.of(match)); return match;
    }

    @Test void creditMovesBothLedgerAndReceiptKeepsBalancesAndOriginalDate() {
        UUID requestId = UUID.randomUUID(); var entry = entry("ADMIN_CREDIT", "ADMIN_CREDIT:" + requestId, 50000);
        var credit = new AdminWalletCredit(); credit.setOwnerId(owner); credit.setAmount(entry.getAmount()); credit.setCreatedAt(old);
        when(credits.lockById(requestId)).thenReturn(Optional.of(credit));
        var result = service.update(actor, id, request());
        Instant changed = Instant.parse("2026-10-01T01:00:00Z");
        assertEquals(changed, entry.getOccurredAt()); assertEquals(changed, credit.getCreatedAt()); assertEquals(old, entry.getOriginalOccurredAt()); assertEquals(changed, result.expectedOccurredAt());
        assertEquals(BigDecimal.valueOf(50000), entry.getAmount()); assertEquals(BigDecimal.valueOf(70000), entry.getBalanceAfter());
        service.update(actor, id, new AdminLedgerDateService.Change(target.plusDays(1), changed, "Sửa lần hai")); assertEquals(old, entry.getOriginalOccurredAt());
        verify(audit, times(2)).log(eq(actor), eq("LEDGER_DATE_CHANGE"), contains("entry=" + id));
    }

    @Test void feeUsesCurrentOtherSideAndExistingAtomicPaymentDateService() {
        var entry = entry("CONNECTION_FEE", "CONNECT:" + matchId + ":" + owner, -10000); match();
        var other = target.plusMonths(1);
        when(connections.get(actor, matchId)).thenReturn(new AdminConnectionDateService.Info(matchId, target.plusMonths(1), other, old, old.plusSeconds(1), "Asia/Ho_Chi_Minh"));
        service.update(actor, id, request());
        var change = ArgumentCaptor.forClass(AdminConnectionDateService.Change.class);
        verify(connections).update(eq(actor), eq(matchId), change.capture());
        assertEquals(target, change.getValue().consumerAt()); assertEquals(other, change.getValue().providerAt()); assertEquals(old.plusSeconds(1), change.getValue().expectedProviderAt());
        assertEquals(BigDecimal.valueOf(-10000), entry.getAmount());
    }

    @Test void topupUsesCurrentMasterDateAndExistingSettlementDateService() {
        entry("TOPUP", "TOPUP:123", 50000);
        when(topups.lockById(123L)).thenReturn(Optional.of(WalletTopUp.builder().creditedAt(old.plusSeconds(1)).build()));
        service.update(actor, id, request());
        verify(operations).changeDate(actor, 123L, new AdminOperationsService.DateRequest(target, old.plusSeconds(1), request().reason()));
    }

    @Test void refundCompletionUsesLatestActualRefundAndNeverReopensChat() {
        var entry = entry("REFUND", "REFUND:" + matchId + ":" + owner, 10000); var match = match();
        var payment = ConnectionPayment.builder().status(PaymentStatus.REFUNDED).consumerPaymentStatus(PaymentStatus.REFUNDED).providerPaymentStatus(PaymentStatus.REFUNDED).consumerFee(BigDecimal.valueOf(10000)).providerFee(BigDecimal.valueOf(5000)).refundedAt(old.plusSeconds(1)).build();
        when(payments.findByJobMatch_Id(matchId)).thenReturn(Optional.of(payment));
        var other = WalletEntry.builder().ownerId(match.getProvider().getId()).kind("REFUND").amount(BigDecimal.valueOf(5000)).occurredAt(old.plusSeconds(1)).build();
        when(entries.lockByKey("REFUND:" + matchId + ":" + other.getOwnerId())).thenReturn(Optional.of(other));
        service.update(actor, id, request());
        assertEquals(old.plusSeconds(1), payment.getRefundedAt()); assertEquals(old, entry.getOriginalOccurredAt());
        service.update(actor, id, new AdminLedgerDateService.Change(LocalDateTime.parse("2026-12-01T08:00:00"), entry.getOccurredAt(), "Chỉnh sang tháng sau"));
        assertEquals(Instant.parse("2026-12-01T01:00:00Z"), payment.getRefundedAt()); assertEquals(PaymentStatus.REFUNDED, payment.getStatus()); assertNull(match.getChatUnlockedAt()); assertEquals(MatchStatus.DISCONNECTED, match.getStatus());
    }

    @Test void staleFormIsRejectedBeforeDelegatingOrChangingAnyDate() {
        var entry = entry("CONNECTION_FEE", "CONNECT:" + matchId + ":" + owner, -10000); match();
        assertEquals(ErrorCode.DATA_CONFLICT, assertThrows(AppException.class, () -> service.update(actor, id, new AdminLedgerDateService.Change(target, old.minusSeconds(1), "reason"))).getErrorCode());
        assertEquals(old, entry.getOccurredAt()); verifyNoInteractions(connections, operations, audit);
    }

    @Test void missingReceiptAndInvalidOwnershipNeverChangeLedger() {
        UUID requestId = UUID.randomUUID(); var entry = entry("ADMIN_CREDIT", "ADMIN_CREDIT:" + requestId, 10000);
        assertThrows(AppException.class, () -> service.update(actor, id, request())); assertEquals(old, entry.getOccurredAt()); verify(entries, never()).save(any());
        var credit = new AdminWalletCredit(); credit.setOwnerId(UUID.randomUUID()); credit.setAmount(entry.getAmount()); when(credits.lockById(requestId)).thenReturn(Optional.of(credit));
        assertThrows(AppException.class, () -> service.update(actor, id, request())); assertEquals(old, entry.getOccurredAt());
    }

    @Test void requiresAdminBeforeReadingAnyFinancialData() {
        doThrow(new AppException(ErrorCode.FORBIDDEN)).when(access).operator(actor, true);
        assertThrows(AppException.class, () -> service.get(actor, id)); assertThrows(AppException.class, () -> service.update(actor, id, request()));
        verifyNoInteractions(entries, topups, matches, payments, credits, connections, operations, audit);
    }
}
