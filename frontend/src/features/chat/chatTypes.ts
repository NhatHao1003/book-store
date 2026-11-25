import type { BookResponse } from '../../api/contracts';

/** Request gửi lên backend */
export interface ChatRequest {
  message: string;
}

/** Response từ backend trả về */
export interface ChatResponse {
  messageId: string;
  message: string;
  books: BookResponse[];
}

/** Đại diện 1 tin nhắn hiển thị trong widget UI */
export interface ChatMessage {
  id: string;
  sender: 'user' | 'assistant';
  text: string;
  books?: BookResponse[];
  timestamp: number;
}
