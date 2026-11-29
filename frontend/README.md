# EcoBook frontend — API mode

React + TypeScript + Vite. Frontend gọi Spring Boot API, không fallback sang catalog/checkout mô phỏng.

## Quản trị

ADMIN vào `/admin` hoặc chọn **Quản trị cửa hàng** sau đăng nhập. Khu vực này có sách, tài khoản CUSTOMER, đơn hàng, tích hợp AI và analytics; dùng layout riêng không có giỏ hàng/chatbot. Mã nằm trong `src/features/admin/`, kế thừa màu/font EcoBook và dùng Ant Design cho dialog/select.

Các bảng tìm/lọc/phân trang phía server, tham số nằm trong URL. Sách dùng version để chống ghi đè; tài khoản chỉ khóa/mở khóa; đơn COD đi theo trạng thái hợp lệ và lưu lịch sử. Trang AI chỉ đọc thông tin, không sửa model/key, có **Đồng bộ lại/Thử lại** khi vector thiếu/cũ/dư. Chỉ đọc tiến độ định kỳ khi đang chạy, không gọi Gemini lúc mở trang.

Trong form thêm/sửa sách, ô **Tác giả** hỗ trợ tìm kiếm và **Thêm tác giả “Tên vừa nhập”**. Backend dùng lại tác giả đã có hoặc tạo mới; giao diện tự chọn kết quả và giữ dữ liệu sách. Nếu thêm lỗi, tên vẫn còn để thử lại; đang thêm tác giả thì chặn lưu/đóng form. NXB vẫn chọn từ danh sách có sẵn.

Khung Admin giữ header và menu độc lập với vùng nội dung cuộn. Các trang Sách, Thể loại, Tài khoản, Đơn hàng, Khuyến mãi và Kiểm duyệt giữ công cụ phía trên, phân trang phía dưới; chỉ vùng danh sách cuộn và mỗi trang tối đa 15 bản ghi. Tiêu đề cột đứng yên trong bảng; đổi trang/bộ lọc đưa danh sách về đầu. Trên màn hình nhỏ, menu chuyển thành thanh ngang, công cụ giới hạn nửa chiều cao vùng nội dung và có thể cuộn nếu cần. Bảng ngày trong thống kê và sách trong chi tiết đơn cũng chia 15 dòng/trang; phân trang này không thay tổng tiền đơn hoặc dữ liệu biểu đồ.

Xem [hướng dẫn sử dụng và SQL](../backend/ADMIN_GUIDE.md) và [luồng ngữ nghĩa đơn giản](../backend/SEMANTIC_SEARCH.md). Không có scheduler hoặc startup full scan cho vector. Backend luôn kiểm tra ADMIN; frontend guard không thay thế phân quyền.

## Ant Design và Tailwind CSS

Ant Design 5 cung cấp component tương tác, thông báo và xác nhận thao tác. Tailwind CSS 3.4.19 qua PostCSS quản lý các bố cục chính, khoảng cách, màu sắc và responsive. Phiên bản 3.4 được chọn vì đã có sẵn trong môi trường cục bộ để cài và kiểm chứng offline khi npm registry bị chặn.

- `tailwind.config.js`: tiền tố `tw-`, màu EcoBook và breakpoint. Preflight tắt để giữ style nền hiện tại và hạn chế ảnh hưởng Ant Design.
- `postcss.config.js`: đăng ký plugin Tailwind; Vite xử lý CSS khi dev/build, không dùng CDN.
- `src/styles.css`: nạp các layer Tailwind; kiểu dùng lại được gom bằng `@apply` trong `@layer components`. CSS còn lại xử lý minh họa bìa, hiệu ứng và chi tiết thiết kế riêng.
- Utility viết trực tiếp trong JSX cho bố cục trang. Giữ nguyên các mốc responsive cũ; `tablet:`, `mobile:`, `compact:` và `below-*:` trong cấu hình là điều kiện **max-width**; `sm:`, `md:`, `lg:` và `wide:` là **min-width**.

Class dài được viết thành template nhiều dòng. Luôn viết đầy đủ tên class; không ghép tên động vì Tailwind cần đọc class từ source. Với kiểu dùng nhiều lần, ưu tiên component dùng lại hoặc nhóm `@apply` để tránh lặp class dài.

Tài liệu chính thức: [Tailwind 3 với Vite](https://v3.tailwindcss.com/docs/guides/vite), [prefix và cấu hình](https://v3.tailwindcss.com/docs/configuration), [Preflight](https://v3.tailwindcss.com/docs/preflight).

## Định dạng code

Dùng Prettier với cấu hình trong `.prettierrc.json`: thụt lề 2 dấu cách, độ dài dòng mục tiêu 80 ký tự, mỗi thuộc tính JSX một dòng khi có nhiều thuộc tính. Mỗi câu lệnh và thuộc tính CSS đặt trên dòng riêng; dùng dòng trống giữa các khối khai báo/hàm độc lập.

Trong VS Code, chọn **Prettier - Code formatter** rồi dùng **Format Document** khi sửa code. Bật **Format On Save** nếu muốn tự định dạng khi lưu. Khi đã cài Prettier trong môi trường phát triển, có thể kiểm tra bằng lệnh sau từ thư mục `frontend`:

~~~powershell
npx prettier --check "src/**/*.{ts,tsx,css}" vite.config.ts tailwind.config.js postcss.config.js index.html tsconfig.json .prettierrc.json
~~~

## Chạy

Từ thư mục frontend:

~~~powershell
npm.cmd install
npm.cmd run dev
~~~

Cần bật backend với database đã khởi tạo và chạy V3/V4 trước; xem [hướng dẫn chạy chung](../README.md). Chỉ dùng `backend/database.sql` khi chuẩn bị database mới có thể reset, không chạy lại trên dữ liệu cần giữ. Vite proxy /api và /files tới http://localhost:8082; có thể đổi bằng API_PROXY_TARGET trong frontend/.env.local. Axios withCredentials=true gửi JSESSIONID; header Bearer lấy từ auth Redux. TanStack Query quản lý server state; không lưu giỏ trong localStorage. Chỉ token đăng nhập được lưu localStorage.

Luồng: duyệt/tìm/lọc/sắp xếp catalog phân trang server → thêm giỏ → đăng ký/đăng nhập Customer → checkout → nhập người nhận và xác nhận → đặt COD → đọc lại đơn thật bằng API. Admin không được đặt hàng. Giỏ giữ qua reload/login, bị hủy khi logout hoặc hết session; giá/tồn và tổng đều do server xác định. Không tự fallback mô phỏng khi backend lỗi.

Request đọc giỏ dùng tín hiệu hủy của TanStack Query. Trước đăng nhập/đăng ký, frontend hủy request đọc giỏ Guest còn chạy; sau đó đợi tải lại giỏ thành công mới chuyển trang. Nút thêm giỏ chờ session ban đầu tải xong. Điều này tránh request cũ tạo lại cookie giỏ rỗng quanh thời điểm server đổi session ID. Cơ chế hủy request theo [hướng dẫn TanStack Query](https://tanstack.com/query/latest/docs/framework/react/guides/query-cancellation).

Routes: /, /cart, /login, /register, /checkout, /checkout/success?order={id}. Trang thành công gọi GET /api/orders/{id} và yêu cầu tài khoản sở hữu đơn. Tài khoản mẫu lịch sử trong SQL bị khóa; hãy đăng ký tài khoản mới để thử.

Ô tìm kiếm hỗ trợ nhập tên/tác giả hoặc mô tả nhu cầu; q tối đa 500 ký tự. Keyword và semantic là hai chế độ độc lập, không tự fallback. Nhấn tìm lại cùng câu sẽ làm mới query; đổi sort giữ q và reset page. Message trong kết quả lấy từ metadata `search` của API. Semantic dùng Spring AI + Gemini + MariaDB Vector; cấu hình xem [backend/README.md](../backend/README.md). Frontend chỉ gọi API catalog, không gọi trực tiếp provider hoặc giữ khóa AI. Trang chủ mặc định `sort=featured`, xếp sách nổi bật theo tương tác/đơn trong 30 ngày; công thức và hướng dẫn review/rating nằm ở [README chung](../README.md).

Header chính và thanh điều hướng được ghim khi cuộn. Gửi form tìm kiếm bằng nút hoặc Enter sẽ cuộn tới catalog, kể cả tìm lại cùng câu. Chiều cao header được đo để bù vị trí anchor trên desktop/mobile; cuộn mượt tôn trọng thiết lập giảm chuyển động của người dùng. Dải thông báo trên header cuộn bình thường.

Header dùng bố cục compact: logo nhỏ, ẩn tagline/nhãn giỏ phụ, padding thấp và nav một hàng có thể cuộn ngang. Chữ input giữ 16px, control cao tối thiểu 44px. Style compact được scope `.site-header` để logo footer giữ nguyên.

Home có khung “Dành cho bạn” bên dưới toàn bộ danh mục/kết quả và phân trang, trước reading banner. Module tại `src/features/recommendations` có query key/API riêng, lưu tối đa ba thể loại trong localStorage theo scope guest/tài khoản và dùng lại BookCard; khung không nhận bộ lọc URL. Logout thành công hủy và xóa riêng cache gợi ý. Xem [hướng dẫn gợi ý](../docs/RECOMMENDATIONS_GUIDE.md).

Mã seed ECO10 giảm 10% (tối đa 30.000₫) từ 150.000₫; SACH20K giảm 20.000₫ từ 200.000₫. Mọi validation/promotion/tổng tiền chính thức được thực hiện tại server, không mã hóa ưu đãi trong UI.

~~~powershell
npm.cmd run typecheck
npm.cmd test
npm.cmd run build
~~~

`package-lock.json` lưu phiên bản dependency để cài đặt nhất quán. Build có thể cảnh báo annotation từ Zod và kích thước chunk; kết quả build không thay thế kiểm tra luồng backend hoặc kiểm tra trực quan trình duyệt.

## Tìm kiếm hai chế độ

Theo plan gốc, chỉ triển khai search. Header có Switch “Tìm theo nhu cầu” ngay dưới ô nhập: tắt là keyword, bật là semantic. Chuyển Switch giữ nội dung, không submit; bấm Tìm/Enter mới gửi. Placeholder thay đổi theo chế độ. Keyword phân trang SQL, 15 sách/trang, sort và lọc; semantic top 20 theo độ phù hợp, không sort/paginator. Bộ lọc thể loại/giá/kho dùng chung.

Code API/types/query của search nằm frontend/src/features/search. useCatalog giữ useCategories/useBookDetail và re-export useSearch dưới tên useBooks cho màn hình đang dùng. Axios/mapper BookCard dùng chung; không thêm state Redux cho search.

URL lưu mode/q/filter; query key của semantic bỏ page/size/sort, keyword giữ chúng. Semantic lỗi có nút chuyển keyword theo lựa chọn người dùng, giữ q/filter. Key Google chỉ backend, không có biến VITE key. Backend setup xem backend/README.md và V2 migration.

Giữ hành vi gõ/focus/xóa không tự cuộn, submit mới cuộn catalog; offset header chỉ trên anchor, không scroll-padding toàn trang. Cụm ô tìm/Switch dùng toàn hàng dưới logo/giỏ trên tablet/mobile; CSS input header chỉ áp dụng input trực tiếp.

## Bộ lọc catalog

Giữ danh mục ở đầu trang, bỏ dãy button thể loại lặp lại trong vùng kết quả. Một nút Bộ lọc mở Drawer bên phải (tối đa 440px, toàn chiều ngang trên màn hình hẹp), có danh sách chọn thể loại, preset/ô giá tiền Việt và sách còn hàng. Footer cố định Xóa tất cả/Xem kết quả; chọn nháp, đóng để hủy, chỉ Xem kết quả mới áp dụng. Bên ngoài hiển thị số điều kiện và tag để gỡ nhanh. Mọi thao tác giữ q/mode, reset page khi áp dụng.

Ô tìm kiếm keyword và nội dung embedding cùng tra tên sách, tác giả, thể loại, nhà xuất bản và mô tả. Switch tìm theo nhu cầu và hai mode độc lập giữ nguyên.
