# Quản trị EcoBook

Đăng nhập ADMIN theo README và chọn **Quản trị cửa hàng**. `/admin` chuyển đến `/admin/books`. Backend kiểm tra ADMIN trên toàn bộ `/api/admin/**`.

| Màn hình | Thao tác |
|---|---|
| `/admin/books` | Tìm/lọc/phân trang, thêm/sửa, ngừng bán/kích hoạt lại |
| `/admin/categories` | Tìm tên/slug, thêm/sửa, xem số sách; chỉ xóa thể loại không có sách |
| `/admin/promotions` | Tìm/lọc/phân trang voucher, tạo/sửa voucher phần trăm có trần, bật/tắt |
| `/admin/accounts` | Tra cứu CUSTOMER, khóa/mở khóa; không xóa/đổi quyền |
| `/admin/orders` | Chi tiết, snapshot và lịch sử; xác nhận, giao, hoàn tất COD hoặc hủy trước khi giao |
| `/admin/ai` | Model/cấu hình/trạng thái AI, kiểm tra và đồng bộ lại vector |
| `/admin/analytics` | Thống kê hành vi hiện có |

## Sách và tài khoản

Ô **Tác giả** cho tìm trong danh sách (có thể gõ không dấu) hoặc chọn **Thêm tác giả “…”** khi chưa có tên chính xác. Thêm thành công tự chọn ID backend trả về, cập nhật danh sách và giữ dữ liệu sách đang nhập. Nếu lỗi, giữ tên để thử lại; lúc đang thêm tác giả chưa thể lưu/đóng form. NXB/thể loại vẫn chọn từ dữ liệu có sẵn.

`POST /api/admin/authors` nhận `{ "name": "Tên tác giả" }`, trả `{ "id": ..., "name": ... }` với HTTP 200 cho tác giả mới hoặc đã tồn tại. Chỉ ADMIN được gọi. Tên được chuẩn hóa Unicode NFC/khoảng trắng, so sánh không phân biệt hoa thường, giữ dấu; tối đa 255 ký tự sau chuẩn hóa. Slug duy nhất vốn có trong bảng `authors` ngăn hai request tạo cùng tên; dữ liệu/ID tác giả cũ giữ nguyên. Không cần migration mới. Tên trùng hoàn toàn được dùng lại; hai người cùng tên không được phân biệt qua form này vì chưa có luồng thông tin tác giả riêng.

Ảnh bìa dùng URL HTTP(S), không upload. Giá bán >0, giá bìa >= giá bán, kho nguyên không âm. Sửa sách cần version; lỗi 409 yêu cầu tải lại trước khi sửa tiếp để không ghi đè tồn kho.

Ngừng bán đặt INACTIVE, giữ dữ liệu và đơn cũ. Kích hoạt lại tạo yêu cầu vector. Khóa tài khoản đặt BLOCKED và thu hồi token; mở khóa yêu cầu đăng nhập phiên mới. Không quản lý vai trò hoặc khóa ADMIN qua UI.

## Thể loại

Tên/slug được trim, tối đa 150 ký tự và không được trùng theo quy tắc database.
Khi tạo, tên tiếng Việt gợi ý slug; admin vẫn có thể sửa. Đổi tên không tự đổi slug.
Số sách gồm cả sách ngừng bán; chỉ xóa sau xác nhận khi không có sách liên kết.
Đổi tên giữ ID/liên kết sách và yêu cầu cập nhật chỉ mục sau commit. Nếu embedding lỗi,
tên vẫn lưu; kiểm tra và đồng bộ lại tại `/admin/ai`. URL lọc tên cũ sẽ bỏ riêng bộ lọc
thể loại sau khi danh sách mới tải thành công, giữ từ khóa và bộ lọc khác.

Trước nâng cấp backend, làm preflight → backup → V9 → kiểm tra schema theo
[README](README.md#quản-lý-thể-loại-và-nâng-cấp-v9). Không dùng các script reset để nâng cấp.

## Voucher và bộ chọn cho Customer

- Voucher mới chỉ loại phần trăm: mã 1–50 ký tự chữ/số ASCII, `_` hoặc `-` (chuẩn hóa in hoa),
  tên, phần trăm lớn hơn 0 đến 100 (tối đa 2 số lẻ), đơn sách tối thiểu, trần giảm bắt buộc,
  giới hạn lượt, thời gian và bật/tắt. Tiền VND là số nguyên; khoảng hợp lệ `startAt <= now < endAt`.
- Form nhập/hiển thị theo **giờ Việt Nam**; API dùng ISO timestamp có offset và lưu UTC.
  Ví dụ 09:00 ngày 01/12/2026 gửi `2026-12-01T02:00:00Z`.
- Không đổi mã sau tạo hoặc sửa số lượt đã dùng. Không đặt giới hạn thấp hơn lượt đã dùng.
  Không xóa voucher; dừng bằng bật/tắt. Voucher FIXED cũ (gồm ECO50K) chỉ xem/bật/tắt,
  không chuyển loại hoặc reset dữ liệu. Voucher PERCENT cũ thiếu trần phải bổ sung khi sửa điều kiện.
- Customer mở **Chọn voucher** tại giỏ hoặc checkout; vẫn nhập/bỏ mã thủ công được.
  Voucher chưa đạt mức tối thiểu hoặc hết lượt bị làm mờ, có lý do và không chọn được.
  Chọn voucher khác chỉ thay mã cũ sau khi server xác nhận thành công. Guest/admin không được chọn.
- Xem/chọn không giữ lượt. Một đơn dùng một voucher; lượt tăng khi tạo đơn, gồm SePay UNPAID,
  webhook PAID không tăng lần nữa. Hủy hợp lệ hoàn lượt đúng một lần.
  Sửa/tắt voucher không đổi tiền hoặc QR của đơn đã tạo.
- Chỉ tiền sách được giảm. Ví dụ voucher 10%, đơn tối thiểu 200.000đ, trần 50.000đ:
  giỏ 150.000đ chưa đủ; giỏ 250.000đ giảm 25.000đ; giỏ 600.000đ giảm 50.000đ.
  Phí giao hàng tính riêng; SePay vẫn từ chối đơn tổng bằng 0.

Nếu voucher hết hiệu lực khi đặt hàng và server từ chối rõ ràng, giỏ/danh sách voucher được tải lại,
giữ thông tin nhận hàng và yêu cầu xác nhận lại trước yêu cầu mới. Nếu mất kết nối hoặc kết quả chưa rõ,
giữ nguyên key/payload yêu cầu cũ và dùng phục hồi checkout; kiểm tra lịch sử trước khi đặt lại.

API quản trị: `GET/POST /api/admin/promotions`, `GET/PUT /api/admin/promotions/{id}`,
`PUT /api/admin/promotions/{id}/status` với body `{"active":false}`. Customer dùng
`GET /api/promotions/available` theo giỏ DB hiện tại; không truyền tổng tiền hoặc accountId để quyết định giảm giá.
Các API này yêu cầu JWT đúng quyền; không ghi token/secret vào tài liệu hoặc SQL.

## Đơn COD

`PENDING → CONFIRMED → SHIPPING → DELIVERED` (hoàn tất ghi PAID).

Chỉ PENDING/CONFIRMED và UNPAID được hủy. Lý do 1–255 ký tự; CANCELLED giữ UNPAID. Cùng transaction hoàn stock, giảm soldQuantity và hoàn lượt promotion đúng một lần khi bấm trùng hoặc hai Admin thao tác đồng thời. Không sửa giá/sản phẩm/địa chỉ hoặc chuyển lùi trạng thái.

## AI

Trang chỉ đọc cấu hình, không nhập key/đổi model. “Đã cấu hình” nói về backend; kết quả gần nhất dựa trên lời gọi thật, có thể chưa có trong phiên hiện tại.

Vector cần đồng bộ khi thiếu/cũ/dư. **Đồng bộ lại** chỉ xử lý phần lệch; lỗi có **Thử lại**, giữ phần đã thành công. Xem [luồng ngữ nghĩa](SEMANTIC_SEARCH.md) để đọc code theo thứ tự.

## SQL trên database đang dùng

Chạy [admin-schema-check.sql](scripts/admin-schema-check.sql) để kiểm tra cột/kiểu/default/constraint và các cột thiếu. Script chỉ đọc. Nếu status chưa tồn tại, bỏ qua các SELECT trạng thái cuối script và gửi kết quả thiếu cột để soạn migration.

Schema trong repo đã có books.slug/status/version, accounts.status/token_version và các cột đơn hàng; không cần cột sync mới. Nếu thiếu riêng bảng Gemini trên MariaDB hỗ trợ VECTOR, dùng [V2__gemini_search_vectors.sql](src/main/resources/db/migration/V2__gemini_search_vectors.sql). Không copy vector model khác vào bảng này.

Database thật chưa được kiểm chứng trong phiên triển khai. Chỉ bổ sung cột khi đã xác nhận thiếu, gửi script nâng cấp riêng có default/backfill trước khi người dùng chạy. Không chạy `database.sql` vì đó là script reset.
