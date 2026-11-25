// @vitest-environment jsdom
import { cleanup, renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { PropsWithChildren } from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { axiosClient } from '../../api/axiosClient';
import { useSearch } from './useSearch';
import type { SearchMode } from './searchTypes';

vi.mock('../../api/axiosClient', () => ({ axiosClient: { get: vi.fn() } }));
afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it('omits semantic pagination and uses separate caches for keyword and semantic', async () => {
  vi.mocked(axiosClient.get).mockImplementation(async (_url, config) => {
    const { mode } = config?.params as { mode: SearchMode };
    return {
      data:
        mode === 'semantic'
          ? { items: [], limit: 20, search: { mode, status: 'READY' } }
          : {
              items: [],
              page: 0,
              size: 15,
              totalItems: 0,
              totalPages: 0,
              search: { mode },
            },
    };
  });
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const wrapper = ({ children }: PropsWithChildren) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
  const { result, rerender, unmount } = renderHook(
    ({ mode, page }) =>
      useSearch({
        mode,
        page,
        q: 'học Java',
        sort: 'price_asc',
        maxPrice: 200000,
      }),
    { initialProps: { mode: 'semantic' as SearchMode, page: 9 }, wrapper },
  );
  await waitFor(() => expect(result.current.isSuccess).toBe(true));
  expect(axiosClient.get).toHaveBeenCalledWith(
    '/books',
    expect.objectContaining({
      params: { mode: 'semantic', q: 'học Java', maxPrice: 200000 },
      signal: expect.any(AbortSignal),
    }),
  );
  rerender({ mode: 'semantic', page: 3 });
  expect(axiosClient.get).toHaveBeenCalledTimes(1);
  rerender({ mode: 'keyword', page: 0 });
  await waitFor(() =>
    expect(result.current.data && 'totalPages' in result.current.data).toBe(
      true,
    ),
  );
  expect(axiosClient.get).toHaveBeenCalledTimes(2);
  unmount();
  client.clear();
});
