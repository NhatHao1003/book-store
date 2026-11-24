// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, renderHook, waitFor } from '@testing-library/react';
import type { PropsWithChildren } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { useRecommendations } from './useRecommendations';

const getRecommendations = vi.hoisted(() => vi.fn());
vi.mock('./recommendationApi', () => ({ getRecommendations }));

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe('useRecommendations', () => {
  it('sorts preferences in its query key and maps API books', async () => {
    getRecommendations.mockResolvedValue({
      mode: 'PERSONALIZED',
      items: [
        {
          reason: 'Thể loại yêu thích',
          book: {
            id: 8,
            title: 'Sách',
            author: null,
            publisher: null,
            category: 'Công nghệ',
            categoryId: 2,
            price: 10,
            originalPrice: 10,
            stock: 2,
            coverUrl: '',
            rating: 0,
            description: '',
            bestseller: false,
            newRelease: false,
          },
        },
      ],
    });
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const wrapper = ({ children }: PropsWithChildren) => (
      <QueryClientProvider client={client}>{children}</QueryClientProvider>
    );
    const { result } = renderHook(
      () => useRecommendations('guest', [2, 1], true),
      { wrapper },
    );

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(getRecommendations).toHaveBeenCalledWith(
      [1, 2],
      expect.any(AbortSignal),
    );
    expect(result.current.data?.items[0].book.author).toBe('Đang cập nhật');
    expect(result.current.data?.items[0].reason).toBe('Thể loại yêu thích');
  });

  it('does not request when identity is unresolved', async () => {
    const client = new QueryClient();
    const wrapper = ({ children }: PropsWithChildren) => (
      <QueryClientProvider client={client}>{children}</QueryClientProvider>
    );
    renderHook(() => useRecommendations(null, [], true), { wrapper });
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(getRecommendations).not.toHaveBeenCalled();
  });
});
