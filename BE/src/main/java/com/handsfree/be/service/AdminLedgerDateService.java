package com.handsfree.be.service;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;

public interface AdminLedgerDateService {
    record Info(UUID id, String kind, BigDecimal amount, LocalDateTime transactionAt,
                Instant expectedOccurredAt, Instant originalOccurredAt, String timeZone) {}
    record Change(@NotNull LocalDateTime transactionAt, @NotNull Instant expectedOccurredAt,
                  @NotBlank @Size(max = 500) String reason) {}
    Info get(UUID actor, UUID entry);
    Info update(UUID actor, UUID entry, Change request);
}
