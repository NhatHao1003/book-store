# Gợi ý sách “Dành cho bạn”

## Cách dùng

Trên trang chủ, khung “Dành cho bạn” xuất hiện sau toàn bộ catalog (kể cả kết quả và phân trang) và trước banner cuối trang. Chọn **Chọn sở thích**, đánh dấu tối đa ba thể loại rồi **Lưu sở thích**. Có thể bỏ chọn hoặc xóa các lựa chọn trong cùng vùng; đóng mà không lưu sẽ bỏ bản nháp.

Sở thích được lưu trong trình duyệt dưới các khóa riêng cho `guest` và `account:<id>`. Không đồng bộ giữa thiết bị. Nếu localStorage bị chặn, lựa chọn vẫn được giữ trong state của trang hiện tại. Lỗi danh mục không xóa dữ liệu đã lưu; lỗi recommendation API hiển thị thông báo và nút thử lại.

## Cách xếp hạng

Mỗi sách ứng viên được chấm:

`10 × preferredCategoryMatch + 2 × categoryInteractionWeight + authorInteractionWeight`

BOOK_VIEW đóng góp 1 và CART_ADD đóng góp 3 cho mỗi sách nguồn; nhiều event trên cùng sách chỉ giữ trọng số lớn nhất. Nguồn là tối đa 100 sách khác nhau có tương tác mới nhất trong 30 ngày gần đây của đúng tài khoản. Sách nguồn không được đề xuất lại. Ứng viên phải ACTIVE và còn hàng; tối đa năm sách, không điền giả khi catalog không đủ.

Ví dụ từ fixture thiết kế: sách nguồn có trọng số 1 và 3 trong thể loại A, và 1 trong thể loại B; chọn B. Ứng viên B có trọng số thể loại 1/tác giả 3 đạt 15 điểm; ứng viên B khác đạt 12; ứng viên A/tác giả nguồn có trọng số 3 đạt 11. Sách không có điểm xếp sau. Hòa điểm lần lượt dùng bestseller, rating giảm dần và ID tăng dần. Lý do hiển thị ưu tiên thể loại yêu thích, cùng thể loại, cùng tác giả, rồi khám phá.

## Phạm vi và giới hạn

- Khách có thể chọn thể loại, nhưng không sử dụng lịch sử visitor. Khi tracking tắt, gợi ý vẫn hoạt động từ sở thích và khám phá.
- Tài khoản chỉ đọc BOOK_VIEW/CART_ADD của chính tài khoản trong 30 ngày; không đọc đơn hàng hoặc dữ liệu tài khoản khác.
- Giá, tồn kho, đặt hàng và tìm kiếm/catalog không thay đổi. Bộ lọc và query URL không được gửi vào API gợi ý.
- Không có AI, migration mới, profile lưu trên server hoặc cache dùng chung. `activity_events` phải được cài theo migration V3 hiện có để backend validate schema.
- Nếu đã xem/phần lớn catalog hết hàng hoặc ngừng bán, danh sách có thể ít hơn năm hoặc trống.

## Xác minh

- Tự động: backend `RecommendationApiTest` xác minh native query gộp event/max weight và giới hạn thời gian, quyền đọc công khai, header private/no-store, validation, độc lập với các tham số search, và match sở thích.
- Tự động: frontend kiểm tra serialize API, scope storage, sắp xếp query key, mapping `Book`, giới hạn lựa chọn, vị trí khung và tracking source CATALOG của BookCard.
- `npm.cmd run typecheck`, `npm.cmd run build` và nhóm test frontend liên quan đã chạy thành công. Maven test được chạy qua Maven cài sẵn trong cache của máy.
- Chưa xác minh với MariaDB thật hoặc kiểm tra thủ công trình duyệt/mobile; test backend dùng H2 và UI được kiểm tra bằng Vitest/jsdom.
