# EcoBook — Website bán sách

Frontend React/TypeScript + REST API Spring Boot + MariaDB. Luồng hiện có: tìm sách → thêm giỏ → đăng ký/đăng nhập → áp mã giảm giá → đặt COD → xem xác nhận đơn. Tìm kiếm ngữ nghĩa dùng Spring AI + Ollama + MariaDB Vector và có thể bật/tắt.

## Setup và chạy sau khi clone

Hướng dẫn dưới đây dùng Windows PowerShell và HeidiSQL. Cần chạy **MariaDB, backend và frontend**; chạy thêm **Ollama** nếu muốn tìm theo ý nghĩa. Không cần Docker, API key Google hoặc model chat.

### 1. Cài công cụ và kiểm tra môi trường

| Công cụ | Phiên bản dùng cho dự án | Việc cần làm |
|---|---|---|
| [Git](https://git-scm.com/downloads) | Git CLI | Cài để clone repository |
| [JDK](https://adoptium.net/temurin/releases/?version=21) | **JDK 21** | Cài JDK, đặt `JAVA_HOME` tới thư mục JDK và thêm `%JAVA_HOME%\bin` vào PATH |
| [Maven](https://maven.apache.org/download.cgi) | **3.6.3+**, có thể dùng 3.9.x | Giải nén/cài và thêm thư mục `bin` vào PATH; hoặc dùng Maven đi kèm IntelliJ |
| [Node.js](https://nodejs.org/en/download) | **Nhánh 22, từ 22.12 trở lên**, kèm npm | Cài Node/npm, không cần cài React hoặc Vite toàn cục |
| [MariaDB Community Server](https://mariadb.org/download/) | **11.8.9** | Cài database server, nhớ mật khẩu đã đặt và khởi động dịch vụ MariaDB |
| [HeidiSQL](https://www.heidisql.com/download.php) | Công cụ quản lý SQL | Có thể cài cùng MariaDB; HeidiSQL không thay thế database server |
| [Ollama](https://ollama.com/download/windows) | Bản hỗ trợ `embeddinggemma` | Cần khi bật semantic search, model tải ở bước 4 |
| IntelliJ IDEA / VS Code | Tùy chọn | Có thể chạy hoàn toàn bằng terminal |

Sau khi cài hoặc đổi PATH, mở **PowerShell mới**, chạy:

```powershell
git --version
java -version
javac -version
mvn -v
node -v
npm.cmd -v
```

`java`, `javac` và Java home mà `mvn -v` hiển thị cần dùng JDK 21. Nếu chỉ có Maven của IntelliJ thì `mvn` có thể chưa có trong PATH; dùng cách chạy IntelliJ/start.ps1 ở bước 5. Lần đầu cần mạng để tải dependency Maven/npm và model Ollama. Dự án giữ Spring Boot 3.5.13 và Spring AI 1.1.8, không cần nâng major để setup. Yêu cầu Node theo [Vite 7](https://v7.vite.dev/guide/), Maven theo [Spring Boot 3.5](https://docs.spring.io/spring-boot/3.5/system-requirements.html).

### 2. Clone repository

Thay URL ví dụ bên dưới bằng URL clone của repository:

```powershell
git clone https://github.com/TEN_TAI_KHOAN/TEN_REPOSITORY.git book-store
cd book-store
```

Các bước tiếp theo dùng thư mục `book-store` vừa clone, không yêu cầu ổ `D:` hoặc đường dẫn trên máy tác giả. Không sao chép `.m2`, `node_modules`, `target` hoặc mật khẩu từ máy người khác.

### 3. Khởi tạo MariaDB bằng HeidiSQL

1. Mở HeidiSQL, tạo phiên kết nối MariaDB: host `127.0.0.1`, port `3306` nếu bạn giữ mặc định, user và mật khẩu đã đặt khi cài.
2. Với **môi trường mới**, mở [backend/database.sql](backend/database.sql) bằng chức năng Load SQL file hoặc trong query tab, rồi thực thi toàn bộ file.
3. Script tự tạo/chọn `ecobook_db`, tạo bảng nghiệp vụ và `book_search_vectors`, nạp **84 sách mẫu**. Vector chưa có dữ liệu; backend sẽ tạo khi bật AI và Ollama sẵn sàng.
4. Kiểm tra bằng SQL:

```sql
SELECT DATABASE(), VERSION();
SELECT COUNT(*) AS books FROM ecobook_db.books;
SELECT COUNT(*) AS vectors FROM ecobook_db.book_search_vectors;
```

Ngay sau import mới: `books = 84`, `vectors = 0`. MariaDB 11.8.9 hỗ trợ `VECTOR(768)` và index cosine; không thay bằng MySQL hoặc MariaDB cũ khi chạy script này. [Tài liệu MariaDB Vector](https://mariadb.com/docs/server/reference/sql-structure/vectors/vector-overview).

**Quan trọng:** `database.sql` là script **khởi tạo/reset**, có `DROP TABLE` và xóa dữ liệu cũ của các bảng được tạo lại, gồm tài khoản, đơn hàng và vector. Chỉ chạy trên dữ liệu mẫu có thể xóa; sao lưu trước nếu cần. Không chạy lại khi cập nhật code/giao diện hoặc chỉ bật AI.

Nếu đã có database nghiệp vụ đúng schema và chỉ thiếu bảng vector, chọn đúng database rồi chạy riêng [V1__book_search_vectors.sql](backend/src/main/resources/db/migration/V1__book_search_vectors.sql). Nếu vừa import `database.sql` bản hiện tại thì không cần chạy thêm V1. Backend dùng `ddl-auto=validate`, không tự tạo/reset bảng và không tự chạy các file SQL này.

### 4. Chuẩn bị Ollama cho tìm kiếm ngữ nghĩa

Mở ứng dụng Ollama và giữ chạy nền. Trong PowerShell:

```powershell
ollama pull embeddinggemma
ollama list
Invoke-RestMethod http://localhost:11434/api/tags
```

Danh sách cần có `embeddinggemma:latest`, API cần kết nối được. Không cần chọn ứng dụng trong màn hình Apps hoặc chạy model chat. Spring AI sẽ gọi embedding model qua API local; không cần `ollama run` để giữ một phiên chat. [Ollama trên Windows](https://docs.ollama.com/windows).

Nếu chỉ muốn chạy catalog/mua hàng trước, có thể bỏ qua bước Ollama và để semantic disabled ở bước 5; tìm theo từ khóa vẫn dùng được.

### 5. Cấu hình và chạy backend

Mở terminal tại thư mục project vừa clone:

```powershell
cd backend
if (-not (Test-Path application-local.properties)) {
    Copy-Item application-local.properties.example application-local.properties
}
```

Mở `backend/application-local.properties`, điền **thông tin của máy bạn**:

```properties
spring.datasource.url=jdbc:mariadb://localhost:3306/ecobook_db
spring.datasource.username=YOUR_DB_USER
spring.datasource.password=YOUR_DB_PASSWORD
app.jwt-secret=REPLACE_WITH_YOUR_RANDOM_SECRET
app.search.semantic.enabled=true
app.search.semantic.base-url=http://localhost:11434
```

Thay user/password, host/cổng nếu bạn cài khác mặc định. JWT secret phải là chuỗi ngẫu nhiên ít nhất 32 byte; không giữ nguyên placeholder. Có thể sinh 32 byte ngẫu nhiên trong PowerShell rồi chép chuỗi Base64 xuất ra vào `app.jwt-secret`:

```powershell
$jwtBytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($jwtBytes)
[Convert]::ToBase64String($jwtBytes)
$rng.Dispose()
```

File local chứa secret và bị Git ignore. Không commit hoặc đưa JWT secret/mật khẩu database vào frontend. Nếu bỏ qua Ollama thì đặt `app.search.semantic.enabled=false`.

Chạy từ **thư mục `backend`** để đường dẫn import file local đúng:

```powershell
mvn spring-boot:run
```

Giữ terminal này mở. Nếu Maven chỉ có trong IntelliJ, dùng script tìm Maven trong PATH hoặc thư mục cài IntelliJ trên Windows:

```powershell
powershell -ExecutionPolicy Bypass -File .\start.ps1
```

Hoặc mở `backend/pom.xml` bằng IntelliJ, chọn Project SDK/Maven Runner JDK 21, chạy `BookstoreApplication` và đặt Working directory là thư mục `backend`. Tomcat được Spring Boot chạy sẵn, không cần cài riêng.

Kiểm tra backend:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Mong đợi `status: UP`. Swagger: `http://localhost:8080/swagger-ui.html`; catalog: `http://localhost:8080/api/books`.

### 6. Cài dependency và chạy frontend

Mở **terminal thứ hai** tại thư mục project vừa clone:

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

`npm ci` dùng đúng `package-lock.json` trong Git. Mở URL Vite hiển thị, mặc định **http://127.0.0.1:5173**. Giữ hostname này nhất quán khi dùng để cookie giỏ hàng hoạt động ổn định. Frontend proxy `/api` và `/files` tới backend `http://localhost:8080`.

Nếu đổi cổng backend, sửa proxy trong `frontend/vite.config.ts`; nếu đổi origin frontend, sửa `app.allowed-origins` trong cấu hình local backend cho khớp. Không cần file `.env` frontend để chạy cấu hình mặc định.

### 7. Kiểm tra sau khi chạy

1. Trang chủ có catalog; mỗi trang yêu cầu **15 sách**, trên màn hình rộng là 5 cột × 3 hàng, trang cuối lấy số còn lại.
2. Khi bật AI, giữ Ollama chạy và chờ đồng bộ: job đầu đợi khoảng 5 giây, sau đó chạy cách nhau 60 giây tính từ khi job trước hoàn tất. Lần đầu có thể lâu hơn do tải model/tạo vector.
3. Chọn Tất cả sách, sort Phù hợp nhất, thử tên `Atomic Habits` hoặc câu `xây dựng thói quen nhỏ để thay đổi bản thân`. Đây là câu để kiểm tra, không bảo đảm model luôn trả đúng một cuốn.
4. Mở Network → request `/api/books` → Response: `search.mode=hybrid`, `search.status=READY` cho biết đã chạy tìm kết hợp; keyword/INDEXING hoặc UNAVAILABLE nghĩa là lần đó fallback. READY vẫn có thể không có match.
5. Đăng ký Customer mới để thử mua hàng. Hai tài khoản seed là dữ liệu lịch sử **bị khóa**, không có mật khẩu đăng nhập. Không có tài khoản Admin/mật khẩu dùng chung mặc định.
6. Thêm sách còn hàng vào giỏ, đăng nhập, thử mã `ECO10` hoặc `SACH20K` khi đủ điều kiện, nhập địa chỉ và đặt **COD**; không có bước thanh toán online bắt buộc.

Admin là tùy chọn: đặt biến môi trường `ADMIN_EMAIL` và `ADMIN_PASSWORD` trước khi khởi động backend; mật khẩu ít nhất 8 ký tự, không quá 72 byte UTF-8. Backend chỉ tạo nếu email chưa có. Chưa có UI quản trị đầy đủ, không cần Admin để thử luồng mua hàng.

### 8. Lỗi setup thường gặp

| Hiện tượng | Kiểm tra |
|---|---|
| Không nhận `java`, `javac`, `mvn`, `node` | Cài đúng công cụ, PATH/JAVA_HOME và mở terminal mới; Maven phải chạy bằng JDK 21 |
| `Access denied` / không kết nối MariaDB | Dịch vụ MariaDB đang chạy, đúng cổng, user/password trong file local |
| Hibernate báo thiếu bảng/cột | Đã import `backend/database.sql` trên môi trường mới chưa? Có chọn đúng database trong URL không? Không tự đổi `ddl-auto` để che schema thiếu |
| SQL lỗi ở `VECTOR(768)` | Kiểm tra server thật bằng `SELECT VERSION()`; dùng MariaDB 11.8.9 theo hướng dẫn, không chỉ kiểm tra phiên bản HeidiSQL |
| JWT secret không hợp lệ | Điền secret ngẫu nhiên tối thiểu 32 byte và chạy lại từ thư mục backend |
| Backend chạy nhưng UI không lấy sách | Kiểm tra health/API và proxy 8080 trong vite.config.ts; xem Network/terminal |
| Search chỉ theo từ khóa | Kiểm tra cờ enabled, Ollama API/model, bảng vector và trạng thái đồng bộ; xem [VectorDatabase.md](VectorDatabase.md) |
| Cổng 8080/5173 đã bận | Dừng phiên chạy cũ hoặc đổi cổng và cập nhật proxy/origin tương ứng |
| Ảnh bìa không tải | Bìa mẫu dùng URL ngoài; kiểm tra kết nối mạng/quyền truy cập nguồn ảnh |

Các biến môi trường backend hỗ trợ: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `PORT`, `FRONTEND_ORIGINS`, `COOKIE_SECURE`, `SEMANTIC_SEARCH_ENABLED`, `OLLAMA_BASE_URL`. Thuộc tính ghi cụ thể trong file local có thể ghi đè mặc định dùng biến môi trường; khi muốn chuyển sang env, sửa/xóa thuộc tính local tương ứng.

## Công nghệ và cấu trúc

| Thành phần | Công nghệ |
|---|---|
| Backend | Java 21, Spring Boot 3.5.13, Security, JPA, MapStruct |
| Frontend | React 19, TypeScript, Vite 7, Ant Design 5, Tailwind CSS 3 |
| Database | MariaDB 11.8.9, database mặc định ecobook_db |
| Semantic search | Spring AI 1.1.8, Ollama EmbeddingGemma 300M, vector 768 chiều |

```text
book-store/
├── backend/
│   ├── database.sql                         # Khởi tạo/reset dữ liệu mẫu + bảng vector
│   ├── application-local.properties.example # Mẫu cấu hình, không có secret thật
│   └── src/main/resources/db/migration/     # V1 bổ sung vector cho DB nghiệp vụ đã có
├── frontend/
├── README.md
└── VectorDatabase.md                        # Học lý thuyết và đọc code tìm kiếm
```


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

Chạy Ollama và tải model `ollama pull embeddinggemma`. `backend/database.sql` bản hiện tại đã tạo bảng vector cho môi trường mới. Nếu database nghiệp vụ cũ chưa có bảng này, chọn đúng database trong HeidiSQL và chạy riêng [V1__book_search_vectors.sql](backend/src/main/resources/db/migration/V1__book_search_vectors.sql); không chạy lại script reset để bật AI.

Đặt trong `backend/application-local.properties` rồi restart backend:

```properties
app.search.semantic.enabled=true
app.search.semantic.base-url=http://localhost:11434
```

Spring AI dùng model EmbeddingGemma 300M tạo vector 768 chiều cho mỗi sách ACTIVE và câu tìm; lưu/truy vấn bằng MariaDBVectorStore trong bảng `book_search_vectors`. Job nền quét mỗi 60 giây, hash giúp chỉ tạo lại vector khi nội dung đổi. Java gộp thứ hạng keyword/semantic bằng RRF rồi đọc lại dữ liệu thật, lọc/sort/phân trang. Bản đầu giữ giới hạn 5.000 sách và chưa cache câu tìm.

AI tắt, chỉ mục chưa đủ hoặc Ollama/bảng vector lỗi thì dùng SQL từ khóa. Metadata `search.mode=hybrid`, `search.status=READY` xác nhận luồng kết hợp. Không cần API key Google; không trộn vector Gemini cũ. Xem [hướng dẫn dễ thực hành](backend/README.md) và [hướng dẫn từ lý thuyết đến code](VectorDatabase.md).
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
