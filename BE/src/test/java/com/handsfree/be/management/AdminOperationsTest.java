package com.handsfree.be.management;
import com.handsfree.be.entity.*;
import com.handsfree.be.exception.*;
import com.handsfree.be.repository.*;
import com.handsfree.be.service.*;
import com.handsfree.be.serviceImpl.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class AdminOperationsTest {
 AccountAccess access=mock(AccountAccess.class);
 UserRepository users=mock(UserRepository.class);
 ManagementService audit=mock(ManagementService.class);IdentityRegistryService registry=mock(IdentityRegistryService.class);
 IdentityFeedbackService feedback=mock(IdentityFeedbackService.class);
 AdminOperationsService service=new AdminOperationsServiceImpl(access,users,audit,registry,feedback);
 UUID actor=UUID.randomUUID(),owner=UUID.randomUUID();
 @Test void nonAdminCannotReadOrWrite(){doThrow(new AppException(ErrorCode.FORBIDDEN)).when(access).operator(actor,true);assertThrows(AppException.class,()->service.approve(actor,new AdminOperationsService.ApprovalRequest(true,List.of(),"","reason",Instant.now())));verifyNoInteractions(users,registry,audit);}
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

 }

}
