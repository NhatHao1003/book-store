// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import AnalyticsPage from './AnalyticsPage';
import AdminRoute from './AdminRoute';
import type { Analytics } from './trackingTypes';

const state = vi.hoisted(() => ({ api: vi.fn(), auth: { token: 'token' as string | null, user: { role: 'ADMIN' } as { role: string } | null, bootstrapError: false } }));
vi.mock('./analyticsApi', () => ({ getAnalytics: state.api }));
vi.mock('../../store/hooks', () => ({ useAppSelector: (select: (s: { auth: typeof state.auth }) => unknown) => select({ auth: state.auth }) }));
vi.mock('../../api/axiosClient', () => ({ apiError: () => 'Backend chưa sẵn sàng' }));

let client: QueryClient;
const empty: Analytics = { from: '2026-11-07', to: '2026-11-13', timezone: 'Asia/Bangkok',
  summary: { activeVisitors: 0, bookViews: 0, searches: 0, cartAdds: 0, ordersCreated: 0, chatMessages: 0, recommendationClicks: 0 },
  daily: [{ day: '2026-11-13', bookViews: 0, searches: 0, chatMessages: 0 }], topBooks: [], topQueries: [],
  engagement: { policyVersion: 'v1', totalScore: 0, actions: [] } };
beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  state.api.mockReset();
  state.auth = { token: 'token', user: { role: 'ADMIN' }, bootstrapError: false };
});
afterEach(() => { cleanup(); client.clear(); });
function page() {
  return render(<QueryClientProvider client={client}><MemoryRouter><AdminRoute><AnalyticsPage /></AdminRoute></MemoryRouter></QueryClientProvider>);
}
it('waits for auth bootstrap and blocks customers before loading analytics', () => {
  state.auth.user = null;
  const view = page();
  expect(screen.getByRole('status').textContent).toContain('Đang kiểm tra');
  expect(state.api).not.toHaveBeenCalled();
  view.unmount();
  state.auth.user = { role: 'CUSTOMER' };
  page();
  expect(screen.getByRole('alert').textContent).toContain('chỉ dành cho Admin');
  expect(state.api).not.toHaveBeenCalled();
});
it('shows loading and empty data and refreshes the selected date range', async () => {
  let resolve!: (data: Analytics) => void;
  state.api.mockReturnValueOnce(new Promise<Analytics>(r => { resolve = r; })).mockResolvedValue(empty);
  page();
  expect(screen.getByRole('status').textContent).toContain('Đang tải');
  resolve(empty);
  await screen.findByText('Chưa có hoạt động trong khoảng ngày này.');
  expect(screen.getByText('Chưa có lượt xem sách.')).toBeTruthy();
  const user = userEvent.setup();
  await user.click(screen.getByRole('button', { name: 'Áp dụng / Làm mới' }));
  await waitFor(() => expect(state.api).toHaveBeenCalledTimes(2));
  fireEvent.change(screen.getByLabelText('Từ ngày'), { target: { value: '2026-11-12' } });
  fireEvent.change(screen.getByLabelText('Đến ngày'), { target: { value: '2026-11-13' } });
  await user.click(screen.getByRole('button', { name: 'Áp dụng / Làm mới' }));
  await waitFor(() => expect(state.api).toHaveBeenLastCalledWith('2026-11-12', '2026-11-13'));
});
it('shows API failure and can retry', async () => {
  state.api.mockRejectedValueOnce(new Error('offline')).mockResolvedValue(empty);
  page();
  await screen.findByRole('alert');
  await userEvent.setup().click(screen.getByRole('button', { name: 'Thử lại' }));
  await screen.findByText('Chưa có hoạt động trong khoảng ngày này.');
  expect(state.api).toHaveBeenCalledTimes(2);
});
it('shows server-calculated weights, counts and score', async () => {
  state.api.mockResolvedValue({ ...empty, engagement: { policyVersion: 'v1', totalScore: 30,
    actions: [{ eventType: 'ORDER_CREATED', weight: 10, count: 3, score: 30 }] } });
  page();
  await screen.findByRole('heading', { name: 'Điểm hành vi có trọng số: 30' });
  expect(screen.getByText('ORDER_CREATED').closest('tr')?.textContent).toBe('ORDER_CREATED10330');
});
it('labels hybrid searches alongside historical keyword and semantic searches', async () => {
  state.api.mockResolvedValue({ ...empty, topQueries: [
    { query: 'Java', searchMode: 'hybrid', total: 3 },
    { query: 'Sách', searchMode: 'keyword', total: 2 },
    { query: 'Thói quen', searchMode: 'semantic', total: 1 },
  ] });
  page();
  expect(await screen.findByText('Kết hợp')).toBeTruthy();
  expect(screen.getByText('Từ khóa')).toBeTruthy();
  expect(screen.getByText('Ngữ nghĩa')).toBeTruthy();
});
