
# EcoBook REST API

Java 21, Spring Boot 3.5.13, Spring Security 6, Spring Data JPA, MariaDB. API dùng DTO/ProblemDetail; Swagger tại `/swagger-ui.html`.

## Khởi động

1. Dùng database MariaDB 11.8.9 `ecobook_db` đã được khởi tạo. [database.sql](database.sql) hiện gồm schema nghiệp vụ, 84 sách mẫu và bảng `book_search_vectors` rỗng. Chỉ dùng khi chuẩn bị database mới có thể xóa dữ liệu: **đây là script reset**, gồm đơn/tài khoản và vector nếu đã tồn tại. Không chạy lại khi chỉ cập nhật chức năng tìm kiếm; backend không tự chạy SQL này.
2. Sao chép `.env.example` thành `.env` trong `backend`, điền `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` và `JWT_SECRET` (ngẫu nhiên ít nhất 32 byte). `application.yml` nạp `.env` khi chạy từ thư mục `backend`; không cần plugin IntelliJ. Dùng cú pháp Java properties: không bọc giá trị bằng dấu nháy, viết `\\` cho một dấu `\`. Có thể ghi đè bằng environment hoặc `application.properties` local được ignore. Giữ cấu hình DB/JWT đang dùng; không có khóa JWT mặc định dùng chung.
3. Database mới: từ thư mục gốc repository, dùng MariaDB CLI chạy `SOURCE backend/scripts/bootstrap.sql;` (có reset, chỉ dùng DB mới). Schema nền đã có các cột xác minh email hiện tại. Database đang dùng: backup, chạy migration còn thiếu, bắt buộc V5 cho giỏ; trước backend mới chạy `account-verification-preflight.sql`, xử lý mọi ID được báo rồi chạy V12. V6/V7 là dữ liệu demo, kiểm tra báo cáo xung đột trước khi dùng. Không nhập trực tiếp export book_reviews.sql. Backend không tự chạy migration. Từ backend chạy `mvn spring-boot:run` hoặc `powershell -ExecutionPolicy Bypass -File .\start.ps1`.
4. Chạy `npm.cmd install` rồi `npm.cmd run dev` trong `frontend`; Vite proxy `/api` và `/files` sang `localhost:8082`. Dùng nhất quán một hostname frontend để giữ cookie phiên. Nếu đổi cổng backend, đặt `API_PROXY_TARGET=http://localhost:PORT_MOI` cho Vite.

Backend mặc định kết nối `localhost:3306/ecobook_db`, không tạo/chỉnh schema (`ddl-auto=validate`, SQL init off). Env có thể thay đổi: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (tối thiểu 32 byte), `PORT`, `FRONTEND_ORIGINS`, `COOKIE_SECURE`.

Baseline có 84 sách, 6 thể loại, 67 tác giả, 9 NXB, 4 mã giảm giá, 2 tài khoản lịch sử BLOCKED, 1 đơn mẫu DELIVERED, 1 review và 4 tin. Sau bootstrap V6/V7, tổng cộng có 27 tài khoản và 26 review. Hai tài khoản mẫu không có mật khẩu đăng nhập. **Tạo Customer mới bằng giao diện đăng ký**. Không có mật khẩu Admin mặc định; nếu cần, đặt `ADMIN_EMAIL` và `ADMIN_PASSWORD` (8+ ký tự) khi khởi động để tạo Admin đầu tiên. Admin không được đặt hàng.

## API đã triển khai

| Method | URL | Nội dung/quyền |
|---|---|---|
| GET | `/api/ping`, `/actuator/health` | Kiểm tra dịch vụ |
| GET | `/api/categories` | Thể loại |
| GET | `/api/books?q=&sort=featured&page=0&size=15` | Duyệt catalog SQL, không AI; categoryId/minPrice/maxPrice/inStock |
| GET | `/api/books?q=nhu+cầu&sort=relevance&page=0&size=15` | Hybrid keyword + semantic, một response phân trang, không mode |
| GET | `/api/books/{id}` | Chi tiết sách ACTIVE |
| GET | `/api/recommendations?preferredCategoryIds=1&preferredCategoryIds=3` | Tối đa 5 sách gợi ý; sở thích là tùy chọn, chỉ lịch sử tài khoản đã xác thực mới được dùng |
| GET | `/api/books/{id}/reviews` | Public, review hiển thị và tổng hợp sao/phân trang |
| GET | `/api/books/{id}/reviews/me` | Đăng nhập, review của chính mình, 204 nếu chưa có |
| POST | `/api/books/{id}/reviews` | Đăng nhập; rating 1–5 và comment, không bắt buộc mua |
| PUT/DELETE | `/api/books/{id}/reviews/me` | Sửa/xóa review của chính mình; sửa cần version |
| GET | `/api/admin/reviews` | ADMIN, danh sách kiểm duyệt |
| PUT | `/api/admin/reviews/{id}/moderation` | ADMIN; status, reason, version |
| POST | `/api/auth/register` | fullName/email/phone/password/confirmPassword → 201 `PENDING_VERIFICATION`, không JWT |
| POST | `/api/auth/verify-email` | token lấy từ fragment liên kết → xác minh một lần, không JWT |
| POST | `/api/auth/resend-verification` | email → 202 cùng nội dung phản hồi không tiết lộ trạng thái tài khoản |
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

Mọi request ghi phải có `X-Requested-With: XMLHttpRequest`; frontend tự gắn. JWT trong Authorization, cookie chỉ dùng giỏ; CORS chỉ cho origin đã cấu hình. Cookie không được dùng để xác thực tài khoản. Login giữ giỏ và đổi session ID. Rate limit login/register/verify/resend là 20 lần/10 phút/IP, một instance.

### Đăng ký và xác minh email

Local/test mặc định `MAIL_ENABLED=false`; backend vẫn không trả token hoặc tự kích hoạt tài khoản.
Để gửi thư, cấu hình các biến môi trường `MAIL_ENABLED=true`, `SMTP_HOST`, `SMTP_PORT`,
`SMTP_USERNAME`, `SMTP_PASSWORD`, `MAIL_FROM`, `MAIL_FRONTEND_BASE_URL`. URL frontend được lấy
từ cấu hình máy chủ (không lấy từ Host header), dùng HTTPS ngoài localhost. SMTP có timeout
5 giây; gửi bất đồng bộ qua executor một worker/queue 100. Lỗi gửi và queue đầy không rollback
tài khoản. OTP 6 chữ số được băm bằng password encoder, hiệu lực 1 phút, tối đa 5 lần nhập sai;
gửi lại chờ 60 giây và giới hạn 5 lần/giờ. Chưa có outbox/retry bền vững khi tiến trình dừng.

POST `/api/auth/register` chuẩn hóa tên/email/phone, tạo CUSTOMER `PENDING_VERIFICATION` và
không trả JWT. Email trùng ở mọi role/trạng thái trả `409 EMAIL_EXISTS`; database UNIQUE(email)
vẫn là chốt chống race. Đăng nhập kiểm tra mật khẩu trước, sau đó trả `403 EMAIL_NOT_VERIFIED`
cho tài khoản chờ; tài khoản BLOCKED giữ lỗi cũ. Trang verify chỉ POST khi người dùng bấm nút,
không xác minh qua GET hoặc tự đăng nhập. V13 vô hiệu hóa link cũ nhưng giữ nguyên trạng thái
PENDING_VERIFICATION; các tài khoản này có thể yêu cầu OTP mới. Admin có thể lọc tài khoản chờ
nhưng không được mở khóa/kích hoạt chúng. Tài khoản ACTIVE/BLOCKED cũ tiếp tục hoạt động theo trạng thái hiện tại.

`POST /api/orders`: receiverName, receiverPhone, email, shippingAddress, note, paymentMethod=`COD`, promotionCode tùy chọn. Không nhận giá/tổng từ client. Key 16–80 ký tự chữ/số/gạch nối, duy nhất theo account; gửi lại cùng key trả đơn cũ, không trừ kho lần nữa. Frontend giữ cùng key khi thử lại sau lỗi. Snapshot tên/giá và lịch sử PENDING được lưu cùng transaction. Hết tồn/hết lượt mã rollback; giỏ chỉ xóa sau commit. Đồng thời dùng khóa theo thứ tự ID và update kho có điều kiện.

Mã seed `ECO10`: giảm 10%, tối đa 30.000₫ từ 150.000₫; `SACH20K`: giảm 20.000₫ từ 200.000₫. `HETHAN` và `HETLUOT` để kiểm tra lỗi. Ngày hiệu lực tính theo thời điểm chạy seed. `flash_sales` được giữ từ dữ liệu gốc nhưng chưa áp giá flash theo thời gian; API dùng `books.price` làm giá bán chính thức.

Đã có chatbot, tìm kiếm ngữ nghĩa, xác minh email đăng ký, quản trị sách/tài khoản/đơn hàng, thông tin AI, analytics và đánh giá sách/kiểm duyệt. Xem [hướng dẫn Admin](ADMIN_GUIDE.md), [luồng ngữ nghĩa](SEMANTIC_SEARCH.md), [Tracking.md](../Tracking.md), [BOOK_REVIEWS_GUIDE.md](../BOOK_REVIEWS_GUIDE.md). Chưa có thanh toán online, quản lý đổi quyền hoặc nhiều instance/session phân tán.

## Tìm kiếm kết hợp từ khóa và ngữ nghĩa

Một ô tìm kiếm, không công tắc và không truyền mode. q rỗng duyệt catalog SQL như trước,
không gọi embedding. q có nội dung lấy hai nguồn ứng viên (tối đa 100 mỗi nguồn), gộp bằng
RRF k=60, loại trùng và giữ tối đa 100 kết quả. Khi sort=relevance, tên sách khớp chính xác
đứng trước. Tiếp theo là RRF, keyword rank, semantic rank và ID để thứ tự ổn định.

Keyword xét tên, tác giả, thể loại, NXB và mô tả; ưu tiên khớp tên chính xác/bắt đầu/chứa.
Semantic catalog dùng query embedding 768 chiều, cosine và JOIN sách hiện tại để lọc
ACTIVE/category/giá/kho trước LIMIT. Không dùng giá/kho từ metadata vector.
Sau fusion backend đọc lại sách sống trước trả response; không giữ transaction DB khi gọi Google.

### API, phân trang và fallback

- GET /api/books?q=Java&sort=relevance&page=0&size=15; bộ lọc categoryId/minPrice/maxPrice/inStock.
- items/page/size/totalItems/totalPages/search là một contract cho mọi request catalog.
- search gồm status, message, effectiveSort, totalRelation, candidateLimit, truncated; không mode.
- q rỗng: totalRelation=EXACT, tổng catalog chính xác; featured giữ cách xếp hạng 30 ngày.
- q có nội dung: totalRelation=CANDIDATE_WINDOW, tổng chỉ trong cửa sổ tối đa 100 sách,
  không phải tổng toàn catalog. Sort giá/tên/mới nhất chỉ sắp trong cửa sổ phù hợp này.
  featured với q được chuẩn hóa về relevance. UI ghi “Hiển thị N sách phù hợp”.
- Semantic tắt, chưa có vector hoặc nhánh embedding/vector lỗi: HTTP 200 DEGRADED và keyword;
  keyword không khớp vẫn rỗng, không trả toàn catalog. Lỗi catalog/validation giữ 5xx/400.
- URL cũ có mode được bỏ riêng tham số đó, giữ q và bộ lọc; không duy trì hai nhánh catalog.
- Tracking tìm kiếm mới không yêu cầu searchMode từ trình duyệt; server ghi hybrid, analytics
  giữ các dòng keyword/semantic lịch sử. Không tự tách giá trong câu thành hard filter.

### Chỉ mục, timeout và chi phí

Giữ model gemini-embedding-001, 768 chiều, RETRIEVAL_QUERY/RETRIEVAL_DOCUMENT và L2.
Document chứa tên/tác giả/thể loại/NXB/mô tả, tối đa 1.500 Unicode code point, bỏ HTML;
metadata bookId/title/contentHash. Giá/kho không embedding. Thêm/sửa/ngừng bán/đổi tên thể loại
yêu cầu đồng bộ sau commit; không tự quét catalog khi startup hoặc tạo lịch đồng bộ mới.

Query HTTP dùng timeout riêng 3 giây; timeout indexing document mặc định 15 giây được giữ.
Chỉ cache query embedding thành công: TTL 60 giây, tối đa 256 entry, không cache tiền/kho/kết quả
catalog hoặc lỗi. Đổi filter/page trong TTL không phải embedding lại q. Điều này giảm lời gọi
nhưng chưa chứng minh chi phí/P95 thực tế; tìm có nội dung gọi AI thường xuyên hơn opt-in cũ.

Nếu chưa cấu hình: chuẩn bị V2 trên database đã chọn sau backup; không chạy database.sql reset,
không copy vector Ollama vào bảng Gemini. Trong cấu hình local đã gitignore đặt
app.search.semantic.enabled=true và app.search.semantic.api-key=YOUR_GEMINI_API_KEY;
không ghi key thật vào source/frontend/log. Giữ min-similarity=0.45 làm baseline, không coi là tối ưu.
Restart backend để nạp code/cấu hình, Admin dùng /admin/ai đồng bộ thiếu/cũ/dư vector.

Chat BookTools vẫn dùng semantic nội bộ, top 5 và lỗi semantic 503; không đổi tool schema
hoặc buộc chat dùng contract catalog hybrid. Luồng chat cũ có thể đọc nhiều vector hơn catalog.

### Kiểm tra và giới hạn bằng chứng

Unit/API test dùng fake model/HTTP và H2. Kiểm tra ranking, duplicate, pin tên, pagination,
fallback, bộ lọc sống, cache và timeout; chạy cả tracking/chat/index/featured regressions.
MariaDB vector/EXPLAIN cần database test riêng và chỉ chạy opt-in, không thử DDL trên DB kinh doanh.
Các fixture trong src/test/resources/search/hybrid-queries.json là 30 tình huống có ranking giả lập
để kiểm thử hợp nhất, không phải kết quả Gemini hoặc bằng chứng cải thiện chất lượng thực tế.
Phải đo Recall@10/NDCG@10, exact top-1, P50/P95 và số lần embedding trên catalog/nhãn thực
trước khi kết luận tốt hơn hoặc chốt threshold/candidate window.

Chi tiết file và luồng index: xem [SEMANTIC_SEARCH.md](SEMANTIC_SEARCH.md).

### Nếu startup báo NoClassDefFoundError: BookRepository

Nếu import trong source đúng nhưng javap của target/classes/SearchService.class hiện LBookRepository; thay vì tên com/bookstore/repository/BookRepository, output đã chứa class được biên dịch lỗi. Dừng process backend đang lỗi, dùng start.ps1 để Maven clean/compile/run lại hoặc chạy mvn clean spring-boot:run bằng Java 21. Trong IntelliJ, Reload Maven rồi Rebuild Project trước khi chạy lại; tránh IDE tiếp tục ghi class chưa compile thành công vào target/classes. Không cần thêm @Autowired hoặc sửa repository để che lỗi classpath. start.ps1 hiện luôn clean trước test/run.

### Khôi phục phạm vi tìm kiếm theo yêu cầu mới

Cả keyword và nội dung embedding dùng đủ tên sách, tên tác giả, thể loại, nhà xuất bản và mô tả. Keyword là điều kiện OR trên năm trường, kết hợp AND với bộ lọc ACTIVE/giá/kho/thể loại đang chọn. Ngưỡng mặc định YAML là 0.45; không thêm ánh xạ từ khóa hoặc tự chuyển mode. Khi thay payload embedding hoặc ghi SQL trực tiếp, Admin dùng `/admin/ai` để kiểm tra/đồng bộ theo hash. Không reset database. Chưa đo lại chất lượng Gemini của payload đầy đủ trong lần này.
## Thống kê cửa hàng

Admin mở `/admin/statistics`, API `GET /api/admin/statistics?from=YYYY-MM-DD&to=YYYY-MM-DD&top=5`.
Trước khi chạy backend mới trên database đã có V8/V9, chạy migration
`src/main/resources/db/migration/V10__store_statistics.sql` để thêm ngày hoàn tất và index.
Không chạy lại bootstrap trên database đang dùng. Xem [cách tính và nâng cấp](../docs/STORE_STATISTICS.md).

Trang `/admin/analytics` vẫn là thống kê hành vi, không dùng làm nguồn doanh thu.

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

## Quản lý thể loại và nâng cấp V9

API ADMIN: `GET /api/admin/categories?q=&page=0&size=20`, `POST /api/admin/categories`,
`PUT /api/admin/categories/{id}`, `DELETE /api/admin/categories/{id}`. Body tạo/sửa:
`{"name":"Điện ảnh","slug":"dien-anh"}`. Tên và slug được trim, dài tối đa 150;
slug chỉ nhận chữ thường ASCII, số và gạch nối giữa các cụm. Phân trang nhận size 1–100.
Danh sách trả `bookCount` gồm cả sách ngừng bán. Xóa thể loại có sách trả 409;
khóa ngoại vẫn là chốt bảo vệ khi thêm/sửa sách đồng thời.

Với database đang dùng, thực hiện chủ động theo thứ tự:

1. Chọn đúng schema, chạy **chỉ đọc** `SOURCE backend/scripts/category-promotion-check.sql;`
   từ thư mục gốc. Kiểm tra collation thực tế, unique index tên/slug và FK `ON DELETE RESTRICT`.
   Nhóm trùng dùng `TRIM(name)` theo collation cột, gồm khác hoa/thường và dấu nếu MariaDB coi là trùng.
   Nếu có tên trùng, rỗng hoặc khoảng trắng/ký tự điều khiển biên (gồm tab, CR, LF), dừng để chủ dữ liệu xử lý các ID được báo;
   không tự gộp/xóa/đổi tên. Các voucher legacy được báo để xem xét, không được tự sửa/reset.
2. Sao lưu database và ghi lại schema/index hiện tại trước thay đổi.
3. Sau khi preflight sạch, dùng MariaDB CLI chạy
   `SOURCE backend/src/main/resources/db/migration/V9__category_name_unique.sql;`.
   Không dùng `--force`: V9 dừng khi phát hiện tên chưa hợp lệ, thêm unique tên nếu chưa có
   index unique đầy đủ chỉ trên `name`; index tương đương đã tồn tại được giữ nguyên.
   Nếu V9 dừng, routine `migrate_category_name_v9` có thể còn lại; kiểm tra nguyên nhân
   và routine trước lần chạy tiếp theo, không chạy lại mù quáng.
4. Chạy lại preflight, xác nhận unique tên/slug và FK rồi mới khởi động backend.
   Backend không tự chạy migration. H2 không chứng minh quy tắc collation/khóa MariaDB.

Hai script cài mới `backend/database.sql` và `book-store.sql` đã có unique tên; chúng có
thao tác reset nên **không chạy trên database đang dùng**. `bootstrap.sql` hiện tham chiếu
V7 nhưng file lịch sử đó đang thiếu; cần chủ dự án thống nhất bộ migration trước nghiệm thu
cài DB mới. V9 không sửa/khôi phục V7 hoặc thay lịch sử migration.

`CategoryMariaDbIntegrityTest` là kiểm tra opt-in bằng `TEST_DB_URL`, `TEST_DB_DRIVER`,
`TEST_DB_USER`, `TEST_DB_PASSWORD`; URL chỉ được trỏ tới MariaDB `ecobook_test`.
Test cần schema test trống (không có `categories`, `books` hoặc routine V9), tạo rồi dọn
đúng bảng/routine do nó tạo. Nếu đã có các bảng đó, test bỏ qua, không reset dữ liệu;
SKIPPED không chứng minh migration/collation/FK đã đạt. Không trỏ biến test vào DB kinh doanh.

Đổi tên giữ nguyên ID và liên kết sách, phát `BookChanged` sau commit cho sách liên quan;
chỉ sửa slug không đồng bộ lại index. Nếu embedding lỗi, tên vẫn được lưu. Admin xem trạng thái
và dùng chức năng đồng bộ lại tại `/admin/ai`; không chạy seed hay reset database để xử lý lỗi index.
