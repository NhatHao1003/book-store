// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import StoreStatisticsPage from './StoreStatisticsPage';
import AdminRoute from '../tracking/AdminRoute';

const state = vi.hoisted(() => ({ api: vi.fn(), auth: { token: 'test', user: { role: 'ADMIN' } } }));
vi.mock('./storeStatisticsApi', () => ({ getStoreStatistics: state.api }));
vi.mock('../../store/hooks', () => ({ useAppSelector: (select: (s: typeof state) => unknown) => select(state) }));
vi.mock('../../api/axiosClient', () => ({ apiError: () => 'Không tải được thống kê' }));

const summary = { revenue: 0, completedOrders: 0, unitsSold: 0, averageOrderValue: 0, discounts: 0, shippingFees: 0 };
const empty = { from: '2026-11-01', to: '2026-11-02', timezone: 'Asia/Bangkok', previousFrom: '2026-10-30', previousTo: '2026-10-31',
  summary, previousSummary: summary, daily: [{ day: '2026-11-01', revenue: 0, completedOrders: 0 }], topBooks: [],
  orders: { createdOrders: 0, pendingOrders: 0, confirmedOrders: 0, shippingOrders: 0, deliveredOrders: 0, cancelledOrders: 0, unpaidOrders: 0, unpaidAmount: 0 },
  payments: { paidOrders: 0, collectedAmount: 0, codAmount: 0, sepayAmount: 0 }, overduePendingOrders: 0,
  dataQuality: { undatedCompletedOrders: 0, undatedPaidOrders: 0 } };
let client: QueryClient;
beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  state.api.mockReset().mockResolvedValue(empty);
  state.auth.user.role = 'ADMIN';
});
afterEach(() => { cleanup(); client.clear(); });
function page() {
  return render(<QueryClientProvider client={client}><MemoryRouter><AdminRoute><StoreStatisticsPage /></AdminRoute></MemoryRouter></QueryClientProvider>);
}
it('shows an honest empty report and blocks customer access', async () => {
  const view = page();
  await screen.findByText('Chưa có đơn hoàn tất trong khoảng ngày này.');
  expect(screen.getByRole('heading', { name: 'Thống kê cửa hàng' })).toBeTruthy();
  expect(screen.queryByText(/NaN|Infinity/)).toBeNull();
  view.unmount(); state.api.mockClear(); state.auth.user.role = 'CUSTOMER';
  page();
  expect(screen.getByRole('alert').textContent).toContain('chỉ dành cho Admin');
  expect(state.api).not.toHaveBeenCalled();
});
it('applies custom dates and top limit, and rejects reversed dates', async () => {
  page(); await screen.findByText('Chưa có đơn hoàn tất trong khoảng ngày này.');
  fireEvent.change(screen.getByLabelText('Từ ngày'), { target: { value: '2026-11-02' } });
  fireEvent.change(screen.getByLabelText('Đến ngày'), { target: { value: '2026-11-01' } });
  await userEvent.setup().click(screen.getByRole('button', { name: 'Áp dụng / Làm mới' }));
  expect(screen.getByRole('alert').textContent).toContain('366 ngày');
  expect(state.api).toHaveBeenCalledTimes(1);
  fireEvent.change(screen.getByLabelText('Từ ngày'), { target: { value: '2026-11-01' } });
  await userEvent.setup().click(screen.getByRole('button', { name: 'Áp dụng / Làm mới' }));
  await waitFor(() => expect(state.api).toHaveBeenLastCalledWith('2026-11-01', '2026-11-01', 5, expect.anything()));
  fireEvent.change(screen.getByLabelText('Số sách hiển thị'), { target: { value: '10' } });
  await waitFor(() => expect(state.api).toHaveBeenLastCalledWith('2026-11-01', '2026-11-01', 10, expect.anything()));
});
it('shows book sales before discounts, collection amounts and missing-date warnings', async () => {
  state.api.mockResolvedValue({ ...empty,
    summary: { ...summary, revenue: 32000, completedOrders: 2, unitsSold: 4, averageOrderValue: 16000 },
    topBooks: [{ bookId: 3, title: 'Cuốn sách A', quantity: 4, orderCount: 2, grossSales: 35000, stock: 2 }],
    payments: { paidOrders: 3, collectedAmount: 62000, codAmount: 37000, sepayAmount: 25000 },
    dataQuality: { undatedCompletedOrders: 1, undatedPaidOrders: 2 } });
  page();
  const book = await screen.findByText('Cuốn sách A');
  expect(within(book.closest('tr')!).getByText(/35\.000/)).toBeTruthy();
  expect(screen.getByRole('columnheader', { name: 'Tiền hàng trước giảm' })).toBeTruthy();
  expect(screen.getByText(/62\.000/)).toBeTruthy();
  expect(screen.getByText(/1 đơn hoàn tất và 2 đơn đã thanh toán thiếu ngày/)).toBeTruthy();
  expect(screen.getAllByText('Kỳ trước bằng 0').length).toBe(4);
});
it('reports failures and retries instead of showing fabricated zeros', async () => {
  state.api.mockRejectedValueOnce(new Error('offline')).mockResolvedValue(empty);
  page();
  expect((await screen.findByRole('alert')).textContent).toContain('Không tải được thống kê');
  expect(screen.queryByText('Chưa có đơn hoàn tất trong khoảng ngày này.')).toBeNull();
  await userEvent.setup().click(screen.getByRole('button', { name: 'Thử lại' }));
  await screen.findByText('Chưa có đơn hoàn tất trong khoảng ngày này.');
});
