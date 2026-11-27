-- BOOK STORE - Khởi tạo database cho người clone project
-- Cập nhật: 12/11/2026. Yêu cầu MariaDB 11.8.9 (không dùng MySQL do có VECTOR).
-- Chỉ chạy trên server chưa có database ecobook_db. Không phải migration nâng cấp.
-- Không có DROP/TRUNCATE; không chạy lại hoặc tiếp tục import khi gặp lỗi.
-- HeidiSQL: mở file UTF-8, chạy toàn bộ script trên kết nối MariaDB mới.
-- MariaDB CLI: mariadb --default-character-set=utf8mb4 -u root -p
-- Sau đó: SOURCE D:/book-store/book-store.sql; (thay bằng đường dẫn clone thực tế)
-- Bao gồm 84 sách mẫu và schema nghiệp vụ; không chứa dữ liệu người dùng thật.
-- Không tạo chat/tracking vì hai phần này mới có bản thiết kế.
-- Vector Gemini 768 chiều để trống, không nhập vector Ollama hoặc vector giả.
-- Đăng ký Customer từ UI. Tạo Admin bằng ADMIN_EMAIL/ADMIN_PASSWORD lúc startup.
-- Hai account lịch sử BLOCKED trong seed không thể đăng nhập.
-- Sau import: cấu hình DB/JWT theo backend/README.md; API key Gemini là tùy chọn.

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET NAMES utf8mb4 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

-- 1. Tạo database mới. Nếu đã tồn tại, dừng import; không dùng chế độ --force.
CREATE DATABASE `ecobook_db` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci */;
USE `ecobook_db`;

-- 3. TẠO CẤU TRÚC BẢNG (DDL)

-- Bảng Danh Mục
CREATE TABLE `categories` (
  `id` INT(11) NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(150) NOT NULL COMMENT 'Tên thể loại sách',
  `slug` VARCHAR(150) NOT NULL UNIQUE COMMENT 'Đường dẫn tĩnh SEO',
  `icon` VARCHAR(60) DEFAULT NULL COMMENT 'Mã biểu tượng FontAwesome',
  `description` TEXT DEFAULT NULL COMMENT 'Mô tả thể loại',
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  CONSTRAINT `uk_categories_name` UNIQUE (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Danh mục sách';

-- Bảng Tác Giả
CREATE TABLE `authors` (
  `id` INT(11) NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(255) NOT NULL COMMENT 'Tên tác giả',
  `slug` VARCHAR(255) NOT NULL UNIQUE COMMENT 'Slug tác giả',
  `bio` TEXT DEFAULT NULL COMMENT 'Tiểu sử tóm tắt',
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Thông tin tác giả';

-- Bảng Nhà Xuất Bản
CREATE TABLE `publishers` (
  `id` INT(11) NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(255) NOT NULL COMMENT 'Tên nhà xuất bản',
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Nhà xuất bản';

-- Bảng Sách (Bảng chính)
CREATE TABLE `books` (
  `id` INT(11) NOT NULL AUTO_INCREMENT,
  `category_id` INT(11) NOT NULL COMMENT 'Khóa ngoại danh mục',
  `author_id` INT(11) DEFAULT NULL COMMENT 'Khóa ngoại tác giả',
  `publisher_id` INT(11) DEFAULT NULL COMMENT 'Khóa ngoại nhà xuất bản',
  `title` VARCHAR(500) NOT NULL COMMENT 'Tựa sách đầy đủ',
  `slug` VARCHAR(500) NOT NULL COMMENT 'Slug tựa sách',
  `original_price` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT 'Giá bìa niêm yết',
  `price` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT 'Giá bán khuyến mãi',
  `discount_rate` INT(3) NOT NULL DEFAULT 0 COMMENT 'Phần trăm giảm giá (%)',
  `stock_quantity` INT(11) NOT NULL DEFAULT 100 COMMENT 'Số lượng tồn kho',
  `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
  `version` BIGINT NOT NULL DEFAULT 0,
  `code` VARCHAR(50) DEFAULT NULL UNIQUE,
  `isbn` VARCHAR(32) DEFAULT NULL UNIQUE,
  `sold_quantity` INT(11) NOT NULL DEFAULT 0 COMMENT 'Số lượng đã bán',
  `rating_average` DECIMAL(3,2) NOT NULL DEFAULT 5.00 COMMENT 'Điểm đánh giá trung bình (1.00 - 5.00)',
  `review_count` INT(11) NOT NULL DEFAULT 0 COMMENT 'Số lượt đánh giá của độc giả',
  `cover_image` TEXT NOT NULL COMMENT 'Link ảnh bìa thật 100% từ CDN',
  `description` LONGTEXT DEFAULT NULL COMMENT 'Mô tả nội dung sách',
  `is_flash_sale` TINYINT(1) NOT NULL DEFAULT 0 COMMENT 'Có thuộc chương trình Flash Sale',
  `is_bestseller` TINYINT(1) NOT NULL DEFAULT 0 COMMENT 'Đạt danh hiệu Sách bán chạy',
  `is_new_release` TINYINT(1) NOT NULL DEFAULT 0 COMMENT 'Ấn bản mới phát hành',
  `is_featured` TINYINT(1) NOT NULL DEFAULT 0 COMMENT 'Sách nổi bật do ban biên tập chọn',
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_books_category` (`category_id`),
  KEY `idx_books_author` (`author_id`),
  KEY `idx_books_price` (`price`),
  KEY `idx_books_flash_sale` (`is_flash_sale`),
  CONSTRAINT `fk_books_categories` FOREIGN KEY (`category_id`) REFERENCES `categories` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_books_authors` FOREIGN KEY (`author_id`) REFERENCES `authors` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_books_publishers` FOREIGN KEY (`publisher_id`) REFERENCES `publishers` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Kho sách chi tiết';

-- Chỉ mục Gemini: cùng schema với V2__gemini_search_vectors.sql.
-- Để trống; backend tạo embedding bằng API key của người chạy.
CREATE TABLE book_search_vectors_gemini (
    id UUID NOT NULL PRIMARY KEY,
    content TEXT,
    metadata JSON,
    embedding VECTOR(768) NOT NULL,
    VECTOR INDEX gemini_search_embedding_idx (embedding) DISTANCE=cosine
) ENGINE=InnoDB;

-- Bảng Flash Sale Giờ Vàng
CREATE TABLE `flash_sales` (
  `id` INT(11) NOT NULL AUTO_INCREMENT,
  `book_id` INT(11) NOT NULL COMMENT 'Khóa ngoại sách tham gia Flash Sale',
  `flash_price` DECIMAL(12,2) NOT NULL COMMENT 'Giá siêu ưu đãi giờ vàng',
  `stock_limit` INT(11) NOT NULL DEFAULT 50 COMMENT 'Giới hạn số lượng bán trong đợt',
  `sold_count` INT(11) NOT NULL DEFAULT 0 COMMENT 'Số lượng đã bán trong đợt',
  `start_time` DATETIME NOT NULL COMMENT 'Thời gian bắt đầu',
  `end_time` DATETIME NOT NULL COMMENT 'Thời gian kết thúc',
  PRIMARY KEY (`id`),
  KEY `idx_flash_sales_book` (`book_id`),
  CONSTRAINT `fk_flash_sales_books` FOREIGN KEY (`book_id`) REFERENCES `books` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Sự kiện Flash Sale đếm ngược';

-- 4. CHÈN DỮ LIỆU DANH MỤC (CATEGORIES)
INSERT INTO `categories` (`id`, `name`, `slug`, `icon`, `description`) VALUES
  (1, 'Kinh Doanh & Khởi Nghiệp', 'kinh-doanh-khoi-nghiep', 'fa-solid fa-briefcase', 'Các tác phẩm quản trị, khởi nghiệp, tài chính đầu tư và kinh tế vĩ mô.'),
  (2, 'Văn Học & Tiểu Thuyết', 'van-hoc-tieu-thuyet', 'fa-solid fa-feather-pointed', 'Tiểu thuyết kinh điển, văn học đương đại, tản văn và thơ ca tuyển chọn.'),
  (3, 'Kỹ Năng & Phát Triển Bản Thân', 'ky-nang-phat-trien', 'fa-solid fa-compass', 'Tâm lý học ứng dụng, rèn luyện tư duy, phương pháp làm việc hiệu suất cao.'),
  (4, 'Công Nghệ & Lập Trình', 'cong-nghe-lap-trinh', 'fa-solid fa-microchip', 'Khoa học máy tính, trí tuệ nhân tạo, lập trình và chuyển đổi số.'),
  (5, 'Thiếu Nhi & Nuôi Dạy Con', 'thieu-nhi-gia-dinh', 'fa-solid fa-child-reaching', 'Sách tranh thiếu nhi, truyện cổ tích, bách khoa toàn thư và phương pháp giáo dục.'),
  (6, 'Chính Trị - Triết Học - Lịch Sử', 'chinh-tri-triet-hoc-lich-su', 'fa-solid fa-landmark', 'Lịch sử thế giới & Việt Nam, tư tưởng triết học và các tác phẩm kinh điển.');

-- 5. CHÈN DỮ LIỆU TÁC GIẢ (AUTHORS)
INSERT INTO `authors` (`id`, `name`, `slug`, `bio`) VALUES
  (1, 'MORGAN HOUSEL', 'morgan-housel-1', 'Tác giả MORGAN HOUSEL với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (2, 'COLE NUSSBAUMER KNAFLIC', 'cole-nussbaumer-knaflic-2', 'Tác giả COLE NUSSBAUMER KNAFLIC với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (3, 'HIRATA HARUKA', 'hirata-haruka-3', 'Tác giả HIRATA HARUKA với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (4, 'ROBERT T. KIYOSAKI', 'robert-t-kiyosaki-4', 'Tác giả ROBERT T. KIYOSAKI với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (5, 'THOMAS PIKETTY', 'thomas-piketty-5', 'Tác giả THOMAS PIKETTY với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (6, 'DR. YANIV ZAID', 'dr-yaniv-zaid-6', 'Tác giả DR. YANIV ZAID với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (7, 'TOM GORMAN', 'tom-gorman-7', 'Tác giả TOM GORMAN với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (8, 'GEORGE SAMUEL CLASON', 'george-samuel-clason-8', 'Tác giả GEORGE SAMUEL CLASON với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (9, 'HOÀNG THẠCH CÔNG', 'hoang-thach-cong-9', 'Tác giả HOÀNG THẠCH CÔNG với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (10, 'PHAN VĂN TRƯỜNG', 'phan-van-truong-10', 'Tác giả PHAN VĂN TRƯỜNG với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (11, 'JL COLLINS', 'jl-collins-11', 'Tác giả JL COLLINS với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (12, 'ROBIN SHARMA', 'robin-sharma-12', 'Tác giả ROBIN SHARMA với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (13, 'ERIC RIES', 'eric-ries-13', 'Tác giả ERIC RIES với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (14, 'MẶC HƯƠNG ĐỒNG KHỨU', 'mac-huong-dong-khuu-14', 'Tác giả MẶC HƯƠNG ĐỒNG KHỨU với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (15, 'NGUYỄN NHẬT ÁNH', 'nguyen-nhat-anh-15', 'Tác giả NGUYỄN NHẬT ÁNH với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (16, 'FREDRIK BACKMAN', 'fredrik-backman-16', 'Tác giả FREDRIK BACKMAN với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (17, 'NHỤC BAO BẤT CẬT NHỤC', 'nhuc-bao-bat-cat-nhuc-17', 'Tác giả NHỤC BAO BẤT CẬT NHỤC với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (18, 'JUN PHẠM (365 BAND)', 'jun-pham-365-band-18', 'Tác giả JUN PHẠM (365 BAND) với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (19, 'J. K. ROWLING', 'j-k-rowling-19', 'Tác giả J. K. ROWLING với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (20, 'TÂY TỬ TỰ', 'tay-tu-tu-20', 'Tác giả TÂY TỬ TỰ với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (21, 'GABRIEL GARCIA MÁRQUEZ', 'gabriel-garcia-marquez-21', 'Tác giả GABRIEL GARCIA MÁRQUEZ với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (22, 'AGATHA CHRISTIE', 'agatha-christie-22', 'Tác giả AGATHA CHRISTIE với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (23, 'MẠC THẦN HOAN', 'mac-than-hoan-23', 'Tác giả MẠC THẦN HOAN với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (24, 'MADELINE MILLER', 'madeline-miller-24', 'Tác giả MADELINE MILLER với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (25, 'HECTOR MALOT', 'hector-malot-25', 'Tác giả HECTOR MALOT với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (26, 'M. SCOTT PECK', 'm-scott-peck-26', 'Tác giả M. SCOTT PECK với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (27, 'STEPHEN R. COVEY', 'stephen-r-covey-27', 'Tác giả STEPHEN R. COVEY với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (28, 'CHRISTINA SUNGAIE CHOI, PECK CHO', 'christina-sungaie-choi-peck-cho-28', 'Tác giả CHRISTINA SUNGAIE CHOI, PECK CHO với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (29, 'MIHALY CSIKSZENTMIHALYI', 'mihaly-csikszentmihalyi-29', 'Tác giả MIHALY CSIKSZENTMIHALYI với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (30, 'JAMES CLEAR', 'james-clear-30', 'Tác giả JAMES CLEAR với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (31, 'HAE MIN', 'hae-min-31', 'Tác giả HAE MIN với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (32, 'INAMORI KAZUO', 'inamori-kazuo-32', 'Tác giả INAMORI KAZUO với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (33, 'LÝ THƯỢNG LONG', 'ly-thuong-long-33', 'Tác giả LÝ THƯỢNG LONG với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (34, 'WILLIAM ZINSSER', 'william-zinsser-34', 'Tác giả WILLIAM ZINSSER với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (35, 'ROBERT GREENE', 'robert-greene-35', 'Tác giả ROBERT GREENE với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (36, 'TRƯƠNG TIẾU HẰNG', 'truong-tieu-hang-36', 'Tác giả TRƯƠNG TIẾU HẰNG với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (37, 'DON MIGUEL RUIZ, JANET MILLS', 'don-miguel-ruiz-janet-mills-37', 'Tác giả DON MIGUEL RUIZ, JANET MILLS với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (38, 'MARK MANSON', 'mark-manson-38', 'Tác giả MARK MANSON với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (39, 'J.B. PIÉTRI', 'jb-pietri-39', 'Tác giả J.B. PIÉTRI với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (40, 'DOMINIC FRISBY', 'dominic-frisby-40', 'Tác giả DOMINIC FRISBY với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (41, 'DK, AUSTIN CURRENT', 'dk-austin-current-41', 'Tác giả DK, AUSTIN CURRENT với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (42, 'NGỌC HUYỀN', 'ngoc-huyen-42', 'Tác giả NGỌC HUYỀN với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (43, '.', '-43', 'Tác giả . với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (44, 'MICHIO KAKU', 'michio-kaku-44', 'Tác giả MICHIO KAKU với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (45, 'TRẦN HẬU YÊN THẾ (CHỦ BIÊN)', 'tran-hau-yen-the-chu-bien-45', 'Tác giả TRẦN HẬU YÊN THẾ (CHỦ BIÊN) với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (46, 'ERIC SCHMIDT, HENRY A. KISSINGER, CRAIG MUNDIE', 'eric-schmidt-henry-a-kissinger-craig-mundie-46', 'Tác giả ERIC SCHMIDT, HENRY A. KISSINGER, CRAIG MUNDIE với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (47, 'KEACH HAGEY', 'keach-hagey-47', 'Tác giả KEACH HAGEY với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (48, 'CARL SAGAN', 'carl-sagan-48', 'Tác giả CARL SAGAN với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (49, 'STUART FARRIMOND', 'stuart-farrimond-49', 'Tác giả STUART FARRIMOND với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (50, 'NHIỀU TÁC GIẢ', 'nhieu-tac-gia-50', 'Tác giả NHIỀU TÁC GIẢ với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (51, 'SIMON SINGH', 'simon-singh-51', 'Tác giả SIMON SINGH với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (52, 'KOYOHARU GOTOUGE', 'koyoharu-gotouge-52', 'Tác giả KOYOHARU GOTOUGE với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (53, 'EIICHIRO ODA', 'eiichiro-oda-53', 'Tác giả EIICHIRO ODA với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (54, 'AKIRA TORIYAMA', 'akira-toriyama-54', 'Tác giả AKIRA TORIYAMA với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (55, 'KHƯƠNG LỆ BÌNH', 'khuong-le-binh-55', 'Tác giả KHƯƠNG LỆ BÌNH với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (56, 'TOSHIYA HIGASHIMOTO', 'toshiya-higashimoto-56', 'Tác giả TOSHIYA HIGASHIMOTO với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (57, 'TOMOHITO ODA', 'tomohito-oda-57', 'Tác giả TOMOHITO ODA với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (58, 'TAKESHI OBATA, YUMI HOTTA', 'takeshi-obata-yumi-hotta-58', 'Tác giả TAKESHI OBATA, YUMI HOTTA với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (59, 'KHALED HOSSEINI', 'khaled-hosseini-59', 'Tác giả KHALED HOSSEINI với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (60, 'THOMAS SCHLESSER', 'thomas-schlesser-60', 'Tác giả THOMAS SCHLESSER với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (61, 'ANDRÉ ACIMAN', 'andre-aciman-61', 'Tác giả ANDRÉ ACIMAN với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (62, 'DELIA OWENS', 'delia-owens-62', 'Tác giả DELIA OWENS với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (63, 'ANDREA HIRATA', 'andrea-hirata-63', 'Tác giả ANDREA HIRATA với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (64, 'JOSÉ MAURO DE VASCONCELOS', 'jose-mauro-de-vasconcelos-64', 'Tác giả JOSÉ MAURO DE VASCONCELOS với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (65, 'NGUYỄN PHAN QUẾ MAI', 'nguyen-phan-que-mai-65', 'Tác giả NGUYỄN PHAN QUẾ MAI với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (66, 'AYN RAND', 'ayn-rand-66', 'Tác giả AYN RAND với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.'),
  (67, 'JEFFREY ARCHER', 'jeffrey-archer-67', 'Tác giả JEFFREY ARCHER với nhiều đầu sách giá trị được xuất bản và phân phối rộng rãi tại thị trường Việt Nam.');

-- 6. CHÈN DỮ LIỆU NHÀ XUẤT BẢN (PUBLISHERS)
INSERT INTO `publishers` (`id`, `name`) VALUES
  (1, 'NXB Trẻ'),
  (2, 'NXB Kim Đồng'),
  (3, 'NXB Thế Giới'),
  (4, 'NXB Phụ Nữ Việt Nam'),
  (5, 'NXB Tổng Hợp TP.HCM'),
  (6, 'NXB Hội Nhà Văn'),
  (7, 'NXB Lao Động'),
  (8, 'NXB Dân Trí'),
  (9, 'NXB Thông Tin & Truyền Thông');

-- 7. CHÈN DỮ LIỆU SÁCH THỰC TẾ ĐƯỢC CÀO (BOOKS)
INSERT INTO `books` (`id`, `category_id`, `author_id`, `publisher_id`, `title`, `slug`, `original_price`, `price`, `discount_rate`, `stock_quantity`, `sold_quantity`, `rating_average`, `review_count`, `cover_image`, `description`, `is_flash_sale`, `is_bestseller`, `is_new_release`, `is_featured`) VALUES
  (1, 1, 1, 2, 'Tâm Lý Học Về Tiền', 'tam-ly-hoc-ve-tien-273819808', 239000.00, 150600.00, 37, 168, 29225, 4.80, 3803, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/83/23/b7/14a42ae4f66c9b8b298aaef4b9671442.jpg', 'Tác phẩm \"Tâm Lý Học Về Tiền\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 1, 1),
  (2, 1, 2, 9, 'Storytelling With Data - Kể Chuyện Thông Qua Dữ Liệu (Cuốn Cẩm Nang Hướng Dẫn Trực Quan Hóa Dữ Liệu)', 'storytelling-with-data---ke-chuyen-thong-qua-du-lieu-cuon-cam-nang-huong-dan-truc-quan-hoa-du-lieu-76013378', 319000.00, 219300.00, 31, 156, 12932, 5.00, 1942, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/b6/0d/3b/305afbf42b8effda0a194b6f690cc2f1.jpg', 'Tác phẩm \"Storytelling With Data - Kể Chuyện Thông Qua Dữ Liệu (Cuốn Cẩm Nang Hướng Dẫn Trực Quan Hóa Dữ Liệu)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (3, 1, 3, 7, 'Lên Đỉnh Núi Mở Tiệm Bánh Mì - Triết lí Wazawaza: Những con người hạnh phúc, 2 loại bánh mì, và doanh thu thường niên 300 triệu Yên', 'len-dinh-nui-mo-tiem-banh-mi---triet-li-wazawaza-nhung-con-nguoi-hanh-phuc-2-loai-banh-mi-va-doanh-thu-thuong-nien-300-trieu-yen-276948798', 150000.00, 108000.00, 28, 116, 2893, 4.80, 114, 'https://salt.tikicdn.com/cache/280x280/ts/product/b3/4b/aa/12fdbe3f4485afcf50f50fbb6e5dcf8f.png', 'Tác phẩm \"Lên Đỉnh Núi Mở Tiệm Bánh Mì - Triết lí Wazawaza: Những con người hạnh phúc, 2 loại bánh mì, và doanh thu thường niên 300 triệu Yên\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (4, 1, 4, 3, 'Dạy Con Làm Giàu (Tập 1) - Để Không Có Tiền Vẫn Tạo Ra Tiền - Cha Giàu Cha Nghèo (Tái Bản)', 'day-con-lam-giau-tap-1---de-khong-co-tien-van-tao-ra-tien---cha-giau-cha-ngheo-tai-ban-7833728', 80000.00, 57000.00, 29, 118, 38666, 4.80, 3595, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/17/02/d1/52dde080f00d414a2d441c544c76d9c9.jpg', 'Tác phẩm \"Dạy Con Làm Giàu (Tập 1) - Để Không Có Tiền Vẫn Tạo Ra Tiền - Cha Giàu Cha Nghèo (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (5, 1, 1, 3, 'Giải Mã Tâm Lý Hành Vi Về Tiền', 'giai-ma-tam-ly-hanh-vi-ve-tien-278724728', 239000.00, 155400.00, 35, 107, 955, 4.70, 37, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/27/a5/f0/75fc83b8a9186eaac2ebad9e10c55602.png', 'Tác phẩm \"Giải Mã Tâm Lý Hành Vi Về Tiền\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 0),
  (6, 1, 5, 8, 'Tư Bản Thế Kỷ 21', 'tu-ban-the-ky-21-82996522', 300000.00, 231000.00, 23, 33, 1431, 4.80, 260, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/f8/fc/57/6f0c6509ec2509f444e2ee2a1adab09b.jpg', 'Tác phẩm \"Tư Bản Thế Kỷ 21\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (7, 1, 6, 4, 'Thánh Kinh Marketing', 'thanh-kinh-marketing-275034810', 268000.00, 187600.00, 30, 50, 93, 5.00, 7, 'https://salt.tikicdn.com/cache/280x280/ts/product/5e/36/54/b8a77722317d90d492dbe95b3aa9a6d1.jpg', 'Tác phẩm \"Thánh Kinh Marketing\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 0, 0, 1),
  (8, 1, 7, 2, 'MBA CƠ BẢN - Khóa Học Quản Trị Kinh Doanh Cấp Tốc Cho Người Bận Rộn - Tom Gorman (bìa mềm)', 'mba-co-ban---khoa-hoc-quan-tri-kinh-doanh-cap-toc-cho-nguoi-ban-ron---tom-gorman-bia-mem-275212810', 269000.00, 176000.00, 35, 53, 343, 5.00, 21, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/5a/b0/d9/01484366031c73afd448af4140f4bffb.png', 'Tác phẩm \"MBA CƠ BẢN - Khóa Học Quản Trị Kinh Doanh Cấp Tốc Cho Người Bận Rộn - Tom Gorman (bìa mềm)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 1),
  (9, 1, 8, 3, 'Người Giàu Có Nhất Thành Babylon (Tái Bản 2020)', 'nguoi-giau-co-nhat-thanh-babylon-tai-ban-2020-57325187', 98000.00, 75460.00, 23, 145, 18345, 5.00, 2573, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/23/f8/75/5e90d6e0eabaebd068c815cf1c1f7396.jpg', 'Tác phẩm \"Người Giàu Có Nhất Thành Babylon (Tái Bản 2020)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (10, 1, 9, 8, 'Tố Thư', 'to-thu-275396866', 400000.00, 303050.00, 24, 83, 393, 5.00, 24, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/5e/35/7e/6a4aadeaa37d6cefff1a68b062d091f9.jpg', 'Tác phẩm \"Tố Thư\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 1),
  (11, 1, 10, 5, 'Tư duy dã tràng - Tim trí giao tranh', 'tu-duy-da-trang---tim-tri-giao-tranh-277809376', 160000.00, 135000.00, 16, 95, 901, 5.00, 47, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/c5/ef/6e/bceed9b18a1a31a0ea03edc2b35fcb78.jpg', 'Tác phẩm \"Tư duy dã tràng - Tim trí giao tranh\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (12, 1, 11, 4, 'Tư Duy Đầu Tư - Tiền Đẻ Ra Tiền', 'tu-duy-dau-tu---tien-de-ra-tien-278035545', 239000.00, 154600.00, 35, 35, 442, 4.70, 18, 'https://salt.tikicdn.com/cache/280x280/ts/product/0c/a3/64/19b9380dbf6e4f18fd533216f5bb53f3.jpg', 'Tác phẩm \"Tư Duy Đầu Tư - Tiền Đẻ Ra Tiền\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 0),
  (13, 1, 12, 1, 'Sống cuộc đời giàu có nhất của bạn (Robin Sharma)', 'song-cuoc-doi-giau-co-nhat-cua-ban-robin-sharma-277938216', 200000.00, 164000.00, 18, 155, 967, 5.00, 27, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/bb/d5/13/948c58240c700ad04ac05aec8bff7b67.jpg', 'Tác phẩm \"Sống cuộc đời giàu có nhất của bạn (Robin Sharma)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (14, 1, 13, 1, 'Khởi Nghiệp Tinh Gọn (The Lean Startup) (Tái Bản)', 'khoi-nghiep-tinh-gon-the-lean-startup-tai-ban-90056907', 165000.00, 118500.00, 28, 77, 5349, 5.00, 605, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/c3/27/fe/ef2a87d3a92fe7c06c9b296d44e8f904.png', 'Tác phẩm \"Khởi Nghiệp Tinh Gọn (The Lean Startup) (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kinh Doanh & Khởi Nghiệp, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (15, 2, 14, 7, 'Thiên Quan Tứ Phúc', 'thien-quan-tu-phuc-277962612', 169000.00, 109900.00, 35, 92, 594, 4.80, 102, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/13/3a/7f/0a56c1775cff9ccbe7093179ab58841b.jpg', 'Tác phẩm \"Thiên Quan Tứ Phúc\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (16, 2, 15, 8, 'Cô Bé Hàng Xóm Và Bốn Viên Kẹo (Nguyễn Nhật Ánh) - 2 phiên bản & quà tặng kèm', 'co-be-hang-xom-va-bon-vien-keo-nguyen-nhat-anh---2-phien-ban-qua-tang-kem-278856619', 115000.00, 86000.00, 25, 109, 948, 5.00, 75, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/8d/dd/76/399dd35734df5ea5998df57e6fb3553b.png', 'Tác phẩm \"Cô Bé Hàng Xóm Và Bốn Viên Kẹo (Nguyễn Nhật Ánh) - 2 phiên bản & quà tặng kèm\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 1, 1),
  (17, 2, 16, 8, 'Người Đàn Ông Mang Tên Ove (Tái Bản)', 'nguoi-dan-ong-mang-ten-ove-tai-ban-202879294', 160000.00, 128000.00, 20, 99, 7161, 5.00, 578, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/06/6e/ae/9bcc2a16b8726403b2870ef2e3eeee30.jpg', 'Tác phẩm \"Người Đàn Ông Mang Tên Ove (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (18, 2, 16, 4, 'Beartown - Thị trấn nhỏ, giấc mơ lớn', 'beartown---thi-tran-nho-giac-mo-lon-249876840', 210000.00, 167000.00, 20, 37, 2361, 5.00, 213, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/a3/ef/a1/048355239396f0f7f123e7993a0e0066.jpg', 'Tác phẩm \"Beartown - Thị trấn nhỏ, giấc mơ lớn\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (19, 2, 17, 6, 'Husky Và Sư Tôn Mèo Trắng Của Hắn', 'husky-va-su-ton-meo-trang-cua-han-277228103', 169000.00, 109000.00, 36, 152, 385, 4.80, 37, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/5c/31/95/cf43e4b9e24607adcd978265af93a160.jpg', 'Tác phẩm \"Husky Và Sư Tôn Mèo Trắng Của Hắn\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 0, 0, 1),
  (20, 2, 16, 7, 'Những Kẻ Âu Lo', 'nhung-ke-au-lo-165030729', 180000.00, 149000.00, 17, 64, 2488, 5.00, 215, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/8a/af/c9/8973d97deb158e597d1631166f843ab4.jpg', 'Tác phẩm \"Những Kẻ Âu Lo\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (21, 2, 18, 7, 'Nếu Như Không Thể Nói Nếu Như & Có Ai Giữ Giùm Những Lãng Quên & Thức Dậy Anh Vẫn Là Mơ - Tái Bản 2025', 'neu-nhu-khong-the-noi-neu-nhu-co-ai-giu-gium-nhung-lang-quen-thuc-day-anh-van-la-mo---tai-ban-2025-278879928', 105000.00, 75600.00, 28, 107, 330, 5.00, 12, 'https://salt.tikicdn.com/cache/280x280/ts/product/0e/48/42/7461470e8250a6a256af74cec0f876d7.jpg', 'Tác phẩm \"Nếu Như Không Thể Nói Nếu Như & Có Ai Giữ Giùm Những Lãng Quên & Thức Dậy Anh Vẫn Là Mơ - Tái Bản 2025\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (22, 2, 19, 3, 'Boxset Harry Potter - Tiếng Việt (Trọn Bộ 7 Tập)', 'boxset-harry-potter---tieng-viet-tron-bo-7-tap-1080002', 1750000.00, 1473000.00, 16, 177, 10892, 4.70, 1608, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/a2/47/fa/02e6e8df58b3a0daa8665fe195da3caa.jpg', 'Tác phẩm \"Boxset Harry Potter - Tiếng Việt (Trọn Bộ 7 Tập)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 0),
  (23, 2, 20, 8, 'Kính Vạn Hoa Chết Chóc', 'kinh-van-hoa-chet-choc-272155345', 199000.00, 133000.00, 33, 68, 1161, 5.00, 188, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/cf/9f/0d/b1c040651dcc1dbc9ba1a5c4ce159699.jpg', 'Tác phẩm \"Kính Vạn Hoa Chết Chóc\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (24, 2, 21, 7, 'Trăm năm cô đơn', 'tram-nam-co-don-273691914', 235000.00, 176250.00, 25, 44, 596, 4.80, 45, 'https://salt.tikicdn.com/cache/280x280/ts/product/e6/95/e7/276c30977c682d31dbd32a554b3f2858.jpg', 'Tác phẩm \"Trăm năm cô đơn\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (25, 2, 22, 8, 'Án Mạng Trên Chuyến Tàu Tốc Hành Phương Đông', 'an-mang-tren-chuyen-tau-toc-hanh-phuong-dong-192909292', 120000.00, 98000.00, 18, 85, 1015, 5.00, 151, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/9b/cf/e9/4b8df2c8ff2a835a132874b066fb254e.jpg', 'Tác phẩm \"Án Mạng Trên Chuyến Tàu Tốc Hành Phương Đông\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (26, 2, 23, 7, 'Địa Cầu Online', 'dia-cau-online-273746688', 229000.00, 153500.00, 33, 142, 179, 4.80, 25, 'https://salt.tikicdn.com/cache/280x280/ts/product/ea/59/a5/7a47a1f6c859d2708dfb4d8a6eed396b.jpg', 'Tác phẩm \"Địa Cầu Online\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 1, 1),
  (27, 2, 24, 2, 'Trường Ca Achilles (Quà Tặng Kèm: 01 Bookmark + 01 Phụ Lục)', 'truong-ca-achilles-qua-tang-kem-01-bookmark-01-phu-luc-56609155', 156000.00, 124800.00, 20, 64, 4361, 5.00, 822, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/f3/83/73/b7fcc3787a6a987c8c3ec2df3c68b070.jpg', 'Tác phẩm \"Trường Ca Achilles (Quà Tặng Kèm: 01 Bookmark + 01 Phụ Lục)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (28, 2, 25, 2, 'Không Gia Đình (Tái Bản)', 'khong-gia-dinh-tai-ban-276019606', 175000.00, 120000.00, 31, 145, 616, 4.80, 229, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/1b/79/a2/96348da390aaa6f67b02213108f37a6e.jpg', 'Tác phẩm \"Không Gia Đình (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Văn Học & Tiểu Thuyết, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (29, 3, 26, 2, 'Con Đường Chẳng Mấy Ai Đi', 'con-duong-chang-may-ai-di-274363543', 185000.00, 115000.00, 38, 43, 6749, 5.00, 333, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/d4/f6/43/8469d61f7c9a88c07936f8aff14ace7c.jpg', 'Tác phẩm \"Con Đường Chẳng Mấy Ai Đi\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (30, 3, 27, 9, '7 Thói Quen Hiệu Quả (The 7 Habits Of Highly Effective People) - Stephen R. Covey - PACE Books', '7-thoi-quen-hieu-qua-the-7-habits-of-highly-effective-people---stephen-r-covey---pace-books-91947689', 250000.00, 169200.00, 32, 86, 10030, 5.00, 1003, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/06/6b/5d/f61341e6bf1d194850402fce1f92edc1.jpg', 'Tác phẩm \"7 Thói Quen Hiệu Quả (The 7 Habits Of Highly Effective People) - Stephen R. Covey - PACE Books\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (31, 3, 28, 9, 'Huấn Luyện Cảm Xúc Để Con Trẻ Phát Triển Toàn Diện', 'huan-luyen-cam-xuc-de-con-tre-phat-trien-toan-dien-115078652', 198000.00, 142560.00, 28, 57, 1200, 5.00, 91, 'https://salt.tikicdn.com/cache/280x280/ts/product/01/6f/d2/e5a158a6029a142a29932acf9b4422ae.jpg', 'Tác phẩm \"Huấn Luyện Cảm Xúc Để Con Trẻ Phát Triển Toàn Diện\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 1, 1),
  (32, 3, 29, 9, 'Flow - Dòng Chảy', 'flow---dong-chay-140416370', 228000.00, 175560.00, 23, 81, 9481, 5.00, 808, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/tmp/b8/97/4f/b3858b9d285701420eaebb6dba56beaf.jpg', 'Tác phẩm \"Flow - Dòng Chảy\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (33, 3, 30, 5, 'Thay Đổi Tí Hon - Hiệu Quả Bất Ngờ Atomic Habits (Tái Bản Lần 4)', 'thay-doi-ti-hon---hieu-qua-bat-ngo-atomic-habits-tai-ban-lan-4-170708233', 189000.00, 147000.00, 22, 125, 12572, 4.80, 908, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/10/01/7a/d7d57affcfba13e7f75d74d1e858e41e.jpg', 'Tác phẩm \"Thay Đổi Tí Hon - Hiệu Quả Bất Ngờ Atomic Habits (Tái Bản Lần 4)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (34, 3, 31, 7, 'Khi Mọi Điều Không Như Ý', 'khi-moi-dieu-khong-nhu-y-276960030', 135000.00, 101250.00, 25, 112, 3164, 5.00, 133, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/50/d0/a6/2e0f1895ed0fa144e15ad7b58a84bd71.jpg', 'Tác phẩm \"Khi Mọi Điều Không Như Ý\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (35, 3, 32, 6, 'Cách Sống', 'cach-song-276471716', 99000.00, 67400.00, 32, 84, 986, 4.80, 332, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/3b/7a/cc/1745bab1251fb2125c3260f70e6894ab.jpg', 'Tác phẩm \"Cách Sống\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (36, 3, 26, 8, 'Tính Bản Ác (M. Scott Peck) - Tuệ Tri', 'tinh-ban-ac-m-scott-peck---tue-tri-278838097', 185000.00, 133000.00, 28, 119, 619, 4.70, 41, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/52/f5/ce/96f411869b083789ff63c10b7e4c657e.jpg', 'Tác phẩm \"Tính Bản Ác (M. Scott Peck) - Tuệ Tri\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 0),
  (37, 3, 33, 1, '30 Tuổi - Mọi Thứ Chỉ Mới Bắt Đầu', '30-tuoi---moi-thu-chi-moi-bat-dau-220665663', 135000.00, 94000.00, 30, 56, 2794, 4.80, 170, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/c4/bd/a0/a639706fdb25d85be7134fb21480fb82.jpg', 'Tác phẩm \"30 Tuổi - Mọi Thứ Chỉ Mới Bắt Đầu\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (38, 3, 34, 6, 'Viết Cũng Là Học - Writing to learn', 'viet-cung-la-hoc---writing-to-learn-279414086', 169000.00, 135200.00, 20, 135, 153, 4.50, 6, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/52/35/ee/0e1b565e8db73fd32f2739b0fd05902f.png', 'Tác phẩm \"Viết Cũng Là Học - Writing to learn\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 0),
  (39, 3, 35, 3, '48 Nguyên Tắc Chủ Chốt Của Quyền Lực (Tái Bản 2020)', '48-nguyen-tac-chu-chot-cua-quyen-luc-tai-ban-2020-50322710', 200000.00, 167000.00, 17, 90, 9517, 5.00, 986, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/c5/2d/9b/246d06f4ceee964a87ac4bcc2c6b3138.jpg', 'Tác phẩm \"48 Nguyên Tắc Chủ Chốt Của Quyền Lực (Tái Bản 2020)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (40, 3, 36, 6, 'Nói Chuyện Là Bản Năng, Giữ Miệng Là Tu Dưỡng, Im Lặng Là Trí Tuệ', 'noi-chuyen-la-ban-nang-giu-mieng-la-tu-duong-im-lang-la-tri-tue-277728224', 189000.00, 119100.00, 37, 133, 8092, 4.80, 470, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/00/9a/66/34d3abd4b5f39c62d1bf49f1f4c030bd.jpg', 'Tác phẩm \"Nói Chuyện Là Bản Năng, Giữ Miệng Là Tu Dưỡng, Im Lặng Là Trí Tuệ\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (41, 3, 37, 4, 'Bốn Thỏa Ước', 'bon-thoa-uoc-195291930', 130000.00, 100100.00, 23, 159, 5115, 5.00, 291, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/97/75/42/3be221cdd7210e10180502e55238a751.jpg', 'Tác phẩm \"Bốn Thỏa Ước\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (42, 3, 38, 7, 'Nghệ Thuật Tinh Tế Của Việc Đếch Quan Tâm (Tái Bản)', 'nghe-thuat-tinh-te-cua-viec-dech-quan-tam-tai-ban-139303869', 128000.00, 96000.00, 25, 166, 6276, 5.00, 600, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/33/e6/a4/349a506f15a34548c5aa5101816ff010.jpg', 'Tác phẩm \"Nghệ Thuật Tinh Tế Của Việc Đếch Quan Tâm (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Kỹ Năng & Phát Triển Bản Thân, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (43, 4, 39, 6, 'Thuyền buồm Đông Dương', 'thuyen-buom-dong-duong-279106124', 150000.00, 90000.00, 40, 83, 36, 5.00, 38, 'https://salt.tikicdn.com/cache/280x280/ts/product/ae/45/69/92e54cd28b5e5f294bc99145f8895cc6.jpg', 'Tác phẩm \"Thuyền buồm Đông Dương\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 0, 0, 1),
  (44, 4, 40, 8, 'Lịch Sử Bí Mật Của Vàng', 'lich-su-bi-mat-cua-vang-279402055', 229000.00, 151200.00, 34, 122, 61, 5.00, 7, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/cc/de/37/a42846a77206157b273d3665000aaf1a.jpg', 'Tác phẩm \"Lịch Sử Bí Mật Của Vàng\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 1),
  (45, 4, 41, 5, 'Khoa Học Về Tập Kháng Lực', 'khoa-hoc-ve-tap-khang-luc-272123977', 435000.00, 269500.00, 38, 98, 677, 5.00, 60, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/7f/cf/b2/e80b966ba385a79210a13fc21a1ab157.jpg', 'Tác phẩm \"Khoa Học Về Tập Kháng Lực\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (46, 4, 42, 3, 'Kỹ thuật cắt may cơ bản - Tập 1: Dành cho người mới học', 'ky-thuat-cat-may-co-ban---tap-1-danh-cho-nguoi-moi-hoc-276755249', 118000.00, 85000.00, 28, 114, 57, 5.00, 4, 'https://salt.tikicdn.com/cache/280x280/ts/product/cd/dc/ca/95d4c4ba40342ffd1469ca03478a8b8d.jpg', 'Tác phẩm \"Kỹ thuật cắt may cơ bản - Tập 1: Dành cho người mới học\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 0, 1, 1),
  (47, 4, 43, 9, 'Sinh Học Phân Tử Của Tế Bào - Sự Sinh Trưởng Và Phát Triển Của Tế Bào (Tập 5)', 'sinh-hoc-phan-tu-cua-te-bao---su-sinh-truong-va-phat-trien-cua-te-bao-tap-5-10374191', 320000.00, 257925.00, 19, 95, 930, 4.80, 87, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/6c/00/17/7463c818260cc8cee12201d3a6583287.jpg', 'Tác phẩm \"Sinh Học Phân Tử Của Tế Bào - Sự Sinh Trưởng Và Phát Triển Của Tế Bào (Tập 5)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (48, 4, 44, 6, 'Uy thế lượng tử. Cuộc cách mạng máy tính lượng tử sẽ làm thay đổi tất cả như thế nào', 'uy-the-luong-tu-cuoc-cach-mang-may-tinh-luong-tu-se-lam-thay-doi-tat-ca-nhu-the-nao-277938212', 215000.00, 171000.00, 20, 49, 175, 4.60, 7, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/0b/17/80/cc3b7ae14597f0fe2718e86257558b96.jpg', 'Tác phẩm \"Uy thế lượng tử. Cuộc cách mạng máy tính lượng tử sẽ làm thay đổi tất cả như thế nào\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 0),
  (49, 4, 45, 8, 'Nghê Việt Tinh Tuyển', 'nghe-viet-tinh-tuyen-279346597', 85000.00, 68000.00, 20, 142, 12, 5.00, 1, 'https://salt.tikicdn.com/cache/280x280/ts/product/f3/16/38/cd537f661dff50866f8ba28dfb585dcb.jpg', 'Tác phẩm \"Nghê Việt Tinh Tuyển\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (50, 4, 46, 5, 'Genesis - Khởi Nguyên: Trí Tuệ Nhân Tạo, Niềm Hi Vọng Và Tinh Thần Nhân Loại', 'genesis---khoi-nguyen-tri-tue-nhan-tao-niem-hi-vong-va-tinh-than-nhan-loai-277992346', 159000.00, 118000.00, 26, 144, 107, 5.00, 5, 'https://salt.tikicdn.com/cache/280x280/ts/product/c4/1e/3d/31ac601c4e99a2aee0ae58ee340663c7.png', 'Tác phẩm \"Genesis - Khởi Nguyên: Trí Tuệ Nhân Tạo, Niềm Hi Vọng Và Tinh Thần Nhân Loại\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 1),
  (51, 4, 47, 1, 'Kẻ Lạc Quan', 'ke-lac-quan-279322749', 280000.00, 210000.00, 25, 130, 13, 5.00, 91, 'https://salt.tikicdn.com/cache/280x280/ts/product/c9/9f/6e/d25937240ffff49362deaa68fe4b367a.jpg', 'Tác phẩm \"Kẻ Lạc Quan\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 1, 1),
  (52, 4, 48, 8, 'Vũ Trụ - Ấn Bản Đặc Biệt 20 Năm Thành Lập Nhã Nam - Bìa Cứng', 'vu-tru---an-ban-dac-biet-20-nam-thanh-lap-nha-nam---bia-cung-278749393', 399000.00, 290605.00, 27, 152, 29, 5.00, 1, 'https://salt.tikicdn.com/cache/280x280/ts/product/dc/0d/79/d0bc8b82782c5ea1080e6a91bc12417e.jpg', 'Tác phẩm \"Vũ Trụ - Ấn Bản Đặc Biệt 20 Năm Thành Lập Nhã Nam - Bìa Cứng\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 0, 0, 1),
  (53, 4, 49, 7, 'Khoa học về lối sống', 'khoa-hoc-ve-loi-song-273822792', 320000.00, 246400.00, 23, 126, 318, 5.00, 24, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/92/9d/ce/0923516a94bc7afa241d2062fcfdea97.jpg', 'Tác phẩm \"Khoa học về lối sống\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (54, 4, 50, 8, 'Chuyên Ngành Kỹ Thuật Ô Tô Và Xe Máy Hiện Đại - Tủ Sách Nhất Nghệ Tinh (Tái Bản 2020)', 'chuyen-nganh-ky-thuat-o-to-va-xe-may-hien-dai---tu-sach-nhat-nghe-tinh-tai-ban-2020-54747232', 950000.00, 845000.00, 11, 164, 324, 5.00, 89, 'https://salt.tikicdn.com/cache/280x280/ts/product/fa/47/c4/d03d24e48804bd2772dd26a4a4ca60fd.jpg', 'Tác phẩm \"Chuyên Ngành Kỹ Thuật Ô Tô Và Xe Máy Hiện Đại - Tủ Sách Nhất Nghệ Tinh (Tái Bản 2020)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 1),
  (55, 4, 43, 5, 'Sinh Học Phân Tử Của Tế Bào (Tập 3): Cấu Trúc Và Chức Năng Của Tế Bào', 'sinh-hoc-phan-tu-cua-te-bao-tap-3-cau-truc-va-chuc-nang-cua-te-bao-435811', 340000.00, 237000.00, 30, 52, 290, 5.00, 25, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/6f/af/34/9a3a559640aee68c6c539999d3dedf97.jpg', 'Tác phẩm \"Sinh Học Phân Tử Của Tế Bào (Tập 3): Cấu Trúc Và Chức Năng Của Tế Bào\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 0, 0, 1),
  (56, 4, 51, 9, 'Khoa Học Khám Phá - Mật Mã - Từ Cổ Điển Đến Lượng Tử (Tái Bản)', 'khoa-hoc-kham-pha---mat-ma---tu-co-dien-den-luong-tu-tai-ban-23036858', 275000.00, 204000.00, 26, 169, 942, 5.00, 111, 'https://salt.tikicdn.com/cache/280x280/ts/product/62/e6/40/9e6ca1624f11abdd423ace5743ea4738.jpg', 'Tác phẩm \"Khoa Học Khám Phá - Mật Mã - Từ Cổ Điển Đến Lượng Tử (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Công Nghệ & Lập Trình, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (57, 5, 52, 5, 'Thanh Gươm Diệt Quỷ', 'thanh-guom-diet-quy-278496130', 30000.00, 28500.00, 5, 80, 270, 5.00, 532, 'https://salt.tikicdn.com/cache/280x280/ts/product/a5/1e/33/4b385667c8973e3dad119bb3daaf7767.jpg', 'Tác phẩm \"Thanh Gươm Diệt Quỷ\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (58, 5, 50, 9, 'Bộ Sách Quiz! Khoa Học Kì Thú [Chọn Tập Lẻ', 'bo-sach-quiz-khoa-hoc-ki-thu-chon-tap-le-278777861', 75000.00, 55200.00, 26, 157, 1343, 5.00, 38, 'https://salt.tikicdn.com/cache/280x280/ts/product/de/61/da/9aa36061928346a47f737a7d4c385c74.jpg', 'Tác phẩm \"Bộ Sách Quiz! Khoa Học Kì Thú [Chọn Tập Lẻ\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (59, 5, 14, 7, 'Thiên Quan Tứ Phúc', 'thien-quan-tu-phuc-277962612', 169000.00, 109900.00, 35, 115, 594, 4.80, 102, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/13/3a/7f/0a56c1775cff9ccbe7093179ab58841b.jpg', 'Tác phẩm \"Thiên Quan Tứ Phúc\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (60, 5, 53, 1, 'Bộ Truyện One Piece [Chọn Tập Lẻ', 'bo-truyen-one-piece-chon-tap-le-278790552', 25000.00, 22800.00, 9, 93, 685, 5.00, 288, 'https://salt.tikicdn.com/cache/280x280/ts/product/45/bb/b9/76349f438a48121700cfab25a56588e4.jpg', 'Tác phẩm \"Bộ Truyện One Piece [Chọn Tập Lẻ\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (61, 5, 15, 8, 'Cô Bé Hàng Xóm Và Bốn Viên Kẹo (Nguyễn Nhật Ánh) - 2 phiên bản & quà tặng kèm', 'co-be-hang-xom-va-bon-vien-keo-nguyen-nhat-anh---2-phien-ban-qua-tang-kem-278856619', 115000.00, 86000.00, 25, 105, 948, 5.00, 75, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/8d/dd/76/399dd35734df5ea5998df57e6fb3553b.png', 'Tác phẩm \"Cô Bé Hàng Xóm Và Bốn Viên Kẹo (Nguyễn Nhật Ánh) - 2 phiên bản & quà tặng kèm\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 1, 1),
  (62, 5, 54, 2, 'Dragon Ball - 7 Viên Ngọc Rồng [Chọn Tập Lẻ', 'dragon-ball---7-vien-ngoc-rong-chon-tap-le-278785576', 30000.00, 28500.00, 5, 58, 413, 4.60, 5, 'https://salt.tikicdn.com/cache/280x280/ts/product/a8/b8/57/f1b4c6dc02b9f65594f5c9b790e015cf.jpg', 'Tác phẩm \"Dragon Ball - 7 Viên Ngọc Rồng [Chọn Tập Lẻ\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 0, 0, 0),
  (63, 5, 16, 8, 'Người Đàn Ông Mang Tên Ove (Tái Bản)', 'nguoi-dan-ong-mang-ten-ove-tai-ban-202879294', 160000.00, 128000.00, 20, 172, 7161, 5.00, 578, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/06/6e/ae/9bcc2a16b8726403b2870ef2e3eeee30.jpg', 'Tác phẩm \"Người Đàn Ông Mang Tên Ove (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (64, 5, 55, 1, 'Combo Giáo Trình Chuẩn HSK 1 - Sách Bài Học và Bài tập (Bộ 2 cuốn)', 'combo-giao-trinh-chuan-hsk-1---sach-bai-hoc-va-bai-tap-bo-2-cuon-276933744', 356000.00, 284700.00, 20, 71, 997, 4.70, 18, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/26/ee/7c/bd0123f3c723217c7be3dcf292c43d17.png', 'Tác phẩm \"Combo Giáo Trình Chuẩn HSK 1 - Sách Bài Học và Bài tập (Bộ 2 cuốn)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 0),
  (65, 5, 56, 8, 'Ship of Theseus - NXB Trẻ', 'ship-of-theseus---nxb-tre-279218500', 50000.00, 45000.00, 10, 80, 398, 5.00, 25, 'https://salt.tikicdn.com/cache/280x280/ts/product/c2/ab/a4/2042f682afa3a2e2c10ab635be3b6f45.jpg', 'Tác phẩm \"Ship of Theseus - NXB Trẻ\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (66, 5, 57, 4, 'Komi - Nữ Thần Sợ Giao Tiếp ( Chọn Tập Lẻ)', 'komi---nu-than-so-giao-tiep-chon-tap-le-278463126', 30000.00, 27000.00, 10, 50, 972, 4.80, 361, 'https://salt.tikicdn.com/cache/280x280/ts/product/03/5e/a1/a4a80c93459dc17315f42240c9ae8777.jpg', 'Tác phẩm \"Komi - Nữ Thần Sợ Giao Tiếp ( Chọn Tập Lẻ)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (67, 5, 16, 4, 'Beartown - Thị trấn nhỏ, giấc mơ lớn', 'beartown---thi-tran-nho-giac-mo-lon-249876840', 210000.00, 167000.00, 20, 139, 2361, 5.00, 213, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/a3/ef/a1/048355239396f0f7f123e7993a0e0066.jpg', 'Tác phẩm \"Beartown - Thị trấn nhỏ, giấc mơ lớn\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (68, 5, 26, 2, 'Con Đường Chẳng Mấy Ai Đi', 'con-duong-chang-may-ai-di-274363543', 185000.00, 115000.00, 38, 76, 6749, 5.00, 333, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/d4/f6/43/8469d61f7c9a88c07936f8aff14ace7c.jpg', 'Tác phẩm \"Con Đường Chẳng Mấy Ai Đi\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (69, 5, 58, 3, 'Hikaru - Kì Thủ Cờ Vây - Ultimate Edition (Chọn Tập)', 'hikaru---ki-thu-co-vay---ultimate-edition-chon-tap-279157961', 80000.00, 72000.00, 10, 63, 680, 5.00, 43, 'https://salt.tikicdn.com/cache/280x280/ts/product/aa/ea/83/c164090712340fcf69c1d7a694a8c527.jpg', 'Tác phẩm \"Hikaru - Kì Thủ Cờ Vây - Ultimate Edition (Chọn Tập)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (70, 5, 17, 6, 'Husky Và Sư Tôn Mèo Trắng Của Hắn', 'husky-va-su-ton-meo-trang-cua-han-277228103', 169000.00, 109000.00, 36, 55, 385, 4.80, 37, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/5c/31/95/cf43e4b9e24607adcd978265af93a160.jpg', 'Tác phẩm \"Husky Và Sư Tôn Mèo Trắng Của Hắn\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Thiếu Nhi & Nuôi Dạy Con, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 0, 0, 1),
  (71, 6, 15, 8, 'Cô Bé Hàng Xóm Và Bốn Viên Kẹo (Nguyễn Nhật Ánh) - 2 phiên bản & quà tặng kèm', 'co-be-hang-xom-va-bon-vien-keo-nguyen-nhat-anh---2-phien-ban-qua-tang-kem-278856619', 115000.00, 86000.00, 25, 112, 948, 5.00, 75, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/8d/dd/76/399dd35734df5ea5998df57e6fb3553b.png', 'Tác phẩm \"Cô Bé Hàng Xóm Và Bốn Viên Kẹo (Nguyễn Nhật Ánh) - 2 phiên bản & quà tặng kèm\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (72, 6, 21, 7, 'Trăm năm cô đơn', 'tram-nam-co-don-273691914', 235000.00, 176250.00, 25, 160, 596, 4.80, 45, 'https://salt.tikicdn.com/cache/280x280/ts/product/e6/95/e7/276c30977c682d31dbd32a554b3f2858.jpg', 'Tác phẩm \"Trăm năm cô đơn\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (73, 6, 24, 2, 'Trường Ca Achilles (Quà Tặng Kèm: 01 Bookmark + 01 Phụ Lục)', 'truong-ca-achilles-qua-tang-kem-01-bookmark-01-phu-luc-56609155', 156000.00, 124800.00, 20, 173, 4361, 5.00, 822, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/f3/83/73/b7fcc3787a6a987c8c3ec2df3c68b070.jpg', 'Tác phẩm \"Trường Ca Achilles (Quà Tặng Kèm: 01 Bookmark + 01 Phụ Lục)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (74, 6, 59, 1, 'Người Đua Diều (Tái Bản)', 'nguoi-dua-dieu-tai-ban-4780917', 155000.00, 116250.00, 25, 177, 23434, 4.80, 2750, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/05/e1/5d/3e64a6f743bc5e0dcad906c58357a158.jpg', 'Tác phẩm \"Người Đua Diều (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (75, 6, 60, 6, 'Đôi mắt của Mona', 'doi-mat-cua-mona-277599506', 338000.00, 260260.00, 23, 52, 546, 4.70, 33, 'https://salt.tikicdn.com/cache/280x280/ts/product/7b/84/1b/65f06182a27e9bf21cf46b8f131deb1a.jpg', 'Tác phẩm \"Đôi mắt của Mona\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 0),
  (76, 6, 61, 3, 'Gọi Em Bằng Tên Anh - Call Me By Your Name', 'goi-em-bang-ten-anh---call-me-by-your-name-997535', 115000.00, 92000.00, 20, 127, 9286, 4.80, 848, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/18/36/2b/26bd13b185ab2cd817fcad7ded220681.jpg', 'Tác phẩm \"Gọi Em Bằng Tên Anh - Call Me By Your Name\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 1),
  (77, 6, 62, 8, 'Xa Ngoài Kia Nơi Loài Tôm Hát - Where The Crawdads Sing', 'xa-ngoai-kia-noi-loai-tom-hat---where-the-crawdads-sing-73207240', 165000.00, 128700.00, 22, 91, 5318, 5.00, 743, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/9a/df/6d/0c3ad2b36f781ea61a47828a04db71a0.jpg', 'Tác phẩm \"Xa Ngoài Kia Nơi Loài Tôm Hát - Where The Crawdads Sing\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (78, 6, 63, 3, 'Chiến Binh Cầu Vồng (Tái Bản)', 'chien-binh-cau-vong-tai-ban-278275295', 135000.00, 103950.00, 23, 152, 886, 4.60, 428, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/70/63/3d/c57040b46e074d49d9e2af573ecefd4e.jpg', 'Tác phẩm \"Chiến Binh Cầu Vồng (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 0),
  (79, 6, 64, 8, 'Cây Cam Ngọt Của Tôi', 'cay-cam-ngot-cua-toi-74021317', 125000.00, 93750.00, 25, 56, 77454, 5.00, 13530, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/5e/18/24/2a6154ba08df6ce6161c13f4303fa19e.jpg', 'Tác phẩm \"Cây Cam Ngọt Của Tôi\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (80, 6, 22, 1, 'Agatha Christie - Vụ Ám Sát Ông Roger Ackroyd (Tái Bản)', 'agatha-christie---vu-am-sat-ong-roger-ackroyd-tai-ban-10866303', 150000.00, 124000.00, 17, 128, 2592, 4.80, 215, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/bf/f1/fb/15016925308d1e8b7971e91c741adc60.jpg', 'Tác phẩm \"Agatha Christie - Vụ Ám Sát Ông Roger Ackroyd (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (81, 6, 65, 9, 'Đời Gió Bụi', 'doi-gio-bui-278901566', 240000.00, 180000.00, 25, 132, 350, 4.70, 21, 'https://salt.tikicdn.com/cache/280x280/ts/product/b1/cc/6c/ac23427ea10f159b8f580586ec9e00d8.jpg', 'Tác phẩm \"Đời Gió Bụi\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 1, 0),
  (82, 6, 15, 9, 'Con Chim Xanh Biếc Bay Về (Nguyễn Nhật Ánh) (Bìa Mềm)', 'con-chim-xanh-biec-bay-ve-nguyen-nhat-anh-bia-mem-72202103', 150000.00, 106875.00, 29, 148, 17361, 5.00, 4405, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/bb/f2/5c/314c11e34d63db4fe27676599c27e86d.jpg', 'Tác phẩm \"Con Chim Xanh Biếc Bay Về (Nguyễn Nhật Ánh) (Bìa Mềm)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 1, 1, 0, 1),
  (83, 6, 66, 7, 'Suối Nguồn (Tái Bản)', 'suoi-nguon-tai-ban-7982628', 380000.00, 294000.00, 23, 134, 13569, 4.80, 1509, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/4b/8b/7b/a50779f09d8ea83a225d2048e583a73b.jpg', 'Tác phẩm \"Suối Nguồn (Tái Bản)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1),
  (84, 6, 67, 8, 'Hai số phận (bìa cứng)', 'hai-so-phan-bia-cung-249875170', 295000.00, 202000.00, 32, 92, 3108, 5.00, 391, 'https://salt.tikicdn.com/cache/280x280/media/catalog/product/product/5a/a1/cb/6d1c9e9875a9ac35d5a5a536f813f4ee.png', 'Tác phẩm \"Hai số phận (bìa cứng)\" được xuất bản với chất lượng in ấn tiêu chuẩn, giấy chống mỏi mắt. Đây là một trong những cuốn sách nổi bật nhất thuộc thể loại Chính Trị - Triết Học - Lịch Sử, nhận được sự đón nhận nồng nhiệt từ cộng đồng độc giả tại Việt Nam.', 0, 1, 0, 1);

-- 8. CHÈN DỮ LIỆU SỰ KIỆN FLASH SALE (FLASH_SALES)
INSERT INTO `flash_sales` (`book_id`, `flash_price`, `stock_limit`, `sold_count`, `start_time`, `end_time`) VALUES
  (1, 135540.00, 100, 81, '2026-11-08 06:58:14', '2026-11-09 09:22:14'),
  (4, 51300.00, 100, 34, '2026-11-08 06:58:14', '2026-11-09 09:22:14'),
  (7, 168840.00, 100, 50, '2026-11-08 06:58:14', '2026-11-09 09:22:14'),
  (16, 77400.00, 100, 38, '2026-11-08 06:58:14', '2026-11-09 09:22:14'),
  (19, 98100.00, 100, 70, '2026-11-08 06:58:14', '2026-11-09 09:22:14'),
  (28, 108000.00, 100, 63, '2026-11-08 06:58:14', '2026-11-09 09:22:14'),
  (31, 128304.00, 100, 31, '2026-11-08 06:58:14', '2026-11-09 09:22:14'),
  (34, 91125.00, 100, 55, '2026-11-08 06:58:14', '2026-11-09 09:22:14');


-- 9. Bảng nghiệp vụ tương thích entity Spring Boot hiện tại
CREATE TABLE accounts (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 full_name VARCHAR(150) NOT NULL, email VARCHAR(255) NOT NULL UNIQUE,
 phone VARCHAR(255) NOT NULL, address VARCHAR(1000) NULL,
 password_hash VARCHAR(255) NOT NULL, role VARCHAR(32) NOT NULL DEFAULT 'CUSTOMER',
 status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE', token_version BIGINT NOT NULL DEFAULT 0,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 CONSTRAINT chk_account_role CHECK(role IN ('CUSTOMER','ADMIN')),
 CONSTRAINT chk_account_status CHECK(status IN ('ACTIVE','BLOCKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE promotions (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, code VARCHAR(50) NOT NULL UNIQUE,
 name VARCHAR(255) NOT NULL, discount_type VARCHAR(32) NOT NULL,
 discount_value DECIMAL(15,2) NOT NULL, max_discount_amount DECIMAL(15,2) NULL,
 min_order_value DECIMAL(15,2) NOT NULL DEFAULT 0,
 usage_limit INT NOT NULL, used_count INT NOT NULL DEFAULT 0,
 start_at DATETIME(6) NOT NULL, end_at DATETIME(6) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 CONSTRAINT chk_promo_usage CHECK(used_count>=0 AND used_count<=usage_limit),
 CONSTRAINT chk_promo_value CHECK(discount_value>0 AND min_order_value>=0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE orders (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, code VARCHAR(40) NOT NULL UNIQUE,
 account_id BIGINT NOT NULL, request_key VARCHAR(80) NOT NULL,
 receiver_name VARCHAR(150) NOT NULL, receiver_phone VARCHAR(255) NOT NULL,
 email VARCHAR(255) NOT NULL, shipping_address VARCHAR(1000) NOT NULL, note VARCHAR(500) NULL,
 subtotal DECIMAL(15,2) NOT NULL, discount_amount DECIMAL(15,2) NOT NULL DEFAULT 0,
 shipping_fee DECIMAL(15,2) NOT NULL DEFAULT 0, total DECIMAL(15,2) NOT NULL,
 promotion_code VARCHAR(50) NULL, status VARCHAR(32) NOT NULL,
 payment_method VARCHAR(32) NOT NULL, payment_status VARCHAR(32) NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 CONSTRAINT fk_orders_account FOREIGN KEY(account_id) REFERENCES accounts(id) ON DELETE RESTRICT,
 CONSTRAINT fk_orders_promo FOREIGN KEY(promotion_code) REFERENCES promotions(code) ON DELETE RESTRICT,
 UNIQUE KEY uk_order_request(account_id,request_key),
 KEY idx_orders_account_created(account_id,created_at), KEY idx_orders_status_created(status,created_at),
 CONSTRAINT chk_order_total CHECK(subtotal>=0 AND discount_amount>=0 AND shipping_fee>=0 AND total=subtotal-discount_amount+shipping_fee)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE order_items (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, order_id BIGINT NOT NULL, book_id INT NOT NULL,
 book_title VARCHAR(500) NOT NULL, unit_price DECIMAL(15,2) NOT NULL,
 quantity INT NOT NULL, line_total DECIMAL(15,2) NOT NULL,
 CONSTRAINT fk_items_order FOREIGN KEY(order_id) REFERENCES orders(id) ON DELETE RESTRICT,
 CONSTRAINT fk_items_book FOREIGN KEY(book_id) REFERENCES books(id) ON DELETE RESTRICT,
 CONSTRAINT chk_item_quantity CHECK(quantity>0 AND unit_price>0 AND line_total=unit_price*quantity)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE order_status_history (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, order_id BIGINT NOT NULL,
 status VARCHAR(32) NOT NULL, changed_by BIGINT NULL, changed_at DATETIME(6) NOT NULL,
 note VARCHAR(255) NULL,
 CONSTRAINT fk_history_order FOREIGN KEY(order_id) REFERENCES orders(id) ON DELETE RESTRICT,
 CONSTRAINT fk_history_actor FOREIGN KEY(changed_by) REFERENCES accounts(id) ON DELETE RESTRICT,
 KEY idx_history_order_time(order_id,changed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE reviews (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, account_id BIGINT NOT NULL, book_id INT NOT NULL,
 rating INT NOT NULL, comment VARCHAR(1000) NULL, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 CONSTRAINT fk_review_account FOREIGN KEY(account_id) REFERENCES accounts(id) ON DELETE RESTRICT,
 CONSTRAINT fk_review_book FOREIGN KEY(book_id) REFERENCES books(id) ON DELETE RESTRICT,
 UNIQUE KEY uk_review_account_book(account_id,book_id), CONSTRAINT chk_review_rating CHECK(rating BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE news (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, title VARCHAR(255) NOT NULL,
 summary TEXT NULL, content LONGTEXT NOT NULL, thumbnail_url TEXT NULL,
 status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED', published_at DATETIME(6) NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 KEY idx_news_status_time(status,published_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Seed accounts are historical fixtures with login DISABLED. Register a new Customer via UI.
-- First ADMIN is provisioned by app from ADMIN_EMAIL/ADMIN_PASSWORD, never via public registration.
INSERT INTO accounts(id,full_name,email,phone,address,password_hash,role,status) VALUES
 (1,'Khách mẫu 01','sample1@example.test','0900000001','12 Đường Sách, Thành phố Hồ Chí Minh','!disabled-seed-account','CUSTOMER','BLOCKED'),
 (2,'Khách mẫu 02','sample2@example.test','0900000002','24 Phố Sách, Hà Nội','!disabled-seed-account','CUSTOMER','BLOCKED');
INSERT INTO promotions(code,name,discount_type,discount_value,max_discount_amount,min_order_value,usage_limit,used_count,start_at,end_at,active) VALUES
 ('ECO10','Chào bạn đến EcoBook','PERCENT',10,30000,150000,1000,1,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 1 DAY),DATE_ADD(UTC_TIMESTAMP(),INTERVAL 1 YEAR),TRUE),
 ('SACH20K','Ưu đãi tủ sách mới','FIXED',20000,NULL,200000,100,0,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 1 DAY),DATE_ADD(UTC_TIMESTAMP(),INTERVAL 1 YEAR),TRUE),
 ('HETHAN','Mã hết hạn để kiểm thử','PERCENT',15,50000,150000,100,0,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 2 YEAR),DATE_SUB(UTC_TIMESTAMP(),INTERVAL 1 YEAR),TRUE),
 ('HETLUOT','Mã hết lượt để kiểm thử','FIXED',10000,NULL,100000,1,1,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 1 DAY),DATE_ADD(UTC_TIMESTAMP(),INTERVAL 1 YEAR),TRUE);
UPDATE books SET code=CONCAT('BK-',id);
ALTER TABLE books ADD CONSTRAINT chk_book_stock CHECK(stock_quantity>=0), ADD CONSTRAINT chk_book_price CHECK(price>0);
-- Sample delivered order: book 1 x 2, 10% discount capped at 30k, free shipping.
INSERT INTO orders(id,code,account_id,request_key,receiver_name,receiver_phone,email,shipping_address,subtotal,discount_amount,shipping_fee,total,promotion_code,status,payment_method,payment_status,created_at)
SELECT 1,'ORD-SEED-000001',1,'seed-request-000001','Khách mẫu 01','0900000001','sample1@example.test','12 Đường Sách, Thành phố Hồ Chí Minh',price*2,LEAST(price*0.2,30000),0,price*2-LEAST(price*0.2,30000),'ECO10','DELIVERED','COD','PAID',DATE_SUB(UTC_TIMESTAMP(),INTERVAL 7 DAY) FROM books WHERE id=1;
INSERT INTO order_items(order_id,book_id,book_title,unit_price,quantity,line_total) SELECT 1,id,title,price,2,price*2 FROM books WHERE id=1;
INSERT INTO order_status_history(order_id,status,changed_by,changed_at,note) VALUES
 (1,'PENDING',1,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 7 DAY),'Đơn mẫu'),
 (1,'CONFIRMED',NULL,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 6 DAY),'Lịch sử nhập từ dữ liệu mẫu'),
 (1,'SHIPPING',NULL,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 5 DAY),'Lịch sử nhập từ dữ liệu mẫu'),
 (1,'DELIVERED',NULL,DATE_SUB(UTC_TIMESTAMP(),INTERVAL 4 DAY),'Lịch sử nhập từ dữ liệu mẫu');
UPDATE books SET stock_quantity=stock_quantity-2,sold_quantity=sold_quantity+2 WHERE id=1;
INSERT INTO reviews(account_id,book_id,rating,comment) VALUES (1,1,5,'Nội dung hữu ích, dễ đọc và nhiều ví dụ thực tế.');
INSERT INTO news(title,summary,content,status,published_at) VALUES
 ('Bắt đầu thói quen đọc 15 phút mỗi ngày','Một hành trình nhỏ để nuôi dưỡng tri thức.','Hãy bắt đầu từ một cuốn sách bạn yêu thích và dành thời gian cố định mỗi ngày.','PUBLISHED',UTC_TIMESTAMP()),
 ('Chọn cuốn sách phù hợp với bạn','Tìm cảm hứng theo thể loại và sở thích.','Khám phá tủ sách theo chủ đề, đọc phần giới thiệu và chọn cuốn sách phù hợp mục tiêu.','PUBLISHED',UTC_TIMESTAMP()),
 ('Góc đọc sách xanh','Một không gian yên tĩnh cho những trang sách.','Ánh sáng tự nhiên và một góc ngồi thoải mái giúp việc đọc trở nên thư thái hơn.','PUBLISHED',UTC_TIMESTAMP()),
 ('Bài viết chưa xuất bản','Dữ liệu kiểm tra trạng thái ẩn.','Bài viết này không được hiển thị công khai.','HIDDEN',NULL);

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;
-- KẾT THÚC SEED DỮ LIỆU THÀNH CÔNG --

-- Persistent carts for a new installation. V6/V7 data should be sourced after V4 review schema.
-- Additive migration: run before starting the persistent-cart backend.
CREATE TABLE IF NOT EXISTS carts (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 account_id BIGINT NOT NULL UNIQUE,
 promotion_code VARCHAR(50) NULL,
 created_at DATETIME(6) NOT NULL,
 updated_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_carts_account FOREIGN KEY(account_id) REFERENCES accounts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS cart_items (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 cart_id BIGINT NOT NULL,
 book_id INT NOT NULL,
 quantity INT NOT NULL,
 CONSTRAINT uk_cart_book UNIQUE(cart_id,book_id),
 CONSTRAINT chk_cart_quantity CHECK(quantity BETWEEN 1 AND 999),
 CONSTRAINT fk_cart_items_cart FOREIGN KEY(cart_id) REFERENCES carts(id) ON DELETE CASCADE,
 CONSTRAINT fk_cart_items_book FOREIGN KEY(book_id) REFERENCES books(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS cart_merge_receipts (
 merge_key VARCHAR(36) NOT NULL PRIMARY KEY,
 account_id BIGINT NOT NULL,
 request_hash VARCHAR(64) NOT NULL,
 result LONGTEXT NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_cart_merge_account FOREIGN KEY(account_id) REFERENCES accounts(id),
 CONSTRAINT chk_cart_merge_result CHECK(JSON_VALID(result))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
