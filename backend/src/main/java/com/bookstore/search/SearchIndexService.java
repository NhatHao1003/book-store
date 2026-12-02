package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.repository.BookRepository;
import com.bookstore.mapper.CatalogMapper;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.time.LocalDateTime;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.event.TransactionalEventListener;
import com.bookstore.exception.BusinessException;

// Đối chiếu theo yêu cầu Admin; cập nhật từng sách khi có thay đổi.
@Component
public class SearchIndexService {
    private static final Logger log = LoggerFactory.getLogger(SearchIndexService.class);
    // Chỉ đọc metadata, không tải mảng embedding vào RAM.
    private static final String SELECT_ENTRIES = "SELECT id, JSON_VALUE(metadata, '$.contentHash'), "
            + "JSON_VALUE(metadata, '$.bookId') FROM " + SearchConfiguration.VECTOR_TABLE;
    private static final RowMapper<Entry> ENTRY_MAPPER =
            (rs, row) -> new Entry(rs.getString(1), rs.getString(2), rs.getString(3));
    private final BookRepository books;
    private final CatalogMapper mapper;
    private final TransactionTemplate read;
    private final VectorStore store;
    private final JdbcTemplate jdbc;
    private final SearchConfiguration.Properties properties;
    private final Executor executor;
    private final VectorSyncProgress progress = new VectorSyncProgress();

    /** Nhận các dependency và tạo transaction đọc ngắn; không quét sách hoặc gọi AI khi khởi tạo. */
    public SearchIndexService(BookRepository books, CatalogMapper mapper,
                              PlatformTransactionManager transactions, ObjectProvider<VectorStore> stores,
                              JdbcTemplate jdbc, SearchConfiguration.Properties properties,
                              @Qualifier("bookVectorExecutor") Executor executor) {
        this.books = books;
        this.mapper = mapper;
        this.read = new TransactionTemplate(transactions);
        this.read.setReadOnly(true);
        this.store = stores.getIfAvailable();
        this.jdbc = jdbc;
        this.properties = properties;
        this.executor=executor;
    }

    /** Đếm vector để luồng tìm kiếm chọn topK trước khi lọc dữ liệu sách hiện tại. */
    public int countVectors() {
        return Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(*) FROM " + SearchConfiguration.VECTOR_TABLE,Integer.class));
    }

    /** Kiểm tra cờ bật và sự tồn tại của store, không thử kết nối Gemini hoặc database. */
    public boolean enabled() { return properties.enabled() && store!=null; }

    /** Trả snapshot tiến độ trong RAM cho giao diện polling, không truy vấn catalog. */
    public SyncState syncState() {
        return progress.snapshot();
    }

    /** Nhận ID sách sau commit và xếp việc vào worker; queue đầy không làm lỗi thao tác lưu đã commit. */
    @TransactionalEventListener
    public void onBookChanged(BookChanged event) {
        synchronized (progress) {
            if(enabled()) submit(() -> processBook(event.bookId()));
        }
    }

    /** Đặt chỗ cho một lượt đồng bộ thủ công và trả tiến độ ngay sau khi xếp việc thành công. */
    public SyncState startSynchronization() {
        if(!enabled()) throw new BusinessException(503,"SEMANTIC_DISABLED","Tìm kiếm ngữ nghĩa chưa được cấu hình.");
        synchronized (progress) {
            progress.beginManual();
            if (!submit(() -> {
                try { synchronizeAll(); }
                finally { progress.endManual(); }
            })) {
                progress.endManual();
                throw new BusinessException(503,"VECTOR_QUEUE_FULL","Hàng đợi đang đầy, vui lòng thử lại.");
            }
            return syncState();
        }
    }

    /** Bọc vòng đời tác vụ; true chỉ có nghĩa executor nhận việc, không bảo đảm đồng bộ thành công. */
    private boolean submit(Runnable work) {
        progress.queued();
        try {
            executor.execute(()->{
                progress.started();
                try { work.run(); }
                catch(RuntimeException e) { recordError("VECTOR_SYNC_FAILED",e); }
                finally { progress.finished(); }
            });
            return true;
        } catch(RuntimeException e) {
            progress.rejected();
            recordError("VECTOR_QUEUE_FULL",e);
            return false;
        }
    }

    /** Lưu mã lỗi an toàn cho UI và chỉ log loại exception, tránh lộ thông tin từ provider. */
    private void recordError(String code,RuntimeException error) {
        progress.failed(code);
        log.warn("Vector synchronization failed ({})",error.getClass().getSimpleName());
    }

    /** Chỉ sửa sách thiếu/cũ; lỗi một sách dừng phần tạo vector nhưng vẫn dọn được vector dư. */
    private void synchronizeAll() {
        var comparison = compareIndex();
        for (long bookId : comparison.pendingBooks()) {
            try {
                processBook(bookId);
            } catch(RuntimeException e) { recordError("VECTOR_SYNC_FAILED",e);break; }
        }
        var extra = comparison.extraVectors();
        if(!extra.isEmpty()) {
            store.delete(extra);
            progress.vectorsRemoved(extra.size());
        }
    }

    /** Trả thống kê thiếu/cũ/dư bằng metadata; không đọc mảng embedding hoặc gọi Gemini. */
    public VectorInspection inspect() {
        try {
            return compareIndex().inspection();
        } catch(RuntimeException e) {
            return new VectorInspection(false,LocalDateTime.now(),null,null,null,null,null,null,null,"VECTOR_DATA_UNAVAILABLE");
        }
    }

    /** Đối chiếu một lần, dùng chung kết quả cho thống kê Admin và danh sách công việc cần đồng bộ. */
    private IndexComparison compareIndex() {
        var catalog = snapshot();
        var existing = entries();
        long total = existing.size();
        long missing = 0, stale = 0;
        var pending = new ArrayList<Long>();
        for (var book : catalog) {
            var entry = existing.remove(documentId(book.id()));
            if (entry == null) {
                missing++;
            } else if (entry.matches(book.id(), hash(book))) {
                continue;
            } else {
                stale++;
            }
            pending.add(book.id());
        }
        long active = catalog.size();
        var extra = List.copyOf(existing.keySet());
        var inspection = new VectorInspection(true, LocalDateTime.now(), active, total, active - missing,
                active - missing - stale, missing, stale, (long) extra.size(), null);
        return new IndexComparison(inspection, pending, extra);
    }

    /** Đọc sách ACTIVE và map sang DTO trong transaction, để xử lý tiếp sau khi transaction đã đóng. */
    private List<BookResponse> snapshot() {
        return read.execute(status->books.findByStatusOrderByIdAsc("ACTIVE",Pageable.unpaged()).stream().map(mapper::book).toList());
    }

    /** Đọc trạng thái mới nhất của một sách; sách không tồn tại hoặc không ACTIVE trả null. */
    private BookResponse currentBook(long bookId) {
        return read.execute(status->books.findById(bookId).filter(b->"ACTIVE".equals(b.getStatus())).map(mapper::book).orElse(null));
    }

    /** Dùng chung cho sự kiện và đồng bộ thủ công; chỉ tăng bộ đếm khi xử lý sách không ném lỗi. */
    private void processBook(long bookId) {
        progress.bookProcessed(synchronizeBook(bookId));
    }

    /**
     * Xóa vector nếu sách không ACTIVE, bỏ qua nếu hash/metadata đúng, còn lại tạo embedding và upsert.
     * Trả true khi đã ghi/xóa; đọc lại sau thao tác để phát hiện sách thay đổi trong lúc gọi provider.
     */
    boolean synchronizeBook(long bookId) {
        var book=currentBook(bookId);
        String id=documentId(bookId);
        if(book==null) {
            store.delete(List.of(id));
            if(currentBook(bookId)!=null) throw contentChanged();
            return true;
        }
        String content = text(book);
        String contentHash = hash(book.title(), content);
        var rows = jdbc.query(SELECT_ENTRIES + " WHERE id = ?", ENTRY_MAPPER, id);
        var existing=rows.isEmpty()?null:rows.getFirst();
        if(existing!=null && existing.matches(bookId, contentHash)) return false;
        store.add(List.of(Document.builder().id(id).text(content)
                .metadata(Map.of("bookId",book.id(),"title",book.title(),"contentHash",contentHash)).build()));
        var current=currentBook(bookId);
        if(current==null || !contentHash.equals(hash(current))) throw contentChanged();
        return true;
    }

    /** Báo vector vừa xử lý không còn ứng với sách hiện tại; sự kiện tiếp theo hoặc manual sẽ sửa lại. */
    private BusinessException contentChanged() {
        return new BusinessException(409,"VECTOR_CONTENT_CHANGED","Sách đã thay đổi trong khi cập nhật vector. Vui lòng đồng bộ lại.");
    }

    /** Nạp metadata thành map theo UUID để đối chiếu; không tải cột embedding vào RAM. */
    private Map<String, Entry> entries() {
        var result = new HashMap<String, Entry>();
        jdbc.query(SELECT_ENTRIES, ENTRY_MAPPER).forEach(entry -> result.put(entry.id(), entry));
        return result;
    }

    /** Tạo UUID ổn định từ ID sách, giúp upsert nhiều lần vẫn ghi vào cùng một document. */
    public static String documentId(long bookId) {
        return UUID.nameUUIDFromBytes(("bookstore:book:" + bookId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Ghép nội dung tìm kiếm, bỏ HTML mô tả và giới hạn 1.500 Unicode code point; không gồm giá/kho. */
    public static String text(BookResponse book) {
        String description = Objects.toString(book.description(), "")
                .replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").strip();
        // Một văn bản đại diện đầy đủ thông tin sách để tìm theo nhu cầu.
        String value = "Tên sách: " + book.title()
                + "\nTác giả: " + Objects.toString(book.author(), "")
                + "\nNhà xuất bản: " + Objects.toString(book.publisher(), "")
                + "\nThể loại: " + Objects.toString(book.category(), "")
                + "\nNội dung: " + description;
        int end = value.offsetByCodePoints(0, Math.min(value.codePointCount(0, value.length()), 1500));
        return value.substring(0, end);
    }

    /** Tính dấu vân tay của nội dung embedding để nhận biết sách cần cập nhật vector. */
    public static String hash(BookResponse book) {
        return hash(book.title(), text(book));
    }

    /** Dùng lại text đã tạo; giữ công thức SHA-256 cũ để tương thích với metadata đang lưu. */
    private static String hash(String title, String text) {
        try {
            String input = title + "\n" + text;
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private record Entry(String id, String hash,String bookId) {
        /** UUID được kiểm tra khi tra map/SQL; ở đây kiểm tra thêm hash và ID sách trong metadata. */
        boolean matches(long id, String contentHash) { return contentHash.equals(hash) && String.valueOf(id).equals(bookId); }
    }

    private record IndexComparison(VectorInspection inspection, List<Long> pendingBooks, List<String> extraVectors) {}

    public record VectorInspection(boolean available,LocalDateTime checkedAt,Long activeBooks,Long totalVectors,Long activeVectors,
            Long matchedBooks,Long missingBooks,Long staleBooks,Long extraVectors,String errorCode) {}
    public record SyncState(String status,long queuedBooks,long processedBooks,long changedBooks,LocalDateTime startedAt,LocalDateTime finishedAt,String errorCode) {}
}
