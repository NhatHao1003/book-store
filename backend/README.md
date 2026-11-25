# EcoBook REST API

Java 21, Spring Boot 3.5.13, Spring Security 6, Spring Data JPA, MariaDB. API dùng DTO/ProblemDetail; Swagger tại `/swagger-ui.html`.

## Khởi động

1. Dùng database MariaDB 11.8.9 `ecobook_db` đã được khởi tạo. [database.sql](database.sql) hiện gồm schema nghiệp vụ, 84 sách mẫu và bảng `book_search_vectors` rỗng. Chỉ dùng khi chuẩn bị database mới có thể xóa dữ liệu: **đây là script reset**, gồm đơn/tài khoản và vector nếu đã tồn tại. Không chạy lại khi chỉ cập nhật chức năng tìm kiếm; backend không tự chạy SQL này.
2. Sao chép `.env.example` thành `.env` trong `backend`, điền `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` và `JWT_SECRET` (ngẫu nhiên ít nhất 32 byte). `application.yml` nạp `.env` khi chạy từ thư mục `backend`; không cần plugin IntelliJ. Dùng cú pháp Java properties: không bọc giá trị bằng dấu nháy, viết `\\` cho một dấu `\`. Có thể ghi đè bằng environment hoặc `application.properties` local được ignore. Giữ cấu hình DB/JWT đang dùng; không có khóa JWT mặc định dùng chung.
3. Database mới: từ thư mục gốc repository, dùng MariaDB CLI chạy `SOURCE backend/scripts/bootstrap.sql;` (có reset, chỉ dùng DB mới). Script chạy V2–V7 đúng thứ tự, tài khoản V6 trước review V7. Database đang dùng: backup, chạy migration còn thiếu, bắt buộc V5 cho giỏ; V6/V7 là dữ liệu demo, kiểm tra báo cáo xung đột trước khi dùng. Không nhập trực tiếp export book_reviews.sql. Backend không tự chạy migration. Từ backend chạy `mvn spring-boot:run` hoặc `powershell -ExecutionPolicy Bypass -File .\start.ps1`.
4. Chạy `npm.cmd install` rồi `npm.cmd run dev` trong `frontend`; Vite proxy `/api` và `/files` sang `localhost:8082`. Dùng nhất quán một hostname frontend để giữ cookie phiên. Nếu đổi cổng backend, đặt `API_PROXY_TARGET=http://localhost:PORT_MOI` cho Vite.

Backend mặc định kết nối `localhost:3306/ecobook_db`, không tạo/chỉnh schema (`ddl-auto=validate`, SQL init off). Env có thể thay đổi: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (tối thiểu 32 byte), `PORT`, `FRONTEND_ORIGINS`, `COOKIE_SECURE`.

Baseline có 84 sách, 6 thể loại, 67 tác giả, 9 NXB, 4 mã giảm giá, 2 tài khoản lịch sử BLOCKED, 1 đơn mẫu DELIVERED, 1 review và 4 tin. Sau bootstrap V6/V7, tổng cộng có 27 tài khoản và 26 review. Hai tài khoản mẫu không có mật khẩu đăng nhập. **Tạo Customer mới bằng giao diện đăng ký**. Không có mật khẩu Admin mặc định; nếu cần, đặt `ADMIN_EMAIL` và `ADMIN_PASSWORD` (8+ ký tự) khi khởi động để tạo Admin đầu tiên. Admin không được đặt hàng.

## API đã triển khai

| Method | URL | Nội dung/quyền |
|---|---|---|
| GET | `/api/ping`, `/actuator/health` | Kiểm tra dịch vụ |
| GET | `/api/categories` | Thể loại |
| GET | `/api/books?mode=keyword&q=&sort=newest&page=0&size=15` | Tìm tên/tác giả/thể loại/NXB/mô tả, phân trang SQL; categoryId/minPrice/maxPrice/inStock |
| GET | `/api/books?mode=semantic&q=nhu+cầu` | Tìm Gemini vector, lọc catalog, tối đa 20 sách; không phân trang |
| GET | `/api/books/{id}` | Chi tiết sách ACTIVE |
| GET | `/api/recommendations?preferredCategoryIds=1&preferredCategoryIds=3` | Tối đa 5 sách gợi ý; sở thích là tùy chọn, chỉ lịch sử tài khoản đã xác thực mới được dùng |
| GET | `/api/books/{id}/reviews` | Public, review hiển thị và tổng hợp sao/phân trang |
| GET | `/api/books/{id}/reviews/me` | Đăng nhập, review của chính mình, 204 nếu chưa có |
| POST | `/api/books/{id}/reviews` | Đăng nhập; rating 1–5 và comment, không bắt buộc mua |
| PUT/DELETE | `/api/books/{id}/reviews/me` | Sửa/xóa review của chính mình; sửa cần version |
| GET | `/api/admin/reviews` | ADMIN, danh sách kiểm duyệt |
| PUT | `/api/admin/reviews/{id}/moderation` | ADMIN; status, reason, version |
| POST | `/api/auth/register` | fullName/email/phone/password/confirmPassword → JWT + user CUSTOMER |
| POST | `/api/auth/login` | email/password → JWT + user |
| GET | `/api/auth/me` | Bearer JWT, không trả hash |
| POST | `/api/auth/logout` | Thu hồi mọi token hiện hành của tài khoản, invalidate session |
| GET | `/api/cart` | JWT; giỏ tài khoản trong MariaDB, giá/tồn lấy DB |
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

Đã có chatbot, tìm kiếm ngữ nghĩa, quản trị sách/tài khoản/đơn hàng, thông tin AI, analytics và đánh giá sách/kiểm duyệt. Xem [hướng dẫn Admin](ADMIN_GUIDE.md), [luồng ngữ nghĩa](SEMANTIC_SEARCH.md), [Tracking.md](../Tracking.md), [BOOK_REVIEWS_GUIDE.md](../BOOK_REVIEWS_GUIDE.md). Chưa có email/SMTP, thanh toán online, quản lý đổi quyền hoặc nhiều instance/session phân tán.

## Tìm kiếm: hai chế độ độc lập

Phần dưới ghi lại đợt triển khai search theo [plan](../PlanSemanticSearch_Tracking_AIChat.md). Các phần chatbot/tracking/review được mô tả trong tài liệu riêng ở trên.

- keyword: tìm tên/tác giả/thể loại/NXB/mô tả bằng SQL, cùng bộ lọc, sort và phân trang. Mặc định mode=keyword, size=15. Không gọi AI, kể cả không có kết quả.
- semantic: dùng gemini-embedding-001, 768 chiều, cosine trong MariaDB. Trả tối đa 20 sách theo similarity, không page/totalItems/totalPages. Không kết hợp RRF hoặc tự chuyển keyword.
- UI cho chọn “Tìm thông thường / Tìm theo nhu cầu”. Khi semantic lỗi, người dùng có thể bấm chuyển keyword, giữ câu tìm và bộ lọc.

### Chuẩn bị chỉ mục Gemini

1. Sao lưu dữ liệu theo quy trình của bạn. Chạy riêng [V2__gemini_search_vectors.sql](src/main/resources/db/migration/V2__gemini_search_vectors.sql) trên MariaDB 11.8.9 đã chọn. Đây là DDL bổ sung, không chạy lại database.sql reset. Project chưa tự chạy Flyway, file migration phải được chạy chủ động.
2. Bảng mới book_search_vectors_gemini tách khỏi book_search_vectors của Ollama. Không copy vector cũ dù cùng 768 chiều. Bảng cũ giữ nguyên, không cần xóa để dùng Gemini.
3. Cấu hình trực tiếp trong backend/application.properties local (file được gitignore):

```properties
app.search.semantic.enabled=true
app.search.semantic.api-key=YOUR_GEMINI_API_KEY
```

Không đặt key thật trong annotation Java, application.yml được commit, frontend hoặc log. Có thể dùng GEMINI_API_KEY/SEMANTIC_SEARCH_ENABLED qua môi trường thay thế; application.yml ánh xạ vào cùng thuộc tính. .env.example chỉ là mẫu, không tự nạp.
4. Dùng ngưỡng chung 0.45 cho tìm kiếm semantic và chatbot. application.yml đặt trực tiếp min-similarity: 0.45; nếu cấu hình trong backend/application.properties hoặc backend/.env, dùng app.search.semantic.min-similarity=0.45. Bỏ biến SEMANTIC_MIN_SIMILARITY cũ vì application.yml không còn ánh xạ biến này. Nội dung embedding gồm đủ năm trường; số đo 30 câu của phương án chỉ tên/mô tả là lịch sử, không đại diện cho chất lượng của payload hiện tại.
5. Restart để nạp cấu hình, sau đó Admin mở `/admin/ai` và bấm **Đồng bộ lại** nếu thiếu/cũ/dư vector. Không quét danh mục lúc khởi động hoặc chạy lịch đồng bộ. Thêm/sửa/ngừng bán sách qua Admin tự yêu cầu cập nhật vector sau commit.

Không có key hoặc semantic tắt vẫn khởi động được, không đòi bảng vector. Nếu đã có key nhưng chưa chạy V2 thì semantic báo UNAVAILABLE; kiểm tra bảng/quyền DB trước khi thử lại. Không ghi key thật vào tài liệu hoặc gửi nguyên lỗi provider cho client.

### Đọc code theo thứ tự

| File | Vai trò |
|---|---|
| search/SearchDtos.java | Đầu vào, bộ lọc và hai loại response |
| search/SearchController.java | Chọn nhánh theo mode |
| search/SearchService.java | Keyword SQL, sort/page; ủy quyền semantic |
| repository/BookSpecification.java | Bộ lọc ACTIVE/category/price/stock/keyword dùng chung |
| search/SemanticSearchService.java | Query vector, đọc catalog mới, lọc trước limit |
| search/SearchIndexService.java | Một Document/sách, hash, đồng bộ nền |
| search/SearchConfiguration.java | Bean model/store, timeout, cờ bật |
| search/GeminiEmbeddingModel.java | Adapter Spring AI gọi Gemini REST và chuẩn hóa L2 |

Adapter riêng vì Spring AI Google GenAI 1.1.8 chưa truyền taskType xuống SDK đúng như yêu cầu thiết kế. Không thêm SDK/dependency provider mới: dùng RestClient đã có, giữ EmbeddingModel và MariaDBVectorStore của Spring AI. Dependency spring-ai-model thay spring-ai-ollama; Boot/Spring AI version không đổi.

Nội dung Document gồm tên, tác giả, thể loại, nhà xuất bản và mô tả thật, tối đa 1.500 Unicode code point, bỏ HTML. Metadata bookId/title/contentHash; UUID xác định theo bookId. Không embedding giá/kho. batch tài liệu dùng RETRIEVAL_DOCUMENT, query dùng RETRIEVAL_QUERY, outputDimensionality=768; chuẩn hóa L2 cả hai.

Trong catalog đồ án, query vector lấy topK bằng tổng số document trong chỉ mục. Sau lời gọi API mới mở transaction đọc sách ACTIVE + bộ lọc/giá/kho, giữ thứ tự similarity rồi lấy 20. Tránh lấy 20 vector trước lọc làm mất sách phù hợp. Đây là lựa chọn cho catalog nhỏ, không phải tối ưu quy mô lớn.

### Response và lỗi

Keyword giữ items/page/size/totalItems/totalPages/search; semantic chỉ items/limit/search. items luôn BookResponse từ database. Query keyword rỗng duyệt catalog; semantic q rỗng hoặc quá 500 ký tự trả 400. mode/filter/sort/page không hợp lệ trả 400; semantic bỏ qua sort/page/size có giá trị bind được.

Semantic tắt/thiếu key trả 503 SEMANTIC_DISABLED; API/vector lỗi trả SEMANTIC_UNAVAILABLE. Bảng vector rỗng trả items rỗng, không chờ INDEXING. Lỗi cập nhật một sách không khóa tìm kiếm trên các vector đang có. Trả ProblemDetail tiếng Việt, không tự fallback.

Website không tự tách giá trong câu văn thành filter. Muốn giá chính xác dùng minPrice/maxPrice. Giới hạn 20 chỉ là số sách hiển thị, không phải giới hạn catalog/index.

### Kiểm tra

Chạy từ backend bằng Java 21: mvn test hoặc start.ps1 -Test. Test mặc định dùng H2 memory, model/HTTP giả lập, không gọi key thật. Có test contract hai mode, validation, keyword không gọi AI, lọc trước limit, catalog đổi trong lúc API chạy, lỗi 503, payload task type/normalization và cấu hình thiếu key.

MariaDbVectorIntegrationTest chỉ bật khi VECTOR_TEST_DB_URL trỏ database ecobook_vector_test riêng trên localhost. Cần VECTOR_TEST_DB_USER/PASSWORD. Test tạo bảng V2, dùng model giả 768 chiều, chỉ xóa UUID do chính test thêm; không dùng database ứng dụng. Test này xác nhận adapter MariaDB/vector, không đo chất lượng Gemini.

Sau setup, kiểm tra thật từ UI với câu tên sách và câu nhu cầu, filter/sort/page keyword, giá/kho semantic, trạng thái thiếu key/index/provider lỗi. Đo Hit@5 và câu ngoài catalog trên bộ câu cố định trước khi chốt threshold; không xem test mock hoặc READY là bằng chứng chất lượng AI.

### Nếu startup báo NoClassDefFoundError: BookRepository

Nếu import trong source đúng nhưng javap của target/classes/SearchService.class hiện LBookRepository; thay vì tên com/bookstore/repository/BookRepository, output đã chứa class được biên dịch lỗi. Dừng process backend đang lỗi, dùng start.ps1 để Maven clean/compile/run lại hoặc chạy mvn clean spring-boot:run bằng Java 21. Trong IntelliJ, Reload Maven rồi Rebuild Project trước khi chạy lại; tránh IDE tiếp tục ghi class chưa compile thành công vào target/classes. Không cần thêm @Autowired hoặc sửa repository để che lỗi classpath. start.ps1 hiện luôn clean trước test/run.

### Khôi phục phạm vi tìm kiếm theo yêu cầu mới

Cả keyword và nội dung embedding dùng đủ tên sách, tên tác giả, thể loại, nhà xuất bản và mô tả. Keyword là điều kiện OR trên năm trường, kết hợp AND với bộ lọc ACTIVE/giá/kho/thể loại đang chọn. Ngưỡng mặc định YAML là 0.45; không thêm ánh xạ từ khóa hoặc tự chuyển mode. Khi thay payload embedding hoặc ghi SQL trực tiếp, Admin dùng `/admin/ai` để kiểm tra/đồng bộ theo hash. Không reset database. Chưa đo lại chất lượng Gemini của payload đầy đủ trong lần này.
## User tracking

Hướng dẫn cài migration, bật tính năng, đọc code và demo: [USER_TRACKING_GUIDE.md](../USER_TRACKING_GUIDE.md).
Chạy `src/main/resources/db/migration/V3__activity_events.sql` trên database đã chọn trước khi khởi động backend mới. Bảng vẫn bắt buộc khi `TRACKING_ENABLED=false` do Hibernate validate schema.

## Gợi ý “Dành cho bạn”

GET `/api/recommendations` là API độc lập với catalog/search. Request chỉ đọc `preferredCategoryIds` (tối đa 3 ID hợp lệ); từ khóa, giá, tồn kho, sort và page không tác động kết quả. Gợi ý dùng catalog ACTIVE còn hàng; khi tracking bật, tài khoản hiện tại có thể bổ sung tối đa 100 sách nguồn đã group trong 30 ngày. Cần bảng `activity_events` từ V3; tracking tắt hoặc khách chưa đăng nhập vẫn dùng được sở thích và danh sách khám phá. Xem [hướng dẫn tính năng](../docs/RECOMMENDATIONS_GUIDE.md).

Tính điểm: `10 × khớp thể loại yêu thích + 2 × tổng trọng số cùng thể loại + tổng trọng số cùng tác giả`; BOOK_VIEW có trọng số 1, CART_ADD có trọng số tối đa 3 cho mỗi sách nguồn. Sách nguồn bị loại khỏi ứng viên. Thứ tự hòa điểm: bestseller, rating giảm dần, ID tăng dần. API không đọc đơn hàng, visitor history, không ghi sự kiện, không gọi AI và trả `Cache-Control: private, no-store`.

### API giỏ khách và gộp giỏ

- POST `/api/cart/guest/preview`: `{items:[{bookId,quantity}]}` → CartResponse; không lưu giỏ khách DB.
- POST `/api/cart/guest/items`: `{items,bookId,quantity}` → CartResponse; ghi CART_ADD sau kiểm tra thành công.
- POST `/api/cart/merge`: JWT CUSTOMER, `{mergeKey,items}` → `{cart,mergeKey,mergedBookCount,skippedItems}`; cùng key/payload không cộng lại.
- API `/api/cart` và sửa/xóa item yêu cầu đăng nhập. Mã giảm giá/đặt hàng vẫn chỉ CUSTOMER.
- Không dùng session cũ làm nguồn giỏ; xem [hướng dẫn](../docs/PERSISTENT_CARTS.md).
