# Tìm kiếm ngữ nghĩa: luồng xử lý và giải thích từng file

Tài liệu mô tả code hiện tại: SearchIndexService xử lý chỉ mục, VectorSyncProgress giữ tiến độ, thống kê và đồng bộ toàn bộ dùng chung logic đối chiếu. Phần đầu là tổng quan; các mục đánh số phía sau giải thích từng file, phương thức, cấu trúc dữ liệu và kiểm thử. Đường dẫn `src/...` tính từ thư mục backend.

Có hai việc riêng: **cập nhật vector** và **tìm sách bằng vector**. Không scheduler đồng bộ, không quét catalog khi khởi động.

## Cập nhật khi sách thay đổi

```mermaid
sequenceDiagram
    actor Admin
    participant Books as BookService
    participant Index as SearchIndexService
    participant AI as GeminiEmbeddingModel
    participant DB as MariaDB
    Admin->>Books: Thêm / sửa / ngừng bán
    Books->>DB: Lưu sách trong transaction
    Books-->>Index: BookChanged(ID), nhận sau commit
    Books-->>Admin: Đã lưu sách
    Index->>DB: Đọc nội dung hiện tại của đúng sách
    alt ACTIVE và thiếu vector / khác hash
        Index->>AI: Tạo embedding
        AI-->>Index: Vector 768 chiều
        Index->>DB: Upsert theo UUID cố định
    else INACTIVE
        Index->>DB: Gỡ vector, không gọi Gemini
    else Hash không đổi
        Note over Index: Không gọi AI
    end
```

1. `BookService.create/update` phát `BookChanged` khi status/nội dung embedding thay đổi. Chỉ sửa giá/kho/ảnh/cờ hiển thị không phát yêu cầu embedding.
2. `SearchIndexService.onBookChanged` nhận sau commit và đưa ID vào worker một luồng `bookVectorExecutor`. Rollback không cập nhật vector.
3. `synchronizeBook` đọc bản mới nhất, đóng transaction đọc trước khi gọi AI. UUID cố định giúp upsert không tạo bản sao.
4. `text/hash/documentId` dùng chung cho tạo và kiểm tra: tên sách, tác giả, NXB, thể loại, mô tả; tối đa 1.500 code point. Vector chỉ được coi đúng khi cả UUID, hash và metadata.bookId đều khớp.
5. `GeminiEmbeddingModel` chuyển văn bản thành vector, kiểm tra 768 chiều, chuẩn hóa L2. Không quản lý sách hoặc chạy lịch.

Cùng một worker xử lý sự kiện sách và đồng bộ thủ công để tránh các lần ghi vượt nhau. Sau lời gọi Gemini, worker đọc lại trạng thái/hash sách trước khi báo thành công. Nếu sách đã đổi, tác vụ báo cần xử lý lại; sự kiện mới sẽ chạy sau, hoặc Admin bấm Thử lại nếu sửa trực tiếp bằng SQL.

## Admin kiểm tra và đồng bộ lại

- `GET /api/admin/ai`: cấu hình an toàn, đối chiếu ID/hash trong DB. Không đọc mảng embedding hoặc gọi Gemini. Số lượng bằng nhau vẫn có thể sai ID hoặc cũ nội dung.
- `POST /api/admin/ai/vector-sync`: trả **202**, xử lý nền phần thiếu/cũ/dư. Lượt trùng trả **409**.
- `GET /api/admin/ai/vector-sync`: tiến độ trong bộ nhớ, không quét catalog. UI chỉ theo dõi định kỳ khi có việc đang chạy.

Lỗi provider dừng phần tạo embedding còn lại, giữ phần thành công và vẫn có thể gỡ vector dư. Không tự thử lại. Admin bấm **Thử lại** sau khi khắc phục; vector đúng hash được bỏ qua.

## Khách tìm sách

```text
SearchController → SearchService → SemanticSearchService
  → đếm vector trong DB
  → VectorStore.similaritySearch(câu hỏi, topK = số vector)
  → đọc lại sách ACTIVE, giá/kho mới nhất và bộ lọc
  → xếp theo similarity, lấy tối đa 20 sách (chatbot: 5)
```

Không đối chiếu hash toàn catalog trong request tìm kiếm. Bảng rỗng trả items rỗng, không chờ INDEXING sau restart. Sách INACTIVE bị lọc ngay cả khi vector chưa gỡ được. Keyword là luồng riêng, không gọi embedding hoặc tự đổi mode khi AI lỗi.

## Giới hạn được chọn

- Một instance backend, queue tối đa 100 việc; không broker hoặc bảng tác vụ.
- Việc chưa chạy có thể mất khi backend dừng. Vector đã lưu còn nguyên; Admin mở Tích hợp AI để kiểm tra/đồng bộ phần lệch.
- Kết quả AI gần nhất trong RAM, đặt lại khi restart. “Đã cấu hình” không phải phép thử kết nối Google.
- Ghi SQL trực tiếp không phát sự kiện; sau đó dùng kiểm tra/đồng bộ thủ công.
- topK toàn chỉ mục phù hợp catalog nhỏ hiện tại. Catalog lớn/nhiều instance cần thiết kế lại truy vấn và điều phối worker.
- Model embedding khác cần bảng/index riêng và tạo lại vector; không trộn với vector cũ.

## 1. Các khái niệm và bản đồ file

| Khái niệm | Ý nghĩa trong ứng dụng |
| --- | --- |
| Catalog | Dữ liệu Book trong DB; nguồn chính xác cho trạng thái bán, giá và kho |
| Văn bản đại diện | Chuỗi do SearchIndexService.text tạo từ nội dung sách |
| Embedding | Mảng 768 số thực biểu diễn ý nghĩa, do Gemini tạo |
| Content hash | SHA-256 dùng phát hiện nội dung thay đổi, không phải vector |
| Metadata | JSON bookId/title/contentHash đi cùng document |
| Document ID | UUID xác định từ ID sách, ổn định qua các lần cập nhật |

Ví dụ “sách giúp quản lý chi tiêu cho người mới”: keyword so khớp chuỗi trong các trường; semantic biến câu hỏi thành vector rồi tìm sách có vector gần nghĩa. Gemini ở đây tạo số, không tự sinh danh sách sách hoặc giá bán.

| File | Trách nhiệm |
| --- | --- |
| [SearchDtos.java](src/main/java/com/bookstore/search/SearchDtos.java) | Request, response và validation |
| [SearchController.java](src/main/java/com/bookstore/search/SearchController.java) | Chọn mode cho GET /api/books |
| [SearchService.java](src/main/java/com/bookstore/search/SearchService.java) | Keyword SQL và chuyển yêu cầu semantic |
| [SemanticSearchService.java](src/main/java/com/bookstore/search/SemanticSearchService.java) | Tìm vector, lọc catalog, xếp hạng |
| [SearchConfiguration.java](src/main/java/com/bookstore/search/SearchConfiguration.java) | Client, model, store và worker |
| [GeminiEmbeddingModel.java](src/main/java/com/bookstore/search/GeminiEmbeddingModel.java) | Gọi Google và chuẩn hóa vector |
| [SearchIndexService.java](src/main/java/com/bookstore/search/SearchIndexService.java) | Text/hash/ID, kiểm tra và đồng bộ chỉ mục |
| [VectorSyncProgress.java](src/main/java/com/bookstore/search/VectorSyncProgress.java) | Trạng thái, bộ đếm và chặn lượt đồng bộ thủ công trùng |
| [BookChanged.java](src/main/java/com/bookstore/search/BookChanged.java) | Sự kiện cập nhật theo ID sách |
| [BookService.java](src/main/java/com/bookstore/service/BookService.java) | Lưu sách, quyết định phát sự kiện |
| [BookSpecification.java](src/main/java/com/bookstore/repository/BookSpecification.java) | Bộ lọc SQL dùng chung |
| [BookRepository.java](src/main/java/com/bookstore/repository/BookRepository.java) | Đọc sách và quan hệ |
| [CatalogMapper.java](src/main/java/com/bookstore/mapper/CatalogMapper.java) | Entity sang DTO |
| [AdminAiController.java](src/main/java/com/bookstore/controller/AdminAiController.java) | Kiểm tra và đồng bộ thủ công |
| [AiStatusService.java](src/main/java/com/bookstore/ai/AiStatusService.java) | Kết quả AI gần nhất trong RAM |
| [BookTools.java](src/main/java/com/bookstore/chat/BookTools.java) | Chatbot dùng lại semantic |

Thứ tự đọc: controller → DTO → SearchService → SemanticSearchService → cấu hình/model → SearchIndexService → sự kiện sách và Admin.

## 2. SearchConfiguration.java

Class @Configuration khai báo các bean. `proxyBeanMethods=false` phù hợp vì dependency được truyền bằng tham số, không cần gọi chéo các phương thức bean qua proxy.

### VECTOR_TABLE

Hằng `book_search_vectors_gemini` dùng chung trong store và SQL của SearchIndexService. Bảng riêng tránh trộn vector model cũ dù cùng số chiều.

### bookVectorExecutor()

Tạo ThreadPoolTaskExecutor: core/max đều 1, queue tối đa 100 tác vụ, prefix `book-vector-`. Sự kiện và manual dùng chung worker nên tác vụ đã nhận chạy tuần tự trong một backend. Một manual toàn catalog chỉ chiếm một tác vụ. Queue đầy có thể từ chối submit mới; không có broker/bảng tác vụ để khôi phục sau restart.

### embeddingModel(properties, status, apiKey)

Chỉ xét tạo khi app.search.semantic.enabled=true. Key trống thì trả null. Nếu có key: tạo HTTP client connect timeout 2 giây, không theo redirect; read timeout theo properties; RestClient dùng base URL Google và header x-goog-api-key; trả GeminiEmbeddingModel.

Không gọi Google khi tạo bean. Có key/bean không chứng minh kết nối hoặc key hợp lệ.

### vectorStore(jdbc, models)

ObjectProvider lấy model tùy chọn; không có thì trả null. Có thì tạo MariaDBVectorStore với VECTOR_TABLE, 768 chiều, COSINE, initializeSchema=false và schemaValidation=false. Vì vậy phải chuẩn bị bảng trước; khởi tạo bean không tự tạo hoặc xác nhận đầy đủ schema.

### Properties và compact constructor

| Trường | Mặc định | Điều kiện |
| --- | --- | --- |
| enabled | false | Cờ bật tính năng |
| minSimilarity | 0.45 | Hữu hạn, trong [0, 1] |
| timeoutSeconds | 15 | Trong [1, 120] |

Sai điều kiện ném IllegalArgumentException. @EnableScheduling có trên class nhưng luồng đồng bộ không có @Scheduled; không có lịch tự quét chỉ mục.

## 3. GeminiEmbeddingModel.java

Class triển khai EmbeddingModel của Spring AI. MODEL hiện là `models/gemini-embedding-001`. VectorStore dùng interface này; adapter chịu trách nhiệm HTTP Google.

### Constructor(client, status)

Giữ RestClient và AiStatusService, không truy vấn catalog/gọi AI ngay.

### getEmbeddingContent(document)

Trả document.getText(); không tự ghép metadata vào nội dung gửi model.

### embed(Document document)

Lấy text, tạo EmbeddingRequest một phần tử, gọi call(), lấy float[] đầu tiên. Đây là đường document.

### embed(String query)

Gọi embedTexts với một text và RETRIEVAL_QUERY, lấy vector đầu tiên. Đây là đường câu hỏi.

### call(EmbeddingRequest request)

Gọi embedTexts(request.getInstructions(), RETRIEVAL_DOCUMENT). VectorStore.add dùng đường batch này cho sách. QUERY và DOCUMENT phục vụ hai vai trò; không nên gộp task type chỉ vì đều nhận chuỗi.

### embedTexts(texts, taskType)

1. Danh sách trống trả EmbeddingResponse rỗng, không gọi mạng.
2. Mỗi text được bọc với model, content.parts[].text, taskType, outputDimensionality=768.
3. POST `/v1beta/models/gemini-embedding-001:batchEmbedContents`.
4. Kiểm tra response, danh sách embeddings khác null và đủ số lượng đầu vào.
5. Chuẩn hóa từng vector, tạo Embedding(vector, index), giữ tương ứng với text.
6. Thành công ghi status.success("EMBEDDING"). RuntimeException ghi EMBEDDING_UNAVAILABLE rồi ném lại.

Ví dụ cấu trúc payload:

```json
{
  "requests": [{
    "model": "models/gemini-embedding-001",
    "content": { "parts": [{ "text": "Tôi muốn học Java" }] },
    "taskType": "RETRIEVAL_QUERY",
    "outputDimensionality": 768
  }]
}
```

### normalize(vector)

Yêu cầu vector tồn tại, đúng 768 phần tử. Tổng bình phương tính bằng double; từ chối tổng không hữu hạn hoặc bằng 0, loại NaN/vô cực/vector toàn 0. Tính độ dài sqrt(sum(x[i]^2)), chia từng phần tử cho độ dài. Sửa trực tiếp mảng đầu vào rồi trả lại.

### dimensions(), BatchResponse và Vector

dimensions() trả 768. BatchResponse(List<Vector> embeddings) ánh xạ object response; Vector(float[] values) ánh xạ mảng của từng embedding. Các record không chứa thuật toán.

## 4. SearchDtos.java

Constructor private của class ngoài ngăn tạo instance không cần thiết; class gom các kiểu request/response.

### SearchRequest

| Trường | Mặc định/validation | Ý nghĩa |
| --- | --- | --- |
| mode | keyword | keyword hoặc semantic |
| q | Rỗng, tối đa 500 | Nội dung tìm kiếm |
| categoryId | Tùy chọn, dương | Lọc thể loại |
| minPrice/maxPrice | Tùy chọn, không âm | Khoảng giá |
| inStock | false | Chỉ còn hàng nếu true |
| sort | newest | Sort keyword |
| page/size | 0/15 | Phân trang keyword |

Getter/setter thông thường đọc/gán trường tương ứng để Spring bind query parameters. Riêng setQ chuyển null thành rỗng và trim hai đầu. filters() tạo BookFilters từ bốn trường lọc, tránh truyền cả request xuống tầng tìm kiếm.

@Valid ở controller kích hoạt @Size/@Positive/@DecimalMin. Điều kiện kết hợp như minPrice <= maxPrice được kiểm tra bằng code.

### BookFilters.validate()

Category < 1, giá âm hoặc minPrice > maxPrice gây BusinessException 400 INVALID_FILTER. Null ở trường tùy chọn nghĩa là không áp dụng điều kiện.

### Compact constructor SemanticQuery(q, filters, limit)

Chuẩn hóa q; yêu cầu không rỗng, tối đa 500 ký tự, limit trong [1, 20], filters khác null. Sai gây INVALID_QUERY; sau đó filters.validate() có thể gây INVALID_FILTER. Constructor bảo vệ cả caller Java như chatbot, không chỉ request HTTP.

### Các record response

SearchMetadata gồm mode/status/message. CatalogResponse gồm items/page/size/totalItems/totalPages/search. SemanticResponse chỉ items/limit/search, không có tổng trang. Record tự cung cấp constructor/accessor.

## 5. SearchController.java và SearchService.java

### SearchController(search), list(request)

Constructor nhận SearchService. list() xử lý GET /api/books với @Valid @ModelAttribute; switch keyword → searchKeyword, semantic → searchByNeed; khác gây 400 INVALID_MODE. Trả Object vì hai mode dùng hai response. Không trực tiếp gọi Google hoặc fallback ngầm.

### SearchService(books, mapper, semantic)

Constructor injection repository, mapper và semantic service.

### searchKeyword(request)

Transaction chỉ đọc. Validate filters, page >= 0, size trong [1, 48]; sai phân trang gây INVALID_PAGE. Sort được ánh xạ:

| Giá trị | Thứ tự thực tế |
| --- | --- |
| price_asc | Giá tăng, ID tăng |
| price_desc | Giá giảm, ID tăng |
| title_asc | Tên tăng, ID tăng |
| newest/featured/relevance | ID giảm |

Ba tên cuối hiện cùng cách sort, relevance không tính similarity. Giá trị khác gây INVALID_SORT. Gọi repository.findAll(BookSpecification.filtered(filters, q), PageRequest), map DTO, trả CatalogResponse. q trống vẫn lấy catalog SQL, metadata EMPTY_QUERY; còn lại READY. Không gọi embedding.

### searchByNeed(request)

Tạo SemanticQuery(q, filters, 20), gọi semantic.search. Limit 20 cố định tại đây; page/size/sort không điều khiển semantic.

## 6. SemanticSearchService.java

### Constructor

Lấy store tùy chọn bằng ObjectProvider, giữ dependency và tạo TransactionTemplate chỉ đọc. Transaction đọc catalog chỉ mở sau lời gọi vector/API, không giữ xuyên suốt thời gian chờ Google.

### search(query)

1. Cờ tắt/store null: ném 503 SEMANTIC_DISABLED.
2. index.countVectors(): bằng 0 trả rỗng; có thì similaritySearch(q, topK=count, threshold=minSimilarity).
3. Duyệt documents: chỉ nhận bookId kiểu Number, score khác null, hữu hạn và đạt ngưỡng. Trùng bookId thì scores.merge(..., Math::max) giữ điểm cao nhất. Không có score hợp lệ trả rỗng.
4. Trong transaction đọc, tìm ID ứng viên kết hợp BookSpecification.filtered(filters, null). Keyword null vì câu hỏi đã xử lý qua vector, không ép LIKE nguyên câu trong SQL.
5. Đọc ACTIVE/giá/kho hiện tại; sort score giảm dần, bằng điểm ID tăng; sau đó limit và tạo response.

TopK toàn chỉ mục tránh mất sách phù hợp vì lấy giới hạn trước khi lọc. Ví dụ 25 ứng viên, 10 quá ngân sách: lọc trước rồi lấy tối đa 20 trong 15 còn lại. Chi phí cách này tăng theo catalog.

Chỉ phần count/similarity nằm trong catch đổi lỗi thành SEMANTIC_UNAVAILABLE. Lỗi đọc catalog về sau không bị gán thành lỗi Google. Không đối chiếu hash trong request tìm kiếm.

### response(items, limit), unavailable(status, message)

response tạo mode semantic/status READY và thông báo giới hạn; rỗng cũng READY, không xác nhận toàn chỉ mục khớp. unavailable tạo BusinessException 503 với mã `SEMANTIC_` + status, caller dùng DISABLED hoặc UNAVAILABLE.

## 7. SearchIndexService.java: mọi phương thức

Class quản lý chỉ mục, không thực hiện similarity search. JDBC dùng đọc metadata, repository lấy sách, VectorStore ghi/xóa vector.

### 7.1. Hằng, dependency và state

| Thành phần | Vai trò |
| --- | --- |
| books/mapper | Entity → DTO để xử lý ngoài transaction |
| read | TransactionTemplate readOnly |
| store | Embedding, ghi và xóa document |
| jdbc | Count và đọc metadata, không nạp embedding |
| properties/executor | Cấu hình và worker dùng chung |
| SELECT_ENTRIES | SQL metadata dùng chung cho toàn bảng và theo ID |
| ENTRY_MAPPER | Ba cột ResultSet → Entry(id, hash, bookId) |
| progress | VectorSyncProgress giữ cờ manual, bộ đếm và trạng thái trong RAM, xem mục 8 |

### 7.2. Constructor SearchIndexService(...)

Gán dependency, tạo readOnly TransactionTemplate, lấy store bằng getIfAvailable. @Qualifier("bookVectorExecutor") chọn worker. Không quét catalog/SQL vector/gọi AI lúc tạo service.

### 7.3. countVectors()

SELECT COUNT(*) từ VECTOR_TABLE, yêu cầu kết quả khác null rồi trả int. SemanticSearchService dùng làm topK. Không tự kiểm tra enabled hoặc bắt lỗi DB.

### 7.4. enabled()

Trả properties.enabled() && store != null. Không phải health check Google hoặc kiểm tra schema.

### 7.5. syncState()

Ủy quyền progress.snapshot() sao chép state thành SyncState dưới khóa của progress. Chỉ RAM, không SQL/AI, phục vụ polling. Kiểu record và các trường JSON vẫn giữ nguyên.

### 7.6. onBookChanged(event)

Transactional listener mặc định nhận sau commit. Enabled thì submit lambda processBook(event.bookId()); lambda thực thi khi worker chạy. Queue từ chối được submit ghi lỗi/trả false; listener không ném lỗi đó về thao tác lưu đã commit. Tính năng tắt thì không xếp việc.

### 7.7. startSynchronization()

1. Disabled gây 503 SEMANTIC_DISABLED; progress.beginManual() gây 409 VECTOR_SYNC_RUNNING nếu có manual chưa kết thúc.
2. beginManual đặt cờ manual, xóa lỗi, reset processed/changed, đặt startedAt và xóa finishedAt.
3. Submit một tác vụ synchronizeAll; finally luôn gọi progress.endManual().
4. Submit thất bại: gọi endManual để nhả chỗ và ném 503 VECTOR_QUEUE_FULL.
5. Thành công: trả syncState, không chờ toàn catalog.

Không reset queued vì có thể còn sự kiện sách. Executor chạy ngay trong test có thể hoàn tất trước khi phương thức trả về; worker thực thường trả QUEUED/RUNNING.

### 7.8. submit(Runnable work)

```text
queued tăng 1, status = QUEUED
executor nhận việc
    worker bắt đầu: status = RUNNING
    work.run()
    RuntimeException: recordError(VECTOR_SYNC_FAILED)
    finally: queued giảm 1
        nếu queued == 0:
            status = SUCCEEDED nếu không có errorCode, ngược lại ERROR
            finishedAt = now
```

Nếu executor.execute ném RuntimeException khi nhận việc: giảm lại queued, ghi VECTOR_QUEUE_FULL, đặt ERROR, trả false. True chỉ xác nhận nhận tác vụ, không xác nhận xử lý thành công.

Các chuyển trạng thái được giao cho progress. Hai caller khóa synchronized(progress) khi đặt chỗ/xếp việc để các bước không xen ngang. Worker thực chỉ giữ khóa trong các phương thức cập nhật trạng thái, không giữ xuyên suốt gọi mạng hoặc toàn bộ đồng bộ. Khóa chỉ có tác dụng trong một backend.

### 7.9. recordError(code, error)

Gọi progress.failed(code) để gán errorCode an toàn giữa các luồng, rồi log tên class exception; không lưu message provider vào state trả API.

### 7.10. synchronizeAll()

Gọi compareIndex() lấy danh sách ID sách thiếu/cũ và UUID vector dư. Chỉ duyệt ID cần sửa để processBook(id) đọc lại nội dung hiện tại. Sách đã đúng không cần truy vấn từng ID hoặc gọi AI.

Một sách lỗi: ghi VECTOR_SYNC_FAILED và break vòng cập nhật. Sau đó vẫn tìm/xóa vector có UUID ngoài tập kỳ vọng, cộng số lượng vào changed. Xóa lỗi thì exception đi ra submit. Vector đã thành công không rollback cả lượt; lần thử sau bỏ qua phần đúng.

Catalog và metadata không được đọc trong một snapshot transaction chung. Thay đổi đồng thời có thể vẫn cần sự kiện/lượt manual sau để sửa lệch.

### 7.11. inspect()

Chỉ đọc, không sửa vector/gọi AI. Trả phần VectorInspection trong kết quả compareIndex(); do đó thống kê và đồng bộ thủ công dùng cùng quy tắc thiếu/cũ/dư.

RuntimeException trả available=false, số liệu null, VECTOR_DATA_UNAVAILABLE. Null phân biệt lỗi đọc với kiểm tra thành công có số lượng 0.

### 7.12. snapshot()

Transaction readOnly gọi findByStatusOrderByIdAsc("ACTIVE", Pageable.unpaged()), map BookResponse trong transaction rồi trả danh sách. Toàn bộ sách ACTIVE vào RAM, không chia batch.

### 7.13. currentBook(bookId)

Transaction readOnly đọc một sách, chỉ trả DTO nếu ACTIVE; không tồn tại/không ACTIVE đều null. Dùng trước/sau thao tác vector.

### 7.14. processBook(bookId)

Gọi synchronizeBook trước, xong không lỗi mới gọi progress.bookProcessed(wrote): tăng processed, kết quả true thì tăng changed. False nghĩa vector đã khớp, exception không tăng bộ đếm. Dùng chung cho sự kiện/manual.

### 7.15. synchronizeBook(bookId)

**Không có sách ACTIVE:** tính UUID, delete(List.of(id)), không embedding. Đọc lại: đã ACTIVE trở lại thì contentChanged; vẫn không ACTIVE trả true.

**Có sách ACTIVE:**

1. content=text(book), contentHash=hash(book.title(), content), tính một lần cho bản đọc này.
2. JDBC đọc entry theo UUID bằng SELECT_ENTRIES/ENTRY_MAPPER.
3. matches(bookId, contentHash) thì false, không AI.
4. Chưa khớp: Document có UUID/content/metadata bookId-title-contentHash, store.add tạo embedding và ghi.
5. Đọc lại sách: không ACTIVE hoặc hash khác thì contentChanged; còn khớp trả true.

Không chủ động xóa vector cũ trước add, tránh mất vector cũ nếu provider lỗi trước khi ghi thay thế. Kiểm tra sau ghi phát hiện nội dung cũ đã được ghi nhưng không rollback vector và không khóa sách lúc gọi Google. Sự kiện sau/manual sửa lệch; thay đổi sau kiểm tra cuối vẫn có thể xảy ra.

### 7.16. contentChanged()

Tạo BusinessException(409, VECTOR_CONTENT_CHANGED, ...). Khi chạy nền, submit thường bắt và ghi state VECTOR_SYNC_FAILED. Response HTTP 202 đã gửi không thể đổi thành 409 sau khi worker lỗi.

### 7.17. entries()

SELECT_ENTRIES và ENTRY_MAPPER đọc metadata, gom HashMap<String, Entry> theo UUID. Không đọc cột embedding. Map giúp tra cứu nhanh khi inspect/manual.

### 7.18. documentId(bookId)

UTF-8 của `bookstore:book:` + bookId → UUID.nameUUIDFromBytes → String. Cùng bookId cho cùng ID, không tạo bản sao theo UUID ngẫu nhiên mỗi lần ghi. Đổi prefix/thuật toán làm thay ID kỳ vọng của chỉ mục.

### 7.19. text(book)

Mô tả null thành rỗng; regex `<[^>]*>` thay phần giống thẻ HTML bằng khoảng trắng; gom khoảng trắng, strip; ghép tên/tác giả/NXB/thể loại/nội dung; cắt toàn chuỗi tối đa 1.500 Unicode code point bằng offsetByCodePoints.

```text
Tên sách: Java cơ bản
Tác giả: Nguyễn Văn A
Nhà xuất bản: NXB Ví dụ
Thể loại: Lập trình
Nội dung: Học Java từ những khái niệm đầu tiên...
```

Giá/kho/ảnh/rating/cờ hiển thị không thuộc text. Giới hạn không phải byte/token. Regex không phải HTML parser đầy đủ và không tự giải mã &amp;. Nội dung ngoài phần cắt không tham gia text/hash.

### 7.20. hash(BookResponse), hash(String title, String text)

Bản public tạo text rồi chuyển overload private. Bản private SHA-256 UTF-8 của `title + "\n" + text`, chuyển bytes thành hex. Tên đã ở trong text nhưng vẫn được thêm trước: giữ công thức để tương thích metadata cũ; bỏ phần này làm hash toàn bộ đổi.

Overload private cho synchronizeBook dùng lại content, tránh xử lý mô tả/ghép chuỗi lặp. Hash ban đầu dùng lại cho metadata và so sánh sau ghi. Thiếu SHA-256 gây IllegalStateException bọc NoSuchAlgorithmException.

### 7.21. Entry và matches(id, contentHash)

Record private giữ UUID/hash/bookId dạng String. matches kiểm tra contentHash bằng hash lưu và String.valueOf(id) bằng metadata bookId. UUID đã kiểm tra bằng tra đúng key documentId ở caller. Đúng UUID/số lượng chưa đủ nếu metadata sai.

### 7.22. compareIndex() và IndexComparison

Đọc snapshot sách ACTIVE và map metadata vector. Với mỗi sách, remove entry theo UUID kỳ vọng: không có thì thiếu, hash/bookId sai thì cũ, khớp thì bỏ qua. ID sách thiếu/cũ được đưa vào pendingBooks. Các entry còn lại trong map là extraVectors.

Trả IndexComparison gồm thống kê VectorInspection, pendingBooks và extraVectors. inspect dùng thống kê; synchronizeAll dùng hai danh sách công việc. Không ghi vector hoặc gọi Gemini trong bước đối chiếu.

### 7.23. VectorSyncProgress.java

Class package-private chỉ quản lý trạng thái trong RAM. snapshot trả SyncState; beginManual/endManual đặt và nhả chỗ manual; queued/started/finished/rejected quản lý vòng đời tác vụ; failed giữ mã lỗi; bookProcessed/vectorsRemoved cập nhật bộ đếm. Các phương thức đều synchronized trên cùng một object.

SearchIndexService giữ trách nhiệm xếp việc, xử lý lỗi và thuật toán đồng bộ. Các phương thức của hai class có comment tiếng Việt giải thích nhiệm vụ và các giới hạn quan trọng. Không thay đổi endpoint hoặc giao diện thống kê.

## 8. Ý nghĩa chính xác của các bộ đếm

### SyncState

| Trường | Cách hiểu trong code |
| --- | --- |
| status | IDLE/QUEUED/RUNNING/SUCCEEDED/ERROR |
| queuedBooks | Tác vụ chưa kết thúc, gồm đang chạy; một manual toàn catalog tính là một |
| processedBooks | Số processBook hoàn tất không lỗi; bỏ qua sớm trong synchronizeAll không được tính |
| changedBooks | Số cập nhật/xóa một sách trả true, cộng số vector dư yêu cầu xóa thành công |
| startedAt | Chỉ đặt khi bắt đầu manual |
| finishedAt | Đặt khi tác vụ cuối kết thúc, queued về 0 |
| errorCode | Mã lỗi gần nhất, không phải message provider |

Không dùng processedBooks/activeBooks làm phần trăm: 100 sách nhưng chỉ 2 cần sửa có thể kết thúc với processedBooks=2. changedBooks không phải số dòng SQL thực sự đổi; nhánh xóa trả true kể cả vector vốn không tồn tại. State chung, không có job ID.

Chỉ startSynchronization xóa lỗi/reset processed-changed. Sự kiện thành công sau lỗi không tự xóa errorCode cũ, status cuối vẫn có thể ERROR. Queue rejection không tự đặt finishedAt.

### VectorInspection

| Trường | Ý nghĩa |
| --- | --- |
| available/checkedAt | Đọc được dữ liệu hay không/thời điểm kiểm tra |
| activeBooks | Sách ACTIVE trong snapshot |
| totalVectors | Tổng entry vector đọc được |
| activeVectors | ACTIVE có entry ở UUID kỳ vọng, kể cả hash/bookId sai |
| matchedBooks | Sách có entry khớp hash/bookId |
| missingBooks | ACTIVE thiếu entry tại UUID kỳ vọng |
| staleBooks | Có entry nhưng hash/bookId sai |
| extraVectors | Entry ngoài tập UUID của ACTIVE |
| errorCode | VECTOR_DATA_UNAVAILABLE khi lỗi |

activeVectors=activeBooks-missingBooks; matchedBooks=activeBooks-missingBooks-staleBooks; totalVectors=activeVectors+extraVectors.

Ví dụ A khớp, B cũ, C thiếu, có một vector dư: activeBooks=3, totalVectors=3, activeVectors=2, matched=1, missing=1, stale=1, extra=1. Tổng vector bằng tổng sách vẫn có thể lệch.

## 9. BookChanged và các phương thức BookService liên quan

BookChanged(bookId) chỉ mang ID, không entity/text cũ. Worker đọc lại lúc chạy; sự kiện không lưu bền vững.

- create(request): transaction tạo Book/rating/slug, write, saveAndFlush để có ID; chỉ publish nếu ACTIVE.
- update(id, request): require, kiểm tra version (sai/thiếu → CONCURRENT_CHANGE); giữ oldStatus/oldHash; write, flush; publish nếu status đổi hoặc sau sửa ACTIVE và hash đổi.
- write(book, request): kiểm tra tên/giá, tìm quan hệ, gán các trường sách.
- require(id): lấy sách kể cả không ACTIVE; thiếu → BOOK_NOT_FOUND.
- invalid(): tạo 400 INVALID_BOOK.
- adminBook(book): map BookDetail trả quản trị.
- detail(id): map sách từ active(id) thành BookResponse, chatbot dùng.
- active(id): chỉ chấp nhận sách ACTIVE.

Sửa giá/kho/ảnh/cờ không đổi hash; sửa mô tả nhưng text sau chuẩn hóa/cắt không đổi cũng không yêu cầu embedding. SQL trực tiếp hoặc đổi tên tác giả/thể loại/NXB ngoài đường phát sự kiện không tự cập nhật vector các sách liên quan; dùng manual đối chiếu.

## 10. Repository và mapper

BookRepository.findByStatusOrderByIdAsc dùng EntityGraph category/author/publisher; index gọi ACTIVE/unpaged. findById override kèm EntityGraph để tạo đủ text/hash. findAll(specification), bản pageable kế thừa Spring Data dùng cho hai mode. lockById/decreaseStock phục vụ kho; index không dùng khóa đó xuyên suốt gọi Google.

BookSpecification.filtered(filters, keyword) fetch quan hệ khi lấy entity, bỏ fetch với count kiểu Long; luôn yêu cầu ACTIVE; thêm category/khoảng giá/stock > 0 nếu cần. Keyword có thì LIKE title/author/publisher/category/description, escape gạch chéo ngược, phần trăm, gạch dưới. Điều kiện chính AND, nhóm trường keyword OR. Semantic truyền keyword=null.

CatalogMapper.book do MapStruct sinh implementation; author.name/publisher.name/category.name/category.id được map tường minh. DTO dùng cho cả text/hash và kết quả. category/account là mapping khác, không tham gia thuật toán semantic.

## 11. AdminAiController và AiStatusService

### Constructor AdminAiController(...)

Giữ config/service và cờ có bean chat/vector. Key dùng suy ra configured, không trả chính key.

### info(), syncState(), synchronize()

info trả AiOverview có CHAT/SEMANTIC, index.inspect và state: có SQL, không Google. enabled=cờ bật; configured=có key; initialized=có bean; lastOperation=kết quả gọi thật gần nhất.

syncState chỉ RAM, không inspect, dùng polling. synchronize gọi startSynchronization rồi trả 202 nếu nhận được việc; disabled/trùng/queue đầy có thể lỗi ngay. 202 không đảm bảo toàn bộ sách đã đồng bộ.

AiFeature gồm id/provider/model/dimensions/enabled/configured/initialized/lastOperation. AiOverview gom features/vectors/synchronization.

### AiStatusService.success/failure/snapshot

success ghi LastOperation(SUCCEEDED, now, null); failure ghi (ERROR, now, code); snapshot chưa có thì (NEVER, null, null). ConcurrentHashMap bảo vệ cập nhật. LastOperation gồm status/at/errorCode, chỉ một kết quả/feature, không lịch sử. EMBEDDING dùng chung cho vector sách và câu hỏi. Restart xóa state.

## 12. BookTools: chatbot dùng lại semantic

Constructor nhận SemanticSearchService/BookService; object giữ state một request chat. searchBooks(query, maxPrice) kiểm tra giới hạn tool, dùng BookFilters(null,null,maxPrice,true), SemanticQuery limit=5; ghi nhớ ID, map ToolBookResponse. getBookDetail(bookId) kiểm tra giới hạn, đọc ACTIVE qua detail, ghi nhớ ID. getMentionedBookIds lấy tối đa năm ID đầu theo thứ tự LinkedHashSet. checkToolLimit tăng bộ đếm, quá ba lần/request ném ToolCallLimitException; constructor exception tạo thông báo vượt giới hạn.

Chatbot dùng cùng cách lọc/ranking/đọc catalog, khác ở limit=5 và bắt buộc còn hàng.

## 13. Database và application.yml

[V2__gemini_search_vectors.sql](src/main/resources/db/migration/V2__gemini_search_vectors.sql) tạo bảng nếu chưa có: id UUID primary key, content TEXT, metadata JSON, embedding VECTOR(768) NOT NULL và vector index cosine. Không xóa bảng vector cũ.

Project chưa tự chạy Flyway; phải chủ động áp dụng file trên đúng MariaDB hỗ trợ VECTOR. File trong db/migration không tự có nghĩa là được chạy. Xem [README](README.md).

```yaml
app:
  search:
    semantic:
      enabled: ${SEMANTIC_SEARCH_ENABLED:false}
      api-key: ${GEMINI_API_KEY:}
      min-similarity: 0.45
      timeout-seconds: 15
```

Bật cờ, cấp key, chuẩn bị bảng trước đồng bộ. Model chat là nhóm cấu hình khác; embedding hiện cố định bằng MODEL. Đổi model/quy tắc text cần cân nhắc tạo lại chỉ mục, không trộn vector không tương thích.

## 14. Frontend: từng file và hàm liên quan

Đường dẫn dưới đây tính từ frontend/src.

| File/hàm | Thực hiện |
| --- | --- |
| features/search/searchTypes.ts | SearchMode/SearchParams/Metadata và hai response; chỉ type |
| searchApi.searchParams(params) | Semantic bỏ sort/page; keyword thêm sort/page/size=15; giữ q và filters |
| searchApi.searchBooks(params, signal) | Axios GET /books, truyền params/AbortSignal, trả data |
| useSearch.useSearch(params) | Query key ['books', request], retry=false, signal tới API, map items qua asBook |
| pages/public/HomePage.tsx | Đọc URL, đổi tên category thành ID, gọi useBooks hook catalog; ẩn sort/phân trang semantic |
| HomePage.selectCategory(value) | Đổi category trong URL, bỏ page cũ |
| CatalogFilters.readFilters(params) | Đọc category/giá/kho; helper price chỉ nhận số hữu hạn, thiếu/sai thành null |
| CatalogFilters component | Giữ drawer/draft, đếm nhóm lọc, kiểm tra khoảng giá ngược |
| CatalogFilters.apply(filters) | Sao chép URL, bỏ page, thêm/xóa lọc; giữ q/mode; gọi onChange |
| admin/adminApi.getAiOverview | GET /admin/ai |
| adminApi.getVectorSyncState | GET /admin/ai/vector-sync |
| adminApi.startVectorSync | POST /admin/ai/vector-sync |
| admin/adminTypes.ts | LastOperation/AiFeature/VectorInspection/SyncState/AiOverview phản ánh payload backend |
| AiPage.isBusy(state) | QUEUED/RUNNING hoặc queuedBooks > 0 |
| AiPage component | Query overview/state, chỉ polling mỗi giây khi busy |

Effect busy→rảnh của AiPage invalidate overview; mutation thành công cập nhật cache state và đọc overview nếu đã xong; lỗi mutation đọc lại state. canSync yêu cầu cấu hình đủ, đọc được vector, không busy/đang submit và có lệch/lỗi. Cập nhật thông tin chỉ đọc; Đồng bộ lại mới tạo tác vụ ghi.

Callback bộ lọc chỉ chỉnh draft/URL, không tự gọi AI. Backend vẫn validate độc lập. Khi semantic lỗi, UI cho người dùng chủ động đổi keyword và giữ lọc, không fallback âm thầm.

## 15. API, mã lỗi và ví dụ

```text
GET /api/books?mode=keyword&q=Java&page=0&size=15
GET /api/books?mode=semantic&q=Java&maxPrice=200000&inStock=true
GET /api/admin/ai
POST /api/admin/ai/vector-sync
GET /api/admin/ai/vector-sync
```

Nội dung q có dấu/khoảng trắng cần được URL-encode bởi client. Ví dụ semantic rỗng:

```json
{
  "items": [],
  "limit": 20,
  "search": {
    "mode": "semantic",
    "status": "READY",
    "message": "Hiển thị tối đa 20 sách phù hợp nhất với nhu cầu."
  }
}
```

| Mã | Nơi tạo/ý nghĩa |
| --- | --- |
| INVALID_MODE | Controller: mode sai |
| INVALID_QUERY | SemanticQuery: q/limit/filters null sai |
| INVALID_FILTER | BookFilters: category/giá/khoảng giá sai |
| INVALID_PAGE/INVALID_SORT | Keyword tham số sai |
| SEMANTIC_DISABLED | Tắt hoặc thiếu store |
| SEMANTIC_UNAVAILABLE | Count/similarity lỗi |
| VECTOR_SYNC_RUNNING | Có manual chưa kết thúc |
| VECTOR_QUEUE_FULL | Không nhận được tác vụ |
| VECTOR_SYNC_FAILED | Worker gặp RuntimeException |
| VECTOR_CONTENT_CHANGED | Phát hiện sách đổi sau thao tác vector; worker thường ghi state tổng quát |
| VECTOR_DATA_UNAVAILABLE | Không đọc/đối chiếu được dữ liệu |
| EMBEDDING_UNAVAILABLE | Adapter ghi nhận lỗi embedding |

Annotation validation có thể trả lỗi trước khi vào service qua cơ chế lỗi HTTP chung; không phải mọi input sai đều dùng mã tùy biến trên.

## 16. Test: file và phương thức kiểm tra

Đường dẫn tính từ src/test/java/com/bookstore/.

### search/SearchIndexServiceTest.java

- setup: tạo mock repo/store/JDBC/transaction và sách mẫu.
- equalCountsDoNotHideWrongIdsOrHashes: bằng số lượng vẫn phát hiện ID/hash sai.
- unchangedHashSkipsEmbeddingAndInactiveDeletesWithoutEmbedding: bỏ qua sách khớp/xóa inactive.
- preservesTextAndIdAndDoesNotDeleteBeforeReplacement: text/ID ổn định, không xóa trước thay thế.
- constructorDoesNotScanOrEmbed: tạo service không quét/gọi AI.
- correctIdAndHashWithWrongMetadataStillNeedsSynchronization: metadata bookId sai cần sửa.
- mutationDuringProviderCallCannotReportSuccessForOldContent: phát hiện đổi giữa lúc gọi provider.

### search/VectorSynchronizationTest.java

- queued(executor): helper tạo worker điều khiển được.
- bookEventsCountProcessedBooksButOnlyCountActualChanges: bộ đếm, text/hash document khi sách đổi/khớp.
- manualSynchronizationRejectsDuplicateAndDoesNotRetryAutomatically: chặn manual trùng, không retry.
- queueRejectionDoesNotFailBookSave: listener không ném lỗi do queue.
- mutationDuringEmbeddingIsProcessedInCommitOrder: thứ tự cập nhật/xóa.
- healthyBooksNeverGetPerIdLookupsDuringManualSynchronization: sách đúng không đọc từng ID.
- partialFailureKeepsSuccessfulVectorsAndRetrySkipsThem: giữ thành công, thử sau bỏ qua phần đúng.
- inspectionAndManualSynchronizationAgreeOnMissingStaleAndExtraVectors: thống kê và danh sách sách/vector được sửa khớp nhau, kể cả sai metadata bookId.
- providerFailureStillRemovesExtraVectorsAndKeepsExistingBookVector: AI lỗi vẫn dọn vector dư, giữ vector cũ của sách.
- rejectedManualSubmissionCanBeRetriedAndPollingNeverReadsCatalog: queue từ chối không giữ kẹt lượt manual; polling không truy vấn DB.

### search/VectorSyncProgressTest.java

Kiểm tra vòng đời nhiều tác vụ, bộ đếm sách thực sự thay đổi/vector dư, giữ lỗi qua sự kiện thành công và reset khi manual, chặn manual trùng và hoàn bộ đếm khi queue từ chối.

### search/GeminiEmbeddingModelTest.java

vectorStoreUsesDocumentBatchAndQueryPaths kiểm tra đường Spring AI; documentBatchAndQueryUseDifferentTasksAndNormalize768Dimensions kiểm tra task type/chuẩn hóa; rejectsWrongNumberOrDimensionsOfProviderVectors kiểm tra response sai.

### search/SearchConfigurationTest.java

disabledDoesNotRequireKeyModelOrVectorTable; acceptsKeyFromApplicationPropertiesWithoutCallingProviderOrDatabase; enabledWithoutKeyStillStartsWithoutVectorTable bảo vệ khởi động và không gọi provider/DB khi tạo bean.

### search/SemanticSearchApiTest.java

seed chuẩn bị dữ liệu. keywordUsesSqlPaginationAndNeverCallsAiEvenWhenEmpty kiểm tra SQL/phân trang; keywordSearchesAuthorPublisherCategoryAndDescription kiểm tra các trường. semanticHasNoPaginationAndFiltersBeforeLimit kiểm tra lọc trước limit; semanticKeepsScoreOrderAndReadsCurrentCatalogAfterApi kiểm tra score/catalog mới; errorsNeverSilentlyReturnKeywordResults kiểm tra không fallback; validatesModesQueryAndFilters kiểm tra validation; semanticReturnsAtMostTwentyBooksWithoutCountingPages và emptySemanticResultStaysSemantic kiểm tra giới hạn/response rỗng.

### search/MariaDbVectorIntegrationTest.java

persistsAndSearchesVectorsInDedicatedDatabase dùng MariaDB thật/model mock, tạo document riêng rồi xóa trong finally. Chỉ bật khi có VECTOR_TEST_DB_URL; code giới hạn ecobook_vector_test trên localhost/127.0.0.1, dùng VECTOR_TEST_DB_USER/PASSWORD. Không trỏ vào database phục vụ người dùng.

### admin/BookIndexListenerTest.java và admin/AdminAiApiTest.java

rollbackDoesNotDeliverBookChangeButCommitDoes kiểm tra event/transaction; priceStockAndCoverOnlyDoNotPublishEmbeddingWork kiểm tra trường ngoài text; readingInfoUsesConfiguredModelWithoutExposingSecrets kiểm tra overview; lightweightStatusDoesNotInspectCatalogAndSyncReturns202 kiểm tra polling/202.

Frontend có features/search/useSearch.test.tsx, pages/public/HomePage.test.tsx, features/admin/AiPage.test.tsx kiểm tra request/query, lọc/chuyển mode và Admin.

Chạy từ backend, cần Java 21 và Maven/dependency đầy đủ:

```powershell
mvn '-Dtest=SearchIndexServiceTest,VectorSynchronizationTest,VectorSyncProgressTest,GeminiEmbeddingModelTest,SearchConfigurationTest,SemanticSearchApiTest,BookIndexListenerTest,AdminAiApiTest' test
```

Test mock không chứng minh key thật hoặc schema production sẵn sàng; test MariaDB cũng không gọi Gemini thật.

## 17. Lưu ý khi học và vận hành

Snapshot/metadata không đọc nguyên tử; đồng bộ và lưu sách khác transaction nên có khoảng thời gian vector cũ. Đọc lại catalog bảo vệ ACTIVE/giá/kho, không bảo đảm vector luôn mới ngay lập tức. inspect/manual nạp toàn snapshot và search lấy topK toàn chỉ mục nên cần xem lại khi dữ liệu lớn.

SyncState/LastOperation không phải audit log hay bằng chứng toàn catalog khớp. Sự kiện SQL/quan hệ ngoài đường publish cần manual. Giới hạn một instance/queue RAM/không retry vẫn áp dụng như phần tổng quan.

Theo một bookId để hiểu cập nhật: BookService.update → BookChanged → onBookChanged → processBook → synchronizeBook. Để hiểu tìm kiếm: SearchController.list → searchByNeed → SemanticSearchService.search, lần lượt xem count/documents/scores/bộ lọc/sort/limit.
