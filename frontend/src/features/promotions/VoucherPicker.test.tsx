// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import VoucherPicker from './VoucherPicker';
const state = vi.hoisted(() => ({
  auth: { token: 'token-1' as string | null, user: { id: 1, role: 'CUSTOMER' } as { id: number; role: string } | null },
  busy: false, mergePending: false, loading: false, error: null,
  apply: vi.fn(), available: vi.fn(),
  cart: { items: [{ book: { id: 1 }, quantity: 1 }], subtotal: 150000, promotionCode: 'OLD' as string | null },
}));
vi.mock('../../store/hooks', () => ({ useAppSelector: (select: (s: typeof state) => unknown) => select(state) }));
vi.mock('../../hooks/useCart', () => ({ useCart: () => ({ ...state, applyPromotion: state.apply }) }));
vi.mock('./promotionApi', () => ({ getAvailableVouchers: state.available }));
const voucher = { id: 1, code: 'TEN', name: 'Ưu đãi đọc sách', discountType: 'PERCENT', discountValue: 10, minOrderValue: 100000, maxDiscountAmount: 50000, endAt: '2026-12-01T02:00:00Z', eligible: true, reasonCode: null, missingAmount: 0, discountAmount: 15000 };
let client: QueryClient;
let close: ReturnType<typeof vi.fn>;
beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } }); close = vi.fn();
  state.auth = { token: 'token-1', user: { id: 1, role: 'CUSTOMER' } };
  state.busy = false; state.mergePending = false; state.cart.promotionCode = 'OLD';
  state.apply.mockReset().mockResolvedValue(undefined); state.available.mockReset().mockResolvedValue([voucher]);
});
afterEach(() => { cleanup(); client.clear(); });
function page(open = true) {
  const tree = (opened: boolean) => <QueryClientProvider client={client}><VoucherPicker open={opened} onClose={close} /></QueryClientProvider>;
  const result = render(tree(open));
  return { ...result, redraw: (opened = true) => result.rerender(tree(opened)) };
}

it('selects an eligible voucher using the server API flow and closes on success', async () => {
  page();
  const button = await screen.findByRole('button', { name: 'Chọn TEN' });
  button.focus();
  await userEvent.setup().keyboard('{Enter}');
  expect(state.apply).toHaveBeenCalledWith('TEN');
  await waitFor(() => expect(close).toHaveBeenCalledTimes(1));
  expect(state.available.mock.calls[0][0]).toBe('token-1');
});

it('shows minimum, cap and reason text and disables an ineligible voucher', async () => {
  state.available.mockResolvedValue([{ ...voucher, eligible: false, reasonCode: 'MIN_ORDER_NOT_MET', missingAmount: 50000, discountAmount: 0 },
    { ...voucher, id: 2, code: 'OUT', eligible: false, reasonCode: 'USAGE_LIMIT_REACHED', discountAmount: 0 }]);
  page();
  expect(await screen.findByText(/Mua thêm 50\.000\s*₫ để áp dụng/)).toBeTruthy();
  expect((screen.getByRole('button', { name: 'Chọn TEN' }) as HTMLButtonElement).disabled).toBe(true);
  expect(screen.getAllByText(/Giảm 10%/)).toHaveLength(2);
  expect(screen.getAllByText(/Tối đa/)).toHaveLength(2);
  expect(screen.getByText('Voucher đã hết lượt')).toBeTruthy();
  expect((screen.getByRole('button', { name: 'Chọn OUT' }) as HTMLButtonElement).disabled).toBe(true);
  expect(state.apply).not.toHaveBeenCalled();
});

it('shows a loading state and supports closing with Escape', async () => {
  state.available.mockImplementation(() => new Promise(() => {}));
  page();
  expect(screen.getByRole('status').textContent).toBe('Đang tải voucher…');
  fireEvent.keyDown(screen.getByRole('dialog'), { key: 'Escape', code: 'Escape', keyCode: 27 });
  await waitFor(() => expect(close).toHaveBeenCalledTimes(1));
});

it('preserves the selection and refetches eligibility on an apply error', async () => {
  state.apply.mockRejectedValue(new Error('Voucher đã hết lượt'));
  page();
  await userEvent.setup().click(await screen.findByRole('button', { name: 'Chọn TEN' }));
  expect(await screen.findByRole('alert')).toHaveProperty('textContent', 'Voucher đã hết lượt');
  expect(state.cart.promotionCode).toBe('OLD');
  expect(close).not.toHaveBeenCalled();
  await waitFor(() => expect(state.available.mock.calls.length).toBeGreaterThanOrEqual(2));
});

it('renders fixed legacy vouchers as money and marks the selected code', async () => {
  state.available.mockResolvedValue([{ ...voucher, code: 'OLD', discountType: 'FIXED', discountValue: 50000, maxDiscountAmount: null }]);
  page();
  expect(await screen.findByText(/Giảm 50\.000\s*₫/)).toBeTruthy();
  expect(screen.getByText('Đang áp dụng')).toBeTruthy();
});

it.each(['guest', 'admin', 'merge'])('does not load vouchers for %s', async mode => {
  if (mode === 'guest') { state.auth.user = null; state.auth.token = null; }
  if (mode === 'admin') state.auth.user!.role = 'ADMIN';
  if (mode === 'merge') state.mergePending = true;
  page();
  expect(state.available).not.toHaveBeenCalled();
});

it('shows query errors with retry and an empty state', async () => {
  state.available.mockRejectedValueOnce(new Error('Mất kết nối')).mockResolvedValue([]);
  page();
  expect(await screen.findByText('Mất kết nối')).toBeTruthy();
  await userEvent.setup().click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(await screen.findByText('Chưa có voucher khả dụng')).toBeTruthy();
});

it('does not close a different account modal after an old apply completes', async () => {
  let finish!: () => void;
  state.apply.mockImplementation(() => new Promise<void>(resolve => { finish = resolve; }));
  const view = page();
  await userEvent.setup().click(await screen.findByRole('button', { name: 'Chọn TEN' }));
  state.auth = { token: 'token-2', user: { id: 2, role: 'CUSTOMER' } };
  view.redraw();
  await act(async () => { finish(); });
  expect(close).not.toHaveBeenCalled();
});
