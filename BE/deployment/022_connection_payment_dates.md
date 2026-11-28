# Chỉnh ngày thanh toán phí kết nối

> Các chức năng ADMIN sửa ngày giờ trong tài liệu này đã được gỡ. Xem [025_remove_admin_date_editing.md](025_remove_admin_date_editing.md). Schema/lịch sử đã lưu và các chức năng khác vẫn được giữ.


## Triển khai

1. Đảm bảo đã chạy `021_admin_dates_and_identity.sql` (có `wallet_entries.original_occurred_at`).
2. Chạy `022_connection_payment_dates.sql` trên đúng database/branch production trước khi triển khai backend mới. Script chỉ thêm cột lưu mốc gốc, có thể chạy lại.
3. Triển khai backend và frontend từ cùng commit.

Không cần sửa dữ liệu giao dịch cũ để bật chức năng này. Mốc gốc được lưu khi quản trị viên chỉnh ngày lần đầu; các lần sau vẫn giữ mốc gốc đó.

## Sử dụng và phạm vi đồng bộ

Vào **Quản lý kết nối → Chỉnh ngày thanh toán**. Chỉ ADMIN được gọi API GET/PATCH `/api/v1/admin/matches/{matchId}/payment-dates`. Nhập ngày giờ theo múi giờ nghiệp vụ (mặc định Việt Nam) và lý do.

| Sự kiện được sửa | Dữ liệu cập nhật cùng transaction |
| --- | --- |
| Người thuê trả phí | `connection_payments.consumer_paid_at` và `wallet_entries.occurred_at` của `CONNECT:<matchId>:<consumerId>` |
| Người nhận trả phí | `connection_payments.provider_paid_at` và `wallet_entries.occurred_at` của `CONNECT:<matchId>:<providerId>` |
| Hai bên đã hoàn tất thanh toán | `connection_payments.paid_at`, `job_matches.connection_succeeded_at`, `job_matches.chat_unlocked_at` đang có: lấy mốc thanh toán muộn hơn |
| Nạp tiền vào ví (chức năng đã có) | `wallet_topups.created_at`, `wallet_topups.credited_at` và bút toán `TOPUP:<orderCode>` |

Phí và nạp tiền là hai giao dịch riêng. Sửa ngày nạp tiền cập nhật biểu đồ tiền nạp; sửa ngày thu phí cập nhật doanh thu phí. Tổng tiền trọn đời và số dư ví không đổi.

Biểu đồ theo ngày, tháng và tổng 7 ngày gần nhất đọc trực tiếp `wallet_entries.occurred_at`, không có bảng tổng hợp/cache cần cập nhật riêng. Tổng 7 ngày gồm hôm nay và 6 ngày trước, kể cả qua ranh giới tháng. Dashboard lấy dữ liệu mới khi mở/lấy lại focus, bấm Làm mới hoặc theo chu kỳ 60 giây.

Ngày hoàn phí, lịch công việc, hạn thanh toán, ngày tạo matching, tin nhắn và thông báo là các sự kiện riêng nên không bị dời theo ngày thu phí. Từ bản bổ sung chỉnh ngày ở Sổ giao dịch ví, có thể sửa ngày ghi nhận khoản phí cũ đã hoàn; thao tác này giữ nguyên trạng thái đã hoàn và không mở lại kết nối. Không tạo khoản thanh toán mới, không đổi số tiền, số dư, trạng thái hoặc đánh dấu bên chưa trả thành đã trả. Xem thêm `023_ledger_dates_and_revenue.md`.

Khóa matching trước khi cập nhật, theo cùng thứ tự khóa của luồng thanh toán/hoàn phí. Khóa bút toán và kiểm tra chủ ví, loại và số tiền trước khi thay đổi. Nếu thiếu/sai bút toán hoặc dữ liệu đã bị chỉnh từ tab khác, toàn bộ thao tác bị từ chối/rollback. Nhật ký quản trị ghi mốc cũ/mới và lý do.

## Kiểm tra sau triển khai

1. Chọn matching có bút toán phí thật trong sổ ví; ghi lại ngày, số dư và doanh thu tháng hiện tại/tháng đích.
2. Chuyển một khoản phí sang tháng khác. Sổ ví và ngày trả phí tương ứng phải đổi; biểu đồ ngày/tháng cũ giảm đúng khoản đó, tháng mới tăng đúng khoản đó. Nếu qua ranh giới 7 ngày gần nhất, chỉ số này cũng đổi.
3. Khi cả hai bên đã trả, kiểm tra thời điểm kết nối thành công bằng ngày trả muộn hơn của hai bên. Số dư, số tiền, lịch công việc và hạn thanh toán phải giữ nguyên.
4. Sửa lần hai: các cột `original_*` phải giữ mốc ban đầu. Kiểm tra nhật ký có tên/email người sửa và lý do.
5. Mở cùng form ở hai tab, lưu tab thứ nhất rồi lưu tab thứ hai: tab thứ hai phải báo xung đột; bấm Tải lại ngày mới nhất để tiếp tục.
6. Ở bảng rộng, đặt chuột trong thẻ bảng (kể cả bộ lọc/phân trang): con lăn cuộn ngang. Ra ngoài thẻ bảng: cuộn dọc trang. Zoom Ctrl/con lăn và vuốt cảm ứng giữ hành vi trình duyệt.

## Kiểm tra tự động

- `AdminConnectionDateTest`: đồng bộ các bảng, giữ mốc gốc/số dư, chặn xung đột và tài khoản không có quyền; sửa phí cũ đã hoàn không mở lại kết nối.
- `OperatorListsHttpTest.transactionDateMovesFeeAcrossMonthlyAndSevenDayCharts`: kiểm tra doanh thu trước/sau khi di chuyển bút toán qua tháng và ngoài 7 ngày.
- DOM tests `admin-operations.test.cjs`, `horizontal-table-wheel.test.cjs`: gửi đúng hai mốc ngày và dữ liệu chống ghi đè, hành vi con lăn trong/ngoài bảng.

Trong môi trường thực hiện thay đổi, build frontend và DOM tests chạy được; Maven chưa chạy được vì không phân giải được `repo.maven.apache.org`. Cần chạy `./mvnw -Dtest=AdminConnectionDateTest,OperatorListsHttpTest test` ở môi trường có Maven Central.

ESLint các phần mới qua; kiểm tra rộng các file có sửa vẫn gặp lỗi `react-hooks/set-state-in-effect` và hai cảnh báo Fast Refresh đã có từ commit trước trong `OperatorUi.tsx` (đã đối chiếu với HEAD). Không thay đổi nghiệp vụ bộ lọc trong bản này.
