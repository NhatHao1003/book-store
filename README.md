# EcoBook — Website bán sách

EcoBook gồm frontend React/TypeScript và REST API Spring Boot, lưu dữ liệu trong MariaDB. Luồng đã triển khai: xem và tìm sách → thêm giỏ → đăng ký/đăng nhập Customer → áp mã giảm giá → đặt hàng COD → xem xác nhận đơn.

## Công nghệ và cấu trúc

| Thành phần | Công nghệ |
|---|---|
| Backend | Java 21, Spring Boot 3.5.13, Spring Security, Spring Data JPA |
| Frontend | React 19, TypeScript, Vite 7, Ant Design 5, Tailwind CSS 3 |
| Database | MariaDB, mặc định database `ecobook_db` |
| Tìm kiếm ngữ nghĩa | Spring AI 1.1.8, Ollama EmbeddingGemma, MariaDB Vector; tùy chọn bật |

```text
book-store/
├── backend/              # REST API, nghiệp vụ, bảo mật, tìm kiếm và database.sql
├── frontend/             # Giao diện web
└── README.md             # Hướng dẫn chung
```

## Chuẩn bị môi trường

- JDK 21 và Maven 3.6.3 trở lên; có thể dùng Maven tích hợp trong IntelliJ IDEA.
- Node.js 22.12 trở lên và npm để chạy frontend Vite 7.
- MariaDB đang chạy, tài khoản có quyền truy cập database ứng dụng.
- Kết nối mạng để tải dependency/model; Ollama chạy local nếu bật tìm kiếm ngữ nghĩa.

## Chạy project

### 1. Chuẩn bị database

Nếu đã có `ecobook_db` với schema hiện tại, giữ nguyên database đó. Backend dùng `ddl-auto=validate`, không tự tạo bảng hoặc chạy SQL khởi tạo.

Với môi trường mới, mở [backend/database.sql](backend/database.sql) bằng HeidiSQL hoặc công cụ MariaDB và kiểm tra trước khi thực thi. **Đây là script reset, xóa dữ liệu cũ trong database đích. Chỉ chạy khi khởi tạo môi trường có thể xóa dữ liệu.** Không cần chạy lại SQL khi cập nhật giao diện hoặc bật tìm kiếm ngữ nghĩa.

Trên database có sẵn, dùng migration bổ sung V1 cho bảng vector; xem hướng dẫn backend khi dựng môi trường khác. Không chạy lại SQL reset.

### 2. Cấu hình và chạy backend

Mở terminal PowerShell tại thư mục gốc project:

```powershell
cd backend
# Chỉ copy khi chưa có file cấu hình local; không ghi đè file đang dùng.
if (-not (Test-Path application-local.properties)) {
    Copy-Item application-local.properties.example application-local.properties
}
```

Mở `backend/application-local.properties`, điền thông tin của môi trường chạy:

```properties
spring.datasource.url=jdbc:mariadb://localhost:3306/ecobook_db
spring.datasource.username=YOUR_DB_USER
spring.datasource.password=YOUR_DB_PASSWORD
app.jwt-secret=REPLACE_WITH_RANDOM_SECRET_OF_AT_LEAST_32_BYTES
```

Thay JWT secret bằng giá trị ngẫu nhiên ít nhất 32 byte. File local chứa thông tin riêng, được backend gitignore; không đưa giá trị thật vào mã nguồn hoặc frontend.

Chạy từ thư mục `backend` để ứng dụng đọc đúng file local:

```powershell
mvn spring-boot:run
```

Hoặc dùng script tìm Maven trong PATH/IntelliJ:

```powershell
powershell -ExecutionPolicy Bypass -File .\start.ps1
```

Các địa chỉ mặc định:

| Địa chỉ | Công dụng |
|---|---|
| `http://localhost:8080/actuator/health` | Kiểm tra backend |
| `http://localhost:8080/api/books` | API catalog |
| `http://localhost:8080/swagger-ui.html` | Tài liệu API tương tác |

Có thể thay cấu hình bằng biến môi trường `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `PORT`, `FRONTEND_ORIGINS`, `COOKIE_SECURE`. Nếu file local đặt giá trị cụ thể, cần sửa/xóa thuộc tính tương ứng khi muốn dùng giá trị từ biến môi trường.

### 3. Chạy frontend

Mở terminal thứ hai tại thư mục gốc project:

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

Mở địa chỉ Vite in ra, mặc định `http://127.0.0.1:5173`. Giữ nguyên hostname khi sử dụng để duy trì cookie giỏ hàng. Frontend chuyển request `/api` qua Vite proxy đến `http://localhost:8080`.

Nếu đổi cổng backend, cập nhật proxy trong `frontend/vite.config.ts`. Nếu đổi origin frontend, cập nhật `FRONTEND_ORIGINS` của backend cho phù hợp.

### 4. Thử luồng mua hàng

1. Mở trang chủ, tìm/lọc sách và vào trang chi tiết.
2. Thêm sách còn hàng vào giỏ; thử thay số lượng hoặc tải lại trang.
3. Đăng ký Customer mới. Tài khoản lịch sử trong seed bị khóa và không có mật khẩu dùng để đăng nhập.
4. Vào giỏ/checkout, thử mã `ECO10` hoặc `SACH20K` nếu mã còn hiệu lực và đơn đủ điều kiện.
5. Nhập thông tin nhận hàng, xác nhận và đặt COD.
6. Kiểm tra mã đơn và thông tin trên trang xác nhận; dữ liệu được đọc lại từ API.

## Cách các chức năng hoạt động

### Xem, tìm và lọc sách

Trang chủ lấy thể loại và catalog từ `GET /api/categories`, `GET /api/books`. Backend chỉ trả sách `ACTIVE`, xử lý bộ lọc thể loại/giá/còn hàng, sắp xếp và phân trang. Trang `/books/:id` đọc chi tiết từ `GET /api/books/{id}` và cho chọn số lượng thêm giỏ.

Khi bật tìm kiếm ngữ nghĩa, backend kết hợp kết quả từ khóa với độ gần nghĩa của vector bằng RRF. Tên sách khớp chính xác được ưu tiên. Các điều kiện giá và tồn kho vẫn dùng bộ lọc riêng; câu như “dưới 150 nghìn” chưa tự chuyển thành bộ lọc giá.


### Đăng ký, đăng nhập và đăng xuất

Đăng ký công khai luôn tạo `CUSTOMER`; mật khẩu lưu bằng BCrypt. Đăng nhập trả JWT, frontend lưu token trong localStorage và dùng Redux cho trạng thái auth. Backend kiểm tra token và tài khoản, từ chối tài khoản `BLOCKED`.

Đăng nhập/đăng ký đổi session ID và giữ giỏ hiện tại. Frontend hủy request giỏ Guest còn chạy, rồi chờ tải lại giỏ trước khi điều hướng. Đăng xuất thu hồi token của tài khoản và hủy session giỏ. Admin không được đặt hàng; không có đăng ký Admin công khai hoặc mật khẩu Admin mặc định.

### Giỏ hàng

Guest và Customer đều dùng giỏ lưu trong `HttpSession` phía backend. Cookie `JSESSIONID` nhận diện phiên; giỏ chỉ lưu `bookId → quantity`, không lưu trong database hoặc localStorage. Giá và tồn kho được đọc lại từ database khi tính giỏ.

Giỏ giữ qua reload/đăng nhập trong cùng phiên; hết session hoặc đăng xuất sẽ mất giỏ. Backend kiểm tra số lượng khi thêm/sửa và báo sách không còn khả dụng trước khi checkout.

### Mã giảm giá và phí giao hàng

Customer áp mã qua `POST /api/promotions/validate`. Backend kiểm tra trạng thái, thời hạn, lượt dùng, giá trị đơn tối thiểu và mức giảm tối đa; mã đã áp lưu trong session và được kiểm tra lại khi giỏ thay đổi hoặc đặt hàng.

Phí giao mặc định 30.000₫, miễn phí khi tạm tính đạt 300.000₫. Mã seed `ECO10` giảm 10%, tối đa 30.000₫ cho đơn từ 150.000₫; `SACH20K` giảm 20.000₫ cho đơn từ 200.000₫. Hiệu lực thực tế phụ thuộc database và thời điểm sử dụng. Frontend hiển thị tổng tiền do server trả về.

### Đặt hàng và thanh toán COD

`POST /api/orders` yêu cầu Customer, giỏ hợp lệ và `Idempotency-Key`. Trong một transaction, backend kiểm tra/khóa dữ liệu liên quan, đọc giá hiện tại, tính tổng, trừ kho, tăng lượt dùng mã và lưu đơn cùng bản chụp tên/giá sách.

Gửi lại cùng key của tài khoản trả đơn cũ, tránh tạo đơn hoặc trừ kho lần hai. Nếu xử lý thất bại, transaction rollback và giữ giỏ. Giỏ chỉ xóa sau khi tạo đơn mới commit thành công.

Đơn COD mới có trạng thái `PENDING`, thanh toán `UNPAID`. Trang `/checkout/success?order={id}` đọc lại đơn qua `GET /api/orders/{id}`; chỉ chủ đơn được xem. Đặt đơn thành công chưa có nghĩa đã giao hoặc đã thu tiền.

### Tìm kiếm Spring AI/Ollama

Chạy Ollama và tải model `ollama pull embeddinggemma`. Trên MariaDB 11.8.9, chọn đúng database trong HeidiSQL và chạy migration bổ sung [V1__book_search_vectors.sql](backend/src/main/resources/db/migration/V1__book_search_vectors.sql); không chạy lại script reset.

Đặt trong `backend/application-local.properties` rồi restart backend:

```properties
app.search.semantic.enabled=true
app.search.semantic.base-url=http://localhost:11434
```

Spring AI dùng model EmbeddingGemma 300M tạo vector 768 chiều cho mỗi sách ACTIVE và câu tìm; lưu/truy vấn bằng MariaDBVectorStore trong bảng `book_search_vectors`. Job nền quét mỗi 60 giây, hash giúp chỉ tạo lại vector khi nội dung đổi. Java gộp thứ hạng keyword/semantic bằng RRF rồi đọc lại dữ liệu thật, lọc/sort/phân trang. Bản đầu giữ giới hạn 5.000 sách và chưa cache câu tìm.

AI tắt, chỉ mục chưa đủ hoặc Ollama/bảng vector lỗi thì dùng SQL từ khóa. Metadata `search.mode=hybrid`, `search.status=READY` xác nhận luồng kết hợp. Không cần API key Google; không trộn vector Gemini cũ. Xem [hướng dẫn dễ thực hành](backend/README.md) và [kết quả kiểm chứng](docs/SPRING_AI_VERIFICATION.md).
## Kiến trúc xử lý

```mermaid
flowchart LR
    UI[React / Vite] -->|REST API| BE[Spring Boot: Security và Controller]
    BE --> Service[Service: nghiệp vụ và transaction]
    Service --> Repo[Spring Data JPA]
    Repo --> DB[(MariaDB)]
    Service <--> Session[HttpSession: giỏ hàng]
    Service --> Search[Tìm kiếm: chỉ mục và xếp hạng]
    Search -->|Spring AI tạo embedding| Ollama[Ollama local]
    Search -->|Spring AI truy vấn vector| DB
```

TanStack Query quản lý dữ liệu server. Axios gửi cookie phiên và JWT khi đăng nhập; request ghi có `X-Requested-With: XMLHttpRequest`. Backend quyết định phân quyền, validation, giá và tổng tiền. Lỗi API được hiển thị trên giao diện; không tự thay bằng dữ liệu bán hàng mô phỏng.

## Kiểm tra và build


Backend, từ thư mục `backend`:

```powershell
mvn test
```

Test mặc định dùng H2 in-memory riêng. Hướng dẫn dùng MariaDB `ecobook_test` nằm trong README backend; không trỏ suite tạo/xóa schema vào database ứng dụng.

Frontend, từ thư mục `frontend`:

```powershell
npm.cmd run typecheck
npm.cmd test
npm.cmd run build
```

Build frontend tạo thư mục `frontend/dist`; đây là bước build, cần cấu hình hosting/proxy riêng khi triển khai.

## Phạm vi hiện tại và tài liệu

Các luồng trên đã có code. Chưa triển khai giao diện/API quản trị đầy đủ, email xác nhận, VNPay, hủy đơn, lịch sử đơn phân trang, gửi đánh giá mới hoặc chatbot. Dữ liệu mẫu có đơn/đánh giá/tin tức không đồng nghĩa đã có chức năng tương ứng.

Test mặc định dùng H2/mock; integration vector thật được bật riêng bằng biến môi trường trên database test có guard. Đã có phép đo API Ollama/MariaDB trên catalog 84 sách; xem báo cáo kiểm chứng, bao gồm giới hạn nhãn/chất lượng và frontend chưa kiểm tra trực quan.

- [Backend: API, cấu hình, tìm kiếm và kiểm thử](backend/README.md)
- [Học Spring AI và MariaDB Vector từ lý thuyết đến từng dòng code](VectorDatabase.md)
- [Frontend: giao diện, công cụ và luồng sử dụng](frontend/README.md)
