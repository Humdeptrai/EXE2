package com.handsfree.be.controller;
import com.handsfree.be.service.AdminConnectionDateService;
import com.handsfree.be.base.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController @RequestMapping("/api/v1/admin/matches/{matchId}/payment-dates") @RequiredArgsConstructor
public class AdminConnectionDateController {
 private final AdminConnectionDateService service;
 @GetMapping public ApiResponse<?> get(Authentication a,@PathVariable UUID matchId){return ApiResponse.success(200,"Ngày thanh toán phí kết nối",service.get(UUID.fromString(a.getName()),matchId));}
 @PatchMapping public ApiResponse<?> update(Authentication a,@PathVariable UUID matchId,@Valid @RequestBody AdminConnectionDateService.Change r){return ApiResponse.success(200,"Đã cập nhật ngày thanh toán và thống kê",service.update(UUID.fromString(a.getName()),matchId,r));}
}
