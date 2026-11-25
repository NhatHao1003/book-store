// @vitest-environment jsdom
import { cleanup, renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { PropsWithChildren } from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { axiosClient } from '../api/axiosClient';
import type { BookResponse } from '../api/contracts';
import { useBooks } from './useCatalog';

vi.mock('../api/axiosClient', () => ({ axiosClient: { get: vi.fn() } }));
afterEach(cleanup);

it('requests 15 books per page and preserves the remaining items on the last page', async () => {
  const catalog: BookResponse[] = Array.from({ length: 24 }, (_, i) => ({
    id: i + 1,
    title: `Sách ${i + 1}`,
    author: null,
    publisher: null,
    category: 'Kỹ năng',
    categoryId: 1,
    price: 100000,
    originalPrice: 100000,
    stock: 1,
    coverUrl: '',
    rating: 4,
    reviewCount: 3,
    description: '',
    bestseller: false,
    newRelease: false,
  }));
  vi.mocked(axiosClient.get).mockImplementation(async (_url, config) => {
    const { page, size } = config?.params as { page: number; size: number };
    return {
      data: {
        items: catalog.slice(page * size, (page + 1) * size),
        page,
        size,
        totalItems: catalog.length,
        totalPages: Math.ceil(catalog.length / size),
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
    ({ page }) => useBooks({ q: '', sort: 'featured', page }),
    { initialProps: { page: 0 }, wrapper },
  );
  await waitFor(() => expect(result.current.data?.items).toHaveLength(15));
  expect(
    result.current.data && 'totalPages' in result.current.data
      ? result.current.data.totalPages
      : undefined,
  ).toBe(2);
  rerender({ page: 1 });
  await waitFor(() => expect(result.current.data?.items).toHaveLength(9));
  expect(result.current.data?.items[0].id).toBe(16);
  expect(result.current.data?.items.at(-1)?.id).toBe(24);
  unmount();
  client.clear();
});
