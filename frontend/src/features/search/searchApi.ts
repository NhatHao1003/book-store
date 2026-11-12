import { axiosClient } from '../../api/axiosClient';
import type { SearchParams, SearchResponse } from './searchTypes';

export function searchParams(params: SearchParams) {
  const { sort, page, ...filters } = params;
  return params.mode === 'semantic'
    ? { ...filters, mode: 'semantic' }
    : { ...filters, mode: 'keyword', sort, page, size: 15 };
}

export async function searchBooks(
  params: ReturnType<typeof searchParams>,
  signal?: AbortSignal,
) {
  return (await axiosClient.get<SearchResponse>('/books', { params, signal }))
    .data;
}
