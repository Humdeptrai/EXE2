# Hồ sơ minh hoạ cho tài khoản đã xác thực

Triển khai BE và FE cùng phiên bản. Không cần migration SQL, seed database hoặc sửa face-worker.

- Mọi tài khoản có trạng thái hiệu lực VERIFIED, gồm tài khoản được ADMIN duyệt không có hồ sơ, đều có nút Xem CCCD & khuôn mặt trong trang quản lý danh tính.
- Ưu tiên ảnh, tên và số CCCD đã lưu. Ảnh / số CCCD trong tiến trình xác minh dở dang cũng được giữ để hiển thị. Chỉ phần còn thiếu được bổ sung dữ liệu minh hoạ.
- Backend tạo ảnh SVG ổn định theo ID tài khoản: khuôn mặt minh hoạ, selfie mẫu, thẻ hồ sơ mặt trước / sau. Thẻ ghi rõ DEMO, không có giá trị sử dụng, không phải giấy tờ thật; mã DEMO theo UUID không phải số CCCD 12 chữ số.
- Không ghi mẫu vào identity_verifications, identity_submissions, identity_progress hoặc identity_claims. Không tạo embedding, kết quả PAD/liveness hoặc điểm so khớp giả. Dữ liệu này không tham gia phát hiện trùng danh tính và không thay đổi điều kiện matching.
- API /identity/me và /admin/identities/{id} trả demoFields để UI đánh dấu phần minh hoạ. Các cờ selfieVerified, documentConfirmed và selfieUploaded vẫn mô tả dữ liệu xác thực thật.
- Ảnh có mẫu chỉ phục vụ chủ tài khoản và ADMIN qua API ảnh riêng tư hiện có, no-store và nosniff. Mẫu SVG được trả đúng image/svg+xml; ảnh đã lưu vẫn giữ dữ liệu gốc.
- Người dùng chưa được xác thực không được tự động cấp ảnh mẫu. Khi đã có hồ sơ thật, dữ liệu thật được ưu tiên tự động.

Đã kiểm tra HTTP/JWT, quyền truy cập, không ghi đè bằng chứng, không tạo xung đột danh tính từ mẫu, kết hợp ảnh thật trong tiến trình với ảnh mẫu và xem/phóng to đủ bốn ảnh ở UI. Mẫu SVG được kiểm tra cú pháp XML và không có script / tài nguyên ngoài.
