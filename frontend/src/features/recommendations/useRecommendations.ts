import { useQuery } from '@tanstack/react-query';
import { asBook } from '../../api/contracts';
import { getRecommendations } from './recommendationApi';
import type {
  ReadingScope,
  RecommendationResponse,
  RecommendationView,
} from './recommendationTypes';

export function useRecommendations(
  scope: ReadingScope | null,
  preferredCategoryIds: readonly number[],
  enabled: boolean,
) {
  const ids = [...preferredCategoryIds].sort((a, b) => a - b);
  return useQuery<RecommendationResponse, Error, RecommendationView>({
    queryKey: ['recommendations', scope, ids],
    enabled: enabled && scope !== null,
    staleTime: 0,
    retry: false,
    refetchOnWindowFocus: false,
    queryFn: ({ signal }) => getRecommendations(ids, signal),
    select: (response) => ({
      mode: response.mode,
      items: response.items.map(({ book, reason }) => ({
        book: asBook(book),
        reason,
      })),
    }),
  });
}
