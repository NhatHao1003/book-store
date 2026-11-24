# Kế hoạch xây dựng tracking hành vi và dashboard

Ngày lập: 12/11/2026. Đây là kế hoạch kiến thức, luồng hoạt động và các bước triển khai cho đồ án. Đọc cùng [AIChat.md](AIChat.md) khi nối sự kiện chat.

**Cập nhật 23/11/2026:** đã nối `CHAT_MESSAGE` trong ChatService sau quota/khóa hội thoại, trước lời gọi model; đã nối `RECOMMENDATION_CLICK` vào link ảnh/tên sách trong ChatWidget thông qua BookCard. Không tính click thêm giỏ thành click recommendation. Có điểm hành vi có trọng số trên API/dashboard, xem mục 16. Các mô tả “chưa có” và checklist trống trong kế hoạch gốc bên dưới là lịch sử thiết kế, không phải kết luận kiểm thử hiện tại. Kết quả chạy mới được ghi riêng trong [TRACKING_VERIFICATION.md](TRACKING_VERIFICATION.md). Kế hoạch chức năng đánh giá sách ở [BookReviews.md](BookReviews.md).

**Cập nhật 13/11/2026:** đã triển khai tracking xem/tìm/thêm giỏ/tạo đơn, migration V3 và dashboard Admin. Những mô tả “chưa có” bên dưới phản ánh hiện trạng lúc lập kế hoạch. Chat chưa có điểm phát thật; migration trên database nhóm và demo trình duyệt chưa chạy. Xem [hướng dẫn code và demo](USER_TRACKING_GUIDE.md) và [kết quả kiểm chứng](TRACKING_VERIFICATION.md). Giao diện dùng input ngày HTML và SVG thay cho dependency biểu đồ mới.

## 1. Mục tiêu và giới hạn

Ghi nhận các hành động có ý nghĩa: xem sách, submit tìm kiếm, thêm giỏ, tạo đơn, gửi tin nhắn AI và click sách do AI gợi ý. Admin xem số lượt theo ngày, sách được quan tâm và nội dung tìm kiếm phổ biến.

Chọn giải pháp đơn giản: **một bảng MariaDB + một service ghi sự kiện + truy vấn tổng hợp + một trang React**. Không cần AI model, vector, Kafka, Redis, Elasticsearch, data warehouse hoặc thu thập mọi lần di chuột/cuộn trang.

Tracking là số liệu quan sát có thể thiếu do mạng/đóng tab. Không dùng làm nguồn đối soát doanh thu, tồn kho, quyền người dùng hoặc số đơn chính thức. Không tự suy ra người đã chat là người mua hàng do chat.

## 2. Kiến thức cần nắm

| Khái niệm | Ý nghĩa và ví dụ trong project |
|---|---|
| Event | Một lần hành động xảy ra, chẳng hạn BOOK_VIEW |
| Event ID | Mã nhận diện một hành động để chống ghi lặp; retry giữ nguyên ID |
| Visitor | Một trình duyệt được gán UUID qua cookie; không phải một người thật chắc chắn |
| Account | Người đăng nhập; backend lấy principal Long hiện tại |
| Session | HttpSession đang phục vụ giỏ/chat; không dùng raw JSESSIONID làm mã analytics |
| Client event | Frontend mới biết chính xác lúc người dùng bấm nút/link |
| Server event | Backend xác nhận hành động nghiệp vụ thành công |
| Aggregate | COUNT, COUNT DISTINCT, GROUP BY để tạo số liệu thống kê |
| Idempotency | Gửi lại cùng hành động không làm đếm thêm |
| Commit/rollback | Đơn commit mới được tính; rollback không được ghi tạo đơn thành công |
| Best effort | Ghi tracking lỗi không làm mua hàng hoặc chat thất bại |

**Ví dụ:** trang catalog refetch ba lần không phải ba lượt tìm. Người dùng bấm Tìm một lần là một SEARCH_SUBMITTED. Mở một cuốn sách là BOOK_VIEW; tải lại dữ liệu chi tiết trong cùng lượt xem không tự tăng thêm view.

## 3. Hiện trạng cần dùng đúng

- Chưa có code tracking mới hoặc dashboard Admin đang hoạt động. Không xem các bảng search_events trong lịch sử là bảng hiện dùng.
- SecurityConfig đã có `/api/admin/** → ADMIN`, nhưng các URL tracking mới phải khai báo public tường minh.
- WriteRequestFilter yêu cầu custom header cho POST; axiosClient đã gửi header và cookie.
- Principal của JWT hiện là Long account ID, không phải UserDetails object. Không lấy accountId từ JSON client.
- `OrderService.place()` có transaction và trả `Placement(order, created)`. Trong OrderController, khi service đã trả về thì transaction đã commit; created=false là nhánh idempotent, không tạo lại đơn.
- CartController đang `synchronized(HttpSession)`. Ghi analytics nên đặt sau khi thay đổi giỏ thành công và ra ngoài lock nếu phải chờ DB.
- Frontend có search keyword/semantic, q và bộ lọc trên URL, Header là nơi submit tìm kiếm. Tool chat nội bộ không phải một lần người dùng submit tìm trên website.
- Chưa có route guard Admin/dashboard hoàn chỉnh trong App. `recharts` chưa được khai báo trong package.json; không viết kế hoạch như thể thư viện đã cài.

## 4. Kiến trúc và cấu trúc file

```mermaid
flowchart TD
    Browser[Header / BookDetail / ChatWidget] --> EventAPI[TrackingController]
    EventAPI --> Service[TrackingService]
    Cart[CartController sau thành công] --> Service
    Order[OrderController sau service commit] --> Service
    Chat[ChatService tiếp nhận tin hợp lệ] --> Service
    Service --> Repo[ActivityEventRepository]
    Repo --> DB[(MariaDB activity_events)]
    Admin[AnalyticsPage] --> AnalyticsAPI[AnalyticsController]
    AnalyticsAPI --> Analytics[AnalyticsService]
    Analytics --> Repo
```

```text
backend/src/main/java/com/bookstore/tracking/
├── ActivityEvent.java            # Entity bảng sự kiện
├── ActivityEventType.java        # Enum STRING
├── ActivityEventRepository.java  # Lưu và aggregate/projection
├── TrackingDtos.java             # Request và context nội bộ
├── TrackingController.java       # Visitor cookie + client events
├── TrackingService.java          # Validate, ghi an toàn, quota, cleanup
├── AnalyticsDtos.java            # Response dashboard
├── AnalyticsController.java      # API Admin
└── AnalyticsService.java         # Khoảng ngày, aggregate, điền ngày trống

backend/src/main/resources/db/migration/
└── V3__activity_events.sql        # Nếu V3 chưa được dùng khi triển khai

frontend/src/features/tracking/
├── trackingTypes.ts
├── trackingApi.ts
├── trackEvent.ts
├── analyticsApi.ts
├── AnalyticsPage.tsx
└── AdminRoute.tsx                # Chỉ thêm nếu chưa có guard dùng chung
```

Các record projection nhỏ có thể lồng trong Repository/AnalyticsDtos, chưa cần tạo một file cho mỗi kết quả SQL. Nếu phần đọc/cấp visitor cookie lặp ở nhiều controller, tách thêm một `VisitorIdentity` helper trong package tracking; không dựng framework event riêng.

## 5. Danh sách sự kiện và định nghĩa số đếm

| Event | Bên tạo | Ghi khi nào | Trường liên quan |
|---|---|---|---|
| BOOK_VIEW | Frontend | Chi tiết sách tải thành công trong một lượt điều hướng | bookId, source |
| SEARCH_SUBMITTED | Frontend | Bấm Tìm/Enter với q không rỗng | query, searchMode |
| RECOMMENDATION_CLICK | Frontend | Click card được trả từ chatbot | bookId, source=CHAT |
| CART_ADD | Backend | Thêm số lượng sách vào giỏ thành công | bookId |
| ORDER_CREATED | Backend | Tạo mới đơn đã commit, created=true | orderId |
| CHAT_MESSAGE | Backend | Tin hợp lệ đã qua quota, được nhận để xử lý | Không lưu nội dung tin |

- CHAT_MESSAGE đếm lượt sử dụng được tiếp nhận, không khẳng định model đã trả lời thành công. Lỗi validation/quota không ghi sự kiện này.
- CART_ADD đếm số thao tác thêm, không phải tổng số cuốn. PUT sửa số lượng, GET giỏ, retry đọc dữ liệu không tự ghi CART_ADD.
- SEARCH_SUBMITTED gồm cả submit lại cùng q. Thay bộ lọc, đổi sort, phân trang hoặc bật/tắt Switch chưa submit không tăng lượt tìm.
- RECOMMENDATION_CLICK chỉ ghi từ nơi click trong chat. Mở trang chi tiết sau đó vẫn có BOOK_VIEW; đây là hai hành động khác nhau, không cộng lẫn để gọi là hai lần xem.
- `source` dùng CATALOG/SEARCH/CHAT. BOOK_VIEW mặc định CATALOG khi truy cập trực tiếp; có thể nhận nguồn điều hướng từ Link state. Không tạo đường dẫn hoặc account ID tùy ý từ model.

## 6. Bảng dữ liệu

### 6.1. Schema đề xuất

```sql
CREATE TABLE IF NOT EXISTS activity_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    visitor_id CHAR(36) NOT NULL,
    account_id BIGINT NULL,
    book_id INT NULL,
    order_id BIGINT NULL,
    search_query VARCHAR(500) NULL,
    search_mode VARCHAR(10) NULL,
    source VARCHAR(20) NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_activity_event_id UNIQUE (event_id),
    INDEX idx_activity_created_at (created_at),
    INDEX idx_activity_type_date (event_type, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

Tên/kiểu ID khớp entity hiện có: Book INT, Account/Order BIGINT. Cột lưu câu tìm kiếm là `search_query`, map bằng `@Column(name="search_query")`; field trong request vẫn gọi là `query`.

Chỉ lưu ID tham chiếu đơn giản, không cascade hoặc thêm FK khiến xóa sách/tài khoản bị chặn bởi analytics. Dữ liệu cũ có thể giữ ID của sách đã ẩn/xóa; dashboard dùng LEFT JOIN và nhãn thay thế.

Entity dùng `Instant createdAt`, server đặt Instant.now(); Hibernate đã có jdbc time zone UTC. Không dựa vào CURRENT_TIMESTAMP của DB có timezone chưa rõ. Enum event_type lưu STRING, không lưu ordinal.

### 6.2. Lưu ý schema khi tắt tính năng

Backend hiện `ddl-auto=validate`. Khi thêm ActivityEvent vào JPA, **phải tạo bảng trước khi chạy backend mới, kể cả tracking.enabled=false**, vì Hibernate vẫn validate entity. Cờ tắt chỉ ngừng ghi và job dọn, không làm bảng trở thành tùy chọn. Không hứa thiếu bảng vẫn startup bằng cách chỉ thêm một boolean.

V3 là migration bổ sung, không dùng database.sql reset. Project chưa tự chạy Flyway; thực hiện DDL chủ động trên database đã chọn sau backup. Kiểm tra version migration cao nhất trước khi đặt tên V3. CREATE IF NOT EXISTS không sửa một bảng đã tồn tại sai cột; đối chiếu schema nếu gặp trường hợp đó.

## 7. Visitor cookie và quyền sở hữu dữ liệu

Server cấp UUID ngẫu nhiên vào cookie `visitor_id`:

```text
HttpOnly=true
SameSite=Lax
Path=/
Secure=true khi HTTPS; false khi dev HTTP
Max-Age=30 ngày
```

Frontend không cần đọc cookie, chỉ gửi withCredentials. Cookie không cấp quyền đăng nhập; principal JWT vẫn quyết định accountId/role. Không dùng email, IP hoặc raw JSESSIONID làm visitor ID.

API `POST /api/tracking/visitor` trả 204 và Set-Cookie nếu chưa có cookie UUID hợp lệ. Không tạo/invalidate HttpSession để làm việc này, tránh ảnh hưởng giỏ. Frontend khởi tạo visitor qua một Promise dùng chung trong module trước các request tracking đầu tiên; StrictMode hoặc nhiều component không phát nhiều request khởi tạo song song.

Nếu thao tác giỏ/đơn đến trước bước khởi tạo, helper server cũng có thể cấp visitor cookie. Không bắt khách chờ analytics mới được mua hàng. Trường hợp cookie bị chặn hoặc các request đầu chạy đồng thời có thể đếm thành nhiều visitor; đây là giới hạn số liệu, không phải lỗi quyền tài khoản.

Sau login giữ visitor cookie, sự kiện mới có accountId lấy từ principal. Logout không đổi visitor cookie; sự kiện mới không có JWT thì accountId=null. Không sửa ngược các sự kiện Guest cũ thành tài khoản vừa đăng nhập. Trình duyệt dùng chung và nhiều thiết bị khiến visitor không bằng số người thật.

## 8. API nhận sự kiện

```http
POST /api/tracking/events
Content-Type: application/json
X-Requested-With: XMLHttpRequest

{
  "eventId": "UUID-cua-luot-hanh-dong",
  "eventType": "SEARCH_SUBMITTED",
  "query": "sách quản lý tiền",
  "searchMode": "semantic",
  "source": "SEARCH"
}
```

Trả 204 khi đã ghi hoặc eventId đã tồn tại. Gửi JSON không hợp lệ trả 400, vượt hạn mức trả 429. Khi tracking tắt, nhận endpoint và trả 204 nhưng không ghi/không cấp cookie mới.

Endpoint public chỉ chấp nhận BOOK_VIEW, SEARCH_SUBMITTED, RECOMMENDATION_CLICK. Từ chối CART_ADD, ORDER_CREATED, CHAT_MESSAGE do client gửi. Không bind accountId/visitorId/orderId/createdAt từ request; các trường này chỉ do backend xác định.

Validation theo từng loại:

- eventId UUID của client, độ dài hợp lệ; eventType/source/searchMode từ whitelist.
- BOOK_VIEW/RECOMMENDATION_CLICK cần bookId dương, sách tồn tại và đang khả dụng tại lúc kiểm tra; query/searchMode không được dùng ở loại này. Click recommendation buộc source=CHAT.
- SEARCH_SUBMITTED cần query sau trim dài 1–500, searchMode keyword hoặc semantic; bookId không dùng. Không nhận timestamp từ client.
- Rate limit khoảng 120 event/phút/visitor và giới hạn bổ sung theo IP trong RAM; dọn map. Không tin visitor cookie là danh tính xác thực để chống mọi hình thức spam.

Chưa retry tự động ở frontend bản đầu. Nếu sau này thêm retry một lỗi mạng, phải dùng lại cùng eventId/body; không tạo UUID mới trong mỗi lần thử.

## 9. Ghi an toàn và transaction

### 9.1. Một phương thức ghi dùng chung

TrackingService nhận dữ liệu nội bộ đã phân biệt nguồn client/server, tạo ActivityEvent, đặt identity/time rồi lưu. Dùng TransactionTemplate với propagation REQUIRES_NEW, đặt try/catch **bên ngoài execute** để lỗi unique/DB đã rollback trước khi bị bắt.

```text
safeRecord(event):
  nếu tracking tắt → return
  try:
    trong transaction riêng → saveAndFlush(event)
  catch unique eventId:
    bỏ qua, đây là gửi lặp
  catch lỗi ghi DB khác:
    log mã lỗi ngắn, không ném ngược vào mua hàng/chat
```

Không chỉ kiểm tra exists(eventId) rồi save, vì hai request có thể cùng thấy chưa có. Unique constraint mới là lớp bảo vệ cuối cùng. Không dùng một phương thức @Transactional rồi tự gọi nó từ cùng service và cho rằng REQUIRES_NEW đã có hiệu lực; TransactionTemplate tránh bẫy self-invocation này.

Validation request public nằm ngoài safeRecord; dữ liệu sai vẫn trả 400. Lỗi database khi ghi hành vi là best effort, có thể trả 204 và log ngắn để nghiệp vụ không bị ảnh hưởng. Không dùng safeRecord để che lỗi business của giỏ/đơn.

### 9.2. Điểm gắn CART_ADD

Trong CartController.add(): lấy identity, gọi cart.change thành công trong lock hiện có, giữ response; ra khỏi lock rồi gọi tracking.safeRecord với bookId và UUID mới cho thao tác server. Cart.change lỗi thì không ghi. Không gắn vào GET cart hoặc mutation cập nhật số lượng chung.

### 9.3. Điểm gắn ORDER_CREATED — tận dụng code hiện tại

OrderController đang gọi bean OrderService.place() và nhận Placement sau commit. Thiết kế đơn giản nhất:

```text
Trong synchronized(session):
  result = orders.place(...)
  nếu result.created() → xóa giỏ như hiện có
Ra khỏi synchronized:
  nếu result.created():
    safeRecord(eventId = "ORDER_CREATED:" + order.id, orderId, accountId, visitorId)
Trả receipt như hiện tại
```

Không thêm controller → repository. Controller chỉ gọi TrackingService; service nghiệp vụ vẫn chịu trách nhiệm transaction đặt đơn. `created=false` khi retry idempotent thì không ghi mới; event ID xác định thêm một lớp chống lặp. Rollback làm service ném lỗi nên không đi tới bước tracking.

Lựa chọn này tránh thêm event bus/listener cho một nơi gọi duy nhất. Nếu về sau có nhiều nơi tạo đơn, có thể chuyển sang TransactionalEventListener AFTER_COMMIT; không làm cả hai cùng lúc. Spring ghi rõ callback afterCommit còn có thể nhìn thấy tài nguyên transaction cũ, nên thao tác ghi mới cần transaction riêng: xem [TransactionSynchronization 6.2](https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/transaction/support/TransactionSynchronization.html).

### 9.4. Điểm gắn chat

Nếu [AIChat.md](AIChat.md) đã triển khai, ChatService ghi CHAT_MESSAGE sau validation/quota/lock khi tiếp nhận, trước lời gọi model. Không lưu message text. RECOMMENDATION_CLICK từ frontend chỉ khi click card của response chat. Tracking có thể làm trước chat; lúc đó chưa gắn điểm này, không tạo mock event chat trong ứng dụng thật.

## 10. Frontend ghi đúng một hành động

### 10.1. trackEvent.ts

Một hàm dùng chung, nhận eventId và dữ liệu; đảm bảo visitor init theo Promise dùng chung, gọi trackingApi, tự bắt lỗi. Không bật toast khi tracking lỗi, không invalidate query catalog/cart và không chờ ghi xong mới điều hướng.

Không đặt tracking trong axios interceptor vì không phải mỗi HTTP request là hành động của người dùng. Không đặt vào queryFn vì refetch sẽ làm tăng số đếm sai.

### 10.2. BOOK_VIEW trong BookDetailPage

Gửi khi query chi tiết thành công. Dùng useRef giữ cặp `{locationKey/bookId, eventId}` cho lượt điều hướng hiện tại:

1. Nếu chưa có dữ liệu chi tiết thì chưa ghi.
2. Nếu location.key/bookId đổi thì tạo UUID mới trong ref.
3. Effect gửi với eventId trong ref. StrictMode chạy lại effect dùng cùng ID, unique DB loại trùng.
4. Refetch cùng ID/location không tạo UUID mới. Điều hướng sang trang khác rồi trở lại là lượt xem mới; không dùng localStorage để chặn vĩnh viễn một sách.

Viết RTL test dưới StrictMode cho hành vi này; không chỉ test hàm random UUID.

### 10.3. SEARCH_SUBMITTED trong Header

Trong handler submit hiện có, sau kiểm tra q hợp lệ và trước/đồng thời navigate, tạo eventId một lần, gửi q đã trim và mode. Tìm rỗng để duyệt catalog không ghi event. Nút lọc Drawer/sort/page không gọi hàm này. Bấm lại cùng q ghi một event mới đúng định nghĩa.

### 10.4. Click sách chatbot

ChatWidget biết card thuộc response chat nên gắn handler gửi RECOMMENDATION_CLICK rồi mở trang sách. Không gắn toàn bộ BookCard trên catalog thành click AI. Dùng request/response messageId làm thông tin UI nếu cần, chưa thêm cơ chế đo doanh thu attribution.

## 11. Dashboard Admin

### 11.1. API và khoảng ngày

```http
GET /api/admin/analytics?from=2026-11-01&to=2026-11-12
```

Chỉ ADMIN. from/to kiểu LocalDate, mặc định 7 ngày gần nhất, tối đa 90 ngày mỗi lần, from <= to. Ngày giao diện theo Asia/Bangkok (UTC+7), gồm cả ngày to; backend đổi thành Instant `[đầu from, đầu ngày sau to)` để query UTC.

Ví dụ from=to=12/11/2026 là khoảng UTC từ 11/11 17:00 đến trước 12/11 17:00. Không dùng `23:59:59` làm mốc cuối vì có phần microsecond.

```json
{
  "summary": {
    "activeVisitors": 0,
    "bookViews": 0,
    "searches": 0,
    "cartAdds": 0,
    "ordersCreated": 0,
    "chatMessages": 0,
    "recommendationClicks": 0
  },
  "daily": [],
  "topBooks": [],
  "topQueries": []
}
```

### 11.2. Quy tắc tính số liệu

| Chỉ số | Cách tính/nhãn UI |
|---|---|
| activeVisitors | COUNT DISTINCT visitor_id có event trong khoảng ngày; “Khách có hoạt động” |
| bookViews | COUNT BOOK_VIEW |
| searches | COUNT SEARCH_SUBMITTED; có thể phân nhóm keyword/semantic |
| cartAdds | COUNT CART_ADD, không phải số cuốn |
| ordersCreated | COUNT ORDER_CREATED; “Đơn được ghi nhận”, không thay số đơn chính thức |
| chatMessages | COUNT CHAT_MESSAGE theo định nghĩa tiếp nhận |
| recommendationClicks | COUNT RECOMMENDATION_CLICK |
| daily | Ngày địa phương, tổng view/search/chat; backend điền 0 cho ngày thiếu |
| topBooks | Top 10 sách theo BOOK_VIEW, LEFT JOIN tên hiện tại |
| topQueries | Top 10 câu tìm theo mode/query trim, cùng quy tắc collation |

Repository query tổng hợp bằng SQL/projection. Ví dụ dùng tên cột đã chốt `search_query`:

```sql
SELECT event_type, COUNT(*) AS total
FROM activity_events
WHERE created_at >= :startUtc AND created_at < :endUtc
GROUP BY event_type;
```

Theo ngày, có thể dùng DATE(DATE_ADD(created_at, INTERVAL 7 HOUR)) vì đồ án dùng cố định UTC+7 không có DST; giữ WHERE trên created_at gốc để dùng index. Không áp dụng DATE vào WHERE rồi bỏ lợi ích index. Với dashboard timezone khác sau này phải đổi quy tắc, không mặc định cộng 7 cho mọi nước.

AnalyticsService chỉ kiểm tra ngày, gọi 4–5 aggregate query và ghép DTO; không tải toàn bộ event để đếm bằng Java. COALESCE SUM về 0 khi bảng rỗng, sort top có khóa phụ ổn định, không query thêm tên từng sách gây N+1. Không dùng AI để tính số liệu.

### 11.3. Giao diện

1. Route `/admin/analytics`, guard ADMIN phía React và server; khi đang bootstrap auth thì chưa redirect vội.
2. DatePicker.RangePicker, mặc định 7 ngày, nút áp dụng/làm mới; query key gồm from/to.
3. Các thẻ số liệu trên cùng, một biểu đồ view/search/chat theo ngày, hai bảng top sách/top từ khóa bên dưới.
4. Loading/empty/error rõ ràng; dữ liệu rỗng hiển thị 0, không sinh số mẫu. Không cần WebSocket, polling liên tục hoặc xuất Excel.
5. Cài Recharts và khai báo dayjs trực tiếp nếu dùng theo DatePicker; kiểm tra version tương thích React 19 khi cài. Không giả định dependency đã có chỉ vì đặc tả đề cập.

Giữ báo cáo doanh thu ngoài phạm vi dashboard hành vi bản đầu. Nếu sau này ghép doanh thu, nguồn là orders DELIVERED theo commerce rule, không phải event ORDER_CREATED.

## 12. Cấu hình và dữ liệu lưu

```properties
app.tracking.enabled=false
app.tracking.retention-days=90
app.tracking.rate-limit-per-minute=120
```

Cờ tắt dừng ghi và job dọn; dashboard vẫn có thể đọc lịch sử đã lưu nếu bảng tồn tại. Tracking không cần API key. Job mỗi ngày dọn event cũ hơn 90 ngày, giới hạn theo thời gian server, không xóa trong request người dùng và không động tới bảng sách/đơn/vector.

Không lưu JWT, raw session ID, mật khẩu, địa chỉ giao hàng, toàn bộ transcript chat hoặc cookie khác. Không gửi bảng tracking cho Google. Query tìm kiếm có thể chứa nội dung người dùng tự nhập nên giới hạn độ dài, retention và quyền Admin; render text an toàn.

## 13. Các bước thực hiện theo thứ tự

### Bước 1 — Chốt hợp đồng sự kiện

1. Tạo bảng định nghĩa sáu event như mục 5, đánh dấu rõ client/server.
2. Chốt eventId/source/searchMode và định nghĩa một lượt xem/tìm.
3. Chọn timezone UTC+7, retention 90 ngày và quyền Admin.

**Đạt khi:** mỗi event có điểm phát duy nhất; biết sự kiện nào không được client gửi.

### Bước 2 — Tạo migration và Entity

1. Kiểm tra migration hiện có rồi viết V3__activity_events.sql với cột **search_query**, unique/index và ID đúng kiểu.
2. Chạy DDL trước trên DB test riêng, không chạy database.sql reset.
3. Tạo ActivityEvent/enum/repository; map Instant/STRING, không thêm quan hệ cascade business.
4. Test persistence và unique bằng DB test. Kiểm tra ddl-auto=validate với schema mới.

**Đạt khi:** lưu/đọc event đúng, trùng ID bị DB ngăn; backend mới có schema cần thiết trước startup.

### Bước 3 — Viết TrackingService độc lập UI

1. Tạo TrackingDtos với client request và context do server tạo.
2. Implement validate theo loại event và safeRecord dùng transaction riêng.
3. Test event trùng, DB lỗi, disabled và các dữ liệu không được tin từ client.
4. Thêm quota RAM, dọn bucket hết hạn và retention job có cờ bật/tắt.

**Đạt khi:** lỗi ghi không lan sang nghiệp vụ; unique không chỉ được bảo vệ bằng exists check.

### Bước 4 — Visitor và public API

1. Tạo endpoint POST visitor và events; cấp/kiểm tra cookie UUID.
2. Khai báo đúng hai endpoint public trong SecurityConfig, giữ WriteRequestFilter.
3. Lấy accountId từ Authentication principal hiện tại, anonymous thì null.
4. MockMvc: thiếu custom header bị 403, client giả ORDER_CREATED bị 400, accountId client không có tác dụng.
5. Test cookie đi qua request tiếp theo bằng cookie jar, không thay JSESSIONID/cart.

**Đạt khi:** Guest được ghi hoạt động nhưng không giả được event server hoặc quyền tài khoản.

### Bước 5 — Gắn backend cart/order

1. Gắn CART_ADD sau CartController.add thành công, tách khỏi lock trước ghi DB nếu có thể.
2. Gắn ORDER_CREATED sau OrderService.place trả về và chỉ khi created=true.
3. Event ID đơn xác định theo orderId; account/visitor context do server cấp.
4. Hồi quy checkout thành công, retry Idempotency-Key, rollback thiếu kho và tracking DB lỗi.

**Đạt khi:** một đơn commit ghi tối đa một event; rollback không ghi; lỗi tracking không hủy đơn/giỏ.

### Bước 6 — Gắn frontend view/search

1. trackingApi.ts dùng axiosClient chung; trackEvent.ts quản lý init Promise và bắt lỗi.
2. BookDetailPage dùng useRef cho eventId theo lượt điều hướng; effect chỉ gửi sau tải thành công.
3. Header submit gửi q/mode; không đặt trong useSearch/queryFn hoặc interceptor.
4. RTL dưới StrictMode: view không nhân đôi, refetch không thêm view, submit lại cùng q có event mới, filter/sort/page không sinh search event.

**Đạt khi:** số event khớp hành động thật, UI vẫn hoạt động khi tracking endpoint tắt/lỗi.

### Bước 7 — Gắn chat (đã nối code ngày 23/11/2026)

1. ChatService tiếp nhận hợp lệ ghi CHAT_MESSAGE, không lưu message text.
2. ChatWidget click card gửi RECOMMENDATION_CLICK/source CHAT trước điều hướng, không chờ response.
3. Kiểm tra tool search nội bộ không làm tăng SEARCH_SUBMITTED.

**Đạt khi:** chat độc lập lỗi tracking và không đếm nhầm request tool thành hành động website.

### Bước 8 — Viết Analytics API với fixture tính tay

1. Seed riêng DB test: visitor A xem 2 sách, tìm 1 lần; visitor B xem 1 sách, thêm giỏ 1 lần; thêm một event ở ngoài khoảng ngày.
2. Kỳ vọng trong khoảng: activeVisitors=2, bookViews=3, searches=1, cartAdds=1; event ngoài khoảng không được tính.
3. Bổ sung ORDER_CREATED trùng eventId, chat/click và mốc qua nửa đêm UTC+7.
4. Viết aggregate query/projection, AnalyticsService điền 0 cho ngày thiếu, response DTO.
5. Test Guest 401, Customer 403, Admin 200; from > to hoặc quá 90 ngày trả 400.

**Đạt khi:** số liệu khớp fixture và timezone, không tải mọi event về RAM.

### Bước 9 — Xây trang dashboard

1. Cài dependency biểu đồ cần thiết sau khi kiểm tra package.json.
2. Viết analyticsApi.ts/types, guard và route trong App.
3. Dùng TanStack Query với from/to, thẻ số liệu, biểu đồ và bảng.
4. Test trạng thái rỗng/lỗi/loading, đổi ngày, refresh và role.

**Đạt khi:** Admin thấy số liệu từ API thật; Customer không xem được dù nhập URL trực tiếp.

### Bước 10 — Demo và ghi bàn giao

1. Trên DB dev đã được chuẩn bị, thao tác xem sách → tìm → thêm giỏ → đặt đơn theo tài khoản demo riêng.
2. Đối chiếu event và dashboard trong cùng khoảng ngày. Không dùng tài khoản/đơn thật để thử phá rollback.
3. Tắt tracking, thử lại luồng mua hàng; dữ liệu nghiệp vụ vẫn đúng, không tăng event mới.
4. Test/đối chiếu retention chỉ trên DB test, không chỉnh đồng hồ hoặc xóa dữ liệu cửa hàng để chứng minh job.
5. Cập nhật README/setup DDL, ASSUMPTIONS và checkpoint, ghi rõ kết quả test/backend/frontend/browser chưa chạy.

## 14. Checklist nghiệm thu

- [ ] Schema mới chạy bổ sung, không reset dữ liệu nghiệp vụ.
- [ ] Visitor/account/session được phân biệt và không lưu secret.
- [ ] Client chỉ gửi ba loại event được phép; server xác nhận cart/order/chat.
- [ ] Event ID + unique xử lý StrictMode/retry/checkout idempotency.
- [ ] Đơn rollback không có event tạo đơn; tracking lỗi không làm mua hàng lỗi.
- [ ] Refetch/filter/sort/page không làm tăng lượt tìm.
- [ ] Dashboard đúng fixture, khoảng ngày UTC+7 và quyền ADMIN.
- [ ] Không lấy event làm nguồn tiền/tồn kho hoặc kết luận AI tạo doanh thu.
- [ ] Cleanup/quota/disabled có test; startup schema validate được mô tả đúng.
- [ ] Có demo end-to-end và tài liệu phản ánh phần chưa kiểm chứng.

## 15. Thứ tự làm cùng AI Chat

Có thể hoàn thành chat trước, rồi tracking cơ bản, sau đó nối hai sự kiện chat và làm dashboard. Nếu làm tracking trước, triển khai view/search/cart/order và dashboard trước, chỉ gắn chat sau khi chat tồn tại. Không tạo dependency bắt buộc tracking → ChatService hoặc ChatService → dashboard; hai phần giao tiếp qua phương thức ghi sự kiện nhỏ khi đã sẵn sàng.

Thiết kế transaction trong tài liệu tận dụng luồng controller/service thực tế hiện tại. Nếu sau này vị trí transaction đổi, phải kiểm tra lại thời điểm commit trước khi giữ nguyên điểm phát ORDER_CREATED.

## 16. Trọng số hành động và tích hợp chatbot hiện tại

### 16.1. Chính sách trọng số v1

| Hành động | Trọng số | Ý nghĩa kinh doanh |
|---|---:|---|
| BOOK_VIEW | 1 | Tín hiệu quan tâm ban đầu, chưa thể hiện ý định mua rõ |
| CHAT_MESSAGE | 1 | Lượt sử dụng tư vấn, có thể chỉ hỏi chung hoặc provider lỗi |
| SEARCH_SUBMITTED | 2 | Người dùng chủ động nêu nhu cầu tìm sách |
| RECOMMENDATION_CLICK | 3 | Người dùng quan tâm cụ thể tới cuốn sách AI đề xuất |
| CART_ADD | 5 | Ý định mua rõ hơn lượt xem/tìm; vẫn có thể bỏ giỏ |
| ORDER_CREATED | 10 | Tạo đơn thành công sau commit, gần mục tiêu bán hàng nhất trong sáu event |

Đây là giả định khởi đầu cho đồ án, chưa phải hệ số đã tối ưu từ doanh số thực tế. Hành động ít quan trọng có mức nền 1; mức quan trọng cao hơn được gán >1. ORDER_CREATED có điểm cao nhất nhưng chưa đồng nghĩa giao hàng/thanh toán thành công.

`điểm từng hành động = số lượt trong khoảng ngày × trọng số`

`tổng điểm hành vi = tổng điểm của cả sáu hành động`

Ví dụ mỗi hành động có 1 lượt: `1 + 1 + 2 + 3 + 5 + 10 = 22`. Nếu có thêm một đơn, tổng là 32. Vẫn trả các số đếm gốc trong summary, không nhân trọng số vào bookViews/chatMessages/ordersCreated.

Trọng số đặt duy nhất ở `ActivityEventType.weight()`. AnalyticsService tính từ query GROUP BY đã có, không tải từng event và không nhận trọng số client gửi. API `/api/admin/analytics` thêm:

```json
{
  "engagement": {
    "policyVersion": "v1",
    "totalScore": 32,
    "actions": [
      { "eventType": "ORDER_CREATED", "weight": 10, "count": 2, "score": 20 }
    ]
  }
}
```

Ví dụ rút gọn actions; response thật luôn gồm đủ sáu loại, kể cả số lượt 0. Dashboard hiển thị tổng và bảng trọng số/số lượt/điểm.

Không cần thêm cột hoặc migration vì điểm được tính lúc đọc. Sự kiện lịch sử trong khoảng ngày cũng dùng chính sách hiện tại. Nếu đổi trọng số, đổi cả policyVersion để người đọc biết điểm lịch sử được tính lại. Chỉ so sánh điểm giữa các kỳ với cùng chính sách và chú ý độ dài kỳ, lưu lượng truy cập và khả năng spam event public. Điểm không phải doanh thu, tỷ lệ chuyển đổi, bằng chứng AI tạo ra đơn hoặc đầu vào rating sách.

### 16.2. Điểm phát hai sự kiện chat

- `ChatController` chuyển HttpServletResponse xuống ChatService để VisitorIdentity tái sử dụng/cấp cookie. Identity lấy từ cookie và principal server, không từ message/model.
- `ChatService`: chat bật và có client → quota → xác định hội thoại → lấy lock → ghi CHAT_MESSAGE trước gọi model. Validation body ở controller. Tin sai, chat tắt, quota hoặc CHAT_BUSY không phát event. Model lỗi vẫn có một event tiếp nhận; không ghi thêm cho câu trả lời/tool call. Mỗi lần người dùng gửi lại được tính là lần tiếp nhận mới; chưa có idempotency cho API chat.
- CHAT_MESSAGE có source=CHAT, bookId/orderId/query rỗng; không lưu nội dung chat, transcript hoặc conversation ID vào analytics. Tracking tắt không cấp visitor cookie qua nhánh này; lỗi identity/tracking không chặn chat.
- `ChatWidget` truyền `recommendation` cho BookCard chỉ trong danh sách sách trả từ chatbot. Hai Link ảnh/tên phát event có UUID mới cho mỗi lần mở; click chuột giữa cũng được tính, chuột phải không tính. Link mang trackingSource=CHAT cho BOOK_VIEW sau điều hướng cùng tab.
- Nút thêm giỏ vẫn chỉ tạo CART_ADD từ backend; card catalog không phát RECOMMENDATION_CLICK. Gọi trackEvent không await trước điều hướng, lỗi ghi không hiện toast và không chặn mở sách.
- API public vẫn chỉ nhận ba loại client event, yêu cầu recommendation source=CHAT, kiểm tra sách ACTIVE và deduplicate eventId. Event public có thể bị giả bằng HTTP thủ công; dữ liệu này là quan sát, không phải bằng chứng mua hàng.

### 16.3. Chạy và demo

1. Bảng activity_events/V3 phải tồn tại trước startup. Đợt bổ sung này không đổi schema. Bật tracking bằng `TRACKING_ENABLED=true`; chat cần cấu hình riêng theo AIChat.md.
2. Gửi một tin hợp lệ → chatMessages tăng 1. Nếu model trả 503 sau khi đã tiếp nhận, số này vẫn tăng đúng định nghĩa.
3. Bấm ảnh/tên sách AI gợi ý → recommendationClicks tăng 1; trang chi tiết tải thành công → bookViews tăng 1 với source CHAT trong điều hướng cùng tab.
4. Thêm giỏ từ card → cartAdds tăng 1, recommendationClicks giữ nguyên. Card ngoài chat không tăng recommendationClicks.
5. Admin chọn đúng ngày UTC+7, đối chiếu bảng điểm theo công thức. Với một chat + một click + một view: điểm tăng `1 + 3 + 1 = 5`.
6. Tracking tắt hoặc endpoint ghi lỗi vẫn dùng được chat/mở sách. Đối chiếu kết quả kiểm thử tự động và phần demo MariaDB chưa chạy trong TRACKING_VERIFICATION.md.

### 16.4. Ứng dụng điểm vào sách nổi bật

Trang chủ mặc định `sort=featured` (Nổi bật trong 30 ngày), thay cho cách xếp ID giảm dần trước đây. Backend xếp hạng toàn bộ sách ACTIVE còn hàng sau khi áp dụng bộ lọc/từ khóa, rồi mới phân trang.

Điểm một sách = `1 × khách xem khác nhau + 3 × khách bấm gợi ý khác nhau + 5 × khách thêm giỏ khác nhau + 10 × đơn có chứa sách`. Cửa sổ là 30 ngày trượt đến thời điểm truy vấn. Mỗi visitor chỉ đóng góp một lần cho mỗi loại tương tác trên sách trong cửa sổ này, nhằm hạn chế thao tác lặp. Khách dùng trình duyệt/cookie khác vẫn có thể được tính khác nhau; đây không phải chống gian lận tuyệt đối.

ORDER_CREATED không có book_id nên được nối qua order_items và chỉ tính một lần trên mỗi đơn/sách, không nhân số lượng. Chỉ tính đơn PENDING/CONFIRMED/SHIPPING/DELIVERED có sự kiện ORDER_CREATED trong kỳ; đơn hủy hoặc trạng thái ngoài danh sách không tính. Đơn mẫu không phát tracking nên không tăng hạng. SEARCH_SUBMITTED và CHAT_MESSAGE không xác định sách cụ thể nên không cộng cho sách nào. Trọng số tái sử dụng ActivityEventType, không tạo cột điểm mới.

Đây là điểm xếp hạng sách, khác tổng điểm dashboard vốn đếm toàn bộ lượt của cả sáu hành động. Điểm bằng nhau (kể cả chưa có dữ liệu) ưu tiên ID mới hơn để danh sách ổn định. Không đổi sao đánh giá hoặc cờ bestseller. Tracking tắt thì các sự kiện cũ trong 30 ngày vẫn được dùng, không có sự kiện mới. Semantic vẫn xếp theo độ phù hợp và các lựa chọn giá/mới nhất giữ nguyên.

Kiểm tra tự động: `FeaturedBooksTest` kiểm tra trọng số, lặp visitor, nối đơn với sách, loại đơn hủy/sự kiện cũ/sách không khả dụng, bộ lọc và phân trang. Khởi động lại backend và tải lại frontend để dùng mã mới; không cần migration database.
