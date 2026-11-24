-- OPTIONAL DEMO DATA, after V4. Safe to rerun; does not replace existing reviews.
-- Demo accounts are identified by email and disabled credentials. Accounts cannot log in.
SET NAMES utf8mb4;
START TRANSACTION;
CREATE TEMPORARY TABLE review_demo_books (book_id INT PRIMARY KEY, expected_title VARCHAR(500) NOT NULL);
INSERT INTO review_demo_books VALUES
 (1,'Tâm Lý Học Về Tiền'),
 (2,'Storytelling With Data - Kể Chuyện Thông Qua Dữ Liệu (Cuốn Cẩm Nang Hướng Dẫn Trực Quan Hóa Dữ Liệu)'),
 (4,'Dạy Con Làm Giàu (Tập 1) - Để Không Có Tiền Vẫn Tạo Ra Tiền - Cha Giàu Cha Nghèo (Tái Bản)'),
 (9,'Người Giàu Có Nhất Thành Babylon (Tái Bản 2020)'),
 (16,'Cô Bé Hàng Xóm Và Bốn Viên Kẹo (Nguyễn Nhật Ánh) - 2 phiên bản & quà tặng kèm'),
 (28,'Không Gia Đình (Tái Bản)'),
 (30,'7 Thói Quen Hiệu Quả (The 7 Habits Of Highly Effective People) - Stephen R. Covey - PACE Books'),
 (42,'Nghệ Thuật Tinh Tế Của Việc Đếch Quan Tâm (Tái Bản)'),
 (58,'Bộ Sách Quiz! Khoa Học Kì Thú [Chọn Tập Lẻ'),
 (84,'Hai số phận (bìa cứng)');
-- An ID must still refer to the expected book. Mismatches are reported, never relabeled.
SELECT d.book_id AS skipped_book_id, d.expected_title FROM review_demo_books d
LEFT JOIN books b ON b.id=d.book_id AND b.title=d.expected_title WHERE b.id IS NULL;
DELETE d FROM review_demo_books d LEFT JOIN books b ON b.id=d.book_id AND b.title=d.expected_title AND b.status='ACTIVE' WHERE b.id IS NULL;

CREATE TEMPORARY TABLE review_demo_people (reviewer INT PRIMARY KEY, full_name VARCHAR(150), email VARCHAR(255));
INSERT INTO review_demo_people VALUES
 (1,'Minh Anh','review-demo.a@sample.invalid'),
 (2,'Quang Huy','review-demo.b@sample.invalid'),
 (3,'Thu Hà','review-demo.c@sample.invalid');
INSERT INTO accounts(full_name,email,phone,password_hash,role,status,token_version)
SELECT p.full_name,p.email,'0000000000','!disabled-review-demo','CUSTOMER','BLOCKED',0
FROM review_demo_people p WHERE NOT EXISTS (SELECT 1 FROM accounts a WHERE a.email=p.email);
UPDATE accounts a JOIN review_demo_people p ON p.email=a.email
SET a.full_name=p.full_name
WHERE a.password_hash='!disabled-review-demo' AND a.status='BLOCKED'
  AND a.full_name=CONCAT(p.full_name,' (dữ liệu mẫu)');

CREATE TEMPORARY TABLE review_demo_comments (book_id INT, reviewer INT, rating INT, comment VARCHAR(2000), days_ago INT, PRIMARY KEY(book_id,reviewer));
INSERT INTO review_demo_comments VALUES
 (1,1,5,'Các câu chuyện về hành vi tài chính giúp mình nhìn lại thói quen tiết kiệm. Dễ đọc ngay cả khi chưa học kinh tế.',12),
 (1,2,3,'Hợp với người mới tìm hiểu tài chính cá nhân. Mình mong có thêm bài tập và ví dụ áp dụng theo từng bước.',10),
 (2,1,5,'Phần lựa chọn biểu đồ và bỏ chi tiết thừa rất hữu ích cho công việc làm báo cáo của mình.',15),
 (2,2,4,'Ví dụ trực quan, dễ so sánh trước và sau khi chỉnh biểu đồ. Nên đọc chậm và thực hành với bộ dữ liệu riêng.',11),
 (4,1,4,'Gợi mở cách nghĩ về tài sản và chi tiêu. Mình xem đây là góc nhìn để tham khảo, không phải công thức đầu tư.',18),
 (4,2,2,'Cách kể chuyện dễ theo dõi nhưng nhiều ý lặp lại. Chưa phù hợp khi mình đang cần hướng dẫn quản lý ngân sách cụ thể.',13),
 (9,1,5,'Những câu chuyện ngắn giúp mình nhớ nguyên tắc giữ lại một phần thu nhập. Phù hợp để bắt đầu thói quen tiết kiệm.',9),
 (9,2,4,'Thông điệp đơn giản, có thể đọc từng đoạn mỗi ngày. Bối cảnh cổ xưa hơi xa lạ nhưng ý chính vẫn dễ hiểu.',7),
 (16,1,4,'Không khí tuổi thơ nhẹ nhàng, có nhiều đoạn khiến mình nhớ những người hàng xóm ngày trước.',14),
 (16,2,3,'Mình thích giọng kể nhưng nhịp truyện khá chậm. Hợp đọc thư giãn hơn là chờ một câu chuyện nhiều biến cố.',8),
 (28,1,5,'Hành trình của nhân vật làm mình xúc động và suy nghĩ nhiều về lòng tốt. Một cuốn sách muốn đọc lại.',20),
 (28,2,4,'Câu chuyện giàu cảm xúc, phù hợp đọc cùng con và trao đổi sau mỗi chương. Một số đoạn khá buồn.',16),
 (28,3,3,'Nội dung ý nghĩa nhưng phần đầu hơi dài với mình. Có lẽ sẽ phù hợp hơn khi có thời gian đọc liền mạch.',6),
 (30,1,5,'Mình thích cách bắt đầu từ trách nhiệm cá nhân trước khi nói về hiệu quả. Có thể dùng làm chủ đề thảo luận nhóm.',17),
 (30,2,4,'Nhiều điều đáng suy ngẫm, cần ghi chú và thực hành lâu dài. Không phải kiểu sách đọc nhanh là áp dụng được ngay.',10),
 (30,3,2,'Lý thuyết khá dày và có những ví dụ chưa gần với công việc của mình. Mình thích tài liệu ngắn, có checklist hơn.',5),
 (42,1,4,'Giúp mình nghĩ lại về việc chọn điều gì đáng quan tâm. Giọng văn thẳng thắn, đọc khá cuốn.',11),
 (42,2,3,'Có vài ý thực tế nhưng cách diễn đạt mạnh có thể không hợp mọi độc giả. Nên đọc thử vài trang trước khi chọn.',9),
 (42,3,1,'Giọng văn và cách lập luận không hợp sở thích của mình. Mình mong một cách tiếp cận nhẹ nhàng, có nhiều bài thực hành hơn.',4),
 (58,1,5,'Cách hỏi đáp tạo hứng thú để bé tự đoán rồi cùng người lớn tìm câu trả lời. Hợp cho những buổi đọc ngắn.',13),
 (58,2,4,'Bố cục vui, dễ mở một chủ đề để trò chuyện với trẻ. Cần chọn tập đúng mối quan tâm và độ tuổi của bé.',7),
 (58,3,3,'Bé nhà mình thích phần minh họa hơn phần chữ. Một vài câu hỏi cần có người lớn giải thích thêm.',3),
 (84,1,5,'Hai tuyến nhân vật đan xen làm mình muốn đọc tiếp. Thích những lựa chọn và mâu thuẫn được đặt ra trong câu chuyện.',19),
 (84,2,4,'Cốt truyện có sức hút, nhân vật để lại nhiều cảm xúc. Sách khá dài nên mình chia thành nhiều buổi đọc.',12),
 (84,3,3,'Mình thích ý tưởng nhưng một số tình tiết hơi kịch tính so với gu đọc. Vẫn có những đoạn đáng nhớ.',2);

INSERT INTO book_reviews(book_id,account_id,rating,comment,status,created_at,updated_at,version)
SELECT c.book_id,a.id,c.rating,c.comment,'VISIBLE',
 DATE_SUB(UTC_TIMESTAMP(6),INTERVAL c.days_ago DAY),DATE_SUB(UTC_TIMESTAMP(6),INTERVAL c.days_ago DAY),0
FROM review_demo_comments c JOIN review_demo_books b ON b.book_id=c.book_id
JOIN review_demo_people p ON p.reviewer=c.reviewer
JOIN accounts a ON a.email=p.email AND a.password_hash='!disabled-review-demo' AND a.status='BLOCKED'
WHERE NOT EXISTS (SELECT 1 FROM book_reviews r WHERE r.book_id=c.book_id AND r.account_id=a.id);

-- One clearly marked historical demo order verifies reviewer 1's badge.
-- It is not a new sale: do not change stock, sold quantity, promotions or tracking events.
INSERT INTO orders(code,account_id,request_key,receiver_name,receiver_phone,email,shipping_address,note,
 subtotal,discount_amount,shipping_fee,total,status,payment_method,payment_status,created_at)
SELECT 'ORD-REVIEW-DEMO-V1',a.id,'review-demo-v1',a.full_name,'0000000000',a.email,
 'Địa chỉ giả lập - dữ liệu mẫu','ĐƠN MẪU kiểm thử nhãn đã mua; loại khỏi báo cáo doanh thu thực tế.',
 SUM(b.price),0,0,SUM(b.price),'DELIVERED','COD','PAID',DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 30 DAY)
FROM accounts a JOIN review_demo_people p ON p.email=a.email AND p.reviewer=1
JOIN book_reviews r ON r.account_id=a.id JOIN review_demo_books d ON d.book_id=r.book_id JOIN books b ON b.id=d.book_id
WHERE a.password_hash='!disabled-review-demo' AND a.status='BLOCKED'
AND NOT EXISTS (SELECT 1 FROM orders o WHERE o.code='ORD-REVIEW-DEMO-V1')
GROUP BY a.id,a.full_name,a.email HAVING COUNT(*)>0;

INSERT INTO order_items(order_id,book_id,book_title,unit_price,quantity,line_total)
SELECT o.id,b.id,b.title,b.price,1,b.price FROM orders o
JOIN accounts a ON a.id=o.account_id AND a.email='review-demo.a@sample.invalid' AND a.password_hash='!disabled-review-demo'
JOIN review_demo_books d ON 1=1 JOIN books b ON b.id=d.book_id
WHERE o.code='ORD-REVIEW-DEMO-V1' AND o.request_key='review-demo-v1'
AND NOT EXISTS (SELECT 1 FROM order_items i WHERE i.order_id=o.id AND i.book_id=b.id);
INSERT INTO order_status_history(order_id,status,changed_by,changed_at,note)
SELECT o.id,'DELIVERED',NULL,o.created_at,'Dữ liệu mẫu kiểm thử review, không phải giao dịch thật.' FROM orders o
JOIN accounts a ON a.id=o.account_id AND a.email='review-demo.a@sample.invalid' AND a.password_hash='!disabled-review-demo'
WHERE o.code='ORD-REVIEW-DEMO-V1' AND NOT EXISTS (SELECT 1 FROM order_status_history h WHERE h.order_id=o.id AND h.status='DELIVERED');

UPDATE books b JOIN review_demo_books d ON d.book_id=b.id LEFT JOIN (
 SELECT book_id,ROUND(AVG(rating),2) AS average_rating,COUNT(*) AS total FROM book_reviews WHERE status='VISIBLE' GROUP BY book_id
) r ON r.book_id=b.id SET b.rating_average=COALESCE(r.average_rating,0),b.review_count=COALESCE(r.total,0),b.version=b.version+1;
COMMIT;
SELECT b.id,b.title,b.review_count,b.rating_average FROM books b JOIN review_demo_books d ON d.book_id=b.id ORDER BY b.id;
SELECT COUNT(*) AS demo_reviews FROM book_reviews r JOIN accounts a ON a.id=r.account_id WHERE a.email IN ('review-demo.a@sample.invalid','review-demo.b@sample.invalid','review-demo.c@sample.invalid') AND a.password_hash='!disabled-review-demo';
DROP TEMPORARY TABLE review_demo_books,review_demo_people,review_demo_comments;
