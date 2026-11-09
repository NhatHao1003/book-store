# EcoBook REST API

Java 21, Spring Boot 3.5.13, Spring Security 6, Spring Data JPA, MariaDB. API dùng DTO/ProblemDetail; Swagger tại `/swagger-ui.html`.

## Khởi động

1. Dùng database MariaDB 11.8.9 `ecobook_db` đã được khởi tạo. [database.sql](database.sql) hiện gồm schema nghiệp vụ, 84 sách mẫu và bảng `book_search_vectors` rỗng. Chỉ dùng khi chuẩn bị database mới có thể xóa dữ liệu: **đây là script reset**, gồm đơn/tài khoản và vector nếu đã tồn tại. Không chạy lại khi chỉ cập nhật chức năng tìm kiếm; backend không tự chạy SQL này. Hướng dẫn từ khi clone nằm ở [README gốc](../README.md).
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

Đã bổ sung tìm kiếm ngữ nghĩa catalog bằng Spring AI/Ollama theo phần dưới. Chưa triển khai chatbot, email/SMTP, quản trị, hủy đơn, lịch sử phân trang, đánh giá mới hoặc VNPay. Chưa có triển khai nhiều instance/session phân tán.

## Tìm kiếm ngữ nghĩa với Spring AI, Ollama và MariaDB Vector

### Chạy theo ba việc chính

**1. MariaDB 11.8.9:** nếu vừa import `database.sql` bản hiện tại thì bảng vector đã có, bỏ qua bước V1. Với database nghiệp vụ có sẵn nhưng thiếu bảng vector, chọn đúng database trong HeidiSQL và chạy [V1__book_search_vectors.sql](src/main/resources/db/migration/V1__book_search_vectors.sql). Đây là migration bổ sung, chỉ tạo bảng/index tìm kiếm. Không chạy lại `database.sql` để bật AI. Backend không tự chạy migration và không dùng Flyway trong bản này.

**2. Ollama:** mở ứng dụng Ollama và tải model một lần:

```powershell
ollama pull embeddinggemma
ollama list
```

Model phải là EmbeddingGemma 300M, đầu ra 768 chiều. API mặc định `http://localhost:11434`. Không cần Python, Docker hoặc API key Google. Tải model cần mạng; tìm kiếm sau đó dùng dịch vụ local.

**3. Backend:** trong file local đã có, đặt cờ rồi restart:

```properties
app.search.semantic.enabled=true
app.search.semantic.base-url=http://localhost:11434
```

Không ghi đè thông tin DB/JWT. Cấu hình Gemini cũ nếu còn trong file local không được code mới sử dụng; có thể tự bỏ các dòng `spring.ai.google.genai.*`. Bản đầu không cache vector câu tìm.

Job nền bắt đầu sau 5 giây, quét lại sau mỗi 60 giây. Lần đầu cần tạo embedding cho sách ACTIVE; sau đó restart chỉ đọc lại hash đã lưu. Kiểm tra:

```text
GET /api/books?q=sách%20quản%20lý%20tiền&sort=relevance
```

Chỉ khi response có `search.mode=hybrid`, `search.status=READY` mới xác nhận request dùng luồng tìm kiếm kết hợp. Nếu thiếu bảng/model hoặc Ollama dừng, catalog dùng SQL từ khóa.

### Hiểu ba thành phần Spring AI

| Thành phần | Cách dùng trong dự án |
|---|---|
| `Document` | Một sách: text là nội dung tìm kiếm, metadata chứa bookId/title/hash/modelSignature |
| `EmbeddingModel` | Spring AI gọi Ollama để đổi text thành vector |
| `VectorStore` | Spring AI lưu document/vector trong MariaDB và truy vấn tương tự |

```text
Đồng bộ: Book → Document → VectorStore.add() → Ollama embedding → MariaDB
Tìm: q → VectorStore.similaritySearch() → Ollama embedding → MariaDB cosine
       → RRF gộp thứ hạng → đọc lại sách thật → lọc/sort/phân trang
```

Đây là semantic search, chưa có chatbot hoặc bước LLM sinh câu trả lời. Các phần ChatClient, Advisors và RAG sinh câu trả lời chưa được triển khai.

### Đọc code theo thứ tự nào?

1. [SearchConfiguration.java](src/main/java/com/bookstore/search/SearchConfiguration.java): tạo `OllamaEmbeddingModel` và `MariaDBVectorStore`. Dùng hai module `spring-ai-ollama`, `spring-ai-mariadb-store` dưới BOM 1.1.8; khai báo bean tường minh để không kéo auto-config chat và dễ kiểm soát bật/tắt.
2. [BookEmbeddingModel.java](src/main/java/com/bookstore/search/BookEmbeddingModel.java): lớp nhỏ bọc model của Spring AI. Sách có prefix `title: ... | text: ...`, câu tìm có `task: search result | query: ...`. `VectorStore.add()` đi qua `getEmbeddingContent(Document)` rồi `call()` theo lô; `similaritySearch()` đi qua `embed(String)`. Phân biệt đúng hai đường này để không lồng prefix hoặc embed sách như câu hỏi.
3. [BookSearchIndex.java](src/main/java/com/bookstore/search/BookSearchIndex.java): job đồng bộ. UUID xác định từ bookId giúp add lại thành upsert. SHA-256 gồm nội dung và signature để chỉ tạo lại vector khi cần. Đọc ID/hash/signature qua JDBC, không nạp mảng embedding vào RAM.
4. [SemanticBookSearch.java](src/main/java/com/bookstore/search/SemanticBookSearch.java): kiểm tra độ mới, gọi `similaritySearch`, ánh xạ ID document về ứng viên, xử lý fallback.
5. [HybridSearchRanker.java](src/main/java/com/bookstore/search/HybridSearchRanker.java): chỉ gộp thứ hạng keyword/semantic bằng RRF, ưu tiên title khớp chính xác; không tự tính cosine.
6. [BookService.java](src/main/java/com/bookstore/service/BookService.java): giữ bộ lọc, đọc lại ACTIVE/giá/kho sau lời gọi model, sort và phân trang.

Comment tiếng Việt được đặt tại các điểm tích hợp Spring AI và những quyết định dễ nhầm. Không cần học nội bộ vector index để sử dụng ba abstraction trên.

### Tại sao 768 chiều?

EmbeddingGemma 300M xuất vector đầy đủ 768 số; cột `VECTOR(768)` phải khớp model. Đây không phải số từ/chủ đề. Không tăng tùy ý thành 769 hoặc 1.536; muốn vector lớn hơn phải chọn model hỗ trợ. Nhiều chiều hơn không bảo đảm chất lượng tốt hơn.

Sách và câu tìm phải cùng model/không gian vector. **Không nhập vector Gemini trong file JSON cũ vào bảng Ollama**, dù cùng 768 chiều. Khi thay model, phiên bản model hoặc prefix, cập nhật signature và để job tạo lại chỉ mục; trong lúc chưa đủ dùng keyword fallback.

Model digest đã kiểm tra trên máy phát triển: `85462619ee721b466c5927d109d4cb765861907d5417b9109caebc4e614679f1`. `model-revision` ghi digest trong signature; ứng dụng không tự phát hiện việc người dùng tải đè model. Khi thay model cần cập nhật `OLLAMA_MODEL_REVISION` hoặc thuộc tính `app.search.semantic.model-revision`. Các máy nhóm nên dùng cùng model/digest.

### Đồng bộ và dữ liệu hiện hành

- Một Document ngắn/sách ACTIVE, không chia chunk. Ghép tên/tác giả/NXB/thể loại/mô tả; giữ giới hạn text 1.500 Unicode code point, kèm prefix/title khi gửi model.
- Mỗi lô tối đa 16 sách. Upsert theo ID; lỗi lô sau không xóa lô đã thành công, job sau tiếp tục từ hash đã lưu.
- Xóa vector của sách bị xóa/ngừng ACTIVE. Giá và tồn không đưa vào text embedding nên thay hai trường này không gọi model lại.
- Không giữ transaction nghiệp vụ trong lúc gọi Ollama. Trước response, đọc lại sách thật và các điều kiện lọc; không lấy giá/kho từ metadata.
- Bảng thiếu hoặc chưa đủ hash: fallback thay vì giả báo AI đã sẵn sàng.

### Chất lượng tìm kiếm

Mọi câu tìm dùng cùng luồng embedding và ngưỡng 0,35. Không có bảng từ đồng nghĩa, ánh xạ từ khóa sang thể loại hoặc xử lý riêng cho một ví dụ người dùng nhập. Nhánh keyword khớp tên/tác giả/NXB; bộ lọc categoryId do người dùng chọn vẫn giữ như hiện tại.

Document chỉ gồm dữ liệu catalog thật: tên, tác giả, NXB, thể loại và mô tả. Sau khi bỏ nhãn tổng hợp cũ, hash text đổi nên job tự tạo lại vector khi chạy backend mới; giữ Ollama chạy và chờ đồng bộ, không xóa bảng hoặc reset SQL.

Truy vấn ngắn có thể không có kết quả nếu không khớp từ khóa và score dưới ngưỡng. Đánh giá chất lượng bằng dữ liệu mô tả và bộ câu thử, không thêm ngoại lệ chỉ để một câu cụ thể có kết quả.
### Top-K, bộ lọc và phân trang

Giới hạn bản đầu là 5.000 sách. K bao phủ số document trong chỉ mục hiện hành để không hụt kết quả khi lọc giá/kho/thể loại. Sau threshold, gộp keyword, đọc lại dữ liệu và lọc/sort xong mới tính `totalItems`, `totalPages`, page/size. Không đặt K=5 cho toàn API rồi lấy đó làm tổng catalog.

Đây là cách dễ hiểu cho catalog nhỏ, chưa tối ưu cho hàng trăm nghìn sách. Database thực hiện cosine; Java chỉ nhận document/metadata/score. Spring AI 1.1.8 dùng truy vấn với khoảng cách, threshold và LIMIT; việc optimizer có dùng vector index cần kiểm tra query plan khi tối ưu, không mặc định khẳng định mọi truy vấn đều chạy ANN. Điểm bằng đúng threshold bị store loại vì truy vấn dùng dấu `<` cho khoảng cách. Score không phải xác suất đúng.

### Cấu hình và trạng thái

| Thuộc tính `app.search.semantic.*` | Mặc định | Ý nghĩa |
|---|---|---|
| `enabled` | false | Bật tìm kiếm ngữ nghĩa; file local có thể ghi đè |
| `base-url` | localhost:11434 | Địa chỉ Ollama, do quản trị backend cấu hình |
| `model` | embeddinggemma | Model retrieval 300M; bản này chỉ hỗ trợ họ embeddinggemma |
| `model-revision` | digest nêu trên | Làm mất hiệu lực hash khi đổi phiên bản model |
| `dimensions` | 768 | Khóa 768 để khớp migration/model đã chọn |
| `min-similarity` | xem application.yml | Ngưỡng thử nghiệm, điều chỉnh bằng dữ liệu thật |
| `max-books` | 5000 | Giới hạn chỉ mục/catalog của bản đầu |
| `initial-delay-ms` | 5000 | Chờ trước job đầu tiên |
| `refresh-ms` | 60000 | Khoảng nghỉ giữa các lần đồng bộ |
| `timeout-seconds` | 15 | Timeout đọc một lời gọi Ollama; connect timeout 2 giây |
| `cooldown-seconds` | 10 | Tạm ngưng gọi sau lỗi provider |

Tối đa hai lời gọi embedding đồng thời, không đợi vô hạn khi bận. Thiếu model hoặc timeout được chuyển thành fallback, không kéo dài startup để tải model. Bật AI mà thiếu bảng cũng không chặn startup; truy vấn/job sẽ báo chưa sẵn sàng. Tắt AI không tạo model/store hoặc đọc bảng vector.

| `search.status` | Ý nghĩa |
|---|---|
| EMPTY_QUERY | Duyệt catalog, không tạo embedding câu tìm |
| NO_CANDIDATES | Bộ lọc loại hết sách; không gọi Ollama, mode keyword |
| DISABLED | AI tắt |
| INDEXING | Chỉ mục thiếu hoặc hash/model signature chưa đúng |
| INDEX_LIMIT | Vượt giới hạn hiện tại |
| UNAVAILABLE | Ollama bận/lỗi, bảng chưa tạo hoặc truy vấn vector lỗi |
| READY | Luồng vector thành công; mode hybrid |

### Kiểm thử và tự đánh giá

`mvn test` chạy unit/API test trên H2/mock; test commerce/session tắt AI tường minh. Test này không ghi DB cửa hàng. Những kiểm tra vector thật là opt-in:

```powershell
# Tạo database test trống tên ecobook_vector_test trên server test của bạn.
$env:VECTOR_TEST_DB_URL='jdbc:mariadb://127.0.0.1:3306/ecobook_vector_test'
$env:VECTOR_TEST_DB_USER='YOUR_TEST_USER'
$env:VECTOR_TEST_DB_PASSWORD='YOUR_TEST_PASSWORD'
mvn '-Dtest=MariaDbVectorIntegrationTest' test
```

Test từ chối URL không phải database test cục bộ; chỉ truncate/drop bảng vector trong database test. Không dùng tài khoản/URL production. Ollama phải chạy và có model. Test kiểm tra migration thật, upsert, xóa, metadata filter, score, restart không embed lại và thiếu bảng thì fallback.

Bộ 25 câu tại [search-questions.csv](src/test/resources/search-questions.csv), dùng để đánh giá chung chất lượng tìm kiếm. Để đo API thật:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/MeasureSemanticSearch.ps1
```

Có thể truyền `-BaseUrl` và `-KeywordBaseUrl` để so hai backend bật/tắt AI. Script chỉ GET API, không đổi dữ liệu. Kết quả CSV mặc định ở `target/semantic-evaluation.csv`. Các bookId kỳ vọng dựa catalog seed 84 sách; phải sửa nhãn nếu catalog thay đổi. Hit@5 chỉ là tỷ lệ câu có ít nhất một sách kỳ vọng trong top 5, không phải độ chính xác chung. Nhãn hiện tại chưa liệt kê mọi sách có thể liên quan nên chưa dùng làm Precision/Recall đầy đủ. Mô tả seed còn chung chung; nhóm cần duyệt nhãn và bổ sung mô tả có nội dung thật khi đánh giá chính thức.

Cơ chế và cách tự kiểm tra được giải thích tại [VectorDatabase.md](../VectorDatabase.md). Các báo cáo đo nội bộ không được coi là bảo đảm mọi truy vấn đều tìm đúng sách.

### Sự cố và rollback

- Luôn keyword: kiểm tra metadata, cờ enabled, đã restart, model có trong `ollama list`, URL đúng và migration đã chạy trên đúng database.
- INDEXING kéo dài: xem `Vector index refresh deferred`, kiểm tra kết nối/quyền bảng và Ollama. Không cần reset database.
- UNAVAILABLE: kiểm tra model/timeout/bảng; chờ cooldown và thử lại. Backend không gửi câu tìm đến Google, không log raw response hoặc secret.
- Kết quả xa nghĩa: xem dữ liệu mô tả, bộ câu thử và threshold; tăng số chiều không tự giải quyết vấn đề.
- Muốn tắt: đặt `app.search.semantic.enabled=false`, restart. Bảng vector được giữ để phục hồi; không cần xóa dữ liệu.
## Kiểm tra



`mvn test` hoặc `powershell -ExecutionPolicy Bypass -File .\start.ps1 -Test` chạy test H2 in-memory riêng, không đụng DB thật. Test gồm quyền, BLOCKED, logout/token, giỏ, rollback, idempotency và hai khách tranh tồn cuối. H2 không đủ chứng minh hành vi khóa của MariaDB.

Để chạy cùng suite trên MariaDB, **tạo database trống riêng `ecobook_test`** rồi đặt `TEST_DB_URL=jdbc:mariadb://localhost:3306/ecobook_test`, `TEST_DB_DRIVER=org.mariadb.jdbc.Driver`, `TEST_DB_USER`, `TEST_DB_PASSWORD`; chạy `mvn test`. Suite tạo/xóa schema test và chỉ chấp nhận H2 in-memory hoặc database tên `ecobook_test`. Không đặt URL trỏ database ứng dụng.

Nguồn tham khảo cấu hình: [Spring Boot 3.5 properties](https://docs.spring.io/spring-boot/3.5/appendix/application-properties/), [Spring Security session management](https://docs.spring.io/spring-security/reference/servlet/authentication/session-management.html).

## Gỡ bảng tracking cũ (tùy chọn)

Theo yêu cầu người dùng, tracking đã được gỡ khỏi frontend/backend, bao gồm API, job, cấu hình, test và migration tạo bảng. Hệ thống chỉ tập trung vào tìm kiếm keyword + Ollama/MariaDB Vector. Bảng search_events đã tạo trước đây không còn được đọc/ghi; chưa xóa dữ liệu cũ tự động.

Để dọn hẳn bảng này, dừng backend cũ, chọn đúng database ecobook_db trong HeidiSQL rồi chạy [remove-search-tracking.sql](scripts/remove-search-tracking.sql). Lệnh DROP TABLE xóa bảng search_events cùng lịch sử sự kiện; sao lưu nếu cần giữ thống kê cũ. Script không đụng books hoặc book_search_vectors và không phải SQL reset. Chạy lại backend mới và tải lại frontend để ngừng gửi/nhận sự kiện.
## Các thư mục phụ trong backend

| Thư mục | Ý nghĩa và cách dọn |
|---|---|
| `.backups` | Bản sao lưu SQL trước các lần thay đổi database; giữ để phục hồi, không cần cho runtime. Không commit vì có thể chứa dữ liệu thật. |
| `.m2` | Kho dependency Maven đã tải cho các lệnh dùng `-Dmaven.repo.local=...`; không phải mã nguồn. Giữ khi cần build offline, xóa sẽ phải tải lại nếu build vẫn trỏ vào đây. |
| `.format-work` | File formatter/probe/log tạm của các lượt kiểm tra cũ, không có tham chiếu trong code hiện tại; có thể xóa. |
| `.search-index` | Thư mục chỉ mục cũ, hiện rỗng; vector hiện ở MariaDB `book_search_vectors`, có thể xóa thư mục này. |
| `scripts` | Giữ MeasureSemanticSearch.ps1 để đo tìm kiếm và remove-search-tracking.sql để dọn bảng cũ thủ công. Không phải code tự chạy khi backend khởi động. |

Script CheckJavaSyntax.java cũ đã xóa vì Maven hiện biên dịch/kiểm thử đầy đủ. Trong phiên dọn ngày 2026-11-09, công cụ bị chính sách môi trường chặn xóa thư mục nên `.format-work` và `.search-index` vẫn còn; có thể xóa thủ công bằng Explorer. Không xóa bản backup/cache Maven hoặc dữ liệu MariaDB.
