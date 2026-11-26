# Báo cáo tích hợp SePay chuyển khoản ngân hàng

Ngày triển khai: 26/11/2026.

Đã bổ sung luồng COD/SEPAY, QR theo từng đơn, webhook API Key, chứng từ chống trùng và giao diện theo dõi thanh toán. Code dùng **SePay Webhooks ngân hàng**, tương ứng cấu hình bạn đã cung cấp: tiền vào, JSON, API Key, URL `https://defeat-city-childless.ngrok-free.dev/api/payments/sepay/ipn`.

SePay mặc định **tắt** cho đến khi áp dụng migration V8 và điền tài khoản/key thật. Chưa chuyển tiền, thay cấu hình dashboard hoặc sửa dữ liệu DB hiện có. Hậu tố `/ipn` giữ nguyên theo URL bạn đã đặt; dữ liệu nhận vẫn là webhook ngân hàng, không phải IPN Cổng thanh toán.

**Bổ sung BIDV cá nhân (26/11/2026):** API Banking của BIDV cá nhân chỉ đồng bộ tiền chuyển vào VA đã liên kết. QR dùng số tài khoản chính sẽ nhận được tiền nhưng SePay không có giao dịch để gửi webhook. Đã bổ sung `app.payments.sepay.virtual-account`: QR dùng VA nếu có, webhook vẫn đối chiếu `accountNumber` với tài khoản chính và `subAccount` với VA. Giữ nguyên kiểm tra mã đơn/số tiền/API Key. Không cần migration mới cho sửa đổi này.

## 1. Luồng hoạt động

```mermaid
sequenceDiagram
    participant U as Khách hàng
    participant F as React
    participant B as Spring Boot
    participant D as MariaDB
    participant S as Ngân hàng / SePay
    U->>F: Chọn SEPAY và đặt hàng
    F->>B: POST /api/orders + JWT + Idempotency-Key
    B->>D: Tạo đơn UNPAID, trừ kho, xóa giỏ trong transaction
    B-->>F: orderId
    F->>B: GET /api/orders/{id}/sepay-payment
    B-->>F: QR, tài khoản, tổng tiền DB, nội dung ECO{id}
    U->>S: Quét QR và chuyển tiền thật
    S->>B: POST /api/payments/sepay/ipn + Apikey + JSON
    B->>D: Chống trùng giao dịch, khóa receipt và order, đối chiếu
    B->>D: Ghi receipt APPLIED và order PAID cùng transaction
    B-->>S: HTTP 201, success=true sau commit
    F->>B: GET /api/orders/{id} mỗi 3 giây
    B-->>F: paymentStatus=PAID
    F-->>U: Đã thanh toán, ẩn QR
```

Ngrok chuyển POST vào Vite cổng 5173; Vite proxy `/api` đến backend 8080. Webhook không cần phiên đăng nhập hoặc tab khách còn mở. Chỉ API xem đơn/QR mới cần CUSTOMER và quyền sở hữu đơn.

## 2. Ý nghĩa các class

Các đường dẫn Java dưới đây tương đối trong `backend/src/main/java/com/bookstore/`.

| Class | Vai trò |
| --- | --- |
| `payment/SePayProperties` | Đọc `app.payments.sepay`. Khi bật phải có key, mã ngân hàng QR, gateway, số và tên tài khoản. Không log key. |
| `payment/SePayDtos` | `TransferInfo` là dữ liệu QR gửi browser; `WebhookRequest` là JSON giao dịch từ SePay, có validation. Bỏ qua field ngoài hợp đồng đang dùng. |
| `payment/SePayService` | Kiểm tra API Key, quyền xem QR, lấy tiền từ đơn DB, tạo URL QR; xử lý giao dịch và cập nhật PAID trong transaction. |
| `payment/SePayController` | Cung cấp hai endpoint. Trả thông tin QR với no-store; webhook trả 201/success=true sau khi service commit, lỗi lưu trữ trả 503. |
| `entity/PaymentReceipt` | Bằng chứng giao dịch: SePay id, số tiền, tài khoản, mã chuyển khoản, đơn liên quan, thời gian và kết quả đối chiếu. Không lưu key hoặc toàn bộ dữ liệu ngân hàng. |
| `repository/PaymentReceiptRepository` | Insert không ghi đè khi SePay id trùng và khóa receipt để hai webhook cùng giao dịch không xử lý hai lần. |

Các class/file hiện có được sửa:

| Thành phần | Thay đổi |
| --- | --- |
| `ApiDtos.CheckoutRequest` | Chấp nhận COD hoặc SEPAY. |
| `OrderService` | Lưu phương thức đã chọn, kiểm tra SEPAY bật và tổng tiền hợp lệ, từ chối tái dùng request key với thông tin khác. Chặn xác nhận/giao đơn SEPAY chưa PAID. |
| `OrderController` | Nhận `recoverOnly=true` cho yêu cầu phục hồi: chỉ trả đơn đã tồn tại, không tạo đơn từ giỏ có thể đã thay đổi. |
| `Order` | Thêm `paidAt`, thời điểm backend xác nhận nhận tiền. |
| `SecurityConfig` | Cho phép gọi đúng POST `/api/payments/sepay/ipn` mà không cần JWT. API QR vẫn thuộc nhóm CUSTOMER. |
| `WriteRequestFilter` | Chỉ miễn `X-Requested-With` cho đúng POST webhook. Các thao tác khác giữ kiểm tra cũ. |
| `CheckoutPage.tsx` | Cho chọn COD/SEPAY; giữ key và dữ liệu yêu cầu trong sessionStorage theo tài khoản; retry cùng yêu cầu sau mất phản hồi. Điều hướng ngay khi biết orderId, không phụ thuộc refresh giỏ thành công. |
| `CheckoutSuccessPage.tsx` | Đọc trạng thái DB, hiển thị QR/tài khoản/số tiền/nội dung, polling 3 giây tối đa 5 phút; hết thời gian có nút kiểm tra lại. JWT được ghim cho từng request và query key. |
| `components/checkout/CheckoutOrderDetails.tsx` | Component thông tin người nhận, địa chỉ và tổng tiền, nằm bên trái trên desktop. |
| `components/checkout/CheckoutPayment.tsx` | Component QR, thông tin ngân hàng và trạng thái thanh toán, nằm bên phải; nhãn/giá trị căn theo hàng. Mobile xếp dọc hai component. |
| `AuthPage.tsx` | Cho quay về URL kết quả đơn hợp lệ sau đăng nhập, vẫn giữ allowlist redirect nội bộ. |
| `AccountPage.tsx` | Thêm link thanh toán lại đơn SEPAY chưa trả/chưa hủy, dùng đúng orderId cũ. |

## 3. Hai API mới

### Lấy QR

```http
GET /api/orders/42/sepay-payment
Authorization: Bearer <JWT_CUSTOMER>
```

Chỉ cấp QR cho đúng chủ đơn SEPAY/UNPAID/chưa hủy và khi chức năng đang bật. Tiền lấy từ `orders.total`; tài khoản nhận từ backend. Nội dung chuyển khoản ổn định là `ECO42`; số 42 là **id trong DB**, không phải chuỗi `ORD-...`.

QR dùng `https://vietqr.app/img` với query đã encode. Browser cũng hiển thị thông tin chữ để người mua kiểm tra nếu ảnh QR không tải được. Dịch vụ tạo ảnh QR nhận được số tài khoản, số tiền và mã chuyển khoản; không nhận webhook key/JWT.

Nút “Mở BIDV SmartBanking” dùng deeplink Web-call-app của VietQR tại `https://dl.vietqr.io/pay`, truyền `app=bidv`, `ba=<VA>@<mã ngân hàng nhận>`, `am`, `tn`, `bn` và URL quay về đúng đơn. Người trả dùng điện thoại đã cài BIDV, kiểm tra thông tin và xác nhận trong app; khách dùng ngân hàng khác có thể quét QR. Dữ liệu lấy từ API QR backend, không hardcode VA/số tiền hoặc đưa JWT/API Key vào URL. Chỉ hiện nút khi đơn SEPAY còn chờ và API QR không lỗi. Việc quay về trang không xác nhận PAID; trạng thái vẫn từ webhook/API đơn hàng.

Tham số theo [tài liệu VietQR deeplink](https://www.vietqr.io/deeplink), khả năng BIDV autofill theo [changelog VietQR 2.16](https://www.vietqr.io/changelog). Đã test URL/encoding/VA/amount/memo/return URL và ẩn link khi PAID/COD/hủy/lỗi QR; chưa mở hoặc xác nhận giao dịch trên ứng dụng BIDV thật.

### Nhận webhook

```http
POST /api/payments/sepay/ipn
Authorization: Apikey <KEY_DAT_TRONG_WEBHOOK>
Content-Type: application/json
```

Ví dụ cấu trúc, chỉ dùng trong test cách ly:

```json
{
  "id": 92704,
  "gateway": "Vietcombank",
  "accountNumber": "123456789",
  "code": "ECO42",
  "content": "ECO42",
  "transferType": "in",
  "transferAmount": 130000,
  "referenceCode": "BANK-92704"
}
```

Không gửi ví dụ có key thật và id giao dịch giả vào đơn Live. Payload gửi thử có `id=0` được ACK để kiểm tra kết nối, không thay đổi đơn hoặc lưu chứng từ Live.

## 4. Quy tắc xác nhận tiền

Backend chỉ tự ghi PAID khi đồng thời đúng API Key, tài khoản, gateway, tiền vào, mã `ECO{id}`, đơn SEPAY chưa trả/chưa hủy và số tiền đúng bằng tổng đơn. Tiền dùng BigDecimal, không dùng float.

| Kết quả | Xử lý |
| --- | --- |
| `APPLIED` | Đơn PAID và có paidAt. Giữ nguyên trạng thái giao hàng PENDING. |
| `REVIEW_REQUIRED` | Sai tiền/tài khoản/mã; đơn không tồn tại/đã trả/đã hủy; hoặc có giao dịch khác trả thêm cùng đơn. Giữ nguyên đơn, lưu lý do. |
| `IGNORED` | Giao dịch tiền ra, không thay đổi đơn. |
| Gửi lại cùng SePay id | Dùng receipt cũ, không ghi đè chứng từ hoặc áp dụng lần nữa. |

Receipt và order được cập nhật trong cùng transaction; unique provider_transaction_id cộng với khóa receipt/order xử lý replay và tranh chấp. Hủy đơn dùng cùng khóa order nên tiền đến sau hủy được đưa vào REVIEW_REQUIRED.

Khi mất phản hồi tạo đơn, frontend phục hồi bằng `POST /api/orders?recoverOnly=true` với cùng key/payload. Nếu đơn đã tồn tại, trả đúng đơn cũ dù giỏ hiện tại đã đổi. Nếu chưa có đơn, backend trả `CHECKOUT_RECONFIRM_REQUIRED`; frontend tải lại giỏ và yêu cầu xác nhận lại trước khi tạo đơn mới. Retry phải chờ gộp giỏ hoàn tất. Cách này tránh mua nhầm sách trong giỏ đã thay đổi ở tab khác.

Khi tắt SEPAY mới, giữ key + gateway + số tài khoản để vẫn nhận tiền của QR đã cấp; bank-code/tên hiển thị không bắt buộc cho webhook. Nếu API QR báo lỗi, frontend ẩn QR/thông tin cũ còn trong cache.

ACK `success=true` nghĩa là đã lưu và xử lý thông báo, **không có nghĩa mọi thông báo đều khớp đơn**. Các receipt cần kiểm tra được xem bằng DB trong bản đầu:

```sql
SELECT provider_transaction_id, order_id, payment_code, amount,
       processing_status, reason, received_at
FROM payment_receipts
WHERE processing_status = 'REVIEW_REQUIRED'
ORDER BY received_at DESC;
```

Không tự đổi PAID theo query string, nút bấm của khách hoặc dựa riêng vào nội dung chuyển khoản. Không tự hoàn tiền/ngược trạng thái khi có giao dịch bất thường.

**Bổ sung xử lý code rỗng:** Quan sát giao dịch thực tế có `code=null`, `content=ECO10`; bản đầu lưu cần đối soát nên đơn chưa PAID dù webhook trả 201. Backend hiện dùng nội dung chính xác `ECO<id>` nếu code rỗng, vẫn bắt buộc đúng API Key/tài khoản/VA/số tiền/trạng thái đơn. Không dò chuỗi con hoặc đoán từ nhiều mã. Receipt có lý do UNRECOGNIZED_PAYMENT_CODE được xử lý lại khi replay khớp mã gốc, tài khoản, ngân hàng, chiều tiền, số tiền và mã tham chiếu đã lưu. Không ghi đè chứng từ hoặc xử lý lại receipt đã APPLIED. Không chuyển thêm tiền; restart backend, replay đúng webhook gốc, rồi kiểm tra lại đơn.

## 5. Cách bật trên máy của bạn

1. Sao lưu DB. Trong MariaDB CLI, tại thư mục gốc repository, áp dụng **riêng V8 một lần**:

```sql
USE ecobook_db;
SOURCE backend/src/main/resources/db/migration/V8__sepay_payments.sql;
```

Backend dùng `ddl-auto=validate`; V8 phải có trước khi chạy code entity mới, kể cả khi SePay đang tắt. Không chạy lại bootstrap trên DB đang có dữ liệu.

2. Sao chép `backend/application-local.properties.example` thành `backend/application-local.properties` và điền:

```properties
app.payments.sepay.enabled=true
app.payments.sepay.webhook-api-key=<KEY_GIONG_CAU_HINH_WEBHOOK>
app.payments.sepay.bank-code=<MA_NGAN_HANG_CHO_QR>
app.payments.sepay.gateway=<TEN_GATEWAY_TRONG_JSON_SEPAY>
app.payments.sepay.account-number=<SO_TAI_KHOAN_NHAN>
app.payments.sepay.virtual-account=<SO_VA_NEU_NHAN_QUA_VA>
app.payments.sepay.account-name=<TEN_CHU_TAI_KHOAN>
FRONTEND_ORIGINS=https://defeat-city-childless.ngrok-free.dev,http://localhost:5173,http://127.0.0.1:5173
```

`bank-code` dùng cho QR; `gateway` phải khớp giá trị webhook của ngân hàng nhận. Không đoán hai giá trị luôn giống nhau. File local đã được ignore/import tường minh; không đưa key vào frontend hoặc file đang commit.

Với BIDV cá nhân của chủ tài khoản đã cung cấp trong ảnh: giữ `bank-code=BIDV`, `gateway=BIDV`, `account-number` là số tài khoản chính; đặt `virtual-account=96247ECOBOOK` (VA đang hoạt động). Đã ghi riêng VA này trong file local bị Git ignore. Ngân hàng nhận trực tiếp vào tài khoản chính có thể để virtual-account rỗng. QR trả về browser hiển thị VA khi đã cấu hình, không thay tài khoản chính dùng đối chiếu webhook.

Nếu đã chuyển tiền vào tài khoản chính trước khi đổi QR, không tự chuyển lại cho cùng đơn và không tạo webhook giả để đánh dấu PAID. Đối chiếu chứng từ ngân hàng riêng; giao dịch chưa có trong SePay không thể khắc phục bằng nút polling hoặc replay một webhook chưa từng được gửi. [Hướng dẫn BIDV cá nhân](https://docs.sepay.vn/ket-noi-bidv.html)

3. Trong SePay, giữ webhook hiện có: tiền vào, JSON, API Key, URL đã chọn. Kiểm tra bật retry khi server trả lỗi. Cấu hình nhận diện mã `ECO` với hậu tố số phù hợp id đơn (1–19 chữ số), thử trường `code` trước khi lọc bỏ giao dịch không có mã. Nếu code rỗng, backend chỉ nhận khi toàn bộ content là ECO<id>; chuỗi có thêm lời nhắn cần cấu hình trích mã đúng, không dò đơn bằng contains(content).

4. IntelliJ chạy backend với working directory `backend`. Trong frontend chạy `npm run dev`. Terminal riêng:

```powershell
ngrok http http://127.0.0.1:5173 --url https://defeat-city-childless.ngrok-free.dev
```

5. Gửi thử webhook kiểm tra 201/JSON. Sau đó chủ tài khoản tự tạo một đơn có tổng nhỏ, xem đúng tài khoản/số tiền/nội dung rồi tự chuyển tiền thật. Đối chiếu ngân hàng -> giao dịch Live SePay -> log webhook -> receipt APPLIED -> order PAID -> UI.

6. Replay cùng giao dịch phải không tạo thêm receipt hoặc đổi kho. Nếu tunnel ngừng/hết hạn mức, xem log SePay và replay sau khi backend hoạt động; không dựa vào timeout UI để chuyển tiền thêm.

## 6. Kiểm chứng và giới hạn

Đã có test service, API/security, đặt đơn từ giỏ, retry, chống trùng đồng thời, rollback, hủy đồng thời nhận tiền, QR theo chủ đơn và frontend phục hồi/polling. Sau sửa BIDV VA: backend chạy 134 test, 0 lỗi, 1 test được bỏ qua vì cần môi trường riêng; frontend 22 file/94 test thành công ở lượt kiểm tra trước (sửa VA chỉ đổi backend); TypeScript đã kiểm tra thành công. `npm run build` chuẩn bị chặn ở tiến trình esbuild (`spawn EPERM`), chưa có bằng chứng build thành công. Một số test UI hiện có in cảnh báo jsdom `getComputedStyle`, nhưng không có test thất bại. Chi tiết kết quả cuối được ghi trong ledger triển khai; báo cáo này không coi test H2 là xác nhận MariaDB Live.

Backend tests chạy với H2 MySQL mode. Test `SePayWebhookApiTest` có thể chạy trên MariaDB `ecobook_test` qua biến `SEPAY_TEST_DB_URL`, `SEPAY_TEST_DB_DRIVER`, `SEPAY_TEST_DB_USER`, `SEPAY_TEST_DB_PASSWORD`; guard chặn DB khác. Test dùng create-drop, chỉ dành cho DB test được phép xóa.

Đã xác minh một giao dịch Live BIDV VA: giao dịch SePay 102748321, 40.000đ, nội dung ECO10. Sau khi chủ tài khoản restart backend mới và replay nguyên webhook qua ngrok, truy vấn DB chỉ đọc xác nhận order 10 PAID và receipt cũ APPLIED, không ghi SQL trực tiếp hay tạo giao dịch ngân hàng mới. Chưa kiểm tra concurrency/load trên MariaDB hoặc hạn mức free; không suy rộng từ một giao dịch thành nghiệm thu mọi tình huống. Việc chạy V8 trên DB hiện có do chủ tài khoản thực hiện, không có thao tác migration Live từ agent.

Không có tự hết hạn đơn, đối soát định kỳ, màn hình receipt hoặc hoàn tiền tự động. Đơn UNPAID tiếp tục giữ kho đến khi hủy; tiền sai/thừa/thiếu hoặc đến sau hủy cần xử lý thủ công bằng bằng chứng ngân hàng.

## 7. Quyết định triển khai và rà soát

- Làm trên nhánh feature hiện có, giữ thay đổi từ trước; không tạo worktree/commit do phạm vi ghi Git của môi trường. Đánh đổi: chưa có ranh giới revert riêng cho tính năng.
- Theo dõi tiến độ bằng ledger PowerShell trong `.superpowers/sdd/2026-11-26-sepay-bank-transfer/`, thay script Bash không có ở máy này. Đánh đổi: không có bộ tự đánh dấu task/commit của skill.
- Không chạy migration Live, sửa dashboard, điền secret giả hoặc chuyển tiền. Đánh đổi: cần chủ tài khoản hoàn tất bước bật và xác minh giao dịch thật.
- Cột payment_code dài 255 thay vì 32 để giữ mã lạ nhận được cho đối soát, vẫn có validation giới hạn độ dài. Đánh đổi: cột rộng hơn.
- Chỉ giữ pending request khi kết quả chưa xác định; lỗi bị từ chối rõ ràng cho phép sửa thông tin. Đánh đổi: cần phân loại đúng lỗi trước commit; các lỗi không chắc chắn vẫn dùng key cũ.
- Frontend test dùng cấu hình tạm bị Git ignore với TypeScript transpile/native loader/preserveSymlinks do sandbox chặn esbuild và `net use`. Đánh đổi: chưa xác minh build bằng toolchain chuẩn ngoài sandbox; cấu hình sản phẩm và dependency giữ nguyên.
- Thêm link thanh toán trong AccountPage để mở lại QR của đơn cũ. Đánh đổi: thêm một caller phải giữ điều kiện đơn chưa trả/chưa hủy.
- Phục hồi chỉ tra đơn cũ, không tự tạo lại từ giỏ hiện tại. Đánh đổi: khi lần đầu chưa tới server, khách cần xác nhận lại giỏ một lần.

Đã có một lượt rà soát độc lập và sửa bốn vấn đề quan trọng bằng test tái hiện: chờ merge khi retry; phục hồi không tự mua giỏ đã đổi; ẩn QR cache khi API lỗi; nhận webhook đơn cũ khi thiếu cấu hình chỉ dùng hiển thị QR.

Các mục nhỏ để lại: một số ghi chú COD cũ ở OrderSummary/chi tiết tài khoản/nhãn thao tác admin; một số nút hủy/xác nhận vẫn xuất hiện dù backend sẽ từ chối; chưa có thông báo riêng đúng thời điểm polling dừng sau 5 phút (nút Kiểm tra lại luôn hiện khi còn chờ). Những mục này không cho phép vượt kiểm tra thanh toán ở backend.

Rà soát không xác minh MariaDB, migration Live, tunnel, ngân hàng hoặc tiền thật; giữ các bước này là nghiệm thu riêng của chủ tài khoản. Đã bổ sung test hai giao dịch khác id cùng vào một đơn để kiểm tra chỉ một APPLIED, giao dịch còn lại cần đối soát.

Trong lúc triển khai, V1/V7 bị xóa và V4 thay đổi ngoài phần sửa SePay; giữ nguyên các thay đổi đó. Bootstrap hiện vẫn tham chiếu V7, nên cần thống nhất lại bộ migration trước khi dùng bootstrap để cài DB mới. Với DB hiện có, hướng dẫn ở trên chỉ áp dụng V8 sau khi kiểm tra schema/backup.

Nguồn hợp đồng: [Webhook và ACK](https://developer.sepay.vn/vi/sepay-webhooks/tich-hop-webhook), [API Key](https://developer.sepay.vn/vi/sepay-webhooks/xac-thuc), [QR](https://developer.sepay.vn/vi/sepay-webhooks/tao-qr-va-form-thanh-toan), [mã thanh toán](https://developer.sepay.vn/vi/sepay-webhooks/cau-hinh-ma-thanh-toan).
