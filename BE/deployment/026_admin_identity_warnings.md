# Cảnh báo trùng danh tính khi ADMIN duyệt

Triển khai BE và FE cùng phiên bản. Không có migration SQL và không cần sửa face-worker.

- `GET /api/v1/admin/identities/{user}/approval-check`: chỉ ADMIN, trả kết quả đối chiếu và mã xác nhận theo phiên bản dữ liệu. Không trả số CCCD đầy đủ, ảnh, checkpoint hay vector khuôn mặt.
- Đối chiếu dữ liệu trong `identity_verifications`, `identity_submissions`, `identity_progress` và `identity_claims`, kể cả hồ sơ cũ chưa được xác thực hoặc bị từ chối. Không coi dữ liệu cùng tài khoản là một tài khoản trùng khác.
- Phân biệt trùng số CCCD, nghi trùng khuôn mặt và trùng ảnh CCCD; hiển thị tên, email và ID tài khoản liên quan. Khuôn mặt dùng embedding SFace đã lưu với ngưỡng `IDENTITY_DUPLICATE_FACE_THRESHOLD` hiện có; không gọi lại worker mỗi lượt duyệt.
- Thiếu CCCD / embedding hoặc ảnh cũ chưa có chỉ mục: cảnh báo chưa đủ dữ liệu, không kết luận hồ sơ không trùng. Có thể dùng chức năng lập chỉ mục danh tính cũ để bổ sung dữ liệu đối chiếu.
- Duyệt hồ sơ / yêu cầu xét duyệt: nếu có cảnh báo, phải đánh dấu xác nhận và gửi `warningToken`. Thiếu xác nhận hoặc dữ liệu đã đổi: HTTP 409, mã `40998`, không ghi nhận duyệt và không giải quyết yêu cầu.
- Duyệt hàng loạt: kiểm tra theo lô tối đa 100 tài khoản, giữ nguyên lựa chọn / tài khoản loại trừ. Khi có cảnh báo chưa xác nhận, phản hồi có `approved=0` và `warnings`; cả lô đó chưa được duyệt. Sau khi xem cảnh báo, gửi `warningTokens` theo ID tài khoản để tiếp tục. Mỗi lô tiếp theo có thể yêu cầu xác nhận riêng.
- ADMIN vẫn có quyền duyệt sau khi xem cảnh báo và ghi lý do. Không chuyển quyền sở hữu CCCD hoặc thu hồi xác thực của tài khoản khác. Thuật toán tự xác minh và điều kiện matching giữ nguyên.

Kiểm tra hồi quy gồm đối chiếu CCCD / khuôn mặt / cả hai, checkpoint chưa gửi đủ hồ sơ, dữ liệu cũ thiếu chỉ mục, tài khoản cùng lô bị trùng, xác nhận hết hiệu lực khi dữ liệu đổi, phân quyền và HTTP thực tế trên H2 độc lập. Kiểm tra UI gồm duyệt từng hồ sơ, duyệt hàng loạt, tên/email tài khoản liên quan và bắt buộc xác nhận cảnh báo.
