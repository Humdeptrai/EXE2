package com.handsfree.be.service;
import java.time.*;
import java.util.UUID;
import jakarta.validation.constraints.*;
public interface AdminConnectionDateService {
 record Info(UUID matchId,LocalDateTime consumerAt,LocalDateTime providerAt,Instant expectedConsumerAt,Instant expectedProviderAt,String timeZone) {}
 record Change(LocalDateTime consumerAt,LocalDateTime providerAt,Instant expectedConsumerAt,Instant expectedProviderAt,@NotBlank @Size(max=500) String reason) {}
 Info get(UUID actor,UUID match);
 Info update(UUID actor,UUID match,Change request);
}
