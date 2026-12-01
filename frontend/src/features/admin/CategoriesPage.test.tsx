// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import CategoriesPage from './CategoriesPage';

const api = vi.hoisted(() => ({ getAdminCategories: vi.fn(), saveAdminCategory: vi.fn(), deleteAdminCategory: vi.fn() }));
vi.mock('./adminApi', () => api);
const category = { id: 7, name: 'Điện ảnh', slug: 'dien-anh', bookCount: 3 };
let client: QueryClient;
beforeEach(() => { vi.resetAllMocks(); const getStyle = window.getComputedStyle; vi.spyOn(window, 'getComputedStyle').mockImplementation(element => getStyle(element)); api.getAdminCategories.mockResolvedValue({ items: [category], page: 0, size: 15, totalItems: 1, totalPages: 1 }); api.saveAdminCategory.mockResolvedValue(category); client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } }); });
afterEach(() => { cleanup(); client.clear(); vi.restoreAllMocks(); });
function page(path = '/admin/categories') { render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[path]}><CategoriesPage /></MemoryRouter></QueryClientProvider>); }

it('creates a Vietnamese slug, permits override, and refreshes category and favorite book caches', async () => {
  const invalidate = vi.spyOn(client, 'invalidateQueries');
  page(); await screen.findByText('dien-anh');
  fireEvent.click(screen.getByRole('button', { name: 'Thêm thể loại' }));
  fireEvent.change(screen.getByLabelText('Tên thể loại'), { target: { value: 'Điện ảnh' } });
  expect((screen.getByLabelText('Slug') as HTMLInputElement).value).toBe('dien-anh');
  fireEvent.change(screen.getByLabelText('Slug'), { target: { value: 'phim-hay' } });
  fireEvent.click(screen.getByRole('button', { name: 'Lưu thể loại' }));
  await waitFor(() => expect(api.saveAdminCategory).toHaveBeenCalledWith(null, { name: 'Điện ảnh', slug: 'phim-hay' }));
  await waitFor(() => expect(invalidate).toHaveBeenCalledWith({ queryKey: ['book'] }));
  for (const queryKey of [['categories'], ['admin', 'categories'], ['admin', 'catalog-options'], ['admin', 'books'], ['books'], ['cart'], ['recommendations'], ['admin', 'ai']]) expect(invalidate).toHaveBeenCalledWith({ queryKey });
});

it('keeps an existing slug when renaming and preserves the form after a rejected save', async () => {
  api.saveAdminCategory.mockRejectedValue(new Error('Tên thể loại đã tồn tại'));
  page(); fireEvent.click(await screen.findByRole('button', { name: 'Chỉnh sửa Điện ảnh' }));
  fireEvent.change(screen.getByLabelText('Tên thể loại'), { target: { value: 'Nghệ thuật' } });
  expect((screen.getByLabelText('Slug') as HTMLInputElement).value).toBe('dien-anh');
  fireEvent.click(screen.getByRole('button', { name: 'Lưu thể loại' }));
  await screen.findByRole('alert');
  expect(api.saveAdminCategory).toHaveBeenCalledWith(7, { name: 'Nghệ thuật', slug: 'dien-anh' });
  expect((screen.getByLabelText('Tên thể loại') as HTMLInputElement).value).toBe('Nghệ thuật');
});

it('requires delete confirmation and keeps the linked row visible on conflict', async () => {
  api.deleteAdminCategory.mockRejectedValue(new Error('Thể loại đang có sách'));
  page(); fireEvent.click(await screen.findByRole('button', { name: 'Xóa Điện ảnh' }));
  fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Hủy' }));
  expect(api.deleteAdminCategory).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole('button', { name: 'Xóa Điện ảnh' }));
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận xóa' }));
  expect((await screen.findByRole('alert')).textContent).toContain('đang có sách');
  expect(api.deleteAdminCategory).toHaveBeenCalledWith(7, expect.anything());
  expect(screen.getByText('dien-anh')).toBeTruthy();
});

it('returns to the previous page after deleting the final row', async () => {
  api.getAdminCategories.mockImplementation(async ({ page }: { page: number }) => ({ items: page === 1 ? [category] : [], page, size: 15, totalItems: 16, totalPages: 2 }));
  api.deleteAdminCategory.mockResolvedValue(undefined);
  page('/admin/categories?page=1');
  fireEvent.click(await screen.findByRole('button', { name: 'Xóa Điện ảnh' }));
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận xóa' }));
  expect((await screen.findByRole('status')).textContent).toBe('Đã xóa thể loại.');
  await waitFor(() => expect(api.getAdminCategories).toHaveBeenCalledWith(expect.objectContaining({ page: 0 }), expect.anything()));
});
