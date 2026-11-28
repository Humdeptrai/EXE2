package com.handsfree.be.service;
import java.time.*;
import java.util.*;
import jakarta.validation.constraints.*;
import com.handsfree.be.dto.response.PageResponse;
public interface AdminOperationsService {
 record DateRequest(@NotNull LocalDateTime transactionAt,@NotNull Instant expectedCreditedAt,@NotBlank @Size(max=500) String reason) {}
 record DateInfo(long orderCode,LocalDateTime transactionAt,Instant creditedAt,Instant originalCreditedAt,String timeZone) {}
 record ApprovalRequest(boolean all,@Size(max=100) List<UUID> userIds,@Size(max=100) String search,@NotBlank @Size(max=500) String reason, Instant cutoff,@Size(max=10000) List<@NotNull UUID> excludedUserIds) {
  public ApprovalRequest(boolean all,List<UUID> userIds,String search,String reason,Instant cutoff){this(all,userIds,search,reason,cutoff,List.of());}
 }
 record ApprovalResult(int approved,long remaining) {}
 DateInfo date(UUID actor,long order);
 DateInfo changeDate(UUID actor,long order,DateRequest request);
 PageResponse<Map<String,Object>> pending(UUID actor,int page,int size,String search);
 PageResponse<Map<String,Object>> pending(UUID actor,int page,int size,String search,Instant cutoff);
 ApprovalResult approve(UUID actor,ApprovalRequest request);
}
