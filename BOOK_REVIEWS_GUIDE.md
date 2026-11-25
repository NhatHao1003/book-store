# Đánh giá sách — hướng dẫn sử dụng và bàn giao

Cập nhật 24/11/2026. Chức năng đã triển khai theo [BookReviews.md](BookReviews.md). Cài mới hoặc nâng cấp cả tracking/review: xem [README.md](README.md).

## Sử dụng

1. Khởi động lại backend từ IntelliJ/Maven để nạp entity và API mới; chạy frontend như bình thường.
2. Mở `/books/1`, xuống phần **Đánh giá cuốn sách** dưới giới thiệu sách. Có điểm trung bình, số lượt, phân bố 1–5 sao, bình luận và nhãn xác minh mua.
3. Đăng nhập bằng tài khoản thật của bạn để chọn sao và viết bình luận. Không cần mua sách trước. Mỗi tài khoản được một review/sách; có thể sửa hoặc xóa review của mình.
4. Nhãn **Đã mua tại cửa hàng** chỉ xuất hiện khi tài khoản có đơn DELIVERED chứa đúng sách. Nhãn **Chưa xác minh mua tại cửa hàng** vẫn cho phép viết review và đóng góp rating như bình thường.
5. Admin mở mục **Kiểm duyệt đánh giá** trên Header hoặc `/admin/reviews`. Có thể lọc trạng thái, ẩn/khôi phục và nhập lý do. Review bị ẩn không hiện công khai và không đóng góp vào rating. Tác giả sửa review bị ẩn không tự công khai lại.

Không có mật khẩu mặc định cho reviewer mẫu. Các tài khoản mẫu bị khóa; hãy đăng ký tài khoản mới hoặc dùng tài khoản đang có để thử viết review.

## Database hiện tại và setup máy khác

**Đã chạy V4 và nạp sample trên MariaDB local `ecobook_db`.** Bảng ứng dụng sử dụng là **`book_reviews`**, không phải bảng `reviews` cũ. Bảng cũ được giữ để bảo toàn dữ liệu lịch sử. Rating/count được tính từ các review VISIBLE; bảng backup rating đã được bỏ theo yêu cầu và V4 không còn tạo lại bảng này.

Máy khác cần chuẩn bị schema trước khi chạy backend có entity mới; project chưa tự chạy Flyway. Không chạy lại database.sql vì đó là script reset.

1. Trên DB đã có schema nghiệp vụ, chạy `backend/src/main/resources/db/migration/V4__book_reviews.sql`. V3 tracking vẫn cần có theo setup hiện tại của project.
2. Nếu muốn dữ liệu minh họa, chạy riêng `backend/src/main/resources/db/seed/book_reviews_demo.sql` sau V4. Seed là lựa chọn cho môi trường demo, không được tự chạy lúc startup.
3. Restart backend/frontend. BookResponse có thêm reviewCount; card và chi tiết hiển thị số liệu thật.

PowerShell helper từ thư mục backend:

```powershell
# Thử trên DB riêng được tạo mới; không copy tài khoản/đơn thật
.\tools\setup-book-reviews.ps1 -VerifyOnTestDatabase

# Áp dụng V4 + dữ liệu mẫu vào DB local được chọn trong .env/environment
.\tools\setup-book-reviews.ps1 -Apply
```

Helper chỉ chấp nhận host localhost/127.0.0.1/::1. Đường dẫn MariaDB CLI có thể truyền bằng `-MariaDbClient`. Đọc DB_URL/DB_USERNAME/DB_PASSWORD từ .env và environment, không từ application.properties; nếu cấu hình override khác, hãy đặt environment đúng DB muốn dùng hoặc chạy SQL trực tiếp trên DB đã chọn. Mật khẩu không được in hoặc đưa vào command-line args.

Migration giữ review cũ hợp lệ, không thay thế review mới đã có. Seed kiểm tra cả ID và tiêu đề sách trước khi thêm, giữ review của người dùng hiện có và không tạo trùng cặp account/book khi chạy lại. File migration nên được áp dụng một lần theo quy trình version của môi trường. Tránh chạy seed đồng thời với người dùng đang chỉnh sửa review.

## Bộ dữ liệu mẫu đã nạp

25 review mới, 3 reviewer mẫu và 1 đơn lịch sử mẫu chứa 10 sách. Reviewer thứ nhất có nhãn đã mua; hai reviewer còn lại chưa xác minh mua. Tên hiển thị là Minh Anh, Quang Huy, Thu Hà, không có hậu tố “(dữ liệu mẫu)”; bình luận không có tiền tố. Các tài khoản vẫn được nhận diện bằng email review-demo.*@sample.invalid và bị khóa. Bản seed cũ có thể làm sạch bình luận bằng `backend/src/main/resources/db/seed/remove_review_demo_prefix.sql` và tên bằng `backend/src/main/resources/db/seed/remove_review_demo_name_suffix.sql`. Chạy lại seed mới cũng sửa hậu tố tên trên đúng ba tài khoản khóa này. Đơn `ORD-REVIEW-DEMO-V1` chỉ phục vụ demo, không thay đổi tồn kho/số đã bán và không phát tracking tạo đơn; cần loại khỏi báo cáo doanh thu nếu xây báo cáo đơn hàng sau này.

| ID | Sách | Review hiện tại | Rating |
|---:|---|---:|---:|
| 1 | Tâm Lý Học Về Tiền | 3 | 4,33 |
| 2 | Storytelling With Data | 2 | 4,50 |
| 4 | Dạy Con Làm Giàu — Tập 1 | 2 | 3,00 |
| 9 | Người Giàu Có Nhất Thành Babylon | 2 | 4,50 |
| 16 | Cô Bé Hàng Xóm Và Bốn Viên Kẹo | 2 | 3,50 |
| 28 | Không Gia Đình | 3 | 4,00 |
| 30 | 7 Thói Quen Hiệu Quả | 3 | 3,67 |
| 42 | Nghệ Thuật Tinh Tế Của Việc Đếch Quan Tâm | 3 | 2,67 |
| 58 | Bộ Sách Quiz! Khoa Học Kì Thú | 3 | 4,00 |
| 84 | Hai số phận (bìa cứng) | 3 | 4,00 |

Sách 1 có thêm một review lịch sử được chuyển từ bảng reviews, nên tổng hiện tại là 26. Các review mới có điểm 1–5, gồm cảm nhận tích cực, trung lập, phê bình và gợi ý nhóm độc giả phù hợp. Những số liệu trên là kết quả sau seed; sẽ thay đổi khi có review mới hoặc kiểm duyệt.

## API và bảo vệ dữ liệu

| Endpoint | Quyền / hành vi |
|---|---|
| GET `/api/books/{id}/reviews?page=0&size=10` | Public, review VISIBLE, summary và phân trang; size tối đa 50 |
| GET `/api/books/{id}/reviews/me` | Đăng nhập, review của chính tài khoản; 204 nếu chưa có |
| POST `/api/books/{id}/reviews` | Đăng nhập, `{rating, comment}`; 201, trùng 409 |
| PUT `/api/books/{id}/reviews/me` | Đăng nhập, `{rating, comment, version}`; version cũ 409 |
| DELETE `/api/books/{id}/reviews/me` | Đăng nhập, chỉ xóa review của chính mình |
| GET `/api/admin/reviews?status=HIDDEN` | ADMIN, hàng đợi phân trang; bỏ status để xem tất cả |
| PUT `/api/admin/reviews/{id}/moderation` | ADMIN, `{status, reason, version}` |

Mọi mutation giữ header X-Requested-With theo cơ chế hiện tại. Identity lấy từ principal Long của JWT; không tin accountId, tên hoặc verifiedPurchase client gửi. Public DTO không lộ email, accountId, orderId. Comment được render như text, không chèn HTML. Rating phải là số nguyên 1–5, comment sau trim không rỗng và tối đa 2.000 ký tự.

Thao tác review và cập nhật cache books.rating_average/review_count cùng transaction. Mọi mutation khóa Book trước Review để tránh mất aggregate khi đồng thời; unique bảo vệ một review/account/book, version chống ghi đè bản sửa cũ. Nhãn mua được query theo đúng account/book và DELIVERED, không nối đơn guest qua email; batch query trên trang tránh N+1.

Frontend dùng TanStack Query, invalidate review/own-review/detail/catalog sau mutation. Query review cá nhân chứa account ID; AuthBootstrap hủy và dọn cache cũ khi đổi tài khoản/logout. Login từ review quay về trang sách qua return URL được whitelist.

## Kiểm chứng đã chạy

- **Backend toàn bộ:** 54 test được chạy, 53 pass, 1 skip, 0 lỗi. Test skip là MariaDbVectorIntegrationTest có điều kiện, không phải review.
- **BookReviewApiTest:** 10 test pass, gồm Guest/public, non-buyer, giả identity, validation/số sao lẻ, ownership, stale version, nhãn đơn giao đúng sách/account, moderation, concurrent duplicate/different reviewers, rollback và pagination.
- **Frontend liên quan:** 31 test pass: BookReviews 7, BookDetailPage 5, BookCardTracking 3, contracts 2, GuestCheckout 5, HeaderScroll 8, useCatalog 1.
- **Production build:** TypeScript và Vite pass. Còn cảnh báo bundle lớn/annotation từ dependency Zod như trước.
- **MariaDB 13.0.2:** migration và seed chạy trên DB kiểm tra `ecobook_reviews_check_20261123_220216`, chạy lại không thêm trùng; giữ review cũ, 25 review mẫu, 10 review mẫu được xác minh mua, 0 aggregate lệch. DB kiểm tra được giữ lại để đối chiếu.
- **DB project ecobook_db:** V4 và seed áp dụng thành công; 26 review và 0 aggregate lệch.
- **Runtime:** backend với ddl-auto=validate khởi động thành công trên MariaDB. HTTP `/api/books/1/reviews` và `/api/books/1` cùng trả count=3/rating=4.33; list có 2 nhãn đã mua và 1 chưa xác minh. Guest `/reviews/me` trả 401. Vite trả HTTP 200.
- Chưa xác minh layout bằng trình duyệt: in-app browser không kết nối được preview localhost dù HTTP từ máy kiểm tra trả 200. Giao diện tạo/sửa/xóa/kiểm duyệt đã kiểm chứng bằng React Testing Library; không tuyên bố đã demo trình duyệt end-to-end.

Lần chạy backend sandbox ban đầu bị chặn loopback của thư viện HTTP; chạy lại ngoài sandbox đã pass toàn bộ. Maven dùng Java 21, Byte Buddy agent nạp trực tiếp để tránh lỗi self-attach của Mockito trên Windows; không đổi JDK hệ thống/pom.xml. Logs ở backend/target/review-full-backend-tests.log và frontend review test/build logs.
