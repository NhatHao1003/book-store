// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { PropsWithChildren } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import ForYouSection from './ForYouSection';

const state = vi.hoisted(() => ({ auth: { token: null, user: null, bootstrapError: false } }));
const getRecommendations = vi.hoisted(() => vi.fn());

vi.mock('../../store/hooks', () => ({
  useAppSelector: (selector: (value: typeof state) => unknown) => selector(state),
}));
vi.mock('../../hooks/useCatalog', () => ({
  useCategories: () => ({
    data: [
      { id: 1, name: 'Công nghệ', slug: 'technology' },
      { id: 2, name: 'Kinh doanh', slug: 'business' },
      { id: 3, name: 'Văn học', slug: 'fiction' },
      { id: 4, name: 'Khoa học', slug: 'science' },
    ],
    isSuccess: true,
    isPending: false,
    isError: false,
  }),
}));
vi.mock('../../hooks/useCart', () => ({
  useCart: () => ({ add: vi.fn(), items: [], busy: false }),
}));
vi.mock('../../api/axiosClient', () => ({
  apiError: () => 'Lỗi kết nối',
}));
vi.mock('./recommendationApi', () => ({ getRecommendations }));

afterEach(() => {
  cleanup();
  localStorage.clear();
  vi.clearAllMocks();
});

it('shows recommendation reasons and applies at most three saved preferences', async () => {
  getRecommendations.mockResolvedValue({
    mode: 'DISCOVERY',
    items: [
      {
        reason: 'Khám phá thêm sách hay',
        book: {
          id: 1,
          title: 'Sách gợi ý',
          author: 'Tác giả',
          publisher: null,
          category: 'Công nghệ',
          categoryId: 1,
          price: 100,
          originalPrice: 100,
          stock: 5,
          coverUrl: '',
          rating: 4,
          description: '',
          bestseller: false,
          newRelease: false,
        },
      },
    ],
  });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrapper = ({ children }: PropsWithChildren) => (
    <QueryClientProvider client={client}>
      <MemoryRouter>{children}</MemoryRouter>
    </QueryClientProvider>
  );
  render(<ForYouSection />, { wrapper });

  expect(await screen.findByRole('heading', { name: 'Dành cho bạn' })).toBeTruthy();
  expect(await screen.findByText('Khám phá thêm sách hay')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Chọn sở thích' }));
  for (const name of ['Công nghệ', 'Kinh doanh', 'Văn học']) {
    fireEvent.click(screen.getByRole('checkbox', { name }));
  }
  expect((screen.getByRole('checkbox', { name: 'Khoa học' }) as HTMLInputElement).disabled).toBe(true);
  fireEvent.click(screen.getByRole('button', { name: 'Lưu sở thích' }));

  await waitFor(() => {
    expect(getRecommendations).toHaveBeenCalledWith(
      [1, 2, 3],
      expect.any(AbortSignal),
    );
  });
  expect(localStorage.getItem('ecobook-reading-preferences:guest')).toBe('[1,2,3]');
});
