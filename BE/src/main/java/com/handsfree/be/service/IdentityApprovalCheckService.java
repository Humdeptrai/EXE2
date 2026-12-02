package com.handsfree.be.service;
import java.util.*;
public interface IdentityApprovalCheckService {
 record Conflict(UUID userId, String accountName, String email, String kind, Double similarity) {}
 record Check(UUID userId, String accountName, String email, List<Conflict> conflicts, boolean incomplete, String message, String token) {
  public boolean requiresAcknowledgement() { return incomplete || !conflicts.isEmpty(); }
 }
 List<Check> inspect(UUID actor, List<UUID> userIds);
 default Check inspect(UUID actor, UUID userId) { return inspect(actor, List.of(userId)).getFirst(); }
 default void requireAcknowledged(UUID actor, UUID userId, String token) {
  var check = inspect(actor, userId);
  if (check.requiresAcknowledgement() && !Objects.equals(check.token(), token))
   throw new com.handsfree.be.exception.AppException(com.handsfree.be.exception.ErrorCode.IDENTITY_APPROVAL_WARNING);
 }
}
