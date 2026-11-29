# Thiết kế và hướng dẫn chuyển vector Book Store sang Qdrant

**Trạng thái: Đề xuất, chưa triển khai.** Ngày 28/11/2026; đối chiếu working tree tại HEAD `41f41dfa190a738612e1c40b165c8556ea2469f4`. Các lệnh bên dưới là hướng dẫn cho giai đoạn thực hiện, chưa được chạy. Kế hoạch công việc nằm ở [implementation plan](superpowers/plans/2026-11-28-qdrant-migration.md).

## 1. Phạm vi chuyển đổi

Qdrant thay phần **lưu và tìm vector**, không thay MariaDB cho sách, tài khoản, giỏ, đơn hàng, thanh toán hoặc thống kê. Gemini vẫn tạo embedding bằng `models/gemini-embedding-001`, 768 chiều, chuẩn hóa L2; document dùng RETRIEVAL_DOCUMENT, query dùng RETRIEVAL_QUERY. Không đổi model, nội dung embedding, cách hash hoặc ngưỡng 0.45 trong đợt chuyển storage.

Các điểm hiện đang phụ thuộc MariaDB Vector:

| Nguồn | Hiện tại | Thay đổi cần làm |
|---|---|---|
| [SearchConfiguration](../backend/src/main/java/com/bookstore/search/SearchConfiguration.java) | Bean MariaDBVectorStore, bảng book_search_vectors_gemini | Chọn backend bằng cấu hình, giữ adapter cũ để rollback |
| [SearchIndexService](../backend/src/main/java/com/bookstore/search/SearchIndexService.java) | Ghi/xóa bằng VectorStore; count/entries/lookup bằng JDBC | Mọi thao tác chỉ mục đi qua backend đã chọn; Qdrant dùng count/retrieve/scroll |
| [VectorCandidateRepository](../backend/src/main/java/com/bookstore/search/VectorCandidateRepository.java) | VEC_DISTANCE_COSINE + JOIN/filter bảng books | Lấy ID hợp lệ từ MariaDB, rồi query Qdrant có filter has_id |
| [SemanticSearchService](../backend/src/main/java/com/bookstore/search/SemanticSearchService.java) | Hybrid candidates và chat search đi hai đường riêng | Cùng dùng nguồn vector đã chọn, giữ khác biệt fallback catalog/chat |
| [SearchService](../backend/src/main/java/com/bookstore/search/SearchService.java) | RRF keyword + semantic, tối đa 100 ứng viên | Giữ ranking, request/response, duyệt catalog rỗng không gọi AI |
| [AdminAiController](../backend/src/main/java/com/bookstore/controller/AdminAiController.java), [AiPage](../frontend/src/features/admin/AiPage.tsx) | Khởi tạo dựa vào VectorStore; nhãn MariaDB Vector hard-code | Kiểm tra backend thực, hiển thị provider/collection đúng cấu hình |
| [BookTools](../backend/src/main/java/com/bookstore/chat/BookTools.java) | searchBooks gọi SemanticSearchService.search | Kiểm tra ngân sách/còn hàng/top 5 và card tác giả vẫn đúng |

## 2. Kiến trúc đề xuất

```mermaid
flowchart LR
    U[Catalog / Chat] --> S[SemanticSearchService]
    S --> G[Gemini: query embedding 768]
    S --> M[(MariaDB: ID sách hợp lệ)]
    S --> V[Vector backend được chọn]
    V --> Q[(Qdrant: vector + payload)]
    S --> B[Đọc lại sách, giá và tồn kho hiện tại]
    B --> M
    A[Lưu sách / Đổi tên thể loại] --> E[BookChanged sau commit]
    E --> I[Worker đồng bộ hiện có]
    I --> G2[Gemini: document embedding]
    I --> V
```

**Lựa chọn tích hợp:** dùng Qdrant REST API qua Spring `RestClient` đã có, không cần Python, Java SDK riêng hoặc nâng Spring AI. Spring AI vẫn dùng cho Document/EmbeddingModel và phần chat. Một interface hẹp cho 2 backend là cần thiết để giữ rollback, không tạo framework tích hợp nhiều loại vector database.

Spring AI có QdrantVectorStore, nhưng dự án đang cố định 1.1.8 và phần count/scroll/truy vấn vector có sẵn vẫn cần API native. Source 1.1.8 quản lý Java client 1.13.0, trong khi server đề xuất là 1.20.2; không tự override SDK rồi coi đã tương thích. REST v1.20 tránh thêm ràng buộc binary gRPC này. Nếu đổi sang SDK sau này phải có thử nghiệm tương thích riêng. Căn cứ: [Spring AI Qdrant](https://docs.spring.io/spring-ai/reference/api/vectordbs/qdrant.html), [POM Spring AI 1.1.8](https://github.com/spring-projects/spring-ai/blob/v1.1.8/pom.xml).

### Truy vấn và tính đúng của giá/kho

1. Validate query/bộ lọc trước khi gọi mạng; giữ cache và timeout Gemini hiện tại.
2. Đọc danh sách ID sách ACTIVE đúng categoryId/minPrice/maxPrice/inStock trong transaction MariaDB ngắn; đóng transaction trước khi gọi Qdrant/Gemini.
3. Đổi ID sang UUID ổn định bằng `SearchIndexService.documentId(bookId)` và đưa vào filter Qdrant `has_id` **trước topK**. Danh sách rỗng trả rỗng, tuyệt đối không bỏ filter để tìm toàn collection.
4. Gửi query vector, threshold=0.45, limit tối đa 101 cho hybrid; chat lấy theo giới hạn hiện có 5/20. Qdrant Cosine score cao hơn là gần hơn; không lấy `1 - score` làm similarity. Sắp xếp hit theo score giảm, bookId tăng, loại ID/payload sai.
5. Đọc lại sách theo ID kết quả để kiểm tra ACTIVE/giá/kho hiện tại và map DTO đầy đủ tác giả/thể loại/NXB. RRF và phân trang giữ nguyên.

Không dùng giá/kho trong payload làm điều kiện có thẩm quyền: checkout, hủy đơn có thể đổi kho mà không phát sự kiện re-embedding. SQL prefilter giúp tìm đúng sách hợp lệ nằm ngoài topK không lọc, thay vì lấy 20 vector rồi mới loại 19 sách không đạt ngân sách. Khi catalog đổi giữa hai lần đọc, bước cuối loại kết quả đã không còn hợp lệ; không cam kết snapshot xuyên hai database.

Phiên bản đầu giới hạn 10.000 ID hợp lệ/request, lấy tối đa 10.001 ID để phát hiện vượt giới hạn, **không cắt im lặng**. Nếu vượt: nhánh semantic báo unavailable, catalog về keyword có thông báo; chat giữ 503 có kiểm soát. Đây là giới hạn triển khai đề xuất, phải đo với catalog thật trước cutover; nếu catalog lớn hơn, hoàn thiện chia block/merge hoặc cơ chế metadata có revision trước khi chuyển. HNSW/ANN có thể khác thứ tự MariaDB ở điểm gần bằng nhau, cần đo recall thay vì hứa kết quả tuyệt đối giống nhau.

Qdrant lỗi/timeout: catalog vẫn chạy keyword và trả DEGRADED; chat semantic giữ lỗi 503 hiện có. Lỗi SQL catalog phải tiếp tục là lỗi dữ liệu, không bị catch thành lỗi Qdrant. Cờ semantic tắt không được tạo kết nối Qdrant hoặc gọi Gemini.

### Collection và dữ liệu

- Collection vật lý đầu tiên: `ecobook_books_gemini_768_v1`; alias ứng dụng: `ecobook_books_semantic`. Dimension=768, distance=Cosine, vector mặc định không đặt tên. Một sách ACTIVE có một point; một node/shard/replica cho môi trường dev, chưa thêm quantization hoặc cluster.
- Point ID giữ UUID hiện tại, không chuyển sang bookId số. Payload ở root: `bookId` integer, `title`, `contentHash`, `embeddingModel="gemini-embedding-001"`, `dimensions=768`, `schemaVersion=1`, `doc_content` là văn bản hiện tại. Không lưu email, lịch sử chat, đơn hàng hay khóa API vào Qdrant.
- `text()` vẫn bỏ HTML và giới hạn 1.500 Unicode code point; `hash()` vẫn SHA-256 của title + newline + text. Không đổi hash chỉ vì thêm metadata migration.
- Có thể tạo index integer cho bookId, keyword cho embeddingModel/contentHash khi cần vận hành. has_id dùng ID point; không cần giả lập FK hay tạo index giá/kho không dùng.
- Đồng bộ sau commit, queue đơn luồng, tiến độ và nút đồng bộ Admin được giữ. Tránh scan khi startup. Count dùng API exact count; inspect dùng scroll có phân trang, with_vector=false và chỉ lấy payload cần thiết. Không lấy points_count/indexed_vectors_count ước lượng làm số vector chính xác.
- Ghi/xóa dùng wait=true; chỉ tăng changed/success khi API xác nhận completed. Query timeout HTTP 3 giây, connect timeout 2 giây; sync/migration 15 giây/request Qdrant, batch 100. Không retry dài ngay trên request khách. Hai lần count/query có thể cộng độ trễ; phải đo cả thời gian luồng, không đồng nhất timeout mỗi request với timeout toàn bộ tìm kiếm.
- Không auto-create hoặc recreate collection lúc khởi động. Kiểm tra size/distance/model khi inspect/sync; schema sai phải báo unavailable, không xóa dữ liệu để “sửa”. Đây là chỉ mục suy ra, không có transaction phân tán với MariaDB. Sự kiện trong RAM có thể mất khi restart; manual reconcile hiện có là đường phục hồi, chưa thêm durable outbox cho vector trong đợt này.

## 3. Công cụ cần thiết trên Windows

| Công cụ | Vai trò | Cách chuẩn bị |
|---|---|---|
| WSL2 và virtualization | Chạy Linux containers | Theo [Microsoft WSL](https://learn.microsoft.com/en-us/windows/wsl/install); kiểm tra trước khi cài |
| Docker Desktop, Linux containers, Compose v2 | Chạy Qdrant local và giữ dữ liệu | [Cài Docker Desktop Windows](https://docs.docker.com/desktop/setup/install/windows-install/), bật WSL2 engine |
| Qdrant server v1.20.2 | Lưu/truy vấn vector | Docker image cố định `qdrant/qdrant:v1.20.2`, kiểm tra image pull và API trong bước thực hiện |
| Java 21 + Maven | Backend và công cụ chuyển dữ liệu | Tái sử dụng JDK/Maven IntelliJ hoặc Maven CLI đang dùng; không cài thêm Python |
| MariaDB client/HeidiSQL + tài khoản đọc | Kiểm kê/backup nguồn | Giữ MariaDB hiện có, không downgrade hoặc chạy reset SQL |
| Qdrant Web UI | Xem collection/points | Có sẵn tại `http://127.0.0.1:6333/dashboard` |
| PowerShell Invoke-RestMethod | Tạo collection, count, smoke test | Có sẵn; Postman chỉ là tùy chọn |

Ở lượt khảo sát này có wsl.exe và java.exe trên PATH; không tìm thấy docker qua Get-Command hoặc đường cài mặc định đã kiểm tra. Chưa xác minh WSL2 hoạt động hoặc kết luận Docker hoàn toàn chưa cài. Không chạy cài đặt, tải image hoặc sửa máy trong lượt lập kế hoạch.

Các lệnh kiểm tra khi thực hiện, chạy từng dòng trong PowerShell:

```powershell
wsl --status
wsl --list --verbose
docker version
docker compose version
java -version
mvn -version
```

Nếu WSL chưa có: mở PowerShell quản trị và chạy `wsl --install`, khởi động lại theo yêu cầu của Windows, rồi cài Docker Desktop từ trang chính thức. Nếu Maven không có trên PATH, dùng Maven tích hợp IntelliJ như quy trình dự án hiện tại. Cấp tài nguyên ban đầu cho Docker theo máy thực tế; 2 CPU/2 GB cho riêng workload thử nghiệm là điểm khởi đầu đo đạc, không là bảo đảm đủ tải production. Phần vector thô là N × 768 × 4 byte, chưa gồm payload/HNSW/overhead.

### Docker Compose dự kiến

Khi triển khai, tạo `infra/qdrant/compose.yaml` theo mẫu dưới và `.env.example` chỉ chứa placeholder. **Dùng named volume**, không bind mount thư mục D:\ vào storage Qdrant; Qdrant có hướng dẫn riêng về filesystem Windows/WSL. [Quickstart](https://qdrant.tech/documentation/quickstart/), [khắc phục mount Windows](https://qdrant.tech/documentation/operations/common-errors/).

```yaml
services:
  qdrant:
    image: qdrant/qdrant:v1.20.2
    restart: unless-stopped
    ports:
      - "127.0.0.1:6333:6333"
    environment:
      QDRANT__SERVICE__API_KEY: ${QDRANT_API_KEY:?Set QDRANT_API_KEY}
    volumes:
      - ecobook_qdrant_data:/qdrant/storage
      - ecobook_qdrant_snapshots:/qdrant/snapshots
volumes:
  ecobook_qdrant_data:
  ecobook_qdrant_snapshots:
```

REST/dashboard dùng 6333. gRPC 6334 không cần publish vì phương án này dùng REST; 6335 dành cluster không dùng ở dev. Bind localhost và dùng API key; không đưa Qdrant lên ngrok đang phục vụ webhook SePay. Nếu backend sau này cũng ở container, dùng tên service `qdrant:6333` trên mạng riêng thay cho localhost của container backend. [Qdrant installation](https://qdrant.tech/documentation/installation/).

Tạo key ngẫu nhiên cho phiên thử, không in ra terminal:

```powershell
$qdrantKeyBytes = New-Object byte[] 32
$qdrantRng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$qdrantRng.GetBytes($qdrantKeyBytes)
$env:QDRANT_API_KEY = [Convert]::ToBase64String($qdrantKeyBytes)
$qdrantRng.Dispose()
```

Lưu cùng key trong cấu hình riêng của backend và Compose khi triển khai; không commit hoặc dán vào hội thoại. Key trong environment chỉ tồn tại ở shell hiện tại; restart/recreate container và backend phải dùng lại cùng key. `.env` của Compose và `.env` dạng Java properties của backend là hai tệp khác nhau. Không chạy `docker compose config` có xuất giá trị secrets; dùng `--quiet` để kiểm tra cú pháp.

Sau khi các file trên đã được tạo trong giai đoạn triển khai:

```powershell
docker compose -f infra/qdrant/compose.yaml config --quiet
docker compose -f infra/qdrant/compose.yaml pull
docker compose -f infra/qdrant/compose.yaml up -d
docker compose -f infra/qdrant/compose.yaml ps
$qdrantUrl = 'http://127.0.0.1:6333'
$qdrantHeaders = @{ 'api-key' = $env:QDRANT_API_KEY }
Invoke-RestMethod -Uri "$qdrantUrl/readyz" -Headers $qdrantHeaders
Invoke-RestMethod -Uri "$qdrantUrl/collections" -Headers $qdrantHeaders
```

Kỳ vọng container chạy, readyz thành công, danh sách collection đọc được; request collection thiếu/sai key bị từ chối. Chưa có dữ liệu chỉ vì container đã chạy. Dừng khi cần bằng `docker compose -f infra/qdrant/compose.yaml stop`, giữ volume. Không dùng down -v hoặc volume prune để xử lý lỗi.

## 4. Tạo collection trước khi nạp dữ liệu

Chỉ chạy sau khi xác nhận đúng instance thử nghiệm/đích. Nếu collection đã tồn tại, GET kiểm tra cấu hình và bỏ qua PUT, không DELETE/recreate.

```powershell
$qdrantCollection = 'ecobook_books_gemini_768_v1'
$collectionBody = @{ vectors = @{ size = 768; distance = 'Cosine' }; shard_number = 1; replication_factor = 1 } | ConvertTo-Json -Depth 5
Invoke-RestMethod -Method Put -Uri "$qdrantUrl/collections/$qdrantCollection" -Headers $qdrantHeaders -ContentType 'application/json' -Body $collectionBody
Invoke-RestMethod -Uri "$qdrantUrl/collections/$qdrantCollection" -Headers $qdrantHeaders
$bookIdIndex = @{ field_name = 'bookId'; field_schema = 'integer' } | ConvertTo-Json
Invoke-RestMethod -Method Put -Uri "$qdrantUrl/collections/$qdrantCollection/index?wait=true" -Headers $qdrantHeaders -ContentType 'application/json' -Body $bookIdIndex
```

Kỳ vọng size=768, distance=Cosine. Khi chọn thay model/dimension ở tương lai, tạo collection mới và đổi alias sau đánh giá; không trộn vector cùng chiều nhưng khác model. API: [create collection](https://api.qdrant.tech/api-reference/collections/create-collection), [payload index](https://api.qdrant.tech/api-reference/indexes/create-field-index).

## 5. Chuyển dữ liệu

### 5.1 Kiểm kê và sao lưu

Kiểm tra số sách ACTIVE, số vector, ID/hash thiếu/cũ/dư qua Admin AI và truy vấn đọc. Ví dụ SQL chỉ đọc:

```sql
SELECT COUNT(*) AS active_books FROM books WHERE status='ACTIVE';
SELECT COUNT(*) AS gemini_vectors FROM book_search_vectors_gemini;
SELECT id, JSON_VALUE(metadata,'$.bookId') AS book_id,
       JSON_VALUE(metadata,'$.contentHash') AS content_hash
FROM book_search_vectors_gemini LIMIT 10;
```

Lưu bản backup bảng vector theo quy trình DB hiện có, ghi ngày/commit/model/dimension/hash format, count và cấu hình provider đang chạy. Không in API key hoặc credentials trong report. Không mặc định live catalog chỉ có 84 sách: đó là số seed lịch sử, cần đếm dữ liệu hiện tại.

### 5.2 Chọn nguồn nạp

**Phương án đề xuất: copy vector Gemini đã xác minh, sau đó reconcile.** Chỉ đọc `book_search_vectors_gemini`, không đọc `book_search_vectors` của model cũ. Dùng [VEC_ToText](https://mariadb.com/docs/server/reference/sql-functions/vector-functions/vec_totext) để lấy mảng số; decode JSON trong Java, không copy nhị phân cột VECTOR thẳng sang Qdrant.

Công cụ dự kiến `QdrantMigrationTool` chạy thủ công, không phải startup job hoặc public endpoint:

- `--dry-run` chỉ đọc/kiểm tra, không tạo/sửa point. `--apply` là lựa chọn ghi tường minh; không tự chuyển từ dry-run sang ghi.
- Đích là collection vật lý staging chỉ định; từ chối alias active hoặc collection không thuộc prefix `ecobook_books_gemini_768_`. Không ghi vào tên đích suy ra từ dữ liệu nguồn.
- Đọc batch 100, keyset theo `CAST(id AS CHAR)` có thứ tự nhất quán; nguồn vector tạm dừng ghi trong lúc snapshot copy. Dùng tài khoản DB SELECT-only; fetch xong batch thì đóng tài nguyên SQL trước khi gọi Qdrant.
- Mỗi row kiểm tra 768 số hữu hạn, vector khác zero, ID sách integer dương trong phạm vi INT, UUID bằng documentId(bookId), không có duplicate bookId, content/hash/title hợp lệ. Không coi “768 chiều” là bằng chứng đúng model; phải xác minh provenance của bảng/worker trước khi gắn embeddingModel.
- Lưu payload root theo schema trên; point UUID giữ nguyên; upsert raw vector với wait=true, không gọi VectorStore.add() hoặc EmbeddingModel vì sẽ tạo lại embedding. Từ chối payload sai, thống kê lý do an toàn; không âm thầm đổi ID/hash để che dữ liệu hỏng.
- Ghi checkpoint sau khi batch được Qdrant xác nhận, có thể chạy lại an toàn vì UUID ổn định. Timeout sau khi server ghi nhưng client chưa biết thì upsert lại cùng UUID. Resume chỉ khi cùng source snapshot/collection/schema; nguồn thay đổi thì dry-run lại và reconcile.
- Dry-run/report có scanned/imported/skipped/failed, checkpoint, collection, source/model. Có lỗi chưa giải quyết thì không cutover.

Nếu không kiểm chứng được nguồn model, bảng cũ thiếu/hỏng hoặc muốn bản sạch: tạo collection rỗng và dùng quy trình đồng bộ catalog hiện có trên backend kiểm chứng trỏ Qdrant để **tạo lại bằng Gemini**. Dự toán số API request/chi phí theo số sách, kiểm tra quota trước khi chạy; 429/lỗi giữa chừng giữ phần thành công và chạy tiếp theo hash. Không tạo embedding giả hoặc trộn model để đủ count.

### 5.3 Cách chạy tool sau khi đã được triển khai

Tool là Java main độc lập, không boot toàn bộ web app/security/scheduler; dùng JDBC/RestClient/Jackson đã có. Không thêm Maven exec plugin chỉ để chạy một lần. Tại backend:

```powershell
mvn -DskipTests compile dependency:copy-dependencies -DoutputDirectory=target/qdrant-migration-lib
java -cp "target/classes;target/qdrant-migration-lib/*" com.bookstore.search.migration.QdrantMigrationTool --dry-run --target-collection=ecobook_books_gemini_768_v1
java -cp "target/classes;target/qdrant-migration-lib/*" com.bookstore.search.migration.QdrantMigrationTool --apply --target-collection=ecobook_books_gemini_768_v1
```

Trước khi chạy, đặt riêng `MIGRATION_DB_URL`, `MIGRATION_DB_USER`, `MIGRATION_DB_PASSWORD`, `QDRANT_URL`, `QDRANT_API_KEY` trong môi trường cục bộ bảo mật. Sau khi đã đối chiếu provenance nguồn, người vận hành phải đặt thêm `MIGRATION_SOURCE_MODEL=gemini-embedding-001` để xác nhận; thiếu/khác giá trị thì apply bị từ chối. Khai báo này là xác nhận của người vận hành, không phải bằng chứng toán học suy ra model từ mảng số. Tool không tự đọc `.env` bằng shell hoặc in cấu hình. Các lệnh này là giao diện dự kiến, chưa có class để chạy ở thời điểm lập kế hoạch.

## 6. Đối chiếu trước cutover

- Chạy bản backend kiểm chứng riêng, `PORT` khác backend phục vụ khách, `VECTOR_PROVIDER=qdrant`, collection vật lý staging. Không tự provision admin/seed hoặc chạy task không liên quan trên DB thật; test tự động dùng DB test. Bản phục vụ khách vẫn đọc/ghi MariaDB cho tới cutover.
- Gọi inspect → manual synchronize để bổ sung sách thiếu/cũ và xóa point dư/INACTIVE; kiểm tra model/size/metric. Với đường rebuild, đây là bước tạo vector toàn bộ. Không chạy hai writer vào cùng collection.
- Tạm dừng cập nhật metadata sách/thể loại và worker vector cũ trong cửa sổ reconcile cuối; đơn hàng vẫn có thể đổi kho vì query lọc dữ liệu sống. Đợi queue rỗng, so sánh lại hash tới khi missing=stale=extra=0; nếu thay đổi vẫn chạy thì chưa tuyên bố khớp.
- Với mọi sách ACTIVE: đúng một point ID, đúng hash/model, đúng 768 chiều. Count bằng API `exact=true`, scroll hết bằng next_page_offset; không dừng ở trang đầu.

Count và sanity query sau khi đã nạp dữ liệu:

```powershell
Invoke-RestMethod -Method Post -Uri "$qdrantUrl/collections/$qdrantCollection/points/count" -Headers $qdrantHeaders -ContentType 'application/json' -Body '{"exact":true}'
$sample = Invoke-RestMethod -Method Post -Uri "$qdrantUrl/collections/$qdrantCollection/points/scroll" -Headers $qdrantHeaders -ContentType 'application/json' -Body '{"limit":1,"with_payload":true,"with_vector":true}'
if ($sample.result.points.Count -eq 0) { throw 'Collection chưa có dữ liệu để thử.' }
$samplePoint = $sample.result.points[0]
$queryBody = @{ query = @($samplePoint.vector); filter = @{ must = @(@{ has_id = @($samplePoint.id) }) }; limit = 1; score_threshold = 0.45; with_payload = $true } | ConvertTo-Json -Depth 10
Invoke-RestMethod -Method Post -Uri "$qdrantUrl/collections/$qdrantCollection/points/query" -Headers $qdrantHeaders -ContentType 'application/json' -Body $queryBody
```

Kỳ vọng self-query trả cùng point với score xấp xỉ 1. Đây chỉ là smoke test lưu/đọc vector, không chứng minh chất lượng tìm kiếm. API: [count](https://api.qdrant.tech/api-reference/points/count-points), [scroll](https://api.qdrant.tech/api-reference/points/scroll-points), [query](https://api.qdrant.tech/api-reference/search/query-points).

Kiểm tra chất lượng bằng cùng query vector cho cả hai nguồn, tránh Google trả vector khác giữa phép so sánh. Dùng 30 nhu cầu tiếng Việt có nhãn relevance từ fixture hybrid hiện có rồi rà nhãn với catalog thật; thêm exact-title, tiếng Việt không dấu, category, ngân sách và out-of-stock. Đề xuất gate trước cutover: recall@10 Qdrant so với exact cosine cùng tập eligible IDs ≥0.95 trung bình; nDCG@10 không thấp hơn baseline quá 0.02 tuyệt đối; không trả sách sai filter; đo p50/p95 ít nhất 100 lượt sau warmup, tách embedding khỏi vector roundtrip, p95 toàn luồng không chậm hơn baseline quá 20% trên cùng máy/dataset. Đây là tiêu chí đề xuất, chưa là kết quả đã đo. Nếu không đạt, tối ưu ANN/search params hoặc chốt lại thiết kế trước khi bật.

## 7. Đổi nguồn và rollback

Biến cấu hình mới dự kiến (chưa được backend hiện tại hỗ trợ):

```properties
VECTOR_PROVIDER=mariadb
QDRANT_URL=http://127.0.0.1:6333
QDRANT_COLLECTION=ecobook_books_semantic
QDRANT_API_KEY=your_private_qdrant_key
QDRANT_QUERY_TIMEOUT_SECONDS=3
QDRANT_WRITE_TIMEOUT_SECONDS=15
```

Giữ `SEMANTIC_SEARCH_ENABLED`, Gemini key, min-similarity và timeout embedding hiện có. `VECTOR_PROVIDER` thiếu thì mặc định mariadb trong giai đoạn chuyển; giá trị lạ phải fail validation. `QDRANT_URL` là URL REST đầy đủ, không phải host gRPC. Trên Qdrant Cloud dùng URL HTTPS do nhà cung cấp cấp và key riêng; không đưa key vào frontend. Không có promise cloud cost/free tier trong kế hoạch này.

Sau khi mọi gate đạt, tạo alias lần đầu:

```powershell
$aliasBody = @{ actions = @(@{ create_alias = @{ collection_name = $qdrantCollection; alias_name = 'ecobook_books_semantic' } }) } | ConvertTo-Json -Depth 6
Invoke-RestMethod -Method Post -Uri "$qdrantUrl/collections/aliases" -Headers $qdrantHeaders -ContentType 'application/json' -Body $aliasBody
```

Nếu alias đã có, trước tiên đọc alias hiện tại; chỉ đổi bằng một request actions gồm delete_alias + create_alias sau khi xác nhận mục tiêu. Alias switch atomic giữa các collection Qdrant, **không** làm atomic việc chuyển nguồn MariaDB sang Qdrant. [Collection aliases](https://qdrant.tech/documentation/manage-data/collections/).

Thứ tự đổi nguồn: dừng worker kiểm chứng → chốt reconcile/queue → đổi provider backend phục vụ khách thành qdrant và collection alias → restart backend để nạp cấu hình → kiểm tra catalog/chat/Admin → mở lại chỉnh sửa catalog. Cửa sổ chuyển có thể gián đoạn semantic; không hứa zero downtime, catalog keyword còn dùng được khi backend đang phục vụ nhưng Qdrant lỗi. Không xóa bảng MariaDB hoặc volume cũ.

Rollback: đưa provider về mariadb, restart, chạy inspect/reconcile **MariaDB** trước khi tuyên bố kết quả semantic đầy đủ. Bảng cũ có thể đã stale sau cutover vì chỉ ghi backend đang chọn; giữ bảng không có nghĩa dữ liệu rollback luôn mới. Khi cần phục hồi gấp dùng keyword-only tạm thời, sau đó đồng bộ MariaDB rồi bật lại semantic/chat. Không tự fallback sang vector MariaDB stale trong từng request và không dual-write ngầm.

Giữ adapter và bảng cũ ít nhất 7 ngày vận hành ổn định (khoảng quan sát đề xuất). Việc gỡ dependency/SQL/bảng cũ là nhiệm vụ riêng sau nghiệm thu, không thực hiện DROP trong đợt chuyển. Kế hoạch email trước đó độc lập; không dùng chung migration hoặc tự triển khai email trong công việc này.

## 8. Sao lưu và vận hành

Tạo collection snapshot sau khi nạp/kiểm chứng, tải snapshot ra khỏi Docker volume và thử phục hồi ở collection test riêng. Volume trên cùng máy không thay thế backup. [Qdrant snapshots](https://qdrant.tech/documentation/operations/snapshots/).

```powershell
$qdrantSnapshot = Invoke-RestMethod -Method Post -Uri "$qdrantUrl/collections/$qdrantCollection/snapshots?wait=true" -Headers $qdrantHeaders
$snapshotName = $qdrantSnapshot.result.name
New-Item -ItemType Directory -Force -Path './backups/qdrant' | Out-Null
Invoke-WebRequest -Uri "$qdrantUrl/collections/$qdrantCollection/snapshots/$snapshotName" -Headers $qdrantHeaders -OutFile (Join-Path './backups/qdrant' $snapshotName)
```

Lưu riêng manifest alias→collection, image version/digest, model/dimension/metric và count/hash report; không mặc định snapshot collection lưu alias. Restore chỉ vào collection khác để thử, kiểm tra exact count/point/hash/self-query rồi mới xây quy trình phục hồi đích thật. Không chạy restore đè collection active để “thử”. Trước khi triển khai production phải ghi lại lệnh restore tương ứng server/image đã kiểm chứng trong runbook và chạy thử; không chấp nhận chỉ có file snapshot mà chưa thử đọc lại.

Theo dõi disk/volume, collection available, exact count, missing/stale/extra, queue/errors, latency và tỷ lệ DEGRADED. Chạy một node Docker không cung cấp HA. Giữ secret ở backend, truy cập mạng riêng/HTTPS khi ra ngoài localhost; không lưu credentials trong report hoặc log payload toàn bộ.

## 9. Điều kiện hoàn thành và phần chưa kiểm tra

- Hai backend qua cùng contract; cấu hình đúng, API/UI/tracking/chat hiện có không bị đổi ngoài nhãn provider.
- Toàn bộ SQL runtime về vector đã được tách khỏi đường qdrant; Admin count/inspect/sync không còn đọc nhầm MariaDB.
- Test HTTP contract, retry/idempotency migration, filter dữ liệu sống, rename/deactivate/delete, queue failure, rollback và Qdrant outage đạt; integration Qdrant thật và MariaDB test riêng đạt.
- Dữ liệu đích đủ và hash khớp, quality/latency gate đạt, snapshot phục hồi thử thành công, rollback được diễn tập.
- Lượt này chỉ phân tích source và tra tài liệu chính thức. Chưa cài Docker/WSL, chưa chạy Qdrant, chưa đọc dữ liệu DB live, chưa tạo collection/copy vector/call Gemini hoặc đo chất lượng. Pin v1.20.2 theo [release server](https://github.com/qdrant/qdrant/releases/tag/v1.20.2) được tra ngày 28/11/2026; image/API vẫn phải chạy thử ở giai đoạn thực hiện.
