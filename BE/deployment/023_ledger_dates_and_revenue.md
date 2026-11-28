# Chỉnh ngày tại Sổ giao dịch ví và biểu đồ lũy kế

Không có SQL mới cho bản này. Database cần đã chạy SQL 021 và 022 trước đó. Triển khai cả backend và frontend cùng commit.

## Chỉnh ngày giờ

**Admin → Sổ giao dịch ví → Chỉnh ngày giờ**, nhập ngày giờ theo múi giờ hiển thị và lý do. GET/PATCH `/api/v1/admin/ledger/{entryId}/date` chỉ dành cho ADMIN.

| Loại giao dịch | Cập nhật cùng transaction |
| --- | --- |
| Nạp tiền | Bút toán ví, ngày tạo/cộng tiền của đơn nạp; ngày của phiếu đối soát admin nếu đơn được admin cộng thủ công |
| Phí kết nối | Bút toán của đúng bên trả phí, thời điểm trả phí tương ứng; khi đã trả đủ, thời điểm hoàn tất thanh toán/kết nối/chat đang có lấy ngày trả muộn hơn |
| Hoàn phí | Bút toán của đúng người được hoàn; ngày hoàn tất của đợt hoàn phí lấy thời điểm hoàn muộn nhất trong các bút toán thực tế của đợt đó |
| Admin cộng tiền trực tiếp | Bút toán ví và ngày ghi nhận phiếu cộng tiền tương ứng |

Không thay đổi số tiền, số dư hay trạng thái. Khoản phí đã hoàn vẫn có thể chỉnh ngày ghi nhận cũ, nhưng giữ nguyên đã hoàn/đã ngắt kết nối, không mở lại chat. Ngày thu phí và hoàn phí là hai sự kiện riêng. Lịch làm việc, hạn thanh toán và ngày gửi thông báo không bị dời theo.

Giữ `wallet_entries.original_occurred_at` từ lần sửa đầu, giữ các cột mốc gốc của khoản thu/đơn nạp, ghi nhật ký dễ đọc gồm người thực hiện, ngày cũ/mới và lý do. Khóa bản ghi cha trước bút toán theo cùng thứ tự của luồng thanh toán. Từ chối nếu thiếu chứng từ, chủ ví/số tiền không khớp, hoặc ngày đã bị sửa từ tab khác. Toàn bộ thay đổi rollback nếu có lỗi.

## Biểu đồ

- Cột: số tiền **riêng từng ngày** (phí thuần = thu − hoàn).
- Đường: **lũy kế từ đầu tháng**; điểm cuối bằng tổng tháng.
- Ví dụ tháng có 30.000đ, 25.000đ rồi ngày 28 thu 195.000đ và hoàn 10.000đ: cột ngày 28 = 185.000đ; điểm đường lũy kế = 240.000đ.
- Cột và đường dùng chung trục VNĐ, hỗ trợ giá trị âm. Chọn/rê chuột/bấm phím ở điểm hoặc chọn ngày để xem số tiền chính xác. Có bảng chi tiết mở rộng và tổng tháng để đối chiếu.
- Giao dịch được admin chuyển sang ngày tương lai vẫn được vẽ tại đúng ngày và cộng vào tổng tháng; ngày tương lai không có giao dịch không bị tự vẽ thành 0.
- Nút Tiền nạp vào ví dùng cùng cách trình bày; không cộng tiền nạp vào doanh thu phí kết nối.

## Kiểm tra

Frontend build thành công, ESLint các component/model thay đổi qua, DOM tests kiểm tra nút từ Sổ ví, chống lưu trùng, xung đột/tải lại, tỷ lệ cột/đường theo đúng số tiền, dữ liệu âm, tương lai và tổng tháng.

Đã bổ sung `AdminLedgerDateTest`, cập nhật `AdminOperationsTest`/`AdminConnectionDateTest`, và HTTP test `OperatorListsHttpTest.ledgerDateEndpointSynchronizesReceiptRejectsStaleFormsAndRequiresAdmin`. Maven tại môi trường thực hiện bị lỗi DNS `repo.maven.apache.org`, nên chưa xác nhận compile hoặc chạy được các test backend. Chạy tại môi trường có Maven Central:

```sh
./mvnw -Dtest=AdminLedgerDateTest,AdminOperationsTest,AdminConnectionDateTest,OperatorListsHttpTest test
```
