-- Chạy một lần trên database đã chọn, sau khi sao lưu; không reset dữ liệu nghiệp vụ.
-- Schema tương thích MariaDBVectorStore của Spring AI 1.1.8.
CREATE TABLE IF NOT EXISTS book_search_vectors (
    id UUID NOT NULL PRIMARY KEY,
    content TEXT,
    metadata JSON,
    embedding VECTOR(768) NOT NULL,
    VECTOR INDEX book_search_vectors_embedding_idx (embedding) DISTANCE=cosine
) ENGINE=InnoDB;
