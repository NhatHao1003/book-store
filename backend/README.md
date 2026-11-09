# EcoBook REST API

Java 21, Spring Boot 3.5.13, Spring Security 6, Spring Data JPA, MariaDB. API dùng DTO/ProblemDetail; Swagger tại `/swagger-ui.html`.

## Khởi động

1. Dùng database MariaDB `ecobook_db` đã được khởi tạo. Chỉ dùng [database.sql](database.sql) khi chuẩn bị database mới: **đây là script reset, xóa dữ liệu cũ**, gồm các đơn/tài khoản nếu đã tồn tại. Không chạy lại script khi chỉ cập nhật chức năng tìm kiếm; backend không tự chạy SQL này.
2. Copy `application-local.properties.example` thành `application-local.properties` nếu chưa có, điền thông tin DB và JWT secret ngẫu nhiên ít nhất 32 byte. File local bị gitignore; không commit file thật hoặc ghi đè cấu hình đang dùng.
3. Chạy từ thư mục `backend`: `mvn spring-boot:run`, hoặc `powershell -ExecutionPolicy Bypass -File .\start.ps1` (tìm Maven trong PATH/IntelliJ).
4. Chạy `npm.cmd install` rồi `npm.cmd run dev` trong `frontend`; Vite proxy `/api` sang `localhost:8080`. Dùng nhất quán một hostname frontend để giữ cookie phiên.

Backend mặc định kết nối `localhost:3306/ecobook_db`, không tạo/chỉnh schema (`ddl-auto=validate`, SQL init off). Env có thể thay đổi: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (tối thiểu 32 byte), `PORT`, `FRONTEND_ORIGINS`, `COOKIE_SECURE`.

Seed có 84 sách, 6 thể loại, 67 tác giả, 9 NXB, 4 mã giảm giá, 2 tài khoản lịch sử BLOCKED, 1 đơn mẫu DELIVERED, 1 review và 4 tin. Hai tài khoản mẫu không có mật khẩu đăng nhập. **Tạo Customer mới bằng giao diện đăng ký**. Không có mật khẩu Admin mặc định; nếu cần, đặt `ADMIN_EMAIL` và `ADMIN_PASSWORD` (8+ ký tự) khi khởi động để tạo Admin đầu tiên. Admin không được đặt hàng.

## API đã triển khai

| Method | URL | Nội dung/quyền |
|---|---|---|
| GET | `/api/ping`, `/actuator/health` | Kiểm tra dịch vụ |
| GET | `/api/categories` | Thể loại |
| GET | `/api/books?q=&categoryId=&sort=relevance&page=0&size=12` | Catalog ACTIVE; tìm kết hợp ngữ nghĩa/từ khóa, phân trang server; có minPrice/maxPrice/inStock |
| GET | `/api/books/{id}` | Chi tiết sách ACTIVE |
| POST | `/api/auth/register` | fullName/email/phone/password/confirmPassword → JWT + user CUSTOMER |
| POST | `/api/auth/login` | email/password → JWT + user |
| GET | `/api/auth/me` | Bearer JWT, không trả hash |
| POST | `/api/auth/logout` | Thu hồi mọi token hiện hành của tài khoản, invalidate session |
| GET | `/api/cart` | Cookie JSESSIONID; giá/tồn lấy DB |
| POST | `/api/cart/items` | bookId, quantity; cộng vào giỏ |
| PUT | `/api/cart/items/{id}` | quantity; thay số lượng |
| DELETE | `/api/cart/items/{id}` | Xóa sách |
| DELETE | `/api/cart/promotion` | Bỏ mã đang áp dụng |
| POST | `/api/promotions/validate` | CUSTOMER; code → kết quả + cart cập nhật |
| POST | `/api/orders` | CUSTOMER, checkout COD; header Idempotency-Key |
| GET | `/api/orders/{id}` | CUSTOMER; chỉ đơn của mình |

Mọi request ghi phải có `X-Requested-With: XMLHttpRequest`; frontend tự gắn. JWT trong Authorization, cookie chỉ dùng giỏ; CORS chỉ cho origin đã cấu hình. Cookie không được dùng để xác thực tài khoản. Login giữ giỏ và đổi session ID. Rate limit login/register 20 lần/10 phút/IP, một instance.

`POST /api/orders`: receiverName, receiverPhone, email, shippingAddress, note, paymentMethod=`COD`, promotionCode tùy chọn. Không nhận giá/tổng từ client. Key 16–80 ký tự chữ/số/gạch nối, duy nhất theo account; gửi lại cùng key trả đơn cũ, không trừ kho lần nữa. Frontend giữ cùng key khi thử lại sau lỗi. Snapshot tên/giá và lịch sử PENDING được lưu cùng transaction. Hết tồn/hết lượt mã rollback; giỏ chỉ xóa sau commit. Đồng thời dùng khóa theo thứ tự ID và update kho có điều kiện.

Mã seed `ECO10`: giảm 10%, tối đa 30.000₫ từ 150.000₫; `SACH20K`: giảm 20.000₫ từ 200.000₫. `HETHAN` và `HETLUOT` để kiểm tra lỗi. Ngày hiệu lực tính theo thời điểm chạy seed. `flash_sales` được giữ từ dữ liệu gốc nhưng chưa áp giá flash theo thời gian; API dùng `books.price` làm giá bán chính thức.

Đã bổ sung tìm kiếm ngữ nghĩa catalog bằng Spring AI/Gemini theo phần dưới. Chưa triển khai chatbot, email/SMTP, quản trị, hủy đơn, lịch sử phân trang, đánh giá mới hoặc VNPay. Chưa có triển khai nhiều instance/session phân tán.

## Tìm kiếm ngữ nghĩa — hướng dẫn cho thành viên dự án

### Mục tiêu và phạm vi

Người dùng dùng ô tìm kiếm hiện có để nhập tên sách/tác giả hoặc một nhu cầu bằng tiếng Việt, ví dụ `tôi muốn bớt trì hoãn và tập trung làm việc`. Backend tìm cả các sách có nội dung gần với nhu cầu, dù tiêu đề không chứa nguyên câu đó.

Đây là tìm kiếm kết hợp **từ khóa + ngữ nghĩa (hybrid search)**. Gemini tạo vector số cho văn bản; hệ thống tự chọn sách từ catalog thật. Không có bước nhờ Gemini viết tên sách, giá hay tồn kho; không có chatbot hoặc hội thoại. Chức năng này mở rộng UC01 theo yêu cầu đã duyệt, không tự kích hoạt UC34.

Bản này chưa tự chuyển cụm như `dưới 150 nghìn` thành bộ lọc giá hoặc tự hiểu `còn hàng` thành điều kiện kho bắt buộc. Các ràng buộc chính xác phải truyền qua minPrice/maxPrice/inStock; khả năng phân tích câu thành bộ lọc bằng Gemini chat là giai đoạn riêng.

Những điều được giữ nguyên:

- Guest có thể tìm sách, không phải đăng nhập.
- Chỉ trả sách `ACTIVE`; bộ lọc thể loại, giá và còn hàng do database quyết định.
- Giá, tồn kho và thông tin sách trả về lấy từ database; không lấy các số này từ vector.
- Phân trang vẫn diễn ra ở backend, tối đa 48 sách/trang. Giỏ hàng và đơn hàng không tham gia tìm kiếm.

### Kiến trúc và luồng dữ liệu

```mermaid
flowchart TD
    A[Ô tìm kiếm React] --> B[GET /api/books]
    B --> C[BookService: kiểm tra đầu vào và lọc database]
    C --> D{Ngữ nghĩa sẵn sàng?}
    D -->|Có| E[Spring AI EmbeddingModel: tạo vector câu tìm]
    E --> F[Cosine similarity với vector sách]
    F --> G[Gộp thứ hạng từ khóa bằng RRF]
    G --> H[Đọc lại dữ liệu và bộ lọc từ database]
    H --> I[Sắp xếp và phân trang]
    D -->|Không| J[Tìm LIKE theo từ khóa]
    J --> I
    I --> K[Danh sách sách và trạng thái cách tìm]
```

Có hai luồng độc lập:

1. **Lập chỉ mục nền:** đọc sách ACTIVE → chuẩn bị văn bản → tạo embedding theo lô → lưu cache vector.
2. **Tìm kiếm:** đọc bộ lọc → lấy vector câu tìm → so sánh với chỉ mục → gộp từ khóa → đọc lại sách thật → phân trang.

Không gọi Gemini khi mở catalog mà không nhập từ khóa. Lập chỉ mục chạy nền nên việc Google lỗi không ngăn ứng dụng khởi động.

### Vai trò của các file

| File trong `src/main/java/com/bookstore/` | Trách nhiệm |
|---|---|
| `controller/BookController.java` | Nhận q, bộ lọc, sort, page, size trên endpoint catalog hiện có |
| `service/BookService.java` | Điều phối tìm kiếm, lọc database, đọc lại kết quả, sắp xếp và phân trang |
| `search/SearchConfiguration.java` | Tạo EmbeddingModel, cấu hình HTTP cố định tới Google, timeout và API key |
| `search/SemanticSearchProperties.java` | Các tham số và validation cấu hình |
| `search/GeminiEmbeddingModel.java` | Adapter triển khai interface EmbeddingModel của Spring AI; gọi REST Gemini và kiểm tra vector trả về |
| `search/GeminiEmbeddingOptions.java` | Chỉ cho phép tác vụ RETRIEVAL_DOCUMENT hoặc RETRIEVAL_QUERY |
| `search/EmbeddingGateway.java` | Giới hạn tần suất/đồng thời, tạm ngưng sau lỗi và che thông tin lỗi nhà cung cấp |
| `search/SearchCatalog.java` | Đọc snapshot catalog để lập chỉ mục trong transaction chỉ đọc |
| `search/BookSearchIndex.java` | Chuẩn bị văn bản, hash nội dung, cập nhật nền, lưu/đọc cache vector |
| `search/HybridSearchRanker.java` | Tính cosine, lọc ngưỡng, xếp hạng từ khóa và gộp RRF |
| `search/SemanticBookSearch.java` | Kiểm tra độ mới của chỉ mục, cache câu tìm, chọn hybrid hoặc fallback |

Spring AI dùng nhánh **1.1.8** cùng Spring Boot 3.5.x; phiên bản được quản lý qua `spring-ai-bom`. Dự án dùng `spring-ai-model`, không đưa thêm starter chatbot hay nâng Spring Boot lên 4.

Adapter Gemini nhỏ được giữ trong dự án để gửi tường minh `taskType` trên REST request. Khi kiểm tra implementation Google GenAI của Spring AI 1.1.8, phần tạo EmbedContentConfig chưa gắn taskType dù lớp options có thuộc tính này. Adapter vẫn dùng các abstraction thật của Spring AI: `EmbeddingModel`, `EmbeddingRequest`, `EmbeddingResponse`, `Embedding`. Xem [source Spring AI 1.1.8](https://github.com/spring-projects/spring-ai/blob/v1.1.8/models/spring-ai-google-genai-embedding/src/main/java/org/springframework/ai/google/genai/text/GoogleGenAiTextEmbeddingModel.java).

### Bước 1 — chuẩn bị vector sách

Mỗi sách được chuyển thành một văn bản:

```text
Tên sách: Thói quen xanh
Tác giả: ...
Nhà xuất bản: ...
Thể loại: Kỹ năng sống
Nội dung: Hướng dẫn xây dựng thói quen, giảm trì hoãn...
```

Các dòng trên lấy từ dữ liệu thật; ví dụ chỉ minh họa cách ghép, không phải cam kết catalog có cuốn sách tên này. HTML trong mô tả được loại bỏ ở mức đơn giản, khoảng trắng được gom lại. Chỉ lấy tối đa **1.500 Unicode code point** của văn bản sau khi ghép; không gửi toàn văn cuốn sách. Đây là giới hạn chiều dài văn bản, không phải phép đếm token chính xác của Gemini.

Backend gọi model `gemini-embedding-001` với `RETRIEVAL_DOCUMENT`, 768 chiều, theo lô tối đa 16 sách. Với 84 sách đều cần tạo mới, dự kiến có 6 request tạo vector tài liệu. Số thực tế phụ thuộc số sách ACTIVE và cache đã có. Mô tả đủ thông tin giúp tìm theo nhu cầu tốt hơn; vector không bổ sung được nội dung mà catalog không có.

Hash SHA-256 gồm phiên bản định dạng chỉ mục, tên model, số chiều, task tài liệu và văn bản thực sự được gửi. Lần quét sau:

- Hash không đổi: dùng lại vector, không gọi API cho sách đó.
- Tên/tác giả/NXB/thể loại hoặc phần mô tả được lập chỉ mục đổi: tạo lại vector.
- Chỉ thay giá/tồn kho: không tạo lại vector.
- Sách bị xóa hoặc chuyển INACTIVE: loại khỏi snapshot chỉ mục; request tìm kiếm vẫn kiểm tra ACTIVE trực tiếp từ database.

Các lô đã thành công được giữ lại nếu lô sau lỗi hoặc hết hạn mức, để lần quét tiếp theo có thể tiếp tục. Nếu một sách cần dùng chưa có vector đúng hash, request đó dùng fallback từ khóa thay vì trộn vector cũ vào kết quả.

### Bước 2 — lưu chỉ mục và cập nhật

Bản đầu dùng cosine trong Java cùng cache file `backend/.search-index/books.json`. **Đây chưa phải MariaDB VectorStore hay một vector database riêng.** Quy mô 84 sách cho phép cách làm đơn giản này, không cần thay schema hoặc cài thêm dịch vụ.

Cache chứa chữ ký model/số chiều, bookId, hash và vector; không lưu câu tìm kiếm hoặc API key. File được gitignore. Khi ghi, backend tạo file tạm cùng thư mục rồi thay file chính bằng atomic move nếu hệ thống file hỗ trợ; lỗi ghi chỉ làm mất khả năng dùng lại qua lần khởi động, chỉ mục trong bộ nhớ vẫn dùng được.

Sau khi khởi động, tác vụ nền bắt đầu sau 5 giây, rồi quét lại sau mỗi lần chạy theo `refresh-ms` (mặc định 60 giây). Vì vậy sách mới/sửa nội dung có thể cần chờ lần quét tiếp theo cộng thời gian API. Cache hợp lệ được nạp lại khi khởi động; nếu file hỏng hoặc model/số chiều khác, bỏ qua và tạo lại.

Độ phức tạp một lần so vector khoảng O(N × D), với N là số ứng viên và D là số chiều. Khi catalog vượt giới hạn bản này hoặc chạy nhiều instance, cần chuyển sang vector database/chỉ mục dùng chung; không cho nhiều JVM ghi chung file cache. MariaDB từ 11.7 có hỗ trợ vector, là hướng nâng cấp phù hợp sau này. Xem [MariaDB Vector Store](https://docs.spring.io/spring-ai/reference/api/vectordbs/mariadb.html).

### Bước 3 — tìm câu người dùng nhập

Backend kiểm tra `q` tối đa 500 ký tự và bộ lọc hợp lệ. Database chọn sách ACTIVE đáp ứng thể loại/giá/còn hàng. Sau khi transaction đọc kết thúc, câu tìm được chuyển thành vector bằng cùng model/số chiều, nhưng tác vụ là **RETRIEVAL_QUERY**.

Vector câu tìm được cache trong bộ nhớ 5 phút, tối đa 256 câu; những lần mở trang sau hoặc đổi sort cùng câu tìm thường không gọi lại Gemini. Cache chỉ lưu vector câu hỏi; danh sách sách, giá, tồn và bộ lọc vẫn được đọc lại theo request. Câu có khoảng trắng dư được gom lại trước khi dùng làm khóa cache.

Cosine similarity được tính bằng:

```text
similarity(A, B) = dot(A, B) / (norm(A) × norm(B))
```

Cosine tự xử lý độ dài vector nên không giả định vector 768 chiều của Gemini đã được chuẩn hóa. Vector sai số chiều, toàn số 0 hoặc chứa NaN/Infinity bị từ chối. Sách có cosine dưới `min-similarity` không vào nhánh ngữ nghĩa.

Ngưỡng mặc định **0,55 là giá trị khởi đầu**, cần điều chỉnh bằng đánh giá trên dữ liệu thật; nó không phải xác suất đúng hay bảo đảm chất lượng 55%.

### Bước 4 — kết hợp với từ khóa và phân trang

Khi hybrid hoạt động, nhánh từ khóa kiểm tra chuỗi q trong tên sách, tác giả, NXB sau khi chuẩn hóa chữ thường và dấu tiếng Việt trong Java. Danh sách từ khóa và danh sách cosine được gộp bằng Reciprocal Rank Fusion:

```text
RRF(book) = tổng 1 / (60 + thứ_hạng)
```

Thứ hạng bắt đầu từ 1 trong mỗi danh sách. Sách xuất hiện ở cả hai nhánh được cộng điểm nhưng chỉ trả một lần. Tên sách khớp chính xác sau chuẩn hóa được ưu tiên đầu tiên; hòa điểm thì dùng bookId để thứ tự ổn định.

Sau xếp hạng, BookService đọc lại các ID từ database cùng bộ lọc ACTIVE/giá/kho. Bước này bỏ sách vừa không còn đáp ứng điều kiện và cập nhật các giá trị trả về. Backend không giữ transaction database trong lúc chờ Gemini.

Các thứ tự được hỗ trợ:

| sort | Hành vi |
|---|---|
| `relevance` | Thứ tự kết hợp RRF; là mặc định mới của API |
| `price_asc`, `price_desc` | Sắp tập sách tìm được theo giá hiện tại |
| `title_asc` | Sắp tập sách tìm được theo tiêu đề |
| `featured`, `newest` | Giữ cách sắp ID giảm dần hiện có |

Khi q rỗng, relevance cũng hiển thị catalog theo ID giảm dần, không gọi embedding câu tìm. Frontend mặc định `Phù hợp nhất` khi có q, và `Tuyển chọn EcoBook` khi duyệt catalog. Khi đổi sort, q được giữ và page trở về 0.

Không cắt một top-K cố định trước phân trang: tập kết quả là hợp của từ khóa và các ứng viên đạt ngưỡng trong giới hạn catalog. `totalItems`/`totalPages` tính từ tập này sau bước đọc lại database. Chỉ trả dữ liệu trang được yêu cầu về frontend.

### Contract và các trạng thái dự phòng

Endpoint vẫn là `GET /api/books`. Các field phân trang cũ được giữ, thêm `search`:

```json
{
  "items": [],
  "page": 0,
  "size": 12,
  "totalItems": 0,
  "totalPages": 0,
  "search": {
    "mode": "hybrid",
    "status": "READY",
    "message": "Tìm theo ý nghĩa và từ khóa."
  }
}
```

Đây là ví dụ cấu trúc với kết quả rỗng, không phải response cố định. `mode` cho biết cách tìm thực tế của request; giao diện hiển thị message từ backend, không tự khẳng định AI đã được dùng.

| status | Ý nghĩa và hành vi |
|---|---|
| `READY` | Đã dùng tìm kết hợp; không đồng nghĩa luôn có sách phù hợp |
| `EMPTY_QUERY` | Đang duyệt catalog, không tạo embedding câu tìm |
| `DISABLED` | Cờ chức năng tắt; tìm từ khóa |
| `MISSING_KEY` | Chưa cấu hình key; tìm từ khóa |
| `INDEXING` | Chưa có đủ vector đúng nội dung cho tập ứng viên; tìm từ khóa |
| `UNAVAILABLE` | API lỗi/timeout, hết giới hạn nội bộ hoặc chỉ mục chưa cập nhật được; tìm từ khóa |
| `INDEX_LIMIT` | Vượt giới hạn catalog của bản này; tìm từ khóa |

Fallback dùng SQL LIKE gốc trên tên/tác giả/NXB; không tự tạo sách mô phỏng. Cách so dấu trong fallback phụ thuộc collation database. Provider lỗi không biến catalog thành lỗi 500; các lỗi đầu vào như q quá dài, sort không hỗ trợ hoặc bộ lọc sai vẫn trả 400 như bình thường. Lỗi database vẫn được xử lý theo cơ chế lỗi chung, không được che thành lỗi Gemini.

### Cấu hình và cách chạy

Không cần chạy lại `database.sql`, tạo bảng mới hay đổi dữ liệu sách để bật chức năng.

Trong **file local bị gitignore** `backend/application-local.properties`, cấu hình:

```properties
app.search.semantic.enabled=true
spring.ai.google.genai.embedding.api-key=YOUR_GEMINI_API_KEY
```

Hoặc dùng `GEMINI_API_KEY` và `SEMANTIC_SEARCH_ENABLED=true` trong environment của tiến trình backend. Nếu file local có một key cụ thể, hãy sửa/xóa dòng đó khi muốn chuyển sang fallback GEMINI_API_KEY. Không đặt key trong frontend/VITE_* hoặc commit vào repo; example chỉ chứa tham chiếu biến môi trường.

| Thuộc tính `app.search.semantic.*` | Mặc định | Công dụng |
|---|---|---|
| `enabled` | false | Chủ động bật chức năng; file local hiện tại có thể bật riêng |
| `model` | gemini-embedding-001 | Model embedding, dùng nhất quán cho sách/câu tìm |
| `dimensions` | 768 | Kích thước vector; đổi giá trị sẽ làm cache cũ không hợp lệ |
| `index-file` | ./.search-index/books.json | Đường dẫn tính từ working directory backend |
| `min-similarity` | 0.55 | Ngưỡng nhánh ngữ nghĩa |
| `max-books` | 5000 | Giới hạn catalog bản đầu, validation cho phép tối đa 5000 |
| `initial-delay-ms` | 5000 | Trì hoãn tác vụ nền đầu tiên |
| `refresh-ms` | 60000 | Khoảng nghỉ sau mỗi lần quét chỉ mục |
| `query-cache-seconds` | 300 | TTL vector câu tìm trong bộ nhớ |
| `requests-per-minute` | 60 | Giới hạn request API chung của một JVM, gồm cả lập chỉ mục |
| `cooldown-seconds` | 60 | Tạm ngưng gọi nhà cung cấp sau lỗi |

Gateway còn giới hạn tối đa 2 request API đang chạy đồng thời. HTTP timeout kết nối 2 giây, timeout đọc 5 giây. Đây là giới hạn nội bộ, không thay thế quota/thanh toán của project Google. Khi thay model/số chiều, khởi động lại để bean và cache dùng cùng cấu hình. Cache file lớn hơn 64 MiB bị bỏ qua khi nạp; với cấu hình khác mặc định cần theo dõi kích thước file và bộ nhớ.

Sau khi cập nhật Maven dependencies và cấu hình key:

1. Restart backend từ thư mục backend để nạp class/config mới; Reload Maven không tự thay bean của tiến trình đang chạy.
2. Chạy frontend và tải lại trang.
3. Chờ chỉ mục đầu tiên được chuẩn bị. Có thể thử tìm theo tên sách trong lúc chờ.
4. Nhập một nhu cầu liên quan đến mô tả sách hiện có, chọn Phù hợp nhất và kiểm tra message `Tìm theo ý nghĩa và từ khóa.`

Trong lúc chỉ mục chưa sẵn sàng, có thể nhấn Tìm kiếm/Enter lại với cùng câu để gửi lại request; frontend làm mới query thay vì chỉ giữ kết quả fallback đã cache. Giao diện không tự gọi Gemini liên tục theo từng ký tự nhập.

Ví dụ kiểm tra API bằng PowerShell:

```powershell
$searchText = [uri]::EscapeDataString('tôi muốn bớt trì hoãn')
Invoke-RestMethod "http://localhost:8080/api/books?q=$searchText&sort=relevance&page=0&size=12"
```

API key chỉ gửi trong header `x-goog-api-key` đến host Google cố định; không ghép vào URL. Backend gửi văn bản catalog công khai và nội dung câu tìm; không tự đưa tài khoản, JWT, cookie, giỏ hoặc đơn hàng vào request. Log lỗi chỉ ghi loại lỗi và thông báo dự phòng, không ghi key, câu tìm hoặc raw response từ nhà cung cấp.

### Kiểm thử và đánh giá chất lượng

Các test dùng model giả lập, không dùng key thật hoặc phát sinh phí Google:

- `HybridSearchRankerTest`: tìm không trùng tiêu đề, loại nội dung xa nghĩa, ưu tiên tên chính xác, gộp trùng và tie-break ổn định, cosine với vector chưa chuẩn hóa.
- `GeminiEmbeddingModelTest`: mock HTTP xác nhận taskType/query/document, số chiều, nội dung request, header key; từ chối vector lỗi.
- `BookSearchIndexTest`: lưu/nạp cache, chỉ tạo lại nội dung thay đổi, cache câu tìm, fallback provider lỗi, cache hỏng/mất key, giá/kho đổi không tái tạo vector.
- `SemanticSearchApiTest`: H2 riêng và fixture model; kiểm tra ACTIVE, bộ lọc, giá/kho, phân trang, sort và fallback SQL khi model lỗi.
- Frontend `HomePage.test.tsx`: mặc định relevance, giữ q/reset page khi đổi sort và hiển thị fallback đúng thực tế.

Chạy `mvn test` trong backend; `npm.cmd test` và `npm.cmd run build` trong frontend. Test backend tắt import file local hoặc dùng key fixture, datasource H2 có guard; không dùng database cửa hàng.

Test giả lập chứng minh luồng và tính đúng của bộ lọc/xếp hạng; **không đo chất lượng model Gemini thật**. Để nghiệm thu chất lượng, nhóm nên lập khoảng 20–30 câu hỏi từ catalog thật, gồm tên/tác giả chính xác, mô tả nhu cầu, truy vấn không phù hợp và truy vấn có bộ lọc. Với mỗi câu, xác định các bookId mong đợi rồi đo tỷ lệ tìm được trong top 5/top 10 và vị trí sách phù hợp đầu tiên. Điều chỉnh ngưỡng theo kết quả này, không tự xem điểm cosine là độ chính xác.

### Xử lý sự cố thường gặp

- **Luôn thấy kết quả từ khóa:** xem `search.status`. Kiểm tra enabled/key của tiến trình đang chạy, đã restart hay chưa và tác vụ chỉ mục có hoàn tất không.
- **INDEXING kéo dài:** xem log `Search index refresh deferred`, quyền ghi thư mục cache, kết nối Google và quota API; một lô lỗi sẽ được thử lại sau, không cần reset database.
- **UNAVAILABLE:** có thể do key/quyền/model/quota/timeout hoặc giới hạn nội bộ. Kiểm tra project trong AI Studio và mạng của chính tiến trình Java; Gemini Plus không mặc định cấp API không giới hạn. Không đưa key vào log để debug.
- **Tìm ngữ nghĩa ít liên quan:** kiểm tra mô tả sách, phần 1.500 ký tự đã được lập chỉ mục, ngưỡng và bộ đánh giá; bổ sung mô tả thật thay vì tạo nội dung sách không được kiểm chứng.
- **Đổi nội dung nhưng chưa thấy kết quả mới:** chờ chu kỳ quét. Request cần vector mới sẽ dùng từ khóa trong lúc chờ; đổi giá/kho không phải chờ tạo embedding.
- **Tắt AI để chẩn đoán:** đặt `app.search.semantic.enabled=false` và restart; catalog/từ khóa và các chức năng bán hàng tiếp tục hoạt động.

Nguồn kỹ thuật: [Spring AI 1.1 Google embeddings](https://docs.spring.io/spring-ai/reference/1.1/api/embeddings/google-genai-embeddings-text.html), [Gemini embeddings](https://ai.google.dev/gemini-api/docs/embeddings), [quản lý API key](https://ai.google.dev/gemini-api/docs/api-key). Không sao chép ví dụ cấu hình Spring AI 2.x vào dự án đang dùng 1.1.x.

## Kiểm tra

`mvn test` hoặc `powershell -ExecutionPolicy Bypass -File .\start.ps1 -Test` chạy test H2 in-memory riêng, không đụng DB thật. Test gồm quyền, BLOCKED, logout/token, giỏ, rollback, idempotency và hai khách tranh tồn cuối. H2 không đủ chứng minh hành vi khóa của MariaDB.

Để chạy cùng suite trên MariaDB, **tạo database trống riêng `ecobook_test`** rồi đặt `TEST_DB_URL=jdbc:mariadb://localhost:3306/ecobook_test`, `TEST_DB_DRIVER=org.mariadb.jdbc.Driver`, `TEST_DB_USER`, `TEST_DB_PASSWORD`; chạy `mvn test`. Suite tạo/xóa schema test và chỉ chấp nhận H2 in-memory hoặc database tên `ecobook_test`. Không đặt URL trỏ database ứng dụng.

Nguồn tham khảo cấu hình: [Spring Boot 3.5 properties](https://docs.spring.io/spring-boot/3.5/appendix/application-properties/), [Spring Security session management](https://docs.spring.io/spring-security/reference/servlet/authentication/session-management.html).
