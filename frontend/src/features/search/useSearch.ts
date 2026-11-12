import { useQuery } from '@tanstack/react-query';
import { asBook } from '../../api/contracts';
import { searchBooks, searchParams } from './searchApi';
import type { SearchParams } from './searchTypes';

export function useSearch(params: SearchParams) {
  const request = searchParams(params);
  return useQuery({
    queryKey: ['books', request],
    retry: false,
    queryFn: async ({ signal }) => {
      const data = await searchBooks(request, signal);
      return { ...data, items: data.items.map(asBook) };
    },
  });
}
