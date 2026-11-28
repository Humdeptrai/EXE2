# Gỡ chỉnh ngày giờ của quản trị và xóa nhật ký liên quan

Triển khai backend và frontend cùng bản mới, ưu tiên backend trước.

- Gỡ nút/form chỉnh lịch kết nối, ngày trả phí kết nối, ngày đơn nạp tiền và ngày giao dịch ví.
- Gỡ các controller/service cập nhật ngày giờ. Backend từ chối mọi request tới các route cũ `/admin/matches/*/schedule`, `/admin/matches/*/payment-dates`, `/admin/topups/*/date`, `/admin/ledger/*/date`, kể cả với ADMIN.
- Không ghi mới và không liệt kê bốn sự kiện `TOPUP_DATE_CHANGE`, `CONNECTION_DATE_CHANGE`, `LEDGER_DATE_CHANGE`, `MATCH_SCHEDULE_CHANGE` trong Nhật ký quản trị.
- Khi backend mới khởi động, `RetiredDateAuditCleanup` xóa vật lý các bản ghi `admin_audit` thuộc đúng bốn sự kiện trên trong một transaction. Chạy lại không gây tác động thêm nếu đã dọn xong. Không ghi sự kiện quản trị mới cho việc dọn này.
- Có thể chạy `025_remove_admin_date_editing.sql` trên Neon để dọn ngay trước khi deploy; nếu không chạy thủ công, backend mới sẽ tự dọn khi khởi động.

Giữ nguyên ngày giờ hiện có, ngày gốc `original_*`, số tiền, số dư, trạng thái và dữ liệu giao dịch. Không khôi phục ngày cũ và không xóa giao dịch, hồ sơ, thông báo lịch sử hoặc loại nhật ký khác. Các script schema cũ vẫn giữ vì entity còn dùng cột lưu lịch sử; không chạy lệnh DROP COLUMN.

Chỉnh thời hạn thanh toán/đánh giá trong cấu hình hệ thống vẫn là cấu hình chính sách, không phải chức năng sửa ngày giao dịch. Tìm kiếm theo tháng, xem ngày giờ, thống kê và biểu đồ vẫn hoạt động theo dữ liệu hiện có.

## Kiểm tra

- Giao diện Kết nối/Đơn nạp tiền/Sổ giao dịch ví không còn nút sửa ngày; Chi tiết và Hoàn phí vẫn hoạt động theo quyền cũ.
- API chỉnh ngày cũ bị từ chối với cả ADMIN; các API danh sách vẫn đọc bình thường.
- Dọn dữ liệu chỉ xóa bốn sự kiện đã ngừng dùng, giữ nguyên các nhật ký tài chính/quản trị khác và không đổi dữ liệu giao dịch.
- `AdminAuditPolicyTest` kiểm tra sự kiện đã bỏ không được lưu hay xuất hiện trong danh mục; `OperatorListsHttpTest` kiểm tra quyền/API và phạm vi xóa log.

Frontend build, lint phần sửa và 10 kiểm tra giao diện/mô hình đã qua. Đã thêm kiểm tra backend cho API bị chặn và xóa đúng phạm vi; Maven vẫn bị lỗi DNS `repo.maven.apache.org`, nên chưa xác nhận compile/chạy được test backend trong môi trường thực hiện.

Môi trường thực hiện chưa có kết nối trực tiếp tới Neon. Việc xóa log trên production diễn ra khi deploy/khởi động backend mới hoặc khi chạy SQL trên, không phải khi chỉ push code lên GitHub.
