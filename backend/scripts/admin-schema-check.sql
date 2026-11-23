-- Chạy trên database EcoBook hiện có. Chỉ đọc; không reset dữ liệu.
SELECT DATABASE() AS database_name;
SELECT table_name, column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name IN ('books','accounts','orders','order_items','order_status_history','book_search_vectors_gemini')
ORDER BY table_name, ordinal_position;

-- Những cột bắt buộc đang thiếu. Kết quả rỗng nghĩa là đủ các cột được kiểm tra.
SELECT required.table_name, required.column_name AS missing_column
FROM (
    SELECT 'books' table_name, 'slug' column_name UNION ALL
    SELECT 'books','status' UNION ALL SELECT 'books','version' UNION ALL
    SELECT 'accounts','status' UNION ALL SELECT 'accounts','token_version' UNION ALL
    SELECT 'orders','status' UNION ALL SELECT 'orders','payment_status' UNION ALL
    SELECT 'order_status_history','order_id' UNION ALL
    SELECT 'order_status_history','changed_by' UNION ALL
    SELECT 'order_status_history','changed_at' UNION ALL
    SELECT 'order_status_history','note' UNION ALL
    SELECT 'book_search_vectors_gemini','metadata' UNION ALL
    SELECT 'book_search_vectors_gemini','embedding'
) required
LEFT JOIN information_schema.columns c
  ON c.table_schema = DATABASE() AND c.table_name = required.table_name AND c.column_name = required.column_name
WHERE c.column_name IS NULL;

SELECT table_name, constraint_name, constraint_type
FROM information_schema.table_constraints
WHERE table_schema = DATABASE() AND table_name IN ('books','accounts','orders','order_items','order_status_history');
SELECT tc.table_name, cc.constraint_name, cc.check_clause
FROM information_schema.check_constraints cc
JOIN information_schema.table_constraints tc
  ON tc.constraint_schema = cc.constraint_schema AND tc.constraint_name = cc.constraint_name
WHERE tc.table_schema = DATABASE() AND tc.table_name IN ('books','accounts','orders','order_items','order_status_history');
-- Nếu cột status không tồn tại, bỏ qua ba SELECT sau và gửi kết quả thiếu cột để soạn migration.
SELECT status, COUNT(*) AS total FROM books GROUP BY status;
SELECT status, COUNT(*) AS total FROM accounts GROUP BY status;
SELECT status, payment_status, COUNT(*) AS total FROM orders GROUP BY status, payment_status;
