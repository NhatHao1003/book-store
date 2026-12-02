# EcoBook — Chạy nhanh sau khi clone

Cần **JDK 21**, **Maven 3.6.3+**, **Node.js 20.19.x hoặc 22.12+**, **npm** và **MariaDB 11.8.9+**. MariaDB phải hỗ trợ `UUID` và `VECTOR(768)`. Các lệnh dưới đây dùng PowerShell; Linux/macOS dùng `npm` thay cho `npm.cmd`.

## 1. Clone và tạo database

```powershell
git clone https://github.com/NhatHao1003/book-store.git
cd book-store
```

Mở HeidiSQL, kết nối MariaDB, chọn **File → Load SQL file**, mở `backend/database.sql` rồi chạy toàn bộ file.

Chỉ chạy **một file SQL**, không cần chạy thêm migration/seed.


## 2. Cấu hình application.properties


Trong `backend/application-local.properties`, sửa `DB_USERNAME`, `DB_PASSWORD` cho khớp MariaDB trên máy; 

Truy cập https://docs.google.com/document/d/1cnGfJ9oSvluA_rslOWQ-NLuDo81ytNaLNN72YrD3gA8/edit?usp=sharing
Copy key và điền vào GEMINI_API_KEY (dòng 8) và AI_CHAT_API_KEY (dòng 14) thay cho <<APIKEY>>



Database đã có `admin@gmail.com` và `customer@gmail.com`, mật khẩu chung `Ecobook@2026`; không cần cấu hình thêm `ADMIN_EMAIL`/`ADMIN_PASSWORD` hay đăng ký lại. Thông tin đăng nhập nằm ở mục 5.5.

## 3. Chạy backend
Trong IntelliJ IDEA, mở backend, chọn JDK 21 và đặt Working directory là thư mục `backend` trước khi Run dự án.

## 4. Chạy frontend

Terminal thứ hai, từ thư mục gốc project:

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Mở **http://127.0.0.1:5173**. Frontend mặc định proxy API tới backend cổng **8080**.


## 5. Dùng domain ngrok cố định để thanh toán SePay

**Nếu chỉ chạy localhost và không có đường dẫn public nhận webhook, website sẽ không tự xác nhận thanh toán.** Phần này yêu cầu đã copy cấu hình tại bước 2 và bật SePay; nếu chỉ đặt hàng COD thì bỏ qua.

Dự án dùng domain cố định **https://defeat-city-childless.ngrok-free.dev** của tài khoản ngrok được cung cấp. Domain ngrok được gắn với tài khoản và giữ nguyên khi khởi động lại, theo [tài liệu ngrok](https://ngrok.com/docs/gateway/domains).

### 5.1. Cài ngrok một lần trên Windows

1. Vào [trang tải ngrok cho Windows](https://ngrok.com/download/windows), chọn **Download** để tải file ZIP.
2. Nhấp phải file ZIP → **Extract All…** để giải nén.
3. Mở thư mục chứa `ngrok.exe`, gõ `powershell` vào thanh địa chỉ File Explorer rồi nhấn **Enter**. Chạy các lệnh ở mục 5.2 ngay trong cửa sổ này; không cần thêm PATH.

### 5.2. Chạy tunnel với domain và authtoken đã cung cấp

Giữ backend (8080) và frontend (5173) chạy. Trong PowerShell vừa mở tại thư mục chứa `ngrok.exe`, chạy lần lượt:

```powershell
# Lưu authtoken vào máy (chỉ cần làm 1 lần)
.\ngrok.exe config add-authtoken 3MBob6l4n4TibP1uGYK8foccMbq_4RejauYUPd6orSpQJt6j5

# Chạy tunnel (chạy lại mỗi lần demo)
.\ngrok.exe http 5173 --url=defeat-city-childless.ngrok-free.dev

```

Giữ cửa sổ PowerShell này mở trong lúc demo; nhấn **Ctrl+C** khi muốn dừng tunnel. Chỉ chạy tunnel bằng tài khoản được cung cấp trên một máy tại một thời điểm.




### 5.4. Kiểm tra thanh toán và lưu ý localhost

Với kết nối API BIDV cá nhân này, QR phải dùng VA `96247ECOBOOK`: file cấu hình đang chạy cần có `app.payments.sepay.virtual-account=96247ECOBOOK`. `account-number=8940967371` vẫn là tài khoản chính để đối chiếu webhook. Khởi động lại backend sau khi sửa cấu hình và kiểm tra tài khoản nhận trên QR. SePay chỉ nhận thông báo tiền vào VA với kết nối này; chuyển thẳng vào tài khoản chính có thể nhận tiền nhưng không tạo webhook. Xem [hướng dẫn BIDV cá nhân của SePay](https://docs.sepay.vn/ket-noi-bidv.html).

Thầy cô và các bạn có thể tiếp tục dùng **http://127.0.0.1:5173** để đặt hàng và nhận xác nhận thanh toán, miễn là ngrok, frontend và backend vẫn chạy, đồng thời URL webhook SePay trỏ đúng tunnel (đã cấu hình sẵn endpoint trên sepay). Nếu chỉ chạy localhost mà không mở tunnel public thì tiền vẫn có thể chuyển thật nhưng đơn không tự cập nhật đã thanh toán được.


### 5.5 Login tài khoản để thực hiện demo nhanh

- Tài khoản admin: admin@gmail.com
- Tài khoản user: customer@gmail.com
- Mật khẩu chung: Ecobook@2026
