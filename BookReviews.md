# Kế hoạch triển khai đánh giá sách: rating, comment và nhãn đã mua

Ngày lập: 23/11/2026. **Đã triển khai backend, frontend, migration và dữ liệu mẫu ngày 23/11/2026.** Hướng dẫn sử dụng, setup và kết quả kiểm chứng: [BOOK_REVIEWS_GUIDE.md](BOOK_REVIEWS_GUIDE.md). Các phần “hiện trạng” và “dự kiến” bên dưới giữ bối cảnh khi lập kế hoạch; mục 10 ghi các điều chỉnh theo dữ liệu thực tế.

## 1. Yêu cầu và phạm vi

- Khách chưa đăng nhập được đọc đánh giá; đăng nhập là đủ để viết đánh giá, không bắt buộc mua sách.
- Mỗi tài khoản có tối đa một review cho một sách; được sửa rating/comment hoặc xóa review của mình. Mua nhiều lần không tạo thêm suất đánh giá.
- Rating bắt buộc là số nguyên từ 1 đến 5; comment bắt buộc sau trim dài 1–2.000 ký tự, chỉ lưu và render text thuần.
- Hai nhãn: **Đã mua tại cửa hàng** và **Chưa xác minh mua tại cửa hàng**. Nhãn thứ hai không khẳng định người đó chưa từng đọc/mua sách ở nơi khác.
- Cả hai nhóm được tính vào rating chung với trọng số bằng nhau. Nhãn mua hàng cung cấp bối cảnh; không làm mất quyền đánh giá của người chưa mua.
- Bản đầu không có ảnh, reply, vote hữu ích hoặc AI kiểm duyệt. Admin có thể ẩn/khôi phục bình luận vi phạm và phải ghi lý do.

## 2. Hiện trạng trong project

- `Book.id` là Integer, `Account.id` và `Order.id` là Long.
- `Book.rating` đang map vào `books.rating_average`; `BookResponse.rating` là BigDecimal, frontend dùng number; chưa có bảng review hoặc API đánh giá.
- `BookCard` và `BookDetailPage` đã hiển thị rating nhưng chưa có nguồn đánh giá thực. Cần thay phần hiển thị sao để phản ánh rating thật, không luôn vẽ năm sao đầy.
- Đơn lưu tại `orders`, chi tiết tại `order_items`; `Order.accountId`, `Order.status`, `Order.paymentStatus` và `OrderItem.bookId` đủ để xác minh lịch sử mua theo tài khoản. OrderService hiện tạo đơn `PENDING`/`UNPAID`; tạo đơn không đồng nghĩa đã mua thành công.
- SecurityConfig đã public GET `/api/books/**`; các POST/PUT/DELETE review cần rule authenticated rõ ràng trước rule mặc định. Giữ WriteRequestFilter và header `X-Requested-With` qua axiosClient.
- JWT principal hiện là Long account ID. Không nhận accountId, nhãn đã mua, tên tác giả hoặc thời gian từ request body.
- Project chạy Hibernate `ddl-auto=validate`, DDL bổ sung thủ công, chưa tự chạy Flyway. Migration cao nhất hiện là V3; kiểm tra lại trước khi tạo V4.

## 3. Xác minh nhãn đã mua

Quy tắc bản đầu: tồn tại ít nhất một đơn `orders.account_id = review.account_id`, `orders.status = 'DELIVERED'`, có `order_items.book_id = review.book_id` và `quantity > 0`. Không tính đơn PENDING, đơn hủy, đơn chỉ thanh toán nhưng chưa giao. Cần thống nhất trạng thái DELIVERED với luồng quản lý đơn trước khi triển khai; luồng checkout hiện tại chưa tự đưa đơn đến trạng thái này.

Nhãn được **tính ở backend khi đọc review**, dựa trên EXISTS/join theo cả book và account, không lưu boolean do client cung cấp. Người viết trước khi mua có thể tự được gắn nhãn sau khi đơn giao; nếu đơn bị chuyển sang trạng thái hủy/hoàn, nhãn cập nhật theo dữ liệu hiện tại. Không query thêm một lần cho từng review (N+1): dùng projection có EXISTS hoặc truy vấn batch các accountId trên trang.

Đơn guest hoặc đơn không gắn account không được tự nối theo email/số điện thoại. Chỉ triển khai nhận quyền sở hữu đơn guest khi có luồng xác minh riêng. Nếu về sau có hoàn tiền theo từng dòng hàng, phải bổ sung điều kiện loại dòng đã hoàn; mô hình hiện tại chưa đủ để khẳng định điều đó.

## 4. Schema dự kiến

File mới: `backend/src/main/resources/db/migration/V4__book_reviews.sql` (đổi số nếu V4 đã được dùng khi bắt đầu).

```sql
CREATE TABLE book_reviews (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    book_id INT NOT NULL,
    account_id BIGINT NOT NULL,
    rating TINYINT NOT NULL,
    comment VARCHAR(2000) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'VISIBLE',
    moderation_reason VARCHAR(500) NULL,
    moderated_by BIGINT NULL,
    moderated_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_review_book_account UNIQUE (book_id, account_id),
    CONSTRAINT chk_review_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT fk_review_book FOREIGN KEY (book_id) REFERENCES books(id),
    CONSTRAINT fk_review_account FOREIGN KEY (account_id) REFERENCES accounts(id),
    INDEX idx_reviews_book_status_date (book_id, status, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

Dùng Instant UTC, `@Version` chống mất cập nhật. Không cascade xóa sách/tài khoản; trước triển khai phải kiểm tra luồng xóa hiện tại để chọn ẩn sách/vô hiệu hóa tài khoản hoặc xử lý review tường minh. Không chạy database.sql reset. Tạo bảng trước khi khởi động backend có entity mới, kể cả chưa mở UI.

UNIQUE là lớp bảo vệ cuối khi hai request tạo cùng lúc; trả 409 REVIEW_ALREADY_EXISTS thay vì chỉ kiểm tra exists trước insert. Review bị ẩn vẫn giữ unique; chủ sở hữu sửa thì vẫn HIDDEN, không tự thoát kiểm duyệt. Xóa review của mình là xóa vật lý trong bản đầu, tính lại aggregate trong cùng transaction.

## 5. API dự kiến

| Method / URL | Quyền | Kết quả |
|---|---|---|
| GET `/api/books/{bookId}/reviews?page=0&size=10` | Public | Trang review VISIBLE + tổng hợp rating |
| GET `/api/books/{bookId}/reviews/me` | Đăng nhập | Review của chính mình, kể cả HIDDEN; 204 nếu chưa có |
| POST `/api/books/{bookId}/reviews` | Đăng nhập | Tạo review, 201; 409 nếu đã tồn tại |
| PUT `/api/books/{bookId}/reviews/me` | Đăng nhập | Sửa review của chính tài khoản; không nhận accountId |
| DELETE `/api/books/{bookId}/reviews/me` | Đăng nhập | Xóa review của chính tài khoản, 204 |
| PUT `/api/admin/reviews/{id}/moderation` | ADMIN | Ẩn/khôi phục, ghi lý do và người thao tác |

Request tạo: `{ "rating": 4, "comment": "Nội dung dễ hiểu và có ví dụ thực tế." }`.
Request sửa thêm `version`; kiểm tra optimistic lock, trả 409 REVIEW_CONFLICT khi sửa bản cũ.
Response từng review gồm `id, displayName, rating, comment, verifiedPurchase, createdAt, updatedAt`; response của chính mình thêm `status, version`. Không công khai email, số điện thoại, accountId hoặc orderId. Tên lấy từ Account.fullName, fallback “Độc giả”. Không trả raw entity.

Response list có `items, page, size, totalElements, totalPages` và `summary: { averageRating, reviewCount, starCounts }`. `starCounts` đủ các khóa 1–5, kể cả 0; không có review thì averageRating=null và UI “Chưa có đánh giá”. BookResponse giữ rating number để tương thích, dùng 0 khi chưa có review và thêm reviewCount để frontend phân biệt.

Giới hạn size tối đa 50; page không âm; sắp xếp `created_at DESC, id DESC` ổn định. Sách không tồn tại/không public trả 404. Rating/comment sai trả 400, chưa login 401; thao tác moderation sai quyền 403, không có review của mình 404.

**Chú ý SecurityConfig:** GET `/api/books/**` hiện permitAll, nên phải đặt rule authenticated cho GET `/api/books/*/reviews/me` **trước** matcher public này; rule write `/api/books/*/reviews/**` dùng authenticated, không giới hạn riêng CUSTOMER vì yêu cầu chỉ cần đăng nhập. Backend suy ra chủ sở hữu từ principal và không nhận ID review của người khác ở endpoint `/me`.

## 6. Rating tổng hợp và transaction

- Nguồn đúng là AVG/COUNT/GROUP BY rating trên các review VISIBLE. Không trộn rating seed hiện có vào dữ liệu đánh giá mới hoặc tạo bình luận giả để giữ điểm cũ.
- Map `books.review_count` mặc định 0. Dùng `books.rating_average` làm cache của rating mới; migration tính lại từ review VISIBLE, sách không có review chuyển về 0 với count=0. Không tạo bảng backup rating riêng. Đây là chuyển đổi dữ liệu, không chỉ thêm bảng.
- Tạo/sửa/xóa/ẩn/khôi phục review và cập nhật cache sách trong **cùng transaction nghiệp vụ**; lỗi DB thì rollback cả hai. Cơ chế best effort của tracking không áp dụng cho review.
- Khóa dòng Book bằng PESSIMISTIC_WRITE trước khi thay review và tính lại AVG/COUNT; mọi đường mutation/moderation phải lấy khóa theo cùng thứ tự Book → Review. Nhờ vậy hai đánh giá đồng thời không ghi đè aggregate sai. Flush thay đổi review trước query aggregate; làm tròn average ở 2 chữ số.
- Bản đầu tính lại aggregate theo một book sau mỗi thay đổi, không tải cả danh sách review về Java. Index theo book/status hỗ trợ query. Không lưu boolean đã mua vào cache rating.
- CatalogMapper, BookResponse và frontend contracts/asBook phải bổ sung reviewCount xuyên suốt; sao hiển thị dựa vào average thực. Không tăng rating vì hành động có trọng số trong Tracking.md.

## 7. Cấu trúc và giao diện

Backend dự kiến: `entity/BookReview.java`, `repository/BookReviewRepository.java`, `dto/ReviewDtos.java`, `service/BookReviewService.java`, `controller/BookReviewController.java`, `controller/AdminReviewController.java`; bổ sung phương thức khóa Book ở BookRepository và batch xác minh ở repository phù hợp.

Frontend dự kiến: `features/reviews/reviewTypes.ts`, `reviewApi.ts`, `useBookReviews.ts`, `BookReviews.tsx`, `ReviewForm.tsx`. Gắn BookReviews dưới mô tả tại BookDetailPage, dùng TanStack Query và axiosClient hiện có.

- Hiển thị điểm trung bình, số đánh giá, phân bố 1–5 sao và danh sách có nhãn mua hàng, tên, thời gian.
- Guest thấy nút đăng nhập có return URL; tài khoản chưa mua vẫn thấy form bình thường.
- Form chọn 1–5 sao bằng Ant Design Rate và textarea đếm ký tự; có label, bàn phím, loading và lỗi cụ thể. Không render comment bằng dangerouslySetInnerHTML.
- Có review rồi thì hiển thị “Sửa đánh giá”/“Xóa đánh giá”, giữ nội dung khi request lỗi; review bị ẩn có thông báo riêng cho tác giả.
- Sau mutation invalidate review list/summary, review `/me`, book detail và catalog/search query liên quan; không reload cả trang. Query `/me` chứa accountId trong query key và được xóa khi logout/đổi tài khoản.

## 8. Các bước triển khai và điều kiện nghiệm thu

1. Chốt trạng thái giao hàng thực tế, kiểm tra các đường xóa Book/Account và đặt migration kế tiếp.
2. Chạy migration trên DB test, thêm entity/repository/DTO; kiểm chứng UNIQUE, CHECK, schema validate và index trên MariaDB.
3. Làm service CRUD, khóa Book, optimistic version và moderation trong transaction; test rollback và cập nhật aggregate đồng thời.
4. Làm query phân trang/tổng hợp, xác minh nhãn theo đơn đúng tài khoản và đúng sách; tránh N+1.
5. Nối security và controller; test Guest đọc được nhưng không ghi được, mọi tài khoản login ghi được dù chưa mua; `/me` không bị matcher public mở quyền.
6. Bổ sung reviewCount, cập nhật UI rating/card/detail và form. Test sửa/xóa, lỗi, dữ liệu rỗng và account switch.
7. Demo trên dữ liệu test: user A chưa mua viết review → nhãn chưa xác minh; đơn đúng sách của A giao thành công → nhãn đã mua; user B vẫn chưa xác minh. Không dùng dữ liệu tracking làm bằng chứng mua.

Checklist bắt buộc:

- [ ] Chưa mua vẫn đánh giá được sau login; không login chỉ đọc.
- [ ] Rating 0/6/số lẻ, comment trắng/quá dài bị chặn phía server.
- [ ] Hai request tạo đồng thời chỉ có một review; không sửa/xóa được review người khác.
- [ ] Đơn pending/hủy/sách khác/account khác/guest cùng email không gắn nhãn đã mua.
- [ ] Đơn DELIVERED đúng tài khoản và sách gắn nhãn; review có trước khi mua tự đổi nhãn khi đọc lại.
- [ ] Sửa/xóa/ẩn/khôi phục thay đổi đúng average/count/starCounts; review ẩn không xuất hiện công khai.
- [ ] Mutation đồng thời và DB lỗi không làm lệch cache rating; sửa version cũ trả 409.
- [ ] Không có review hiển thị “Chưa có đánh giá”; comment chứa HTML chỉ xuất hiện dưới dạng text.
- [ ] Test migration MariaDB riêng và test API H2; ghi rõ phần chưa chạy, không reset DB cửa hàng.

## 9. Quan hệ với tracking

Không thêm REVIEW_CREATED vào đợt tracking hiện tại vì chức năng review chưa được triển khai. Nếu cần sau này, chỉ ghi sau transaction review commit; tách khỏi business transaction và định nghĩa riêng hành vi sửa/xóa để tránh tăng điểm do spam. Trọng số kinh doanh chỉ là chỉ số quan sát, không quyết định rating hoặc nhãn đã mua.

## 10. Kết quả triển khai và điều chỉnh từ project thực tế

- Dùng bảng mới `book_reviews`; bảng `reviews` cũ trong database.sql được giữ nguyên, migration V4 chuyển các review cũ hợp lệ sang bảng mới. Sau chuyển đổi, API chỉ đọc/ghi book_reviews, không đồng bộ ngược vào reviews.
- `books.review_count` đã có trong schema SQL gốc, dù entity trước đây chưa map. V4 chỉ thêm nếu thiếu, rồi tính lại rating/count từ các review VISIBLE. Theo yêu cầu sau triển khai, đã bỏ bảng backup rating và phần tạo backup trong V4. Không giữ số điểm/lượt đánh giá nhập sẵn từ catalog làm số liệu đánh giá của website.
- Rating dùng INT thay vì TINYINT để khớp entity/Hibernate schema validate; CHECK vẫn giới hạn 1–5. FK/unique dùng tên riêng để không trùng constraint của bảng reviews cũ trong MariaDB.
- Có trang Admin `/admin/reviews` và API GET hàng đợi bên cạnh endpoint moderation. Moderation cũng kiểm tra version; dùng khóa Book → Review và isolation READ_COMMITTED để tính aggregate mới nhất sau khi chờ khóa.
- Đã nạp 25 review mẫu vào ecobook_db cho 10 sách, giữ 1 review cũ. Kết quả hiện tại: 26 review, mỗi sách được chọn có 2–3 review. Tài khoản mẫu BLOCKED, mật khẩu không thể đăng nhập; tên reviewer có nhãn dữ liệu mẫu, bình luận không có tiền tố.
- Có một đơn lịch sử mẫu `ORD-REVIEW-DEMO-V1` để minh họa nhãn đã mua của reviewer mẫu thứ nhất. Không thay đổi stock/soldQuantity hoặc phát sự kiện bán hàng cho đơn này. Đây là dữ liệu demo, không dùng trong báo cáo doanh thu thực tế.
- Chưa thêm tracking riêng cho review. Backend toàn bộ 53 pass/1 skip, frontend liên quan 31 pass; build thành công. Migration/seed được kiểm tra chạy lại không nhân đôi trên database MariaDB riêng; API runtime MariaDB và quyền Guest đã kiểm chứng qua HTTP. Chưa xác minh bố cục bằng trình duyệt vì trình duyệt tích hợp không kết nối được preview local.
