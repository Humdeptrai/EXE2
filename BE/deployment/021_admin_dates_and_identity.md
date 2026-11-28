# Ngày giao dịch và duyệt miễn xác thực hàng loạt

> Các chức năng ADMIN sửa ngày giờ trong tài liệu này đã được gỡ. Xem [025_remove_admin_date_editing.md](025_remove_admin_date_editing.md). Schema/lịch sử đã lưu và các chức năng khác vẫn được giữ.


Chạy `021_admin_dates_and_identity.sql` trên Neon trước khi deploy backend, sau đó deploy FE cùng phiên bản. Không tự sửa dữ liệu hay tự duyệt tài khoản khi chạy SQL.

## Chỉnh ngày nạp tiền

Admin → Đơn nạp tiền → đơn PAID → Chỉnh ngày giao dịch. Nhập ngày giờ theo múi giờ nghiệp vụ (mặc định Việt Nam) và lý do. Cho phép quá khứ và tương lai. Chỉ xử lý đơn đã cộng tiền có bút toán TOPUP khớp chủ tài khoản/số tiền.

Cập nhật createdAt/creditedAt của đơn nạp và occurredAt của bút toán TOPUP trong cùng transaction. Vì lịch sử user, danh sách admin và biểu đồ ngày/tháng đều dựa vào các trường này, tất cả tính theo ngày mới. Khi chuyển tháng, khoản nạp chuyển sang thống kê tháng mới. Các lần đọc tiếp theo/tải lại biểu đồ sẽ thấy kết quả. Tổng tiền toàn thời gian không thay đổi.

Lưu originalCreatedAt/originalCreditedAt/originalOccurredAt một lần trước lần sửa đầu để truy vết. Ngày tạo đơn gốc có thể xem ở chi tiết admin. Không thay đổi số tiền, balanceAfter, số dư ví, trạng thái PAID, mã payOS hoặc khóa chống cộng tiền lặp. BalanceAfter là số dư thực tế khi cộng tiền, không tính lại theo thứ tự ngày đã điều chỉnh. Đối soát PAID vẫn dựa vào creditedAt khác null và mã đơn như trước. Không sửa hạn thanh toán hoặc ngày của đơn đang chờ.

Khóa đơn rồi bút toán, kiểm tra expectedCreditedAt để chống ghi đè form cũ. Sửa lần hai vẫn giữ nguyên các mốc gốc của lần đầu. Ghi nhật ký TOPUP_DATE_CHANGE với ngày trước/sau, mã đơn, tài khoản và lý do.

## Duyệt miễn xác thực

Admin → Hồ sơ xác thực → Tài khoản chưa được duyệt. Bao gồm USER đang hoạt động chưa có hồ sơ VERIFIED đủ selfie/CCCD và chưa được cấp miễn xác thực, kể cả user chưa gửi hồ sơ. Không liệt kê STAFF/ADMIN hoặc tài khoản khóa.

Chọn từng tài khoản/cả trang hoặc duyệt toàn bộ kết quả tìm kiếm (gồm trang chưa mở). Có modal xác nhận số lượng/phạm vi và bắt buộc lý do. Duyệt toàn bộ xử lý từng lượt tối đa 100 tài khoản; quyền chỉ áp dụng cho tài khoản được tạo trước thời điểm tải danh sách. Nếu lỗi giữa chừng, những lượt đã commit được giữ và UI báo số lượng đã xử lý, có thể tải lại và duyệt phần còn lại.

Cờ users.identity_admin_approved chỉ miễn yêu cầu khuôn mặt/selfie/CCCD; không tạo ảnh, số CCCD hoặc kết quả sinh trắc học. Giữ các yêu cầu họ tên, SĐT hợp lệ, khu vực khi điều kiện matching đang bật, giữ phí kết nối, chặn tài khoản khóa như trước. Hồ sơ user hiển thị rõ “ADMIN đã duyệt miễn xác thực”, không tuyên bố đã đối chiếu giấy tờ. Các bước ảnh chưa làm vẫn giữ trạng thái thực tế. Thông báo IDENTITY_APPROVED dẫn về profile; nhật ký IDENTITY_ADMIN_EXEMPTION ghi từng tài khoản và lý do.

## Kiểm chứng

AdminOperationsTest: ngày cập nhật đồng bộ/giữ số tiền và mốc gốc/chống dữ liệu cũ/chặn đơn PENDING và quyền thường; duyệt batch chỉ cấp cờ miễn xác thực. MatchingRequirementsTest: miễn xác thực cho phép matching khi hồ sơ cơ bản đủ, không giả tạo verified/selfie/document flags.

FE/tests/admin-operations.test.cjs: form ngày có mốc chống ghi đè, xác nhận/lý do trước duyệt toàn bộ. Kiểm tra thêm phân quyền thật, thống kê và lịch sử hai phía trên môi trường đã deploy. API mới đều nằm dưới /api/v1/admin và kiểm tra ADMIN ở service.
