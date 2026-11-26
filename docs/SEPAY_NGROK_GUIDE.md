# Hướng dẫn tự tích hợp SePay và public EcoBook bằng ngrok

> **Cập nhật 26/11/2026 — chuyển khoản thật:** Đã xác nhận người dùng cấu hình Webhooks ngân hàng: tiền vào, JSON, API Key, URL `https://defeat-city-childless.ngrok-free.dev/api/payments/sepay/ipn`. Làm theo [plan tối thiểu QR + webhook ngân hàng](superpowers/plans/2026-11-26-sepay-bank-transfer.md), xác thực `Authorization: Apikey ...` và đối chiếu giao dịch Live. Giữ tên endpoint `/ipn`, nhưng nhận payload webhook ngân hàng. Phần A bên dưới vẫn dùng để chạy ngrok; sơ đồ và các phần B–F về Sandbox/merchant/hosted checkout là phương án Cổng thanh toán cũ, không áp dụng cho webhook này. Chưa kiểm chứng gửi nhận giao dịch thành công.

Cập nhật theo project ngày 25/11/2026. Backend chạy bằng Run/Debug trong IntelliJ IDEA; cấu hình bằng YAML/properties. Frontend và ngrok chạy trên Windows/PowerShell. Backend Java 21/Spring Boot, frontend React/Vite, MariaDB 11.8.9.

**Trạng thái hiện tại (26/11/2026):** Đã viết code QR + webhook ngân hàng, endpoint `/api/payments/sepay/ipn`, migration V8 và cấu hình `app.payments.sepay`. Xem [báo cáo triển khai và cách bật](SEPAY_IMPLEMENTATION_REPORT.md). Chưa áp dụng migration lên DB hiện có, điền key hoặc xác minh giao dịch thật. Các phần B–F bên dưới giữ làm tham khảo hosted checkout cũ.

- Nếu chỉ cần public website hiện tại: làm phần A.
- Nếu muốn thanh toán SePay: làm cả A, B, C; cấu hình tài khoản không thay thế việc bổ sung code ở B.
- Kế hoạch kỹ thuật đầy đủ: [2026-11-23-sepay-ngrok.md](superpowers/plans/2026-11-23-sepay-ngrok.md).
- Giỏ hàng hiện tại: [PERSISTENT_CARTS.md](PERSISTENT_CARTS.md).

## 1. Sơ đồ và các địa chỉ cần phân biệt

```text
Trình duyệt / SePay IPN
          |
          v
https://<NGROK_DOMAIN>
          |
          v
Vite 127.0.0.1:5173
  |-- /                  -> React
  |-- /api/...           -> Spring Boot localhost:8080/api/...
  `-- /files/...         -> Spring Boot localhost:8080/files/...

Spring Boot -> MariaDB ecobook_db
Spring Boot -> SePay REST API để đối soát
Trình duyệt -> SePay hosted checkout để thanh toán
```

Một tunnel vào **5173**, không cần tunnel thứ hai vào 8080. URL backend nội bộ và URL public có vai trò khác nhau.

| Giá trị | Ví dụ | Dùng ở đâu |
| --- | --- | --- |
| Backend nội bộ | http://localhost:8080 | Vite proxy, API_PROXY_TARGET |
| Frontend nội bộ | http://127.0.0.1:5173 | ngrok upstream |
| Domain public | https://<NGROK_DOMAIN> | Trình duyệt, PUBLIC_BASE_URL, callback và IPN |
| Frontend baseURL | /api | axiosClient; giữ nguyên |
| Checkout Sandbox | https://pay-sandbox.sepay.vn/v1/checkout/init | action của form thanh toán |
| REST Sandbox | https://pgapi-sandbox.sepay.vn/v1 | RestClient backend; không phải action form |

Không thay `/api` thành URL ngrok trong từng component. Vite chuyển tiếp request theo prefix; đây là tính năng proxy của Vite. [Tài liệu Vite](https://vite.dev/config/server-options#server-proxy)

## 2. Chuẩn bị trước khi chạy

1. Giữ database đang dùng và cấu hình DB/JWT hoạt động. Sao lưu trước khi tự thay schema.
2. Chọn JDK 21 trong IntelliJ, import backend/pom.xml dưới dạng Maven project; kiểm tra Node/npm và MariaDB CLI. Không cần chạy backend từ PowerShell trong hướng dẫn này.
3. Dùng CUSTOMER đăng ký qua UI để test đặt hàng. Các tài khoản seed BLOCKED không có mật khẩu đăng nhập; ADMIN không đặt hàng.
4. Tạo tài khoản ngrok tại dashboard chính thức và tải agent Windows theo [hướng dẫn ngrok](https://ngrok.com/docs/start).
5. Lấy dev domain được cấp từ dashboard. Trong toàn bộ tài liệu, thay `<NGROK_DOMAIN>` bằng hostname thật, không kèm `https://` khi biến yêu cầu hostname.

Database mới có thể dùng `SOURCE backend/scripts/bootstrap.sql;` từ MariaDB CLI tại thư mục gốc. Script này **reset ecobook_db**, chỉ dùng cài mới. Database đang có dữ liệu không chạy lại bootstrap; áp dụng riêng các migration còn thiếu. Hiện bootstrap dừng ở V7.

## A. Public ứng dụng hiện tại bằng ngrok

### A1. Kết nối ngrok với tài khoản

Chạy một lần theo hướng dẫn dashboard:

```powershell
ngrok version
ngrok config add-authtoken '<NGROK_AUTHTOKEN_CUA_BAN>'
```

Authtoken thuộc ngrok, không phải key SePay hoặc JWT_SECRET. Không đưa file cấu hình ngrok có token vào Git.

### A2. Backend: Run/Debug trong IntelliJ

#### A2.1. Phân chia file cấu hình

| File | Vai trò |
| --- | --- |
| backend/src/main/resources/application.yml | Cấu trúc cấu hình, giá trị mặc định và placeholder |
| backend/application.properties | Cấu hình hiện có; project đang nạp file này |
| backend/application-local.properties | Giá trị local, domain demo và key SePay; tạo riêng và loại khỏi Git |

**Đã kiểm tra:** backend/application.properties hiện được Git theo dõi, không phải file mặc nhiên được ignore. Vì vậy không thêm key SePay thật vào file được commit. Vẫn dùng properties như bạn mong muốn, nhưng đặt giá trị riêng vào application-local.properties.

Trong `.gitignore` gốc, thêm quy tắc sau trước khi điền secret vào file mới:

```gitignore
/backend/application-local.properties
```

Kiểm tra bằng `git check-ignore backend/application-local.properties` và `git ls-files backend/application-local.properties`: lệnh đầu nhận diện file bị ignore, lệnh sau không liệt kê file. Nếu một file đã được Git theo dõi thì chỉ thêm .gitignore chưa đủ để ngừng theo dõi; không dùng file đang được theo dõi làm nơi lưu key thật.

Trong `spring.config.import` hiện có của application.yml, thêm dòng import local cuối danh sách:

```yaml
spring:
  config:
    import:
      - optional:file:./.env[.properties]
      - optional:file:./application.properties
      - optional:file:./application-local.properties
```

Chỉ gộp vào block spring hiện có, không thay toàn bộ file hoặc tạo thêm khóa spring trùng. File local được import tường minh nên không bắt buộc bật profile `local`. Các block trong hướng dẫn là thay đổi bạn tự thực hiện, chưa được áp dụng vào cấu hình chạy của project.

Tạo backend/application-local.properties:

```properties
FRONTEND_ORIGINS=https://<NGROK_DOMAIN>,http://localhost:5173,http://127.0.0.1:5173
COOKIE_SECURE=true
PUBLIC_BASE_URL=https://<NGROK_DOMAIN>
```

Giữ DB_URL, DB_USERNAME, DB_PASSWORD và JWT_SECRET đang hoạt động. File application.properties hiện có vẫn được nạp; chỉ chuyển các giá trị riêng sang file local khi bạn chủ động xử lý cấu hình, không thay bằng ví dụ trên Internet.

#### A2.2. Chỉnh Run Configuration

Trong IntelliJ chọn Run → Edit Configurations, mở cấu hình Spring Boot/Application của backend và kiểm tra:

| Mục | Giá trị |
| --- | --- |
| Main class | com.bookstore.BookstoreApplication |
| JRE / SDK | Java 21 |
| Classpath / module | Module Maven backend |
| Working directory | D:\SE_Nam4\WWW\ProjectBookStore\book-store\backend |
| Active profiles | Không cần thêm local chỉ để dùng file import tường minh trên |

Nếu mở toàn bộ repo làm project, có thể dùng `$PROJECT_DIR$/backend` cho Working directory; nếu chỉ mở backend làm project thì dùng `$PROJECT_DIR$`. Đường dẫn tuyệt đối trong bảng cần đổi nếu clone ở nơi khác.

Working directory rất quan trọng: đường dẫn `file:./application.properties` và file local được đọc theo thư mục chạy. Đặt ở thư mục gốc book-store có thể khiến ứng dụng không đọc đúng DB/key bạn đã điền.

Không cần thêm các giá trị này ở ô Environment variables. Kiểm tra Program arguments/VM options/Environment variables của cấu hình cũ nếu giá trị đọc được khác file: chúng có thể ghi đè cấu hình file. Biến đặt trong một terminal PowerShell đang mở không tự truyền sang lần Run/Debug từ IDE. [Thứ tự cấu hình của Spring Boot](https://docs.spring.io/spring-boot/3.5/reference/features/external-config.html)

Lưu cấu hình rồi nhấn Run hoặc Debug. Sau khi sửa properties/YAML, Stop và Run lại backend; chỉ sửa file rồi F5 frontend không nạp lại cấu hình backend.

`COOKIE_SECURE=true` dành cho phiên HTTPS ngrok; trình duyệt truy cập HTTP local có thể không gửi cookie này. Giỏ tài khoản dùng JWT/DB, nhưng tracking/chat vẫn có thể cần cookie. Nếu quay lại demo HTTP local, đổi COOKIE_SECURE=false và restart backend.

Kiểm tra ở terminal khác:

```powershell
Invoke-RestMethod 'http://localhost:8080/api/ping'
```

Kết quả phải là phản hồi thành công của backend, không phải connection refused.

### A3. Frontend: terminal thứ nhất

```powershell
Set-Location 'D:\SE_Nam4\WWW\ProjectBookStore\book-store\frontend'

npm run dev
```

Chạy `npm install` một lần nếu chưa cài dependency. Các lần khởi động frontend sau chỉ cần `npm run dev`. Nếu PowerShell chặn `npm.ps1`, dùng `npm.cmd run dev`.

Cấu hình sẵn trong `frontend/vite.config.ts`: proxy backend mặc định `http://localhost:8080`, cổng frontend `5173`, `strictPort: true` và allowedHosts cho `.ngrok-free.dev`, `.ngrok-free.app`. Với domain thuộc hai đuôi này, không cần đặt `API_PROXY_TARGET` hoặc `__VITE_ADDITIONAL_SERVER_ALLOWED_HOSTS` mỗi lần chạy. Nếu cổng 5173 bị chiếm, Vite báo lỗi thay vì ngầm chuyển sang 5174, giúp tunnel luôn trỏ đúng cổng.

Nếu trước đây đã đặt `$env:API_PROXY_TARGET` thành cổng 8082, mở terminal mới để bỏ giá trị cũ. Nếu có `API_PROXY_TARGET` trong `frontend/.env.local`, sửa thành `API_PROXY_TARGET=http://localhost:8080` hoặc xóa dòng đó để dùng mặc định. Backend vẫn đọc YAML/properties và chạy trong IntelliJ như A2; Vite không đọc cấu hình backend/application.yml.

Trong frontend/src/api/axiosClient.ts giữ:

```ts
baseURL: '/api',
withCredentials: true,
```

Trong frontend/vite.config.ts giữ proxy `/api` và `/files` hiện tại. Không trỏ API_PROXY_TARGET ngược về domain ngrok: sẽ tạo vòng proxy. Nếu backend đổi cổng, cập nhật API_PROXY_TARGET và restart Vite.

Nếu dùng domain riêng ngoài hai đuôi ngrok trên, thêm hostname cụ thể vào `server.allowedHosts` trong `frontend/vite.config.ts`. Danh sách hiện tại cho phép mọi subdomain thuộc hai đuôi đó; có thể thu hẹp thành đúng hostname của bạn nếu cần. Không đặt `allowedHosts: true`. [Allowed hosts của Vite](https://vite.dev/config/server-options#server-allowedhosts)

### A4. Tunnel: terminal thứ hai

```powershell
ngrok http http://127.0.0.1:5173 --url 'https://<NGROK_DOMAIN>'
```

Dùng domain được tài khoản cấp, không tự đặt một hostname ngrok bất kỳ. Kiểm tra dòng Forwarding trỏ về 127.0.0.1:5173. Giữ backend Run/Debug trong IntelliJ và hai terminal frontend/ngrok cùng chạy.

Mở `https://<NGROK_DOMAIN>` trên trình duyệt, chọn Visit nếu ngrok hiện trang thông báo ban đầu. Kiểm tra trang chủ và mở DevTools → Network: request phải đi tới cùng domain ở `/api/...`.

### A5. Xử lý API trả HTML cảnh báo ngrok

ngrok free có thể chèn interstitial vào browser GET, kể cả fetch API. Trong khi POST webhook không cần header bỏ cảnh báo, API GET/polling của trình duyệt có thể cần nó. [Quy tắc interstitial chính thức](https://ngrok.com/docs/pricing-limits/free-plan-limits#removing-the-interstitial-page)

Nếu cần, sửa **riêng block headers** trong axios.create ở frontend/src/api/axiosClient.ts thành:

```ts
headers: {
  'X-Requested-With': 'XMLHttpRequest',
  ...(import.meta.env.DEV &&
  import.meta.env.VITE_NGROK_DEMO === 'true'
    ? { 'ngrok-skip-browser-warning': '1' }
    : {}),
},
```

Giữ toàn bộ interceptor ghim bearer token/chống 401 cũ đang có, không thay toàn bộ file bằng mẫu đơn giản khác. Sau đó tại terminal frontend, dừng Vite và chạy lại:

```powershell
$env:VITE_NGROK_DEMO = 'true'
npm.cmd run dev -- --port 5173 --strictPort
```

Đây là cờ bạn vừa bổ sung vào code; chỉ đặt biến mà không sửa block headers thì chưa có tác dụng. Cờ demo không phải secret. Với `/api` cùng origin không cần mở thêm CORS; nếu bạn tự đổi sang cross-origin, phải cho phép header này trong CORS tương ứng.

Kiểm tra JSON qua tunnel:

```powershell
Invoke-RestMethod 'https://<NGROK_DOMAIN>/api/ping' `
  -Headers @{ 'ngrok-skip-browser-warning' = '1' }
```

### A6. Kiểm tra giỏ và đăng nhập trên domain public

- Đăng nhập và thêm giỏ ngay trên ngrok, không đổi domain giữa chừng.
- localStorage của localhost và ngrok khác nhau: giỏ khách/token local không tự xuất hiện trên ngrok.
- Đăng nhập lại cùng tài khoản sẽ lấy giỏ DB hiện có; khách phải tạo giỏ tại origin ngrok mới.
- F5 phải tải lại đúng giỏ. Xác nhận không còn mergePending trước khi vào checkout.
- Ngrok chỉ mở đường vào ứng dụng; đến đây website vẫn chỉ có COD nếu bạn chưa làm phần B.

## B. Bổ sung SePay vào code

### B1. Kích hoạt Sandbox và lấy đúng key

Theo [hướng dẫn Sandbox của SePay](https://developer.sepay.vn/vi/cong-thanh-toan/sandbox), vào my.sepay.vn → Cổng thanh toán và bắt đầu với Sandbox. Lưu MERCHANT ID và merchant SECRET KEY của Sandbox khi được cung cấp.

Có ba thông tin hoàn toàn khác nhau:

| Thông tin | Nguồn | Mục đích |
| --- | --- | --- |
| Merchant ID + merchant secret | SePay Sandbox | Ký form, Basic Auth REST API |
| IPN secret | Bạn tự đặt trong cấu hình IPN | Kiểm tra X-Secret-Key gửi vào backend |
| ngrok authtoken | Dashboard ngrok | Kết nối tunnel |

Không dùng merchant secret làm IPN secret. Không để các key này trong biến VITE_ vì chúng có thể vào bundle frontend. [SePay giải thích hai loại secret](https://developer.sepay.vn/vi/cong-thanh-toan/IPN)

### B2. Thêm cấu hình backend

Trong backend/src/main/resources/application.yml, gộp phần dưới vào `app:` hiện có, **không tạo thêm một khóa app trùng**:

```yaml
app:
  payments:
    sepay:
      enabled: ${SEPAY_ENABLED:false}
      environment: ${SEPAY_ENV:sandbox}
      merchant-id: ${SEPAY_MERCHANT_ID:}
      merchant-secret: ${SEPAY_MERCHANT_SECRET:}
      ipn-secret: ${SEPAY_IPN_SECRET:}
      public-base-url: ${PUBLIC_BASE_URL:}
```

Tạo payment/SePayProperties.java bind prefix `app.payments.sepay`. Khi enabled=true: kiểm tra đủ key, environment chỉ sandbox/production, public-base-url là HTTPS origin hợp lệ. Khi false: COD phải chạy mà không cần credential SePay.

Trong backend/application-local.properties đã tạo và import ở A2, thêm các placeholder sau rồi tự điền giá trị thật. Không đặt secret trực tiếp vào application.yml hoặc application.properties đang được Git theo dõi:

```properties
SEPAY_ENABLED=false
SEPAY_ENV=sandbox
SEPAY_MERCHANT_ID=<MERCHANT_ID_SANDBOX>
SEPAY_MERCHANT_SECRET=<MERCHANT_SECRET_SANDBOX>
SEPAY_IPN_SECRET=<IPN_SECRET_TU_DAT>
PUBLIC_BASE_URL=https://<NGROK_DOMAIN>
```

Chỉ bật true sau khi hoàn thành code và migration. YAML định nghĩa placeholder, properties local cung cấp giá trị; không cần khai báo lại key trong Environment variables của IntelliJ. Tránh để .env, properties hoặc Run Configuration cũ ghi đè ngoài ý muốn. Giữ secret ngoài Git và không log ra console. Nếu tạo file mẫu để chia sẻ, dùng application-local.properties.example chỉ có placeholder, không sao chép key thật. Stop/Run lại backend trong IntelliJ sau khi đổi cấu hình.

### B3. Migration V8 và chứng từ thanh toán

Hiện V4 là review, V5 là cart, V6 là tài khoản và V7 là review mẫu. Tạo `backend/src/main/resources/db/migration/V8__sepay_payments.sql` nếu V8 vẫn chưa được dùng.

Migration phải:

1. Thêm `orders.paid_at DATETIME(6) NULL`, ánh xạ Order.paidAt.
2. Tạo payment_receipts riêng, không dùng cart_merge_receipts làm chứng từ thanh toán.
3. Có unique provider_transaction_id, invoice, provider_order_id, order_id nullable, amount DECIMAL(15,2), currency, notification_type, processing_status, reason, received_at, paid_at, voided_at và payload đã loại secret/dữ liệu thẻ.
4. Index invoice/processing_status để đối soát. Ghi nhận transaction lạ cũng được nên order_id có thể null. Không ghi đè bằng JPA merge khi transaction ID đã tồn tại.
5. Không sửa/xóa đơn COD cũ hoặc bảng giỏ. Giữ bằng chứng thanh toán ban đầu nếu nhận VOID sau đó.

Đối chiếu entity và kiểu cột trước khi chạy vì backend dùng ddl-auto=validate. Sau khi đã **tạo file V8 thật**, trên DB hiện có đã backup, dùng MariaDB CLI từ thư mục gốc:

```sql
USE ecobook_db;
SOURCE backend/src/main/resources/db/migration/V8__sepay_payments.sql;
```

Thêm dòng SOURCE V8 sau V7 trong backend/scripts/bootstrap.sql cho máy cài mới. Không chạy lại bootstrap trên DB hiện tại. Chạy migration trước rồi mới khởi động bản backend có entity payment receipt.

### B4. Giữ nguyên nghiệp vụ tạo đơn từ giỏ DB

Sửa ApiDtos.CheckoutRequest.paymentMethod nhận COD hoặc SEPAY; sửa OrderService không hardcode COD và ghi history.note đúng phương thức. SEPAY disabled phải từ chối tạo đơn SePay mới rõ ràng, COD không bị ảnh hưởng.

Dùng lại `OrderService.place(accountId, key, request)` hiện tại:

```text
Khóa account -> kiểm tra đơn theo request key
 -> khóa cart -> đọc giỏ DB -> khóa sách theo ID -> kiểm tra promotion
 -> lưu order/items/history, trừ kho, clear giỏ
 -> COMMIT
```

Không lấy amount/items từ localStorage hoặc browser để tạo order. Không chuyển clear giỏ ra controller hoặc chờ đến IPN. Nếu tạo đơn lỗi, giỏ và tồn kho phải rollback cùng nhau. Từ chối SePay nếu tổng đơn không dương.

Với request key cũ, đối chiếu request đã chuẩn hóa với đơn cũ; khác phương thức/thông tin checkout thì trả 409. Retry cùng key/payload trả đơn cũ kể cả giỏ rỗng và không xóa sách mới thêm sau đơn đó.

Admin không được CONFIRMED/SHIPPING/DELIVERED đơn SEPAY UNPAID; giữ nhánh COD hiện tại. Hủy đơn SePay chưa trả dùng lại transaction hoàn kho/promotion, không tự coi là hoàn tiền ngân hàng.

### B5. API lấy form thanh toán

Tạo các file dưới backend/src/main/java/com/bookstore/payment/:

| File | Trách nhiệm |
| --- | --- |
| SePayProperties.java | Bind/validate cấu hình, chọn host theo môi trường |
| SePayDtos.java | CheckoutForm, FormField, IPN DTO và dữ liệu đối soát |
| SePayService.java | Ký form, kiểm tra đơn, đọc provider ngoài transaction, xử lý kết quả |
| SePayController.java | Endpoint lấy form và IPN |
| PaymentReceipt.java + repository | Insert-only receipt, tra transaction/invoice và khóa khi cần |

Bổ sung endpoint chỉ dành cho CUSTOMER/chủ đơn:

```text
POST /api/orders/{id}/sepay-checkout
```

Body không có amount, merchant hoặc callback URL. Lấy từ order DB và cấu hình server. Chỉ cấp form cho SEPAY/UNPAID/chưa hủy; không giữ khóa DB trong khi gọi mạng.

Trả JSON với `Cache-Control: no-store`:

```json
{
  "action": "https://pay-sandbox.sepay.vn/v1/checkout/init",
  "fields": [
    { "name": "order_amount", "value": "180000" },
    { "name": "merchant", "value": "<MERCHANT_ID>" }
  ]
}
```

JSON trên **chỉ minh họa shape**, chưa đủ field để thanh toán. `fields` phải là danh sách có thứ tự và chứa đầy đủ dữ liệu đã ký cùng signature.

Với cách tự ký theo [API form chính thức](https://developer.sepay.vn/vi/cong-thanh-toan/API/don-hang/form-thanh-toan), thống nhất thứ tự các field có dùng:

```text
order_amount
merchant
currency
operation
order_description
order_invoice_number
customer_id             (bỏ nếu không dùng)
payment_method
success_url
error_url
cancel_url
signature               (thêm cuối, không đưa vào chuỗi ký)
```

Giá trị: currency=VND, operation=PURCHASE, payment_method=BANK_TRANSFER, invoice=order.code. Amount là chuỗi số từ BigDecimal của order, không có dấu phân cách hàng nghìn. Lấy callback từ PUBLIC_BASE_URL:

```text
/checkout/success?order=<ORDER_ID>&payment=success
/checkout/success?order=<ORDER_ID>&payment=error
/checkout/success?order=<ORDER_ID>&payment=cancel
```

Tạo chuỗi `name=value` nối bằng dấu phẩy từ whitelist đúng thứ tự trên, bỏ field rỗng/0 theo tài liệu API form; HMAC-SHA256 bằng merchant secret, encode kết quả nhị phân bằng Base64. Không ký signature, không sort alphabet và không URL-encode chuỗi trước khi HMAC. Tạo LinkedHashMap đúng thứ tự và dùng cùng dữ liệu để render form.

Lưu ý đã kiểm tra: [SDK Node checkout.ts](https://github.com/sepayvn/sepay-pg-node/blob/main/src/checkout.ts) hiện duyệt insertion order của object, khác cách whitelist có thứ tự trong ví dụ API form. Hướng dẫn này chọn cách API form; không trộn hai ví dụ. Ghi lại revision nguồn khi làm fixture và kiểm tra form thật trên Sandbox. Test HMAC cục bộ chỉ chứng minh code tạo đúng hash cho chuỗi đầu vào, chưa chứng minh provider chấp nhận field order.

### B6. IPN và quyền truy cập

Endpoint mới:

```text
POST /api/payments/sepay/ipn
```

Trong SecurityConfig, thêm trước các rule tổng quát:

```java
.requestMatchers(HttpMethod.POST, "/api/payments/sepay/ipn")
.permitAll()
```

Trong đầu doFilterInternal của WriteRequestFilter, chỉ bỏ yêu cầu AJAX cho đúng đường dẫn/phương thức:

```java
boolean sepayIpn = "POST".equals(req.getMethod())
        && "/api/payments/sepay/ipn".equals(req.getRequestURI());

if (sepayIpn) {
    chain.doFilter(req, res);
    return;
}
```

Các POST khác giữ bảo vệ cũ. permitAll và ngoại lệ AJAX không thay thế xác thực: controller/service IPN bắt buộc kiểm tra X-Secret-Key trước nghiệp vụ, so sánh constant-time; thiếu cấu hình hoặc đang disabled thì không nhận thanh toán. Không cần JWT hay cookie của khách cho IPN.

Luồng xử lý được đề xuất cho project:

1. Validate header/JSON và giới hạn độ dài/kích thước dữ liệu.
2. Đối chiếu notification, invoice, trạng thái provider, currency và amount số với DB.
3. Khóa order; với ORDER_PAID hợp lệ kiểm tra order CAPTURED, transaction PAYMENT/APPROVED/BANK_TRANSFER, currency VND và cả hai amount khớp order.total.
4. Trong cùng transaction insert payment receipt và cập nhật paymentStatus=PAID, paidAt. Không trừ kho/lượt promotion hoặc xóa giỏ lần nữa.
5. Trùng transaction hợp lệ trả kết quả cũ; nếu insert cạnh tranh lỗi, đọc lại ở transaction mới, không tiếp tục transaction rollback-only.
6. Transaction DB lỗi trả 5xx để chưa ACK. Dữ liệu nghiệp vụ bị từ chối phải lưu lý do trước khi ACK, không đánh PAID sai.

SePay quy định POST JSON, có X-Secret-Key khi cấu hình SECRET_KEY và nhận HTTP 200 để ACK. Chi tiết payload: [IPN chính thức](https://developer.sepay.vn/vi/cong-thanh-toan/IPN). Các quy tắc khóa/receipt/đối chiếu trên là thiết kế bảo toàn nghiệp vụ của EcoBook.

| Tình huống | Kết quả mong muốn |
| --- | --- |
| Sai/thiếu secret | 401, DB không đổi |
| JSON hỏng/thiếu dữ liệu | 400, DB không đổi |
| IPN hợp lệ, lần đầu | Commit PAID/receipt rồi 200 success=true |
| IPN gửi lại | 200, không cộng tiền/trừ kho/ghi tracking lại |
| Sai tiền/invoice/currency | Receipt có lý do để kiểm tra, không PAID sai |
| Tiền tới đơn đã CANCELLED | Giữ CANCELLED, ghi tiền nhận và REVIEW_REQUIRED, không mở lại đơn |
| Giao dịch khác ID trả thêm cùng invoice | Lưu để đối soát, không thực hiện đơn thêm lần nữa |
| TRANSACTION_VOID | Giữ bằng chứng thanh toán cũ, đánh dấu review/void; không tự hoàn tiền hoặc đổi về UNPAID |

### B7. Frontend checkout và trang kết quả

1. CheckoutPage thêm chọn COD/SePay và gửi paymentMethod. Giữ gate CUSTOMER, mergePending, loading/error hiện tại.
2. Lưu request key và payload checkout đang gửi trong sessionStorage theo accountId để F5/mất response không tạo ý định mới. Validate khi khôi phục; không lưu secret/token vào đây.
3. Sau tạo đơn, giữ orderId ngay. Refresh giỏ/cache lỗi không được che mất orderId và dẫn tới tạo đơn mới.
4. COD điều hướng kết quả như cũ. SePay gọi endpoint lấy form của đơn đã tạo, ghim bearer token/chủ sở hữu như request giỏ.
5. Frontend dựng hidden form theo fields backend trả, method=POST, action đúng host checkout allowlist; submit trình duyệt, không dùng axios POST trực tiếp sang host checkout.
6. Giữ baseURL=/api. Không đổi link API của BookCard, CartProvider hoặc các component thành ngrok.
7. CheckoutSuccessPage đọc order từ API, hiển thị phương thức/trạng thái thật. payment=success trong URL không phải bằng chứng đã nhận tiền.
8. Poll 3 giây/lần, tối đa 60 giây khi còn chờ; dừng PAID/CANCELLED/unmount/đổi chủ. Hết thời gian hiện kiểm tra lại, không kết luận thanh toán thất bại.
9. AuthPage bổ sung allowlist redirect trang kết quả với orderId dương và payment thuộc success/error/cancel; sau hết phiên, login quay lại đơn cũ dù giỏ DB đã rỗng. Không mở redirect URL tùy ý.
10. Retry thanh toán dùng orderId/invoice cũ, không gọi lại tạo order từ giỏ; không đụng sách mới được thêm vào giỏ sau đơn cũ.

Tạo POST /api/admin/orders/{id}/sepay-reconcile cho ADMIN để gọi provider ngoài transaction rồi áp dụng cùng kiểm tra/khóa như IPN. Admin không được ghi PAID trực tiếp từ một checkbox/frontend request.

### B8. Tra cứu invoice và xử lý retry

SDK hiện ghép REST base `/v1` và path `order/detail/{invoice}`. Sandbox tương ứng:

```text
GET https://pgapi-sandbox.sepay.vn/v1/order/detail/{INVOICE_DA_URL_ENCODE}
Authorization: Basic base64(merchant_id:merchant_secret)
```

Đối chiếu [client.ts](https://github.com/sepayvn/sepay-pg-node/blob/main/src/client.ts), [order.ts](https://github.com/sepayvn/sepay-pg-node/blob/main/src/order.ts) và [api-resource.ts](https://github.com/sepayvn/sepay-pg-node/blob/main/src/api-resource.ts) tại revision bạn chọn. Chỉ backend gọi REST API, không đưa Basic credential vào browser.

Trước khi cấp form thanh toán lại, tra trạng thái invoice: đã trả thì đối soát DB; chưa trả thì chỉ dùng đường tiếp tục thanh toán mà Sandbox/provider xác nhận hỗ trợ. Không tự sinh invoice mới để né lỗi invoice trùng. Timeout tra cứu là trạng thái chưa xác định, không tự hủy hoặc hoàn kho.

## C. Bật cấu hình và kiểm thử Sandbox

### C1. Chạy bản code đã bổ sung

1. Chạy test backend, frontend typecheck/test/build trên máy của bạn.
2. Áp dụng V8 trên database test trước, xác nhận các đơn COD cũ và giỏ hiện tại không đổi.
3. Điền key Sandbox và đặt SEPAY_ENABLED=true, PUBLIC_BASE_URL đúng domain trong backend/application-local.properties.
4. Stop/Run backend bằng cấu hình IntelliJ ở A2; restart Vite nếu đổi cấu hình frontend và giữ ngrok chạy. Kiểm tra Working directory trước khi chẩn đoán lỗi thiếu key; không cần set biến backend qua PowerShell.
5. Đăng nhập CUSTOMER trên domain ngrok và tạo đơn SePay nhỏ trong môi trường Sandbox.

Backend có thể chạy JUnit từ IntelliJ hoặc mở Maven tool window → Lifecycle → test. Nếu chọn kiểm tra bằng terminal, các lệnh sau phải chạy tại đúng thư mục (đây là test, không phải cách khởi chạy backend chính):

```powershell
# Terminal tại backend
mvn test

# Terminal khác tại frontend
npm.cmd run typecheck
npm.cmd test
npm.cmd run build
```

Test DB phải dùng database cách ly được test guard của dự án cho phép, ví dụ ecobook_test; không trỏ TEST_DB_URL vào ecobook_db. Tên các test SePay trong kế hoạch chỉ chạy được sau khi bạn tự tạo chúng. Các lệnh hiện có chưa kiểm thử SePay nếu phần B chưa được viết.

### C2. Khai báo IPN trên SePay

Trong trang cấu hình merchant Sandbox:

```text
IPN URL:    https://<NGROK_DOMAIN>/api/payments/sepay/ipn
Auth Type:  SECRET_KEY
Secret Key: cùng giá trị SEPAY_IPN_SECRET tại backend
```

Callback success/error/cancel nằm trong form do server sinh, không dùng URL frontend local. Merchant secret và IPN secret vẫn tách biệt. SePay IPN là server-to-server nên không phụ thuộc khách còn mở tab hay còn đăng nhập.

### C3. Kiểm tra âm trước khi test thanh toán

Chỉ sau khi endpoint IPN thật đã được triển khai, thử thiếu secret:

```powershell
curl.exe -i -X POST `
  'https://<NGROK_DOMAIN>/api/payments/sepay/ipn' `
  -H 'Content-Type: application/json' `
  --data '{}'
```

Kỳ vọng 401, không phải REQUEST_HEADER_REQUIRED, login HTML hoặc 200 đã thanh toán. Không cần thêm X-Requested-With cho IPN. Nếu DTO validation chạy trước kiểm tra secret và trả 400, sửa thứ tự kiểm tra để đáp ứng test header của handler đã thiết kế.

Request IPN thử với secret thật chỉ thực hiện trên database/đơn Sandbox riêng. Để kiểm tra thanh toán thực tế Sandbox, ưu tiên tạo giao dịch trên giao diện giả lập provider, rồi xem IPN chính SePay gửi; không lấy một curl tự tạo làm bằng chứng provider đã hoạt động.

### C4. Checklist trọn luồng

- [ ] Khách thêm sách, F5 vẫn còn; login gộp xong mới checkout được.
- [ ] COD vẫn tạo đơn bình thường khi SePay tắt.
- [ ] Form SePay mở đúng Sandbox và số tiền khớp order.total DB.
- [ ] Return success trước IPN hiện chờ xác nhận, sau IPN mới PAID.
- [ ] Đóng tab trước IPN: order DB vẫn được cập nhật.
- [ ] Gửi lại IPN hợp lệ: không đổi stock/promotion/cart lần hai.
- [ ] Sai secret/amount/currency/invoice không làm PAID sai.
- [ ] Cancel/error không tự hủy order; nút thanh toán lại dùng invoice cũ.
- [ ] Admin hủy đua IPN: không hoàn kho hai lần và không giao đơn CANCELLED.
- [ ] Tạo đơn A rồi thêm sách B; IPN/retry A không xóa sách B.
- [ ] Hết JWT giữa lúc thanh toán: login lại quay về đúng order, không sang tài khoản khác.
- [ ] Tắt tunnel rồi bật lại: đối soát được đơn thiếu IPN, không tự suy ra thất bại.

Truy vấn kiểm tra schema dự kiến sau khi bạn triển khai B:

```sql
SELECT id, code, payment_method, payment_status, status, total, paid_at
FROM orders ORDER BY id DESC LIMIT 10;

SELECT provider_transaction_id, invoice, order_id, processing_status, reason
FROM payment_receipts ORDER BY received_at DESC LIMIT 10;
```

Tên cột receipt phải khớp migration/entity bạn đã tạo. Không UPDATE payment_status thủ công để thay cho kiểm tra IPN.

## D. Lỗi thường gặp

| Triệu chứng | Kiểm tra trước |
| --- | --- |
| Frontend vẫn chỉ có COD | Chưa làm phần B; env/ngrok không tự thêm chức năng |
| 404 /sepay-checkout hoặc /ipn | Controller chưa có, URL sai hoặc backend chưa restart |
| Vite báo host bị chặn | Biến allowed hosts chỉ chứa hostname đúng; restart Vite |
| ngrok báo upstream offline | Vite không chạy đúng 127.0.0.1:5173; strictPort hoặc cổng bị chiếm |
| API trả HTML thay JSON | A5: header bỏ cảnh báo ngrok và đúng prefix /api |
| REQUEST_HEADER_REQUIRED ở IPN | WriteRequestFilter chưa miễn đúng POST/path |
| 401 IPN | Sai IPN secret/Auth Type; không dùng nhầm merchant secret |
| 403 khi CUSTOMER lấy form | Role/token/owner sai; đừng miễn JWT cho endpoint checkout |
| Signature sai | Host/key Sandbox, field order/whitelist, chuỗi amount, callback và cách Base64; so fixture/Sandbox |
| Invoice đã tồn tại | Tra cứu và tiếp tục invoice gốc; không đổi code đơn tùy ý |
| PAID trên SePay nhưng UNPAID trong DB | IPN URL/secret/tunnel/log; dùng endpoint reconcile, không tin redirect |
| SQL thiếu table/paid_at | V8 chưa tạo/chạy, backend trỏ nhầm DB; không reset DB hiện có |
| IntelliJ báo thiếu DB/key dù đã điền properties | Working directory phải là backend; kiểm tra spring.config.import có file local, file .properties không bọc giá trị bằng dấu nháy và Run Configuration cũ không ghi đè |
| Giỏ khách mất khi đổi sang ngrok | localStorage khác origin; login lại lấy giỏ tài khoản DB |
| Giỏ/promotion bị xóa sau IPN | Đã đặt clear cart sai chỗ; chỉ OrderService.place xóa trong transaction tạo đơn |
| Callback login xong về trang chủ | AuthPage chưa cho redirect checkout/success hợp lệ |
| Có đơn nhưng UI báo lỗi tạo đơn | Giữ orderId và xử lý lỗi refresh/form riêng; retry đơn cũ, không tạo mới |

## E. Khi đổi domain, kết thúc demo hoặc chuyển Production

Đổi domain: sửa PUBLIC_BASE_URL và FRONTEND_ORIGINS trong backend/application-local.properties, cập nhật Vite allowed host và IPN URL tại SePay; Stop/Run backend trong IntelliJ, restart Vite và login tại origin mới. Callback của form cũ vẫn chứa URL cũ: tạo lại form cho đúng đơn/invoice sau khi xác minh trạng thái, không tạo đơn mới.

Kết thúc demo: Ctrl+C tại terminal ngrok/frontend, nhấn Stop trong IntelliJ để dừng backend. Nếu trở lại HTTP local thì sửa COOKIE_SECURE=false trong properties local và Run lại; xóa cờ frontend VITE_NGROK_DEMO nếu không dùng. Không thay đổi key/DB đang có chỉ để kết thúc tunnel.

Production: dùng bộ merchant key và host Production riêng, HTTPS domain ổn định và hosting phù hợp. Vite dev server/ngrok demo không phải kiến trúc hosting cuối cùng. Trước giao dịch thật cần hoàn thiện xử lý đơn treo giữ kho, đối soát định kỳ và xử lý tiền vào đơn đã hủy/thừa tiền; cancel nội bộ không phải hoàn tiền ngân hàng. Các việc này đã liệt kê trong kế hoạch kỹ thuật.

## F. Tài liệu đối chiếu và phạm vi xác minh

- [SePay Sandbox](https://developer.sepay.vn/vi/cong-thanh-toan/sandbox): môi trường/key/host.
- [SePay API form](https://developer.sepay.vn/vi/cong-thanh-toan/API/don-hang/form-thanh-toan): form, field order và HMAC.
- [SePay SDK Node](https://developer.sepay.vn/vi/cong-thanh-toan/sdk/nodejs): tham khảo giao diện SDK, không cài SDK Node vào backend Java.
- [SePay IPN](https://developer.sepay.vn/vi/cong-thanh-toan/IPN): payload/header/ACK.
- [ngrok start](https://ngrok.com/docs/start), [free plan](https://ngrok.com/docs/pricing-limits/free-plan-limits): agent/domain/interstitial.
- [Vite server options](https://vite.dev/config/server-options): proxy/allowed host/port.

Đã đối chiếu mã nguồn project và tài liệu công khai khi viết. Chưa thay code chạy ứng dụng, chưa tạo V8, chưa cấu hình key, mở tunnel hoặc thực hiện giao dịch Sandbox/thật. Các tên module/API SePay trong B là hợp đồng bạn cần triển khai theo kế hoạch, không phải chức năng đã sẵn sàng.
