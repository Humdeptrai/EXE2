package com.handsfree.be.serviceImpl;
import com.handsfree.be.service.*;
import com.handsfree.be.repository.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.constant.UserRole;
import com.handsfree.be.exception.*;
import com.handsfree.be.properties.BusinessProperties;
import com.handsfree.be.dto.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class AdminOperationsServiceImpl implements AdminOperationsService {
 private final AccountAccess access;
 private final WalletTopUpRepository topups;
 private final WalletEntryRepository entries;
 private final UserRepository users;
 private final ManagementService audit;
 private final BusinessProperties business;
 private final IdentityRegistryService registry;
 private final IdentityFeedbackService feedback;
 private final AdminWalletCreditRepository credits;
 private Specification<User> pendingFilter(String search){
  if(search==null||search.length()>100)throw new AppException(ErrorCode.VALIDATION_FAILED);
  return (r,q,c)->{
   var sq=q.subquery(UUID.class);var i=sq.from(IdentityVerification.class);
   sq.select(i.get("userId")).where(c.equal(i.get("userId"),r.get("id")),c.equal(i.get("status"),"VERIFIED"),c.isNotNull(i.get("selfieVerifiedAt")),c.isNotNull(i.get("documentNumberConfirmedAt")));
   String pattern="%"+search.trim().toLowerCase(Locale.ROOT).replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%";
   return c.and(c.equal(r.get("role"),UserRole.USER),c.isTrue(r.get("active")),c.isFalse(r.get("identityAdminApproved")),c.not(c.exists(sq)),
    c.or(c.like(c.lower(r.get("fullName")),pattern,'\\'),c.like(c.lower(r.get("email")),pattern,'\\')));
  };
 }
 @Override @Transactional(readOnly=true) public PageResponse<Map<String,Object>> pending(UUID actor,int page,int size,String search){
  return pending(actor,page,size,search,null);
 }
 @Override @Transactional(readOnly=true) public PageResponse<Map<String,Object>> pending(UUID actor,int page,int size,String search,Instant requestedCutoff){
  access.operator(actor,true);OperatorPageSize.require(size);
  Instant cutoff=requestedCutoff==null?Instant.now():requestedCutoff;
  if(cutoff.isAfter(Instant.now()))throw new AppException(ErrorCode.VALIDATION_FAILED);
  var filter=pendingFilter(search).and((r,q,c)->c.lessThanOrEqualTo(r.get("createdAt"),cutoff));
  return PageResponse.from(users.findAll(filter,PageRequest.of(Math.max(0,page),size,Sort.by("id"))).map(u->{
   Map<String,Object> row=new LinkedHashMap<>();row.put("cutoff",cutoff);row.put("id",u.getId());row.put("fullName",u.getFullName());row.put("email",u.getEmail());row.put("status","Chưa được duyệt xác thực");return row;
  }));
 }
 @Override @Transactional public ApprovalResult approve(UUID actor,ApprovalRequest request){
  access.operator(actor,true);registry.lock();
  if(request.reason()==null||request.reason().isBlank()||request.reason().length()>500)throw new AppException(ErrorCode.VALIDATION_FAILED);
  var excluded=request.excludedUserIds()==null?List.<UUID>of():request.excludedUserIds();
  if(excluded.size()>10000||excluded.stream().anyMatch(Objects::isNull)||(!request.all()&&!excluded.isEmpty()))throw new AppException(ErrorCode.VALIDATION_FAILED);
  var excludedIds=new HashSet<>(excluded);
  Specification<User> filter=pendingFilter(request.search()==null?"":request.search());
  if(request.all()){
   if(request.cutoff()==null||request.cutoff().isAfter(Instant.now()))throw new AppException(ErrorCode.VALIDATION_FAILED);
   filter=filter.and((r,q,c)->c.lessThanOrEqualTo(r.get("createdAt"),request.cutoff()));
   if(!excluded.isEmpty())filter=filter.and((r,q,c)->c.not(r.get("id").in(excluded)));
  }
  if(!request.all()){
   if(request.userIds()==null||request.userIds().isEmpty()||request.userIds().size()>100)throw new AppException(ErrorCode.VALIDATION_FAILED);
   filter=filter.and((r,q,c)->r.get("id").in(request.userIds()));
  }
  var batch=users.findAll(filter,PageRequest.of(0,100,Sort.by("id"))).getContent();int count=0;
  for(User candidate:batch){
   if(excludedIds.contains(candidate.getId()))continue;
   var u=users.lockById(candidate.getId()).orElseThrow();
   if(!u.isActive()||u.getRole()!=UserRole.USER||u.isIdentityAdminApproved())continue;
   u.setIdentityAdminApproved(true);users.save(u);count++;
   audit.log(actor,"IDENTITY_ADMIN_EXEMPTION","user="+u.getId()+" reason="+request.reason().trim());
   feedback.send(u.getId(),"VERIFIED","ADMIN đã duyệt xác thực tài khoản. Tài khoản được tính là đã xác thực theo phê duyệt quản trị; kết quả quét khuôn mặt và giấy tờ cũ được giữ nguyên.",true);
  }
  users.flush();return new ApprovalResult(count,users.count(filter));
 }
 private DateInfo info(WalletTopUp t){return new DateInfo(t.getOrderCode(),LocalDateTime.ofInstant(t.getCreditedAt(),business.zoneId()).withNano(0),t.getCreditedAt(),t.getOriginalCreditedAt(),business.zoneId().getId());}
 private void paid(WalletTopUp t){if(t.getCreditedAt()==null||!"PAID".equals(t.getStatus()))throw new AppException(ErrorCode.VALIDATION_FAILED);}
 @Override @Transactional(readOnly=true) public DateInfo date(UUID actor,long order){access.operator(actor,true);var t=topups.findById(order).orElseThrow(()->new AppException(ErrorCode.PAYMENT_MISMATCH));paid(t);return info(t);}
 @Override @Transactional public DateInfo changeDate(UUID actor,long order,DateRequest request){
  access.operator(actor,true);
  if(request.transactionAt()==null||request.reason()==null||request.reason().isBlank()||request.reason().length()>500)throw new AppException(ErrorCode.VALIDATION_FAILED);
  var t=topups.lockById(order).orElseThrow(()->new AppException(ErrorCode.PAYMENT_MISMATCH));paid(t);
  if(!t.getCreditedAt().equals(request.expectedCreditedAt()))throw new AppException(ErrorCode.DATA_CONFLICT);
  var e=entries.lockByKey("TOPUP:"+order).orElseThrow(()->new AppException(ErrorCode.PAYMENT_MISMATCH));
  if(!"TOPUP".equals(e.getKind())||!e.getOwnerId().equals(t.getOwnerId())||e.getAmount().compareTo(t.getAmount())!=0)throw new AppException(ErrorCode.PAYMENT_MISMATCH);
  Instant old=t.getCreditedAt();
  Instant time=request.transactionAt().equals(LocalDateTime.ofInstant(old,business.zoneId()).withNano(0))?old:request.transactionAt().atZone(business.zoneId()).toInstant();
  if(time.equals(old))return info(t);
  if(t.getOriginalCreditedAt()==null){t.setOriginalCreditedAt(old);t.setOriginalCreatedAt(t.getCreatedAt());}
  if(e.getOriginalOccurredAt()==null)e.setOriginalOccurredAt(e.getOccurredAt());
  t.setCreatedAt(time);t.setCreditedAt(time);e.setOccurredAt(time);entries.save(e);topups.save(t);
  // Manual settlement of a top-up also has a reconciliation receipt.
  for(var credit:credits.findByOrderCode(order)){
   if(!credit.getOwnerId().equals(t.getOwnerId())||credit.getAmount().compareTo(t.getAmount())!=0)throw new AppException(ErrorCode.PAYMENT_MISMATCH);
   credit.setCreatedAt(time);credits.save(credit);
  }
  audit.log(actor,"TOPUP_DATE_CHANGE","order="+order+" user="+t.getOwnerId()+" oldDate="+old+" newDate="+time+" reason="+request.reason().trim());
  return info(t);
 }
}
