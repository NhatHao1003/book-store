# EcoBook — Chạy nhanh sau khi clone

Cần **JDK 21**, **Maven 3.6.3+**, **Node.js 20.19.x hoặc 22.12+**, **npm** và **MariaDB 11.8.9+**. MariaDB phải hỗ trợ `UUID` và `VECTOR(768)`. Các lệnh dưới đây dùng PowerShell; Linux/macOS dùng `npm` thay cho `npm.cmd`.

## 1. Clone và tạo database

```powershell
git clone https://github.com/NhatHao1003/book-store.git
cd book-store
```

Mở HeidiSQL, kết nối MariaDB, chọn **File → Load SQL file**, mở `backend/database.sql` rồi chạy toàn bộ file.

Chỉ chạy **một file SQL**, không cần chạy thêm migration/seed.


## 2. Copy cấu hình đã điền sẵn

Từ thư mục gốc project, chạy lệnh sau để copy toàn bộ cấu hình được cung cấp sang file backend tự nạp:

```powershell
Copy-Item backend/application-local.properties.example backend/application-local.properties
```

File nguồn đã điền cấu hình AI, email và SePay, đồng thời bật các chức năng này. Nếu đã có `application-local.properties` riêng cần giữ, không chạy lại lệnh copy vì sẽ ghi đè file đó.

Trong `backend/application-local.properties`, chỉ sửa `DB_USERNAME`, `DB_PASSWORD` cho khớp MariaDB trên máy giảng viên; giữ `DB_URL` nếu dùng database `ecobook_db` trên cổng 3306. Các khóa dịch vụ được cung cấp có thể dùng chung để trình diễn khi chúng còn hiệu lực và còn hạn mức; giảng viên không cần tự tạo lại khóa. Biến môi trường trong IDE/terminal có thể ghi đè cấu hình file, nên kiểm tra nếu ứng dụng không dùng đúng giá trị đã copy.

Database đã có `admin@gmail.com` và `customer@gmail.com`, mật khẩu chung `Ecobook@2026`; không cần cấu hình thêm `ADMIN_EMAIL`/`ADMIN_PASSWORD` hay đăng ký lại. Thông tin đăng nhập nằm ở mục 5.5.

## 3. Chạy backend
Trong IntelliJ IDEA, mở backend, chọn JDK 21 và đặt Working directory là thư mục `backend` trước khi Run dự án.

Hoặc có thể dùng cách sau:
Terminal thứ nhất, từ thư mục gốc project:

```powershell
cd backend
mvn clean spring-boot:run
```

## 4. Chạy frontend

Terminal thứ hai, từ thư mục gốc project:

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Mở **http://127.0.0.1:5173**. Frontend mặc định proxy API tới backend cổng **8080**.

SQL đã có sẵn đủ 84 vector `gemini-embedding-001`, mỗi vector 768 chiều, khớp nội dung của 84 sách đang bán. Sau khi nhập SQL, không cần chạy đồng bộ thủ công để dùng tìm kiếm ngữ nghĩa. Giữ `SEMANTIC_SEARCH_ENABLED=true` và API key Gemini còn hiệu lực: hệ thống vẫn gọi Gemini để tạo vector cho câu tìm kiếm. Nếu sửa nội dung hoặc thêm sách, hệ thống cập nhật vector qua sự kiện; có thể kiểm tra hoặc chạy lại đồng bộ tại `/admin/ai` khi cần.

## 5. Dùng domain ngrok cố định để thanh toán SePay

**Nếu chỉ chạy localhost và không có đường dẫn public nhận webhook, website sẽ không tự xác nhận thanh toán.** Phần này yêu cầu đã copy cấu hình tại bước 2 và bật SePay; nếu chỉ đặt hàng COD thì bỏ qua.

Dự án dùng domain cố định **https://defeat-city-childless.ngrok-free.dev** của tài khoản ngrok được cung cấp. Giảng viên chạy tunnel bằng cùng authtoken và domain, không cần vào dashboard SePay hoặc thay URL webhook mỗi lần chạy. Domain ngrok được gắn với tài khoản và giữ nguyên khi khởi động lại, theo [tài liệu ngrok](https://ngrok.com/docs/gateway/domains).

### 5.1. Cài ngrok một lần trên Windows

Nếu `ngrok version` đã chạy được, bỏ qua bước cài. Nếu chưa có, mở PowerShell:

```powershell
winget install ngrok -s msstore
```

Mở lại PowerShell sau khi cài. Không cần tải ZIP hoặc tự thêm PATH. Nếu máy không có winget, cài qua Microsoft Store theo [hướng dẫn ngrok](https://ngrok.com/download/windows). Không dùng gói `npx ngrok` đang gặp lỗi file thực thi trên Windows.

### 5.2. Chạy tunnel với domain và authtoken đã cung cấp

Giữ backend (8080) và frontend (5173) chạy. Mở terminal thứ ba, chạy nguyên lệnh dưới đây; không cần chạy riêng `config add-authtoken`:

```powershell
# Bước 1: Cài đặt ngrok (xong thì tắt mở lại Terminal - bỏ qua nếu đã có ngrok trên máy)
winget install ngrok -s msstore

# Bước 2: Lưu authtoken vào file cấu hình của máy mới (chỉ cần làm 1 lần)
ngrok config add-authtoken 3MBob6l4n4TibP1uGYK8foccMbq_4RejauYUPd6orSpQJt6j5

# Bước 3: Chạy tunnel với static domain của ecobook
ngrok http 5173 --url=defeat-city-childless.ngrok-free.dev

```

Lưu ý : lệnh chạy ngrok chỉ được phép chạy trên 1 máy duy nhất




### 5.4. Kiểm tra thanh toán và lưu ý localhost

Với kết nối API BIDV cá nhân này, QR phải dùng VA `96247ECOBOOK`: file cấu hình đang chạy cần có `app.payments.sepay.virtual-account=96247ECOBOOK`. `account-number=8940967371` vẫn là tài khoản chính để đối chiếu webhook. Khởi động lại backend sau khi sửa cấu hình và kiểm tra tài khoản nhận trên QR. SePay chỉ nhận thông báo tiền vào VA với kết nối này; chuyển thẳng vào tài khoản chính có thể nhận tiền nhưng không tạo webhook. Xem [hướng dẫn BIDV cá nhân của SePay](https://docs.sepay.vn/ket-noi-bidv.html).

Thầy cô và các bạn có thể tiếp tục dùng **http://127.0.0.1:5173** để đặt hàng và nhận xác nhận thanh toán, miễn là ngrok, frontend và backend vẫn chạy, đồng thời URL webhook SePay trỏ đúng tunnel (đã cấu hình sẵn endpoint trên sepay). Nếu chỉ chạy localhost mà không mở tunnel public thì tiền vẫn có thể chuyển thật nhưng đơn không tự cập nhật đã thanh toán được.


### 5.5 Login tài khoản để thực hiện demo nhanh

- Tài khoản admin: admin@gmail.com
- Tài khoản user: customer@gmail.com
- Mật khẩu chung: Ecobook@2026
