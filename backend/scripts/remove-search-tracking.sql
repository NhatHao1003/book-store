-- Chạy thủ công trong HeidiSQL sau khi đã chọn đúng database ứng dụng.
-- Chỉ xóa bảng sự kiện cũ và dữ liệu tracking; giữ nguyên sách và vector.
-- Backend mới không cần bảng này. Sao lưu nếu muốn giữ thống kê trước đây.
DROP TABLE IF EXISTS search_events;
