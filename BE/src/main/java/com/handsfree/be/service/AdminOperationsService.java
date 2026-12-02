package com.handsfree.be.service;
import java.time.*;
import java.util.*;
import jakarta.validation.constraints.*;
import com.handsfree.be.dto.response.PageResponse;
public interface AdminOperationsService {
 record ApprovalRequest(boolean all,@Size(max=100) List<UUID> userIds,@Size(max=100) String search,@NotBlank @Size(max=500) String reason, Instant cutoff,@Size(max=10000) List<@NotNull UUID> excludedUserIds, @Size(max=100) Map<UUID,String> warningTokens) {
  public ApprovalRequest(boolean all,List<UUID> userIds,String search,String reason,Instant cutoff,List<UUID> excludedUserIds){this(all,userIds,search,reason,cutoff,excludedUserIds,Map.of());}
  public ApprovalRequest(boolean all,List<UUID> userIds,String search,String reason,Instant cutoff){this(all,userIds,search,reason,cutoff,List.of(),Map.of());}
 }
 record ApprovalResult(int approved,long remaining,List<IdentityApprovalCheckService.Check> warnings) {}

 PageResponse<Map<String,Object>> pending(UUID actor,int page,int size,String search);
 PageResponse<Map<String,Object>> pending(UUID actor,int page,int size,String search,Instant cutoff);
 ApprovalResult approve(UUID actor,ApprovalRequest request);
}
