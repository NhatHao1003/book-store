# EcoBook — Tracking, sách nổi bật và đánh giá sách

Thống kê cửa hàng đã có tại `/admin/statistics` (Admin), gồm doanh thu, top sách, thanh toán và tình trạng đơn.
Database đang dùng cần migration V10 sau V8/V9 trước khi chạy backend mới.
Xem [hướng dẫn thống kê cửa hàng](docs/STORE_STATISTICS.md) để biết cách nâng cấp và quy tắc tính theo ngày hoàn tất/thanh toán.

Hướng dẫn bàn giao nhánh `tracking`, cập nhật ngày 24/11/2026. Tài liệu này mô tả chức năng mới, cách chạy trên máy khác và chính xác các migration/dữ liệu mẫu cần nạp.

## 1. Những phần đã bổ sung

| Phần | Hành vi thực tế |
|---|---|
| Tracking | Ghi xem sách, tìm kiếm, thêm giỏ, tạo đơn, bấm sách chatbot gợi ý và gửi tin nhắn chatbot. Admin xem số lượt, biểu đồ, top sách/từ khóa tại `/admin/analytics`. |
| Điểm có trọng số | Dashboard tính số lượt × trọng số theo chính sách `v1`; vẫn giữ nguyên số lượt gốc. |
| Sách nổi bật | Trang chủ mặc định xếp sách ACTIVE còn hàng theo điểm của từng sách trong 30 ngày gần nhất; lựa chọn “Nổi bật trong 30 ngày”. |
| Review/rating | Đăng nhập để đánh giá 1–5 sao kèm bình luận; mỗi tài khoản một review/sách, được sửa/xóa. Hiển thị điểm trung bình, số review, phân bố sao và nhãn xác minh mua. |
| Kiểm duyệt | Admin ẩn/khôi phục review tại `/admin/reviews`; review bị ẩn không đóng góp vào rating công khai. |
| Kết nối chatbot | Ghi nhận tin nhắn được tiếp nhận và click vào sách gợi ý. Không lưu nội dung chat trong tracking. Chat/semantic là tính năng tùy chọn, cấu hình riêng bên dưới. |

### Điểm dashboard và điểm sách khác nhau thế nào?

| Sự kiện | Trọng số | Ý nghĩa |
|---|---:|---|
| `BOOK_VIEW` | 1 | Quan tâm ban đầu tới sách |
| `CHAT_MESSAGE` | 1 | Sử dụng tư vấn; chưa chứng minh ý định mua |
| `SEARCH_SUBMITTED` | 2 | Chủ động nêu nhu cầu tìm sách |
| `RECOMMENDATION_CLICK` | 3 | Quan tâm sách được chatbot đề xuất |
| `CART_ADD` | 5 | Ý định mua rõ hơn lượt xem |
| `ORDER_CREATED` | 10 | Đã tạo đơn thành công; chưa đồng nghĩa đã thanh toán/giao hàng |

**Dashboard:** cộng `số lượt × trọng số` của cả sáu loại trong khoảng ngày được chọn (UTC+7). Đây là chỉ số tương tác, không phải doanh thu, tỷ lệ chuyển đổi hoặc điểm sao.

**Sách nổi bật:** trong cửa sổ 30 ngày trượt, tính riêng cho mỗi sách:

```text
điểm sách = 1 × số khách xem khác nhau
          + 3 × số khách bấm gợi ý khác nhau
          + 5 × số khách thêm giỏ khác nhau
          + 10 × số đơn hợp lệ có chứa sách
```

- Mỗi visitor chỉ đóng góp một lần cho từng loại tương tác trên cùng sách trong kỳ. Visitor dựa trên cookie trình duyệt, không bảo đảm một người chỉ có một visitor khi đổi trình duyệt/xóa cookie.
- `ORDER_CREATED` được nối với `order_items` vì sự kiện đơn không có `book_id`. Mỗi đơn/sách được tính một lần, không nhân số lượng sách trong đơn. Chỉ tính đơn PENDING/CONFIRMED/SHIPPING/DELIVERED có sự kiện tạo đơn trong kỳ; đơn hủy không tính.
- Tìm kiếm và tin nhắn chung không xác định sách cụ thể nên không cộng cho sách nào.
- Áp dụng từ khóa/bộ lọc trước khi xếp hạng và phân trang; chỉ lấy sách ACTIVE còn hàng. Cùng điểm hoặc chưa có tương tác thì ưu tiên ID mới hơn. Trang chủ chưa nhập từ khóa mặc định nổi bật; tìm keyword có từ khóa vẫn mặc định mới nhất nếu URL chưa chọn sort. Semantic vẫn xếp theo độ phù hợp, không dùng điểm nổi bật.
- Không thay đổi cờ bestseller hoặc sao đánh giá. Điểm tính khi đọc, không có cột điểm hoặc bảng xếp hạng mới. Tắt tracking thì không ghi sự kiện mới; sự kiện cũ trong cửa sổ vẫn được dùng.

## 2. Yêu cầu và tải code

- JDK 21 trở lên có thể biên dịch target Java 21; Maven 3.6.3+.
- Node.js tương thích Vite 7 (20.19+ hoặc 22.12+) và npm.
- MariaDB hỗ trợ `VECTOR(768)`/vector index cho schema nền; cấu hình dự án đã dùng MariaDB 11.8.9 và kiểm tra local trên 13.0.2. Không thay MariaDB bằng MySQL thông thường cho script có VECTOR.

```powershell
git clone --branch tracking --single-branch https://github.com/NhatHao1003/book-store.git
cd book-store
```

Nếu đã clone repository: lưu các chỉnh sửa đang làm trước khi `git switch tracking` và `git pull --ff-only origin tracking`.

## 3. Database: bảng nào mới, chạy file nào?

Ứng dụng dùng `ddl-auto=validate`, không tự tạo schema, không tự chạy Flyway hoặc seed. Chạy SQL thủ công trên **đúng database** trước khi mở backend mới.

| Script | Thay đổi | Khi nào cần |
|---|---|---|
| `backend/database.sql` | Tạo schema nghiệp vụ và catalog nền, gồm `books`, tài khoản/đơn cũ, bảng `reviews` cũ và `book_search_vectors` | Chỉ cài lần đầu trên database mới có thể reset. Có lệnh DROP; không dùng để nâng cấp DB đang có dữ liệu. |
| `V3__activity_events.sql` | Thêm bảng **`activity_events`**, unique `event_id`, index thời gian/loại sự kiện | Bắt buộc cho tracking và sách nổi bật. Vẫn cần bảng khi `TRACKING_ENABLED=false` vì Hibernate validate entity. |
| `V4__book_reviews.sql` | Thêm bảng **`book_reviews`**, unique cặp sách/tài khoản, ràng buộc sao 1–5/trạng thái, index danh sách; bổ sung **`books.review_count`** nếu thiếu | Bắt buộc cho review/rating. Copy review cũ hợp lệ từ `reviews` khi chưa có cặp tương ứng; giữ bảng cũ và tính lại `books.rating_average/review_count` từ review VISIBLE. |
| `V2__gemini_search_vectors.sql` | Thêm **`book_search_vectors_gemini`**, vector 768 chiều | Chỉ khi bật semantic Gemini; không copy vector cũ sang bảng này. Không cần để chạy tracking/review/nổi bật. |
| `V5__persistent_carts.sql` | Tạo carts, cart_items và chứng từ gộp giỏ | Bắt buộc cho giỏ mới. |
| `V6__customer_accounts.sql` | Dữ liệu customer_accounts.sql, bổ sung tài khoản thiếu | Trước V7; không ghi đè tài khoản cũ. |
| `V7__book_review_data.sql` | Dữ liệu book_reviews.sql, tính lại rating/count | Sau V4 và V6; giữ review đã có. |
| `V12__account_email_verification.sql` | Thêm trạng thái chờ xác minh và metadata token; không đổi tài khoản ACTIVE/BLOCKED hiện có | Bắt buộc trước khi nâng cấp backend trên DB hiện hữu; chạy preflight trước. |

Các migration nằm tại `backend/src/main/resources/db/migration/`; seed nằm tại `backend/src/main/resources/db/seed/`. `V1__book_search_vectors.sql` phục vụ vector đời trước; schema nền đã có bảng tương ứng, không cần chạy V1 lại khi chỉ nâng cấp tracking/review.

### A. Máy mới, database mới

Mở terminal tại **thư mục gốc repository**, chạy MariaDB CLI (thay `mariadb` bằng đường dẫn tới `mariadb.exe` nếu chưa có trong PATH):

```powershell
mariadb --host=localhost --port=3306 --user=root --password --default-character-set=utf8mb4 --abort-source-on-error
```

Trong MariaDB CLI:

```sql
-- CHỈ database mới: script này reset ecobook_db rồi chạy các migration đúng thứ tự.
SOURCE backend/scripts/bootstrap.sql;
-- Thứ tự: database.sql -> V2 -> V3 -> V4 -> V5 -> V6 (accounts) -> V7 (reviews).
-- Không nhập trực tiếp book_reviews.sql: file export có CREATE TABLE và ID review cố định.
```

Không cần chạy thêm `book-store.sql`: đây là bản SQL nền khác ở gốc; dùng thống nhất `backend/database.sql` cho hướng dẫn này. Tài khoản DB cần quyền tạo/đổi bảng khi chạy migration; backend cần quyền đọc/ghi dữ liệu sau đó.

Database mới cài từ `backend/database.sql` đã có schema xác minh email hiện tại; không chạy V12 thêm lần nữa trên schema mới.

### B. Máy đã có database từ nhánh tracking cũ

Sao lưu database đang dùng. Không chạy `backend/database.sql` hoặc `book-store.sql` vì có lệnh reset. Mở MariaDB CLI từ thư mục gốc như trên, chọn tên DB khớp `DB_URL`:

```sql
USE ecobook_db;
-- Nếu chưa có V3; CREATE TABLE IF NOT EXISTS cho phép chạy lại.
SOURCE backend/src/main/resources/db/migration/V3__activity_events.sql;
SOURCE backend/src/main/resources/db/migration/V4__book_reviews.sql;
SOURCE backend/src/main/resources/db/migration/V5__persistent_carts.sql;
-- Hai migration dữ liệu này là tùy chọn trên DB đang dùng; kiểm tra báo cáo xung đột ID/email.
SOURCE backend/src/main/resources/db/migration/V6__customer_accounts.sql;
SOURCE backend/src/main/resources/db/migration/V7__book_review_data.sql;
```

Trước backend hỗ trợ xác minh email, chạy preflight chỉ đọc và migration mới trên database đang dùng:

```sql
SOURCE backend/scripts/account-verification-preflight.sql;
-- Dừng nếu bất kỳ truy vấn kiểm tra nào trả về ID; xử lý dữ liệu thủ công trước.
SOURCE backend/src/main/resources/db/migration/V12__account_email_verification.sql;
```

V12 là DDL MariaDB có implicit commit, không thể rollback nguyên khối. Sao lưu database, xác nhận
constraint `chk_account_status` trong kết quả preflight và thực hiện từng `ALTER TABLE` theo thứ tự
ghi trong migration. Migration tự bỏ qua việc thêm CHECK `token_version >= 0` nếu đã có điều kiện
tương đương. Không chạy `database.sql` để nâng cấp. Các tài khoản ACTIVE/BLOCKED hiện có vẫn giữ
trạng thái và không bị yêu cầu xác minh lại.

V4 không thay thế review mới đã tồn tại; chạy lại sẽ tính lại aggregate và tăng version sách. Chạy theo quy trình nâng cấp khi ứng dụng ngừng ghi, không chạy seed đồng thời với người dùng sửa review. Sau đó restart backend. **Trọng số và sách nổi bật không cần migration riêng ngoài bảng V3.**

Nếu đã dùng seed phiên bản cũ và chỉ muốn làm sạch chữ hiển thị:

```sql
SOURCE backend/src/main/resources/db/seed/remove_review_demo_prefix.sql;
SOURCE backend/src/main/resources/db/seed/remove_review_demo_name_suffix.sql;
```

Hai file chỉ làm sạch review/tên của ba tài khoản mẫu được nhận diện bằng email và credential bị vô hiệu hóa. Chạy lại seed mới cũng bỏ hậu tố tên trên đúng các tài khoản mẫu khóa này.

### Dữ liệu seed demo cũ (book_reviews_demo.sql, không phải V6/V7)

Bootstrap mới dùng V6/V7: 27 tài khoản tổng cộng và 26 review. Phần dưới mô tả seed demo cũ chạy tùy chọn riêng; không cần chạy sau V6/V7.

- **3 tài khoản CUSTOMER/BLOCKED**: Minh Anh, Quang Huy, Thu Hà, email lần lượt `review-demo.a@sample.invalid`, `review-demo.b@sample.invalid`, `review-demo.c@sample.invalid`. Không có mật khẩu đăng nhập; không thêm hậu tố “(dữ liệu mẫu)” vào tên.
- **25 review** trên 10 sách có ID **1, 2, 4, 9, 16, 28, 30, 42, 58, 84**, có nội dung và điểm 1–5 sao. Seed kiểm tra cả ID lẫn tiêu đề và trạng thái ACTIVE; nếu catalog khác, có thể bỏ qua sách không khớp.
- **1 đơn lịch sử** `ORD-REVIEW-DEMO-V1`, trạng thái DELIVERED, các dòng đơn cho tối đa 10 sách khớp và một dòng lịch sử giao hàng, để minh họa nhãn “Đã mua tại cửa hàng” của Minh Anh.
- Seed không thay tồn kho/số đã bán, không phát tracking và không tăng điểm nổi bật. Khi xây báo cáo doanh thu phải loại đơn minh họa này.
- Seed không tạo trùng review theo cặp tài khoản/sách khi chạy lại, không thay review người dùng hiện có. Trên catalog nền đầy đủ, dự kiến 25 review demo; tổng bảng có thể là 26 vì V4 chuyển thêm một review lịch sử từ SQL nền. Không dùng con số này làm dữ liệu thật cố định.
- Không có seed sự kiện tracking giả. Tạo tương tác thật để kiểm tra dashboard/sách nổi bật; danh sách ban đầu vẫn có sách nhờ thứ tự dự phòng.

### Kiểm tra sau migration/seed

```sql
SHOW TABLES LIKE 'activity_events';
SHOW TABLES LIKE 'book_reviews';
SHOW COLUMNS FROM books LIKE 'review_count';
SELECT COUNT(*) AS demo_reviews
FROM book_reviews r JOIN accounts a ON a.id=r.account_id
WHERE a.email IN ('review-demo.a@sample.invalid', 'review-demo.b@sample.invalid',
                 'review-demo.c@sample.invalid')
  AND a.password_hash='!disabled-review-demo';

-- Kết quả mong đợi: incorrect_aggregates = 0.
SELECT COUNT(*) AS incorrect_aggregates
FROM books b LEFT JOIN (
  SELECT book_id, ROUND(AVG(rating),2) AS average_rating, COUNT(*) AS total
  FROM book_reviews WHERE status='VISIBLE' GROUP BY book_id
) r ON r.book_id=b.id
WHERE b.rating_average<>COALESCE(r.average_rating,0)
   OR b.review_count<>COALESCE(r.total,0);
```

## 4. Cấu hình và chạy ứng dụng

### Backend

```powershell
cd backend
Copy-Item .env.example .env
```

Sửa `.env` bằng giá trị riêng của máy. Giữ file ở local, không commit:

```properties
DB_URL=jdbc:mariadb://localhost:3306/ecobook_db
DB_USERNAME=your_database_user
DB_PASSWORD=your_database_password
JWT_SECRET=replace_with_a_random_secret_of_at_least_32_bytes
PORT=8082
TRACKING_ENABLED=true
SEMANTIC_SEARCH_ENABLED=false
AI_CHAT_ENABLED=false
```

Thay `JWT_SECRET` bằng secret ngẫu nhiên ít nhất 32 byte. `.env` được nạp như Java properties: không bọc giá trị trong dấu nháy; dấu gạch chéo ngược cần viết `\\`. `application.properties` local và biến môi trường có thể ghi đè cấu hình; kiểm tra nếu ứng dụng kết nối nhầm DB/cổng.

Muốn tạo admin đầu tiên, bổ sung `ADMIN_EMAIL` và `ADMIN_PASSWORD` riêng (ít nhất 8 ký tự) trước startup. Chỉ tạo khi email chưa tồn tại; không tự nâng quyền hoặc đổi mật khẩu tài khoản có sẵn. Không có tài khoản admin mặc định. Đăng ký CUSTOMER mới trên giao diện để thử đặt hàng/review.

Đăng ký CUSTOMER mới tạo tài khoản `PENDING_VERIFICATION`, chưa đăng nhập và chưa gộp giỏ.
Để gửi thư, bật `MAIL_ENABLED=true` và cấu hình `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`,
`SMTP_PASSWORD`, `MAIL_FROM`, `MAIL_FRONTEND_BASE_URL` qua biến môi trường hoặc file `.env`
local (không commit thông tin SMTP). Mặc định mail tắt; bật mail bắt buộc dùng HTTPS, ngoại trừ
localhost khi phát triển. OTP gồm 6 chữ số, hiệu lực 1 phút, tối đa 5 lần nhập sai; gửi lại
chờ 60 giây và giới hạn 5 email mỗi giờ.
Lỗi SMTP hoặc hàng đợi đầy không hoàn tác đăng ký; gửi lại sau cooldown để phục hồi. Chưa có
outbox/retry bền vững nên sự kiện mail có thể mất nếu tiến trình dừng trước khi gửi.
Người dùng nhập OTP tại `/verify-email`, sau đó tự đăng nhập; giỏ khách chỉ gộp qua luồng đăng
nhập hiện có. Đăng ký trùng email trả 409 và không đổi mật khẩu tài khoản đang chờ.

```powershell
mvn spring-boot:run
# Hoặc trên Windows, tự tìm Maven PATH/IntelliJ và clean trước run:
# .\start.ps1
```

Chạy lệnh từ `backend` để đọc đúng `.env`. Backend mặc định ở `http://localhost:8082`; kiểm tra `/actuator/health`, `/api/ping`, `/swagger-ui.html`.

### Frontend (terminal khác)

Từ thư mục gốc repository:

```powershell
cd frontend
npm ci
npm run dev
```

Mở URL Vite hiển thị (thường `http://localhost:5173`). Vite proxy `/api` và `/files` sang `http://localhost:8082`. Nếu backend chạy cổng khác, đặt `API_PROXY_TARGET` trong `frontend/.env.local`, ví dụ `API_PROXY_TARGET=http://localhost:8083`, rồi restart Vite. Nếu đổi origin frontend, cập nhật `FRONTEND_ORIGINS` của backend. Dùng nhất quán localhost hoặc 127.0.0.1 để giữ cookie giỏ/visitor.

### Tùy chọn: semantic và chatbot

- Tracking/review/nổi bật chạy được khi semantic và chat tắt, không cần khóa AI.
- Semantic: chạy V2 trước; đặt `SEMANTIC_SEARCH_ENABLED=true` và `GEMINI_API_KEY` trong backend `.env`. Index nền tạo vector từ catalog thật; khi đang lập chỉ mục, API có thể trả `SEMANTIC_INDEXING`. Xem [backend/README.md](backend/README.md).
- Chat: đặt `AI_CHAT_ENABLED=true`, dùng `GEMINI_API_KEY` hoặc `AI_CHAT_API_KEY` riêng. Model đọc từ `AI_CHAT_MODEL`/cấu hình ứng dụng; tài khoản provider phải có quyền dùng model đó. Xem [AIChat.md](AIChat.md). Chat không yêu cầu bảng vector chỉ để ghi nhận tin/click.
- Không đặt khóa provider trong frontend hoặc file được commit.

## 5. Cách kiểm tra chức năng

1. Trang chủ mặc định “Sách nổi bật”; đổi sang Mới nhất/Giá để đối chiếu. Có thể gọi `GET /api/books?sort=featured&page=0&size=15`.
2. Mở chi tiết một sách, thêm vào giỏ, tạo đơn thật bằng CUSTOMER. Quay về trang chủ và tải lại để lấy thứ hạng mới. Lặp xem trên cùng visitor không cộng nhiều lần vào điểm nổi bật.
3. Nếu bật chat, gửi tin rồi bấm ảnh/tên sách được gợi ý. Click thêm giỏ không bị tính thành click gợi ý. Tìm kiếm/tin nhắn làm tăng dashboard nhưng không cộng trực tiếp cho sách.
4. Admin mở `/admin/analytics`, chọn đúng khoảng ngày UTC+7; so sánh số lượt và điểm theo công thức. Số đếm tracking là quan sát hành vi, không thay dữ liệu đơn chính thức.
5. Mở `/books/1`, xem review/summary; dùng CUSTOMER tạo, sửa, xóa review. Người chưa mua vẫn được đánh giá. Nhãn đã mua chỉ dựa vào đơn DELIVERED chứa đúng sách của đúng tài khoản.
6. Admin mở `/admin/reviews`, ẩn/khôi phục review; kiểm tra tổng số review và rating ở chi tiết/card cập nhật. Sửa một review đã ẩn không tự công khai lại.
7. Thử đăng ký bằng hộp thư kiểm thử SMTP: xác minh bằng nút trên trang liên kết, rồi đăng nhập. Không dùng tài khoản thật khi chưa có yêu cầu gửi thư.

## 6. Kiểm thử và vị trí code

```powershell
# Từ backend, dùng JDK phù hợp:
mvn test

# Từ frontend:
npm test
npm run build
```

Test backend mặc định dùng H2/mock provider, không cần gọi AI thật. `MariaDbVectorIntegrationTest` chỉ chạy khi cấu hình riêng database kiểm thử vector; không trỏ vào DB ứng dụng. Test H2/build không thay thế kiểm tra thực tế trên MariaDB và trình duyệt. Trên Windows nếu Mockito self-attach bị chặn, chạy từ terminal/IDE có quyền phù hợp hoặc cấu hình Byte Buddy javaagent cho JVM kiểm thử.

| Mục | File/thư mục |
|---|---|
| Trọng số dùng chung | `backend/src/main/java/com/bookstore/tracking/ActivityEventType.java` |
| Tổng hợp dashboard | `tracking/AnalyticsService.java`, `tracking/ActivityEventRepository.java` |
| Điểm nổi bật/phân trang | `repository/FeaturedBookSpecification.java`, `search/SearchService.java` |
| Review, aggregate và xác minh mua | `service/BookReviewService.java`, `repository/BookReviewRepository.java` |
| UI review/admin | `frontend/src/features/reviews/` |
| UI dashboard | `frontend/src/features/tracking/` |
| Trang chủ | `frontend/src/pages/public/HomePage.tsx` |
| Test nổi bật/review/tracking | `FeaturedBooksTest`, `BookReviewApiTest`, `TrackingApiTest`, các test frontend liên quan |

Các đường dẫn Java rút gọn trong bảng đều nằm dưới `backend/src/main/java/com/bookstore/`. Khi đổi trọng số dashboard, cập nhật cả policyVersion và tài liệu để người đọc biết điểm lịch sử được tính lại. Điểm nổi bật tái sử dụng cùng trọng số nhưng khử lặp theo visitor như mô tả ở trên.

Tài liệu chi tiết: [Tracking.md](Tracking.md), [USER_TRACKING_GUIDE.md](USER_TRACKING_GUIDE.md), [BOOK_REVIEWS_GUIDE.md](BOOK_REVIEWS_GUIDE.md), [BookReviews.md](BookReviews.md), [backend/README.md](backend/README.md), [frontend/README.md](frontend/README.md). Các báo cáo kiểm chứng cũ ghi nhận thời điểm chạy riêng, không phải cam kết đã kiểm tra mọi môi trường mới.

## Giỏ hàng lưu bền vững

Khách lưu ID/số lượng trong localStorage; backend preview giá/kho và xác nhận thêm. Tài khoản dùng carts/cart_items trong MariaDB. Sau đăng nhập, giỏ khách gộp bằng mergeKey chống gửi trùng. Chỉ bỏ phần khách của sách vượt kho và thông báo. Đặt hàng/xóa giỏ cùng transaction. Giỏ session cũ không tự chuyển; cần hoàn tất hoặc ghi lại trước nâng cấp. Xem [hướng dẫn giỏ hàng](docs/PERSISTENT_CARTS.md).

Hướng dẫn tự tích hợp thanh toán và public demo: [SePay + ngrok](docs/SEPAY_NGROK_GUIDE.md).
