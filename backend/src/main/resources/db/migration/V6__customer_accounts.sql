-- V6: imported from customer_accounts.sql. Run after V5, before V7.
-- Dữ liệu khách hàng mẫu cho book_reviews.sql và đơn hàng bổ sung sau này.
-- Chọn database ecobook_db trước khi chạy; chạy file này TRƯỚC book_reviews.sql.
-- 26 tài khoản: ID 1 và 6..30; giữ nguyên tài khoản đã có, không ghi đè.
-- Mốc hiện tại: 25/11/2026. Ngày tạo rải từ 25/07 đến 25/08/2026.
-- Theo seed hiện có: tài khoản mẫu bị khóa, không có mật khẩu đăng nhập.
-- Đơn hàng mẫu có thể tham chiếu các ID này bằng SQL; muốn đặt hàng qua ứng dụng
-- cần đặt mật khẩu BCrypt riêng và chuyển status thành ACTIVE.
SET NAMES utf8mb4;

CREATE TEMPORARY TABLE seed_customer_accounts (
    id BIGINT PRIMARY KEY,
    full_name VARCHAR(150) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    phone VARCHAR(255) NOT NULL,
    address VARCHAR(1000) NOT NULL,
    created_at DATETIME(6) NOT NULL
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO seed_customer_accounts (id, full_name, email, phone, address, created_at) VALUES
 (1, 'Khách mẫu 01', 'sample1@example.test', '0900000001', '12 Đường Sách, Thành phố Hồ Chí Minh', '2026-07-25 08:15:00'),
 (6, 'Minh Anh', 'review-demo.a@sample.invalid', '0900000006', '18 Nguyễn Văn Cừ, Hà Nội', '2026-07-26 09:42:00'),
 (7, 'Quang Huy', 'review-demo.b@sample.invalid', '0900000007', '35 Lê Lợi, Đà Nẵng', '2026-07-27 14:20:00'),
 (8, 'Thu Hà', 'review-demo.c@sample.invalid', '0900000008', '62 Nguyễn Trãi, Thành phố Hồ Chí Minh', '2026-07-28 19:35:00'),
 (9, 'Nguyễn Hoàng Nam', 'hoangnam09@example.test', '0900000009', '24 Trần Phú, Hải Phòng', '2026-07-30 10:08:00'),
 (10, 'Trần Ngọc Linh', 'ngoclinh10@example.test', '0900000010', '47 Võ Văn Tần, Thành phố Hồ Chí Minh', '2026-07-31 16:54:00'),
 (11, 'Lê Đức Minh', 'ducminh11@example.test', '0900000011', '15 Hoàng Diệu, Đà Nẵng', '2026-08-01 07:25:00'),
 (12, 'Phạm Thảo Vy', 'thaovy12@example.test', '0900000012', '83 Hai Bà Trưng, Hà Nội', '2026-08-02 20:12:00'),
 (13, 'Hoàng Gia Bảo', 'giabao13@example.test', '0900000013', '29 Mậu Thân, Cần Thơ', '2026-08-03 11:48:00'),
 (14, 'Võ Khánh Ngân', 'khanhngan14@example.test', '0900000014', '56 Điện Biên Phủ, Huế', '2026-08-04 13:36:00'),
 (15, 'Đặng Tuấn Kiệt', 'tuankiet15@example.test', '0900000015', '11 Phan Đình Phùng, Đà Lạt', '2026-08-06 18:05:00'),
 (16, 'Bùi Phương Anh', 'phuonganh16@example.test', '0900000016', '72 Nguyễn Đình Chiểu, Thành phố Hồ Chí Minh', '2026-08-07 08:57:00'),
 (17, 'Đỗ Thành Đạt', 'thanhdat17@example.test', '0900000017', '38 Lạch Tray, Hải Phòng', '2026-08-08 15:23:00'),
 (18, 'Hồ Mỹ Duyên', 'myduyen18@example.test', '0900000018', '91 Ngô Quyền, Đà Nẵng', '2026-08-09 21:10:00'),
 (19, 'Ngô Hải Đăng', 'haidang19@example.test', '0900000019', '64 Cầu Giấy, Hà Nội', '2026-08-10 09:31:00'),
 (20, 'Dương Thanh Trúc', 'thanhtruc20@example.test', '0900000020', '27 Nguyễn Việt Hồng, Cần Thơ', '2026-08-12 12:46:00'),
 (21, 'Lý Quốc Hưng', 'quochung21@example.test', '0900000021', '45 Quang Trung, Quy Nhơn', '2026-08-13 17:19:00'),
 (22, 'Mai Bảo Ngọc', 'baongoc22@example.test', '0900000022', '16 Lê Hồng Phong, Nha Trang', '2026-08-14 10:52:00'),
 (23, 'Nguyễn Nhật Quang', 'nhatquang23@example.test', '0900000023', '88 Xô Viết Nghệ Tĩnh, Thành phố Hồ Chí Minh', '2026-08-15 19:04:00'),
 (24, 'Trần Diệu Linh', 'dieulinh24@example.test', '0900000024', '33 Bà Triệu, Hà Nội', '2026-08-17 08:39:00'),
 (25, 'Lê Anh Khoa', 'anhkhoa25@example.test', '0900000025', '54 Hàm Nghi, Đà Nẵng', '2026-08-18 14:17:00'),
 (26, 'Phạm Yến Nhi', 'yennhi26@example.test', '0900000026', '21 Trần Hưng Đạo, Huế', '2026-08-19 20:43:00'),
 (27, 'Vũ Minh Khôi', 'minhkhoi27@example.test', '0900000027', '69 Phan Chu Trinh, Vũng Tàu', '2026-08-21 11:26:00'),
 (28, 'Đặng Hà My', 'hamy28@example.test', '0900000028', '42 Nguyễn Văn Linh, Cần Thơ', '2026-08-22 16:08:00'),
 (29, 'Bùi Trung Hiếu', 'trunghieu29@example.test', '0900000029', '17 Hùng Vương, Đà Lạt', '2026-08-24 09:55:00'),
 (30, 'Đỗ Lan Chi', 'lanchi30@example.test', '0900000030', '76 Lê Văn Sỹ, Thành phố Hồ Chí Minh', '2026-08-25 18:32:00');

START TRANSACTION;

-- Chỉ thêm khi cả ID và email đều chưa được sử dụng. Không đổi dữ liệu cũ.
INSERT INTO accounts (id, full_name, email, phone, address, password_hash, role, status, token_version, created_at)
SELECT s.id, s.full_name, s.email, s.phone, s.address,
       '!disabled-seed-account', 'CUSTOMER', 'BLOCKED', 0, s.created_at
FROM seed_customer_accounts s
WHERE NOT EXISTS (SELECT 1 FROM accounts a WHERE a.id = s.id OR a.email = s.email);

COMMIT;

-- Phải trả về 0 dòng: nếu có, ID/email bị chiếm bởi tài khoản khác; kiểm tra
-- trước khi nhập đánh giá để tránh gán đánh giá cho sai người.
SELECT s.id AS expected_id, s.email AS expected_email,
       a.email AS actual_email, e.id AS actual_email_owner_id
FROM seed_customer_accounts s
LEFT JOIN accounts a ON a.id = s.id
LEFT JOIN accounts e ON e.email = s.email
WHERE a.id IS NULL OR a.email <> s.email OR e.id <> s.id;

-- Phải trả về 0 dòng: các account_id được book_reviews.sql tham chiếu.
SELECT r.account_id AS missing_review_account_id
FROM (SELECT 1 AS account_id UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8) r
LEFT JOIN accounts a ON a.id = r.account_id
WHERE a.id IS NULL;

SELECT a.id, a.full_name, a.email, a.role, a.status, a.created_at
FROM accounts a JOIN seed_customer_accounts s ON a.id = s.id AND a.email = s.email
ORDER BY a.id;

DROP TEMPORARY TABLE seed_customer_accounts;
