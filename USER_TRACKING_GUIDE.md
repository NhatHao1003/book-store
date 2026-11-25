# User tracking — hướng dẫn chạy, đọc code và thuyết trình

## 1. Phần đã triển khai

Theo thiết kế trong `Tracking.md`, phần tracking dùng một bảng `activity_events`, backend Spring Boot và trang React `/admin/analytics`.

| Sự kiện | Nơi phát | Ý nghĩa |
|---|---|---|
| BOOK_VIEW | BookDetailPage | Mở chi tiết sách đã tải thành công |
| SEARCH_SUBMITTED | Header | Bấm Tìm hoặc Enter với nội dung không rỗng |
| CART_ADD | CartController | Một thao tác thêm giỏ thành công, không phải số cuốn |
| ORDER_CREATED | OrderController | Một đơn mới đã commit |
| CHAT_MESSAGE | ChatService, sau quota và lấy lock, trước lời gọi model | Tin chat hợp lệ được tiếp nhận, kể cả model trả lỗi |
| RECOMMENDATION_CLICK | Link ảnh/tên BookCard được ChatWidget đánh dấu recommendation | Click sách được chatbot gợi ý; không tính nút thêm giỏ |

Không tạo số liệu chat giả. Hai chỉ số chat hiển thị 0 nếu chưa có sự kiện. Dashboard gồm bảy chỉ số, biểu đồ xem/tìm/chat theo ngày, top 10 sách và top 10 từ khóa theo chế độ tìm. Bổ sung ngày 23/11/2026: bảng điểm hành vi theo chính sách v1 — xem/chat=1, tìm=2, click gợi ý=3, thêm giỏ=5, tạo đơn=10. Điểm bằng số lượt nhân trọng số; số lượt gốc giữ nguyên. Xem định nghĩa và kịch bản demo trong [Tracking.md, mục 16](Tracking.md#16-trọng-số-hành-động-và-tích-hợp-chatbot-hiện-tại).

Giao diện dùng input ngày HTML và biểu đồ SVG có bảng số liệu mở rộng, thay cho DatePicker/Recharts được gợi ý trong kế hoạch. Cách này không cần cài thêm dependency và vẫn có bộ lọc ngày, biểu đồ, loading, lỗi và trạng thái rỗng.

## 2. Chuẩn bị database — làm trước khi chạy backend mới

1. Trong công cụ quản lý MariaDB, chọn đúng database của dự án (mặc định `ecobook_db`; kiểm tra cấu hình máy bạn). Sao lưu database nếu đang dùng chung với nhóm.
2. Mở và chạy **chỉ** file `backend/src/main/resources/db/migration/V3__activity_events.sql`.
3. Kiểm tra:

```sql
SHOW CREATE TABLE activity_events;
SELECT COUNT(*) FROM activity_events;
```

Không chạy lại `database.sql` hoặc `book-store.sql` để cài tracking. Migration này chỉ bổ sung bảng analytics; không thêm khóa ngoại vào dữ liệu nghiệp vụ.

Dự án chưa cấu hình Flyway tự chạy migration. Việc đặt file trong `db/migration` chưa làm SQL tự chạy. `ddl-auto=validate` yêu cầu bảng tồn tại **kể cả khi tắt tracking**. `CREATE TABLE IF NOT EXISTS` không sửa một bảng cũ có cấu trúc sai.

## 3. Chạy backend trong IntelliJ

Mở project Maven ở thư mục `backend`, Reload Maven và dùng JDK 21 trở lên phù hợp project.

Trong Run → Edit Configurations → cấu hình `BookstoreApplication`:

- Working directory: `D:\book-store-main\book-store-main\backend`.
- Giữ các biến kết nối database và `JWT_SECRET` đang dùng của nhóm.
- Thêm environment variable `TRACKING_ENABLED=true`.
- Để tạo tài khoản Admin demo riêng, thêm `ADMIN_EMAIL` là email demo chưa tồn tại và `ADMIN_PASSWORD` là mật khẩu demo từ 8 ký tự trở lên. Không dùng email đã đăng ký Customer: DataInitializer chỉ tạo khi email chưa tồn tại, không tự nâng quyền.

Ứng dụng đọc cấu hình từ environment, `backend/.env` và file `application.properties` local. `application.yml` đã khai báo nạp `.env`; đặt Working directory là thư mục `backend`, không cần plugin IntelliJ. Không đưa mật khẩu/JWT vào source code.

Chạy `BookstoreApplication`, kiểm tra backend ở cổng `8082`. Nếu IDE đang chạy code cũ, dừng ứng dụng rồi build và chạy lại.

Các cấu hình có thể thay đổi:

```properties
# Có thể đặt trong backend/application.properties (file cấu hình cục bộ)
app.tracking.enabled=true
app.tracking.retention-days=90
app.tracking.rate-limit-per-minute=120
```

Nếu dùng biến môi trường, `TRACKING_ENABLED=true` được ánh xạ bởi `application.yml`. Sau khi thay cấu hình cần restart backend.

## 4. Chạy frontend trong VS Code

Mở terminal tại `D:\book-store-main\book-store-main\frontend`:

```powershell
npm install
npm run dev
```

Mở địa chỉ Vite in trong terminal, thường là `http://127.0.0.1:5173`. Dùng cùng hostname xuyên suốt demo, không đổi qua lại `localhost` và `127.0.0.1` vì cookie thuộc các hostname khác nhau. Proxy `/api` đã trỏ tới backend `8082`.

Đăng nhập Admin, bấm **Thống kê hành vi** trên Header hoặc mở `/admin/analytics`. Customer nhập trực tiếp URL sẽ thấy thông báo không có quyền; backend cũng trả 403 nếu gọi API bằng token Customer.

## 5. Hiểu ba loại danh tính

- `visitor_id`: UUID ngẫu nhiên do server cấp trong cookie HttpOnly, SameSite=Lax, hạn 30 ngày. Đại diện một trình duyệt, không chứng minh là một người thật.
- `account_id`: ID tài khoản đã đăng nhập, lấy từ principal JWT kiểu Long. Client không được quyết định ID này.
- `HttpSession/JSESSIONID`: dùng cho giỏ hàng. Tracking không tạo session để cấp visitor và không lưu raw JSESSIONID.

Guest xem sách có `account_id=NULL`. Sau login vẫn giữ visitor; sự kiện mới có account ID. Sau logout, sự kiện mới không có account ID. Không gán ngược các hoạt động Guest cũ cho tài khoản vừa đăng nhập.

## 6. Đọc code theo luồng

```mermaid
flowchart TD
    UI[Header / BookDetailPage] --> Init[Khởi tạo visitor cookie]
    Init --> API[TrackingController: quota và validation]
    Cart[Thêm giỏ thành công] --> Track[TrackingService]
    Order[Tạo đơn đã commit, created=true] --> Track
    API --> Track
    Track --> TX[Transaction riêng: saveAndFlush]
    TX --> DB[(activity_events)]
    Admin[Admin: chọn ngày và Làm mới] --> Read[AnalyticsController / Service]
    Read --> Aggregate[COUNT / DISTINCT / GROUP BY]
    DB --> Aggregate
    Aggregate --> Dashboard[Thẻ số liệu / biểu đồ / top 10]
```

### A. Khách mở sách

1. `frontend/src/pages/public/BookDetailPage.tsx` gọi hook lấy thông tin sách.
2. Khi có dữ liệu hợp lệ, effect tạo UUID cho lượt điều hướng. `useRef` giữ khóa `location.key + bookId` và chặn gửi lại khi refetch hoặc StrictMode chạy lại effect.
3. `features/tracking/trackEvent.ts` dùng một Promise chung để gọi `POST /api/tracking/visitor` trước lần gửi đầu; các component đồng thời dùng chung bước khởi tạo.
4. `trackingApi.ts` dùng axios chung, tự gửi cookie, JWT nếu có và header `X-Requested-With`.
5. `TrackingController` lấy visitor/account từ server, kiểm tra quota và dữ liệu.
6. `TrackingService.recordClient()` chuẩn hóa trường dữ liệu và chuyển cho `safeRecord()`.
7. Repository lưu một dòng vào `activity_events` với thời gian server `Instant.now()`.

Source được chuyển từ Link trong `BookCard`: từ kết quả tìm kiếm là SEARCH, catalog là CATALOG; mở trực tiếp mặc định CATALOG. Khi có chat, Link có thể truyền `state={{ trackingSource: 'CHAT' }}`.

### B. Khách tìm sách

`Header.tsx` chỉ phát SEARCH_SUBMITTED trong handler submit, sau khi kiểm tra nội dung. Mỗi submit sinh UUID mới nên bấm hai lần cùng nội dung là hai lần tìm. Đổi bộ lọc, sort, phân trang, refetch hoặc chỉ bật switch semantic không gọi điểm phát này.

Không đặt tracking trong interceptor hoặc queryFn: một request tải dữ liệu chưa chắc tương ứng một hành động của người dùng.

### C. Khách thêm giỏ

`CartController.add()` gọi `cart.change()` trong lock session hiện có. Nếu lỗi thiếu tồn kho, code thoát bằng exception và không ghi CART_ADD. Khi thành công, giữ kết quả, thoát lock rồi ghi tracking. PUT sửa số lượng và GET giỏ không ghi CART_ADD.

### D. Khách đặt đơn

`OrderController.place()` gọi bean `OrderService.place()` có transaction. Khi service trả về, transaction tạo đơn đã commit. Nếu `created=true`, controller xóa giỏ và sau khi ra khỏi lock mới ghi ORDER_CREATED.

- Retry cùng Idempotency-Key trả `created=false`, không ghi thêm.
- Event ID dạng `ORDER_CREATED:<orderId>` có unique constraint, bảo vệ thêm ở database.
- Nếu rollback, service ném exception, controller không đi tới đoạn ghi event.

### E. Vì sao lỗi tracking không làm đơn hàng thất bại?

`safeRecord()` sử dụng `TransactionTemplate` với `PROPAGATION_REQUIRES_NEW`. Đây là transaction riêng cho analytics. `saveAndFlush()` buộc lỗi ghi xuất hiện trước hoặc tại commit; try/catch bao ngoài toàn bộ `executeWithoutResult` để transaction đã rollback trước khi xử lý lỗi.

Lỗi trùng event ID được bỏ qua. Lỗi database khác chỉ log tên loại lỗi, không log nội dung tìm kiếm/JWT và không ném ngược vào nghiệp vụ. Validation công khai nằm ngoài hàm này nên dữ liệu sai vẫn trả 400; quota trả 429.

Unique constraint mới là bảo vệ cuối cùng trước hai request đồng thời; kiểm tra `exists` rồi `save` đơn thuần không đủ.

### F. Admin xem thống kê

1. `AdminRoute.tsx` đợi bootstrap tài khoản; lỗi tải tài khoản có nút thử lại. Guest chuyển tới login, Customer bị chặn.
2. `AnalyticsPage.tsx` gọi TanStack Query với key gồm `from/to`. Thay ngày rồi Áp dụng sẽ tải đúng khoảng; cùng khoảng thì refetch.
3. `AnalyticsController` nhận ngày và được SecurityConfig bảo vệ `/api/admin/** → ADMIN`.
4. `AnalyticsService` kiểm tra tối đa 90 ngày, đổi ngày UTC+7 sang khoảng UTC `[đầu from, đầu ngày sau to)`.
5. Repository chạy năm truy vấn tổng hợp: đếm theo loại, visitor distinct, theo ngày, top sách, top từ khóa. Không tải toàn bộ lịch sử về Java để đếm.
6. Service điền số 0 cho ngày không có sự kiện, trả DTO để React vẽ.

Ví dụ ngày 12/11/2026 UTC+7 tương ứng từ `2026-11-11T17:00:00Z` đến trước `2026-11-12T17:00:00Z`. Sự kiện đúng mốc cuối thuộc ngày 13/11.

### G. Quota và dọn dữ liệu

`TrackingService` giới hạn mặc định 120 event/phút/visitor, thêm mức gấp 5 lần cho IP trực tiếp. Bucket có giới hạn kích thước và được dọn mỗi phút. Đây là quota trong RAM cho một backend, không phải giải pháp chống gian lận phân tán.

Job 03:00 UTC+7 mỗi ngày xóa event cũ hơn 90 ngày. Khi tracking disabled: không ghi, không cấp cookie mới, không chạy retention; Admin vẫn đọc lịch sử. Không dùng database nghiệp vụ để thử xóa dữ liệu retention.

## 7. Demo khi thuyết trình (5–7 phút)

Chuẩn bị Admin demo, Customer demo, một sách còn hàng và database dev riêng. Có thể dùng cửa sổ thường cho Admin, cửa sổ ẩn danh cho khách. Các cửa sổ ẩn danh cùng một phiên thường chia sẻ cookie, không mặc định là nhiều visitor.

| Bước | Thao tác trên màn hình | Kết quả mong đợi |
|---|---|---|
| 1 | Admin mở thống kê, chọn ngày hôm nay, Làm mới | Ghi lại số ban đầu; không cần xóa dữ liệu cũ |
| 2 | Khách mở chi tiết một sách | Lượt xem tăng 1 sau Admin Làm mới |
| 3 | Submit từ khóa `quản lý tiền` một lần | Lượt tìm tăng 1, từ khóa vào bảng top nếu đủ hạng |
| 4 | Bấm submit lại cùng từ khóa | Lượt tìm tăng tiếp 1 |
| 5 | Đổi sort/trang/bộ lọc, không submit | Lượt tìm không tăng |
| 6 | Khách thêm 2 cuốn trong một thao tác | Thao tác thêm giỏ tăng 1, không tăng 2 |
| 7 | Customer demo đặt một đơn COD hợp lệ | Đơn được ghi nhận tăng 1, đơn hàng vẫn hoạt động như cũ |
| 8 | Admin Làm mới, mở bảng số liệu từng ngày | Các chỉ số phản ánh hoạt động mới; khách có hoạt động có thể tăng 0 hoặc 1 nếu trình duyệt đã có sự kiện hôm nay |
| 9 | Customer thử vào `/admin/analytics` | Giao diện chặn quyền; API token Customer trả 403 |

Nếu mở sách khác trong các bước tiếp theo, BOOK_VIEW sẽ tăng tương ứng; đừng hứa tổng tăng đúng 1 cho cả buổi demo. Dashboard không tự realtime: bấm Làm mới để lấy dữ liệu mới.

Trong DevTools → Network lọc `tracking`, chỉ ra request visitor rồi events và response 204. Trong Application → Cookies chỉ ra HttpOnly visitor_id. Không chiếu token/mật khẩu lên màn hình thuyết trình.

SQL đối chiếu (chỉ đọc):

```sql
SELECT id, event_id, event_type, visitor_id, account_id, book_id, order_id,
       search_query, search_mode, source, created_at
FROM activity_events
ORDER BY id DESC LIMIT 30;

SELECT event_type, COUNT(*) AS total
FROM activity_events
WHERE created_at >= UTC_TIMESTAMP() - INTERVAL 1 HOUR
GROUP BY event_type;
```

SQL giờ gần nhất không nhất thiết bằng bộ lọc ngày trên dashboard; khi đối chiếu chính xác phải dùng cùng khoảng UTC.

Demo chống trùng: trong Network sao chép body một BOOK_VIEW, gửi lại qua Postman với cùng cookie và header `X-Requested-With: XMLHttpRequest`. Giữ nguyên eventId; hai lần gửi đều trả 204 nhưng DB chỉ có một dòng. Gửi `ORDER_CREATED` từ client khi tracking đang bật sẽ trả 400. Có thể chứng minh bằng test tự động nếu không muốn chuẩn bị Postman lúc trình bày.

Demo disabled tùy thời gian: ghi số ban đầu, đặt `TRACKING_ENABLED=false`, restart backend, thực hiện tìm/thêm giỏ rồi Làm mới. Sự kiện mới không tăng; lịch sử cũ vẫn xem được. Nếu restart làm mất giỏ session dev thì tạo giỏ mới; đó là đặc tính session trong RAM.

## 8. Lời thuyết trình mẫu

“Phần của em là theo dõi các hành động có ý nghĩa trong website sách. Mỗi hành động được biểu diễn bằng một event. Frontend biết lúc người dùng mở sách và submit tìm kiếm; backend xác nhận thêm giỏ và tạo đơn thành công.

Mỗi trình duyệt có visitor ID ngẫu nhiên trong cookie. Khi đăng nhập, server bổ sung account ID từ JWT. Vì vậy hệ thống phân biệt được khách và tài khoản mà không cần lưu mật khẩu, token hay session ID vào bảng tracking.

Để tránh đếm trùng, mỗi event có ID duy nhất và database có unique constraint. Riêng đơn hàng, em chỉ ghi sau khi transaction tạo đơn commit và dùng ID đơn để tạo event ID. Tracking dùng transaction riêng nên lỗi analytics không làm thất bại đơn hàng.

Trang Admin tổng hợp theo ngày UTC+7, hiển thị lượt xem, tìm kiếm, thêm giỏ, đơn được ghi nhận, top sách và từ khóa. Số liệu này giúp quan sát nhu cầu; không thay thế hệ thống đối soát doanh thu. Sau đây em thực hiện một vài thao tác và làm mới dashboard để đối chiếu.”

## 9. Câu hỏi thường gặp

**Tại sao không tăng lượt tìm mỗi khi API tìm kiếm được gọi?** Vì refetch, sort và phân trang cũng gọi API nhưng không phải submit mới.

**Một visitor có chắc là một người?** Không. Một người có nhiều thiết bị; nhiều người có thể dùng chung trình duyệt; xóa/chặn cookie làm số đếm thay đổi.

**Tại sao dashboard không tính doanh thu từ ORDER_CREATED?** Đơn mới có thể hủy hoặc chưa giao. Doanh thu phải theo quy tắc nghiệp vụ trên bảng orders.

**Tắt tracking có tránh phải tạo bảng không?** Không. JPA vẫn validate entity lúc startup.

**Tại sao không ghi toàn bộ nội dung chat?** Chỉ cần đếm mức sử dụng, không cần lưu nội dung riêng tư. Hiện chatbot chưa triển khai nên chưa có điểm phát chat.

**Nếu gửi lại request mất mạng?** Frontend bản này không tự retry. Nếu bổ sung retry phải giữ nguyên body/eventId, không tạo UUID mới.

**Khả năng mở rộng?** Bản đồ án ghi DB đồng bộ best effort, quota RAM và tổng hợp bằng SQL. Lượng truy cập lớn có thể cần hàng đợi, quota dùng chung và retention theo batch; không cần thêm các hệ thống đó để demo bản hiện tại.

## 10. Nối chatbot sau này

Sau validation/quota tiếp nhận chat thành công, gọi `tracking.recordServer(CHAT_MESSAGE, context, null, null)` một lần; lấy context từ VisitorIdentity và kiểm tra enabled trước khi cấp cookie. Không truyền nội dung chat.

Trong handler click card của ChatWidget:

```tsx
void trackEvent({
  eventId: crypto.randomUUID(),
  eventType: 'RECOMMENDATION_CLICK',
  bookId: book.id,
  source: 'CHAT',
});
navigate(`/books/${book.id}`, { state: { trackingSource: 'CHAT' } });
```

Mở chi tiết sau đó tạo BOOK_VIEW riêng. Không cộng hai loại thành hai lượt xem. Tool tìm kiếm nội bộ chatbot không phát SEARCH_SUBMITTED.

## 11. Kiểm thử và giới hạn xác minh

Frontend: `cd frontend`, `npm test`, `npm run build`.

Backend: chạy Maven test trong IntelliJ hoặc `cd backend`, `./start.ps1 -Test`. Test tracking dùng H2 in-memory riêng, không dùng database cửa hàng. CommerceApiTest kiểm tra checkout idempotent và rollback cùng tracking. TrackingApiTest kiểm tra cookie, giả account, loại server bị chặn, quyền Admin, UTC+7, aggregate, quota và retention; TrackingServiceTest kiểm tra disabled và lỗi ghi DB không thoát ra ngoài.

Kết quả thực chạy được ghi riêng trong `TRACKING_VERIFICATION.md`. Chạy H2 chưa thay thế kiểm tra DDL/native SQL trên MariaDB thật hoặc thao tác trên trình duyệt của nhóm. Migration phải được áp dụng trước khi chạy môi trường hiện tại.
