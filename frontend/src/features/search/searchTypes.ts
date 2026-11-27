import type { BookResponse, Page } from '../../api/contracts';

export interface SearchMetadata {
  status: 'READY' | 'DEGRADED' | 'EMPTY_QUERY';
  message: string;
  effectiveSort: string;
  totalRelation: 'EXACT' | 'CANDIDATE_WINDOW';
  candidateLimit: number | null;
  truncated: boolean;
}
export interface CatalogResponse extends Page<BookResponse> {
  search: SearchMetadata;
}
export interface SearchParams {
  q: string;
  categoryId?: number;
  minPrice?: number;
  maxPrice?: number;
  inStock?: boolean;
  sort: string;
  page: number;
}
