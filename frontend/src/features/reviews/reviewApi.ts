import { axiosClient } from '../../api/axiosClient';
import type { ReviewPage, MyReview, ReviewInput, AdminReviewPage } from './reviewTypes';
export const reviewApi = {
  list: async (bookId: number, page: number, signal?: AbortSignal) =>
    (await axiosClient.get<ReviewPage>(`/books/${bookId}/reviews`, { params: { page, size: 5 }, signal })).data,
  mine: async (bookId: number, signal?: AbortSignal): Promise<MyReview | null> => {
    const response = await axiosClient.get<MyReview>(`/books/${bookId}/reviews/me`, { signal });
    return response.status === 204 ? null : response.data;
  },
  create: async (bookId: number, input: ReviewInput) => (await axiosClient.post<MyReview>(`/books/${bookId}/reviews`, input)).data,
  update: async (bookId: number, input: ReviewInput) => (await axiosClient.put<MyReview>(`/books/${bookId}/reviews/me`, input)).data,
  remove: async (bookId: number) => { await axiosClient.delete(`/books/${bookId}/reviews/me`); },
  queue: async (status: string, page: number, signal?: AbortSignal) =>
    (await axiosClient.get<AdminReviewPage>('/admin/reviews', { params: { status: status || undefined, page, size: 10 }, signal })).data,
  moderate: async (id: number, status: string, reason: string, version: number) => {
    await axiosClient.put(`/admin/reviews/${id}/moderation`, { status, reason, version });
  },
};
