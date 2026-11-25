import { useQuery } from '@tanstack/react-query';
import { axiosClient } from '../api/axiosClient';
import type { BookResponse, Category } from '../api/contracts';

export function useCategories() {
  return useQuery({
    queryKey: ['categories'],
    queryFn: async () =>
      (await axiosClient.get<Category[]>('/categories')).data,
    staleTime: 300000,
  });
}

// Giữ tên hook cũ cho các màn hình đã dùng catalog.
export { useSearch as useBooks } from '../features/search/useSearch';

export function useBookDetail(id: string | undefined) {
  const validId = !!id && /^[1-9]\d*$/.test(id) && Number(id) <= 2147483647;
  return useQuery({
    queryKey: ['book', id],
    enabled: validId,
    retry: false,
    queryFn: async () =>
      (await axiosClient.get<BookResponse>(`/books/${id}`)).data,
  });
}
