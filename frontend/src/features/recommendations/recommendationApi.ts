import { axiosClient } from '../../api/axiosClient';
import type { RecommendationResponse } from './recommendationTypes';

export async function getRecommendations(
  preferredCategoryIds: readonly number[],
  signal?: AbortSignal,
): Promise<RecommendationResponse> {
  const params = new URLSearchParams();
  for (const id of preferredCategoryIds) {
    params.append('preferredCategoryIds', String(id));
  }
  return (
    await axiosClient.get<RecommendationResponse>('/recommendations', {
      params,
      signal,
    })
  ).data;
}
