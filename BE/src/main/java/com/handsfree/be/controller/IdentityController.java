package com.handsfree.be.controller;
import com.handsfree.be.base.ApiResponse;
import com.handsfree.be.service.IdentityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.http.*;
import java.util.UUID;

@RestController @RequestMapping("/api/v1") @RequiredArgsConstructor
public class IdentityController {
    private final IdentityService identity;
    private UUID id(Authentication a) { return UUID.fromString(a.getName()); }
    @PostMapping("/identity/requests")
    public ApiResponse<?> requestReview(Authentication a,@RequestBody(required=false) IdentityService.AppealRequest request) {
        return ApiResponse.success(200,"Đã gửi yêu cầu xét duyệt",identity.requestReview(id(a),request));
    }
    @GetMapping("/identity/requests/latest")
    public ApiResponse<?> latestAppeal(Authentication a) { return ApiResponse.success(200,"Yêu cầu gần nhất",identity.latestAppeal(id(a))); }
    @GetMapping("/identity/requests/{request}")
    public ApiResponse<?> appeal(Authentication a,@PathVariable UUID request) { return ApiResponse.success(200,"Chi tiết yêu cầu",identity.appeal(id(a),request)); }
    @GetMapping("/identity/requests/{request}/images/{kind}")
    public ResponseEntity<byte[]> appealImage(Authentication a,@PathVariable UUID request,@PathVariable String kind) { return image(identity.appealImage(id(a),request,kind)); }
    @GetMapping("/admin/identity-appeals")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> appeals(Authentication a,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="") String state,@RequestParam(defaultValue="") String search,@RequestParam(name="size", defaultValue="10") int size) {
        return ApiResponse.success(200,"Yêu cầu xét duyệt",identity.appeals(id(a),page,state,search,size));
    }
    @PostMapping("/admin/identity-appeals/{request}/claim")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> claim(Authentication a,@PathVariable UUID request) { return ApiResponse.success(200,"Đã nhận xử lý",identity.claimAppeal(id(a),request,false)); }
    @PostMapping("/admin/identity-appeals/{request}/release")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> release(Authentication a,@PathVariable UUID request) { return ApiResponse.success(200,"Đã huỷ nhận xử lý",identity.claimAppeal(id(a),request,true)); }
    @PostMapping("/admin/identity-appeals/{request}/review")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> resolveAppeal(Authentication a,@PathVariable UUID request,@RequestBody IdentityService.Review requestBody) {
        return ApiResponse.success(200,"Đã xử lý yêu cầu",identity.resolveAppeal(id(a),request,requestBody));
    }
    @GetMapping("/identity/eligibility")
    public ApiResponse<?> eligibility(Authentication a) {
        return ApiResponse.success(200, "Điều kiện đăng và nhận việc", identity.eligibility(id(a)));
    }
    @GetMapping("/identity/me")
    public ApiResponse<?> mine(Authentication a) { return ApiResponse.success(200, "Hồ sơ danh tính riêng tư", identity.mine(id(a))); }
    @GetMapping("/identity/me/selfie")
    public ResponseEntity<byte[]> ownSelfie(Authentication a) { return image(identity.ownSelfie(id(a))); }
    @GetMapping("/identity/me/images/{kind}")
    public ResponseEntity<byte[]> ownImage(Authentication a, @PathVariable String kind) { return image(identity.ownImage(id(a), kind)); }
    @PatchMapping("/admin/identities/{user}/document-number")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> correctDocument(Authentication a, @PathVariable UUID user, @RequestBody IdentityService.DocumentCorrection request) {
        return ApiResponse.success(200, "Đã cập nhật số CCCD", identity.correctDocument(id(a), user, request));
    }
    @GetMapping("/identity")
    public ApiResponse<?> status(Authentication a) { return ApiResponse.success(200, "Xác thực danh tính", identity.status(id(a))); }
    @PostMapping(value = "/identity", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<?> submit(Authentication a, @RequestPart("front") MultipartFile front, @RequestPart("back") MultipartFile back,
            @RequestPart("face") MultipartFile face, @RequestPart("video") MultipartFile video, @RequestParam("consent") boolean consent) {
        return ApiResponse.success(200, "Đã đối chiếu hồ sơ", identity.submit(id(a), front, back, face, video, consent));
    }
    @GetMapping({"/staff/identities", "/staff/identity-accounts"})
    public ApiResponse<?> list(Authentication a, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue="") String search, @RequestParam(defaultValue="") String state,@RequestParam(name="size", defaultValue="10") int size) {
        return ApiResponse.success(200, "Trạng thái xác thực", identity.list(id(a),page,search,state,size));
    }
    @PostMapping("/admin/identities/{user}/review")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> review(Authentication a, @PathVariable UUID user, @RequestBody IdentityService.Review request) {
        return ApiResponse.success(200, "Đã xử lý hồ sơ xác thực", identity.review(id(a), user, request));
    }
    @GetMapping("/admin/identities/{user}")
    public ApiResponse<?> dossier(Authentication a, @PathVariable UUID user) {
        return ApiResponse.success(200, "Hồ sơ xác thực", identity.dossier(id(a), user));
    }
    @GetMapping("/admin/identities/{user}/images/{kind}")
    public ResponseEntity<byte[]> image(Authentication a, @PathVariable UUID user, @PathVariable String kind) {
        return image(identity.adminImage(id(a), user, kind));
    }
    @GetMapping("/matches/{match}/counterpart-face")
    public ResponseEntity<byte[]> counterpart(Authentication a, @PathVariable UUID match) {
        return image(identity.counterpartFace(id(a), match));
    }
    private ResponseEntity<byte[]> image(byte[] data) {
        boolean illustration=data.length>=4&&data[0]=='<'&&data[1]=='s'&&data[2]=='v'&&data[3]=='g';
        return ResponseEntity.ok().contentType(illustration?MediaType.valueOf("image/svg+xml"):MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff").body(data);
    }
}
