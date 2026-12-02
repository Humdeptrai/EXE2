package com.handsfree.be.serviceImpl;
import com.handsfree.be.service.*;
import com.handsfree.be.repository.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.constant.UserRole;
import com.handsfree.be.exception.*;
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
 private final UserRepository users;
 private final ManagementService audit;
 private final IdentityRegistryService registry;
 private final IdentityFeedbackService feedback;
 private final IdentityApprovalCheckService approvalChecks;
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
  // Progress uploads also take the user lock; freeze every candidate before checking the snapshot.
  var lockedBatch=new ArrayList<User>();
  for(var candidate:batch)if(!excludedIds.contains(candidate.getId())){
   var u=users.lockById(candidate.getId()).orElseThrow();
   if(u.isActive()&&u.getRole()==UserRole.USER&&!u.isIdentityAdminApproved())lockedBatch.add(u);
  }
  var candidates=lockedBatch.stream().map(User::getId).toList();
  var checks=candidates.isEmpty()?List.<IdentityApprovalCheckService.Check>of():approvalChecks.inspect(actor,candidates);
  var tokens=request.warningTokens()==null?Map.<UUID,String>of():request.warningTokens();
  var warnings=checks.stream().filter(IdentityApprovalCheckService.Check::requiresAcknowledgement).toList();
  if(warnings.stream().anyMatch(c->!Objects.equals(tokens.get(c.userId()),c.token())))
   return new ApprovalResult(0,users.count(filter),warnings);
  for(User u:lockedBatch){
   u.setIdentityAdminApproved(true);users.save(u);count++;
   audit.log(actor,"IDENTITY_ADMIN_EXEMPTION","user="+u.getId()+" warningsAcknowledged="+warnings.stream().filter(c->c.userId().equals(u.getId())).count()+" reason="+request.reason().trim());
   feedback.send(u.getId(),"VERIFIED","ADMIN đã duyệt xác thực tài khoản. Tài khoản được tính là đã xác thực theo phê duyệt quản trị; kết quả quét khuôn mặt và giấy tờ cũ được giữ nguyên.",true);
  }
  users.flush();return new ApprovalResult(count,users.count(filter),List.of());
 }
}
