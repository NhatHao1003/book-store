import { axiosClient } from '../../api/axiosClient';
import type { ChatRequest, ChatResponse } from './chatTypes';

/**
 * Gọi API chat đến backend: POST /api/ai/chat
 * Cấu hình timeout riêng 120s vì model có thể thực hiện tool call và embedding.
 */
export async function sendChatMessage(request: ChatRequest): Promise<ChatResponse> {
  const response = await axiosClient.post<ChatResponse>('/ai/chat', request, {
    timeout: 120000,
  });
  return response.data;
}
