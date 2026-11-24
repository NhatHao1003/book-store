import { afterEach, describe, expect, it, vi } from 'vitest';
import { getRecommendations } from './recommendationApi';

const get = vi.hoisted(() => vi.fn());
vi.mock('../../api/axiosClient', () => ({
  axiosClient: { get },
}));

afterEach(() => vi.clearAllMocks());

describe('getRecommendations', () => {
  it('sends only repeated preference parameters and forwards cancellation', async () => {
    get.mockResolvedValue({ data: { mode: 'DISCOVERY', items: [] } });
    const controller = new AbortController();
    await getRecommendations([2, 5], controller.signal);

    expect(get).toHaveBeenCalledWith(
      '/recommendations',
      expect.objectContaining({
        params: new URLSearchParams(
          'preferredCategoryIds=2&preferredCategoryIds=5',
        ),
        signal: controller.signal,
      }),
    );
    expect(get.mock.calls[0][1].params.toString()).not.toContain('q=');
  });

  it('omits empty preferences', async () => {
    get.mockResolvedValue({ data: { mode: 'DISCOVERY', items: [] } });
    await getRecommendations([]);
    expect(get.mock.calls[0][1].params.toString()).toBe('');
  });
});
