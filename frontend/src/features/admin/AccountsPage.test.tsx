// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import AccountsPage from './AccountsPage';
const api = vi.hoisted(() => ({ getAdminAccounts: vi.fn(), setAccountStatus: vi.fn(), deleteAdminAccount: vi.fn() }));
vi.mock('./adminApi', () => api);
const customer = { id: 7, fullName: 'Khách hàng mẫu', email: 'customer@example.test', phone: '0901234567', status: 'ACTIVE' as const };
beforeEach(() => { vi.resetAllMocks(); const getStyle = window.getComputedStyle; vi.spyOn(window, 'getComputedStyle').mockImplementation(element => getStyle(element)); });
afterEach(() => { cleanup(); vi.restoreAllMocks(); });
it('requires confirmation before locking a customer and never offers role changes', async () => {
  api.getAdminAccounts.mockResolvedValue({ items: [customer], page: 0, size: 15, totalPages: 1, totalItems: 1 });
  api.setAccountStatus.mockResolvedValue({});
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><MemoryRouter><AccountsPage /></MemoryRouter></QueryClientProvider>);
  fireEvent.click(await screen.findByRole('button', { name: 'Khóa tài khoản' }));
  expect(api.setAccountStatus).not.toHaveBeenCalled();
  expect(screen.queryByText('Đổi quyền')).toBeNull();
  fireEvent.click(await screen.findByRole('button', { name: 'Xác nhận khóa' }));
  await waitFor(() => expect(api.setAccountStatus).toHaveBeenCalledWith(7, 'BLOCKED')); client.clear();
});

it('requires confirmation before deleting an account, preserves row on conflict, and steps back on final row', async () => {
  api.getAdminAccounts.mockResolvedValue({ items: [customer], page: 0, size: 15, totalPages: 1, totalItems: 1 });
  api.deleteAdminAccount.mockRejectedValueOnce(new Error('Không thể xóa tài khoản vì còn lịch sử tương tác.'));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  render(<QueryClientProvider client={client}><MemoryRouter><AccountsPage /></MemoryRouter></QueryClientProvider>);

  fireEvent.click(await screen.findByRole('button', { name: 'Xóa Khách hàng mẫu' }));
  expect(api.deleteAdminAccount).not.toHaveBeenCalled();
  fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Hủy' }));
  expect(api.deleteAdminAccount).not.toHaveBeenCalled();

  fireEvent.click(screen.getByRole('button', { name: 'Xóa Khách hàng mẫu' }));
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận xóa' }));
  expect((await screen.findByRole('alert')).textContent).toContain('lịch sử tương tác');
  expect(api.deleteAdminAccount).toHaveBeenCalledWith(7, expect.anything());
  expect(screen.getByText('customer@example.test')).toBeTruthy();

  cleanup();
  api.getAdminAccounts.mockImplementation(async ({ page }: { page: number }) => ({ items: page === 1 ? [customer] : [], page, size: 15, totalItems: 16, totalPages: 2 }));
  api.deleteAdminAccount.mockResolvedValue(undefined);
  render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/admin/accounts?page=1']}><AccountsPage /></MemoryRouter></QueryClientProvider>);
  fireEvent.click(await screen.findByRole('button', { name: 'Xóa Khách hàng mẫu' }));
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận xóa' }));
  expect((await screen.findByRole('status')).textContent).toBe('Đã xóa tài khoản.');
  await waitFor(() => expect(api.getAdminAccounts).toHaveBeenCalledWith(expect.objectContaining({ page: 0 }), expect.anything()));
  client.clear();
});
