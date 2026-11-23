# Thiết kế: Khung “Dành cho bạn” bằng sở thích và hành vi

**Ngày:** 23/11/2026. **Trạng thái:** Người dùng đã chốt thiết kế và yêu cầu viết kế hoạch triển khai. Chưa thay đổi mã nguồn ứng dụng. Kế hoạch: [2026-11-23-for-you-recommendations.md](../plans/2026-11-23-for-you-recommendations.md).

## 1. Yêu cầu đã xác định

- Chuyển hướng từ đề xuất chiến lược bán hàng sang đề xuất sách cá nhân hóa.
- Dùng chấm điểm theo sở thích và hành vi; bản đầu không gọi Gemini.
- Làm đơn giản, dùng được khi website mới và ít dữ liệu.
- Thêm khung có tiêu đề chính xác **“Dành cho bạn”**, tối đa **5 sách**.
- Đặt khung ngay sau toàn bộ vùng danh mục/tất cả sách, bao gồm phân trang, và trước reading-banner hiện tại.
- Khung không nhận và không bị giới hạn bởi từ khóa, thể loại đang lọc, giá, tồn kho, thứ tự, trang hoặc chế độ tìm kiếm trên URL.
- Người dùng vẫn xem chi tiết/thêm giỏ qua BookCard và luồng đang có.

Các quyết định ở mục 3–9 là phương án thiết kế để giữ bản đầu nhỏ, không phải yêu cầu người dùng đã tự đặt ra.

## 2. Các hướng đã cân nhắc

| Hướng | Đánh đổi | Kết luận |
|---|---|---|
| Sở thích + chấm điểm từ lượt xem/thêm giỏ | Giải thích được, không phụ thuộc model; độ hiểu nội dung giới hạn ở metadata | Người dùng đã chọn hướng này |
| Backend chọn ứng viên, Gemini xếp hạng/giải thích | Hiểu mô tả linh hoạt hơn, nhưng thêm chi phí, độ trễ và kiểm tra đầu ra | Không thuộc bản đầu |
| Luật mua kèm hoặc so sánh người dùng với nhau | Cần giao dịch/tương tác của nhiều người, không phù hợp lúc mới triển khai | Không tiếp tục trong tính năng này |

Sử dụng content-based recommendation: suy ra mức quan tâm từ đặc trưng sách và sở thích của chính người dùng, không cần chờ đủ dữ liệu của các khách hàng khác. [Cơ sở phương pháp](https://developers.google.com/machine-learning/recommendation/content-based/basics).

## 3. Phạm vi tối thiểu

### 3.1. Bao gồm

1. Trong khung, nút “Chọn sở thích” mở vùng chọn tối đa 3 thể loại từ API thể loại hiện có. Không modal/phân trang hoặc trang hồ sơ mới.
2. Sở thích lưu trên trình duyệt theo danh tính; lưu sau khi bấm “Lưu sở thích”. Có thể xóa hết để trở lại gợi ý từ hành vi hoặc khám phá.
3. Người đăng nhập: dùng BOOK_VIEW và CART_ADD đã ghi theo accountId trong 30 ngày gần nhất.
4. Khách chưa đăng nhập: dùng thể loại đã chọn; chưa khai thác lịch sử visitor_id trong bản đầu.
5. Chọn tối đa 5 sách hợp lệ từ toàn bộ catalog, có một dòng lý do ngắn cho từng sách.
6. Chưa có tín hiệu hoặc chưa đủ sách có điểm: bổ sung sách khám phá với nhãn trung thực.
7. Có tải/lỗi/thử lại/rỗng, giao diện dùng được trên điện thoại.

### 3.2. Chưa làm

Không thêm AI, embedding, bảng sở thích, lưu sở thích lên server, đồng bộ nhiều thiết bị, lịch sử mua hàng, so sánh khách hàng, luật kết hợp, tính điểm từ câu tìm kiếm, dashboard đo CTR hoặc cấu hình trọng số. Không cần dữ liệu mua bán ba tháng để chức năng này hoạt động.

Không sửa hoặc xóa các file SQL/tài liệu bán hàng đã tạo trước đó. Chúng là công việc khác; không trở thành đầu vào bắt buộc của “Dành cho bạn”.

## 4. Hiện trạng code cần tận dụng

| File/thành phần | Vai trò trong thiết kế |
|---|---|
| `frontend/src/pages/public/HomePage.tsx` | Chèn section sau `section#catalog`, trước `section.reading-banner`, ngoài mọi nhánh điều kiện của danh mục |
| `frontend/src/components/book/BookCard.tsx` | Giữ card và thao tác giỏ; thêm tùy chọn nguồn truy cập để không suy ra SEARCH từ URL của trang |
| `frontend/src/api/contracts.ts` | Dùng lại BookResponse và `asBook`, không tạo bản sao contract sách |
| `frontend/src/hooks/useCatalog.ts` | Dùng `useCategories` để chọn sở thích |
| `frontend/src/api/axiosClient.ts` | JWT tự đính kèm; timeout/error theo quy ước dự án |
| `frontend/src/store/authSlice.ts` | Lấy token, account.id và trạng thái bootstrap |
| `backend/.../tracking/ActivityEventRepository.java` | Thêm truy vấn tín hiệu theo accountId, không tạo bảng sự kiện khác |
| `backend/.../tracking/TrackingService.java` | Giữ nguyên cách ghi và cờ bật/tắt; tính năng mới chỉ đọc |
| `backend/.../repository/BookSpecification.java` | Có thể dùng bộ lọc cố định ACTIVE/inStock để đọc ứng viên, tuyệt đối không nhận BookFilters từ trang tìm kiếm |
| `backend/.../mapper/CatalogMapper.java` | Trả giá, kho và metadata thật từ database |
| `backend/.../config/SecurityConfig.java` | Thêm GET công khai cho endpoint gợi ý, vẫn xác thực JWT nếu request có token |

Migration `V3__activity_events.sql` là điều kiện đã có của tracking. Không cần migration mới. Nếu chưa cài V3, thực hiện theo hướng dẫn tracking; không dùng SQL dữ liệu bán hàng để thay thế.

## 5. Nhận diện người dùng và sở thích

### 5.1. Sở thích tường minh

Khóa localStorage:

```text
ecobook-reading-preferences:guest
ecobook-reading-preferences:account:<accountId>
```

Giá trị là JSON array gồm 0–3 categoryId dương, không trùng. Khi đọc, kiểm tra JSON/kiểu/giới hạn; dữ liệu hỏng trả [] và không làm hỏng trang. Khi danh mục đã tải, loại ID không còn tồn tại rồi mới gửi request. Nếu category API lỗi, vẫn tải được đề xuất từ hành vi với [] và chỉ báo lỗi ở vùng chọn sở thích.

Nếu trình duyệt chặn localStorage, giữ lựa chọn trong bộ nhớ cho lần truy cập hiện tại; không chặn xem sách. Chỉ cập nhật danh sách đã áp dụng khi lưu, không gửi request cho mỗi lần tick checkbox.

Không tự sao chép sở thích guest vào tài khoản hoặc giữa hai tài khoản. Chuyển danh tính phải đọc đúng khóa mới ngay trước request; không gửi tạm sở thích của tài khoản cũ trong một render.

### 5.2. Hành vi theo tài khoản

Backend lấy accountId từ Authentication đã được JWT xác thực. Không nhận accountId từ query/body, không ghép accountId với visitor_id và không dùng cookie visitor để đọc lịch sử tài khoản.

Khách chưa đăng nhập dùng sở thích tự chọn và sách khám phá. Việc không dùng visitor history là lựa chọn tối giản để tránh trộn lịch sử trên trình duyệt dùng chung. Người có token nhưng chưa tải xong `/auth/me` chưa gửi request gợi ý; nếu bootstrap lỗi thì hiển thị thông báo cục bộ yêu cầu đăng nhập lại/thử lại, không hiển thị kết quả của danh tính trước.

Đăng xuất thành công phải hủy request và xóa cache gợi ý đang có ở cả Header và AdminLayout. Nếu token hết hạn làm signedOut tự động, thay đổi identity cũng phải đổi query key và loại kết quả cũ khỏi khung ngay lập tức.

## 6. Quy tắc chấm điểm

### 6.1. Đọc và chống lặp tín hiệu

Với người đăng nhập và tracking bật, đọc BOOK_VIEW/CART_ADD trong cửa sổ `[now - 30 ngày, now)`, chỉ `account_id` của người đó.

- Group theo bookId; lấy tín hiệu mạnh nhất cho sách đó: BOOK_VIEW = 1, CART_ADD = 3.
- Một sách vừa xem vừa thêm giỏ có trọng số 3, không phải 4. Reload hoặc thêm nhiều lần không tăng vô hạn điểm.
- Lấy tối đa 100 sách đã tương tác, theo lần tương tác cuối giảm dần, bookId tăng dần khi bằng thời gian. Group trước, giới hạn sau; không lấy 100 event thô.
- Join books để lấy category_id/author_id hiện có. Không yêu cầu sách nguồn còn bán/còn kho: sách đã hết hàng vẫn thể hiện sở thích.
- Không trả lịch sử thô hoặc điểm hồ sơ ra frontend.
- Tracking tắt thì không đọc hành vi; sở thích tự chọn và sách khám phá vẫn hoạt động.

Mỗi sách nguồn i có trọng số w_i. Tính:

```text
categoryWeight(c) = tổng w_i của các sách nguồn thuộc thể loại c
authorWeight(a)   = tổng w_i của các sách nguồn có tác giả a

score(book) = 10 × [thể loại book thuộc sở thích đã chọn]
              + 2 × categoryWeight(book.categoryId)
              + authorWeight(book.authorId)
```

Tác giả null đóng góp 0, không coi mọi sách chưa có tác giả là cùng tác giả. Các trọng số 10/2/1/3 là hằng số thiết kế ban đầu, không phải xác suất yêu thích hoặc kết quả đã học từ dữ liệu.

Sở thích chọn trực tiếp đóng góp điểm nhưng không phải bộ lọc cứng: sách khác thể loại vẫn có thể được gợi ý nhờ tác giả/hành vi hoặc bổ sung khám phá.

### 6.2. Tập ứng viên và thứ tự cuối

1. Đọc toàn bộ sách ACTIVE, stock > 0, fetch category/author/publisher để mapper không gây N+1. Tận dụng `BookSpecification.filtered(new BookFilters(null, null, null, true), "")` bằng các giá trị cố định trong service; không gọi SearchService hoặc lấy BookFilters từ request.
2. Loại các bookId nằm trong tối đa 100 sách nguồn để gợi ý đầu sách chưa vừa tương tác.
3. Chấm điểm và xếp score giảm dần; bằng điểm thì bestseller=true trước, rating giảm dần (null = 0), id giảm dần.
4. Lấy tối đa 5 ứng viên có score > 0 trước. Nếu chưa đủ, bổ sung ứng viên score = 0 theo thứ tự cùng quy tắc; không trùng ID.
5. Không đủ 5 sách hợp lệ thì trả số thực có, kể cả 0; không thêm sách hết hàng hoặc đã loại chỉ để đủ số lượng.

Không loại một cuốn chỉ vì đang xuất hiện trong vùng tất cả sách: làm vậy sẽ khiến kết quả phụ thuộc trang/bộ lọc, trái yêu cầu. Bản đầu chưa gộp các bản ghi khác ID nhưng trùng tên/ấn bản.

Catalog hiện nhỏ, nên đọc toàn bộ ứng viên rồi chấm điểm trong Java là phương án được chọn. Khi catalog lớn làm request chậm, mới chuyển chọn ứng viên/chấm điểm xuống truy vấn; chưa thêm tầng cache hoặc job huấn luyện.

### 6.3. Lý do hiển thị

Mỗi sách có một reason, chọn theo thứ tự:

| Điều kiện | Reason |
|---|---|
| Khớp thể loại tự chọn | “Phù hợp thể loại bạn đã chọn” |
| Có điểm category từ hành vi | “Theo những thể loại bạn đã quan tâm” |
| Chỉ khớp author từ hành vi | “Cùng tác giả với sách bạn đã quan tâm” |
| score = 0 | “Cuốn sách bạn có thể khám phá” |

Không nói người dùng đã thích/mua một cuốn khi chỉ có lượt xem. Tự viết lý do theo điều kiện, không gọi model.

### 6.4. Ví dụ kiểm chứng tính bằng tay

Sở thích chọn: thể loại B. Ba sách nguồn riêng biệt:

| Sách nguồn | Category | Author | Tín hiệu mạnh nhất |
|---|---|---|---:|
| 1 | A | X | VIEW = 1 |
| 2 | A | Y | CART_ADD = 3 |
| 3 | B | X | VIEW = 1 |

categoryWeight(A)=4, categoryWeight(B)=1, authorWeight(X)=2, authorWeight(Y)=3.

| Ứng viên | Category/author | Điểm |
|---|---|---:|
| 101 | A/X | 10 |
| 102 | B/Y | 15 |
| 103 | C/X | 2 |
| 104 | C/Z | 0 |
| 105 | B/Z | 12 |
| 106 | A/Y | 11 |

Kết quả: **102, 105, 106, 101, 103**. Sách 1/2/3 bị loại vì là sách nguồn. 50 lượt xem lặp sách 1 không thay điểm. Sách 2 có thêm lượt xem vẫn chỉ trọng số 3. Nếu 102 hết kho thì loại 102 và bổ sung 104 ở cuối với lý do khám phá.

## 7. API và cấu trúc thực hiện

### 7.1. Một endpoint

```http
GET /api/recommendations
GET /api/recommendations?preferredCategoryIds=1&preferredCategoryIds=3
```

- Client chỉ gửi tối đa 3 preferredCategoryIds, không gửi limit, score, accountId hoặc dữ liệu hành vi.
- Limit cố định 5 phía backend; không cần phân trang.
- Kiểm tra ID nguyên dương, category tồn tại; danh sách lặp được chuẩn hóa/sắp xếp sau khi kiểm tra số phần tử không quá 3.
- Danh sách rỗng hợp lệ. Giá trị sai/không tồn tại trả 400; lỗi bind dùng cơ chế lỗi 400 hiện có.
- Các query như q, categoryId, category, minPrice, maxPrice, inStock, sort, page, mode không nằm trong contract và không được service đọc. Nếu xuất hiện thừa, chúng không được làm thay đổi kết quả.
- GET cho phép anonymous, không tạo visitor cookie hoặc session để tính gợi ý. Có JWT thì filter hiện tại vẫn xác thực JWT trước khi lấy principal.
- Gắn `Cache-Control: private, no-store` cho response để proxy/browser HTTP cache không trộn nội dung theo Authorization; cache TanStack Query vẫn có scope riêng.

Response:

```json
{
  "mode": "PERSONALIZED",
  "items": [
    {
      "book": { "id": 102, "title": "Tên sách", "...": "Các trường BookResponse hiện có" },
      "reason": "Phù hợp thể loại bạn đã chọn"
    }
  ]
}
```

`mode` là PERSONALIZED nếu có ít nhất một sách trả về có điểm dương; còn lại DISCOVERY, kể cả items rỗng. Không thêm profile, accountId, visitorId hoặc score vào response. Ví dụ BookResponse trên được rút gọn để mô tả contract, không dùng nguyên khối JSON đó làm fixture.

### 7.2. Backend

```text
backend/src/main/java/com/bookstore/recommendation/
  RecommendationDtos.java       # Response, item, mode
  RecommendationService.java    # Validate sở thích, đọc tín hiệu, chấm điểm, chọn 5
  RecommendationController.java # GET, principal, HTTP cache header

backend/src/test/java/com/bookstore/recommendation/
  RecommendationServiceTest.java
  RecommendationApiTest.java
```

File hiện có cần sửa: ActivityEventRepository (một truy vấn grouped signals), SecurityConfig (permit GET), tài liệu backend. Dùng CategoryRepository/BookRepository/CatalogMapper hiện có; không tạo bảng, entity, AI client, generic ranker hoặc dependency mới.

### 7.3. Frontend

```text
frontend/src/features/recommendations/
  recommendationTypes.ts
  recommendationApi.ts
  useReadingPreferences.ts
  useRecommendations.ts
  ForYouSection.tsx
  useReadingPreferences.test.tsx
  ForYouSection.test.tsx
  recommendationApi.test.ts
```

File hiện có cần sửa: HomePage và HomePage.test; BookCard và test nguồn truy cập; Header/AdminLayout và test đăng xuất; styles.css chỉ nếu cần thêm khoảng cách/hiển thị reason; frontend README.

BookCard thêm prop tùy chọn `trackingSource?: 'CATALOG' | 'SEARCH' | 'CHAT'`; mặc định giữ cách suy ra hiện tại. Section truyền `trackingSource="CATALOG"` cho cả link ảnh và tên. Không cần thêm loại tracking mới hoặc thay BookDetailPage; không ghi RECOMMENDATION_CLICK vì event hiện chỉ cho CHAT. BOOK_VIEW/CART_ADD vẫn được ghi bởi luồng hiện có.

## 8. Vị trí UI, dữ liệu độc lập và trạng thái

### 8.1. Vị trí và nội dung

HomePage render theo thứ tự:

```text
Hero và thể loại hiện có
Vùng #catalog hiện có: danh sách/kết quả tìm kiếm, bộ lọc, phân trang
ForYouSection: Dành cho bạn
Reading banner hiện có
```

Khung luôn ở vị trí này cả khi danh mục đang tải, tìm không có kết quả hoặc semantic search lỗi. Nó không nằm trong điều kiện `filtered.length` hoặc nhánh lỗi của catalog.

Tiêu đề “Dành cho bạn”; nút “Chọn sở thích”; grid 5 cột trên desktop và 2 cột trên điện thoại theo lớp book-grid hiện có. Card dùng `asBook(item.book)` và giữ nguyên giá, tồn, nút thêm giỏ. Reason đặt gần từng card, không đưa điểm số kỹ thuật vào UI.

Khi mode DISCOVERY, mô tả “Chọn thể loại yêu thích để nhận gợi ý phù hợp hơn.” Khi PERSONALIZED, mô tả “Một vài cuốn sách theo sở thích và những gì bạn quan tâm.” Nếu items rỗng, giữ khung và hiển thị “Hiện chưa có sách phù hợp để gợi ý.”

### 8.2. Query và cập nhật

- ForYouSection không nhận props là books, searchParams, categoryId, minPrice/maxPrice hoặc kết quả useBooks.
- Hook/API không gọi useSearchParams và không dùng useBooks/useSearch.
- Query key: `['recommendations', identityScope, normalizedPreferredCategoryIds]`; identityScope là `guest` hoặc `account:<id>`.
- `staleTime: 0`, `retry: false`, `refetchOnWindowFocus: false`, truyền AbortSignal cho Axios. Không dùng placeholderData/keepPreviousData giữa các identity.
- Đổi bộ lọc URL giữ nguyên query key, danh sách và sở thích; không remount khung theo location.search hoặc key trang danh mục.
- Quay từ chi tiết về trang chủ sẽ refetch khi mount; hành vi đã ghi thành công có thể làm thứ tự thay đổi. Đây là thay đổi theo hành vi mới, không phải áp bộ lọc.
- Lưu sở thích đổi key; response của key cũ không được thay nội dung đang xem.
- Không yêu cầu cập nhật ngay trong cùng trang sau mỗi thao tác thêm giỏ; lần mount tiếp theo lấy hành vi đã ghi. Tracking là best-effort, không hứa cập nhật tức thời.

### 8.3. Lỗi

| Tình huống | Hành vi |
|---|---|
| Chưa có hành vi/sở thích | Sách khám phá, không yêu cầu đăng nhập mới được xem |
| Tracking tắt | Sở thích tường minh + khám phá, không query events |
| Mạng/API gợi ý lỗi | Lỗi và nút Thử lại trong khung; danh mục/giỏ vẫn dùng được |
| Category API lỗi | Khung vẫn tải với sở thích [], vùng chọn có lỗi/thử lại riêng |
| Không có sách hợp lệ hoặc đã tương tác hết | items rỗng, không dùng sách hết kho để lấp |
| Catalog còn dưới 5 sách hợp lệ | Hiển thị số thực có |
| localStorage hỏng/bị chặn | Dùng []/bộ nhớ hiện tại, không crash |
| Bootstrap tài khoản chưa xong/lỗi | Chờ/xử lý lỗi cục bộ, không lộ gợi ý tài khoản trước |

## 9. Kiểm chứng và tiêu chí nghiệm thu

### 9.1. Backend

- Fixture mục 6.4 cho đúng thứ tự/điểm bằng tay; không có Gemini trong đường gọi.
- Deduplicate theo sách và chọn MAX trọng số; giới hạn sau group; cutoff 30 ngày và 100 sách là xác định.
- Chỉ đọc đúng accountId đã xác thực; guest không đọc các event có accountId hoặc visitor_id.
- Loại sách nguồn, inactive, hết hàng; nguồn inactive vẫn góp sở thích.
- Kiểm tra author null, rating null, tie-break, lấp khám phá, <5 và 0 sách.
- Preference sai trả 400; query dư chứa accountId hoặc filter không đổi danh tính/kết quả.
- Tracking tắt bỏ qua events nhưng không tắt chức năng.
- Response không có raw event/profile/điểm và có private/no-store.

### 9.2. Frontend

- Khung nằm sau #catalog/phân trang, trước reading-banner cả khi catalog rỗng/lỗi.
- Đổi riêng từng q/category/price/stock/sort/page/mode không đổi request/key gợi ý và không dùng dữ liệu catalog để dựng card.
- Sách gợi ý ngoài thể loại/giá đang lọc vẫn hiển thị.
- 5 sách thì 5 card, 3 thì 3, không render card rỗng; lý do đúng mỗi item.
- Chọn tối đa 3 thể loại, lưu/xóa, refresh trình duyệt giữ đúng sở thích theo scope.
- Guest→A→B→guest không nhầm sở thích/cache; A trả response trễ không lọt sang B.
- Đăng xuất hủy/xóa query ở cả Header/AdminLayout; bootstrap không phát request bằng danh tính tạm.
- Cả hai link BookCard của khung dùng CATALOG dù URL có q; card danh mục giữ nguồn SEARCH như trước.
- Lỗi API, thiếu storage, lỗi categories không làm hỏng trang mua sách.

### 9.3. Cách kiểm tra thủ công sau triển khai

1. Không đăng nhập, mở trang chủ: có khung đúng vị trí, hiển thị tối đa 5 sách khám phá.
2. Chọn một thể loại, lưu; reload: gợi ý giữ theo lựa chọn của guest.
3. Đặt từ khóa/giá/thể loại khác ở catalog: khung không nhận các điều kiện đó.
4. Đăng nhập tài khoản A, tạo vài lượt xem/thêm giỏ, quay về: dùng đúng hành vi A; chọn sở thích riêng cho A.
5. Đăng xuất rồi đăng nhập B: không hiện sở thích hoặc lý do dựa trên A.
6. Tắt tracking: lựa chọn tường minh vẫn chạy; kiểm tra thiếu key Gemini không ảnh hưởng.
7. Cho một sách hết kho/ngừng bán rồi tải lại: sách đó không còn được gợi ý, không ép đủ 5.

## 10. Những giới hạn chấp nhận ở bản đầu

- Sở thích chỉ lưu trên trình duyệt; sang thiết bị khác phải chọn lại. Lịch sử hành vi tài khoản vẫn nằm ở server.
- Không dùng lịch sử guest, đơn mua hoặc tìm kiếm để tính điểm. Không cần mua giả hoặc account giả để tạo cá nhân hóa.
- Trọng số thủ công có thể thiên về thể loại cũ; chưa chứng minh hiệu quả bán hàng hoặc độ chính xác bằng dữ liệu thật.
- Book category/author sai làm gợi ý sai; cần kiểm tra catalog trước khi đánh giá thuật toán.
- Loại sách nguồn có thể khiến người đã xem hầu hết catalog không còn gợi ý; bản đầu hiển thị rỗng trung thực.
- Toàn bộ ứng viên được chấm trong Java, phù hợp catalog nhỏ hiện có; khi đo thấy chậm mới nâng cấp truy vấn/chỉ mục.

Người triển khai tự quyết chi tiết CSS, tên biến và cách chia test fixture trong các ranh giới trên. Không tự thêm tính năng ngoài phạm vi để lấp dữ liệu thiếu.

## 11. Kế hoạch triển khai

Kế hoạch tại `docs/superpowers/plans/2026-11-23-for-you-recommendations.md` theo skill writing-plans: contract record/method chính xác, từng task, test biết trước, lệnh chạy và danh sách file. Các mốc gồm backend, sở thích/query frontend, UI độc lập tìm kiếm, bảo vệ cache khi đổi danh tính, rồi kiểm chứng tích hợp. Bản thiết kế này chưa đánh dấu các bước triển khai là đã thực hiện.
