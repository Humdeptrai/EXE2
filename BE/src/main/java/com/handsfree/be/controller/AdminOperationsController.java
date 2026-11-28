package com.handsfree.be.controller;
import com.handsfree.be.service.AdminOperationsService;
import com.handsfree.be.base.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController @RequestMapping("/api/v1/admin") @RequiredArgsConstructor
public class AdminOperationsController {
 private final AdminOperationsService service;
 private UUID id(Authentication a){return UUID.fromString(a.getName());}
 @GetMapping("/topups/{order}/date") public ApiResponse<?> date(Authentication a,@PathVariable long order){return ApiResponse.success(200,"Ngày giao dịch",service.date(id(a),order));}
 @PatchMapping("/topups/{order}/date") public ApiResponse<?> date(Authentication a,@PathVariable long order,@Valid @RequestBody AdminOperationsService.DateRequest r){return ApiResponse.success(200,"Đã cập nhật ngày giao dịch và thống kê",service.changeDate(id(a),order,r));}
 @GetMapping("/identities/unapproved") public ApiResponse<?> pending(Authentication a,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,@RequestParam(defaultValue="") String search,@RequestParam(required=false) java.time.Instant cutoff){return ApiResponse.success(200,"Tài khoản chưa được duyệt",service.pending(id(a),page,size,search,cutoff));}
 @PostMapping({"/identities/approve-without-documents","/identities/approve-selection"}) public ApiResponse<?> approve(Authentication a,@Valid @RequestBody AdminOperationsService.ApprovalRequest r){return ApiResponse.success(200,"Đã duyệt xác thực tài khoản",service.approve(id(a),r));}
}
