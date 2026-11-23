// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, fireEvent } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import OrderDetail from './OrderDetail';
import type { OrderStatus } from './adminTypes';
const api = vi.hoisted(() => ({ transitionOrder: vi.fn() }));
vi.mock('./adminApi', () => api);
afterEach(cleanup);
it('keeps delivered historical orders read only and accepts unknown historical actors', () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><MemoryRouter><OrderDetail order={{ order: { id: 1, code: 'ORD-OLD', receiverName: 'Khách cũ', total: 100000, status: 'DELIVERED', paymentStatus: 'PAID', paymentMethod: 'COD', createdAt: '2026-11-20T00:00:00Z', count: 1, subtotal: 100000, discountAmount: 0, shippingFee: 0, items: [] }, email: 'old@example.test', receiverPhone: '0901234567', shippingAddress: 'Địa chỉ mẫu', note: null, history: [{ status: 'DELIVERED', changedBy: null, changedByName: null, changedAt: '2026-11-20T00:00:00Z', note: null }] }} onChanged={() => {}} onClose={() => {}} /></MemoryRouter></QueryClientProvider>);
  expect(screen.getByText(/Dữ liệu lịch sử/)).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'Hủy đơn' })).toBeNull();
  expect(api.transitionOrder).not.toHaveBeenCalled(); client.clear();
});
it('removes cancellation actions when a conflict refetch shows the order has shipped', async () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const page = (status: OrderStatus) => <QueryClientProvider client={client}><OrderDetail order={{
    order: { id: 2, code: 'ORD-RACE', receiverName: 'Khách hàng', total: 100000, status, paymentStatus: 'UNPAID', paymentMethod: 'COD', createdAt: '2026-11-20T00:00:00Z', count: 1, subtotal: 100000, discountAmount: 0, shippingFee: 0, items: [] },
    email: 'buyer@example.test', receiverPhone: '0901234567', shippingAddress: 'Địa chỉ mẫu', note: null, history: [],
  }} onChanged={() => {}} onClose={() => {}} /></QueryClientProvider>;
  const view = render(page('CONFIRMED'));
  fireEvent.click(await screen.findByRole('button', { name: 'Hủy đơn' }));
  expect(screen.getByRole('button', { name: 'Xác nhận hủy đơn' })).toBeTruthy();
  view.rerender(page('SHIPPING'));
  expect(screen.queryByRole('button', { name: 'Xác nhận hủy đơn' })).toBeNull();
  expect(screen.queryByLabelText('Lý do hủy')).toBeNull();client.clear();
});
