-- Chạy sau khi backup trên database đã chọn; không xóa vector Ollama cũ.
CREATE TABLE IF NOT EXISTS book_search_vectors_gemini (
    id UUID NOT NULL PRIMARY KEY,
    content TEXT,
    metadata JSON,
    embedding VECTOR(768) NOT NULL,
    VECTOR INDEX gemini_search_embedding_idx (embedding) DISTANCE=cosine
) ENGINE=InnoDB;
