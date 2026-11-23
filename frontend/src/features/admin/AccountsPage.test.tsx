// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import AccountsPage from './AccountsPage';
const api = vi.hoisted(() => ({ getAdminAccounts: vi.fn(), setAccountStatus: vi.fn() }));
vi.mock('./adminApi', () => api);
afterEach(cleanup);
it('requires confirmation before locking a customer and never offers role changes', async () => {
  api.getAdminAccounts.mockResolvedValue({ items: [{ id: 7, fullName: 'Khách hàng mẫu', email: 'customer@example.test', phone: '0901234567', status: 'ACTIVE' }], page: 0, size: 20, totalPages: 1, totalItems: 1 });
  api.setAccountStatus.mockResolvedValue({});
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><MemoryRouter><AccountsPage /></MemoryRouter></QueryClientProvider>);
  fireEvent.click(await screen.findByRole('button', { name: 'Khóa tài khoản' }));
  expect(api.setAccountStatus).not.toHaveBeenCalled();
  expect(screen.queryByText('Đổi quyền')).toBeNull();
  fireEvent.click(await screen.findByRole('button', { name: 'Xác nhận khóa' }));
  await waitFor(() => expect(api.setAccountStatus).toHaveBeenCalledWith(7, 'BLOCKED')); client.clear();
});
