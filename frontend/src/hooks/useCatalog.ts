import { useQuery } from '@tanstack/react-query';
import { axiosClient } from '../api/axiosClient';
import {
  asBook,
  type BookResponse,
  type Category,
  type BookSearchPage,
} from '../api/contracts';

export function useCategories() {
  return useQuery({
    queryKey: ['categories'],
    queryFn: async () =>
      (await axiosClient.get<Category[]>('/categories')).data,
    staleTime: 300000,
  });
}

export function useBooks(params: {
  q: string;
  categoryId?: number;
  sort: string;
  page: number;
}) {
  return useQuery({
    queryKey: ['books', params],
    queryFn: async () => {
      const { data } = await axiosClient.get<BookSearchPage>('/books', {
        params: { ...params, size: 15 },
      });
      return { ...data, items: data.items.map(asBook) };
    },
  });
}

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
