// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import BooksPage from './BooksPage';

const api = vi.hoisted(() => ({ getAdminBooks: vi.fn(), getCatalogOptions: vi.fn(), getAdminBook: vi.fn(), saveAdminBook: vi.fn(), createAdminAuthor: vi.fn() }));
vi.mock('./adminApi', () => api);
afterEach(cleanup);
it('loads books, filters by status and keeps inactive books editable', async () => {
  api.getAdminBooks.mockResolvedValue({ items: [{ id: 1, title: 'Sách đã ngừng bán', author: 'Tác giả', category: 'Văn học', price: 100000, stock: 3, status: 'INACTIVE', version: 1 }], page: 0, size: 15, totalItems: 1, totalPages: 1 });
  api.getCatalogOptions.mockResolvedValue({ categories: [], authors: [], publishers: [] });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><MemoryRouter><BooksPage /></MemoryRouter></QueryClientProvider>);
  await screen.findByText('Sách đã ngừng bán');
  expect(screen.getByRole('button', { name: /Chỉnh sửa/ })).toBeTruthy();
  fireEvent.change(screen.getByLabelText('Trạng thái'), { target: { value: 'INACTIVE' } });
  await waitFor(() => expect(api.getAdminBooks).toHaveBeenLastCalledWith(expect.objectContaining({ status: 'INACTIVE', page: 0, size: 15 }), expect.anything()));
  client.clear();
});

it('shows at most 15 books per page and returns to page one when filtering', async () => {
  const books = Array.from({ length: 31 }, (_, i) => ({ id: i + 1, title: `Cuốn số ${i + 1}`, author: 'Tác giả',
    category: 'Văn học', price: 100000, stock: 3, status: i < 2 ? 'INACTIVE' : 'ACTIVE', version: 1 }));
  api.getAdminBooks.mockImplementation(async ({ page, size, status }: { page: number; size: number; status?: string }) => {
    const filtered = status ? books.filter(book => book.status === status) : books;
    return { items: filtered.slice(page * size, (page + 1) * size), page, size, totalItems: filtered.length, totalPages: Math.ceil(filtered.length / size) };
  });
  api.getCatalogOptions.mockResolvedValue({ categories: [], authors: [], publishers: [] });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  render(<QueryClientProvider client={client}><MemoryRouter><BooksPage /></MemoryRouter></QueryClientProvider>);
  await screen.findByText('Cuốn số 15');
  expect(screen.queryByText('Cuốn số 16')).toBeNull();
  expect(screen.getAllByRole('row').length).toBe(16);
  fireEvent.click(screen.getByRole('button', { name: 'Trang sau' }));
  await screen.findByText('Cuốn số 16');
  expect(screen.queryByText('Cuốn số 1')).toBeNull();
  expect(screen.getByRole('button', { name: 'Thêm sách' })).toBeTruthy();
  fireEvent.change(screen.getByLabelText('Trạng thái'), { target: { value: 'INACTIVE' } });
  await screen.findByText('Cuốn số 1');
  await waitFor(() => expect(api.getAdminBooks).toHaveBeenLastCalledWith(expect.objectContaining({ status: 'INACTIVE', page: 0, size: 15 }), expect.anything()));
  expect(screen.getAllByRole('row').length).toBe(3);
  client.clear();
});
