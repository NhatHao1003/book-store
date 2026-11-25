# Giỏ hàng khách và tài khoản

## Cài đặt/nâng cấp

Backend vẫn dùng SQL migration thủ công, không có Flyway và không tự tạo schema khi chạy ứng dụng.

Máy mới, mở MariaDB CLI từ thư mục gốc repository với UTF-8 và tùy chọn --abort-source-on-error rồi chạy:

```sql
-- CẢNH BÁO: reset ecobook_db. Chỉ chạy khi dựng database mới có thể xóa.
SOURCE backend/scripts/bootstrap.sql;
```

Script dùng backend/database.sql làm baseline rồi V2 (Gemini vector), V3 (tracking), V4 (review schema), V5 (cart schema), V6 (customer_accounts.sql), V7 (book_reviews.sql). Kết quả mẫu mới: 84 sách, 27 tài khoản (2 baseline + 25 tài khoản thiếu), 26 review. Tài khoản demo bị khóa, không có mật khẩu đăng nhập; đăng ký CUSTOMER mới qua UI để sử dụng.

Database đã có dữ liệu: dừng ghi, backup rồi chạy V5__persistent_carts.sql trước khi chạy backend mới. V6/V7 chỉ thêm dữ liệu mẫu nếu muốn: V6 trước V7, sau V4. Chúng không ghi đè account/review cũ; đọc kết quả báo cáo ID/email không khớp. Không chạy bootstrap.sql hoặc database.sql để nâng cấp DB thật. Không nhập trực tiếp bản export book_reviews.sql vì nó có CREATE TABLE và ID review cố định. Không cần chạy thêm book_reviews_demo.sql khi đã dùng V6/V7.

## Lưu và gộp

- Khách: localStorage `ecobook-guest-cart:v1`, chỉ bookId/quantity. F5 hoặc backend restart không xóa giỏ; xóa site data hoặc đổi origin thì không thấy giỏ cũ.
- Tài khoản: một carts mỗi account, các dòng cart_items; không phụ thuộc cookie session và dùng được trên thiết bị khác sau đăng nhập.
- Sau CUSTOMER login/register: gửi snapshot khách cùng mergeKey. Sách trùng cộng số lượng khi đủ kho; vượt kho/giới hạn/ngừng bán thì bỏ phần khách của riêng sách đó, không thay số lượng tài khoản và có thông báo.
- Xác nhận thành công mới xóa local. Lỗi mạng giữ pending key để thử lại; receipt trong DB ngăn cộng hai lần kể cả mất response sau commit. Không dùng key mới để thử lại snapshot cũ.
- ADMIN không gộp giỏ khách. Logout không xóa giỏ tài khoản và không chép giỏ tài khoản về local.
- Giới hạn: 100 đầu sách, 1..999 cuốn mỗi đầu sách. Thêm giỏ không giữ hàng. Checkout kiểm tra lại toàn bộ kho, giá và mã; lỗi giữ giỏ, thành công xóa giỏ trong cùng transaction tạo đơn.
- Request lấy dữ liệu không tạo CART_ADD; gộp không tạo thêm hành vi giả. Recommendations được tải lại sau thêm/gộp/checkout; thứ hạng có thể vẫn giống nhau nếu điểm không đổi.

## Lưu ý chuyển phiên bản và kiểm tra

Giỏ cũ chỉ nằm trong HttpSession không tự chuyển sang phiên bản mới; cần hoàn tất hoặc ghi lại trước khi restart để nâng cấp. Không mất dữ liệu account/order/review khi chỉ chạy V5. Xóa localStorage không thu hồi chứng từ merge đã commit.

Kiểm tra thủ công: khách thêm sách → F5 → đăng nhập → kiểm tra giỏ; tạo tình huống tổng hai giỏ vượt kho; tắt mạng lúc gộp rồi thử lại; thêm/mua rồi retry đơn cũ; logout/đổi tài khoản; restart backend và truy cập giỏ tài khoản. Ghi localStorage có thể bị trình duyệt chặn; giao diện phải báo lỗi thay vì hứa lưu bền. Đồng thời sửa giỏ khách ở nhiều tab không có transaction như database; khi phát hiện revision đổi sẽ yêu cầu xử lý xung đột.
