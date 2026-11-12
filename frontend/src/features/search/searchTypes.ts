import type { BookResponse, Page } from '../../api/contracts';

export type SearchMode = 'keyword' | 'semantic';
export interface SearchMetadata {
  mode: SearchMode;
  status: string;
  message: string;
}
export interface CatalogResponse extends Page<BookResponse> {
  search?: SearchMetadata;
}
export interface SemanticResponse {
  items: BookResponse[];
  limit: number;
  search: SearchMetadata;
}
export type SearchResponse = CatalogResponse | SemanticResponse;
export interface SearchParams {
  mode?: SearchMode;
  q: string;
  categoryId?: number;
  minPrice?: number;
  maxPrice?: number;
  inStock?: boolean;
  sort: string;
  page: number;
}
