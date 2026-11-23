# Thiết kế quản trị EcoBook và cập nhật vector theo thao tác

Ngày: 2026-11-20. Trạng thái: người dùng đã duyệt thiết kế và yêu cầu tiếp tục lập kế hoạch triển khai.

Đã triển khai theo [kế hoạch Native](../plans/2026-11-20-admin-ai-vector.md), xem [kiểm chứng](../verification/2026-11-20-admin-ai-vector.md) để biết kết quả và giới hạn thực tế. Những phần dưới là thiết kế đã duyệt, không thay thế trạng thái triển khai trong báo cáo.

Đã qua builder check độc lập: không còn câu hỏi quan trọng để lập kế hoạch. Lượt kiểm tra chỉ dựa trên tài liệu, không xác minh database thật hoặc implementation.

## 1. Mục tiêu và quyết định đã chốt

Xây dựng giao diện Admin cho sách, tài khoản, đơn hàng và thông tin tích hợp AI, kế thừa UI EcoBook hiện tại. Bỏ việc quét toàn bộ danh mục để đồng bộ vector mỗi 60 giây. Sách ít thay đổi nên chỉ cập nhật vector sau thao tác ghi dữ liệu; nếu lỗi, Admin chủ động đồng bộ lại.

Các quyết định của người dùng:

- “Xóa” tài khoản là khóa; “xóa” sách là ngừng bán bằng trạng thái. Không xóa bản ghi.
- Không cấp hoặc thu hồi quyền Admin qua giao diện.
- Đơn hàng: chờ xác nhận → đã xác nhận → đang giao → hoàn tất; cho phép hủy trước khi giao, bắt buộc lý do, hoàn tồn kho đúng một lần.
- Mục Tích hợp AI chỉ hiển thị thông tin cấu hình, trạng thái chức năng và tình trạng vector; cho phép đồng bộ lại khi có vấn đề. Không sửa model, khóa API hoặc bật/tắt AI qua UI.
- Bỏ `refresh()` và lịch đồng bộ, không tự đối soát toàn bộ khi backend khởi động. Phương án kiểm tra khi khởi động trước đây đã được thay thế.
- Khi phát sinh nhu cầu bổ sung schema phải cung cấp script SQL riêng cho người dùng; không tự chạy script lên database của họ.

Không làm trong đợt này: quản lý khuyến mãi, CRUD danh mục/tác giả/NXB độc lập, quản lý vai trò, sửa mật khẩu khách, upload ảnh, xóa cứng, import/export hàng loạt, thanh toán online, đơn hoàn trả, bảng tác vụ bền, message broker hoặc lịch tự thử lại.

## 2. Cơ sở từ code hiện tại

- `SearchIndexService.refresh()` đọc mọi sách `ACTIVE`, đối chiếu UUID và `contentHash` trong `book_search_vectors_gemini`; chỉ embedding nội dung đổi, nhưng vẫn quét database mỗi 60 giây. ID vector được sinh xác định theo ID sách.
- `text()`/`hash()` đã biểu diễn tên, tác giả, NXB, thể loại và mô tả, giới hạn 1.500 code point. Giá, kho và ảnh không thuộc nội dung embedding. Dùng lại cách biểu diễn này.
- `SemanticSearchService` đang phụ thuộc `State(READY, count)` trong bộ nhớ; phải sửa cùng luồng đồng bộ, tránh trạng thái `INDEXING` mãi sau khi bỏ lịch chạy. Nó đã đọc sách ACTIVE/giá/kho mới nhất sau khi có kết quả vector.
- `BookService` chưa có API ghi. `Book` có `status` và optimistic `version`; database còn có cột bắt buộc `slug` chưa map trong entity. Thêm sách phải xử lý cột này.
- `Account` có `status`, `tokenVersion`; JWT filter đọc tài khoản mỗi request, chặn `BLOCKED` và so phiên bản token. Axios đã đăng xuất khi nhận `ACCOUNT_BLOCKED`/401.
- Đặt đơn đã trừ kho, tăng `soldQuantity`, tăng `promotions.usedCount`, lưu giá/tên sách tại thời điểm đặt và tạo lịch sử trạng thái. Schema mẫu dùng `PENDING`, `CONFIRMED`, `SHIPPING`, `DELIVERED`; không đổi tên các trạng thái lịch sử.
- Có sẵn `/api/admin/**` với quyền ADMIN, `AdminRoute`, trang analytics, Ant Design, Lucide, React Query, axiosClient, BookCover, định dạng tiền và token CSS xanh lá.
- `ddl-auto=validate`, SQL init tắt. `backend/database.sql` là script reset, không dùng để nâng cấp database đang có. Migration vector Gemini V2 đã tồn tại; không thay vector model cũ vào bảng Gemini.
- Không có `graphify-out/graph.json` tại lúc khảo sát, nên không chạy được truy vấn graph cho phiên này. Chưa truy cập database thật.

## 3. Các phương án và lựa chọn

| Phương án | Đánh đổi | Kết luận |
|---|---|---|
| Quét danh mục định kỳ | Có thể tự khắc phục sai lệch nhưng đọc DB khi không có thay đổi | Loại bỏ theo yêu cầu |
| Cập nhật theo thao tác + đối soát khi khởi động | Ít thành phần, tự sửa sai lệch sau restart nhưng vẫn có đợt quét startup | Đã thảo luận, sau đó được người dùng thay thế |
| Cập nhật theo thao tác + kiểm tra và đồng bộ lại trong Tích hợp AI | Không quét nền khi rảnh, Admin nhìn thấy vấn đề và chủ động sửa; lỗi có thể tồn tại đến khi Admin thử lại | Phương án hiện tại |
| Tác vụ bền trong database | Chịu restart/lỗi tốt hơn, nhưng thêm bảng và cơ chế phục hồi | Không chọn vì ưu tiên đơn giản |

Trong phương án hiện tại, xử lý embedding ở nền sau commit, thay vì bắt request lưu sách đợi Gemini. Đây là lựa chọn kỹ thuật của người thiết kế: giữ thao tác quản trị nhanh và tách kết quả lưu sách khỏi kết quả cập nhật AI. Công việc nằm trong bộ nhớ, không bảo đảm hoàn tất nếu tiến trình dừng; sai lệch được phát hiện qua dữ liệu DB tại mục Tích hợp AI.

## 4. Giao diện quản trị

Đề xuất của người thiết kế, chưa coi là lựa chọn riêng đã được người dùng duyệt: dùng điều hướng bên trái trên desktop; thu gọn thành điều hướng ngang có cuộn trên mobile. Menu: Sách, Tài khoản, Đơn hàng, Tích hợp AI, Thống kê. Giữ route analytics hiện tại và tái sử dụng nội dung.

Giữ màu `#064e3b`/`#047857`, nền `#fbfbfa`, font Plus Jakarta Sans và tiêu đề Playfair Display. Header quản trị gọn có Logo, tên Admin, liên kết về cửa hàng và đăng xuất. Không hiển thị hero mua sắm, giỏ hàng hoặc ChatWidget trong vùng Admin. Tập trung vào bảng có mật độ vừa phải, chữ rõ, đường phân cách nhẹ và một hành động chính; không thêm thẻ KPI trang trí.

Danh sách dùng tìm kiếm/lọc/phân trang phía server, trang mặc định 20 dòng, tối đa 100. Giữ tham số trang/lọc trong URL, đổi bộ lọc trở về trang đầu. Tận dụng React Query để invalidate dữ liệu sau mutation; không polling khi tab đóng. Hiển thị loading, empty, lỗi có thử lại, pending tránh bấm trùng. Dialog/form dùng component đang cài, hỗ trợ bàn phím, focus và nhãn rõ; badge có chữ, không chỉ có màu.

### 4.1. Sách — `/admin/books`

Bảng: ảnh bìa, tên/tác giả, giá, tồn kho, trạng thái và chỉnh sửa; tìm tên/tác giả, lọc ACTIVE/INACTIVE, thể loại. Form gồm title, categoryId, authorId, publisherId, price, originalPrice, stock, coverUrl, description, bestseller, newRelease và status. Hiển thị giá trị đang lưu, không reset các trường không chỉnh.

Quyết định phạm vi của người thiết kế: tác giả/NXB/thể loại chọn dữ liệu đã có, có thể tìm kiếm trong select; tác giả/NXB cho phép rỗng theo schema. Không tạo hoặc sửa tên đối tượng dùng chung trong form sách vì có thể ảnh hưởng embedding nhiều sách. Mockup dùng ô chữ để minh họa, bản triển khai sẽ dùng select theo ID.

Chỉ ngừng bán/kích hoạt lại, có xác nhận khi ngừng bán. Sách INACTIVE không xuất hiện ở catalog, gợi ý chatbot hoặc checkout; đơn đã đặt giữ nguyên snapshot. Sách ACTIVE hết kho vẫn có thể có vector và xuất hiện nếu người dùng không lọc còn hàng.

Validation: title không trắng, tối đa 500 ký tự; category tồn tại; author/publisher tồn tại nếu có; price > 0, originalPrice >= price, nằm trong DECIMAL(12,2); stock nguyên không âm trong miền INT; URL ảnh bắt buộc, chỉ HTTP(S), không tải ảnh qua backend; giới hạn description hợp lý theo DTO, đề xuất 20.000 ký tự. Không cho Admin sửa rating/soldQuantity. Sửa sách cần `version` đã đọc; cạnh tranh với checkout/đổi kho trả 409 và yêu cầu tải lại.

Map cột `slug` đang có; backend tự tạo slug từ tiêu đề và hậu tố UUID khi thêm, giới hạn 500 ký tự, giữ slug cũ khi sửa. Không thêm input slug hoặc sửa schema chỉ để né cột bắt buộc. Các cột `discount_rate`, `review_count`, `is_flash_sale`, `is_featured`, `created_at` đang có default sẽ giữ cách quản lý hiện tại; không dùng DTO update để ghi đè chúng.

Lưu sách trả kết quả nghiệp vụ thành công độc lập với AI. Hiển thị thông báo “Đã lưu sách; cập nhật tìm kiếm được xử lý riêng”, kèm đường dẫn Tích hợp AI nếu cần. Không báo lưu thất bại chỉ vì embedding lỗi.

### 4.2. Tài khoản — `/admin/accounts`

Chỉ quản lý CUSTOMER: tìm tên/email/điện thoại, lọc ACTIVE/BLOCKED, xem thông tin liên hệ và trạng thái, khóa/mở khóa có xác nhận. Không chỉnh hồ sơ khách, không trả passwordHash/tokenVersion trong DTO. Không hiển thị hành động khóa tài khoản ADMIN; backend từ chối cả request giả mạo nhắm vào ADMIN.

Khóa dùng transaction và khóa bản ghi tài khoản, đổi ACTIVE → BLOCKED và tăng tokenVersion đúng một lần. Mở khóa đổi về ACTIVE, không phục hồi token cũ. Request lặp lại trạng thái hiện tại không tăng tokenVersion thêm. Dùng cùng cơ chế khóa tài khoản với đặt đơn để tránh khóa và đặt đơn vượt nhau; request đã được xác thực từ trước có thể hoàn tất theo thứ tự giao dịch, request sau khi khóa sẽ bị chặn.

### 4.3. Đơn hàng — `/admin/orders`

Tìm mã đơn/người nhận, lọc trạng thái/khoảng ngày; sắp xếp mới nhất. Chi tiết có người nhận, điện thoại, email, địa chỉ, ghi chú, snapshot sản phẩm, tiền, trạng thái COD và lịch sử có người thực hiện/thời gian/lý do. Không sửa sản phẩm, giá, địa chỉ hoặc xóa đơn trong đợt này.

| Từ | Đến được phép | Tác dụng |
|---|---|---|
| PENDING | CONFIRMED hoặc CANCELLED | Xác nhận hoặc hủy |
| CONFIRMED | SHIPPING hoặc CANCELLED | Bàn giao vận chuyển hoặc hủy |
| SHIPPING | DELIVERED | Hoàn tất, COD chuyển PAID |
| DELIVERED / CANCELLED | Không có | Trạng thái kết thúc |

Lý do hủy bắt buộc 1–255 ký tự sau trim, vừa cột history.note. Ghi lịch sử và thay đổi trạng thái trong cùng transaction. Không hoàn tiền online; CANCELLED giữ UNPAID. Không hủy đơn đã PAID hoặc trạng thái giao không cho phép.

Khóa bản ghi đơn để tuần tự hóa các thao tác; request gửi expectedStatus cùng targetStatus. Nếu đơn đã đúng targetStatus thì trả kết quả hiện tại, không lặp side effect; nếu đã chuyển theo hướng khác hoặc expectedStatus sai thì trả 409. Mọi đường cập nhật phải qua service chung.

Khi hủy: khóa sách theo ID tăng dần, hoàn stock và giảm soldQuantity tương ứng; sau đó khóa promotion nếu có và giảm usedCount, không phụ thuộc mã đã hết hạn. Cùng thứ tự sách → promotion với đặt đơn. Cập nhật kho phải tăng version sách; không phát sự kiện embedding vì giá trị text không đổi. Nếu phát hiện số lượng/bộ đếm không thể hoàn hợp lệ thì rollback và trả lỗi, không âm thầm ép về 0. Khóa đơn bảo đảm việc hoàn kho/mã giảm giá chỉ xảy ra một lần khi bấm trùng hoặc hai Admin thao tác đồng thời.

### 4.4. Tích hợp AI — `/admin/ai`

Chỉ đọc cấu hình có hiệu lực của backend và cho phép đồng bộ dữ liệu vector. Không nhận model/API key từ browser, không trả giá trị khóa, không chỉnh cấu hình hay chạy “test kết nối” Gemini khi mở trang.

Hiển thị từng chức năng Chatbot và Tìm kiếm ngữ nghĩa: provider, tên model thực tế từ cấu hình/runtime, enabled, có đủ cấu hình hay không, thành phần được khởi tạo hay không. Semantic dùng `gemini-embedding-001`, 768 chiều, MariaDB. Chat model lấy từ cấu hình hiện hành, không hard-code chuỗi model của mockup vào UI.

Phân biệt “đã cấu hình” với kết quả hoạt động: kết quả gọi gần nhất có thể thành công/lỗi/chưa có kết quả trong phiên chạy này; không tuyên bố “đang kết nối” chỉ vì có key. Không bổ sung bảng lịch sử AI để lưu lần gọi. Nếu cần trạng thái lần gọi, ghi nhận từ lời gọi thật tại service hiện có, chỉ giữ thông tin an toàn trong bộ nhớ, không ghi prompt/chat/key vào dữ liệu quản trị. Reset trạng thái này khi restart được hiển thị rõ.

Khối vector gồm: tổng sách ACTIVE, tổng vector lưu trong bảng, số vector gắn với sách ACTIVE, số sách có vector đúng hash, thiếu vector, vector cũ, vector dư thuộc sách INACTIVE/không tồn tại, đang xử lý và lỗi lần đồng bộ gần nhất. Nhãn phải nói rõ các mẫu số, không lấy tổng số vector để khẳng định đã đồng bộ đủ.

Nút “Cập nhật thông tin” chỉ đọc DB và trạng thái trong bộ nhớ. Nút “Đồng bộ lại” bật khi có thiếu/cũ/dư hoặc lần đồng bộ thất bại; bị khóa khi đang đồng bộ hoặc semantic thiếu cấu hình/bảng vector không truy cập được. Khi hết chênh lệch, không còn lỗi và không chạy thì vô hiệu hóa với nhãn “Đã đồng bộ đầy đủ”. Có lý do khi bị vô hiệu hóa vì cấu hình.

Khi mở trang hoặc bấm cập nhật thông tin, thực hiện một lần đối chiếu catalog hiện tại và ID/hash vector, không đọc mảng embedding, không gọi Gemini. Tính theo nội dung từ cùng helper text/hash với lúc tạo vector. Ở quy mô hiện tại có thể đọc các trường sách ACTIVE cần hash và metadata vector; chỉ thực hiện theo yêu cầu Admin, không lịch nền. Khi đồng bộ đang chạy, UI có thể polling endpoint trạng thái nhẹ; không chạy đối chiếu toàn bộ mỗi nhịp polling. Đối chiếu lại một lần sau khi việc hoàn tất. Thời điểm kiểm tra và trạng thái đang xử lý phải được hiển thị để tránh coi snapshot là giao dịch tuyệt đối giữa hai bảng.

## 5. Luồng vector mới

### 5.1. Theo thao tác sách

Trong transaction lưu sách, so thay đổi status và text/hash cũ–mới. Sau commit thành công mới chuyển ID sách cho một bộ thực thi nền tuần tự dùng chung cho toàn bộ thao tác vector. Không gửi entity JPA hoặc nội dung cũ vào worker. Rollback không gửi tác vụ. Worker đọc snapshot DTO mới nhất trong transaction chỉ đọc ngắn, đóng transaction trước khi gọi Gemini.

| Thay đổi | Xử lý |
|---|---|
| Thêm ACTIVE hoặc INACTIVE → ACTIVE | Nếu thiếu/khác hash thì tạo và upsert theo documentId hiện có |
| Sửa nội dung embedding của ACTIVE | So hash, chỉ upsert khi khác |
| Chỉ sửa giá/kho/ảnh/cờ hiển thị | Không tạo tác vụ embedding |
| ACTIVE → INACTIVE | Xóa vector theo documentId; không gọi Gemini |
| Sửa nội dung sách vẫn INACTIVE | Không tạo vector; nếu phát hiện vector sót thì có thể gỡ |

Không giữ khóa sách hoặc transaction ghi DB trong khi gọi dịch vụ AI. Một bộ xử lý tuần tự cho cả đồng bộ thủ công và sự kiện CRUD tránh một vector bị ghi đè bởi hai tác vụ chạy song song. Nếu sách thay đổi trong lúc đang embedding, tác vụ của lần commit sau chạy sau và đọc lại trạng thái mới nhất; trước khi đánh dấu thành công đối chiếu lại status/hash hiện tại để không báo đồng bộ đủ cho bản cũ. Nếu tiến trình dừng trước khi xử lý lần tiếp theo, mục Tích hợp AI sẽ phát hiện hash cũ/mất vector khi được mở lại.

Giới hạn hàng đợi hữu hạn, không thêm message broker. Nếu không nhận được tác vụ hoặc xử lý lỗi, ghi nhận lỗi trong trạng thái quản trị và log an toàn; dữ liệu sách vẫn được lưu. Không tự chạy lịch thử lại.

Khi semantic bị tắt hoặc thiếu cấu hình, không tạo tác vụ embedding và không làm thao tác lưu sách thất bại. Sau khi cấu hình được bật lại, Admin dùng đối chiếu và đồng bộ thủ công để xử lý sai lệch tích lũy; không tự quét bù khi khởi động. Sách INACTIVE luôn bị lọc khỏi tìm kiếm kể cả khi vector chưa gỡ được.

### 5.2. Đồng bộ lại thủ công

POST đồng bộ chỉ nhận yêu cầu từ ADMIN, không nhận danh sách nội dung do browser gửi. Trả 202 để tránh timeout axios 20 giây; cho UI đọc tiến độ qua trạng thái nhẹ. Chỉ một lượt đồng bộ toàn bộ được nhận tại một thời điểm; request trùng nhận 409 kèm trạng thái đang chạy, không tạo lượt gọi Gemini trùng.

Tác vụ đối chiếu DB, lập danh sách thiếu/cũ/dư; xử lý theo dữ liệu mới nhất từng sách trên cùng worker. Giữ UUID, hash và batch tối đa 16 của luồng hiện tại khi phù hợp, nhưng không đòi gom batch nếu làm phức tạp việc xử lý cạnh tranh. Không xóa vector đang hợp lệ trước khi có embedding thay thế thành công.

Nếu lỗi provider, dừng phần tạo embedding còn lại để tránh gọi lặp vào dịch vụ đang lỗi; vẫn có thể gỡ vector dư vì không cần Gemini. Giữ các phần đã hoàn thành. Tác vụ kết thúc ERROR với kết quả rõ ràng và có thể bấm Thử lại; lần tiếp theo chỉ xử lý chênh lệch còn tồn tại. Không thử lại vô hạn, không tạo bảng task. Khi backend dừng, tiến độ/lỗi trong bộ nhớ mất; trạng thái kiểm tra mới được tái dựng từ dữ liệu catalog/vector lúc Admin mở trang.

### 5.3. Khởi động và tìm kiếm của khách

Không còn `refresh()`, annotation scheduler của index hoặc `refresh-ms`/`initial-delay-ms` cho index. Không bỏ `@EnableScheduling` dùng chung vì tracking/chat còn tác vụ riêng. Không gọi embedding, không quét catalog khi startup.

Khi semantic được bật và VectorStore sẵn sàng, tìm kiếm đọc số hàng vector hiện có từ DB để giới hạn topK, thay cho bộ đếm State chỉ được khởi tạo nhờ refresh. Không đối chiếu hash toàn catalog trên request tìm kiếm. Bảng rỗng trả danh sách rỗng; feature thiếu cấu hình/bảng không truy cập được hoặc provider tìm kiếm lỗi trả lỗi semantic hiện hành để UI chuyển sang tìm thông thường. Không giả định trạng thái INDEXING sau mỗi restart.

Trong lúc cập nhật hoặc một sách cập nhật lỗi, tiếp tục tìm trên các vector đang có, không chặn toàn bộ semantic bằng một cờ lỗi toàn cục. Luôn lọc lại ACTIVE/giá/kho từ database. Vector cũ có thể cho độ liên quan chưa mới, nhưng không hiển thị sách đã ngừng bán; Admin nhìn thấy chênh lệch và thử lại. Dữ liệu viết trực tiếp bằng SQL cũng chỉ được sửa sai lệch khi Admin chủ động kiểm tra/đồng bộ, đúng giới hạn phương án đã chọn.

Phạm vi triển khai ban đầu: một instance backend. Bộ thực thi/khóa tác vụ trong bộ nhớ không điều phối giữa nhiều instance; nếu triển khai nhiều instance phải thiết kế khóa phân tán hoặc tác vụ bền trước.

## 6. Hợp đồng API dự kiến

Toàn bộ endpoint quản trị nằm dưới `/api/admin/**`, dùng JWT ADMIN và giữ `X-Requested-With` cho request ghi; dùng lỗi ProblemDetail hiện có. Không mở rộng quyền ghi sang API công khai.

| Method | Endpoint | Nội dung |
|---|---|---|
| GET | `/api/admin/books` | Danh sách sách mọi trạng thái, lọc/phân trang; DTO riêng có status/version/ID quan hệ |
| GET | `/api/admin/books/{id}` | Chi tiết quản trị gồm các trường form |
| POST | `/api/admin/books` | Thêm sách, trả 201; AI xử lý sau commit |
| PUT | `/api/admin/books/{id}` | Sửa sách gồm status và expected version, trả 200 hoặc 409 |
| GET | `/api/admin/catalog-options` | Các thể loại/tác giả/NXB đang có, chỉ trường ID/tên |
| GET | `/api/admin/accounts` | CUSTOMER theo q/status/page/size |
| PUT | `/api/admin/accounts/{id}/status` | `{status: ACTIVE hoặc BLOCKED}` |
| GET | `/api/admin/orders` | Danh sách theo q/status/from/to/page/size |
| GET | `/api/admin/orders/{id}` | Thông tin đầy đủ và lịch sử |
| PUT | `/api/admin/orders/{id}/status` | `{expectedStatus, targetStatus, reason?}` |
| GET | `/api/admin/ai` | Cấu hình an toàn, trạng thái chức năng, đối chiếu vector theo yêu cầu |
| GET | `/api/admin/ai/vector-sync` | Trạng thái/tiến độ/lỗi trong bộ nhớ, không quét catalog |
| POST | `/api/admin/ai/vector-sync` | Bắt đầu đồng bộ chênh lệch, trả 202/409 |

Frontend không nhận JPA entity trực tiếp. DTO public hiện có giữ nguyên trừ phần semantic state nội bộ. Khoảng ngày hiểu theo Asia/Bangkok, from đầu ngày đến hết ngày to; kiểm tra from <= to, chuyển sang Instant để lọc createdAt. Sort ổn định theo createdAt DESC, id DESC; sách không có mapping createdAt có thể dùng id DESC hiện tại.

## 7. Database và script SQL

Theo schema trong repo, các cột cần cho phạm vi đã chốt đều đã có: books.status/version/slug, accounts.status/token_version, orders.status/payment_status và order_status_history. Không cần bảng outbox, bảng cấu hình AI hay cột “đã đồng bộ” riêng: nguồn xác định đồng bộ là metadata.contentHash và UUID trong bảng vector.

Vì người dùng cho biết database đang chạy có thể thiếu cột, khi lập kế hoạch/triển khai phải cung cấp script SQL nâng cấp riêng có phần kiểm tra `information_schema.columns` và kiểu/constraint trước thay đổi; bổ sung đúng cột còn thiếu, không giả định schema live trùng repo. Tối thiểu kiểm tra các cột nêu trên và sự tồn tại của bảng Gemini; nếu thiếu bảng Gemini dùng DDL V2 hiện có, không tái sử dụng bảng embedding model khác. Không in thông tin kết nối hoặc khóa trong script.

Không tự ý chuẩn hóa các giá trị status lạ hoặc đổi kiểu cột live mà chưa có kết quả kiểm tra. Giá trị sử dụng: books ACTIVE/INACTIVE; accounts ACTIVE/BLOCKED; orders PENDING/CONFIRMED/SHIPPING/DELIVERED/CANCELLED. Script phải chỉ rõ phần nào cần chạy và cách kiểm tra sau khi chạy, không DROP/TRUNCATE bảng nghiệp vụ hoặc chạy lại seed. Nếu bổ sung cột NOT NULL phải có default/backfill rõ ràng cho bản ghi cũ. Gửi nguyên script hoặc link file cho người dùng trước khi họ chạy. Không chạy migration tự động từ ứng dụng trong đợt này.

Nếu schema đã đủ, nói rõ không cần ALTER TABLE cho chức năng này; script kiểm tra vẫn hữu ích. Chỉ cập nhật baseline SQL/fixture thực sự bị thay đổi bởi implementation. Giữ dữ liệu và lịch sử cũ, không đổi DELIVERED thành COMPLETED.

## 8. Phạm vi thay đổi và kiểm chứng

Backend: controller/service/DTO quản trị mới; BookService/BookRepository và mapping slug; AccountRepository/Auth flow cho khóa; OrderService/OrderRepository/stock/promotion/history; SearchIndexService, SemanticSearchService và phần quan sát kết quả AI tối thiểu trong ChatService/embedding adapter; cấu hình semantic; SQL nâng cấp nếu cần. Dùng lại các mapper/repository/validation và lớp lỗi hiện tại.

Frontend: AdminLayout, route/navigation/header theo role và layout; trang sách/tài khoản/đơn hàng/AI, API/DTO/hooks; đổi thông báo AdminRoute đang chỉ nói “thống kê”; giữ analytics; không hiển thị thành phần mua sắm/chat trong layout Admin. Đổi form sách từ text tác giả/NXB của mockup sang select dữ liệu thật, bổ sung đủ trường quản trị. Không thêm thư viện.

Các kiểm chứng bắt buộc để lập kế hoạch:

1. Phân quyền: anonymous 401, CUSTOMER 403 cho mọi API quản trị; không sửa/khóa ADMIN qua request giả.
2. Thêm sách thực sự insert được với slug/ảnh/các cột NOT NULL; validation, update version cũ trả 409, không mất cập nhật kho checkout.
3. Khóa chặn token hiện tại, mở khóa không làm token cũ sống lại; thao tác lặp không tăng version thừa.
4. Chuyển đơn hợp lệ/sai bước, hủy có lý do; hủy đồng thời không hoàn kho/mã hai lần; rollback khi lỗi; snapshot và lịch sử giữ nguyên; DELIVERED ghi PAID.
5. Commit sách mới phát tác vụ vector; rollback không phát; sửa giá/kho không gọi embedding; ngừng bán gỡ vector; kích hoạt lại tạo vector.
6. Dùng lại ID/hash/text; đủ số lượng nhưng hash sai/ID sai vẫn báo chênh lệch; hash không đổi không gọi Gemini; không tải embedding array cho màn hình trạng thái.
7. Startup không quét catalog/call embedding; dữ liệu vector đã có vẫn tìm được sau restart; lỗi cập nhật một sách không khóa toàn bộ tìm kiếm; sách INACTIVE bị lọc.
8. Đồng bộ thủ công async trả sớm, không nhận job trùng, partial failure giữ phần thành công, thử lại chỉ xử lý chênh lệch; mutation khi embedding đang chạy không được báo đồng bộ đủ cho bản cũ.
9. UI: tìm/lọc/phân trang, form và xác nhận; lỗi/pending/keyboard; chỉ hiển thị cấu hình an toàn, không lộ khóa, nút đồng bộ đúng điều kiện và không polling khi rời trang.

Chạy các unit/integration test liên quan đang có, bổ sung test nghiệp vụ mới, typecheck/build frontend. Kiểm chứng MariaDB vector bằng integration test thật nếu môi trường có DB; phân biệt kiểm tra đã chạy và chưa chạy. Nếu có graph ở thời điểm sửa code, dùng graph query trước và chạy `graphify update .` sau thay đổi.

## 9. Những lựa chọn để người triển khai quyết định

Được tự chọn cách chia component/file/DTO cụ thể, cơ chế gọi worker một luồng và đồng bộ trạng thái trong bộ nhớ, cách cache option select, chi tiết padding/breakpoint, câu chữ thông báo và test fixtures. Không được tự thêm scheduler, startup full scan, thay model, chỉnh cấu hình AI trên UI hoặc bảng tác vụ bền.

Những mặc định cần người dùng xem lại khi duyệt tài liệu: điều hướng trái trên desktop; chỉ quản lý tài khoản CUSTOMER; tác giả/NXB chọn dữ liệu có sẵn; xử lý vector nền sau commit; chạy một backend instance. Đây là đề xuất kỹ thuật/phạm vi của người thiết kế, không gán thành yêu cầu đã được người dùng nói.

Sau khi tài liệu được duyệt, bước tiếp theo là dùng `superpowers:writing-plans` để lập kế hoạch thực hiện cụ thể. Chưa viết product code hoặc chạy SQL trong giai đoạn thiết kế.
