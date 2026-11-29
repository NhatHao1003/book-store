# Thống kê cửa hàng

Admin mở **Thống kê cửa hàng** tại `/admin/statistics`. Trang **Thống kê hành vi** vẫn ở `/admin/analytics` và chỉ phản ánh sự kiện sử dụng, không làm nguồn báo cáo bán hàng.

## Nâng cấp database

Hibernate đang dùng `validate`, không tự chạy migration. Sau khi đã có V8/V9, chạy trên database đã chọn bằng MariaDB CLI từ thư mục gốc repository:

```sql
USE ecobook_db;
SOURCE backend/src/main/resources/db/migration/V10__store_statistics.sql;
```

V10 thêm `orders.completed_at`, index thống kê và điền ngày hoàn tất từ **mốc DELIVERED đầu tiên trong lịch sử trạng thái**. Đơn COD đã giao/đã trả tiền thiếu `paid_at` được điền cùng ngày hoàn tất. Không thay ngày thanh toán SePay đã ghi, không dùng ngày tạo đơn để giả làm ngày hoàn tất. Migration có thể chạy lại; không xóa hoặc tạo lại dữ liệu bán hàng. Cần sao lưu theo quy trình triển khai trước khi thay schema.

Đơn cũ không có đủ lịch sử sẽ tiếp tục thiếu ngày. Trang thống kê cảnh báo số đơn thiếu ngày trên **toàn cửa hàng**; đơn thiếu ngày hoàn tất bị loại khỏi doanh thu theo kỳ, đơn thiếu ngày thanh toán bị loại khỏi tiền thu theo kỳ. Hai số cảnh báo có thể cùng chứa một đơn. Không tự suy đoán ngày từ thời điểm cập nhật file/seed hoặc thời điểm chạy migration.

Database mới dùng `backend/scripts/bootstrap.sql` đã có V9 và V10. Script bootstrap chỉ dùng cho database mới vì script nền có reset dữ liệu. Database đang dùng chỉ chạy các migration còn thiếu, không chạy bootstrap.

## Cách tính

| Chỉ số | Nguồn và thời điểm |
|---|---|
| Doanh thu tiền sách | Tổng `subtotal - discount_amount` của đơn `DELIVERED` và `PAID`, theo `completed_at` |
| Đơn hoàn tất | Số đơn thỏa cùng điều kiện doanh thu |
| Số cuốn bán được | Tổng `order_items.quantity` của các đơn hoàn tất trong kỳ; không dùng `books.soldQuantity` |
| Giá trị đơn trung bình | Doanh thu tiền sách / số đơn hoàn tất, làm tròn 2 chữ số; kỳ không có đơn trả 0 |
| So sánh kỳ trước | Khoảng ngay trước ngày bắt đầu, cùng số ngày với kỳ hiện tại. Giá trị kỳ trước bằng 0 không hiển thị phần trăm vô hạn |
| Giảm giá/phí vận chuyển | Tổng từng trường của các đơn hoàn tất trong kỳ; phí thu khách không phải chi phí vận chuyển thực tế |
| Top sách | Group theo `book_id`, giảm dần số cuốn, tiền hàng trước giảm và cuối cùng ID tăng. Sách ngừng bán vẫn được giữ trong lịch sử bán |
| Tiền hàng của từng sách | Tổng `line_total` theo giá đã lưu ở đơn; **trước giảm giá cấp đơn, chưa gồm phí vận chuyển**. Không cộng nhầm thành doanh thu sau giảm |
| Tiền đã ghi nhận thanh toán | Tổng `total` của đơn PAID chưa hủy, theo `paid_at`, có cả phí vận chuyển và đơn SePay chưa giao. Có phân chia COD/SePay |
| Tình trạng đơn/tỷ lệ hủy | Trạng thái hiện tại của nhóm đơn **được tạo trong kỳ**; tỷ lệ hủy = đơn hủy / đơn tạo. Không phải số lần đổi trạng thái xảy ra trong kỳ |
| Đơn chưa trả tiền | Đơn được tạo trong kỳ, UNPAID, chưa hủy; gồm số đơn và tổng tiền |
| Cần xử lý | Số đơn PENDING được tạo quá 48 giờ tính tại lần tải báo cáo, trên toàn cửa hàng |
| Cảnh báo tồn | Hiển thị trong top sách nếu tồn hiện tại ≤5 cuốn; đây là ảnh chụp tồn hiện tại, không phải tồn cuối kỳ hoặc toàn bộ danh sách sách sắp hết |

Các kỳ ngày bao gồm ngày bắt đầu và kết thúc theo UTC+7; truy vấn dùng khoảng `[đầu ngày bắt đầu, đầu ngày sau kết thúc)` đổi sang UTC. Kỳ tối đa 366 ngày; top nhận 5 hoặc 10. Tất cả phép cộng tiền thực hiện tại database/backend bằng decimal; không cộng lại doanh thu theo giá sách hiện hành hoặc join nhân tiền đơn với số dòng hàng.

Khi Admin chuyển đơn sang DELIVERED, `completed_at` và lịch sử trạng thái dùng cùng thời điểm. Với COD, `paid_at` cũng được ghi tại thời điểm này; SePay giữ nguyên thời điểm thu tiền từ webhook. Gửi lại yêu cầu cùng trạng thái đích không đổi các mốc đã lưu.

API chỉ dành cho ADMIN: `GET /api/admin/statistics?from=2026-11-01&to=2026-11-30&top=5`, phản hồi `Cache-Control: no-store`. Nếu bỏ ngày kết thúc, mặc định hôm nay; bỏ ngày bắt đầu thì lấy 30 ngày kết thúc tại ngày đã chọn. Các truy vấn báo cáo nằm trong cùng giao dịch đọc repeatable-read. Không phụ thuộc tracking, Gemini hoặc SePay đang bật.

## Kiểm tra

- `StoreStatisticsApiTest`: quyền truy cập, dữ liệu rỗng, khoảng ngày/top sai, ranh giới UTC+7, ngày lưu qua JPA, đơn nhiều dòng/giảm giá, tiền thu khác doanh thu, sách đổi tên/ngừng bán, cảnh báo thiếu ngày.
- `StoreStatisticsMigrationTest`: backfill từ lịch sử, giữ ngày SePay, không giả ngày cho đơn thiếu bằng chứng và chạy lại không thay kết quả.
- `AdminOrderApiTest`: COD có ngày hoàn tất/thanh toán khớp lịch sử, thử lại không đổi thời điểm.
- `StoreStatisticsPage.test.tsx`: chặn Customer, bộ lọc, top, empty/error/retry, các nhãn tiền và cảnh báo dữ liệu cũ.

Không tính lợi nhuận, giá vốn, hoàn tiền/đổi trả hoặc chi phí giao hàng vì chưa có các nghiệp vụ và dữ liệu tương ứng. Chưa có xuất CSV hoặc phân tích voucher/khách quay lại trong bản này.

### Kết quả kiểm tra lần triển khai 28/11/2026

- Bộ backend chạy trên H2 trong bộ nhớ thành công; các bài tích hợp MariaDB opt-in không được bật. Có thêm kiểm thử tập trung sau đó để xác nhận SePay giữ ngày thu tiền khi hoàn tất giao hàng.
- Frontend: 29 tệp, 156 kiểm thử đều qua; TypeScript typecheck qua.
- Môi trường Windows chặn subprocess esbuild (`spawn EPERM`). Kiểm thử frontend dùng cấu hình tạm transpile TypeScript trong tiến trình; bản build Rollup kiểm tra cũng qua khi tắt minify và chuyển các define tương ứng trong cấu hình tạm. Không sửa cấu hình Vite hoặc dependency của dự án để né lỗi môi trường; chưa xác minh bản build tối ưu bằng lệnh chuẩn trên máy này.
- Chưa chạy V10 trên database bán hàng, chưa kiểm tra truy vấn/migration trên MariaDB thật. Chrome headless cũng bị môi trường chặn khởi chạy nên chưa kiểm tra ảnh/bố cục thực tế trong trình duyệt.
