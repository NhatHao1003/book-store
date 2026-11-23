// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import BooksPage from './BooksPage';

const api = vi.hoisted(() => ({ getAdminBooks: vi.fn(), getCatalogOptions: vi.fn(), getAdminBook: vi.fn(), saveAdminBook: vi.fn() }));
vi.mock('./adminApi', () => api);
afterEach(cleanup);
it('loads books, filters by status and keeps inactive books editable', async () => {
  api.getAdminBooks.mockResolvedValue({ items: [{ id: 1, title: 'Sách đã ngừng bán', author: 'Tác giả', category: 'Văn học', price: 100000, stock: 3, status: 'INACTIVE', version: 1 }], page: 0, size: 20, totalItems: 1, totalPages: 1 });
  api.getCatalogOptions.mockResolvedValue({ categories: [], authors: [], publishers: [] });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><MemoryRouter><BooksPage /></MemoryRouter></QueryClientProvider>);
  await screen.findByText('Sách đã ngừng bán');
  expect(screen.getByRole('button', { name: /Chỉnh sửa/ })).toBeTruthy();
  fireEvent.change(screen.getByLabelText('Trạng thái'), { target: { value: 'INACTIVE' } });
  await waitFor(() => expect(api.getAdminBooks).toHaveBeenLastCalledWith(expect.objectContaining({ status: 'INACTIVE', page: 0 }), expect.anything()));
  client.clear();
});
