# Khung “Dành cho bạn” — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Không thực thi các task hoặc coi test đã PASS chỉ vì đã có kế hoạch.

**Goal:** Thêm khung “Dành cho bạn” gồm tối đa 5 sách được chấm điểm từ sở thích và hành vi, nằm dưới toàn bộ danh mục và độc lập với tìm kiếm.

**Architecture:** Một API riêng đọc catalog và tối đa 100 tín hiệu sách theo tài khoản trong 30 ngày, chấm điểm trong Java và trả BookResponse kèm lý do. Frontend lưu thể loại yêu thích theo danh tính trên trình duyệt, gọi API bằng query riêng rồi dùng lại BookCard. Khách chưa đăng nhập dùng sở thích tự chọn và sách khám phá, không đọc lịch sử visitor.

**Tech Stack:** Java 21, Spring Boot 3.5.13, Spring Data JPA, MariaDB hiện có; React 19, TypeScript, TanStack Query 5, Axios, Vitest/Testing Library hiện có. Không thêm dependency.

**Spec:** [Thiết kế đã được chốt](../specs/2026-11-23-for-you-recommendations-design.md). Đọc cả thiết kế và kế hoạch trước khi thực hiện.

## Global Constraints

- Thêm khung có tiêu đề chính xác **“Dành cho bạn”**, tối đa **5 sách**.
- Đặt khung ngay sau toàn bộ vùng danh mục/tất cả sách, bao gồm phân trang, và trước reading-banner hiện tại.
- Khung không nhận và không bị giới hạn bởi từ khóa, thể loại đang lọc, giá, tồn kho, thứ tự, trang hoặc chế độ tìm kiếm trên URL.
- Trong khung, nút “Chọn sở thích” mở vùng chọn tối đa 3 thể loại từ API thể loại hiện có. Không modal/phân trang hoặc trang hồ sơ mới.
- Người đăng nhập: dùng BOOK_VIEW và CART_ADD đã ghi theo accountId trong 30 ngày gần nhất.
- Lấy tối đa 100 sách đã tương tác, theo lần tương tác cuối giảm dần, bookId tăng dần khi bằng thời gian. Group trước, giới hạn sau; không lấy 100 event thô.
- Một sách vừa xem vừa thêm giỏ có trọng số 3, không phải 4. Reload hoặc thêm nhiều lần không tăng vô hạn điểm.
- Người dùng vẫn xem chi tiết/thêm giỏ qua BookCard và luồng đang có.
- Bản đầu không gọi Gemini, không thêm bảng/migration/dependency, không dùng dữ liệu đơn hàng giả làm điều kiện chạy.
- Mọi thay đổi ở đây chỉ bổ sung gợi ý; không sửa công thức giá, kho, đặt hàng hoặc cách tìm kiếm.

## Review Focus

1. Người đăng nhập đổi tài khoản/đăng xuất khi request đang chạy: không có một render hoặc request dùng sở thích/kết quả người trước; Task 2 và 4 kiểm tra bằng promise trả trễ.
2. Từ khóa/giá/category/page đổi nhưng request/query key của gợi ý phải giữ nguyên; Task 1 và 3 kiểm tra cả API lẫn UI thực.
3. Nhiều lượt xem lặp che khuất sách nguồn khác: group trước LIMIT, MAX trọng số; Task 1 kiểm tra trên repository/database, không chỉ mock.
4. Thiếu dữ liệu, storage/categories lỗi, tracking tắt: vẫn xem được khám phá/sở thích, không ép đủ 5; Task 1–3 có ca tương ứng.
5. BookCard âm thầm gắn SEARCH khi URL có q: cả link ảnh và tên ở khung phải dùng CATALOG, card danh mục giữ hành vi cũ; Task 3 có test điều hướng.

---

## 1. Phạm vi và quyết định thực hiện

Home vẫn chỉ có hai vùng danh sách: danh mục/tất cả sách hiện có, rồi khung “Dành cho bạn”. Bản đầu không có carousel, trang xem thêm, dashboard gợi ý, đồng bộ sở thích nhiều thiết bị, lưu hồ sơ vào DB, lịch sử mua hoặc AI.

Các chi tiết triển khai được chốt trong plan, phù hợp thiết kế:

- Truy vấn grouped signals dùng native SQL và LIMIT 100 để kiểm tra chính xác giới hạn sau group.
- Dùng một lần `Instant.now()` trong mỗi request, suy ra start = end trừ 30 ngày; không tạo Clock bean hoặc cấu hình thời gian mới. Test biên repository truyền start/end cố định trực tiếp.
- Chỉ fetch gợi ý khi danh tính đã xác định và category query đã success/error. Khi categories lỗi, request tạm dùng []; không xóa sở thích đã lưu vì lỗi mạng.
- Sở thích localStorage hỏng/không đúng định dạng trả []; danh sách hợp lệ được sort tăng. ID không còn catalog được loại khi categories tải thành công, không làm thay đổi URL.
- Sở thích đang chỉnh là draft; chỉ khi lưu mới đổi query key. Chặn chọn thêm sau 3, vẫn cho bỏ chọn; có nút xóa lựa chọn trong vùng chỉnh.
- Không giữ placeholderData từ query khác. Các request cũ bị hủy qua AbortSignal khi không còn được sử dụng.

## 2. Bản đồ file và trách nhiệm

### Backend

| Loại | Đường dẫn | Trách nhiệm |
|---|---|---|
| Tạo | `backend/src/main/java/com/bookstore/recommendation/RecommendationDtos.java` | Contract HTTP nhỏ |
| Tạo | `backend/src/main/java/com/bookstore/recommendation/RecommendationService.java` | Validate, hồ sơ điểm, loại nguồn, top 5 và reason |
| Tạo | `backend/src/main/java/com/bookstore/recommendation/RecommendationController.java` | GET, principal, header cache |
| Sửa | `backend/src/main/java/com/bookstore/tracking/ActivityEventRepository.java` | Projection và một truy vấn tín hiệu |
| Sửa | `backend/src/main/java/com/bookstore/config/SecurityConfig.java` | Permit GET endpoint gợi ý |
| Tạo test | `backend/src/test/java/com/bookstore/recommendation/RecommendationServiceTest.java` | Công thức, reason, fallback, validation |
| Tạo test | `backend/src/test/java/com/bookstore/recommendation/RecommendationApiTest.java` | Query thật, danh tính, giới hạn, HTTP contract |

Giữ nguyên entity, BookRepository, CategoryRepository, CatalogMapper và TrackingService; dùng lại các API chúng đã có. Không tạo generic recommendation engine hoặc lớp thuật toán riêng cho vài phép cộng/sắp xếp.

### Frontend

| Loại | Đường dẫn | Trách nhiệm |
|---|---|---|
| Tạo | `frontend/src/features/recommendations/recommendationTypes.ts` | Kiểu dữ liệu, dùng lại BookResponse/Book |
| Tạo | `frontend/src/features/recommendations/recommendationApi.ts` | Một GET độc lập, chỉ preferredCategoryIds |
| Tạo | `frontend/src/features/recommendations/useReadingPreferences.ts` | Đọc/lưu sở thích theo scope, chịu lỗi storage |
| Tạo | `frontend/src/features/recommendations/useRecommendations.ts` | Query key, options, asBook, AbortSignal |
| Tạo | `frontend/src/features/recommendations/ForYouSection.tsx` | Auth scope, chọn sở thích và tối đa 5 card |
| Tạo test | `frontend/src/features/recommendations/recommendationApi.test.ts` | Serialize params, bỏ query search, signal |
| Tạo test | `frontend/src/features/recommendations/useReadingPreferences.test.tsx` | Storage và chuyển danh tính |
| Tạo test | `frontend/src/features/recommendations/useRecommendations.test.tsx` | Query riêng, identity race, bootstrap gate |
| Tạo test | `frontend/src/features/recommendations/ForYouSection.test.tsx` | UI và lỗi, dùng query client thật trong test tích hợp |
| Sửa | `frontend/src/pages/public/HomePage.tsx` và `.test.tsx` cùng thư mục | Chèn sau catalog, kiểm tra vị trí và độc lập URL |
| Sửa/tạo test | `frontend/src/components/book/BookCard.tsx`, `BookCard.test.tsx` | Override nguồn link, giữ thao tác giỏ |
| Sửa | `frontend/src/components/layout/Header.tsx` | Dọn request/cache khi logout |
| Tạo test | `frontend/src/components/layout/HeaderLogout.test.tsx` | Kiểm tra logout với query client thật |
| Sửa | `frontend/src/features/admin/AdminLayout.tsx` và `AdminLayout.test.tsx` | Cùng quy tắc logout từ Admin |
| Sửa khi cần | `frontend/src/styles.css` | Khoảng cách/vùng reason, dùng lại grid đang có |

Không sửa App.tsx, routing, BookDetailPage, tracking types hoặc search hooks: section nằm ở Home, nguồn CATALOG đã hợp lệ trong tracking hiện có.

## 3. Contract cố định giữa các task

### 3.1. Java

Trong `RecommendationDtos`:

```java
public enum RecommendationMode { PERSONALIZED, DISCOVERY }
public record RecommendedBook(ApiDtos.BookResponse book, String reason) {}
public record RecommendationResponse(RecommendationMode mode, List<RecommendedBook> items) {}
```

Trong `ActivityEventRepository`:

```java
interface InterestRow {
    Integer getBookId();
    Integer getCategoryId();
    Integer getAuthorId();
    Integer getWeight();
}
List<InterestRow> recentBookInterests(Long accountId, Instant start, Instant end);
```

Truy vấn gắn vào method trên bằng `@Query(nativeQuery = true)`:

```sql
SELECT b.id AS bookId, b.category_id AS categoryId, b.author_id AS authorId,
       MAX(CASE WHEN e.event_type = 'CART_ADD' THEN 3 ELSE 1 END) AS weight
FROM activity_events e
JOIN books b ON b.id = e.book_id
WHERE e.account_id = :accountId
  AND e.created_at >= :start AND e.created_at < :end
  AND e.event_type IN ('BOOK_VIEW', 'CART_ADD')
GROUP BY b.id, b.category_id, b.author_id
ORDER BY MAX(e.created_at) DESC, b.id ASC
LIMIT 100
```

Không thêm điều kiện ACTIVE/stock vào truy vấn nguồn. Không query visitor, search query hoặc order.

Service: `RecommendationResponse recommend(Long accountId, List<Integer> preferredCategoryIds)`; accountId=null là guest. Constructor tiêm BookRepository, CategoryRepository, ActivityEventRepository, CatalogMapper và `@Value("${app.tracking.enabled:false}") boolean trackingEnabled`. Không tiêm SearchService hoặc model.

Controller: GET `/api/recommendations`, nhận `@RequestParam(required=false) List<Integer> preferredCategoryIds` và Authentication. Chỉ principal Long đã authenticated mới thành accountId; còn lại null. Kiểm tra JWT vẫn do filter hiện có, không tự nhận token khác. ResponseEntity gắn `Cache-Control: private, no-store`.

Raw list >3, null phần tử, số <=0 hoặc category không tồn tại: BusinessException(400, `INVALID_PREFERENCES`, lời nhắn tiếng Việt). List vắng/rỗng hợp lệ; list tối đa 3 phần tử có lặp thì normalize distinct/sort trước tính. Lỗi bind số không hợp lệ dùng handler 400 của dự án. Tham số thừa không được dùng để thay danh tính, giới hạn hoặc lọc ứng viên.

### 3.2. TypeScript

```ts
type ReadingScope = 'guest' | `account:${number}`;
type RecommendationResponse = {
  mode: 'PERSONALIZED' | 'DISCOVERY';
  items: { book: BookResponse; reason: string }[];
};
type RecommendationView = {
  mode: RecommendationResponse['mode'];
  items: { book: Book; reason: string }[];
};
```

`recommendationTypes.ts` export các type trên và import BookResponse từ `../../api/contracts`, Book từ `../../types/book`.

- API: `getRecommendations(preferredCategoryIds: readonly number[], signal?: AbortSignal): Promise<RecommendationResponse>`.
- Storage hook: `useReadingPreferences(scope: ReadingScope | null): { categoryIds: number[]; save: (ids: number[]) => void }`.
- Query hook: `useRecommendations(scope: ReadingScope | null, preferredCategoryIds: readonly number[], enabled: boolean)`; trả UseQueryResult của RecommendationView.
- Section: default export `ForYouSection()` không nhận props là dữ liệu/filter catalog.
- BookCard: `({ book, trackingSource }: { book: Book; trackingSource?: 'CATALOG' | 'SEARCH' | 'CHAT' })`.

API chỉ serialize repeated key `preferredCategoryIds=1&preferredCategoryIds=3`, danh sách rỗng bỏ key. Có thể dùng URLSearchParams và paramsSerializer tại chính request để tránh dạng `preferredCategoryIds[]` của serializer mặc định. Không truyền toàn bộ URLSearchParams trang vào API.

Query key `['recommendations', scope, idsSorted]`; dùng `enabled: enabled && scope !== null`, `staleTime: 0`, `retry: false`, `refetchOnWindowFocus: false`; không placeholderData. queryFn dùng AbortSignal và map `asBook` cho từng item, giữ reason/mode. Tất cả HTTP dùng axiosClient hiện có.

## 4. Task 1 — API gợi ý và chấm điểm backend

**Files:** Ba file mới trong package recommendation; sửa ActivityEventRepository và SecurityConfig; hai test backend ở mục 2.

**Interfaces:** Tiêu thụ BookRepository.findAll(spec), CategoryRepository.findAllById(ids), CatalogMapper.book; cung cấp service/controller/projection đúng mục 3.1 cho các task frontend.

- [ ] **Bước 1 — Viết test fixture điểm.** `ranksPreferencesAndStrongestInteractions`: A=category 10, B=20, C=30; X=author 1, Y=2, Z=3. Ba sách nguồn 1:A/X/1, 2:A/Y/3, 3:B/X/1; chọn B. Sáu ứng viên 101:A/X, 102:B/Y, 103:C/X, 104:C/Z, 105:B/Z, 106:A/Y. Đặt cờ bestseller/rating bằng nhau. Expect ID đúng `[102,105,106,101,103]`, không có 1/2/3; reason của 102 là sở thích, 106 là category hành vi, 103 là author. Điểm tính trước tương ứng 15/12/11/10/2, không expose score ra response.
- [ ] **Bước 2 — Viết test loại và fallback.** `filtersUnavailableBooksBeforeTakingFive`: cho 102 hết kho -> `[105,106,101,103,104]`, reason 104 là khám phá. `keepsLearningFromUnavailableSource`: nguồn inactive vẫn góp điểm nhưng không là ứng viên. `returnsDiscoveryForGuestWithoutPreferences`: không query events; PERSONALIZED chỉ khi item trả về có điểm >0. `returnsFewerThanFiveAndEmptyHonestly`: 3 sách hợp lệ -> 3, toàn bộ đã tương tác/hết hàng -> 0/DISCOVERY. Test author/rating null và tie-break bestseller/rating/id theo thiết kế.
- [ ] **Bước 3 — Viết test API/query thật.** Theo mẫu TrackingApiTest: H2 MODE=MySQL, timezone UTC, config import rỗng, ddl-auto=create-drop, tắt semantic/chat, JWT secret test; fixture sở hữu bởi test và transaction rollback để không xóa dữ liệu test khác. Tạo auth principal Long bằng authentication helper hiện có. `groupsBeforeLimitAndUsesStrongestEvent`: một sách có 150 VIEW + 1 CART_ADD vẫn weight=3; 101 sách nguồn khác nhau chỉ lấy 100 theo lần cuối, không lấy 100 event thô. Gọi method repository với start/end cố định để test đúng biên `[start,end)`, event ngày thứ 31 và SEARCH_SUBMITTED bị loại; metadata nguồn inactive vẫn có mặt.
- [ ] **Bước 4 — Viết test quyền/danh tính và validation.** Guest không đọc lịch sử dù gửi accountId/visitor cookie của A; authenticated A không đọc B dù query accountId=B. GET public=200; response có private/no-store và không có profile/score/accountId/raw events, không tạo session/cookie. Không ID -> hợp lệ; 4 IDs/0/âm/không tồn tại ->400; malformed integer ->400; `[20,20]` tương đương `[20]`. Query thêm q/category/categoryId/minPrice/maxPrice/inStock/sort/page/mode/limit không đổi ID/thứ tự với cùng preferences và cùng dữ liệu. Một context test riêng với tracking=false xác nhận không query events nhưng vẫn có gợi ý từ thể loại.
- [ ] **Bước 5 — Chạy để xác nhận đỏ.** Tại backend: `mvn '-Dtest=RecommendationServiceTest,RecommendationApiTest' test`. Lỗi mong đợi là thiếu class/API/tính năng; xử lý lỗi môi trường trước khi coi là test đỏ hợp lệ. Dùng Java 21; không có Maven trong PATH thì dùng Maven runner của IntelliJ, không dựa vào backend/start.ps1 đã không còn trong cây thư mục.
- [ ] **Bước 6 — Triển khai query/DTO/service tối thiểu.** @Transactional(readOnly=true); normalize/validate danh sách trước đọc hành vi; đọc candidates bằng BookSpecification với BookFilters cố định null/null/null/true và keyword rỗng. Cộng category/author weights từ InterestRow, bỏ tác giả null, loại nguồn, tính `10*preferredMatch + 2*categoryWeight + authorWeight`. Sort score/bestseller/rating/id, lấy 5; do score luôn không âm nên một lần sort đã tự đặt nhóm khám phá cuối. Map reason theo thứ tự ưu tiên trong spec. Thêm comment một dòng giải thích chấm toàn catalog nhỏ và khi nào chuyển truy vấn ứng viên.
- [ ] **Bước 7 — Gắn controller/security.** Chỉ permit HttpMethod.GET `/api/recommendations` trước anyRequest().authenticated(); giữ nguyên filter JWT và các endpoint khác. Không thêm tham số search/current cart/limit. Không ghi event hoặc gọi AI khi đọc gợi ý.
- [ ] **Bước 8 — Chạy lại hai test, xác nhận PASS.** Không sửa expectation để chạy theo một công thức khác spec. Review diff; nếu dùng commit theo task, chỉ commit file task với thông điệp `feat: rank personalized book recommendations`.

**Đầu ra:** API dùng được độc lập với UI và không cần có dữ liệu đơn hàng.

## 5. Task 2 — Sở thích trên trình duyệt và query riêng

**Files:** recommendationTypes.ts, recommendationApi.ts, useReadingPreferences.ts, useRecommendations.ts và ba test tương ứng tại mục 2.

**Interfaces:** Tiêu thụ GET Task 1/BookResponse/asBook; cung cấp các hook/API đúng mục 3.2 cho ForYouSection. Chưa sửa Home.

- [ ] **Bước 1 — Viết test storage.** `keepsGuestAndAccountsSeparate`: guest=[10], A=[20], B=[30], đổi guest→A→B→guest cho đúng từng giá trị, ngay render đầu sau đổi scope. Không có save/copy tự động sang scope khác. null scope -> []; không đọc/ghi khóa tài khoản undefined. JSON lỗi, string ID, số âm, float, list >3 hoặc list có trùng -> []; list hợp lệ được sort. save([]) cho phép xóa sở thích. Storage.getItem/setItem ném exception không làm hook crash; save vẫn cập nhật state trong lần truy cập.
- [ ] **Bước 2 — Viết test request và query.** API gửi repeated preferredCategoryIds, [] không có key; AbortSignal đến Axios, không nhận tham số search. Query có đúng prefix/scope/IDs sort; dữ liệu HTTP map thành Book bằng asBook. enabled=false/null scope không gọi API. Promise A trả sau khi đổi scope B không xuất hiện trong result B; không hiển thị previous data. Đổi thứ tự `[20,10]` thành `[10,20]` không tạo query khác. QueryClient thật trong test, cleanup sau mỗi test; không mock useQuery rồi assert mock tự trả dữ liệu.
- [ ] **Bước 3 — Chạy test đỏ.** Tại frontend: `npm.cmd test -- src/features/recommendations/recommendationApi.test.ts src/features/recommendations/useReadingPreferences.test.tsx src/features/recommendations/useRecommendations.test.tsx`.
- [ ] **Bước 4 — Triển khai types/API/hook sở thích.** Scope lưu `ecobook-reading-preferences:<scope>` như spec, không đổi authSlice hoặc token storage. Giữ state kèm scope và đọc đúng giá trị mới ngay khi scope thay đổi, không chỉ reset bằng useEffect sau render. save ghi cho scope đang dùng, normalize và cập nhật memory dù storage bị chặn. Không tạo context/provider hoặc thư viện persistence mới.
- [ ] **Bước 5 — Triển khai query.** Dùng axiosClient, options và key mục 3.2. QueryFn chỉ gửi IDs của key hiện tại; không thêm location/search hoặc token vào params/key. Truyền signal để ngừng request cũ; giữ đúng rule không gọi khi bootstrap chưa xong.
- [ ] **Bước 6 — Chạy lại ba test và `npm.cmd run typecheck`.** PASS, review/commit mốc `feat: add scoped reading preferences and recommendation query` khi quy trình dự án dùng commit theo task.

**Đầu ra:** Có thể lấy và giữ gợi ý theo danh tính mà không phụ thuộc Home/search.

## 6. Task 3 — Khung dưới danh mục, độc lập với tìm kiếm

**Files:** ForYouSection.tsx/ForYouSection.test.tsx; HomePage.tsx/HomePage.test.tsx; BookCard.tsx/BookCard.test.tsx; styles.css khi cần.

**Interfaces:** Tiêu thụ hai hook Task 2, useCategories, auth selector. Section không nhận props catalog; BookCard thêm optional trackingSource đúng mục 3.2, cả link ảnh/tên dùng cùng trackingState.

- [ ] **Bước 1 — Viết test UI.** Fixture API có 5 item -> 5 card có reason; 3 ->3; [] -> thông báo rỗng, không card giả. Có h2 “Dành cho bạn”, nút Chọn sở thích, mô tả theo mode. Tick 3 khóa lựa chọn thứ tư, bỏ tick được; chưa lưu không gọi request preference mới; lưu/xóa mới áp dụng. Pending/error có role=status/alert và Thử lại cục bộ. Categories lỗi vẫn gọi gợi ý với [], không xóa storage; storage lỗi không làm crash.
- [ ] **Bước 2 — Viết test auth gate thực.** Token có nhưng user=null -> chưa GET; bootstrapError -> thông báo cục bộ, không giả thành guest. Khi user A sẵn sàng thì đọc khóa A và request key A; đổi B không gửi IDs A dù chỉ trong một render. Khi categories pending, chưa GET; success thì lọc IDs không còn tồn tại; error thì GET [] mà giữ dữ liệu storage để lần sau thử lại.
- [ ] **Bước 3 — Viết test BookCard trước sửa.** Render ở `/?q=Java`; card không truyền prop điều hướng với source SEARCH, card truyền CATALOG thì cả hai link đưa đến detail với source CATALOG. Dùng MemoryRouter và màn đích đọc location.state, không kiểm tra nội bộ biến. Nút thêm giỏ vẫn gọi add(book); giỏ đầy/hết hàng vẫn disabled như trước.
- [ ] **Bước 4 — Viết test vị trí và filter independence tại Home.** DOM có catalog trước section `aria-labelledby="for-you-title"`, section trước reading-banner, kể cả catalog lỗi/rỗng/pending. Giữ section ngoài nhánh map/list và sau phân trang. Dùng fixture gợi ý khác kết quả catalog, giá/thể loại nằm ngoài filter, vẫn hiển thị. Lần lượt đổi q, category, categoryId, minPrice, maxPrice, inStock, sort, page, mode qua router trong cùng mount: request args/key/thứ tự gợi ý không đổi và không có fetch phát sinh vì filter. Không mock nguyên ForYouSection trong ca độc lập bộ lọc; dùng QueryClientProvider/store test và mock tại HTTP để kiểm chứng đường dữ liệu thực.
- [ ] **Bước 5 — Chạy test đỏ.** `npm.cmd test -- src/features/recommendations/ForYouSection.test.tsx src/pages/public/HomePage.test.tsx src/components/book/BookCard.test.tsx`.
- [ ] **Bước 6 — Triển khai Section và tích hợp.** Tính scope từ token/user trước gọi hooks; đọc saved IDs và categories, derive applied IDs theo điều kiện gate. UI editor draft gắn scope; đóng/mở lấy lựa chọn hiện tại, không giữ draft của A cho B. Dùng checkbox có label, fieldset/legend khi chỉnh, các button type=button; lý do render text. Map `item.book` đã asBook vào BookCard, override CATALOG. Dùng grid/lớp panel hiện có, không thêm carousel hoặc thư viện UI.
- [ ] **Bước 7 — Chèn `<ForYouSection />` ngay sau `</section>` đóng #catalog, trước reading-banner.** Không truyền props, không gắn key theo searchParams, không dùng catalog loading/error để ẩn khung. Sửa HomePage test cũ để có provider/mock HTTP phù hợp component mới mà vẫn kiểm tra nguyên hành vi search.
- [ ] **Bước 8 — Chạy lại test task và `npm.cmd run build`.** Kiểm tra DOM/accessibility/giá/card, review/commit mốc `feat: show five personalized books below catalog` nếu dùng commit theo task.

**Đầu ra:** Home có đúng hai vùng danh sách; khung dùng được ở mọi trạng thái của danh mục.

## 7. Task 4 — Đăng xuất và ngăn dữ liệu tài khoản cũ xuất hiện

**Files:** Header.tsx/HeaderLogout.test.tsx; AdminLayout.tsx/AdminLayout.test.tsx; mở rộng useRecommendations.test.tsx/ForYouSection.test.tsx cho các race thực tế.

**Interfaces:** Giữ endpoint logout/auth reducers hiện có. Sau logout thành công, hủy/xóa mọi query prefix `['recommendations']`; không xóa sở thích localStorage của tài khoản vì scope đã tách và người dùng có thể đăng nhập lại.

- [ ] **Bước 1 — Viết test logout Header và Admin.** Khởi tạo QueryClient thật có cache A và một GET gợi ý chưa hoàn tất. Bấm logout thành công -> token/user signedOut, query cache cũ bị xóa, AbortSignal request cũ bị abort. Giải quyết promise A sau đó không được làm UI hiện gợi ý A. Logout lỗi giữ phiên và không xóa sở thích/cache như thể đã thành công. Trong AdminLayout.test, dùng wrapper/query client đủ để kiểm tra dữ liệu thật thay vì chỉ assert mock removeQueries đã được gọi.
- [ ] **Bước 2 — Viết test guest→A→B→guest và A→B→A.** Khởi tạo sở thích khác nhau từng scope, giữ một response A cũ pending; xác nhận request/DOM không mượn sở thích B/A trong lúc đổi. Auto signedOut do 401 cũng chuyển query sang guest, không dùng placeholder cũ. Người đăng nhập lại A được đọc đúng sở thích đã lưu, không copy từ guest.
- [ ] **Bước 3 — Chạy test đỏ.** `npm.cmd test -- src/components/layout/HeaderLogout.test.tsx src/features/admin/AdminLayout.test.tsx src/features/recommendations/ForYouSection.test.tsx src/features/recommendations/useRecommendations.test.tsx`.
- [ ] **Bước 4 — Triển khai dọn ở hai logout.** Sau HTTP logout thành công, await cancelQueries(prefix recommendations); dispatch signedOut, removeQueries(prefix recommendations), rồi giữ các bước dọn order/cart/navigation hiện có. Không thêm await giữa dispatch và removeQueries. Không gọi clear() toàn QueryClient hoặc đổi cách token/auth đang lưu. Dùng scope gating/key của Task 2–3 cho 401 tự động.
- [ ] **Bước 5 — Chạy lại test task và HeaderScroll.test.tsx để giữ nguyên tìm kiếm/scroll.** Review/commit mốc `fix: clear personalized results on logout` nếu dùng commit theo task.

**Đầu ra:** Việc dùng chung trình duyệt không khiến khung hiển thị kết quả hoặc lựa chọn tài khoản khác.

## 8. Task 5 — Kiểm chứng tích hợp và tài liệu sử dụng

**Files:** Sửa backend/README.md và frontend/README.md; tạo `docs/RECOMMENDATIONS_GUIDE.md` chứa hướng dẫn dùng, công thức tóm tắt, giới hạn và kết quả xác minh thật. Không đổi file SQL bán hàng hoặc thêm fixture dữ liệu giả vào database ứng dụng.

**Interfaces:** Các contract Task 1–4 không đổi. Hướng dẫn liên kết ngược spec/plan; ghi rõ kết quả nào là test tự động, MariaDB thật và kiểm tra thủ công.

- [ ] **Bước 1 — Chạy kiểm tra toàn bộ sau khi các task đạt.** Backend `mvn test`; frontend `npm.cmd test` rồi `npm.cmd run build`; cuối cùng `git diff --check`. Nếu có lỗi có sẵn, ghi rõ test/lỗi và phạm vi liên quan, không bỏ qua rồi báo tất cả PASS. Không gọi Gemini thật trong kiểm tra tính năng này.
- [ ] **Bước 2 — Kiểm tra MariaDB trên database thử riêng.** Đảm bảo bảng activity_events từ V3 đã tồn tại. Ghi hai tài khoản/tín hiệu do bài test sở hữu hoặc tạo tương tác qua UI; đối chiếu native query: MAX weight, cutoff UTC, LIMIT sau group và thứ tự ties như H2. Không chạy lại book-store.sql trên database hiện có, không import bộ mua bán ba tháng để kiểm tra gợi ý. Đo sơ bộ request trên catalog hiện tại và ghi kết quả thực, không tự hứa SLA.
- [ ] **Bước 3 — Kiểm tra luồng người dùng.** Guest chưa có dữ liệu -> khám phá; chọn/xóa/lưu 1–3 thể loại -> gợi ý; login A xem/thêm giỏ rồi quay Home -> theo hành vi đã ghi; đổi B/logout -> đúng scope. Thay toàn bộ các bộ lọc catalog, chọn giá không chứa sách gợi ý -> khung vẫn độc lập. Catalog rỗng/lỗi vẫn có khung. Thử viewport điện thoại/desktop, keyboard chọn sở thích, cả link ảnh/tên và thêm giỏ.
- [ ] **Bước 4 — Kiểm tra suy giảm.** Tắt tracking -> thể loại/khám phá vẫn chạy; thiếu key Gemini không ảnh hưởng. localStorage chặn/JSON hỏng, category API lỗi và recommendation API lỗi có trạng thái đúng. Hết hàng/ngừng bán vài sách, đọc lại -> không xuất hiện; catalog dưới 5 -> ít hơn 5. Không cần tự sửa hàng/giá trên database vận hành để thử.
- [ ] **Bước 5 — Viết hướng dẫn.** Trong guide có vị trí hai vùng Home, cách chọn sở thích, ví dụ điểm spec, phạm vi khách/account, tại sao lượt xem lặp không tăng điểm, giới hạn trình duyệt và cách xử lý lỗi. README backend ghi endpoint/điều kiện V3; README frontend ghi module và lệnh kiểm tra. Chỉ đánh dấu test đã chạy cùng kết quả thật.
- [ ] **Bước 6 — Hoàn tất bàn giao.** Rà diff chỉ có file cần thiết; ghi những kiểm tra chưa làm và giới hạn còn lại. Khi quy trình dự án có commit task, commit docs bằng `docs: explain personalized book recommendations`; không tự publish/deploy.

**Đầu ra:** Tính năng được xác minh trong phạm vi đã thực hiện, có tài liệu để dùng và bảo trì.

## 9. Danh sách nghiệm thu cuối

- [ ] Home có vùng danh mục hiện tại và “Dành cho bạn”; khung ở đúng phía dưới danh mục/phân trang.
- [ ] Tối đa 5 sách, chỉ ACTIVE/còn kho; không ép đủ số lượng khi không có ứng viên.
- [ ] Công thức và thứ tự fixture đúng `[102,105,106,101,103]`.
- [ ] BOOK_VIEW=1, CART_ADD=3 theo MAX mỗi sách, 30 ngày, tối đa 100 sách nguồn sau group.
- [ ] Khách không có lịch sử vẫn dùng được; không cần SQL mua bán/AI/model.
- [ ] Mọi bộ lọc tìm kiếm/URL không đi vào API hoặc query key gợi ý và không đổi danh sách khi không có tín hiệu mới.
- [ ] Sở thích lưu riêng guest/tài khoản, tối đa 3, storage lỗi không làm hỏng trang.
- [ ] Không đọc lịch sử người khác; không có kết quả cũ sau đổi tài khoản/logout; HTTP private/no-store.
- [ ] Cả hai link card gợi ý dùng CATALOG dù trang đang tìm kiếm.
- [ ] Loading/error/empty, mobile, keyboard, giữ giá/giỏ hiện tại hoạt động.
- [ ] Test tự động/check thật được ghi đúng kết quả; mọi giới hạn/chưa kiểm tra được báo rõ.

## 10. Giới hạn và điểm dừng

Hoàn thành khi Task 1–5 và các tiêu chí tương ứng có bằng chứng, không cần thêm thuật toán hoặc đồ thị để làm đầy phạm vi. Chất lượng gợi ý chưa phải một cam kết tăng chuyển đổi: metadata và trọng số thủ công cần đánh giá bằng tương tác thật sau này.

Sở thích chỉ ở trình duyệt; hành vi guest, đơn mua, các ấn bản cùng tên và cập nhật tức thì trên trang không thuộc bản đầu. Khi người dùng đã xem phần lớn catalog có thể trả ít/không còn sách. Trước khi catalog lớn gây chậm, không thêm job/cache/index mới chỉ để phòng xa.

Kế hoạch này là tài liệu triển khai, không phải bằng chứng rằng ứng dụng đã được sửa hoặc các lệnh test đã chạy.
