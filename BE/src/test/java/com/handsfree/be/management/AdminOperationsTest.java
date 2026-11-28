package com.handsfree.be.management;
import com.handsfree.be.entity.*;
import com.handsfree.be.exception.*;
import com.handsfree.be.properties.BusinessProperties;
import com.handsfree.be.repository.*;
import com.handsfree.be.service.*;
import com.handsfree.be.serviceImpl.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class AdminOperationsTest {
 AccountAccess access=mock(AccountAccess.class);WalletTopUpRepository topups=mock(WalletTopUpRepository.class);
 WalletEntryRepository entries=mock(WalletEntryRepository.class);UserRepository users=mock(UserRepository.class);
 ManagementService audit=mock(ManagementService.class);IdentityRegistryService registry=mock(IdentityRegistryService.class);
 IdentityFeedbackService feedback=mock(IdentityFeedbackService.class);
 AdminWalletCreditRepository credits=mock(AdminWalletCreditRepository.class);
 AdminOperationsService service=new AdminOperationsServiceImpl(access,topups,entries,users,audit,new BusinessProperties("Asia/Ho_Chi_Minh"),registry,feedback,credits);
 UUID actor=UUID.randomUUID(),owner=UUID.randomUUID();Instant paidAt=Instant.parse("2026-11-28T05:00:00Z");
 WalletTopUp order(){var t=WalletTopUp.builder().orderCode(123L).ownerId(owner).amount(BigDecimal.valueOf(50000)).status("PAID").createdAt(paidAt.minusSeconds(300)).creditedAt(paidAt).build();when(topups.lockById(123L)).thenReturn(Optional.of(t));return t;}
 @Test void dateUpdateMovesAllHistoryTimestampsKeepsOriginalsAndBalances(){
  var t=order();var e=WalletEntry.builder().ownerId(owner).amount(t.getAmount()).balanceAfter(BigDecimal.valueOf(70000)).occurredAt(paidAt).kind("TOPUP").build();when(entries.lockByKey("TOPUP:123")).thenReturn(Optional.of(e));
  var credit=new AdminWalletCredit();credit.setOwnerId(owner);credit.setAmount(t.getAmount());credit.setCreatedAt(paidAt);when(credits.findByOrderCode(123L)).thenReturn(List.of(credit));
  var target=LocalDateTime.parse("2026-10-01T08:00:00");var r=service.changeDate(actor,123,new AdminOperationsService.DateRequest(target,paidAt,"Điều chỉnh ngày thống kê"));
  var expected=Instant.parse("2026-10-01T01:00:00Z");assertEquals(expected,t.getCreditedAt());assertEquals(expected,t.getCreatedAt());assertEquals(expected,e.getOccurredAt());
  assertEquals(paidAt,t.getOriginalCreditedAt());assertEquals(paidAt.minusSeconds(300),t.getOriginalCreatedAt());assertEquals(paidAt,e.getOriginalOccurredAt());assertEquals(expected,credit.getCreatedAt());
  assertEquals(BigDecimal.valueOf(70000),e.getBalanceAfter());assertEquals(BigDecimal.valueOf(50000),e.getAmount());assertEquals("PAID",t.getStatus());
  verifyNoInteractions(users);verify(audit).log(eq(actor),eq("TOPUP_DATE_CHANGE"),contains("order=123"));
  service.changeDate(actor,123,new AdminOperationsService.DateRequest(target.plusDays(1),r.creditedAt(),"Sửa lần hai"));assertEquals(paidAt,t.getOriginalCreditedAt());assertEquals(paidAt,e.getOriginalOccurredAt());
 }
 @Test void staleDateCannotOverwriteOtherAdmin(){order();assertEquals(ErrorCode.DATA_CONFLICT,assertThrows(AppException.class,()->service.changeDate(actor,123,new AdminOperationsService.DateRequest(LocalDateTime.now(),paidAt.minusSeconds(1),"reason"))).getErrorCode());verifyNoInteractions(entries,audit);}
 @Test void uncreditedOrderCannotBeMoved(){var t=order();t.setCreditedAt(null);t.setStatus("PENDING");assertThrows(AppException.class,()->service.changeDate(actor,123,new AdminOperationsService.DateRequest(LocalDateTime.now(),paidAt,"reason")));verifyNoInteractions(entries,audit);}
 @Test void nonAdminCannotReadOrWrite(){doThrow(new AppException(ErrorCode.FORBIDDEN)).when(access).operator(actor,true);assertThrows(AppException.class,()->service.date(actor,123));assertThrows(AppException.class,()->service.approve(actor,new AdminOperationsService.ApprovalRequest(true,List.of(),"","reason",Instant.now())));verifyNoInteractions(users,topups,registry,audit);}
 @Test void excludedAccountIsNeverLockedOrApprovedEvenAcrossBatchCandidates(){
  var kept=User.builder().id(owner).role(com.handsfree.be.constant.UserRole.USER).active(true).build();
  var excluded=User.builder().id(UUID.randomUUID()).role(com.handsfree.be.constant.UserRole.USER).active(true).build();
  when(users.findAll(any(org.springframework.data.jpa.domain.Specification.class),any(org.springframework.data.domain.Pageable.class))).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(kept,excluded)));
  when(users.lockById(owner)).thenReturn(Optional.of(kept));
  var result=service.approve(actor,new AdminOperationsService.ApprovalRequest(true,List.of(),"","Đã kiểm tra",Instant.now().minusSeconds(1),List.of(excluded.getId())));
  assertEquals(1,result.approved());assertTrue(kept.isIdentityAdminApproved());assertFalse(excluded.isIdentityAdminApproved());verify(users,never()).lockById(excluded.getId());verify(feedback,never()).send(eq(excluded.getId()),anyString(),anyString(),anyBoolean());
 }
 @Test void exclusionsAreRejectedOutsideSelectAllMode(){
  assertThrows(AppException.class,()->service.approve(actor,new AdminOperationsService.ApprovalRequest(false,List.of(owner),"","reason",null,List.of(UUID.randomUUID()))));
  verifyNoInteractions(users,feedback);
 }
 @Test @SuppressWarnings("unchecked") void batchApprovesOnlyAccountPermissionAndKeepsBiometricDataUntouched(){
  var user=User.builder().id(owner).role(com.handsfree.be.constant.UserRole.USER).active(true).build();
  when(users.findAll(any(org.springframework.data.jpa.domain.Specification.class),any(org.springframework.data.domain.Pageable.class)))
   .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(user)));
  when(users.lockById(owner)).thenReturn(Optional.of(user));
  var result=service.approve(actor,new AdminOperationsService.ApprovalRequest(true,List.of(),""," Cho phép tham gia ",Instant.now().minusSeconds(1)));
  assertEquals(1,result.approved());assertTrue(user.isIdentityAdminApproved());assertEquals(com.handsfree.be.constant.UserRole.USER,user.getRole());
  verify(audit).log(eq(actor),eq("IDENTITY_ADMIN_EXEMPTION"),contains("Cho phép tham gia"));
  verify(feedback).send(eq(owner),eq("VERIFIED"),contains("duyệt xác thực"),eq(true));verify(registry).lock();verifyNoMoreInteractions(registry);
  verifyNoInteractions(topups,entries);
 }

}
