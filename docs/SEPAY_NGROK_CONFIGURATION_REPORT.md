# BÁO CÁO KỸ THUẬT: CẤU HÌNH NGROK & TÍCH HỢP SEPAY WEBHOOKS
**Dự án:** Hệ thống Bán sách Trực tuyến EcoBook (WWW - Java Spring Boot 3.x & React Vite)  
**Ngày thực hiện:** 26/11/2026  
**Môi trường:** Windows 11, Java 21, Spring Boot 3.5.13, Vite 7 (React 19), MariaDB 11.8.9, Ngrok 3.39.11  

---

## 1. MỤC TIÊU VÀ BỐI CẢNH KIẾN TRÚC

> **Kết quả kiểm tra thực tế 26/11/2026:** Đơn 10 tổng 40.000đ đã có giao dịch SePay `102748321`. Ngrok nhận POST `/api/payments/sepay/ipn`, backend trả HTTP 201. Payload có `content=ECO10`, `code=null`, đúng VA `96247ECOBOOK`. DB lưu receipt `REVIEW_REQUIRED / UNRECOGNIZED_PAYMENT_CODE`, còn order UNPAID. Vì vậy đường truyền đã hoạt động; vướng ở nhận diện mã đơn, không phải chuyển trang frontend. Đã bổ sung cách nhận nội dung chính xác ECO<id> khi code rỗng và xử lý lại receipt lỗi mã nếu SePay replay đúng chứng từ gốc. Cần restart backend rồi gửi lại webhook cũ, không chuyển tiền thêm.

> Các cổng trong báo cáo đã sửa về 8080. Key trong ví dụ đã được ẩn; cấu hình sandbox/ipn-secret không thuộc luồng Webhooks hiện tại đã bỏ khỏi ví dụ.

> **Đã nghiệm thu giao dịch này:** Sau khi chủ tài khoản restart backend mới, replay nguyên webhook SePay `102748321` qua ngrok thành công. Truy vấn DB chỉ đọc xác nhận order 10 `PAID`, total `40000.00`, paid_at có giá trị; receipt cũ chuyển `APPLIED`, order_id=10, reason=null. Không tạo giao dịch ngân hàng mới hoặc UPDATE SQL thủ công. Frontend cần bấm Kiểm tra lại/F5 nếu đã hết 5 phút polling; PAID hiển thị tại chính URL checkout hiện tại.

### Nhận diện mã thanh toán trên SePay

Vào Cấu hình Công ty → Cấu hình chung → Cấu trúc mã thanh toán, bật nhận diện và thêm mẫu đang hoạt động: tiền tố `ECO`, hậu tố số nguyên, tối thiểu 1/tối đa 19 chữ số. Lưu cấu hình. “Lọc theo mã thanh toán” ở webhook là bộ lọc gửi, không thay thế việc khai báo mẫu trích code. Để trống bộ lọc không tự làm code có giá trị.

Backend dự phòng chỉ nhận `content` là toàn bộ mã như `ECO10` (cho phép khoảng trắng hai đầu); không dò bằng contains hoặc đoán từ chuỗi có nhiều mã. Receipt đã APPLIED không xử lý lần hai; receipt lỗi tiền/tài khoản/VA vẫn cần đối soát riêng. HTTP 201 chỉ xác nhận đã nhận/lưu thông báo, không khẳng định giao dịch khớp đơn.

Giao diện hiện tại ở sẵn `/checkout/success?order=10`: khi API trả PAID sẽ ẩn QR và đổi tiêu đề thành “Đã thanh toán” trên chính trang này, không có redirect sang route khác.

Trong quá trình phát triển ứng dụng phân tán (Distributed System) ở môi trường cục bộ (Localhost), việc tích hợp bên thứ ba (Third-Party Payment Service) gặp phải rào cản: **Dịch vụ thanh toán bên ngoài (SePay) không thể gửi Webhook/IPN về địa chỉ `localhost:8080` hoặc `127.0.0.1` của máy cá nhân nằm sau NAT/Firewall.**

### 🎯 Mục tiêu đã đạt được:
1. Thiết lập **đường hầm an toàn (Secure Tunnel)** bằng Ngrok với tên miền tĩnh cố định (Static Domain) đạt chuẩn HTTPS.
2. Tối ưu hóa Topology mạng: Sử dụng **duy nhất 1 cổng Tunnel** vào Frontend Vite (`5173`) kết hợp tính năng **Reverse Proxy** (`/api` -> `8080`), triệt tiêu 100% rủi ro lỗi CORS và tiết kiệm tài nguyên.
3. Cấu hình bảo mật **DNS Rebinding Protection** trên Vite 7 (`server.allowedHosts`).
4. Thiết lập thành công **SePay Bank Transfer Webhooks (Gói Cá nhân 0 đồng)** liên kết trực tiếp ngân hàng, xác thực an toàn thông qua `API Key`.

---

## 2. TỔNG QUAN KIẾN TRÚC MẠNG & LUỒNG DỮ LIỆU

```mermaid
sequenceDiagram
    autonumber
    actor User as Khách hàng / Trình duyệt
    participant Ngrok as Ngrok Static Tunnel (HTTPS)
    participant Vite as Vite Dev Server (Port 5173)
    participant Spring as Spring Boot Backend (Port 8080)
    participant DB as MariaDB (ecobook_db)
    participant SePay as SePay System / Ngân hàng

    Note over User,Vite: 1. Khách đặt hàng và lấy mã QR
    User->>Ngrok: Truy cập https://defeat-city-childless.ngrok-free.dev
    Ngrok->>Vite: Chuyển tiếp HTTP traffic về 127.0.0.1:5173
    User->>Vite: Gửi POST /api/orders (Tạo đơn hàng SEPAY)
    Vite->>Spring: Proxy ngầm chuyển tiếp /api/orders sang localhost:8080
    Spring->>DB: Khóa cart, tạo đơn PENDING / UNPAID
    Spring-->>User: Trả về thông tin đơn hàng & VietQR động
    
    Note over User,SePay: 2. Thanh toán ngân hàng
    User->>SePay: Quét mã QR chuyển khoản thật vào tài khoản ngân hàng
    
    Note over SePay,Spring: 3. Thông báo biến động số dư (Webhook IPN)
    SePay->>Ngrok: POST https://defeat-city-childless.ngrok-free.dev/api/payments/sepay/ipn
    Note right of SePay: Header: Authorization: Apikey <SECRET_KEY>
    Ngrok->>Vite: Chuyển tiếp POST tới cổng 5173
    Vite->>Spring: Proxy chuyển tiếp tới localhost:8080
    Spring->>Spring: 1. Xác thực API Key (Constant-time check)<br/>2. Kiểm tra Idempotency (Chống trùng giao dịch)<br/>3. Khóa dòng đơn hàng (Pessimistic Lock)
    Spring->>DB: Ghi sổ cái payment_receipts & Đổi đơn hàng sang PAID
    Spring-->>SePay: HTTP 200/201 (Xác nhận thành công để ngừng retry)
    
    Note over User,Spring: 4. Đồng bộ kết quả giao diện
    User->>Spring: Polling GET /api/orders/{id} mỗi 3 giây
    Spring-->>User: Trả về paymentStatus: "PAID"
    User->>User: Hiển thị trạng thái "Thanh toán thành công!"
```

---

## 3. CHI TIẾT CÁC BƯỚC ĐÃ CẤU HÌNH THỰC TẾ

### 3.1. Cấu hình Ngrok Tunnel
* **Phiên bản:** Ngrok agent `v3.39.11-msix-stable` (Asia Pacific - ap).
* **Authtoken:** Đã liên kết tài khoản định danh qua:
  ```powershell
  ngrok config add-authtoken <TOKEN_CỦA_TÀI_KHOẢN>
  ```
* **Tên miền tĩnh (Static Domain):** Được cấp phát cố định vĩnh viễn:
  ```text
  https://defeat-city-childless.ngrok-free.dev
  ```
* **Lệnh khởi chạy Tunnel chuẩn xác:**
  ```powershell
  ngrok http http://127.0.0.1:5173 --url 'https://defeat-city-childless.ngrok-free.dev'
  ```
  *(Trỏ thẳng vào cổng 5173 của Frontend để Vite đảm nhiệm vai trò Gateway duy nhất)*.

---

### 3.2. Cấu hình Frontend Vite (`frontend/vite.config.ts`)
Khi truy cập qua tên miền Ngrok, Vite mặc định chặn với lỗi `Blocked request. This host is not allowed (DNS Rebinding Protection)`. Chúng tôi đã xử lý dứt điểm:

```typescript
import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const target = loadEnv(mode, '.', 'API_').API_PROXY_TARGET || 'http://localhost:8080';
  return {
    plugins: [react()],
    server: {
      // Cho phép domain Ngrok và localhost truy cập
      allowedHosts: ['.ngrok-free.dev', '.ngrok-free.app', 'localhost'],
      proxy: {
        '/api': target,
        '/files': target,
      },
    },
  };
});
```

---

### 3.3. Cấu hình SePay Webhooks trên Dashboard (`my.sepay.vn`)
Chúng tôi lựa chọn phương án **Webhooks Ngân hàng Cá nhân (0 đồng chi phí)** để sát với thực tế vận hành tại Việt Nam:

1. **Liên kết Ngân hàng:**
   * Ngân hàng thụ hưởng: Đã liên kết tài khoản ngân hàng cá nhân với trạng thái *Đang hoạt động*.
   * BIDV cá nhân kết nối API bắt buộc nhận qua VA. QR dùng VA 96247ECOBOOK; webhook đối chiếu cả tài khoản chính và subAccount.
2. **Thiết lập Webhook:**
   * **URL nhận webhook:** `https://defeat-city-childless.ngrok-free.dev/api/payments/sepay/ipn`
   * **Loại giao dịch:** `Tiền vào` (Chỉ lắng nghe khi có tiền chuyển đến).
   * **Định dạng dữ liệu:** `JSON (application/json)`.
   * **Tự động gửi lại (Auto-Retry):** BẬT (Thử lại tối đa 7 lần nếu server gặp sự cố mạng).
   * **Tài khoản & Bộ lọc:**
     * `Dùng để xác thực thanh toán`: BẬT.
     * `Lọc theo mã thanh toán`: ĐỂ TRỐNG (Để Backend tự xử lý đối chiếu mã đơn trong CSDL, tránh rủi ro SePay nuốt mất webhook do cấu hình sai tiền tố).
   * **Phương thức bảo mật (Authentication):**
     * Chọn loại: **`API Key`**.
     * Chuỗi Secret Key: Đã thiết lập mã bí mật nội bộ.
     * Cơ chế Header gửi đi: `Authorization: Apikey <API_KEY_CỦA_BẠN>`.

---

### 3.4. Cấu hình Backend Spring Boot 3.x

1. **Phân tách 3 tầng cấu hình bảo mật:**
   * `application.yml`: Khai báo blueprint và schema cho `app.payments.sepay.*`.
   * `application.properties`: Cấu hình nền tảng của dự án (được Git theo dõi).
   * `application-local.properties`: **Chứa các Secret Key nhạy cảm thật**, được cấu hình `.gitignore` triệt để không bao giờ bị lộ ra ngoài source control.
2. **Cấu hình `backend/application-local.properties`:**
   ```properties
   # Bật module thanh toán SePay
   app.payments.sepay.enabled=true

   # Khóa bí mật khớp 100% với cấu hình trên SePay Dashboard
   app.payments.sepay.webhook-api-key=<KEY_GIONG_CAU_HINH_WEBHOOK>

   # Thông tin tài khoản ngân hàng nhận tiền
   app.payments.sepay.bank-code=BIDV
   app.payments.sepay.gateway=BIDV
   app.payments.sepay.account-number=<SO_TAI_KHOAN_CHINH>
   app.payments.sepay.virtual-account=96247ECOBOOK
   app.payments.sepay.account-name=NGUYEN PHUONG NHAT HAO

   # Tên miền Public và CORS
   app.allowed-origins=https://defeat-city-childless.ngrok-free.dev,http://localhost:5173,http://127.0.0.1:5173
   COOKIE_SECURE=true
   ```

---

## 4. CÁC NGUYÊN TẮC BẢO MẬT & ĐỘ TIN CẬY (SECURITY & RELIABILITY)

1. **Nguyên tắc Idempotency (Tính lũy thừa):**
   * Do SePay có cơ chế tự động gửi lại Webhook (tối đa 7 lần) khi mạng chập chờn, bảng `payment_receipts` trong cơ sở dữ liệu được thiết lập ràng buộc duy nhất:
     `CONSTRAINT uk_payment_provider_transaction UNIQUE (provider_transaction_id)`
   * Nếu SePay gửi 10 lần webhook cùng một mã giao dịch, hệ thống chỉ cập nhật đơn hàng ở lần đầu tiên, 9 lần sau tự động trả về `200/201 OK` mà không cộng tiền hay trừ kho 2 lần.
2. **Nguyên tắc Khóa dòng (Pessimistic Locking):**
   * Sử dụng `@Lock(LockModeType.PESSIMISTIC_WRITE)` khi truy vấn đơn hàng theo mã: `SELECT ... FOR UPDATE`.
   * Tránh hoàn toàn tình trạng **Race Condition** giữa tiến trình Webhook tiền vào và tiến trình Admin hủy đơn hàng.
3. **Bảo mật Webhook Filter:**
   * Endpoint `POST /api/payments/sepay/ipn` được cấp quyền `permitAll()` trong `SecurityConfig` và được miễn trừ kiểm tra header `X-Requested-With` trong `WriteRequestFilter`.
   * Toàn bộ việc xác thực chuyển giao cho phương thức so sánh an toàn thời gian thực (`MessageDigest.isEqual` - Constant-time comparison) chống tấn công Timing Attack.

---

## 5. QUY TRÌNH VẬN HÀNH KIỂM THỬ (RUNBOOK)

Để khởi động toàn bộ môi trường demo:

1. **Terminal 1 (Backend - IntelliJ IDEA):**
   * Chạy `com.bookstore.BookstoreApplication` (JDK 21, Working directory: `backend`).
   * Kiểm tra kiểm tra dịch vụ sẵn sàng: `Invoke-RestMethod 'http://localhost:8080/api/ping'`.
2. **Terminal 2 (Frontend - PowerShell):**
   ```powershell
   cd frontend
   $env:API_PROXY_TARGET = 'http://localhost:8080'
   $env:VITE_NGROK_DEMO = 'true'
   npm.cmd run dev
   ```
3. **Terminal 3 (Tunnel - PowerShell):**
   ```powershell
   ngrok http http://127.0.0.1:5173 --url 'https://defeat-city-childless.ngrok-free.dev'
   ```
4. **Trình duyệt (Browser):**
   * Truy cập: `https://defeat-city-childless.ngrok-free.dev`.
   * Tạo đơn hàng với phương thức **SePay**, quét mã VietQR và kiểm tra biến động giao dịch.

---
**Người thực hiện báo cáo:** Sinh viên & Trợ giảng AI (Antigravity)  
**Tài liệu tham chiếu:** `docs/SEPAY_NGROK_GUIDE.md`, `docs/superpowers/plans/2026-11-23-sepay-ngrok.md`
