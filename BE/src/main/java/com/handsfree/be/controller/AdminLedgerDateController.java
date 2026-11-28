package com.handsfree.be.controller;

import com.handsfree.be.base.ApiResponse;
import com.handsfree.be.service.AdminLedgerDateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/ledger/{entryId}/date")
@RequiredArgsConstructor
public class AdminLedgerDateController {
    private final AdminLedgerDateService service;

    @GetMapping
    public ApiResponse<?> get(Authentication actor, @PathVariable UUID entryId) {
        return ApiResponse.success(200, "Ngày giao dịch ví", service.get(UUID.fromString(actor.getName()), entryId));
    }

    @PatchMapping
    public ApiResponse<?> update(Authentication actor, @PathVariable UUID entryId,
                                 @Valid @RequestBody AdminLedgerDateService.Change request) {
        return ApiResponse.success(200, "Đã cập nhật ngày giao dịch và thống kê",
                service.update(UUID.fromString(actor.getName()), entryId, request));
    }
}
