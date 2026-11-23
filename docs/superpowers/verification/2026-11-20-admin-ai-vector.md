# Kiểm chứng triển khai EcoBook Admin / AI

Ngày 2026-11-20. Thực hiện Native, áp dụng ponytail full. Không thêm dependency, không chạy SQL hoặc gọi Gemini thật.

## Kết quả cuối

| Kiểm tra | Kết quả |
|---|---|
| Toàn bộ test backend | 68 PASS, 0 FAIL, 1 SKIP (MariaDB vector opt-in chưa có DB test) |
| Toàn bộ test frontend | 14 file, 46 PASS, 0 FAIL |
| `npm --prefix frontend run typecheck` | PASS |
| Bundle kiểm tra frontend | PASS, 3.281 module; không minify |
| `git diff --check` | PASS |
| Database thật / Gemini thật | Không chạy |
| Ảnh chụp/kiểm thử browser thật | Chưa chạy được do quyền môi trường |
| `graphify update .` | Không chạy được: chưa có CLI `graphify`, cũng chưa có graphify-out/graph.json |
| Commit / worktree | Không thực hiện: Git metadata không cho ghi index.lock |

## Cách chạy trong môi trường bị giới hạn

Maven clean test-compile offline hoạt động, nhưng Surefire thiếu jar trong cache chỉ đọc (`surefire-api:3.5.5` và các dependency liên quan). Vì không được ghi cache toàn cục hoặc tải dependency, test được chạy trực tiếp bằng **JUnit Jupiter engine hiện có** với chính classpath test do Maven tính. Không thay plugin/version/dependency của pom.xml. Runner đặt trong `.superpowers/sdd/2026-11-20-admin-ai-vector/`, chỉ là công cụ scratch của phiên này.

Lệnh Vitest/Vite chuẩn bị chặn do esbuild không spawn được tiến trình (`EPERM`). Dùng config scratch: TypeScript.transpileModule từ dependency đã cài, worker threads, preserveSymlinks và setup tương thích localStorage/matchMedia của Node 26/jsdom. Toàn bộ file test của project vẫn được chạy; không đổi vite.config.ts hoặc npm scripts của project.

Bundle kiểm tra dùng cùng source với TypeScript đã typecheck, Rollup/Vite và Tailwind hiện có; hạ JSX bằng TypeScript, thay các define production trong plugin scratch, target esnext và không minify. Kết quả này xác nhận liên kết module/CSS/asset trong điều kiện sandbox, **không được ghi là lệnh build chuẩn đã pass**. Trên môi trường bình thường, chạy lại `npm run build` để kiểm chứng bước esbuild/minify chuẩn.

Các log chi tiết của phiên nằm trong scratch: `tests.log`, `frontend-full-final.log`, `typecheck-final.log`, `build-sandbox-final.log`. Không đưa config scratch hoặc dữ liệu mô phỏng vào source sản phẩm.

## Các tình huống nghiệp vụ đã kiểm tra

- Thêm sách sinh slug; sửa theo version; ngừng bán ẩn khỏi API public; phân quyền và validation.
- Không chấp nhận stock thiếu/null/lẻ, không âm thầm ghi về 0 hoặc cắt phần thập phân. Cờ hiển thị bắt buộc khi PUT đầy đủ.
- Khóa tài khoản chặn token ngay, lặp khóa chỉ tăng tokenVersion một lần; mở khóa không khôi phục token cũ; không khóa ADMIN.
- Chuyển đơn theo luồng COD, DELIVERED ghi PAID; dữ liệu lịch sử có actor null vẫn đọc được.
- Hai lệnh hủy đồng thời hoàn kho/lượt promotion một lần; hủy cạnh tranh checkout không sai stock/sold/usedCount; bộ đếm không hợp lệ rollback toàn bộ.
- Rollback lưu sách không gửi yêu cầu vector; commit mới nhận sự kiện; thay giá/kho/ảnh không phát công việc embedding.
- Không quét catalog/call embedding trong constructor/startup; search dùng vector đã lưu và lọc ACTIVE từ DB.
- Đủ số lượng nhưng sai UUID/hash/bookId vẫn báo lệch; không xóa vector cũ trước khi embedding thay thế thành công.
- Sau provider call đọc lại sách, không báo thành công cho nội dung/status đã cũ.
- Đồng bộ manual không nạp lại từng sách đang đúng, không nhận lượt trùng, giữ phần thành công khi lỗi, retry bỏ qua phần đã đúng.
- Queue bị từ chối không làm thao tác lưu sách đã commit biến thành lỗi; không có retry định kỳ.
- API thông tin AI không gọi provider hoặc trả key; API tiến độ nhẹ không inspect catalog.
- UI quản trị dùng guard; xác nhận khóa/hủy; đơn đã giao không còn hành động hủy; refetch do cạnh tranh cũng gỡ form hủy.
- Nút đồng bộ bật với nội dung cũ dù count bằng nhau; không auto POST; chỉ đọc tiến độ khi có việc và dừng khi unmount.
- Các test public catalog/checkout/cart/header/tracking có sẵn vẫn pass.

## Review độc lập và xử lý

Một reviewer độc lập (gpt-6.2-astra) rà soát diff và source mới, chỉ đọc, không triển khai task. Ba lỗi quan trọng được tái hiện bằng test RED trước khi sửa: Jackson ngầm ép kiểu stock, thiếu đối chiếu metadata.bookId và thiếu đọc lại sách sau provider call. Sau sửa, toàn bộ suite nêu trên GREEN.

Các sửa nhỏ cùng lượt: chỉ lookup lại candidate thiếu/cũ trong manual sync; gỡ form hủy khi trạng thái mới không cho hủy; tránh refetch đơn trùng và invalidate cache chi tiết sách khi hoàn kho; script preflight trả cả CHECK clause. Không yêu cầu reviewer xác nhận lại; các fix được kiểm chứng bằng test và một lần toàn suite sau sửa. Reviewer không xác minh DB/Gemini/browser thật.

## Điều chỉnh so với cách chia file trong kế hoạch

- Listener sau commit nằm ngay trong SearchIndexService, không thêm lớp chuyển tiếp BookIndexListener.
- Danh sách sách dùng lại BookDetail để tránh DTO gần trùng; DTO public giữ nguyên.
- Hai repository tác giả/NXB tối thiểu được thêm vì trước đó repo chưa có chúng.
- Kiểm tra lock/cạnh tranh đơn được gộp vào AdminOrderApiTest; BookIndexListenerTest ở package admin tái sử dụng fixture API. Không thêm test riêng chỉ để kiểm tra map trạng thái AI trong bộ nhớ.
- Bảng/form native theo phong cách hiện có; Modal/Select Ant Design phụ trách focus, bàn phím và tìm option. Không thêm framework CRUD.
- Không cần cột sync hoặc bảng task. Script SQL bàn giao là preflight đọc-only; ALTER bổ sung chỉ được soạn theo schema thật còn thiếu.

## Giới hạn bàn giao

Giữ toàn bộ thay đổi ở checkout hiện tại nhánh `temp`; không merge/push/commit và không tạo worktree khác. Git metadata chỉ đọc nên giữ ledger/logs scratch để không mất bằng chứng; `.superpowers/` vẫn bị ignore.

Chưa kiểm chứng MariaDB live, chất lượng/kết nối Gemini thực, giao diện 390px/1440px trong browser thật hoặc build chuẩn có esbuild. Lệnh Start-Process Chrome headless bị hệ thống xét duyệt từ chối (`blocked by policy`); chạy Chrome trực tiếp với sandbox cũng thất bại vì quyền IPC. Có test DOM/typecheck/bundle, không có claim E2E browser.

Một backend instance, queue trong RAM, không phục hồi việc tự động sau restart. Dữ liệu đã lưu được giữ; Admin dùng Tích hợp AI để kiểm tra/đồng bộ phần lệch. Hướng dẫn dùng: [ADMIN_GUIDE.md](../../../backend/ADMIN_GUIDE.md); luồng code: [SEMANTIC_SEARCH.md](../../../backend/SEMANTIC_SEARCH.md); SQL: [admin-schema-check.sql](../../../backend/scripts/admin-schema-check.sql).
