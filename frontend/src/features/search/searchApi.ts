import { axiosClient } from '../../api/axiosClient';
import type { SearchParams, CatalogResponse } from './searchTypes';

export function searchParams(params: SearchParams) {
  return { ...params, size: 15 };
}

export async function searchBooks(
  params: ReturnType<typeof searchParams>,
  signal?: AbortSignal,
) {
  return (await axiosClient.get<CatalogResponse>('/books', { params, signal }))
    .data;
}
