# Kiểm chứng user tracking

## Cập nhật 23/11/2026 — chat và trọng số

Đã nối CHAT_MESSAGE từ ChatService và RECOMMENDATION_CLICK từ link sách trong ChatWidget; có chính sách trọng số v1 và bảng điểm dashboard. Đợt này không thêm migration, không chạy DDL hoặc ghi dữ liệu trên MariaDB của nhóm.

### Kiểm tra backend

22/22 test pass, không lỗi/skip, dùng JDK 21 và Maven đi kèm IntelliJ:

| Bộ test | Kết quả | Nội dung |
|---|---|---|
| ChatTrackingTest | 5 pass | Identity server, không phát search từ tool, provider lỗi vẫn tính tin tiếp nhận, quota/busy không đếm, disabled và lỗi tracking không chặn chat |
| ChatControllerTest | 4 pass | Header bắt buộc, message trắng/quá dài bị chặn, response hợp lệ |
| TrackingApiTest | 7 pass | Regression API/aggregate/quota/retention, click CHAT deduplicate, trọng số đủ sáu loại và khoảng ngày rỗng |
| TrackingServiceTest | 2 pass | Disabled không ghi; DB lỗi rollback transaction riêng |
| CommerceApiTest | 4 pass | Regression checkout, retry idempotent và rollback |

Fixture trọng số: mỗi event có 1 lượt → 22 điểm; thêm một ORDER_CREATED trong kỳ → 32 điểm; event ngoài kỳ bị loại; kỳ không có dữ liệu → 0. Các số đếm gốc vẫn đúng.

Lệnh Maven dùng `-Dtest=ChatTrackingTest,ChatControllerTest,TrackingApiTest,TrackingServiceTest,CommerceApiTest`. Lần đầu gặp lỗi Windows pipe khi Mockito tự attach agent, đã dừng và chạy lại với `-DargLine=-javaagent:C:/Users/ASUS/.m2/repository/net/bytebuddy/byte-buddy-agent/1.17.8/byte-buddy-agent-1.17.8.jar`; lần chạy lại BUILD SUCCESS. Không đổi cấu hình Java hệ thống hoặc pom.xml. Log ở `backend/target/tracking-chat-verification.log`.

### Kiểm tra frontend

- 14/14 test pass trong BookCardTracking, AnalyticsPage, trackEvent và BookDetailPage.
- Kiểm tra click ảnh/tên, UUID mới theo thao tác, nguồn CHAT khi vào chi tiết, click chuột giữa, không tính chuột phải/thêm giỏ/catalog thành recommendation, hiển thị trọng số và hồi quy lượt xem/refetch.
- `npm run build` pass, bao gồm TypeScript. Có cảnh báo chunk JS lớn và annotation từ Zod; không làm build thất bại.
- Không chạy lại toàn bộ suite frontend; các lỗi HomePage được ghi trong kết quả lịch sử bên dưới không được xem là đã sửa.

### Giới hạn kiểm chứng

Chưa demo end-to-end bằng trình duyệt với chatbot Gemini thật và database MariaDB của nhóm. H2/mock không chứng minh chất lượng câu trả lời AI, vận chuyển cookie trên môi trường triển khai hoặc tương thích mọi hành vi MariaDB. Tracking mặc định tắt; phải có bảng V3 và bật TRACKING_ENABLED theo hướng dẫn trước khi xem dữ liệu thật.

Kế hoạch review/rating ở [BookReviews.md](BookReviews.md) mới là tài liệu, chưa triển khai API/UI hoặc migration đánh giá sách.

## Kết quả lịch sử 13/11/2026

Ngày: 13/11/2026 (Asia/Bangkok).

## Kết quả đã chạy

| Kiểm tra | Kết quả |
|---|---|
| Maven toàn bộ backend | 32 test, 31 pass, 1 skip, 0 lỗi |
| TrackingApiTest | 5/5 pass: cookie, identity, public events, quyền, aggregate UTC+7, quota, retention, giỏ và event đơn trùng |
| TrackingServiceTest | 2/2 pass: disabled và DB lỗi được rollback riêng |
| CommerceApiTest | 4/4 pass: có kiểm tra một ORDER_CREATED sau checkout retry và không có event sau rollback |
| Frontend các file tracking/dashboard, BookDetailPage, HeaderScroll | 18/18 pass |
| Frontend production build | Pass; có cảnh báo chunk lớn và annotation từ thư viện Zod |
| TypeScript sau thay đổi cuối | Pass (`tsc --noEmit`) |

Maven chạy bằng JDK 21/Maven đi kèm IntelliJ. File output cũ trong `backend/target` có thuộc tính ReadOnly; đã bỏ thuộc tính này trong thư mục build để Maven ghi lại. Không thay đổi cấu hình JDK hệ thống.

Test H2 dùng kết nối timezone UTC để mô phỏng cột thời gian UTC của MariaDB. Fixture kiểm tra chính xác hai phía mốc 17:00 UTC (00:00 UTC+7); không bỏ kiểm tra sự kiện sát mốc cuối.

Lần chạy frontend toàn bộ có 4 test trong `HomePage.test.tsx` timeout hoặc không tìm thấy phần tử sau timeout; các file tracking pass. File HomePage và CatalogFilters không bị sửa trong phần triển khai này. Kết quả kiểm tra riêng lại catalog được cập nhật bên dưới.

Chạy riêng `HomePage.test.tsx` với một worker và không chạy song song file: 7 pass, 4 fail (timeout hoặc không tìm thấy phần tử sau timeout). Chưa khắc phục các test bộ lọc catalog này; không tuyên bố toàn bộ suite frontend đã pass. Các test này mock BookCard và không chạy Header/tracking.

## Chưa kiểm chứng trên môi trường nhóm

- Chưa chạy migration V3 hoặc ghi/xóa trên database MariaDB của nhóm.
- Chưa chạy end-to-end bằng trình duyệt với MariaDB và tài khoản thực tế của nhóm.
- Test MariaDB vector có điều kiện của dự án được skip khi không cấu hình database test riêng; H2 không chứng minh mọi khác biệt SQL/collation trên MariaDB.
- Chat chưa tồn tại, nên chưa có luồng ghi CHAT_MESSAGE/RECOMMENDATION_CLICK từ giao diện thật.

## Quyết định triển khai

- Bám theo Tracking.md về semantics, bảo vệ server events, transaction riêng, visitor, retention, quota và quyền Admin.
- Dùng date input HTML + SVG có bảng dữ liệu thay cho dependency DatePicker/Recharts mới.
- Mặc định tracking tắt; bật `TRACKING_ENABLED=true` sau khi tạo bảng. Bảng vẫn bắt buộc với Hibernate validate.
- Không thay đổi schema sách, giỏ, đơn, tài khoản hoặc dữ liệu search vectors.
- Không đưa tracking vào nguồn đối soát doanh thu và không tạo dữ liệu chat mẫu trong ứng dụng.
- Không commit vì workspace hiện tại không có thư mục `.git`.

Hướng dẫn setup, giải thích từng luồng, kịch bản demo 5–7 phút và lời thuyết trình: [USER_TRACKING_GUIDE.md](USER_TRACKING_GUIDE.md).
