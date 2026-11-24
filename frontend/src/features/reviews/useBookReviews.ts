import { useQuery, useQueryClient } from '@tanstack/react-query';
import { reviewApi } from './reviewApi';
export function useBookReviews(bookId: number, page: number) {
  return useQuery({ queryKey: ['reviews', bookId, page], queryFn: ({ signal }) => reviewApi.list(bookId, page, signal), retry: false });
}
export function useMyReview(bookId: number, accountId: number | undefined) {
  return useQuery({ queryKey: ['my-review', accountId, bookId], queryFn: ({ signal }) => reviewApi.mine(bookId, signal), enabled: !!accountId, retry: false, gcTime: 0 });
}
export function useRefreshReviews() {
  const client = useQueryClient();
  return async () => {
    await Promise.all(['reviews', 'my-review', 'book', 'books', 'admin-reviews'].map(key => client.invalidateQueries({ queryKey: [key] })));
  };
}
