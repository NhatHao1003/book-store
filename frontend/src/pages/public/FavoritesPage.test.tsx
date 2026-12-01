// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import FavoritesPage from './FavoritesPage';

const get = vi.hoisted(() => vi.fn());
const auth = vi.hoisted(() => ({ token: 'token', user: { id: 1, role: 'CUSTOMER' } }));
vi.mock('../../api/axiosClient', () => ({ axiosClient: { get }, apiError: (error: Error) => error.message }));
vi.mock('../../store/hooks', () => ({ useAppSelector: (select: (state: unknown) => unknown) => select({ auth }) }));
vi.mock('../../hooks/useCart', () => ({ useCart: () => ({ items: [], add: vi.fn(), busy: false }) }));
const book = { id: 7, title: 'Sách đã lưu', author: 'Tác giả', category: 'Văn học', price: 100, originalPrice: 120, stock: 5, rating: 4, reviewCount: 1 };
let client: QueryClient;
beforeEach(() => { client = new QueryClient({ defaultOptions: { queries: { retry: false } } }); get.mockReset(); });
afterEach(() => { cleanup(); client.clear(); localStorage.clear(); });
function page() {
  render(<QueryClientProvider client={client}><MemoryRouter><FavoritesPage /></MemoryRouter></QueryClientProvider>);
}

it('offers the catalog when no books are saved', () => {
  page();
  expect(screen.getByText('Chưa có sách yêu thích')).toBeTruthy();
  expect(get).not.toHaveBeenCalled();
});

it('loads current book data and removes the last favorite', async () => {
  localStorage.setItem('ecobook-favorites:1', '[7]');
  get.mockResolvedValue({ data: book });
  page();
  expect(await screen.findByRole('link', { name: 'Sách đã lưu' })).toBeTruthy();
  expect(get).toHaveBeenCalledWith('/books/7');
  await userEvent.setup().click(screen.getByRole('button', { name: 'Bỏ yêu thích Sách đã lưu' }));
  expect(screen.getByText('Chưa có sách yêu thích')).toBeTruthy();
});

it('keeps a failed favorite available for retry', async () => {
  localStorage.setItem('ecobook-favorites:1', '[7]');
  get.mockRejectedValueOnce(new Error('Không thể tải sách')).mockResolvedValue({ data: book });
  page();
  expect(await screen.findByRole('alert')).toHaveProperty('textContent', 'Không thể tải sách');
  await userEvent.setup().click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(await screen.findByRole('link', { name: 'Sách đã lưu' })).toBeTruthy();
});
