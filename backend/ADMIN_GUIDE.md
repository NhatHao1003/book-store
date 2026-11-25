# Quản trị EcoBook

Đăng nhập ADMIN theo README và chọn **Quản trị cửa hàng**. `/admin` chuyển đến `/admin/books`. Backend kiểm tra ADMIN trên toàn bộ `/api/admin/**`.

| Màn hình | Thao tác |
|---|---|
| `/admin/books` | Tìm/lọc/phân trang, thêm/sửa, ngừng bán/kích hoạt lại |
| `/admin/accounts` | Tra cứu CUSTOMER, khóa/mở khóa; không xóa/đổi quyền |
| `/admin/orders` | Chi tiết, snapshot và lịch sử; xác nhận, giao, hoàn tất COD hoặc hủy trước khi giao |
| `/admin/ai` | Model/cấu hình/trạng thái AI, kiểm tra và đồng bộ lại vector |
| `/admin/analytics` | Thống kê hành vi hiện có |

## Sách và tài khoản

Chọn tác giả/NXB/thể loại từ dữ liệu có sẵn. Ảnh bìa dùng URL HTTP(S), không upload. Giá bán >0, giá bìa >= giá bán, kho nguyên không âm. Sửa sách cần version; lỗi 409 yêu cầu tải lại trước khi sửa tiếp để không ghi đè tồn kho.

Ngừng bán đặt INACTIVE, giữ dữ liệu và đơn cũ. Kích hoạt lại tạo yêu cầu vector. Khóa tài khoản đặt BLOCKED và thu hồi token; mở khóa yêu cầu đăng nhập phiên mới. Không quản lý vai trò hoặc khóa ADMIN qua UI.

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
