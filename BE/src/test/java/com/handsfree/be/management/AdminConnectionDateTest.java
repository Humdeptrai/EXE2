package com.handsfree.be.management;
import com.handsfree.be.constant.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.exception.*;
import com.handsfree.be.repository.*;
import com.handsfree.be.properties.BusinessProperties;
import com.handsfree.be.service.*;
import com.handsfree.be.serviceImpl.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class AdminConnectionDateTest {
 AccountAccess access=mock(AccountAccess.class);JobMatchRepository matches=mock(JobMatchRepository.class);ConnectionPaymentRepository payments=mock(ConnectionPaymentRepository.class);WalletEntryRepository entries=mock(WalletEntryRepository.class);ManagementService audit=mock(ManagementService.class);
 AdminConnectionDateService service=new AdminConnectionDateServiceImpl(access,matches,payments,entries,audit,new BusinessProperties("Asia/Ho_Chi_Minh"));
 UUID actor=UUID.randomUUID(),id=UUID.randomUUID();Instant old=Instant.parse("2026-11-28T01:00:00Z");
 JobMatch match=JobMatch.builder().id(id).consumer(User.builder().id(UUID.randomUUID()).build()).provider(User.builder().id(UUID.randomUUID()).build()).status(MatchStatus.ACTIVE).matchedAt(old.minusSeconds(500)).paymentDeadlineAt(old.plusSeconds(3600)).connectionSucceededAt(old).chatUnlockedAt(old).build();
 ConnectionPayment setup(){var p=ConnectionPayment.builder().jobMatch(match).status(PaymentStatus.PAID).consumerPaymentStatus(PaymentStatus.PAID).providerPaymentStatus(PaymentStatus.PAID).consumerPaymentMethod(PaymentMethod.WALLET).providerPaymentMethod(PaymentMethod.WALLET).consumerFee(BigDecimal.valueOf(10000)).providerFee(BigDecimal.valueOf(5000)).consumerPaidAt(old).providerPaidAt(old).paidAt(old).build();when(matches.lockForAdmin(id)).thenReturn(Optional.of(match));when(payments.findByJobMatch_Id(id)).thenReturn(Optional.of(p));return p;}
 WalletEntry ledger(UUID owner,int amount){var e=WalletEntry.builder().ownerId(owner).amount(BigDecimal.valueOf(-amount)).balanceAfter(BigDecimal.valueOf(100000)).kind("CONNECTION_FEE").occurredAt(old).build();when(entries.lockByKey("CONNECT:"+id+":"+owner)).thenReturn(Optional.of(e));return e;}
 @Test void movingPaymentsUpdatesLedgerCompletionAndChatTogetherAndPreservesOriginals(){
  var p=setup();var c=ledger(match.getConsumer().getId(),10000);var r=ledger(match.getProvider().getId(),5000);
  var consumer=LocalDateTime.parse("2026-10-01T08:00:00");var provider=consumer.plusHours(1);
  var info=service.update(actor,id,new AdminConnectionDateService.Change(consumer,provider,old,old,"Chỉnh thống kê"));
  Instant first=Instant.parse("2026-10-01T01:00:00Z"),last=first.plusSeconds(3600);
  assertEquals(first,c.getOccurredAt());assertEquals(last,r.getOccurredAt());assertEquals(first,p.getConsumerPaidAt());assertEquals(last,p.getProviderPaidAt());assertEquals(last,p.getPaidAt());assertEquals(last,match.getConnectionSucceededAt());assertEquals(last,match.getChatUnlockedAt());
  assertEquals(old,p.getOriginalPaidAt());assertEquals(old,p.getOriginalConsumerPaidAt());assertEquals(old,match.getOriginalConnectionSucceededAt());assertEquals(old,c.getOriginalOccurredAt());
  assertEquals(BigDecimal.valueOf(-10000),c.getAmount());assertEquals(BigDecimal.valueOf(100000),c.getBalanceAfter());assertEquals(old.minusSeconds(500),match.getMatchedAt());assertEquals(old.plusSeconds(3600),match.getPaymentDeadlineAt());assertEquals(PaymentStatus.PAID,p.getStatus());
  service.update(actor,id,new AdminConnectionDateService.Change(consumer.plusDays(1),provider.plusDays(1),info.expectedConsumerAt(),info.expectedProviderAt(),"Sửa lần hai"));assertEquals(old,p.getOriginalPaidAt());assertEquals(old,c.getOriginalOccurredAt());
 }
 @Test void staleFormCannotOverwriteOtherAdmin(){setup();assertEquals(ErrorCode.DATA_CONFLICT,assertThrows(AppException.class,()->service.update(actor,id,new AdminConnectionDateService.Change(LocalDateTime.now(),null,old.minusSeconds(1),null,"reason"))).getErrorCode());verifyNoInteractions(entries,audit);}
 @Test void historicFeeCanBeCorrectedAfterRefundWithoutReopeningConnection(){
  var p=setup();p.setStatus(PaymentStatus.REFUNDED);p.setConsumerPaymentStatus(PaymentStatus.REFUNDED);p.setProviderPaymentStatus(PaymentStatus.REFUNDED);p.setRefundedAt(old.plusSeconds(60));match.setConnectionSucceededAt(null);match.setChatUnlockedAt(null);match.setStatus(MatchStatus.DISCONNECTED);
  ledger(match.getConsumer().getId(),10000);ledger(match.getProvider().getId(),5000);
  var target=LocalDateTime.parse("2026-10-01T08:00:00");service.update(actor,id,new AdminConnectionDateService.Change(target,target,old,old,"Chỉnh ngày ghi nhận phí cũ"));
  assertEquals(Instant.parse("2026-10-01T01:00:00Z"),p.getPaidAt());assertEquals(PaymentStatus.REFUNDED,p.getStatus());assertEquals(PaymentStatus.REFUNDED,p.getConsumerPaymentStatus());assertEquals(old.plusSeconds(60),p.getRefundedAt());assertNull(match.getChatUnlockedAt());assertNull(match.getConnectionSucceededAt());assertEquals(MatchStatus.DISCONNECTED,match.getStatus());
 }
 @Test void onlyAdminCanUpdate(){doThrow(new AppException(ErrorCode.FORBIDDEN)).when(access).operator(actor,true);assertThrows(AppException.class,()->service.update(actor,id,new AdminConnectionDateService.Change(null,null,null,null,"reason")));verifyNoInteractions(matches,payments,entries,audit);}
 @Test void editingOnlyPaidSideNeverCreatesTheOtherPaymentOrUnlocksConnection(){
  var p=setup();p.setStatus(PaymentStatus.PENDING);p.setProviderPaymentStatus(PaymentStatus.PENDING);p.setProviderPaidAt(null);p.setPaidAt(null);match.setConnectionSucceededAt(null);match.setChatUnlockedAt(null);
  var entry=ledger(match.getConsumer().getId(),10000);
  service.update(actor,id,new AdminConnectionDateService.Change(LocalDateTime.parse("2026-10-01T08:00:00"),null,old,null,"Chỉnh ngày"));
  assertEquals(Instant.parse("2026-10-01T01:00:00Z"),entry.getOccurredAt());assertNull(p.getProviderPaidAt());assertNull(p.getPaidAt());assertNull(match.getConnectionSucceededAt());assertNull(match.getChatUnlockedAt());assertEquals(PaymentStatus.PENDING,p.getStatus());
 }
 @Test void untouchedSecondsKeepOriginalDatabasePrecisionAndProduceNoAudit(){
  var p=setup();var precise=old.plusNanos(123456000);p.setConsumerPaidAt(precise);p.setProviderPaidAt(precise);
  var info=service.get(actor,id);service.update(actor,id,new AdminConnectionDateService.Change(info.consumerAt(),info.providerAt(),precise,precise,"Không thay đổi"));
  assertEquals(precise,p.getConsumerPaidAt());verifyNoInteractions(entries,audit);verify(payments,never()).save(any());
 }
 @Test void missingLedgerOrClearingAPaidDateIsRejected(){
  setup();assertEquals(ErrorCode.PAYMENT_MISMATCH,assertThrows(AppException.class,()->service.update(actor,id,new AdminConnectionDateService.Change(LocalDateTime.parse("2026-10-01T08:00:00"),LocalDateTime.parse("2026-11-28T08:00:00"),old,old,"Chỉnh ngày"))).getErrorCode());
  assertThrows(AppException.class,()->service.update(actor,id,new AdminConnectionDateService.Change(null,LocalDateTime.parse("2026-11-28T08:00:00"),old,old,"Xóa ngày")));verify(payments,never()).save(any());verifyNoInteractions(audit);
 }
}
