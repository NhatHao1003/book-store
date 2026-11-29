// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import AdminLayout from './AdminLayout';
import AdminRoute from '../tracking/AdminRoute';
const state = vi.hoisted(() => ({ auth: { token: 'test', user: { role: 'ADMIN', fullName: 'Quản trị' }, bootstrapError: false } }));
const client = vi.hoisted(() => ({
  cancelQueries: vi.fn().mockResolvedValue(undefined),
  removeQueries: vi.fn(),
  resetQueries: vi.fn(),
  post: vi.fn(),
}));
vi.mock('../../store/hooks', () => ({ useAppSelector: (fn: (s: typeof state) => unknown) => fn(state), useAppDispatch: () => vi.fn() }));
vi.mock('../../components/layout/Header', () => ({ Logo: () => <span>EcoBook</span> }));
vi.mock('@tanstack/react-query', () => ({ useQueryClient: () => client }));
vi.mock('../../api/axiosClient', () => ({ axiosClient: { post: client.post }, apiError: () => 'Không thể đăng xuất' }));
afterEach(cleanup);
beforeEach(() => {
  vi.clearAllMocks();
  client.cancelQueries.mockResolvedValue(undefined);
  client.post.mockResolvedValue({});
});
it('shows admin navigation and preserves route guard', () => {
  const view = render(<MemoryRouter initialEntries={['/admin/books']}><Routes><Route path="/admin" element={<AdminRoute><AdminLayout /></AdminRoute>}><Route path="books" element={<p>Nội dung sách</p>} /></Route></Routes></MemoryRouter>);
  expect(screen.getByRole('link', { name: /Tích hợp AI/ })).toBeTruthy();
  expect(screen.getByRole('link', { name: 'Thể loại' }).getAttribute('href')).toBe('/admin/categories');
  expect(screen.getByRole('link', { name: 'Khuyến mãi' }).getAttribute('href')).toBe('/admin/promotions');
  expect(screen.getByRole('link', { name: 'Thống kê cửa hàng' }).getAttribute('href')).toBe('/admin/statistics');
  expect(screen.getByRole('link', { name: 'Thống kê hành vi' }).getAttribute('href')).toBe('/admin/analytics');
  expect(screen.getByText('Nội dung sách')).toBeTruthy(); view.unmount();
  state.auth.user.role = 'CUSTOMER';
  render(<MemoryRouter><AdminRoute><AdminLayout /></AdminRoute></MemoryRouter>);
  expect(screen.getByRole('alert').textContent).toContain('chỉ dành cho Admin');
  expect(screen.queryByRole('link', { name: /Tích hợp AI/ })).toBeNull(); state.auth.user.role = 'ADMIN';
});

it('cancels and removes recommendation cache only after logout succeeds', async () => {
  const user = userEvent.setup();
  render(<MemoryRouter><AdminLayout /></MemoryRouter>);
  await user.click(screen.getByRole('button', { name: 'Đăng xuất' }));
  await waitFor(() => expect(client.removeQueries).toHaveBeenCalledWith({ queryKey: ['recommendations'] }));
  expect(client.cancelQueries).toHaveBeenCalledWith({ queryKey: ['recommendations'] });

  cleanup();
  vi.clearAllMocks();
  client.post.mockRejectedValue(new Error('offline'));
  render(<MemoryRouter><AdminLayout /></MemoryRouter>);
  await user.click(screen.getByRole('button', { name: 'Đăng xuất' }));
  expect((await screen.findByRole('alert')).textContent).toContain('Không thể đăng xuất');
  expect(client.cancelQueries).toHaveBeenCalledWith({ queryKey: ['cart'] });
  expect(client.cancelQueries).not.toHaveBeenCalledWith({ queryKey: ['recommendations'] });
  expect(client.removeQueries).not.toHaveBeenCalled();
});
