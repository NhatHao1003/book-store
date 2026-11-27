// @vitest-environment jsdom
import { cleanup, renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { PropsWithChildren } from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { axiosClient } from '../../api/axiosClient';
import { useSearch } from './useSearch';
vi.mock('../../api/axiosClient', () => ({ axiosClient: { get: vi.fn() } }));
afterEach(() => { cleanup(); vi.clearAllMocks(); });
it('requests one paged contract without modes and cancels superseded searches', async () => {
  const signals: AbortSignal[] = [];
  vi.mocked(axiosClient.get).mockImplementation(async (_url, config) => {
    const params = config?.params as { q: string; page: number };
    signals.push(config?.signal as AbortSignal);
    if (params.q === 'old') return new Promise(() => {});
    return { data: { items: [], page: params.page, size: 15, totalItems: 20, totalPages: 2,
      search: { status: 'READY', message: '', effectiveSort: 'relevance', totalRelation: 'CANDIDATE_WINDOW', candidateLimit: 100, truncated: false } } };
  });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrapper = ({ children }: PropsWithChildren) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  const { result, rerender, unmount } = renderHook(({ q, page }) => useSearch({ q, page, sort: 'relevance', maxPrice: 200000 }), { initialProps: { q: 'old', page: 0 }, wrapper });
  await waitFor(() => expect(signals).toHaveLength(1));
  rerender({ q: 'Java', page: 0 });
  await waitFor(() => expect(result.current.isSuccess).toBe(true));
  expect(signals[0].aborted).toBe(true);
  expect(axiosClient.get).toHaveBeenLastCalledWith('/books', expect.objectContaining({ params: { q: 'Java', page: 0, sort: 'relevance', maxPrice: 200000, size: 15 }, signal: expect.any(AbortSignal) }));
  rerender({ q: 'Java', page: 1 });
  await waitFor(() => expect(result.current.data?.page).toBe(1));
  expect(result.current.data?.search.totalRelation).toBe('CANDIDATE_WINDOW');
  unmount(); client.clear();
});
