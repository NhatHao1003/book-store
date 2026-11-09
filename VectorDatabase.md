# Học Spring AI qua tìm kiếm ngữ nghĩa của Book Store

Tài liệu thực hành cho người mới, đối chiếu code ngày 2026-11-09 và [Chapter7_Spring_AI.pdf](Chapter7_Spring_AI.pdf). File này nằm cùng cấp với `frontend/` và `backend/`. Mục tiêu là hiểu hệ thống đang chạy, hiểu vì sao từng bước cần tồn tại, rồi biết tự kiểm tra kết quả.

**Phạm vi hiện tại:** Spring Boot 3.5.13 + Spring AI 1.1.8 + Ollama chạy EmbeddingGemma 300M + MariaDB 11.8.9, vector 768 chiều. Tìm kiếm kết hợp từ khóa và vector; đã gỡ tracking và ánh xạ từ khóa sang thể loại. Chưa có chatbot, tool calling hoặc LLM sinh câu trả lời.

## Mục lục và cách học

1. [Kiến thức nền](#1-kiến-thức-nền).
2. [Đối chiếu chương 7](#2-đối-chiếu-với-chương-7).
3. [Hai luồng hoạt động](#3-hai-luồng-hoạt-động).
4. [Chuẩn bị môi trường](#4-chuẩn-bị-môi-trường).
5. [Từ dữ liệu sách đến vector](#5-từ-dữ-liệu-sách-đến-vector).
6. [Từ câu tìm đến kết quả](#6-từ-câu-tìm-đến-kết-quả).
7. [Xếp hạng và fallback](#7-xếp-hạng-và-fallback).
8. [Thực hành kiểm tra](#8-thực-hành-kiểm-tra).
9. [Giới hạn và cách cải thiện](#9-giới-hạn-và-cách-cải-thiện).
10. [Nguồn và phạm vi kiểm chứng](#10-nguồn-và-phạm-vi-kiểm-chứng).
11. Đọc từng dòng code: các mục 11.1 trở đi bên dưới.

Đọc mục 1–3 trước, chạy theo mục 4 và 8, rồi mở mục 11 song song với IDE. Trong phần code, số bên trái là số dòng thật trong file ở thời điểm viết. Đọc bảng giải thích ngay sau mỗi đoạn; dòng trống chỉ phân tách ý, dấu đóng khối được giải thích theo cấu trúc Java/TypeScript. Các đoạn có số dòng là bản để đọc, không chép cả số dòng vào IDE.

## 1. Kiến thức nền

### 1.1. Keyword search: tìm theo chữ

Ví dụ nhập `Atomic Habits`. Nhánh keyword kiểm tra tên sách, tác giả, nhà xuất bản có chứa chuỗi tìm kiếm hay không. Bạn biết một phần tên sách thì cách này rất hữu ích.

Nhập `xây dựng thói quen nhỏ để thay đổi bản thân` có thể không trùng nguyên chuỗi trong ba trường đó. Keyword có thể không trả sách dù nhu cầu liên quan tới Atomic Habits. Đây là lý do bổ sung semantic search.

### 1.2. Semantic search: tìm bằng độ gần của biểu diễn số

Embedding model biến văn bản thành một mảng số thực. Trong hệ thống này, mỗi văn bản có 768 số. Ví dụ dưới đây chỉ minh họa ba tọa độ, không phải vector thực của model:

```text
Văn bản sách   → [0.12, -0.08, 0.71, ... tổng cộng 768 số]
Câu người dùng → [0.10, -0.11, 0.68, ... tổng cộng 768 số]
```

Model được huấn luyện trước để tạo biểu diễn có ích cho truy xuất. Ứng dụng của mình chỉ sử dụng model, không tự huấn luyện và không cập nhật trọng số sau mỗi lần tìm. Các tọa độ là đặc trưng do model học; không thể đặt tên một chiều là “kinh tế”, một chiều là “văn học”.

`300M` nói về khoảng 300 triệu tham số của model, còn `768` nói về số phần tử đầu ra. Hai con số chỉ hai khái niệm khác nhau. EmbeddingGemma 300M có đầu ra đầy đủ 768 chiều; database và câu tìm phải dùng cùng cấu hình. Không thể tự đổi cột thành `VECTOR(769)` để model hiểu tốt hơn. [Model card của Google](https://huggingface.co/google/embeddinggemma-300m).

### 1.3. Cosine: so hướng của hai vector

Với hai vector khác zero:

```text
cosine(A, B) = tổng(Ai × Bi) / (độ dài A × độ dài B)
```

Ví dụ dễ tính bằng tay: A=(1,0), B=(1,1) có cosine khoảng 0,707; A=(1,0), C=(0,1) có cosine bằng 0. Hai vector cùng hướng có cosine bằng 1. Trong mô hình embedding, score lớn hơn thường cho biết liên quan hơn theo model, nhưng không bảo đảm nội dung đúng với yêu cầu người đọc.

Về toán học cosine nằm trong [-1,1]. Hệ thống đang dùng ngưỡng cấu hình trong [0,1], mặc định 0,35. **Score 0,35 không có nghĩa đúng 35%.** Đây là điểm tương đồng, không phải xác suất. Ngưỡng cao hơn thường loại nhiều kết quả hơn; ngưỡng thấp hơn có thể đưa thêm sách không phù hợp.

MariaDB thực hiện phép tính khoảng cách; Java không tải toàn bộ vector lên rồi tự chạy công thức cosine. Điểm tương đồng và khoảng cách là hai cách biểu diễn liên quan: gần hơn tương ứng khoảng cách nhỏ hơn. Chi tiết chuyển đổi của adapter phải xem đúng Spring AI 1.1.8; không lấy điểm RRF ở mục 7 làm cosine.

### 1.4. Vector database và database nghiệp vụ

Vẫn dùng cùng MariaDB, nhưng hai bảng phục vụ hai mục đích:

| Nơi lưu | Nội dung | Dùng để làm gì? |
|---|---|---|
| `books` và quan hệ tác giả/NXB/thể loại | Tên, mô tả, trạng thái, giá, tồn kho… | Nguồn dữ liệu nghiệp vụ chính thức |
| `book_search_vectors` | ID document, content, metadata, embedding | Chỉ mục phục vụ tìm kiếm |

Vector database không tự đọc sách hoặc tự hiểu dữ liệu SQL. Ứng dụng phải chọn dữ liệu, ghép thành text, gọi model tạo vector rồi lưu. Khi sách đổi nội dung, vector cũ cũng cần cập nhật. HeidiSQL là công cụ thao tác MariaDB, không phải một loại vector database khác.

### 1.5. Ba thành phần Spring AI cần nhớ

| Thành phần | Vai trò trong Book Store | Đừng nhầm với |
|---|---|---|
| `Document` | Đơn vị text + ID + metadata đưa vào tìm kiếm | File PDF bắt buộc phải tải lên |
| `EmbeddingModel` | Hợp đồng Java chuyển văn bản thành vector | Model chat sinh câu trả lời |
| `VectorStore` | Hợp đồng thêm/xóa/truy vấn document theo vector | Bảng `books` hoặc JPA repository |

Code dùng `OllamaEmbeddingModel` để gọi model local và `MariaDBVectorStore` để lưu/truy vấn. Hai thao tác trung tâm là `store.add(documents)` và `store.similaritySearch(request)`. Việc sinh vector được thư viện phối hợp qua `EmbeddingModel`; lập trình viên không cần tự viết giao thức HTTP/SQL vector đầy đủ. [Embedding API](https://docs.spring.io/spring-ai/reference/api/embeddings.html), [MariaDB VectorStore](https://docs.spring.io/spring-ai/reference/api/vectordbs/mariadb.html).

### 1.6. Cú pháp sẽ gặp khi đọc code

| Cú pháp | Cách hiểu khi mới học |
|---|---|
| `@Component`, `@Service` | Nhờ Spring tạo/quản lý object, sau đó truyền object đó cho lớp cần dùng |
| Bean / dependency injection | Một object được quản lý / cách nhận dependency qua constructor hoặc tham số factory method |
| `@Bean` | Hàm tạo một object để Spring quản lý; khác với gọi hàm này ở mỗi request |
| `interface` và implementation | Hợp đồng hành vi và lớp thực thi; `VectorStore` là interface, `MariaDBVectorStore` là implementation |
| `record` | Kiểu chứa dữ liệu với constructor/accessor được Java sinh; không tự biến thành bảng database |
| `final` trên field | Tham chiếu chỉ được gán một lần; không có nghĩa object được tham chiếu luôn bất biến hoàn toàn |
| `var` | Compiler suy ra kiểu từ giá trị bên phải; Java vẫn kiểm tra kiểu tĩnh |
| Builder | Ghép các tùy chọn qua chuỗi lời gọi rồi `.build()` để tạo object |
| `List`, `Set`, `Map` | Danh sách có thứ tự; tập giá trị duy nhất; bảng tra key → value |
| `.stream().filter().map().toList()` | Duyệt dữ liệu → giữ phần phù hợp → chuyển dạng → thu thành danh sách; không tự chạy SQL nếu đang thao tác list Java |
| `x -> ...` | Hàm lambda ngắn để truyền cách xử lý từng phần tử |
| `BookResponse::id` | Tham chiếu hàm, tương tự `book -> book.id()` |
| `ObjectProvider<T>` | Xin bean khi có, không bắt buộc mọi cấu hình đều tạo bean đó |
| `volatile`, `synchronized`, `Semaphore` | Giúp chia sẻ trạng thái/đồng bộ giữa thread theo các vai trò khác nhau; không phải transaction database |
| `try / catch / finally` | Thử thực hiện; xử lý lỗi; luôn dọn tài nguyên khi đã vào khối try |
| `null`, `Optional`, `Objects.toString(x, "")` | Không có giá trị; kiểu biểu diễn có/không có; đổi null thành chuỗi rỗng khi tạo text |
| `??`, `?.`, `...` trong TypeScript | Giá trị thay thế khi null/undefined; truy cập an toàn khi có dữ liệu; sao chép/nối các thuộc tính hoặc phần tử |

## 2. Đối chiếu với chương 7

Số trang dưới đây tính từ trang đầu của PDF là trang 1; tiêu đề tiếng Anh giúp bạn tìm đúng slide. Các ý được diễn giải lại, không chép nguyên bài giảng.

| Trang / chủ đề trong PDF | Áp dụng ở hệ thống | File hoặc điểm code cụ thể |
|---|---|---|
| 4: công nghệ nền, embedding/vector space | Biểu diễn sách và câu tìm bằng vector | `BookEmbeddingModel`, `embedding VECTOR(768)` |
| 6: Java/Spring tích hợp AI với ứng dụng hiện có | Giữ REST, JPA, Security rồi thêm search service | `BookController` → `BookService` → `SemanticBookSearch` |
| 7: lớp trừu tượng Spring AI | Dùng interface, nối provider Ollama | `SearchConfiguration`, `EmbeddingModel`, `VectorStore` |
| 8: khả năng tìm kiếm với VectorStore | Thêm và tìm document | `BookSearchIndex.refresh()`, `SemanticBookSearch.search()` |
| 9: Ollama local và các vector database | Chọn Ollama local; triển khai adapter MariaDB | `OllamaApi`, `MariaDBVectorStore`; MariaDB là lựa chọn triển khai thêm, không phải ví dụ database cụ thể trên slide |
| 12: ingestion và retrieval trong sơ đồ RAG | Ghép dữ liệu sách → embed → lưu; câu tìm → embed → truy xuất | `SearchCatalog` → `BookSearchIndex` và `SemanticBookSearch` |
| 13: cosine | MariaDB so độ gần theo cosine | `.distanceType(COSINE)` và vector index |
| 14: ứng dụng cosine vào semantic search | Trả sách liên quan nội dung câu tìm | `similaritySearch()` |
| 18: đọc giá/tồn từ server | Đọc lại giá/tồn/ACTIVE trước response; vận dụng nguyên tắc dữ liệu đáng tin | Nhánh `fresh` trong `BookService`; không triển khai ordering tool của slide |
| 19: cấu hình, mô-đun, mock khi kiểm thử | Tách properties/model/store; có unit/API test mock | `SemanticSearchProperties`, các test `search/` |
| 20: kiểm thử, cấu hình môi trường, model local | Test vector thật tách database, cấu hình URL/model local | `MariaDbVectorIntegrationTest`; chưa triển khai toàn bộ pipeline DevOps của slide |

**Những phần chỉ là nền tảng, chưa triển khai:** huấn luyện Transformer/fine-tune/RLHF ở trang 5; `ChatClient`, `PromptTemplate`, Advisors, Memory và Structured Output ở trang 8–10; tool calling ở trang 11; chatbot/đặt hàng bằng chat ở trang 15–18; agents/Kafka ở trang 21.

**Chưa phải RAG đầy đủ:** sơ đồ trang 12 có cả bước truy xuất và bước bổ sung ngữ cảnh để LLM sinh đáp án. Hệ thống của mình dừng ở truy xuất rồi hiển thị danh sách sách. Không gọi `ChatClient`, không tạo prompt tổng hợp câu trả lời. Prefix retrieval của EmbeddingGemma ở mục 5 cũng không phải prompt hội thoại.

**Phần kỹ thuật bổ sung để chạy ổn trong dự án:** hash SHA-256, UUID theo bookId, đồng bộ định kỳ, gộp thứ hạng RRF, cooldown/semaphore, kiểm tra vector hợp lệ, SQL fallback và phân trang sau lọc. Đây là quyết định của ứng dụng, không phải tất cả đều được dạy chi tiết trong chương 7.

**Khác biệt phiên bản:** slide trang 9 ghi Spring AI 2.0.2 tại thời điểm biên soạn. Dự án giữ Spring AI 1.1.8 theo `pom.xml` và Spring Boot 3.5.13. Học khái niệm từ slide, nhưng học API/cấu hình từ đúng code và dependency của dự án; tài liệu này không yêu cầu nâng major.

## 3. Hai luồng hoạt động

### 3.1. Luồng chuẩn bị chỉ mục: chạy nền

```mermaid
flowchart TD
    A[Job refresh] --> B[SearchCatalog đọc sách ACTIVE]
    B --> C[So UUID / hash / modelSignature]
    C --> D[Document cho sách mới hoặc thay đổi]
    D --> E[VectorStore.add]
    E --> F[BookEmbeddingModel thêm prefix document]
    F --> G[Ollama tạo embedding]
    G --> H[MariaDBVectorStore ghi book_search_vectors]
    C --> I[Xóa vector không còn sách ACTIVE]
```

Job đầu chạy sau khoảng 5 giây, các lần sau cách nhau 60 giây tính từ khi lần trước hoàn tất. Đây không phải cam kết “sau một phút luôn xong”: thời gian gọi model và số sách thay đổi quyết định thời gian đồng bộ.

### 3.2. Luồng người dùng tìm kiếm

```mermaid
sequenceDiagram
    participant UI as Header/HomePage
    participant API as BookController
    participant S as BookService
    participant V as SemanticBookSearch
    participant O as Ollama qua EmbeddingModel
    participant DB as MariaDB
    UI->>API: GET /api/books?q=...&sort=relevance
    API->>S: search(...)
    S->>DB: Đọc sách ACTIVE phù hợp bộ lọc
    S->>V: search(q, eligible)
    V->>DB: Kiểm tra hash/signature
    alt Có thể tìm vector
        V->>O: Embed câu tìm
        V->>DB: Tìm vector gần, áp dụng threshold
        V->>V: Gộp keyword và vector bằng RRF
        V-->>S: Danh sách xếp hạng + hybrid/READY
        S->>DB: Đọc lại giá/kho/ACTIVE và bộ lọc
        S-->>API: Sort/phân trang + metadata
    else AI tắt, chưa đồng bộ hoặc lỗi
        V-->>S: Metadata fallback
        S->>DB: Tìm keyword bằng SQL
        S-->>API: Trang kết quả keyword
    end
    API-->>UI: JSON items + search
```

Hai luồng dùng cùng bean `EmbeddingModel` và `VectorStore`. Mỗi lần gõ rồi submit không tạo lại vector cho mọi sách. Vector sách đã được lưu; câu tìm được embed khi nhánh semantic thực sự chạy. Hiện chưa có cache embedding câu tìm ở backend.

## 4. Chuẩn bị môi trường

### 4.1. Các thành phần cần có

| Thành phần | Vai trò |
|---|---|
| JDK 21, Maven hoặc Maven của IntelliJ | Biên dịch/chạy backend |
| MariaDB 11.8.9 đang hoạt động | Lưu nghiệp vụ và vector |
| HeidiSQL | Chọn database, kiểm tra/chạy SQL bổ sung |
| Ollama + `embeddinggemma` | Chạy embedding model local |
| Node/npm | Chạy frontend React |

Mở PowerShell, kiểm tra:

```powershell
ollama list
Invoke-RestMethod http://localhost:11434/api/tags
```

Người dùng đã có `embeddinggemma:latest`, ID bắt đầu `85462619ee72`. Không cần chọn ứng dụng trong trang Apps của Ollama. Nếu máy khác chưa có model thì chạy `ollama pull embeddinggemma`. Nếu API không kết nối được, mở Ollama; chỉ dùng `ollama serve` khi chưa có server đang lắng nghe, tránh chạy hai server cùng cổng.

### 4.2. Dependency Maven

`backend/pom.xml` nhập BOM `spring-ai-bom` phiên bản 1.1.8 rồi khai báo `spring-ai-ollama` và `spring-ai-mariadb-store`. BOM thống nhất phiên bản các module Spring AI. JDBC/JPA và MariaDB driver phục vụ kết nối database có sẵn.

Dự án tạo bean tường minh bằng `SearchConfiguration`; vì vậy không chép thêm starter chat hoặc cấu hình auto-download từ ví dụ chatbot. Điều này giúp nhìn rõ thành phần nào được tạo và điều kiện bật AI.

### 4.3. Tạo bảng vector bằng migration bổ sung

Trong HeidiSQL, chọn database ứng dụng `ecobook_db`, kiểm tra:

```sql
SELECT DATABASE(), VERSION();
SHOW TABLES LIKE 'book_search_vectors';
```

Nếu vừa khởi tạo bằng backend/database.sql bản hiện tại thì bảng vector đã có. Với database nghiệp vụ cũ chưa có bảng, sao lưu trước và chạy [V1__book_search_vectors.sql](backend/src/main/resources/db/migration/V1__book_search_vectors.sql). Không chạy lại `backend/database.sql` để làm bước này vì đó là script reset dữ liệu. Tên thư mục `db/migration` không tự biến SQL thành migration tự chạy: dự án không cấu hình Flyway thực thi file này; `spring.sql.init.mode=never`, vector store cũng tắt tự tạo schema.

Mỗi dòng SQL được giải thích trong mục 11. Kiểu `UUID` khác ID số nguyên của `books`; metadata giữ liên kết `bookId`. `CREATE TABLE IF NOT EXISTS` chỉ bỏ qua khi bảng đã tồn tại, không sửa một bảng cũ có schema sai.

### 4.4. Bật semantic search

Từ working directory `backend`, file `application-local.properties` được `application.yml` import nếu tồn tại. Chỉ bổ sung các dòng dưới vào file local của bạn, không ghi đè thông tin DB/JWT đang có:

```properties
app.search.semantic.enabled=true
app.search.semantic.base-url=http://localhost:11434
```

Không cần API key Google cho Ollama local. File local bị Git ignore; không chép mật khẩu vào tài liệu. Sau khi đổi cấu hình, Stop/Run backend trong IntelliJ hoặc dùng lệnh khởi động được mô tả ở [backend/README.md](backend/README.md). Giữ một backend dùng code hiện tại để tránh hai job khác phiên bản cùng ghi chỉ mục.

Chạy frontend trong thư mục `frontend`:

```powershell
npm.cmd run dev
```

Frontend gọi `/api/books`; Vite proxy sang backend cổng 8080. Trình duyệt không trực tiếp gọi Ollama hay database.

## 5. Từ dữ liệu sách đến vector

### 5.1. Thứ tự đọc file

`SemanticSearchProperties` → `SearchConfiguration` → `SearchCatalog` → `BookSearchIndex` → `BookEmbeddingModel` → adapter MariaDB của thư viện.

Properties là các tham số, configuration nối các đối tượng, catalog đọc dữ liệu, index quyết định cần cập nhật gì, model biến text thành số, store lưu/truy vấn số. Tách các việc này giúp biết cần sửa ở đâu khi có lỗi.

### 5.2. Một sách trở thành một Document

`SearchCatalog.snapshot()` đọc sách ACTIVE, tải tác giả/NXB/thể loại, đổi Entity thành DTO. `BookSearchIndex.text()` tạo văn bản dạng:

```text
Tên sách: <tên thật trong catalog>
Tác giả: <tác giả thật>
Nhà xuất bản: <NXB thật>
Thể loại: <thể loại thật>
Nội dung: <mô tả thật, bỏ thẻ HTML và gộp khoảng trắng>
```

Text được giới hạn 1.500 Unicode code point. Đây là giới hạn ký tự của ứng dụng, không phải 1.500 token. Code point giúp không cắt giữa cặp surrogate UTF-16; chưa bảo đảm giữ trọn mọi cụm ký tự tổ hợp. Đoạn regex loại thẻ là bước chuẩn bị text, không phải bộ lọc bảo mật HTML hoàn chỉnh.

Một record sách đang ngắn nên dùng một Document; không có `DocumentReader`, đọc PDF hoặc `TokenTextSplitter` trong luồng runtime. PDF chương 7 chỉ là tài liệu học, không được nhập vào chỉ mục sách. Nếu sau này đưa toàn văn sách dài vào tìm kiếm thì phải thiết kế chunking riêng; chưa nằm trong chức năng này.

Metadata gồm `bookId`, `title`, `contentHash`, `modelSignature`. Giá/tồn không được đưa vào text để tránh embed lại chỉ vì giá/kho đổi. Giá/tồn sẽ đọc từ database nghiệp vụ khi trả kết quả.

### 5.3. Vì sao cần UUID, hash và signature?

| Giá trị | Ví dụ dạng thức | Mục đích |
|---|---|---|
| UUID theo bookId | Tạo từ chuỗi `bookstore:book:33` | Cùng sách luôn dùng cùng ID document, cập nhật không sinh thêm hàng ngẫu nhiên |
| `contentHash` | SHA-256 viết thành hex | Phát hiện nội dung embedding đã đổi |
| `modelSignature` | model + revision + chiều + phiên bản prefix | Phân biệt không gian vector và quy tắc tạo text |

Hash không phải embedding: hash dùng so thay đổi chính xác; embedding dùng so liên quan về nghĩa. Hai text gần nghĩa có thể có hash rất khác nhau.

Job chỉ tạo Document cho sách mới/đổi hash/signature, xóa vector không còn thuộc tập ACTIVE và gửi tối đa 16 sách mỗi lô vào `store.add()`. Lô trước đã ghi vẫn được giữ nếu lô sau lỗi; job sau đọc lại metadata để tiếp tục. Không có transaction bao trùm mọi lô và cả HTTP model.

### 5.4. Prefix retrieval của EmbeddingGemma

Hai dạng đầu vào được code phân biệt:

```text
Sách:    title: <title> | text: <Document.text>
Câu tìm: task: search result | query: <q>
```

Đây là định dạng retrieval của model đang dùng, không phải thêm từ đồng nghĩa hay xử lý riêng một chủ đề. Nội dung sách vẫn lấy từ catalog. Có thể xem phần prompt instructions của [model card Google](https://huggingface.co/google/embeddinggemma-300m#prompt-instructions).

**Điểm dễ nhầm:** `store.add()` xử lý danh sách document qua đường embedding theo lô; wrapper cung cấp `getEmbeddingContent(Document)` và `call(EmbeddingRequest)`. Không được giả định add luôn gọi `embed(Document)` riêng từng sách. Đường tìm kiếm dùng `embed(String)` để thêm prefix câu tìm. `call()` chuyển tiếp input đã chuẩn bị, không tự thêm prefix lần nữa.

### 5.5. Vì sao có timeout, semaphore và cooldown?

Model local có tài nguyên hạn chế. `Semaphore(2)` cho tối đa hai lời gọi đồng thời đi qua wrapper; hết chỗ thì từ chối ngay, không xếp hàng chờ. Timeout kết nối 2 giây, timeout đọc mặc định 15 giây. Khi lời gọi thất bại, cooldown mặc định 10 giây giúp các lần tiếp theo tạm fallback thay vì liên tục gọi lại provider lỗi. Đây là cơ chế đơn giản, không phải hệ thống retry/circuit breaker đầy đủ.

`validate()` kiểm tra đúng số vector, đủ 768 chiều, các phần tử hữu hạn và vector khác zero. Kiểm tra này bảo vệ cấu trúc dữ liệu; không thể xác nhận vector có hiểu đúng nội dung hay không.

## 6. Từ câu tìm đến kết quả

### 6.1. Header → URL → hook → HTTP

1. Header lưu chữ người dùng nhập; submit thì `preventDefault()` để không reload cả trang.
2. `encodeURIComponent()` đưa q an toàn vào URL `/?q=...#catalog`. Đây là mã hóa URL, không mã hóa bảo mật và không che giấu câu tìm.
3. Nếu submit lại đúng q, Header invalidate query sách để tải lại, hữu ích sau khi index vừa sẵn sàng.
4. HomePage đọc q/category/sort/page từ URL; có q thì mặc định `relevance`, không có q thì `featured`.
5. `useBooks` gọi Axios `/books` với size=15. Axios có base `/api`; TanStack Query cache response theo bộ tham số, khác với cache embedding backend.
6. `BookController.list()` nhận query parameter rồi gọi `BookService.search()`.

API có bộ lọc minPrice/maxPrice/inStock; HomePage hiện chỉ truyền q/categoryId/sort/page/size qua hook. Không diễn giải khả năng có trong API thành UI đã có đầy đủ control tương ứng.

### 6.2. Chọn ứng viên mà không triệt mất kết quả ngữ nghĩa

`BookService` kiểm tra q tối đa 500 ký tự theo Java `String.length()` và phân trang/bộ lọc hợp lệ. Khi AI bật, lấy sách ACTIVE theo bộ lọc với **`specification(null, ...)`**. `null` ở vị trí q là có chủ đích: nếu lọc keyword trước, sách liên quan ngữ nghĩa nhưng không chứa nguyên chuỗi q đã bị loại mất trước khi gọi model.

Ứng viên được giới hạn `maxBooks + 1` để nhận biết vượt 5.000. Bộ dữ liệu nhỏ là điều kiện của thiết kế hiện tại. `SemanticBookSearch` kiểm tra DISABLED, INDEX_LIMIT, NO_CANDIDATES rồi mới đọc trạng thái chỉ mục.

### 6.3. Kiểm tra tính mới trước khi dùng vector

`index.check(books)` đọc ID/hash/signature trong MariaDB. Cấu hình/model không khớp, thiếu document hoặc hash khác thì trả INDEXING, chưa gọi tìm vector. Có sách ngoài tập bộ lọc thì index có thể nhiều document hơn số ứng viên; kết quả sau đó được giao với tập ứng viên.

Kiểm tra này giảm việc trộn vector cũ, nhưng không khóa catalog suốt thời gian gọi Ollama. Dữ liệu có thể đổi giữa hai bước; vì vậy cần đọc lại cuối request. Nội dung thay đổi đúng lúc đang gọi model vẫn có thể ảnh hưởng thứ hạng tạm thời; job sẽ cập nhật ở lần sau.

### 6.4. SearchRequest và truy vấn MariaDB

Code đặt q, topK và threshold vào `SearchRequest`, rồi gọi `store.similaritySearch()`. Spring AI dùng model tạo vector câu tìm và adapter truy vấn MariaDB. K lấy theo số hàng index hiện hành, tối thiểu 1; **không phải luôn lấy 5 hoặc 12**. Frontend gửi size=15 cho kích thước trang sau cùng, khác K.

K bao phủ chỉ mục nhỏ để tránh bỏ sót ứng viên trước các bước lọc/gộp/phân trang ở Java. Sau truy vấn, chỉ nhận document có UUID thuộc ứng viên, score khác null và hữu hạn. Document ID được đổi lại bookId qua map, không dùng số thứ tự kết quả để suy ra sách.

Adapter 1.1.8 lọc bằng khoảng cách, tính score cho Document và cập nhật theo ID khi add. Điều kiện ngưỡng trong adapter là so sánh nghiêm ngặt; điểm đúng ranh giới có thể bị loại. Không nên diễn đạt code thành “chắc chắn lấy mọi score bằng 0,35”. [Mã adapter đúng tag v1.1.8](https://github.com/spring-projects/spring-ai/blob/v1.1.8/vector-stores/spring-ai-mariadb-store/src/main/java/org/springframework/ai/vectorstore/mariadb/MariaDBVectorStore.java).

### 6.5. Đọc lại dữ liệu nghiệp vụ và phân trang

Sau gộp thứ hạng, `BookService` lấy các ID rồi truy vấn lại sách ACTIVE, giá, tồn và bộ lọc. Từ `fresh` map, bỏ sách không còn hợp lệ. Giữ thứ tự xếp hạng cũ nếu sort=relevance, hoặc sắp theo giá/tên/ID theo lựa chọn. Sau cùng mới tính totalItems, totalPages và cắt trang.

Ví dụ còn 25 sách hợp lệ, size=15 thì totalPages=(25+15-1)/15=2 theo chia nguyên. page=0 lấy 15 sách đầu; page=1 lấy 10 sách còn lại. Trang vượt phạm vi trả items rỗng nhưng tổng vẫn đúng. Trong nhánh keyword, SQL/JPA thực hiện lọc/sort/phân trang.

Không giữ một transaction DB mở trong suốt lời gọi Ollama. `SearchCatalog.snapshot()` có transaction đọc riêng; `BookService.search()` không có `@Transactional` bao quanh. Điều này tránh giữ connection và trạng thái DB quá lâu trong khi chờ model.

## 7. Xếp hạng và fallback

### 7.1. Vì sao gộp keyword và semantic?

Người tìm đúng tên cần thấy đúng cuốn; người mô tả nhu cầu cần tìm được cuốn không khớp nguyên chữ. `HybridSearchRanker` tạo hai bảng xếp hạng rồi gộp bằng Reciprocal Rank Fusion (RRF). Không cộng trực tiếp một điểm LIKE với một điểm cosine vì chúng không cùng thang đo.

Code dùng công thức với hạng bắt đầu từ 1:

```text
RRF(book) = tổng trên các danh sách chứa book: 1 / (60 + hạng)
```

Ví dụ A đứng keyword hạng 1 và semantic hạng 2 thì điểm =1/61+1/62≈0,03252. B chỉ có semantic hạng 1 thì ≈0,01639. Đây là ví dụ tính công thức, không phải kết quả đo catalog.

Trong code còn ưu tiên **tên sách khớp hoàn toàn** trước điểm RRF, rồi dùng bookId để phá hòa ổn định. Nhánh keyword chỉ ưu tiên exact title rồi ID, không có BM25, tách từ hoặc bảng đồng nghĩa. Chuẩn hóa bỏ dấu tại Java hỗ trợ keyword trong hybrid; SQL fallback dùng LOWER/LIKE và collation database, nên không nên hứa hai nhánh xử lý không dấu giống hoàn toàn.

### 7.2. Cả lần tìm có metadata, từng sách chưa có nhãn nguồn

| `search.mode` | `search.status` | Ý nghĩa |
|---|---|---|
| keyword | EMPTY_QUERY | Duyệt sách, không nhập q |
| keyword | DISABLED | AI chưa bật hoặc không có store bean |
| keyword | INDEXING | Hash/signature hoặc document chưa sẵn sàng |
| keyword | INDEX_LIMIT | Vượt giới hạn catalog/index |
| keyword | NO_CANDIDATES | Bộ lọc không còn ứng viên; không cần gọi Ollama |
| keyword | UNAVAILABLE | Lỗi model/store hoặc tạm bận/cooldown |
| hybrid | READY | Đã chạy luồng vector và gộp keyword |

`hybrid/READY` vẫn có thể trả 0 sách. Nếu không vector nào qua ngưỡng và không keyword nào khớp, danh sách rỗng là kết quả của truy vấn, không tự biến thành SQL fallback. Nếu chỉ keyword khớp trong một lượt hybrid thì sách đó vẫn hiện; metadata không chứng minh từng sách đều được semantic chọn.

Frontend hiển thị `search.message`, ví dụ “Tìm theo ý nghĩa và từ khóa.”. Response hiện không có `matchType` hoặc score từng sách; muốn phân loại nguồn từng cuốn cần thay DTO/code và kiểm thử riêng, chưa được thực hiện trong tài liệu này.

### 7.3. Fallback thực sự nằm ở đâu?

`SemanticBookSearch.fallback()` trả danh sách rỗng kèm metadata báo không dùng hybrid. **Hàm đó chưa truy vấn SQL.** `BookService` thấy không hybrid thì đi tiếp xuống `books.findAll(specification(q,...), pageable)` để lấy keyword.

Điểm này giúp đọc code không nhầm “fallback rỗng” là “luôn trả rỗng cho người dùng”. `try/catch` giữ chức năng catalog hoạt động khi Ollama lỗi; không biến lỗi provider thành thông báo đã dùng AI.

## 8. Thực hành kiểm tra

### 8.1. Xem index trong HeidiSQL

Chỉ đọc trên database ứng dụng:

```sql
SELECT DATABASE(), VERSION();
SELECT COUNT(*) AS active_books FROM books WHERE status = 'ACTIVE';
SELECT COUNT(*) AS indexed_documents FROM book_search_vectors;
SELECT id, LEFT(content, 250) AS text_preview,
       JSON_VALUE(metadata, '$.bookId') AS book_id,
       JSON_VALUE(metadata, '$.contentHash') AS content_hash,
       JSON_VALUE(metadata, '$.modelSignature') AS model_signature
FROM book_search_vectors
LIMIT 5;
```

Hai số đếm bằng nhau là kiểm tra sơ bộ, chưa chứng minh hash/signature đúng hoặc chất lượng tốt. Không cần hiển thị 768 số để hiểu pipeline; đọc content/metadata dễ phát hiện dữ liệu sai hơn. Vector vẫn nằm trong MariaDB, dù Java nhận metadata hoặc các vector tạm thời khi gọi model.

### 8.2. Tìm qua API trước khi kết luận UI lỗi

```powershell
$query = [uri]::EscapeDataString('xây dựng thói quen nhỏ để thay đổi bản thân')
$result = Invoke-RestMethod "http://localhost:8080/api/books?q=$query&sort=relevance&page=0&size=15"
$result.search
$result.items | Select-Object id, title, author
```

Mong đợi về đường chạy: mode=hybrid, status=READY khi cấu hình và index sẵn sàng. Chưa bảo đảm câu ví dụ phải có Atomic Habits; phụ thuộc catalog/model/threshold hiện tại. Đổi q thành `Atomic Habits` giúp kiểm tra nhánh tên sách. Muốn thử trên UI, chọn Tất cả sách, Phù hợp nhất và kiểm tra Network → `/api/books` → Response.

### 8.3. Các bài thực hành để hiểu cơ chế

| Bài thử | Điều cần quan sát |
|---|---|
| Tìm tên thật của sách trong catalog | Keyword có thể tìm được, kể cả khi không có vector qua ngưỡng |
| Tìm câu mô tả nhu cầu | So sự khác biệt với tìm tên; ghi metadata và sách thực trả về |
| Đổi thể loại/sort trên UI | q được giữ, page reset; bộ lọc có thể làm mất kết quả |
| Tắt cờ semantic rồi restart | Keyword/DISABLED; ứng dụng không cần model/store bean |
| Thử AI lỗi trên môi trường test | Keyword/UNAVAILABLE, không giả báo READY |
| Đổi mô tả một sách trong database thử | Hash khác, job embed lại; không cần reset mọi bảng |
| Restart backend khi nội dung không đổi | Vector giữ trong MariaDB, không cần embed lại toàn catalog |

Chỉ thử sửa nội dung/tắt dịch vụ trên môi trường riêng khi muốn thực hành; không cần thay dữ liệu đang bán để đọc tài liệu. Không lấy câu “kinh tế” làm ngoại lệ phải trả một nhóm sách; code hiện không có ánh xạ riêng cho ví dụ này.

### 8.4. Khi chưa có kết quả

1. Kiểm tra q và các bộ lọc; chọn Tất cả sách, sort=relevance để thử cơ bản.
2. Xem metadata: keyword nghĩa là lần đó chưa dùng vector; tìm nguyên nhân theo bảng mục 7.2.
3. Kiểm tra Ollama API, model có trong `ollama list`, cờ enabled và đã restart đúng working directory chưa.
4. Kiểm tra bảng vector ở đúng database. Bảng thiếu gây UNAVAILABLE; bảng có nhưng chưa đủ/hash cũ thường gây INDEXING.
5. Giữ Ollama chạy, chờ job hoàn tất; xem log `Vector index refresh deferred (...)` nếu có.
6. Nếu hybrid/READY mà vẫn rỗng, xem content thật và ngưỡng; model có thể chấm thấp. Không sửa bằng cách viết nhánh xử lý riêng cho câu đó.

### 8.5. Đọc test để học thêm

| Test | Kiến thức được kiểm tra |
|---|---|
| `BookEmbeddingModelTest` | Prefix, vector hợp lệ, AI tắt và lỗi/cooldown |
| `BookSearchIndexTest` | Đồng bộ hash, upsert/delete, restart, dữ liệu catalog gốc |
| `HybridSearchRankerTest` | Gộp thứ hạng, exact title, không tự tạo match theo thể loại |
| `SemanticSearchApiTest` | API, fallback, dữ liệu đọc lại, lọc/sort/phân trang |
| `MariaDbVectorIntegrationTest` | Ollama/MariaDB thật trên database test có guard |

Trong `backend`, `mvn test` chạy unit/API test; vector integration chỉ bật khi có `VECTOR_TEST_DB_URL` và các biến user/password tương ứng. Test vector tạo/xóa bảng trong database **`ecobook_vector_test` riêng**, URL local có cổng tường minh; tuyệt đối không trỏ suite vào `ecobook_db`. Xem hướng dẫn hiện có trong [backend/README.md](backend/README.md).

## 9. Giới hạn và cách cải thiện

- Mô tả seed nhiều sách còn chung chung. Model chỉ nhận tên/tác giả/NXB/thể loại/mô tả được cung cấp; không được đọc toàn văn hoặc tự xác nhận nội dung sách. Bổ sung mô tả chính xác là bước có ích trước khi chỉnh ngưỡng.
- Một từ ngắn có thể thiếu ngữ cảnh; câu dài rõ nhu cầu có thể hữu ích hơn nhưng không bảo đảm. Không buộc người dùng học thuộc một câu để tìm được sách.
- Không có bảng đồng nghĩa, query expansion, reranker hoặc cá nhân hóa. Không có tracking để học từ hành vi người dùng.
- Index là dữ liệu cập nhật theo lịch, không phải giao dịch tức thời cùng `books`. Đọc lại ACTIVE/giá/tồn giúp tránh hiển thị dữ liệu nghiệp vụ cũ, nhưng không làm semantic ranking hoàn toàn miễn nhiễm với thay đổi đồng thời.
- K bao phủ toàn index và đọc metadata mỗi lần tìm phù hợp catalog nhỏ; không phải giải pháp tối ưu cho hàng trăm nghìn sách. Có vector index không chứng minh mọi câu SQL đều dùng index: phải kiểm tra execution plan khi tối ưu hiệu năng.
- Thay model/digest/prefix cần cập nhật signature và tái tạo vector cùng không gian; cùng số chiều chưa đủ để trộn vector từ hai model. `modelRevision` là cấu hình do người vận hành cập nhật, không tự dò digest mới.
- Bộ 25 câu tại `backend/src/test/resources/search-questions.csv` có nhãn kỳ vọng để thử; không phải bảo đảm sản phẩm đã đạt mọi câu. Dùng bộ câu đa dạng do nhóm duyệt, đo Hit@K/kết quả sai/độ trễ trước khi thay threshold.

## 10. Nguồn và phạm vi kiểm chứng

Nguồn chính là [PDF chương 7](Chapter7_Spring_AI.pdf), mã nguồn repo hiện tại và các file cấu hình được liên kết ở mục 11. PDF giúp học khái niệm; mã nguồn quyết định hành vi thực tế.

Tham khảo chính thức: [Spring AI EmbeddingModel](https://docs.spring.io/spring-ai/reference/api/embeddings.html), [MariaDB VectorStore](https://docs.spring.io/spring-ai/reference/api/vectordbs/mariadb.html), [mã MariaDBVectorStore v1.1.8](https://github.com/spring-projects/spring-ai/blob/v1.1.8/vector-stores/spring-ai-mariadb-store/src/main/java/org/springframework/ai/vectorstore/mariadb/MariaDBVectorStore.java), [EmbeddingGemma 300M của Google](https://huggingface.co/google/embeddinggemma-300m), [Ollama embeddings](https://docs.ollama.com/capabilities/embeddings). Trang reference online mặc định có thể chuyển sang bản mới; đối chiếu API với tag 1.1.8 và dependency của dự án.

Tài liệu này mô tả code, không nâng dependency, sửa chức năng hoặc chạy SQL trên database ứng dụng. Kết quả kiểm chứng runtime được lưu riêng trong [docs/SPRING_AI_VERIFICATION.md](docs/SPRING_AI_VERIFICATION.md); không coi ví dụ giả lập trong bài là số đo thực tế.

## 11. Đọc từng dòng code theo thứ tự hoạt động

Các mục tiếp theo gồm code thật với số dòng và giải thích từng dòng không trống. Import, annotation, trường dữ liệu, constructor, câu lệnh và các dòng tiếp nối đều được chú giải. Với file lớn chứa nhiều chức năng, chỉ trích những phần tham gia tìm kiếm; không chép checkout/auth hoặc JSX trang trí không liên quan.

| Mục code | Mở nhanh |
|---|---|
| 11.1 | [pom.xml — chọn đúng module trước khi viết Java](#file-1) |
| 11.2 | [application.yml — nối môi trường với cấu hình](#file-2) |
| 11.3 | [SemanticSearchProperties — tham số có kiểu và được kiểm tra](#file-3) |
| 11.4 | [SearchConfiguration — tạo hai bean chính](#file-4) |
| 11.5 | [V1 SQL — nơi vector được lưu bền vững](#file-5) |
| 11.6 | [BookRepository — đọc catalog và áp Specification](#file-6) |
| 11.7 | [CatalogMapper — đưa dữ liệu thật sang DTO](#file-7) |
| 11.8 | [ApiDtos — hình dạng dữ liệu trả ra API](#file-8) |
| 11.9 | [SearchCatalog — lấy dữ liệu trước khi gọi model](#file-9) |
| 11.10 | [BookSearchIndex — đồng bộ, kiểm tra độ mới, tạo Document](#file-10) |
| 11.11 | [BookEmbeddingModel — prefix đúng và kiểm soát lời gọi](#file-11) |
| 11.12 | [Header.tsx — bắt đầu một lượt tìm kiếm từ UI](#file-12) |
| 11.13 | [HomePage.tsx — URL thành tham số tìm và hiển thị kết quả](#file-13) |
| 11.14 | [useCatalog.ts — query key và request tìm kiếm](#file-14) |
| 11.15 | [axiosClient.ts — đường HTTP chung của frontend](#file-15) |
| 11.16 | [vite.config.ts — kết nối UI dev với backend](#file-16) |
| 11.17 | [contracts.ts — đọc response đúng kiểu](#file-17) |
| 11.18 | [BookController — nhận HTTP request](#file-18) |
| 11.19 | [BookService — giữ bộ lọc, nghiệp vụ và SQL fallback](#file-19) |
| 11.20 | [SemanticBookSearch — gọi VectorStore và trả trạng thái thật](#file-20) |
| 11.21 | [HybridSearchRanker — ghép thứ hạng, không tính lại cosine](#file-21) |

<a id="file-1"></a>

### 11.1. pom.xml — chọn đúng module trước khi viết Java

Nguồn: [backend/pom.xml](backend/pom.xml).

Trích phần quản lý phiên bản và module AI; các dependency web/JPA/security khác giữ theo dự án. Không thêm version riêng vào từng module Spring AI vì đã có BOM.

```text
015 |     <mapstruct.version>1.6.3</mapstruct.version>
016 |     <spring-ai.version>1.1.8</spring-ai.version>
017 |   </properties>
018 |   <dependencyManagement>
019 |     <dependencies>
020 |       <dependency>
021 |         <groupId>org.springframework.ai</groupId>
022 |         <artifactId>spring-ai-bom</artifactId>
023 |         <version>${spring-ai.version}</version>
024 |         <type>pom</type>
025 |         <scope>import</scope>
026 |       </dependency>
027 |     </dependencies>
028 |   </dependencyManagement>
029 |   <dependencies>
030 |     <dependency>
031 |       <groupId>org.springframework.ai</groupId>
032 |       <artifactId>spring-ai-ollama</artifactId>
033 |     </dependency>
034 |     <dependency>
035 |       <groupId>org.springframework.ai</groupId>
036 |       <artifactId>spring-ai-mariadb-store</artifactId>
037 |     </dependency>
038 |     <dependency>
```

| Dòng | Giải thích và lý do |
|---|---|
| 15 | Chọn Java 21 để compiler và runtime thống nhất. |
| 16 | MapStruct dùng để map Entity/DTO; không tham gia sinh vector. |
| 17 | Khóa Spring AI 1.1.8; đây là phiên bản mà code trong tài liệu đang dùng. |
| 18 | Đóng nhóm properties Maven. |
| 19 | Mở dependencyManagement/dependencies/dependency để nhập bảng quản lý phiên bản, chưa thêm thư viện runtime ở đây. |
| 20 | Mở dependencyManagement/dependencies/dependency để nhập bảng quản lý phiên bản, chưa thêm thư viện runtime ở đây. |
| 21 | Mở dependencyManagement/dependencies/dependency để nhập bảng quản lý phiên bản, chưa thêm thư viện runtime ở đây. |
| 22 | Nhóm artifact của Spring AI. |
| 23 | BOM tập hợp phiên bản tương thích giữa các module Spring AI. |
| 24 | Tham chiếu spring-ai.version đã khai báo phía trên. |
| 25 | BOM là artifact kiểu pom, không phải JAR chứa model. |
| 26 | Scope import nhập quản lý phiên bản của BOM vào project. |
| 27 | Đóng dependency BOM, danh sách và dependencyManagement. |
| 28 | Đóng dependency BOM, danh sách và dependencyManagement. |
| 29 | Đóng dependency BOM, danh sách và dependencyManagement. |
| 30 | Mở danh sách dependency thực sự và nhóm của module Ollama. |
| 31 | Mở danh sách dependency thực sự và nhóm của module Ollama. |
| 32 | Mở danh sách dependency thực sự và nhóm của module Ollama. |
| 33 | Thêm client/model embedding Ollama của Spring AI. |
| 34 | Đóng dependency Ollama. |
| 35 | Mở dependency tiếp theo trong nhóm Spring AI. |
| 36 | Mở dependency tiếp theo trong nhóm Spring AI. |
| 37 | Thêm adapter vector store MariaDB. |
| 38 | Đóng dependency store; ứng dụng sẽ tự khai báo bean thay vì thêm starter chat. |

<a id="file-2"></a>

### 11.2. application.yml — nối môi trường với cấu hình

Nguồn: [backend/src/main/resources/application.yml](backend/src/main/resources/application.yml).

Trích cấu hình import, datasource, JPA/SQL init và nhóm semantic. `${BIẾN:mặc_định}` lấy biến môi trường nếu có. Giá trị trong file local có thể ghi đè theo cơ chế cấu hình Spring Boot; không coi false ở YAML là bằng chứng AI thực tế đang tắt.

```text
004 |   config:
005 |     import: optional:file:./application-local.properties
006 |   datasource:
007 |     url: ${DB_URL:jdbc:mariadb://localhost:3306/ecobook_db}
008 |     username: ${DB_USERNAME:root}
009 |     password: ${DB_PASSWORD:}
010 |   jpa:
011 |     open-in-view: false
012 |     properties:
013 |       hibernate.jdbc.time_zone: UTC
014 |     hibernate:
015 |       ddl-auto: validate
016 |   sql:
017 |     init:
018 |       mode: never
028 | app:
029 |   search:
030 |     semantic:
031 |       enabled: ${SEMANTIC_SEARCH_ENABLED:false}
032 |       base-url: ${OLLAMA_BASE_URL:http://localhost:11434}
033 |       model: embeddinggemma
034 |       model-revision: ${OLLAMA_MODEL_REVISION:85462619ee721b466c5927d109d4cb765861907d5417b9109caebc4e614679f1}
035 |       dimensions: 768
036 |       min-similarity: 0.35
037 |       max-books: 5000
038 |       refresh-ms: 60000
039 |       timeout-seconds: 15
040 |       cooldown-seconds: 10
```

| Dòng | Giải thích và lý do |
|---|---|
| 4 | Mở nhóm cấu hình import của Spring Boot. |
| 5 | Import file local nếu tồn tại, tính từ working directory khi chạy backend. |
| 6 | Mở cấu hình datasource kết nối MariaDB. |
| 7 | URL chọn host/cổng/database; lấy DB_URL nếu được đặt. |
| 8 | User kết nối DB, mặc định root cho môi trường hiện tại. |
| 9 | Mật khẩu lấy từ môi trường/file local; không điền secret vào Git. |
| 10 | Mở cấu hình JPA. |
| 11 | Tắt Open EntityManager in View; chủ động tải dữ liệu cần thiết trước khi trả DTO. |
| 12 | Nhóm thuộc tính Hibernate, dùng UTC cho thao tác thời gian JDBC. |
| 13 | Nhóm thuộc tính Hibernate, dùng UTC cho thao tác thời gian JDBC. |
| 14 | Chỉ validate schema Entity hiện có, không tự reset/tạo nghiệp vụ. |
| 15 | Chỉ validate schema Entity hiện có, không tự reset/tạo nghiệp vụ. |
| 16 | Tắt SQL init tự động; file V1 trong repo được chạy thủ công trên đúng database. |
| 17 | Tắt SQL init tự động; file V1 trong repo được chạy thủ công trên đúng database. |
| 18 | Tắt SQL init tự động; file V1 trong repo được chạy thủ công trên đúng database. |
| 28 | Mở nhóm cấu hình riêng của ứng dụng. |
| 29 | Tạo namespace app.search.semantic để record properties bind. |
| 30 | Tạo namespace app.search.semantic để record properties bind. |
| 31 | Cờ bật AI, mặc định false; có thể bật bằng SEMANTIC_SEARCH_ENABLED hoặc file local. |
| 32 | Địa chỉ API Ollama; đây không phải URL frontend hay database. |
| 33 | Tên model được yêu cầu khi gọi Ollama. |
| 34 | Digest/revision cấu hình để phân biệt vector giữa các phiên bản model; không tự kiểm tra digest runtime. |
| 35 | 768 chiều phải khớp model, wrapper và cột VECTOR(768). |
| 36 | Ngưỡng tương đồng thử nghiệm; không phải xác suất chính xác. |
| 37 | Giới hạn catalog nhỏ để chiến lược đọc/gộp hiện tại không vượt phạm vi thiết kế. |
| 38 | Khoảng nghỉ job theo mili giây; 60000 = 60 giây sau lần trước. |
| 39 | Timeout đọc HTTP model theo giây. |
| 40 | Khoảng cooldown sau lỗi model theo giây. |

<a id="file-3"></a>

### 11.3. SemanticSearchProperties — tham số có kiểu và được kiểm tra

Nguồn: [backend/src/main/java/com/bookstore/search/SemanticSearchProperties.java](backend/src/main/java/com/bookstore/search/SemanticSearchProperties.java).

Record tạo constructor và accessor như enabled(), dimensions(). Giá trị default chỉ được dùng khi cấu hình tương ứng thiếu; các annotation validation giới hạn giá trị được phép.

```text
001 | package com.bookstore.search;
002 |
003 | import jakarta.validation.constraints.*;
004 | import org.springframework.boot.context.properties.ConfigurationProperties;
005 | import org.springframework.boot.context.properties.bind.DefaultValue;
006 | import org.springframework.validation.annotation.Validated;
007 |
008 | @Validated
009 | @ConfigurationProperties("app.search.semantic")
010 | public record SemanticSearchProperties(
011 |         @DefaultValue("false") boolean enabled,
012 |         @DefaultValue("http://localhost:11434") @NotBlank String baseUrl,
013 |         @DefaultValue("embeddinggemma") @Pattern(regexp = "embeddinggemma(?::[a-zA-Z0-9._-]+)?") String model,
014 |         @DefaultValue("85462619ee721b466c5927d109d4cb765861907d5417b9109caebc4e614679f1")
015 |         @NotBlank String modelRevision,
016 |         @DefaultValue("768") @Min(768) @Max(768) int dimensions,
017 |         @DefaultValue("0.35") @DecimalMin("0.0") @DecimalMax("1.0") double minSimilarity,
018 |         @DefaultValue("5000") @Min(1) @Max(5000) int maxBooks,
019 |         @DefaultValue("60000") @Min(1000) long refreshMs,
020 |         @DefaultValue("15") @Min(1) @Max(120) int timeoutSeconds,
021 |         @DefaultValue("10") @Min(0) @Max(300) int cooldownSeconds) {
022 |
023 |     public String signature() {
024 |         return model + ":" + modelRevision + ":" + dimensions + ":retrieval-prefix-v1";
025 |     }
026 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 4 | Bind nhóm thuộc tính app.search.semantic vào record. |
| 5 | Giá trị mặc định khi binding chưa nhận thuộc tính tương ứng. |
| 6 | Bật kiểm tra ràng buộc cấu hình trước khi sử dụng. |
| 8 | Bật Bean Validation cho các thuộc tính đã bind. |
| 9 | Tất cả trường thuộc namespace app.search.semantic; kebab-case model-revision được bind vào modelRevision. |
| 10 | Record bất biến chứa cấu hình thay vì rải chuỗi/constant trong nhiều lớp. |
| 11 | Mặc định không bật AI, để ứng dụng vẫn chạy khi chưa chuẩn bị model/vector. |
| 12 | URL Ollama không được rỗng; cấu hình timeout/HTTP nằm ở SearchConfiguration. |
| 13 | Chỉ nhận họ embeddinggemma cùng tag tùy chọn; wrapper prefix và chiều gắn với model này. |
| 14 | Revision mặc định là digest đã dùng; @NotBlank tránh signature thiếu phiên bản. |
| 15 | Revision mặc định là digest đã dùng; @NotBlank tránh signature thiếu phiên bản. |
| 16 | Min=Max=768 khóa số chiều; thay model khác không chỉ sửa YAML tùy ý. |
| 17 | Ngưỡng mặc định 0,35, giới hạn 0–1 để cấu hình truy vấn hợp lệ. |
| 18 | Giới hạn từ 1 đến 5000; không cho bật chiến lược catalog nhỏ với kích thước tùy ý. |
| 19 | refreshMs không dưới 1000 ms; lịch thực tế đọc placeholder @Scheduled, không gọi accessor này trực tiếp. |
| 20 | Timeout từ 1 đến 120 giây, tránh chờ vô hạn. |
| 21 | Cooldown 0–300 giây; 0 cho phép không nghỉ khi thử nghiệm. |
| 23 | Hàm tạo dấu nhận dạng của không gian vector/quy tắc retrieval. |
| 24 | Ghép model, revision, chiều và nhãn phiên bản prefix; đổi giá trị sẽ làm hash/signature khác để reindex. |
| 25 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 26 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-4"></a>

### 11.4. SearchConfiguration — tạo hai bean chính

Nguồn: [backend/src/main/java/com/bookstore/search/SearchConfiguration.java](backend/src/main/java/com/bookstore/search/SearchConfiguration.java).

Spring gọi các factory method để tạo đối tượng. JdbcTemplate đến từ datasource hiện có; không mở một MariaDB khác. Tạo bean không có nghĩa gọi embed ngay.

```text
001 | package com.bookstore.search;
002 |
003 | import org.springframework.ai.embedding.EmbeddingModel;
004 | import org.springframework.ai.ollama.OllamaEmbeddingModel;
005 | import org.springframework.ai.ollama.api.OllamaApi;
006 | import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
007 | import org.springframework.ai.vectorstore.VectorStore;
008 | import org.springframework.ai.vectorstore.mariadb.MariaDBVectorStore;
009 | import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
010 | import org.springframework.boot.context.properties.EnableConfigurationProperties;
011 | import org.springframework.context.annotation.Bean;
012 | import org.springframework.context.annotation.Configuration;
013 | import org.springframework.http.client.JdkClientHttpRequestFactory;
014 | import org.springframework.jdbc.core.JdbcTemplate;
015 | import org.springframework.scheduling.annotation.EnableScheduling;
016 | import org.springframework.web.client.RestClient;
017 |
018 | import java.net.http.HttpClient;
019 | import java.time.Duration;
020 |
021 | @Configuration(proxyBeanMethods = false)
022 | @EnableScheduling
023 | @EnableConfigurationProperties(SemanticSearchProperties.class)
024 | public class SearchConfiguration {
025 |     @Bean
026 |     @ConditionalOnProperty(name = "app.search.semantic.enabled", havingValue = "true")
027 |     EmbeddingModel embeddingModel(SemanticSearchProperties properties) {
028 |         var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
029 |                 .followRedirects(HttpClient.Redirect.NEVER).build();
030 |         var factory = new JdkClientHttpRequestFactory(client);
031 |         factory.setReadTimeout(Duration.ofSeconds(properties.timeoutSeconds()));
032 |
033 |         // Spring AI gọi API Ollama giúp ta; không cần tự viết request/response HTTP.
034 |         var api = OllamaApi.builder().baseUrl(properties.baseUrl())
035 |                 .restClientBuilder(RestClient.builder().requestFactory(factory)).build();
036 |         var ollama = OllamaEmbeddingModel.builder().ollamaApi(api)
037 |                 .defaultOptions(OllamaEmbeddingOptions.builder().model(properties.model())
038 |                         .dimensions(properties.dimensions()).keepAlive("30m").truncate(false).build())
039 |                 .build();
040 |         // Lớp nhỏ này chỉ thêm prefix đúng cho sách/câu tìm và giới hạn lời gọi.
041 |         return new BookEmbeddingModel(ollama, properties);
042 |     }
043 |
044 |     @Bean
045 |     @ConditionalOnProperty(name = "app.search.semantic.enabled", havingValue = "true")
046 |     VectorStore vectorStore(JdbcTemplate jdbc, EmbeddingModel embeddingModel,
047 |                            SemanticSearchProperties properties) {
048 |         // Spring AI tự tạo embedding khi add(), tự truy vấn cosine khi similaritySearch().
049 |         // Bảng do migration tạo; không tạo/xóa schema hoặc gọi Ollama khi khởi động.
050 |         return MariaDBVectorStore.builder(jdbc, embeddingModel)
051 |                 .vectorTableName("book_search_vectors").dimensions(properties.dimensions())
052 |                 .distanceType(MariaDBVectorStore.MariaDBDistanceType.COSINE)
053 |                 .initializeSchema(false).schemaValidation(false).build();
054 |     }
055 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Interface chuyển văn bản thành vector; ứng dụng phụ thuộc hợp đồng thay vì provider cụ thể. |
| 4 | Implementation Spring AI gọi model embedding qua Ollama. |
| 5 | Client API Ollama do thư viện cung cấp. |
| 6 | Các tùy chọn model, chiều, thời gian giữ model và truncate. |
| 7 | Interface thêm/xóa/tìm document; implementation được chọn trong SearchConfiguration. |
| 8 | Implementation lưu và truy vấn vector bằng MariaDB. |
| 9 | Tạo bean khi cờ semantic bật, không bắt buộc Ollama khi tắt. |
| 10 | Đăng ký record cấu hình để bind và validate. |
| 11 | Đăng ký giá trị trả về của hàm làm bean Spring. |
| 12 | Đánh dấu nơi định nghĩa các bean cấu hình. |
| 13 | Nối HTTP client JDK và timeout vào RestClient. |
| 14 | Thực thi SQL qua datasource hiện có; đọc metadata hoặc cấp kết nối cho vector store. |
| 15 | Kích hoạt xử lý annotation @Scheduled. |
| 16 | Client HTTP đồng bộ được OllamaApi sử dụng bên dưới. |
| 18 | HTTP client JDK, cấu hình thời gian kết nối và redirect. |
| 19 | Diễn đạt khoảng thời gian có đơn vị rõ ràng. |
| 21 | Lớp cấu hình không cần proxy các lời gọi giữa factory method vì dependency được truyền qua tham số. |
| 22 | Kích hoạt job @Scheduled của BookSearchIndex. |
| 23 | Đăng ký record properties để Spring bind/validate/inject. |
| 24 | Lớp nối các thành phần hạ tầng AI. |
| 25 | Đăng ký kết quả trả về làm bean EmbeddingModel. |
| 26 | Chỉ tạo model khi cờ enabled=true; tắt thì không đòi Ollama. |
| 27 | Nhận cấu hình qua dependency injection; trả interface để store không phụ thuộc wrapper cụ thể. |
| 28 | Tạo HTTP client và giới hạn thời gian thiết lập kết nối 2 giây. |
| 29 | Không tự theo redirect; URL Ollama phải là endpoint đã cấu hình. |
| 30 | Bọc client JDK thành request factory Spring. |
| 31 | Áp timeout đọc từ properties, mặc định 15 giây. |
| 33 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 34 | Builder tạo OllamaApi với base URL đã cấu hình. |
| 35 | Dùng RestClient có timeout ở trên; SDK xử lý request/response. |
| 36 | Tạo model Spring AI dùng OllamaApi này. |
| 37 | Đặt tên embedding model mặc định cho mọi request đi qua. |
| 38 | 768 chiều; giữ model trong bộ nhớ 30 phút sau hoạt động; truncate=false để input quá dài báo lỗi thay vì cắt âm thầm. Đây không phải cache kết quả tìm. |
| 39 | Hoàn tất đối tượng OllamaEmbeddingModel. |
| 40 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 41 | Trả wrapper thêm prefix/validation/giới hạn lời gọi, không viết lại HTTP provider. |
| 42 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 44 | Đăng ký bean VectorStore. |
| 45 | Store cũng chỉ tạo khi semantic bật. |
| 46 | Inject datasource qua JdbcTemplate, model vừa tạo và properties; không đọc secret thủ công. |
| 47 | Inject datasource qua JdbcTemplate, model vừa tạo và properties; không đọc secret thủ công. |
| 48 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 49 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 50 | Builder adapter MariaDB của Spring AI, gắn model để store tự tạo embedding. |
| 51 | Chọn đúng tên bảng V1 và số chiều tương ứng. |
| 52 | Cấu hình cosine, phải thống nhất với vector index trong SQL. |
| 53 | Không tự tạo schema/validate schema store lúc khởi tạo; bảng được chuẩn bị bằng V1. Bảng thiếu sẽ được xử lý thành fallback khi runtime truy cập. |
| 54 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 55 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-5"></a>

### 11.5. V1 SQL — nơi vector được lưu bền vững

Nguồn: [backend/src/main/resources/db/migration/V1__book_search_vectors.sql](backend/src/main/resources/db/migration/V1__book_search_vectors.sql).

Một dòng ứng với một Document sách. Không có foreign key sang books; code đồng bộ và lọc lại ID chịu trách nhiệm giữ liên kết. SQL này chỉ tạo bảng bổ sung, không thay books.

```text
001 | -- Chạy một lần trên database đã chọn, sau khi sao lưu; không reset dữ liệu nghiệp vụ.
002 | -- Schema tương thích MariaDBVectorStore của Spring AI 1.1.8.
003 | CREATE TABLE IF NOT EXISTS book_search_vectors (
004 |     id UUID NOT NULL PRIMARY KEY,
005 |     content TEXT,
006 |     metadata JSON,
007 |     embedding VECTOR(768) NOT NULL,
008 |     VECTOR INDEX book_search_vectors_embedding_idx (embedding) DISTANCE=cosine
009 | ) ENGINE=InnoDB;
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Chú thích yêu cầu chọn database/sao lưu và chỉ rõ adapter phiên bản phù hợp. |
| 2 | Chú thích yêu cầu chọn database/sao lưu và chỉ rõ adapter phiên bản phù hợp. |
| 3 | Tạo bảng nếu chưa tồn tại; không sửa kiểu cột của bảng đã có. |
| 4 | UUID làm khóa chính document, phục vụ cập nhật theo ID ổn định. |
| 5 | Lưu text gốc Document, chưa bao gồm prefix retrieval mà wrapper thêm khi embed. |
| 6 | Metadata JSON chứa bookId/title/contentHash/modelSignature; không chứa giá/tồn làm nguồn dữ liệu chính thức. |
| 7 | Cột chuyên dụng lưu vector đủ 768 phần tử; NOT NULL ngăn hàng không có embedding. |
| 8 | Tạo vector index theo cosine; không khẳng định mọi truy vấn đều được optimizer dùng index. |
| 9 | Dùng InnoDB và kết thúc câu CREATE TABLE. |

<a id="file-6"></a>

### 11.6. BookRepository — đọc catalog và áp Specification

Nguồn: [backend/src/main/java/com/bookstore/repository/BookRepository.java](backend/src/main/java/com/bookstore/repository/BookRepository.java).

Trích phần đọc phục vụ search. JpaRepository cung cấp CRUD; JpaSpecificationExecutor cung cấp findAll(specification, pageable/sort). Các hàm khóa/trừ kho cuối file thuộc commerce, không tham gia embedding.

```text
001 | package com.bookstore.repository;
002 |
003 | import com.bookstore.entity.Book;
004 | import jakarta.persistence.LockModeType;
005 | import org.springframework.data.jpa.repository.*;
006 | import org.springframework.data.domain.Pageable;
007 |
008 | import java.util.*;
009 |
010 | public interface BookRepository extends JpaRepository<Book, Integer>, JpaSpecificationExecutor<Book> {
011 |     @EntityGraph(attributePaths = {"category", "author", "publisher"})
012 |     List<Book> findByStatusOrderByIdAsc(String status, Pageable pageable);
013 |
014 |     @Override
015 |     @EntityGraph(attributePaths = {"category", "author", "publisher"})
016 |     Optional<Book> findById(Integer id);
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Nhập kiểu Book để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 4 | Nhập kiểu LockModeType để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 5 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 6 | Nhập kiểu Pageable để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 8 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 10 | Kế thừa repository Entity Book với khóa Integer và khả năng truy vấn theo Specification. Spring Data tạo implementation lúc khởi động. |
| 11 | EntityGraph tải category/author/publisher trong lần đọc, tránh truy cập quan hệ lazy sau khi transaction snapshot kết thúc. |
| 12 | Tên method được Spring Data diễn giải: lọc status, sắp ID tăng, giới hạn theo Pageable; không tự viết query vector. |
| 14 | Ghi đè findById của repository để thêm chiến lược tải quan hệ. |
| 15 | Xem chi tiết cũng tải ba quan hệ cần cho DTO. |
| 16 | Optional biểu diễn có thể không có sách theo ID. |

<a id="file-7"></a>

### 11.7. CatalogMapper — đưa dữ liệu thật sang DTO

Nguồn: [backend/src/main/java/com/bookstore/mapper/CatalogMapper.java](backend/src/main/java/com/bookstore/mapper/CatalogMapper.java).

MapStruct sinh implementation khi compile. Không tạo embedding và không sinh mô tả nội dung. Trích phần map sách/thể loại; mapping account không liên quan tìm kiếm.

```text
001 | package com.bookstore.mapper;
002 |
003 | import com.bookstore.entity.*;
004 | import com.bookstore.dto.ApiDtos.*;
005 | import org.mapstruct.*;
006 |
007 | @Mapper(componentModel = "spring")
008 | public interface CatalogMapper {
009 |     @Mapping(target = "author", source = "author.name")
010 |     @Mapping(target = "publisher", source = "publisher.name")
011 |     @Mapping(target = "category", source = "category.name")
012 |     @Mapping(target = "categoryId", source = "category.id")
013 |     BookResponse book(Book book);
014 |
015 |     CategoryResponse category(Category category);
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 4 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 5 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 7 | Sinh mapper có thể inject làm bean Spring. |
| 8 | Interface khai báo quy tắc chuyển đổi. |
| 9 | Đổi quan hệ author thành chuỗi author.name trong DTO. |
| 10 | Đổi quan hệ publisher thành tên NXB. |
| 11 | Đổi quan hệ category thành tên thể loại thật. |
| 12 | Giữ thêm category.id để frontend/bộ lọc dùng. |
| 13 | Khai báo map Book → BookResponse; trường cùng tên tương thích được mapper sinh tự động. |
| 15 | Map danh mục thành CategoryResponse, không có xử lý AI. |

<a id="file-8"></a>

### 11.8. ApiDtos — hình dạng dữ liệu trả ra API

Nguồn: [backend/src/main/java/com/bookstore/dto/ApiDtos.java](backend/src/main/java/com/bookstore/dto/ApiDtos.java).

Chỉ trích DTO catalog. Java record có accessor/constructor và được Jackson chuyển thành JSON; không cần trả Entity trực tiếp cho frontend. Giá tiền trong backend dùng BigDecimal.

```text
001 | package com.bookstore.dto;
002 |
003 | import jakarta.validation.constraints.*;
004 |
005 | import java.math.BigDecimal;
006 | import java.time.Instant;
007 | import java.util.List;
008 |
009 | public final class ApiDtos {
010 |     private ApiDtos() {
011 |     }
012 |
013 |     public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {
014 |     }
015 |
016 |     public record SearchMetadata(String mode, String status, String message) {
017 |     }
018 |
019 |     public record BookSearchResponse(List<BookResponse> items, int page, int size, long totalItems,
020 |                                      int totalPages, SearchMetadata search) {
021 |     }
022 |
023 |     public record CategoryResponse(Integer id, String name, String slug) {
024 |     }
025 |
026 |     public record BookResponse(Integer id, String title, String author, String publisher, String category,
027 |                                Integer categoryId, BigDecimal price, BigDecimal originalPrice, int stock,
028 |                                String coverUrl,
029 |                                BigDecimal rating, String description, boolean bestseller, boolean newRelease) {
030 |     }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 5 | Số thập phân chính xác cho giá tiền và bộ lọc giá. |
| 6 | Nhập kiểu Instant để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 7 | Kiểu danh sách có thứ tự; dùng cho input/output và thứ hạng. |
| 9 | Lớp gom DTO final, không dùng làm Entity hoặc bean service. |
| 10 | Constructor private vì chỉ sử dụng các record lồng bên trong. |
| 11 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 13 | Trang generic có items, page, size và tổng; BookSearchResponse thêm metadata tìm kiếm. |
| 14 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 16 | Mode/status/message nói về cả request; không chứa nguồn match của từng item. |
| 17 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 19 | Trang tìm kiếm mang danh sách BookResponse và thông tin phân trang. |
| 20 | Thêm tổng số trang và SearchMetadata để UI không tự đoán có dùng AI. |
| 21 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 23 | DTO danh mục cho UI hiển thị tên và lấy ID lọc. |
| 24 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 26 | Đầu DTO sách: ID, tên và tên các quan hệ đã được mapper chuyển thành chuỗi. |
| 27 | ID thể loại, giá hiện tại/giá gốc và tồn lấy từ database nghiệp vụ. |
| 28 | URL ảnh bìa hiển thị; không gửi ảnh vào model embedding text. |
| 29 | Rating, mô tả, nhãn bestseller/newRelease; mô tả dùng tạo Document, hai nhãn không tự biến thành nội dung sách. |
| 30 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-9"></a>

### 11.9. SearchCatalog — lấy dữ liệu trước khi gọi model

Nguồn: [backend/src/main/java/com/bookstore/search/SearchCatalog.java](backend/src/main/java/com/bookstore/search/SearchCatalog.java).

Đây là điểm bắt đầu của mỗi lần job lấy snapshot. Component riêng giúp @Transactional được áp dụng qua lời gọi bean khác, không bị vấn đề self-invocation.

```text
001 | package com.bookstore.search;
002 |
003 | import com.bookstore.dto.ApiDtos.BookResponse;
004 | import com.bookstore.mapper.CatalogMapper;
005 | import com.bookstore.repository.BookRepository;
006 | import org.springframework.data.domain.PageRequest;
007 | import org.springframework.stereotype.Component;
008 | import org.springframework.transaction.annotation.Transactional;
009 |
010 | import java.util.List;
011 |
012 | @Component
013 | public class SearchCatalog {
014 |     private final BookRepository books;
015 |     private final CatalogMapper mapper;
016 |
017 |     public SearchCatalog(BookRepository books, CatalogMapper mapper) {
018 |         this.books = books;
019 |         this.mapper = mapper;
020 |     }
021 |
022 |     @Transactional(readOnly = true)
023 |     public List<BookResponse> snapshot(int limit) {
024 |         return books.findByStatusOrderByIdAsc("ACTIVE", PageRequest.of(0, limit + 1))
025 |                 .stream().map(mapper::book).toList();
026 |     }
027 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | DTO sách tách khỏi Entity/JPA; mang dữ liệu đã đọc sang luồng AI. |
| 4 | MapStruct chuyển Entity thành DTO, lấy tên từ các quan hệ. |
| 5 | Spring Data truy cập bảng sách và các quan hệ cần thiết. |
| 6 | Tạo yêu cầu trang có offset/size để giới hạn lượng sách đọc. |
| 7 | Đăng ký đối tượng để Spring quản lý và inject. |
| 8 | Đặt ranh giới transaction; dùng readOnly cho việc đọc, không bọc HTTP Ollama. |
| 10 | Kiểu danh sách có thứ tự; dùng cho input/output và thứ hạng. |
| 12 | Đăng ký bean catalog đọc cho job. |
| 13 | Lớp chỉ chịu trách nhiệm lấy snapshot sách. |
| 14 | Repository truy cập bảng books. |
| 15 | Mapper chuyển dữ liệu quan hệ thành DTO dùng độc lập ngoài transaction. |
| 17 | Constructor injection, Spring cung cấp repository và mapper. |
| 18 | Giữ repository trên đối tượng. |
| 19 | Giữ mapper trên đối tượng. |
| 20 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 22 | Transaction đọc chỉ bao quanh snapshot; kết thúc trước khi job gọi Ollama. |
| 23 | Nhận giới hạn catalog từ cấu hình, trả danh sách DTO. |
| 24 | Lấy ACTIVE, thứ tự ID tăng, đọc limit+1 để biết catalog vượt giới hạn thay vì âm thầm cắt tại limit. |
| 25 | Đổi từng Entity sang BookResponse rồi thu thành list; không gọi model ở đây. |
| 26 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 27 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-10"></a>

### 11.10. BookSearchIndex — đồng bộ, kiểm tra độ mới, tạo Document

Nguồn: [backend/src/main/java/com/bookstore/search/BookSearchIndex.java](backend/src/main/java/com/bookstore/search/BookSearchIndex.java).

Đọc file theo hai đường: job đi refresh() → snapshot/entries → Document → store.add(); request tìm đi check() → entries/hash. Hàm helper ở cuối giải thích cách ID/text/hash được tạo.

```text
001 | package com.bookstore.search;
002 |
003 | import com.bookstore.dto.ApiDtos.BookResponse;
004 | import org.slf4j.Logger;
005 | import org.slf4j.LoggerFactory;
006 | import org.springframework.ai.document.Document;
007 | import org.springframework.ai.vectorstore.VectorStore;
008 | import org.springframework.beans.factory.ObjectProvider;
009 | import org.springframework.jdbc.core.JdbcTemplate;
010 | import org.springframework.scheduling.annotation.Scheduled;
011 | import org.springframework.stereotype.Component;
012 |
013 | import java.nio.charset.StandardCharsets;
014 | import java.security.MessageDigest;
015 | import java.security.NoSuchAlgorithmException;
016 | import java.util.*;
017 |
018 | @Component
019 | public class BookSearchIndex {
020 |     private static final Logger log = LoggerFactory.getLogger(BookSearchIndex.class);
021 |     private final SearchCatalog catalog;
022 |     private final VectorStore store;
023 |     private final JdbcTemplate jdbc;
024 |     private final SemanticSearchProperties properties;
025 |     private volatile boolean catalogLimitExceeded;
026 |
027 |     public BookSearchIndex(SearchCatalog catalog, ObjectProvider<VectorStore> stores,
028 |                            JdbcTemplate jdbc, SemanticSearchProperties properties) {
029 |         this.catalog = catalog;
030 |         this.store = stores.getIfAvailable();
031 |         this.jdbc = jdbc;
032 |         this.properties = properties;
033 |     }
034 |
035 |     public State check(List<BookResponse> books) {
036 |         if (catalogLimitExceeded) {
037 |             return new State("INDEX_LIMIT", 0);
038 |         }
039 |         var entries = entries();
040 |         if (entries.size() > properties.maxBooks()) {
041 |             return new State("INDEX_LIMIT", 0);
042 |         }
043 |         if (entries.values().stream().anyMatch(entry -> !properties.signature().equals(entry.signature()))) {
044 |             return new State("INDEXING", 0);
045 |         }
046 |         for (var book : books) {
047 |             var stored = entries.get(documentId(book.id()));
048 |             if (stored == null || !hash(book).equals(stored.hash())) {
049 |                 return new State("INDEXING", 0);
050 |             }
051 |         }
052 |         return new State("READY", entries.size());
053 |     }
054 |
055 |     @Scheduled(initialDelayString = "${app.search.semantic.initial-delay-ms:5000}",
056 |             fixedDelayString = "${app.search.semantic.refresh-ms:60000}")
057 |     public synchronized void refresh() {
058 |         if (!properties.enabled() || store == null) {
059 |             return;
060 |         }
061 |         try {
062 |             // Snapshot kết thúc transaction đọc trước khi Spring AI gọi Ollama.
063 |             var books = catalog.snapshot(properties.maxBooks());
064 |             catalogLimitExceeded = books.size() > properties.maxBooks();
065 |             if (catalogLimitExceeded) {
066 |                 return;
067 |             }
068 |             var existing = entries();
069 |             var activeIds = new HashSet<String>();
070 |             var changed = new ArrayList<Document>();
071 |             for (var book : books) {
072 |                 String id = documentId(book.id());
073 |                 activeIds.add(id);
074 |                 var stored = existing.get(id);
075 |                 if (stored == null || !hash(book).equals(stored.hash())
076 |                         || !properties.signature().equals(stored.signature())) {
077 |                     // Document = text để embedding + metadata để liên kết về sách thật.
078 |                     changed.add(Document.builder().id(id).text(text(book))
079 |                             .metadata(Map.of("bookId", book.id(), "title", book.title(),
080 |                                     "contentHash", hash(book), "modelSignature", properties.signature())).build());
081 |                 }
082 |             }
083 |             var removed = existing.keySet().stream().filter(id -> !activeIds.contains(id)).toList();
084 |             if (!removed.isEmpty()) {
085 |                 store.delete(removed);
086 |             }
087 |             for (int start = 0; start < changed.size(); start += 16) {
088 |                 // Spring AI tạo vector qua EmbeddingModel rồi upsert theo ID vào MariaDB.
089 |                 // Lô đã ghi thành công được giữ lại nếu lô sau lỗi; lần quét sau chỉ làm phần thiếu.
090 |                 store.add(changed.subList(start, Math.min(start + 16, changed.size())));
091 |             }
092 |         } catch (RuntimeException e) {
093 |             log.warn("Vector index refresh deferred ({})", e.getClass().getSimpleName());
094 |         }
095 |     }
096 |
097 |     private Map<String, Entry> entries() {
098 |         // Chỉ đọc ID/hash/signature, không tải mảng embedding vào RAM.
099 |         var rows = jdbc.query("""
100 |                 SELECT id, JSON_VALUE(metadata, '$.contentHash'), JSON_VALUE(metadata, '$.modelSignature')
101 |                 FROM book_search_vectors LIMIT ?
102 |                 """, (rs, row) -> new Entry(rs.getString(1), rs.getString(2), rs.getString(3)),
103 |                 properties.maxBooks() + 1);
104 |         var result = new HashMap<String, Entry>();
105 |         rows.forEach(entry -> result.put(entry.id(), entry));
106 |         return result;
107 |     }
108 |
109 |     public static String documentId(int bookId) {
110 |         return UUID.nameUUIDFromBytes(("bookstore:book:" + bookId).getBytes(StandardCharsets.UTF_8)).toString();
111 |     }
112 |
113 |     public static String text(BookResponse book) {
114 |         String description = Objects.toString(book.description(), "")
115 |                 .replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").strip();
116 |         String value = "Tên sách: " + book.title()
117 |                 + "\nTác giả: " + Objects.toString(book.author(), "")
118 |                 + "\nNhà xuất bản: " + Objects.toString(book.publisher(), "")
119 |                 + "\nThể loại: " + book.category()
120 |                 + "\nNội dung: " + description;
121 |         int end = value.offsetByCodePoints(0, Math.min(value.codePointCount(0, value.length()), 1500));
122 |         return value.substring(0, end);
123 |     }
124 |
125 |     String hash(BookResponse book) {
126 |         try {
127 |             String input = properties.signature() + "\n" + book.title() + "\n" + text(book);
128 |             return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
129 |                     .digest(input.getBytes(StandardCharsets.UTF_8)));
130 |         } catch (NoSuchAlgorithmException e) {
131 |             throw new IllegalStateException("SHA-256 is unavailable", e);
132 |         }
133 |     }
134 |
135 |     private record Entry(String id, String hash, String signature) {
136 |     }
137 |
138 |     public record State(String status, int count) {
139 |     }
140 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | DTO sách tách khỏi Entity/JPA; mang dữ liệu đã đọc sang luồng AI. |
| 4 | Giao diện ghi log của ứng dụng. |
| 5 | Tạo logger gắn với lớp để xác định nguồn log. |
| 6 | Đơn vị text/ID/metadata mà Spring AI dùng để lưu và truy xuất. |
| 7 | Interface thêm/xóa/tìm document; implementation được chọn trong SearchConfiguration. |
| 8 | Cho phép lấy bean tùy chọn; AI tắt không có VectorStore vẫn khởi động được. |
| 9 | Thực thi SQL qua datasource hiện có; đọc metadata hoặc cấp kết nối cho vector store. |
| 10 | Annotation đăng ký job đồng bộ nền, không phải lời gọi từ controller. |
| 11 | Đăng ký đối tượng để Spring quản lý và inject. |
| 13 | Chỉ định UTF-8 nhất quán khi tạo UUID/hash từ chuỗi. |
| 14 | Tạo hash SHA-256 để nhận biết nội dung đổi; không tạo embedding. |
| 15 | Kiểu lỗi khi thuật toán hash không được runtime cung cấp. |
| 16 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 18 | Đăng ký bean có job nền và hàm kiểm tra index. |
| 19 | Đầu mối quản lý chỉ mục vector; không lưu toàn bộ mảng vector trong field. |
| 20 | Logger chung của lớp; chỉ ghi loại lỗi khi job thất bại. |
| 21 | Bean đọc snapshot có transaction riêng. |
| 22 | Store thêm/xóa/truy vấn vector, có thể null khi AI tắt. |
| 23 | JDBC đọc ID/hash/signature trực tiếp, không gọi model. |
| 24 | Giữ cấu hình phục vụ hash/giới hạn và điều kiện chạy. |
| 25 | Cờ volatile giúp request nhìn thấy trạng thái vượt giới hạn do job cập nhật. |
| 27 | Constructor nhận catalog/JDBC/properties và provider store tùy chọn. |
| 28 | Constructor nhận catalog/JDBC/properties và provider store tùy chọn. |
| 29 | Gắn catalog. |
| 30 | Lấy store nếu có, không làm app lỗi chỉ vì AI tắt. |
| 31 | Gắn JDBC dùng chung datasource. |
| 32 | Gắn cấu hình. |
| 33 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 35 | Kiểm tra vector của tập sách ứng viên trước khi cho request sử dụng. |
| 36 | Ưu tiên cờ catalog vượt giới hạn từ lần job gần nhất. |
| 37 | Thông báo giới hạn, count=0 để nhánh trên không tìm vector. |
| 38 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 39 | Đọc metadata hiện lưu trong MariaDB. |
| 40 | Phát hiện bảng index vượt giới hạn dù cờ catalog chưa được cập nhật. |
| 41 | Trả INDEX_LIMIT cho trường hợp số document quá lớn. |
| 42 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 43 | Nếu bất kỳ entry nào khác modelSignature hiện hành, chưa dùng chung index. |
| 44 | Trả INDEXING để chờ job thay vector đúng cấu hình. |
| 45 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 46 | Kiểm tra từng sách trong tập ứng viên của request. |
| 47 | Tạo lại UUID từ bookId để tra entry đúng. |
| 48 | Thiếu entry hoặc contentHash khác nghĩa là vector chưa đồng bộ nội dung sách. |
| 49 | Tạm dùng keyword, chờ job đồng bộ. |
| 50 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 51 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 52 | READY chứa số document trong bảng, không phải số ứng viên sau bộ lọc và cũng không phải số kết quả. |
| 53 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 55 | Đặt độ trễ lần job đầu, mặc định 5000 ms. |
| 56 | fixedDelay tính từ khi job trước kết thúc; mặc định 60000 ms. |
| 57 | synchronized ngăn hai lời gọi refresh trên cùng instance chạy chồng; không khóa database/toàn hệ thống. |
| 58 | AI tắt hoặc không có store thì kết thúc job trước khi đụng bảng vector. |
| 59 | Thoát ngay trong trường hợp tắt. |
| 60 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 61 | Bọc xử lý đồng bộ để một lỗi model/DB không làm job văng ra ngoài. |
| 62 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 63 | Đọc DTO trong transaction riêng; sau khi hàm trả mới gọi model. |
| 64 | Lưu cờ vượt giới hạn dựa vào snapshot limit+1. |
| 65 | Không tạo chỉ mục cắt cụt nếu catalog quá lớn. |
| 66 | Dừng lần đồng bộ này. |
| 67 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 68 | Đọc các entry đã có để so với catalog. |
| 69 | Set UUID còn hoạt động, dùng tìm entry cần xóa. |
| 70 | Danh sách Document cần embed mới/cập nhật. |
| 71 | Duyệt toàn snapshot ACTIVE. |
| 72 | Tính UUID ổn định của cuốn hiện tại. |
| 73 | Ghi nhận UUID còn cần tồn tại. |
| 74 | Tra metadata đã lưu theo UUID. |
| 75 | Chọn sách mới hoặc có hash nội dung khác. |
| 76 | Cũng chọn sách có modelSignature khác, dù nội dung chữ giống nhau. |
| 77 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 78 | Builder tạo Document với ID ổn định và text catalog đã làm sạch. |
| 79 | Metadata liên kết bookId, cung cấp title cho prefix model. |
| 80 | Lưu hash/signature để lần job/request sau kiểm tra; build và đưa vào changed. Metadata này không tự thay thế text embedding. |
| 81 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 82 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 83 | Lấy UUID trong index không thuộc snapshot ACTIVE, gồm sách bị xóa/ngừng hoạt động. |
| 84 | Không gọi delete nếu không có gì xóa. |
| 85 | Spring AI xóa những document ID đã hết hiệu lực. |
| 86 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 87 | Chia changed thành lô tối đa 16; start tăng 16 sau mỗi lượt. |
| 88 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 89 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 90 | Gửi subList đến store.add; min tránh vượt cuối list. Store gọi model rồi ghi MariaDB, không cần gọi embed riêng lần nữa ở job. |
| 91 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 92 | Bắt lỗi runtime của đọc index, embedding hoặc ghi store. |
| 93 | Ghi loại exception, không ghi raw response hoặc nội dung tìm của người dùng; lần job sau thử lại. |
| 94 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 95 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 97 | Hàm chỉ đọc metadata index thành map theo ID. |
| 98 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 99 | Dùng SQL nhiều dòng (text block Java) qua JdbcTemplate. |
| 100 | Chọn id và trích hai trường trong JSON; không SELECT cột embedding. |
| 101 | Giới hạn số hàng bằng tham số bind; không nối input người dùng vào SQL. |
| 102 | RowMapper đổi ba cột SQL sang record Entry; row là chỉ số hàng do JDBC cung cấp. |
| 103 | Đọc maxBooks+1 để phát hiện vượt giới hạn. |
| 104 | Khởi tạo map ID → Entry để tra nhanh. |
| 105 | Đưa từng Entry vào map. |
| 106 | Trả map metadata, không phải vector cache. |
| 107 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 109 | Helper dùng chung cho job và request để ID luôn nhất quán. |
| 110 | Từ chuỗi namespace/bookId UTF-8 tạo UUID xác định; không tạo random UUID mỗi lần đồng bộ. |
| 111 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 113 | Ghép dữ liệu thật của sách thành text cho model. |
| 114 | Description null đổi thành chuỗi rỗng. |
| 115 | Bỏ thẻ HTML, gộp khoảng trắng, xóa trắng hai đầu; không thêm nội dung suy đoán. |
| 116 | Bắt đầu text bằng tên sách. |
| 117 | Nối tên tác giả, null thành rỗng. |
| 118 | Nối nhà xuất bản, null thành rỗng. |
| 119 | Nối thể loại thật, không ánh xạ thêm chủ đề. |
| 120 | Nối mô tả thật đã làm sạch. |
| 121 | Lấy vị trí cắt tương ứng tối đa 1500 code point, tránh cắt giữa surrogate pair. |
| 122 | Trả phần text đã giới hạn; prefix được wrapper thêm ở bước sau. |
| 123 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 125 | Tạo hash nội dung cho một cuốn sách, package-private để test truy cập. |
| 126 | Bắt lỗi checked của thuật toán hash. |
| 127 | Hash bao gồm signature/title/text; giá và tồn không ở đây nên thay chúng không embed lại. |
| 128 | Chọn SHA-256 và chuẩn bị chuyển bytes hash thành chuỗi hex. |
| 129 | Hash các bytes UTF-8 của input; đây là dấu kiểm tra thay đổi, không biểu diễn nghĩa. |
| 130 | Xử lý runtime không có thuật toán SHA-256. |
| 131 | Chuyển sang IllegalStateException để lớp trên xử lý, giữ cause cho lỗi thuật toán nội bộ. |
| 132 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 133 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 135 | Record nội bộ chứa ba cột metadata; không chứa mảng embedding. |
| 136 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 138 | Record trạng thái và số entry để SemanticBookSearch quyết định có truy vấn hay không. |
| 139 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 140 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-11"></a>

### 11.11. BookEmbeddingModel — prefix đúng và kiểm soát lời gọi

Nguồn: [backend/src/main/java/com/bookstore/search/BookEmbeddingModel.java](backend/src/main/java/com/bookstore/search/BookEmbeddingModel.java).

Decorator triển khai đúng interface Spring AI rồi ủy quyền cho model Ollama. Ingestion đi qua getEmbeddingContent + call theo lô, tìm kiếm đi qua embed(String) + call. embed(Document) vẫn được hỗ trợ khi code khác gọi trực tiếp.

```text
001 | package com.bookstore.search;
002 |
003 | import org.springframework.ai.document.Document;
004 | import org.springframework.ai.embedding.*;
005 |
006 | import java.util.List;
007 | import java.util.concurrent.Semaphore;
008 |
009 | /** Giữ nguyên API Spring AI, chỉ bổ sung quy tắc retrieval của EmbeddingGemma. */
010 | public final class BookEmbeddingModel implements EmbeddingModel {
011 |     private final EmbeddingModel ollama;
012 |     private final SemanticSearchProperties properties;
013 |     private final Semaphore calls = new Semaphore(2);
014 |     private volatile long blockedUntil;
015 |
016 |     public BookEmbeddingModel(EmbeddingModel ollama, SemanticSearchProperties properties) {
017 |         this.ollama = ollama;
018 |         this.properties = properties;
019 |     }
020 |
021 |     @Override
022 |     public String getEmbeddingContent(Document document) {
023 |         // VectorStore.add() dùng hàm này cho từng sách trước khi tạo embedding theo lô.
024 |         return "title: " + document.getMetadata().getOrDefault("title", "none")
025 |                 + " | text: " + document.getText();
026 |     }
027 |
028 |     @Override
029 |     public float[] embed(Document document) {
030 |         return call(new EmbeddingRequest(List.of(getEmbeddingContent(document)), null))
031 |                 .getResult().getOutput();
032 |     }
033 |
034 |     @Override
035 |     public float[] embed(String query) {
036 |         // VectorStore.similaritySearch() gọi overload này cho câu tìm, không phải sách.
037 |         return call(new EmbeddingRequest(List.of("task: search result | query: " + query), null))
038 |                 .getResult().getOutput();
039 |     }
040 |
041 |     @Override
042 |     public EmbeddingResponse call(EmbeddingRequest request) {
043 |         if (System.currentTimeMillis() < blockedUntil || !calls.tryAcquire()) {
044 |             throw new IllegalStateException("Embedding is temporarily busy");
045 |         }
046 |         try {
047 |             var response = ollama.call(request);
048 |             if (response.getResults().size() != request.getInstructions().size()) {
049 |                 throw new IllegalStateException("Unexpected embedding count");
050 |             }
051 |             for (var embedding : response.getResults()) {
052 |                 validate(embedding.getOutput());
053 |             }
054 |             return response;
055 |         } catch (RuntimeException e) {
056 |             blockedUntil = System.currentTimeMillis() + properties.cooldownSeconds() * 1000L;
057 |             // Không đưa response của provider hoặc nội dung câu tìm vào log/lỗi public.
058 |             throw new IllegalStateException("Embedding is temporarily unavailable");
059 |         } finally {
060 |             calls.release();
061 |         }
062 |     }
063 |
064 |     private void validate(float[] vector) {
065 |         if (vector == null || vector.length != dimensions()) {
066 |             throw new IllegalStateException("Unexpected embedding dimensions");
067 |         }
068 |         double norm = 0;
069 |         for (float value : vector) {
070 |             if (!Float.isFinite(value)) {
071 |                 throw new IllegalStateException("Invalid embedding value");
072 |             }
073 |             norm += (double) value * value;
074 |         }
075 |         if (norm == 0) {
076 |             throw new IllegalStateException("Empty embedding");
077 |         }
078 |     }
079 |
080 |     @Override
081 |     public int dimensions() {
082 |         return properties.dimensions();
083 |     }
084 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Đơn vị text/ID/metadata mà Spring AI dùng để lưu và truy xuất. |
| 4 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 6 | Kiểu danh sách có thứ tự; dùng cho input/output và thứ hạng. |
| 7 | Giới hạn số lời gọi model đồng thời, không dùng để lưu vector. |
| 9 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 10 | Lớp final không thiết kế kế thừa; implements để store dùng như EmbeddingModel bình thường. |
| 11 | Model Ollama thật được bọc bên trong, tránh wrapper gọi lại chính nó. |
| 12 | Cấu hình chiều và cooldown. |
| 13 | Hai permit cho tối đa hai lời gọi đang xử lý, không phải hai người dùng đăng nhập. |
| 14 | Mốc mili giây được phép gọi lại; volatile giúp các thread thấy cập nhật. |
| 16 | Nhận model delegate và cấu hình qua constructor. |
| 17 | Giữ delegate. |
| 18 | Giữ properties. |
| 19 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 21 | Xác nhận hàm ghi đè hợp đồng EmbeddingModel; compiler kiểm tra chữ ký hàm. |
| 22 | Chọn nội dung embedding của một Document, dùng khi xử lý batch add. |
| 23 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 24 | Prefix title lấy metadata; nếu thiếu dùng none. |
| 25 | Ghép text gốc vào định dạng retrieval cho document. |
| 26 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 28 | Xác nhận hàm ghi đè hợp đồng EmbeddingModel; compiler kiểm tra chữ ký hàm. |
| 29 | Overload nhận Document; khác overload String cho câu tìm. |
| 30 | Tạo request một input đã định dạng document; options=null để dùng mặc định của delegate. |
| 31 | Lấy kết quả đầu rồi lấy mảng float vector; không trả văn bản chat. |
| 32 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 34 | Xác nhận hàm ghi đè hợp đồng EmbeddingModel; compiler kiểm tra chữ ký hàm. |
| 35 | Overload nhận chuỗi query, được đường tìm kiếm của store sử dụng. |
| 36 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 37 | Thêm prefix nhiệm vụ search result, tạo request một input, gọi wrapper call để có giới hạn/validation. |
| 38 | Lấy vector của câu tìm từ kết quả đầu tiên. |
| 39 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 41 | Xác nhận hàm ghi đè hợp đồng EmbeddingModel; compiler kiểm tra chữ ký hàm. |
| 42 | Điểm chung gửi EmbeddingRequest tới Ollama, kể cả request theo lô. |
| 43 | Nếu đang cooldown thì short-circuit; nếu hết permit thì tryAcquire=false. Không chặn thread chờ permit. |
| 44 | Báo bận để luồng tìm kiếm fallback; do chưa acquire thì không chạy finally release phía dưới. |
| 45 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 46 | Chỉ vào try sau khi acquire permit thành công. |
| 47 | Thực sự gọi delegate Spring AI/Ollama; giữ nguyên các input đã thêm prefix, không thêm lần hai. |
| 48 | Kiểm tra mỗi input có đúng một embedding output. |
| 49 | Số lượng sai thì từ chối cả response thay vì ghép nhầm sách với vector. |
| 50 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 51 | Duyệt mọi embedding trong batch. |
| 52 | Kiểm tra cấu trúc vector trước khi cho store ghi database. |
| 53 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 54 | Response hợp lệ được trả nguyên cho caller/store. |
| 55 | Bắt lỗi provider và lỗi validation runtime. |
| 56 | Đặt thời điểm hết cooldown; nhân 1000L đổi giây sang mili giây với kiểu long. |
| 57 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 58 | Báo lỗi chung, không lộ response/query hoặc secret của provider. |
| 59 | finally chạy dù thành công hay lỗi sau khi đã acquire. |
| 60 | Trả permit để request sau không bị kẹt do rò permit. |
| 61 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 62 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 64 | Helper kiểm tra một mảng float, không đánh giá chất lượng ngữ nghĩa. |
| 65 | Loại null hoặc số chiều khác cấu hình. |
| 66 | Báo lỗi dimension để không ghi dữ liệu sai schema. |
| 67 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 68 | Tích lũy bình phương độ dài bằng double để kiểm tra khác zero. |
| 69 | Duyệt từng tọa độ vector. |
| 70 | Loại NaN và vô cực; các giá trị âm hữu hạn vẫn hợp lệ. |
| 71 | Báo giá trị không hợp lệ. |
| 72 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 73 | Cộng bình phương từng tọa độ; không thay đổi vector và không tự chuẩn hóa. |
| 74 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 75 | Vector toàn zero không có hướng để so cosine. |
| 76 | Báo lỗi cho vector zero. |
| 77 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 78 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 80 | Xác nhận hàm ghi đè hợp đồng EmbeddingModel; compiler kiểm tra chữ ký hàm. |
| 81 | Khai báo số chiều qua hợp đồng EmbeddingModel. |
| 82 | Trả 768 từ cấu hình, tránh gọi provider chỉ để dò chiều. |
| 83 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 84 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-12"></a>

### 11.12. Header.tsx — bắt đầu một lượt tìm kiếm từ UI

Nguồn: [frontend/src/components/layout/Header.tsx](frontend/src/components/layout/Header.tsx).

Trích state, handler và form hiện tại. Submit mới tìm; X xóa q/page đã áp dụng trên catalog, giữ bộ lọc khác và focus input. Form dùng overflow: clip để không tạo vùng cuộn ẩn khi nhận focus.

```text
078 |   const client = useQueryClient();
091 |   const navigate = useNavigate();
092 |   const { pathname, hash } = useLocation();
093 |   const [params] = useSearchParams();
094 |   const appliedQuery = params.get('q') ?? '';
095 |   const [query, setQuery] = useState(appliedQuery);
096 |   const searchInput = useRef<HTMLInputElement>(null);
097 |
098 |   useEffect(() => {
099 |     setQuery(appliedQuery);
100 |   }, [appliedQuery]);
101 |
102 |   const clearSearch = () => {
103 |     setQuery('');
104 |     if (pathname === '/' && params.has('q')) {
105 |       const next = new URLSearchParams(params);
106 |       next.delete('q');
107 |       next.delete('page');
108 |       if (next.get('sort') === 'relevance') {
109 |         next.delete('sort');
110 |       }
111 |       navigate(
112 |         { pathname, search: next.toString(), hash },
113 |         {
114 |           preventScrollReset: true,
115 |         },
116 |       );
117 |     }
118 |     searchInput.current?.focus({ preventScroll: true });
119 |   };
145 |           <form
146 |             className="search"
147 |             role="search"
148 |             onSubmit={(e) => {
149 |               e.preventDefault();
150 |               if ((params.get('q') ?? '') === query) {
151 |                 void client.invalidateQueries({ queryKey: ['books'] });
152 |               }
153 |               navigate(`/?q=${encodeURIComponent(query)}#catalog`, {
154 |                 state: { scrollToCatalog: true },
155 |               });
156 |             }}
157 |           >
158 |             <Search size={18} />
159 |             <input
160 |               ref={searchInput}
161 |               aria-label="Tìm kiếm sách"
162 |               placeholder="Tìm tên sách hoặc mô tả điều bạn muốn đọc…"
163 |               maxLength={500}
164 |               value={query}
165 |               onChange={(e) => setQuery(e.target.value)}
166 |             />
167 |             {query && (
168 |               <Button
169 |                 type="text"
170 |                 htmlType="button"
171 |                 className="search-clear"
172 |                 aria-label="Xóa tìm kiếm"
173 |                 title="Xóa tìm kiếm"
174 |                 icon={<X size={16} />}
175 |                 onClick={clearSearch}
176 |               />
177 |             )}
178 |             <button type="submit">
179 |               Tìm kiếm <ArrowRight size={16} />
180 |             </button>
181 |           </form>
```

| Dòng | Giải thích và lý do |
|---|---|
| 78 | Lấy QueryClient để làm mới cache sách khi submit lại cùng câu. |
| 91 | Hook điều hướng React Router; không tạo một HTTP request AI trực tiếp. |
| 92 | Đọc pathname/hash để chỉ xóa query áp dụng trên catalog và giữ vị trí hiện tại. |
| 93 | Đọc tham số query trên URL hiện tại. |
| 94 | q trên URL là câu tìm đang áp dụng; khác bản nháp input. |
| 95 | Khởi tạo input từ câu tìm URL. |
| 96 | Ref input để đưa focus về sau khi bấm X. |
| 98 | Đồng bộ input khi q URL đổi, hỗ trợ Back/Forward. |
| 99 | Cập nhật input theo câu tìm mới từ URL. |
| 100 | Chỉ chạy lại khi appliedQuery đổi, không gọi search mỗi ký tự. |
| 102 | Handler xóa nhanh, không submit form. |
| 103 | Xóa bản nháp ngay. |
| 104 | Ở catalog có q thì xóa query áp dụng; trang khác chỉ xóa bản nháp. |
| 105 | Clone tham số để giữ thể loại/sort còn lại. |
| 106 | Bỏ câu tìm. |
| 107 | Bỏ page để về trang đầu. |
| 108 | Kiểm tra sort relevance chỉ dành cho tìm kiếm. |
| 109 | Bỏ relevance để duyệt catalog theo mặc định featured. |
| 110 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 111 | Điều hướng với tham số đã xóa. |
| 112 | Giữ path/hash, chỉ thay query string. |
| 113 | Mở tùy chọn điều hướng. |
| 114 | Không yêu cầu reset vị trí cuộn. |
| 115 | Đóng tùy chọn điều hướng. |
| 116 | Đóng khối/lời gọi hiện tại, không tạo request mới. |
| 117 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 118 | Focus input với preventScroll để tiếp tục nhập mà không kéo viewport. |
| 119 | Đóng khối/lời gọi hiện tại, không tạo request mới. |
| 145 | Mở form để cả Enter và nút submit dùng chung một handler. |
| 146 | Class CSS cho thanh tìm. |
| 147 | Role search hỗ trợ công cụ truy cập. |
| 148 | Callback xử lý submit, nhận event của form. |
| 149 | Chặn hành vi trình duyệt tải lại trang bằng form truyền thống. |
| 150 | So q trên URL với chữ đang nhập; cùng câu cần chủ động refresh cache. |
| 151 | Invalidate các query books để refetch; void cho biết không chờ Promise ở handler. Không gọi thẳng Ollama. |
| 152 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 153 | Đổi route về HomePage, q được URL encode, hash catalog dùng cuộn tới danh sách. |
| 154 | State điều hướng yêu cầu cuộn tới catalog; không lưu metadata tracking. |
| 155 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 156 | Đóng hàm onSubmit và biểu thức JSX. |
| 157 | Đóng phần khai báo thuộc tính của thẻ form. |
| 158 | Icon tìm kiếm, không có tác động đến thuật toán. |
| 159 | Mở input controlled. |
| 160 | Gắn DOM input vào ref. |
| 161 | Nhãn cho screen reader. |
| 162 | Gợi ý có thể nhập tên hoặc nhu cầu nội dung; không phải luật xử lý query. |
| 163 | Giới hạn nhập 500 ở UI; server vẫn kiểm tra độc lập. |
| 164 | Giá trị input lấy từ state query. |
| 165 | Cập nhật state khi gõ; dòng này chưa gọi API search từng ký tự. |
| 166 | Đóng thẻ input tự đóng. |
| 167 | Chỉ hiện X khi input có chữ. |
| 168 | Nút Ant Design cho thao tác xóa. |
| 169 | Kiểu text, không mang nền của nút submit. |
| 170 | htmlType=button ngăn tự submit. |
| 171 | Class riêng cho kích thước và màu nút X. |
| 172 | Tên truy cập cho screen reader/test. |
| 173 | Tooltip giải thích thao tác. |
| 174 | Icon X của lucide-react. |
| 175 | Nhấn gọi clearSearch. |
| 176 | Đóng Button. |
| 177 | Đóng điều kiện hiện X. |
| 178 | Nút submit kích hoạt handler form. |
| 179 | Nội dung nút và icon mũi tên. |
| 180 | Đóng nút. |
| 181 | Đóng form. |

<a id="file-13"></a>

### 11.13. HomePage.tsx — URL thành tham số tìm và hiển thị kết quả

Nguồn: [frontend/src/pages/public/HomePage.tsx](frontend/src/pages/public/HomePage.tsx).

Trích phần liên quan search. Ba vùng code ở số dòng khác nhau thuộc cùng component, không phải nối thành component mới để paste. Loading/error/empty và JSX bố cục khác giữ nguyên trong file gốc.

```text
031 | export default function HomePage() {
032 |   const [params, setParams] = useSearchParams();
033 |   const category = params.get('category') ?? 'Tất cả sách';
034 |   const query = params.get('q') ?? '';
035 |   const sort = params.get('sort') ?? (query.trim() ? 'relevance' : 'featured');
036 |   const categoryQuery = useCategories();
037 |   const categories = [
038 |     'Tất cả sách',
039 |     ...(categoryQuery.data ?? []).map((c) => c.name),
040 |   ];
041 |   const categoryId = categoryQuery.data?.find((c) => c.name === category)?.id;
042 |   const page = Math.max(0, Number(params.get('page')) || 0);
043 |   const bookQuery = useBooks({ q: query, categoryId, sort, page });
044 |   const books = bookQuery.data?.items ?? [];
045 |   const selectCategory = (value: string) => {
046 |     const next = new URLSearchParams(params);
047 |     next.set('category', value);
048 |     next.delete('page');
049 |     setParams(next, { preventScrollReset: true });
050 |   };
051 |   const filtered = books;
204 |             <p>
205 |               {query.trim() && bookQuery.data?.search?.message
206 |                 ? bookQuery.data.search.message
207 |                 : 'Một chút tri thức, một chút cảm hứng cho mỗi ngày.'}
208 |             </p>
267 |             {filtered.map((book) => (
268 |               <BookCard
269 |                 key={book.id}
270 |                 book={book}
271 |               />
272 |             ))}
```

| Dòng | Giải thích và lý do |
|---|---|
| 31 | Component trang catalog đọc URL làm nguồn trạng thái bộ lọc. |
| 32 | Hook React Router lấy/thay query parameters. |
| 33 | Nếu chưa chọn thể loại thì dùng nhãn Tất cả sách. |
| 34 | q thiếu thì chuỗi rỗng để duyệt catalog. |
| 35 | Có q thì mặc định relevance, không q thì featured; sort URL tường minh có ưu tiên. |
| 36 | Lấy danh mục thật qua hook HTTP. |
| 37 | Tạo danh sách nhãn thể loại cho UI. |
| 38 | Thêm lựa chọn không lọc. |
| 39 | Nối tên các danh mục từ API; chưa có dữ liệu thì mảng rỗng. |
| 40 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 41 | Tra ID danh mục theo tên chọn; undefined nghĩa không lọc khi gửi API. |
| 42 | Đọc page từ URL, giá trị thiếu/không hợp lệ đơn giản về 0 và không âm; server còn validate số nguyên. |
| 43 | Gọi hook useBooks với q/categoryId/sort/page, hook lo HTTP và cache response. |
| 44 | Chưa có data thì hiển thị danh sách rỗng; trạng thái loading/error xử lý trong JSX khác. |
| 45 | Hàm thay thể loại. |
| 46 | Clone URLSearchParams để giữ q/sort hiện hành. |
| 47 | Thay tham số category theo lựa chọn mới. |
| 48 | Xóa page để quay lại trang đầu khi đổi bộ lọc. |
| 49 | Cập nhật URL, không ép reset vị trí cuộn; không gửi event tracking. |
| 50 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 51 | Tên filtered là alias của books từ API, không phải lọc semantic ở trình duyệt. |
| 204 | Mở đoạn văn thông báo cách tìm. |
| 205 | Chỉ dùng message API khi q có nội dung và response có message. |
| 206 | Hiển thị message thật từ backend, không tự đoán dùng AI theo câu nhập. |
| 207 | Nếu đang duyệt không có q/message thì dùng câu giới thiệu giao diện. |
| 208 | Đóng đoạn văn. |
| 267 | Duyệt items đã được backend lọc/phân trang. |
| 268 | Render BookCard cho một cuốn. |
| 269 | React key theo bookId giữ identity của component. |
| 270 | Truyền book để hiển thị và dùng luồng thêm giỏ hiện có; không truyền score hoặc nguồn match. |
| 271 | Đóng BookCard. |
| 272 | Kết thúc map JSX. |

<a id="file-14"></a>

### 11.14. useCatalog.ts — query key và request tìm kiếm

Nguồn: [frontend/src/hooks/useCatalog.ts](frontend/src/hooks/useCatalog.ts).

Trích hook danh mục và danh sách sách. TanStack Query cache JSON phía frontend; không phải nơi lưu embedding. queryKey chứa params nên thay q/sort/page sẽ chọn query khác.

```text
001 | import { useQuery } from '@tanstack/react-query';
002 | import { axiosClient } from '../api/axiosClient';
003 | import {
004 |   asBook,
005 |   type BookResponse,
006 |   type Category,
007 |   type BookSearchPage,
008 | } from '../api/contracts';
009 |
010 | export function useCategories() {
011 |   return useQuery({
012 |     queryKey: ['categories'],
013 |     queryFn: async () =>
014 |       (await axiosClient.get<Category[]>('/categories')).data,
015 |     staleTime: 300000,
016 |   });
017 | }
018 |
019 | export function useBooks(params: {
020 |   q: string;
021 |   categoryId?: number;
022 |   sort: string;
023 |   page: number;
024 | }) {
025 |   return useQuery({
026 |     queryKey: ['books', params],
027 |     queryFn: async () => {
028 |       const { data } = await axiosClient.get<BookSearchPage>('/books', {
029 |         params: { ...params, size: 15 },
030 |       });
031 |       return { ...data, items: data.items.map(asBook) };
032 |     },
033 |   });
034 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Nhập useQuery để quản lý request/loading/error/cache server state. |
| 2 | Dùng Axios client chung với baseURL=/api. |
| 3 | Mở danh sách import contract/mapper TypeScript. |
| 4 | asBook đổi DTO sang kiểu trình bày Book. |
| 5 | BookResponse dùng ở hook chi tiết ngoài trích đoạn. |
| 6 | Kiểu Category cho API danh mục. |
| 7 | Kiểu trang có items và search metadata. |
| 8 | Đóng import từ contracts. |
| 10 | Custom hook lấy danh mục. |
| 11 | Khai báo query bất đồng bộ. |
| 12 | Cache danh mục có key riêng. |
| 13 | Hàm tải chỉ chạy khi query cần fetch. |
| 14 | GET /api/categories, lấy data từ response Axios. |
| 15 | Dữ liệu danh mục được coi còn mới trong 300000 ms (5 phút). |
| 16 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 17 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 19 | Custom hook nhận object tham số tìm sách. |
| 20 | q bắt buộc dạng chuỗi, có thể rỗng. |
| 21 | categoryId tùy chọn, dấu ? là optional TypeScript. |
| 22 | Thứ tự sắp xếp. |
| 23 | Page zero-based. |
| 24 | Đóng kiểu object và mở thân hook. |
| 25 | Tạo query cho bộ tham số hiện tại. |
| 26 | Key gồm books và toàn params; cùng params có thể dùng response cache theo chính sách QueryClient. |
| 27 | Hàm bất đồng bộ tải response từ backend. |
| 28 | GET /api/books với kiểu response BookSearchPage. |
| 29 | Truyền q/categoryId/sort/page cùng size cố định 15; chưa truyền minPrice/maxPrice/inStock từ hook này. |
| 30 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 31 | Giữ metadata/tổng của server, chỉ map items sang kiểu hiển thị; không tự tính semantic ở frontend. |
| 32 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 33 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 34 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-15"></a>

### 11.15. axiosClient.ts — đường HTTP chung của frontend

Nguồn: [frontend/src/api/axiosClient.ts](frontend/src/api/axiosClient.ts).

Trích cấu hình client và request interceptor. GET catalog là public; interceptor có thể gửi Bearer nếu đã đăng nhập nhưng semantic search không yêu cầu tài khoản. Không dùng Axios để gọi Ollama từ trình duyệt.

```text
001 | import axios from 'axios';
002 | import { store } from '../store';
003 | import { signedOut } from '../store/authSlice';
004 |
005 | export const axiosClient = axios.create({
006 |   baseURL: '/api',
007 |   withCredentials: true,
008 |   timeout: 20000,
009 |   headers: { 'X-Requested-With': 'XMLHttpRequest' },
010 | });
011 |
012 | axiosClient.interceptors.request.use((config) => {
013 |   const token = store.getState().auth.token;
014 |   if (token) config.headers.Authorization = `Bearer ${token}`;
015 |   return config;
016 | });
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Nhập thư viện Axios thực hiện HTTP request. |
| 2 | Store auth của ứng dụng dùng lấy token hiện hành. |
| 3 | Action dùng ở response interceptor ngoài đoạn trích để xử lý hết phiên; không phục vụ embedding. |
| 5 | Tạo client chung để các hook dùng thống nhất URL/timeout/header. |
| 6 | /books được nối thành /api/books; proxy dev chuyển tiếp sang backend. |
| 7 | Cho phép gửi cookie session theo luồng giỏ hiện có; không phải cookie tracking. |
| 8 | Timeout frontend 20000 ms, khác timeout gọi model trong backend. |
| 9 | Header chung cho request của ứng dụng theo thiết kế security hiện có. |
| 10 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 12 | Interceptor chạy trước khi gửi request. |
| 13 | Lấy token từ Redux auth nếu người dùng đã đăng nhập. |
| 14 | Có token thì gắn Authorization; không có thì GET public catalog vẫn được phép. |
| 15 | Trả config để Axios tiếp tục gửi request; không tạo embedding tại đây. |
| 16 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-16"></a>

### 11.16. vite.config.ts — kết nối UI dev với backend

Nguồn: [frontend/vite.config.ts](frontend/vite.config.ts).

Proxy này chỉ phục vụ Vite dev server. Khi triển khai build static phải cấu hình reverse proxy/base URL phù hợp; không mặc định cho rằng file build tự có proxy.

```text
001 | import { defineConfig } from 'vite';
002 | import react from '@vitejs/plugin-react';
003 | export default defineConfig({
004 |   plugins: [react()],
005 |   server: {
006 |     proxy: {
007 |       '/api': 'http://localhost:8080',
008 |       '/files': 'http://localhost:8080',
009 |     },
010 |   },
011 | });
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Nhập hàm khai báo cấu hình Vite. |
| 2 | Plugin xử lý React trong Vite. |
| 3 | Xuất cấu hình cho dev/build. |
| 4 | Kích hoạt plugin React, không kích hoạt model AI. |
| 5 | Mở cấu hình dev server. |
| 6 | Các path dưới đây được chuyển tiếp khi chạy dev. |
| 7 | Request /api từ trình duyệt tới Vite được proxy sang backend 8080, giữ path /api. |
| 8 | /files phục vụ ảnh/tệp của ứng dụng, không tham gia vector search. |
| 9 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 10 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 11 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-17"></a>

### 11.17. contracts.ts — đọc response đúng kiểu

Nguồn: [frontend/src/api/contracts.ts](frontend/src/api/contracts.ts).

Trích contract sách/danh mục/trang và mapper hiển thị asBook. TypeScript kiểm tra lúc phát triển, không tự xác thực runtime JSON từ server. Contract search hiện không có matchType/score từng sách.

```text
001 | import type { Book } from '../types/book';
002 |
003 | export interface BookResponse {
004 |   id: number;
005 |   title: string;
006 |   author: string | null;
007 |   publisher: string | null;
008 |   category: string;
009 |   categoryId: number;
010 |   price: number;
011 |   originalPrice: number;
012 |   stock: number;
013 |   coverUrl: string;
014 |   rating: number;
015 |   description: string;
016 |   bestseller: boolean;
017 |   newRelease: boolean;
018 | }
019 |
020 | export interface Category {
021 |   id: number;
022 |   name: string;
023 |   slug: string;
024 | }
025 |
026 | export interface Page<T> {
027 |   items: T[];
028 |   page: number;
029 |   size: number;
030 |   totalItems: number;
031 |   totalPages: number;
032 | }
033 |
034 | export interface BookSearchPage extends Page<BookResponse> {
035 |   search?: {
036 |     mode: 'keyword' | 'hybrid';
037 |     status: string;
038 |     message: string;
039 |   };
040 | }
080 | export const asBook = (book: BookResponse): Book => {
081 |   const colors = [
082 |     '#78380f',
083 |     '#202b59',
084 |     '#064e3b',
085 |     '#162337',
086 |     '#94460f',
087 |     '#294a62',
088 |   ];
089 |   return {
090 |     ...book,
091 |     author: book.author ?? 'Đang cập nhật',
092 |     subtitle: book.publisher ?? '',
093 |     color: colors[(book.categoryId - 1) % colors.length],
094 |     accent: '#ffdc89',
095 |     rating: String(book.rating),
096 |     tag: book.newRelease
097 |       ? 'Sách mới'
098 |       : book.bestseller
099 |         ? 'Bestseller'
100 |         : 'Tuyển chọn',
101 |   };
102 | };
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Kiểu Book phục vụ component UI, khác DTO BookResponse của API. |
| 3 | Khai báo cấu trúc JSON của một sách. |
| 4 | ID số của sách, không phải UUID document. |
| 5 | Tên hiển thị. |
| 6 | Tác giả có thể null theo dữ liệu API. |
| 7 | NXB có thể null. |
| 8 | Tên thể loại thật. |
| 9 | ID thể loại dùng chọn bộ lọc/màu UI. |
| 10 | Giá bán hiện hành. |
| 11 | Giá gốc phục vụ hiển thị. |
| 12 | Tồn hiện hành từ backend. |
| 13 | URL bìa. |
| 14 | Điểm rating dạng số trong JSON. |
| 15 | Mô tả sách. |
| 16 | Cờ bestseller. |
| 17 | Cờ mới phát hành. |
| 18 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 20 | Contract một danh mục. |
| 21 | ID danh mục. |
| 22 | Tên danh mục. |
| 23 | Slug danh mục. |
| 24 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 26 | Generic trang chứa items kiểu T. |
| 27 | Danh sách item đã phân trang. |
| 28 | Trang hiện tại từ 0. |
| 29 | Kích thước trang. |
| 30 | Tổng số item sau lọc ở server. |
| 31 | Tổng số trang, không tính từ độ dài items của một trang. |
| 32 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 34 | Trang tìm sách mở rộng Page<BookResponse>. |
| 35 | search optional để UI chịu được response thiếu metadata. |
| 36 | Mode có hai giá trị keyword hoặc hybrid. |
| 37 | Status như READY/INDEXING/UNAVAILABLE. |
| 38 | Thông báo tiếng Việt do backend quyết định. |
| 39 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 40 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 80 | Mapper một DTO API sang Book phục vụ giao diện. |
| 81 | Bảng màu minh họa bìa; không liên quan nội dung embedding. |
| 82 | Mỗi chuỗi là một màu UI, không phải vector hoặc nhãn phân loại. |
| 83 | Mỗi chuỗi là một màu UI, không phải vector hoặc nhãn phân loại. |
| 84 | Mỗi chuỗi là một màu UI, không phải vector hoặc nhãn phân loại. |
| 85 | Mỗi chuỗi là một màu UI, không phải vector hoặc nhãn phân loại. |
| 86 | Mỗi chuỗi là một màu UI, không phải vector hoặc nhãn phân loại. |
| 87 | Mỗi chuỗi là một màu UI, không phải vector hoặc nhãn phân loại. |
| 88 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 89 | Tạo object UI từ dữ liệu API. |
| 90 | Giữ lại các thuộc tính sách từ server. |
| 91 | Tác giả null thì hiển thị Đang cập nhật. |
| 92 | Dùng NXB làm subtitle, null thành rỗng. |
| 93 | Chọn màu theo categoryId; không dùng màu để tìm kiếm. |
| 94 | Màu nhấn cố định. |
| 95 | Chuyển rating sang chuỗi theo kiểu Book UI. |
| 96 | Chọn tag trình bày từ cờ dữ liệu. |
| 97 | Ưu tiên nhãn Sách mới. |
| 98 | Nếu không mới thì kiểm tra bestseller. |
| 99 | Nhãn Bestseller cho cờ true. |
| 100 | Nếu không thì nhãn Tuyển chọn; không đưa nhãn này vào text embedding trong BookSearchIndex. |
| 101 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 102 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-18"></a>

### 11.18. BookController — nhận HTTP request

Nguồn: [backend/src/main/java/com/bookstore/controller/BookController.java](backend/src/main/java/com/bookstore/controller/BookController.java).

Đây là cổng HTTP của tìm kiếm và xem chi tiết. Controller không tự embed hoặc truy vấn vector; nó chuyển tham số cho service.

```text
001 | package com.bookstore.controller;
002 |
003 | import com.bookstore.service.BookService;
004 | import com.bookstore.dto.ApiDtos.*;
005 | import io.swagger.v3.oas.annotations.Operation;
006 | import org.springframework.web.bind.annotation.*;
007 |
008 | import java.math.BigDecimal;
009 |
010 | @RestController
011 | @RequestMapping("/api/books")
012 | public class BookController {
013 |     private final BookService books;
014 |
015 |     public BookController(BookService b) {
016 |         books = b;
017 |     }
018 |
019 |     @GetMapping
020 |     @Operation(summary = "Tìm và duyệt sách",
021 |             description = "Tìm kết hợp ngữ nghĩa và từ khóa qua Ollama/MariaDB Vector; tự dùng từ khóa khi AI tắt hoặc lỗi. "
022 |                     + "q tối đa 500 ký tự; sort hỗ trợ relevance, featured, newest, price_asc, price_desc, title_asc. "
023 |                     + "Response search cho biết cách tìm thực tế; ACTIVE/giá/kho và phân trang do backend xử lý.")
024 |     public BookSearchResponse list(@RequestParam(defaultValue = "") String q,
025 |                                            @RequestParam(required = false) Integer categoryId,
026 |                                            @RequestParam(required = false) BigDecimal minPrice,
027 |                                            @RequestParam(required = false) BigDecimal maxPrice,
028 |                                            @RequestParam(defaultValue = "false") boolean inStock,
029 |                                            @RequestParam(defaultValue = "relevance") String sort,
030 |                                            @RequestParam(defaultValue = "0") int page,
031 |                                            @RequestParam(defaultValue = "12") int size) {
032 |         return books.search(q, categoryId, minPrice, maxPrice, inStock, sort, page, size);
033 |     }
034 |
035 |     @GetMapping("/{id}")
036 |     public BookResponse detail(@PathVariable Integer id) {
037 |         return books.detail(id);
038 |     }
039 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Nhập kiểu BookService để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 4 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 5 | Nhập kiểu Operation để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 6 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 8 | Số thập phân chính xác cho giá tiền và bộ lọc giá. |
| 10 | Đăng ký REST controller, dữ liệu trả về được chuyển thành JSON. |
| 11 | Tiền tố route /api/books cho các hàm trong lớp. |
| 12 | Lớp điều phối HTTP. |
| 13 | Giữ BookService để gọi nghiệp vụ. |
| 15 | Spring inject service qua constructor. |
| 16 | Gắn service vào field. |
| 17 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 19 | GET đúng route gốc /api/books gọi hàm list. |
| 20 | Mô tả OpenAPI/Swagger để người đọc biết q/sort/fallback và metadata; không làm thay đổi thuật toán. |
| 21 | Mô tả OpenAPI/Swagger để người đọc biết q/sort/fallback và metadata; không làm thay đổi thuật toán. |
| 22 | Mô tả OpenAPI/Swagger để người đọc biết q/sort/fallback và metadata; không làm thay đổi thuật toán. |
| 23 | Mô tả OpenAPI/Swagger để người đọc biết q/sort/fallback và metadata; không làm thay đổi thuật toán. |
| 24 | q mặc định chuỗi rỗng nếu client không gửi, trả DTO BookSearchResponse. |
| 25 | categoryId tùy chọn, null nghĩa là không lọc thể loại. |
| 26 | Giá tối thiểu tùy chọn, dùng BigDecimal. |
| 27 | Giá tối đa tùy chọn. |
| 28 | inStock mặc định false: vẫn có thể tìm sách hết hàng nếu không yêu cầu lọc. |
| 29 | Sort mặc định relevance ở API; frontend có thể truyền featured khi không có q. |
| 30 | Page bắt đầu từ 0. |
| 31 | Size mặc định 12; service kiểm tra giới hạn. |
| 32 | Gọi service với đúng thứ tự tham số; JSON hóa kết quả trả về. |
| 33 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 35 | GET /api/books/{id} là đường xem chi tiết, không phải semantic search. |
| 36 | Lấy ID từ path. |
| 37 | Ủy quyền tìm sách ACTIVE qua service. |
| 38 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 39 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-19"></a>

### 11.19. BookService — giữ bộ lọc, nghiệp vụ và SQL fallback

Nguồn: [backend/src/main/java/com/bookstore/service/BookService.java](backend/src/main/java/com/bookstore/service/BookService.java).

Không có @Transactional bao cả search vì không muốn giữ transaction trong lúc chờ HTTP model. Lưu ý cùng một Specification được dùng với q=null cho tập semantic và q thật cho SQL fallback.

```text
001 | package com.bookstore.service;
002 |
003 | import com.bookstore.entity.Book;
004 | import com.bookstore.repository.*;
005 | import com.bookstore.mapper.CatalogMapper;
006 | import com.bookstore.dto.ApiDtos.*;
007 | import com.bookstore.exception.BusinessException;
008 | import com.bookstore.search.SemanticBookSearch;
009 | import org.springframework.stereotype.Service;
010 | import org.springframework.transaction.annotation.Transactional;
011 | import org.springframework.data.domain.*;
012 | import org.springframework.data.jpa.domain.Specification;
013 | import jakarta.persistence.criteria.JoinType;
014 |
015 | import java.math.BigDecimal;
016 | import java.util.*;
017 |
018 | @Service
019 | public class BookService {
020 |     private final BookRepository books;
021 |
022 |     private final CategoryRepository categories;
023 |
024 |     private final CatalogMapper mapper;
025 |
026 |     private final SemanticBookSearch semantic;
027 |
028 |     public BookService(BookRepository b, CategoryRepository c, CatalogMapper m, SemanticBookSearch semantic) {
029 |         books = b;
030 |         categories = c;
031 |         mapper = m;
032 |         this.semantic = semantic;
033 |     }
034 |
035 |     @Transactional(readOnly = true)
036 |     public List<CategoryResponse> categories() {
037 |         return categories.findAll(Sort.by("id")).stream().map(mapper::category).toList();
038 |     }
039 |
040 |     @Transactional(readOnly = true)
041 |     public BookResponse detail(Integer id) {
042 |         return mapper.book(active(id));
043 |     }
044 |
045 |     public Book active(Integer id) {
046 |         return books.findById(id).filter(b -> "ACTIVE".equals(b.status))
047 |                 .orElseThrow(() -> new BusinessException(404, "BOOK_UNAVAILABLE", "Sách không khả dụng."));
048 |     }
049 |
050 |     public BookSearchResponse search(String q, Integer categoryId, BigDecimal minPrice, BigDecimal maxPrice,
051 |                                              boolean inStock, String sort, int page, int size) {
052 |         if (page < 0 || size < 1 || size > 48 || (minPrice != null && minPrice.signum() < 0) ||
053 |                 (maxPrice != null && (maxPrice.signum() < 0 || minPrice != null && maxPrice.compareTo(minPrice) < 0)))
054 |             throw new BusinessException(400, "INVALID_FILTER", "Bộ lọc hoặc phân trang không hợp lệ.");
055 |         if (q != null && q.length() > 500)
056 |             throw new BusinessException(400, "INVALID_QUERY", "Nội dung tìm kiếm tối đa 500 ký tự.");
057 |         Sort ordering = switch (sort) {
058 |             case "price_asc" -> Sort.by("price").ascending();
059 |             case "price_desc" -> Sort.by("price").descending();
060 |             case "title_asc" -> Sort.by("title").ascending();
061 |             case "relevance", "featured", "newest" -> Sort.by("id").descending();
062 |             default -> throw new BusinessException(400, "INVALID_SORT", "Thứ tự sắp xếp không hợp lệ.");
063 |         };
064 |         var metadata = new SearchMetadata("keyword", "EMPTY_QUERY", "");
065 |         if (q != null && !q.isBlank()) {
066 |             var ranked = semantic.fallback("DISABLED");
067 |             if (semantic.configured()) {
068 |                 var eligible = books.findAll(specification(null, categoryId, minPrice, maxPrice, inStock),
069 |                         PageRequest.of(0, semantic.maxBooks() + 1, Sort.by("id")))
070 |                         .getContent().stream().map(mapper::book).toList();
071 |                 // Repository reads finish before any remote embedding call.
072 |                 ranked = semantic.search(q, eligible);
073 |             } else {
074 |                 ranked = semantic.search(q, List.of());
075 |             }
076 |             metadata = ranked.metadata();
077 |             if (ranked.hybrid()) {
078 |                 var ids = ranked.books().stream().map(BookResponse::id).toList();
079 |                 var fresh = new HashMap<Integer, BookResponse>();
080 |                 if (!ids.isEmpty()) {
081 |                     var current = specification(null, categoryId, minPrice, maxPrice, inStock)
082 |                             .and((root, query, cb) -> root.get("id").in(ids));
083 |                     books.findAll(current, Sort.by("id")).stream().map(mapper::book)
084 |                             .forEach(book -> fresh.put(book.id(), book));
085 |                 }
086 |                 var matches = new ArrayList<>(ranked.books().stream()
087 |                         .map(book -> fresh.get(book.id())).filter(Objects::nonNull).toList());
088 |                 Comparator<BookResponse> comparator = switch (sort) {
089 |                     case "price_asc" -> Comparator.comparing(BookResponse::price).thenComparing(BookResponse::id);
090 |                     case "price_desc" -> Comparator.comparing(BookResponse::price).reversed().thenComparing(BookResponse::id);
091 |                     case "title_asc" -> Comparator.comparing(BookResponse::title).thenComparing(BookResponse::id);
092 |                     case "featured", "newest" -> Comparator.comparing(BookResponse::id).reversed();
093 |                     default -> null;
094 |                 };
095 |                 if (comparator != null)
096 |                     matches.sort(comparator);
097 |                 int start = (int) Math.min((long) page * size, matches.size());
098 |                 int end = Math.min(start + size, matches.size());
099 |                 return new BookSearchResponse(List.copyOf(matches.subList(start, end)), page, size,
100 |                         matches.size(), (matches.size() + size - 1) / size, metadata);
101 |             }
102 |         }
103 |
104 |         var result = books.findAll(specification(q, categoryId, minPrice, maxPrice, inStock),
105 |                 PageRequest.of(page, size, ordering.and(Sort.by("id"))));
106 |         return new BookSearchResponse(result.map(mapper::book).getContent(), page, size, result.getTotalElements(),
107 |                 result.getTotalPages(), metadata);
108 |     }
109 |
110 |     private Specification<Book> specification(String q, Integer categoryId, BigDecimal minPrice,
111 |                                                BigDecimal maxPrice, boolean inStock) {
112 |         return (root, query, cb) -> {
113 |             boolean count = Long.class.equals(query.getResultType());
114 |             if (!count) {
115 |                 root.fetch("category", JoinType.LEFT);
116 |                 root.fetch("author", JoinType.LEFT);
117 |                 root.fetch("publisher", JoinType.LEFT);
118 |             }
119 |             var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
120 |             predicates.add(cb.equal(root.get("status"), "ACTIVE"));
121 |             if (categoryId != null)
122 |                 predicates.add(cb.equal(root.get("category").get("id"), categoryId));
123 |             if (minPrice != null)
124 |                 predicates.add(cb.ge(root.get("price"), minPrice));
125 |             if (maxPrice != null)
126 |                 predicates.add(cb.le(root.get("price"), maxPrice));
127 |             if (inStock)
128 |                 predicates.add(cb.gt(root.get("stock"), 0));
129 |             if (q != null && !q.isBlank()) {
130 |                 String term = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
131 |                         .replace("_", "\\_") + "%";
132 |                 predicates.add(cb.or(cb.like(cb.lower(root.get("title")), term, '\\'),
133 |                         cb.like(cb.lower(root.join("author", JoinType.LEFT).get("name")), term, '\\'),
134 |                         cb.like(cb.lower(root.join("publisher", JoinType.LEFT).get("name")), term, '\\')));
135 |             }
136 |             return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
137 |         };
138 |     }
139 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | Nhập kiểu Book để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 4 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 5 | MapStruct chuyển Entity thành DTO, lấy tên từ các quan hệ. |
| 6 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 7 | Lỗi nghiệp vụ có HTTP status/code; báo tham số không hợp lệ cho client. |
| 8 | Nhập kiểu SemanticBookSearch để dùng tên ngắn trong file; không thực thi tìm kiếm tại đây. |
| 9 | Đăng ký lớp xử lý nghiệp vụ với Spring. |
| 10 | Đặt ranh giới transaction; dùng readOnly cho việc đọc, không bọc HTTP Ollama. |
| 11 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 12 | Mô tả điều kiện truy vấn JPA theo q/bộ lọc; tái sử dụng ở nhiều nhánh. |
| 13 | Chọn LEFT JOIN để vẫn giữ sách nếu quan hệ author/publisher thiếu. |
| 15 | Số thập phân chính xác cho giá tiền và bộ lọc giá. |
| 16 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 18 | Bean nghiệp vụ catalog. |
| 19 | Lớp kết hợp repository, mapper và semantic service. |
| 20 | Repository sách. |
| 22 | Repository thể loại phục vụ danh mục. |
| 24 | Mapper Entity → DTO. |
| 26 | Service chuyên truy xuất vector và xếp hạng. |
| 28 | Constructor nhận bốn dependency Spring cung cấp. |
| 29 | Gắn repository sách. |
| 30 | Gắn repository danh mục. |
| 31 | Gắn mapper. |
| 32 | Gắn semantic service. |
| 33 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 35 | Transaction đọc chỉ cho hàm categories. |
| 36 | API nội bộ trả danh mục. |
| 37 | Đọc theo ID và map CategoryResponse, không gọi AI. |
| 38 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 40 | Transaction đọc cho xem chi tiết. |
| 41 | Nhận bookId. |
| 42 | Kiểm tra ACTIVE rồi map DTO. |
| 43 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 45 | Helper tìm Entity hợp lệ. |
| 46 | Đọc ID và chỉ giữ sách ACTIVE. |
| 47 | Không tồn tại/ngừng hoạt động thì trả lỗi 404 thay vì lộ sách ẩn. |
| 48 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 50 | Nhận q, thể loại, khoảng giá, tồn, sort và phân trang; trả trang sách có metadata tìm kiếm. |
| 51 | Nhận q, thể loại, khoảng giá, tồn, sort và phân trang; trả trang sách có metadata tìm kiếm. |
| 52 | Kiểm tra page không âm, size từ 1–48 và giá tối thiểu không âm. |
| 53 | Giá tối đa không âm và không nhỏ hơn tối thiểu. |
| 54 | Từ chối bộ lọc sai với HTTP 400. |
| 55 | q dài hơn 500 đơn vị UTF-16 thì không nhận. |
| 56 | Báo lỗi query dài thay vì gọi model với input tùy ý. |
| 57 | Chọn thứ tự SQL theo danh sách cho phép, không truyền tên cột tùy ý từ client. |
| 58 | Giá tăng. |
| 59 | Giá giảm. |
| 60 | Tên tăng. |
| 61 | SQL fallback dùng ID giảm cho relevance/featured/newest; không có điểm semantic trong SQL này. |
| 62 | Sort ngoài danh sách trả 400. |
| 63 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 64 | Metadata mặc định khi không có q: duyệt keyword/EMPTY_QUERY, message rỗng. |
| 65 | Chỉ thử tìm kiếm nếu có nội dung khác khoảng trắng. |
| 66 | Khởi tạo trạng thái fallback trước khi chọn nhánh. |
| 67 | Chỉ đọc ứng viên phục vụ AI nếu cấu hình có model/store bật. |
| 68 | specification q=null để giữ sách không trùng chữ nhưng có thể gần nghĩa; bộ lọc nghiệp vụ vẫn được áp dụng. |
| 69 | Lấy tối đa maxBooks+1 ứng viên, sắp ID để thứ tự ổn định và nhận biết giới hạn. |
| 70 | Lấy nội dung trang rồi map DTO; không gửi Entity lazy vào model. |
| 71 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 72 | Gọi semantic sau khi lần đọc repository đã xong. |
| 73 | Nếu không được cấu hình thì không đọc cả catalog cho AI. |
| 74 | Gọi với list rỗng; SemanticBookSearch kiểm tra DISABLED trước NO_CANDIDATES. |
| 75 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 76 | Lấy metadata thực tế của lần thử semantic. |
| 77 | Chỉ xử lý kết quả vector/RRF nếu mode hybrid. |
| 78 | Thu ID theo thứ hạng đã gộp. |
| 79 | Map ID → DTO mới để đọc lại nghiệp vụ. |
| 80 | Không tạo truy vấn IN rỗng khi không có kết quả. |
| 81 | Áp lại ACTIVE/thể loại/giá/tồn bằng dữ liệu mới. |
| 82 | Giao điều kiện trên với tập ID vừa tìm được. |
| 83 | Đọc lại từ DB và map DTO hiện thời. |
| 84 | Ghi dữ liệu mới vào map; thứ tự SQL này không quyết định thứ hạng cuối. |
| 85 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 86 | Duyệt theo thứ tự ranked ban đầu để giữ relevance. |
| 87 | Thay mỗi bản cũ bằng DTO fresh, bỏ ID không còn hợp lệ. |
| 88 | Chọn comparator riêng cho nhánh danh sách Java. |
| 89 | Giá tăng, ID phá hòa. |
| 90 | Giá giảm, ID tăng phá hòa. |
| 91 | Tên tăng, ID phá hòa. |
| 92 | featured/newest dùng ID giảm ở phiên bản này. |
| 93 | relevance giữ thứ tự RRF, comparator=null. |
| 94 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 95 | Chỉ sort lại khi người dùng yêu cầu thứ tự khác relevance. |
| 96 | Sắp danh sách đã lọc lại. |
| 97 | Tính offset bằng long tránh tràn page*size rồi chặn ở cuối danh sách. |
| 98 | Tính cuối trang, không vượt số match. |
| 99 | Cắt trang và tạo list bất biến trả client. |
| 100 | Tổng tính sau lọc lại; công thức chia nguyên làm tròn lên số trang, kèm metadata. |
| 101 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 102 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 104 | Nhánh không hybrid hoặc q rỗng: tìm bằng Specification với q thật. Đây mới là truy vấn SQL fallback. |
| 105 | JPA lọc/sort/phân trang ở database; thêm ID để thứ tự ổn định. |
| 106 | Map nội dung trang thành DTO và lấy tổng từ truy vấn JPA. |
| 107 | Trả totalPages cùng metadata của lần tìm, không giả hybrid. |
| 108 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 110 | Helper xây điều kiện dùng chung cho cả SQL fallback và bước chọn/đọc lại ứng viên. |
| 111 | Helper xây điều kiện dùng chung cho cả SQL fallback và bước chọn/đọc lại ứng viên. |
| 112 | Lambda Specification: root là Book, query là truy vấn, cb là CriteriaBuilder. |
| 113 | Nhận biết truy vấn COUNT phục vụ totalElements. |
| 114 | Chỉ fetch quan hệ khi đang đọc bản ghi, không fetch trong COUNT. |
| 115 | Tải thể loại với LEFT JOIN. |
| 116 | Tải tác giả với LEFT JOIN. |
| 117 | Tải NXB với LEFT JOIN để map DTO ngoài transaction. |
| 118 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 119 | Tập các điều kiện AND; đây là predicate SQL, không phải prompt model. |
| 120 | Mọi nhánh chỉ xem sách ACTIVE. |
| 121 | Chỉ lọc thể loại khi có ID. |
| 122 | Thêm điều kiện category.id chính xác; không tự ánh xạ từ khóa thành category. |
| 123 | Có giá tối thiểu mới lọc. |
| 124 | price >= minPrice. |
| 125 | Có giá tối đa mới lọc. |
| 126 | price <= maxPrice. |
| 127 | Chỉ kiểm tra tồn dương nếu bật inStock. |
| 128 | stock > 0. |
| 129 | Chỉ thêm điều kiện chữ khi q có nội dung; semantic chọn ứng viên truyền null nên bỏ khối này. |
| 130 | Tạo mẫu contains với % hai đầu; lower/trim q và escape backslash/phần trăm để người dùng không tự thêm wildcard. |
| 131 | Escape dấu _ rồi đóng mẫu; ký tự escape dùng ở cb.like là backslash. |
| 132 | Tạo nhóm OR: tên sách chứa chuỗi tìm. |
| 133 | Hoặc tên tác giả chứa chuỗi; LEFT JOIN giữ sách thiếu tác giả. |
| 134 | Hoặc NXB chứa chuỗi; đóng nhóm OR và thêm vào predicates. |
| 135 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 136 | Kết hợp mọi điều kiện bằng AND rồi trả Specification cho repository. |
| 137 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 138 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 139 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-20"></a>

### 11.20. SemanticBookSearch — gọi VectorStore và trả trạng thái thật

Nguồn: [backend/src/main/java/com/bookstore/search/SemanticBookSearch.java](backend/src/main/java/com/bookstore/search/SemanticBookSearch.java).

Class không trả Entity và không giữ transaction. Nếu danh sách hybrid rỗng vì không có match, vẫn trả READY; chỉ fallback khi điều kiện/hạ tầng chưa cho phép tìm vector.

```text
001 | package com.bookstore.search;
002 |
003 | import com.bookstore.dto.ApiDtos.BookResponse;
004 | import com.bookstore.dto.ApiDtos.SearchMetadata;
005 | import org.springframework.ai.vectorstore.SearchRequest;
006 | import org.springframework.ai.vectorstore.VectorStore;
007 | import org.springframework.beans.factory.ObjectProvider;
008 | import org.springframework.stereotype.Service;
009 |
010 | import java.util.*;
011 |
012 | @Service
013 | public class SemanticBookSearch {
014 |     private final BookSearchIndex index;
015 |     private final VectorStore store;
016 |     private final SemanticSearchProperties properties;
017 |
018 |     public SemanticBookSearch(BookSearchIndex index, ObjectProvider<VectorStore> stores,
019 |                               SemanticSearchProperties properties) {
020 |         this.index = index;
021 |         this.store = stores.getIfAvailable();
022 |         this.properties = properties;
023 |     }
024 |
025 |     public int maxBooks() {
026 |         return properties.maxBooks();
027 |     }
028 |
029 |     public boolean configured() {
030 |         return properties.enabled() && store != null;
031 |     }
032 |
033 |     public Result search(String query, List<BookResponse> books) {
034 |         if (!configured()) {
035 |             return fallback("DISABLED");
036 |         }
037 |         if (books.size() > properties.maxBooks()) {
038 |             return fallback("INDEX_LIMIT");
039 |         }
040 |         if (books.isEmpty()) {
041 |             // Bộ lọc đã loại hết sách: không gọi Ollama và không báo đã tìm bằng vector.
042 |             return fallback("NO_CANDIDATES");
043 |         }
044 |         try {
045 |             var state = index.check(books);
046 |             if (!"READY".equals(state.status())) {
047 |                 return fallback(state.status());
048 |             }
049 |             // Spring AI embedding câu tìm qua Ollama, MariaDB tính độ gần vector.
050 |             // K bao phủ chỉ mục nhỏ hiện tại để lọc/phân trang không hụt vì topK quá thấp.
051 |             var documents = store.similaritySearch(SearchRequest.builder().query(query)
052 |                     .topK(Math.max(1, state.count())).similarityThreshold(properties.minSimilarity()).build());
053 |             var candidates = new HashMap<String, Integer>();
054 |             books.forEach(book -> candidates.put(BookSearchIndex.documentId(book.id()), book.id()));
055 |             var scores = new HashMap<Integer, Double>();
056 |             for (var document : documents) {
057 |                 Integer id = candidates.get(document.getId());
058 |                 if (id != null && document.getScore() != null && Double.isFinite(document.getScore())) {
059 |                     scores.put(id, document.getScore());
060 |                 }
061 |             }
062 |             return ready(HybridSearchRanker.rank(query, books, scores));
063 |         } catch (RuntimeException e) {
064 |             // Bảng chưa tạo, Ollama dừng hoặc truy vấn lỗi: catalog vẫn tìm được bằng SQL.
065 |             return fallback("UNAVAILABLE");
066 |         }
067 |     }
068 |
069 |     private Result ready(List<BookResponse> books) {
070 |         return new Result(books, new SearchMetadata("hybrid", "READY", "Tìm theo ý nghĩa và từ khóa."));
071 |     }
072 |
073 |     public Result fallback(String status) {
074 |         String message = switch (status) {
075 |             case "INDEXING" -> "Đang chuẩn bị tìm kiếm theo ý nghĩa. Hiện hiển thị kết quả theo từ khóa.";
076 |             case "UNAVAILABLE", "INDEX_LIMIT" -> "Tìm kiếm theo ý nghĩa tạm chưa sẵn sàng. Hiện hiển thị kết quả theo từ khóa.";
077 |             default -> "Kết quả tìm theo từ khóa.";
078 |         };
079 |         return new Result(List.of(), new SearchMetadata("keyword", status, message));
080 |     }
081 |
082 |     public record Result(List<BookResponse> books, SearchMetadata metadata) {
083 |         public boolean hybrid() {
084 |             return "hybrid".equals(metadata.mode());
085 |         }
086 |     }
087 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | DTO sách tách khỏi Entity/JPA; mang dữ liệu đã đọc sang luồng AI. |
| 4 | DTO báo mode/status/message của cả lần tìm. |
| 5 | Đóng gói q, topK, threshold gửi cho VectorStore. |
| 6 | Interface thêm/xóa/tìm document; implementation được chọn trong SearchConfiguration. |
| 7 | Cho phép lấy bean tùy chọn; AI tắt không có VectorStore vẫn khởi động được. |
| 8 | Đăng ký lớp xử lý nghiệp vụ với Spring. |
| 10 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 12 | Bean xử lý truy xuất semantic. |
| 13 | Lớp tách việc gọi vector khỏi service catalog. |
| 14 | Đầu mối kiểm tra tính mới của index. |
| 15 | Store tùy chọn được tạo khi AI bật. |
| 16 | Các giới hạn/ngưỡng của tìm kiếm. |
| 18 | Constructor nhận dependency, không gọi Ollama lúc tạo object. |
| 19 | Constructor nhận dependency, không gọi Ollama lúc tạo object. |
| 20 | Gắn index. |
| 21 | Lấy store nếu được tạo; null là hợp lệ khi disabled. |
| 22 | Gắn cấu hình. |
| 23 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 25 | Công bố giới hạn để BookService lấy tối đa limit+1. |
| 26 | Trả maxBooks từ cấu hình. |
| 27 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 29 | Kiểm tra AI có được cấu hình sử dụng không; không kiểm tra health provider trực tiếp. |
| 30 | Phải bật cờ và có store bean; true chưa bảo đảm provider đang hoạt động. |
| 31 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 33 | Nhận query và DTO của tập ứng viên hợp lệ. |
| 34 | Ưu tiên kiểm tra cờ tắt. |
| 35 | Trả metadata disabled, chưa chạy SQL ở lớp này. |
| 36 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 37 | Không tìm vector với tập ứng viên quá giới hạn. |
| 38 | Báo INDEX_LIMIT. |
| 39 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 40 | Nếu bộ lọc không còn sách thì tiết kiệm lời gọi model. |
| 41 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 42 | Báo NO_CANDIDATES; không báo đã dùng AI. |
| 43 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 44 | Bọc phần có thể lỗi do DB/model. |
| 45 | Đọc hash/signature của index trước khi truy vấn. |
| 46 | Chỉ READY mới tiếp tục. |
| 47 | Chuyển nguyên status từ index thành metadata keyword. |
| 48 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 49 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 50 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 51 | Tạo SearchRequest từ q và gọi store; store tự embed query. |
| 52 | K bao phủ số document trong index, tối thiểu 1; áp threshold từ cấu hình. Đây không phải size phân trang UI. |
| 53 | Map UUID document → ID sách ứng viên. |
| 54 | Tạo UUID cùng hàm với index để ánh xạ chính xác. |
| 55 | Map bookId → điểm vector trả về, không phải điểm RRF. |
| 56 | Duyệt các document gần do store trả về. |
| 57 | Chỉ ánh xạ được nếu UUID thuộc tập ứng viên hiện hành. |
| 58 | Loại document ngoài tập, thiếu score hoặc score NaN/vô cực. |
| 59 | Giữ điểm hợp lệ theo bookId. |
| 60 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 61 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 62 | Gộp keyword + semantic bằng ranker, trả metadata hybrid/READY. |
| 63 | Bắt lỗi runtime của index/model/store. |
| 64 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 65 | Fallback UNAVAILABLE; BookService sẽ thực thi SQL từ khóa. |
| 66 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 67 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 69 | Helper đóng gói kết quả khi nhánh vector hoàn tất. |
| 70 | Thông báo cả lượt đã dùng hybrid; không gắn nhãn nguồn cho từng sách. |
| 71 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 73 | Tạo metadata báo không sử dụng hybrid. |
| 74 | Chọn message tiếng Việt theo status. |
| 75 | INDEXING: thông báo đang chuẩn bị index và tạm dùng keyword. |
| 76 | UNAVAILABLE/INDEX_LIMIT: thông báo semantic tạm chưa sẵn sàng. |
| 77 | Các status khác dùng thông báo keyword chung. |
| 78 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 79 | Trả list rỗng ở lớp semantic và metadata; service phía trên mới truy vấn SQL. |
| 80 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 82 | Record chứa danh sách xếp hạng và thông tin mode/status/message. |
| 83 | Helper để BookService chọn nhánh xử lý. |
| 84 | Mode hybrid là điều kiện của nhánh kết quả RRF, không dựa vào list có rỗng hay không. |
| 85 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 86 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 87 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |

<a id="file-21"></a>

### 11.21. HybridSearchRanker — ghép thứ hạng, không tính lại cosine

Nguồn: [backend/src/main/java/com/bookstore/search/HybridSearchRanker.java](backend/src/main/java/com/bookstore/search/HybridSearchRanker.java).

Đây là thuật toán Java do ứng dụng bổ sung. Keyword trong hybrid chuẩn hóa bỏ dấu; SQL fallback có hành vi dấu theo collation MariaDB. Không có bảng chủ đề hoặc xử lý riêng từ kinh tế.

```text
001 | package com.bookstore.search;
002 |
003 | import com.bookstore.dto.ApiDtos.BookResponse;
004 |
005 | import java.text.Normalizer;
006 | import java.util.*;
007 |
008 | /** Reciprocal Rank Fusion: combine rankings without comparing unlike scores. */
009 | public final class HybridSearchRanker {
010 |     private HybridSearchRanker() {
011 |     }
012 |
013 |     public static List<BookResponse> rank(String query, List<BookResponse> books,
014 |                                           Map<Integer, Double> similarities) {
015 |         String term = normalize(query);
016 |         var keywords = books.stream()
017 |                 .filter(book -> normalize(book.title()).contains(term)
018 |                         || normalize(book.author()).contains(term) || normalize(book.publisher()).contains(term))
019 |                 .sorted(Comparator.comparing((BookResponse book) -> !normalize(book.title()).equals(term))
020 |                         .thenComparing(BookResponse::id))
021 |                 .toList();
022 |         // Cosine đã được MariaDB tính; Java chỉ gộp hai bảng thứ hạng bằng RRF.
023 |         var semantic = books.stream().filter(book -> similarities.containsKey(book.id()))
024 |                 .sorted(Comparator.comparingDouble((BookResponse book) -> similarities.get(book.id())).reversed()
025 |                         .thenComparing(BookResponse::id))
026 |                 .toList();
027 |         var scores = new HashMap<Integer, Double>();
028 |         addRanks(scores, keywords);
029 |         addRanks(scores, semantic);
030 |
031 |         return books.stream().filter(book -> scores.containsKey(book.id()))
032 |                 .sorted(Comparator.comparing((BookResponse book) -> !normalize(book.title()).equals(term))
033 |                         .thenComparing(Comparator.comparingDouble((BookResponse book) -> scores.get(book.id())).reversed())
034 |                         .thenComparing(BookResponse::id))
035 |                 .toList();
036 |     }
037 |
038 |     private static void addRanks(Map<Integer, Double> scores, List<BookResponse> books) {
039 |         for (int i = 0; i < books.size(); i++) {
040 |             scores.merge(books.get(i).id(), 1.0 / (60 + i + 1), Double::sum);
041 |         }
042 |     }
043 |
044 |     public static String normalize(String value) {
045 |         return Normalizer.normalize(Objects.toString(value, ""), Normalizer.Form.NFD)
046 |                 .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('đ', 'd')
047 |                 .strip().replaceAll("\\s+", " ");
048 |     }
049 | }
```

| Dòng | Giải thích và lý do |
|---|---|
| 1 | Khai báo namespace của lớp; giúp Spring quét component trong package com.bookstore. |
| 3 | DTO sách tách khỏi Entity/JPA; mang dữ liệu đã đọc sang luồng AI. |
| 5 | Tách dấu Unicode phục vụ keyword Java trong luồng hybrid. |
| 6 | Nhập nhóm kiểu từ package được chỉ định; tên import không tự tạo bean hoặc chạy truy vấn. |
| 8 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 9 | Utility class final, chỉ cung cấp hàm static. |
| 10 | Constructor private ngăn tạo đối tượng không cần thiết. |
| 11 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 13 | Nhận q, danh sách ứng viên, map điểm cosine theo bookId; trả sách đã gộp hạng. |
| 14 | Nhận q, danh sách ứng viên, map điểm cosine theo bookId; trả sách đã gộp hạng. |
| 15 | Chuẩn hóa câu tìm một lần cho nhánh keyword. |
| 16 | Bắt đầu tạo danh sách keyword từ ứng viên. |
| 17 | Giữ tên sách chứa nguyên chuỗi đã chuẩn hóa. |
| 18 | Hoặc tác giả/NXB chứa chuỗi; không xét mô tả hoặc category như keyword. |
| 19 | Ưu tiên title khớp hoàn toàn: biểu thức !equals cho exact=false, false đứng trước true. |
| 20 | ID tăng để phá hòa; chưa có thuật toán lexical scoring phức tạp. |
| 21 | Thu danh sách keyword theo hạng vừa sắp. |
| 22 | Chú thích của tác giả giải thích ý định; không phải câu lệnh chạy. |
| 23 | Danh sách semantic chỉ gồm sách có score trong map, tức đã qua truy vấn/threshold. |
| 24 | Sắp theo score giảm; điểm cao hơn đứng trước. |
| 25 | Phá hòa bằng ID tăng. |
| 26 | Thu thành bảng xếp hạng semantic. |
| 27 | Map điểm RRF; khác map similarities cosine đầu vào. |
| 28 | Cộng đóng góp từ danh sách keyword. |
| 29 | Cộng đóng góp từ danh sách semantic. |
| 31 | Chỉ trả sách xuất hiện ở ít nhất một danh sách, không trả toàn bộ ứng viên. |
| 32 | Exact title được ưu tiên trước cả điểm RRF. |
| 33 | Sau exact title, sắp điểm RRF giảm. |
| 34 | ID tăng phá hòa để kết quả ổn định. |
| 35 | Trả danh sách cuối; BookService còn đọc lại/lọc/sort/phân trang. |
| 36 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 38 | Helper cộng điểm từ một danh sách có thứ hạng. |
| 39 | Duyệt index bắt đầu 0 nhưng hạng thực là i+1. |
| 40 | merge tạo hoặc cộng 1/(60+hạng) vào điểm hiện có; Double::sum cộng đóng góp của hai danh sách. |
| 41 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 42 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 44 | Chuẩn hóa keyword/tên trường, không sửa text gửi model. |
| 45 | Null thành rỗng; NFD tách chữ có dấu thành ký tự nền và dấu tổ hợp. |
| 46 | Xóa dấu tổ hợp, lower theo Locale.ROOT, đổi đ thành d. |
| 47 | Bỏ trắng hai đầu và gộp nhiều khoảng trắng thành một. |
| 48 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
| 49 | Đóng khối/hàm/biểu thức đã mở; kết thúc phạm vi hiện tại, không gọi thêm model hay database. |
