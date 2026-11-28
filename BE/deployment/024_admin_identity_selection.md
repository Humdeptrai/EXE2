# ADMIN duyệt xác thực và chọn tất cả có loại trừ

Không có SQL mới. Cần cột `users.identity_admin_approved` của SQL 021 đã triển khai trước đó. Triển khai **backend trước, frontend sau**.

## Trạng thái xác thực

- Tài khoản có cờ ADMIN phê duyệt được tính là `VERIFIED` trong eligibility, trạng thái cá nhân, hồ sơ cá nhân và danh sách xác thực của quản trị. Có nguồn `adminApproved=true` và lý do ADMIN phê duyệt.
- Mục Tất cả hồ sơ xác thực liệt kê **toàn bộ tài khoản**, gồm cả người chưa có bản ghi quét/CCCD. Người chưa được duyệt/chưa gửi hồ sơ hiện `NOT_SUBMITTED`; người có cờ ADMIN phê duyệt hiện `VERIFIED`. Bộ lọc và tổng phân trang dùng trạng thái hiệu lực; hồ sơ cũ REJECTED/REVIEW_REQUIRED của tài khoản đã được ADMIN duyệt không làm tài khoản quay lại nhóm chưa xác thực.
- Không sửa kết quả quét cũ, không tạo ảnh, không đánh dấu selfie/CCCD đã đối chiếu nếu chưa thực hiện, không chiếm quyền định danh hay tạo bằng chứng sinh trắc học. Phần duyệt là nguồn xác thực riêng.
- Người dùng được tính đã hoàn thành yêu cầu xác thực trong tiến độ hồ sơ; thông tin cá nhân bắt buộc, phí và điều kiện matching khác vẫn theo chính sách hiện tại. Trạng thái đối tác chỉ hiện sau khi đã mở liên hệ theo luồng trả phí cũ.
- Mục Tất cả hồ sơ xác thực hiển thị nguồn ADMIN và cho xem thông tin duyệt. Tài khoản chưa có hồ sơ quét không hiển thị nút mở ảnh không tồn tại.

## Chọn và duyệt

1. **Chọn tất cả** chỉ chọn toàn bộ kết quả tìm kiếm, gồm các trang chưa mở; không gọi API duyệt.
2. Bỏ tích những tài khoản cần loại trừ. Lựa chọn và loại trừ giữ nguyên khi chuyển trang. Checkbox đầu bảng chỉ tác động trang hiện tại.
3. Bấm **Duyệt N đã chọn**, kiểm tra nội dung xác nhận, nhập lý do rồi xác nhận.
4. Tìm kiếm/làm mới xóa lựa chọn cũ. Có thể Bỏ chọn tất cả để chọn lại thủ công. Lựa chọn thủ công giữ qua các trang, tối đa 100 tài khoản/lượt; chọn toàn bộ dùng danh sách loại trừ tối đa 10.000 ID.

Danh sách được chốt theo `cutoff` từ server tại thời điểm chọn tất cả. GET `/admin/identities/unapproved?cutoff=...` giữ cùng phạm vi qua các trang. POST `/admin/identities/approve-selection` nhận `all`, `userIds`, `excludedUserIds`, `search`, `cutoff`, `reason`. Backend loại trừ ID trước khi phân lô, trước khóa tài khoản và trong phép đếm phần còn lại; mỗi lô tối đa 100 tài khoản. Các tài khoản đăng ký sau cutoff không bị duyệt.

Route duyệt mới giúp frontend mới không gửi yêu cầu có loại trừ tới endpoint cũ của backend đang triển khai dở rồi bị bỏ qua danh sách loại trừ. Route `/approve-without-documents` vẫn giữ tương thích cho client cũ. Thông báo và nhật ký chỉ ghi khi tài khoản thực sự chuyển sang ADMIN đã duyệt.

Frontend lấy danh sách đầy đủ qua GET `/staff/identity-accounts` thay vì âm thầm nhận danh sách hồ sơ cũ khi frontend đã cập nhật nhưng backend chưa cập nhật. Alias GET `/staff/identities` vẫn được giữ. Khi triển khai cần cập nhật backend trước; chỉ cập nhật Vercel không thể thay đổi nguồn dữ liệu từ Render.

Ví dụ có 99 tài khoản nhưng chỉ 6 bản ghi quét: Tất cả vẫn phải hiện 99 tài khoản. Tài khoản có cờ ADMIN đã duyệt được lọc vào Đã xác thực; tài khoản chưa được duyệt giữ đúng Chưa gửi/Chưa đạt. Không tự động duyệt cả 99 chỉ vì tổng tài khoản bằng 99.

## Kiểm tra

- DOM: chọn tất cả không gửi POST; bỏ chọn qua nhiều trang; loại trừ/cutoff không đổi qua nhiều lô; yêu cầu lý do; cập nhật lại danh sách sau duyệt; tài khoản chưa có ảnh vẫn hiển thị Đã xác thực và xem thông tin duyệt.
- Backend: bổ sung test loại trừ không bao giờ bị khóa/duyệt; HTTP test chọn cohort trừ một tài khoản, bỏ qua đăng ký mới và lọc VERIFIED đúng cho tài khoản chưa quét; giữ raw scan cũ và các cờ sinh trắc học đúng thực tế.
- Hồi quy HTTP với 99 tài khoản/6 bản ghi quét: đủ 99 kết quả, bộ lọc VERIFIED/REJECTED/NOT_SUBMITTED có tổng đúng; duyệt tài khoản từng bị từ chối chuyển trạng thái hiệu lực thành VERIFIED mà không làm mất lịch sử quét. DOM test kiểm tra trang size=100 hiển thị đủ 99 dòng qua endpoint đầy đủ.
- Maven tại môi trường thực hiện vẫn lỗi DNS `repo.maven.apache.org`; chưa xác nhận compile/chạy test backend. Chạy `./mvnw -Dtest=AdminOperationsTest,MatchingRequirementsTest,IdentityFrontNameTest,OperatorListsHttpTest test` tại môi trường có Maven Central.
