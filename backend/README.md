# EcoBook backend

Hướng dẫn cài database, cấu hình, tài khoản và chạy toàn hệ thống nằm trong [README chung](../README.md).

Backend dùng Java 21, Spring Boot, Spring Security, JPA và MariaDB 11.8.9 trở lên. Frontend kết nối backend mặc định tại cổng 8080.

## Chạy ứng dụng

Từ thư mục gốc, copy cấu hình và sửa tài khoản MariaDB theo README chung. Trong IntelliJ IDEA, mở backend, chọn JDK 21 và Working directory là thư mục `backend`. Hoặc từ thư mục `backend` chạy:

```powershell
mvn clean spring-boot:run
```

Có thể dùng `powershell -ExecutionPolicy Bypass -File .\start.ps1`; script tìm Maven trong PATH hoặc bản đi kèm IntelliJ IDEA.

Sau khi khởi động: [Health](http://localhost:8080/actuator/health), [Swagger](http://localhost:8080/swagger-ui.html).

## Database

Cài mới chỉ chạy toàn bộ [database.sql](database.sql), không chạy thêm migration. Script tạo đầy đủ schema và dữ liệu cài sẵn; chạy lại sẽ xóa dữ liệu cũ.

Backend dùng `ddl-auto=validate` và không tự chạy SQL. Các ID số dùng `BIGINT`/Java `Long`, ngày giờ dùng `DATETIME(6)`/`LocalDateTime`.

Nếu database cũ còn cột ID kiểu `INT` hoặc ngày giờ kiểu `TIMESTAMP`, dừng backend, sao lưu rồi chạy [migration V14](src/main/resources/db/migration/V14__bigint_ids_local_datetime.sql) trên đúng database đã có schema đến V13. Không nhập lại `database.sql` để nâng cấp. DDL tự commit; nếu migration lỗi giữa chừng, khôi phục bản sao lưu trước khi thử lại.

## Tích hợp

Cấu hình riêng nằm trong `application-local.properties`, được nạp sau `application.properties`. SMTP dùng cho OTP đăng ký; AI dùng Gemini cho tìm kiếm và chatbot. File SQL đã kèm đủ 84 vector Gemini 768 chiều khớp nội dung 84 sách ACTIVE, không cần đồng bộ thủ công sau khi cài mới. API key Gemini vẫn cần còn hiệu lực để tạo vector truy vấn; `/admin/ai` dùng để kiểm tra hoặc đồng bộ lại khi dữ liệu sách thay đổi.

Thanh toán SePay nhận webhook ngân hàng tại `POST /api/payments/sepay/ipn`, xác thực `Authorization: Apikey <key>`. Hướng dẫn domain ngrok cố định và cách gửi lại webhook nằm trong README chung.
