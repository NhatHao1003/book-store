package com.bookstore.search;

import com.bookstore.exception.BusinessException;

import java.time.LocalDateTime;

// Trạng thái trong RAM của một backend; không giữ khóa khi gọi DB hoặc Gemini.
final class VectorSyncProgress {
    private boolean manualRunning;
    private long queued, processed, changed;
    private String status = "IDLE", errorCode;
    private LocalDateTime startedAt, finishedAt;

    /** Sao chép toàn bộ trạng thái dưới cùng một khóa để UI không nhận các bộ đếm lệch nhau. */
    synchronized SearchIndexService.SyncState snapshot() {
        return new SearchIndexService.SyncState(status, queued, processed, changed, startedAt, finishedAt, errorCode);
    }

    /** Chặn lượt manual trùng và reset kết quả lượt trước; giữ số tác vụ sự kiện còn trong queue. */
    synchronized void beginManual() {
        if (manualRunning) {
            throw new BusinessException(409, "VECTOR_SYNC_RUNNING", "Đang có lượt đồng bộ, vui lòng chờ.");
        }
        manualRunning = true;
        errorCode = null;
        processed = changed = 0;
        startedAt = LocalDateTime.now();
        finishedAt = null;
    }

    /** Nhả chỗ manual cả khi đồng bộ lỗi hoặc executor từ chối nhận việc. */
    synchronized void endManual() {
        manualRunning = false;
    }

    /** Đếm tác vụ chưa kết thúc, bao gồm tác vụ đang chạy; một lượt manual được tính là một tác vụ. */
    synchronized void queued() {
        queued++;
        status = "QUEUED";
    }

    /** Đánh dấu worker bắt đầu xử lý, không giữ khóa trong phần công việc DB/AI phía sau. */
    synchronized void started() {
        status = "RUNNING";
    }

    /** Kết thúc một tác vụ; chỉ chốt thời gian và kết quả chung khi không còn việc trong queue. */
    synchronized void finished() {
        queued--;
        if (queued == 0) {
            status = errorCode == null ? "SUCCEEDED" : "ERROR";
            finishedAt = LocalDateTime.now();
        }
    }

    /** Hoàn lại bộ đếm khi executor từ chối; giữ mã lỗi để Admin biết cần đồng bộ lại. */
    synchronized void rejected() {
        queued--;
        errorCode = "VECTOR_QUEUE_FULL";
        status = "ERROR";
    }

    /** Giữ mã lỗi gần nhất đến khi Admin bắt đầu lượt manual mới, kể cả có sự kiện thành công sau đó. */
    synchronized void failed(String code) {
        errorCode = code;
    }

    /** Sách xử lý không lỗi luôn tăng processed; chỉ tăng changed nếu có thao tác ghi/xóa vector. */
    synchronized void bookProcessed(boolean wrote) {
        processed++;
        if (wrote) changed++;
    }

    /** Cộng số vector dư đã yêu cầu xóa thành công; không cộng vào số sách được xử lý. */
    synchronized void vectorsRemoved(int count) {
        changed += count;
    }
}
