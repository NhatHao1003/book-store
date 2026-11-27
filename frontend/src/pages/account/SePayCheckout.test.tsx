// @vitest-environment jsdom
import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { axiosClient } from '../../api/axiosClient';
import CheckoutPage from './CheckoutPage';
import CheckoutSuccessPage from './CheckoutSuccessPage';

const state = vi.hoisted(() => ({
  mergePending: false,
  busy: false,
  promotionCode: null as string | null,
  auth: { token: 'token-a', user: { id: 7, role: 'CUSTOMER', fullName: 'Customer',
    phone: '0901234567', email: 'buyer@example.test', address: '123 Test Street' } },
  refresh: vi.fn().mockResolvedValue(undefined),
}));
vi.mock('../../store/hooks', () => ({ useAppSelector: (select: (s: typeof state) => unknown) => select(state) }));
vi.mock('../../hooks/useCart', () => ({ useCart: () => ({
  items: [{ book: { id: 1, title: 'Book', price: 100000 }, quantity: 1 }],
  count: 1, cart: { shippingFee: 30000, promotionCode: state.promotionCode }, refresh: state.refresh, busy: state.busy,
  loading: false, error: null, mergePending: state.mergePending,
}) }));
vi.mock('../../components/cart/OrderSummary', () => ({ default: () =>
  <button type="submit" form="checkout-form">Đặt hàng</button> }));
vi.mock('../../components/book/BookCover', () => ({ default: () => null }));

const receipt = { id: 42, code: 'ORD-42', receiverName: 'Customer', count: 1, total: 130000,
  subtotal: 100000, shippingFee: 30000, discountAmount: 0, createdAt: '2026-11-26T07:00:00Z',
  receiverPhone: '0901234567', shippingAddress: '123 Test Street', items: [],
  status: 'PENDING', paymentMethod: 'SEPAY', paymentStatus: 'UNPAID' };
const transferInfo = { qrUrl: 'https://vietqr.app/img?des=ECO42', transferContent: 'ECO42', amount: 130000,
  accountNumber: '96247ECOBOOK', accountName: 'ECO BOOK', bankCode: 'BIDV' };
let client: QueryClient;
function show(path = '/checkout/success?order=42&payment=success') {
  client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[path]}>
    <Routes><Route path="/checkout" element={<CheckoutPage />} />
      <Route path="/checkout/success" element={<CheckoutSuccessPage />} /></Routes>
  </MemoryRouter></QueryClientProvider>);
}
beforeEach(() => {
  sessionStorage.clear(); state.refresh.mockReset().mockResolvedValue(undefined); state.auth.token = 'token-a'; state.mergePending = false; state.busy = false; state.promotionCode = null;
});
afterEach(() => { cleanup(); client?.clear(); vi.useRealTimers(); vi.restoreAllMocks(); });

it('shows server QR and unpaid state even if the URL says success', async () => {
  vi.spyOn(axiosClient, 'get').mockImplementation(async (path) => ({ data: String(path).endsWith('sepay-payment')
    ? transferInfo : receipt }));
  show();
  expect(await screen.findByAltText('Mã QR chuyển khoản')).toBeTruthy();
  expect(screen.getByText('ECO42')).toBeTruthy();
  expect(screen.getByText(/SePay · Chưa thanh toán/)).toBeTruthy();
  const details = screen.getByRole('region', { name: 'Thông tin đơn hàng' });
  expect(within(details).getByText('123 Test Street')).toBeTruthy();
  expect(within(details).getByText('0901234567')).toBeTruthy();
  expect(within(screen.getByRole('region', { name: 'Thanh toán' })).getByAltText('Mã QR chuyển khoản')).toBeTruthy();
  const bankLink = new URL((screen.getByRole('link', { name: 'Mở BIDV SmartBanking' }) as HTMLAnchorElement).href);
  expect(bankLink.origin).toBe('https://dl.vietqr.io');
  expect(bankLink.pathname).toBe('/pay');
  expect(bankLink.searchParams.get('app')).toBe('bidv');
  expect(bankLink.searchParams.get('ba')).toBe('96247ECOBOOK@bidv');
  expect(bankLink.searchParams.get('am')).toBe('130000');
  expect(bankLink.searchParams.get('tn')).toBe('ECO42');
  expect(bankLink.searchParams.get('bn')).toBe('ECO BOOK');
  const returnUrl = new URL(bankLink.searchParams.get('url')!);
  expect(returnUrl.origin).toBe(window.location.origin);
  expect(returnUrl.pathname + returnUrl.search).toBe('/checkout/success?order=42');
});

it.each([
  { paymentMethod: 'SEPAY', paymentStatus: 'PAID', status: 'PENDING', label: /SePay · Đã thanh toán/ },
  { paymentMethod: 'COD', paymentStatus: 'UNPAID', status: 'PENDING', label: /COD · Chưa thanh toán/ },
  { paymentMethod: 'SEPAY', paymentStatus: 'UNPAID', status: 'CANCELLED', label: /SePay · Chưa thanh toán/ },
])('does not show QR for $paymentMethod / $paymentStatus / $status', async ({ label, ...state }) => {
  const get = vi.spyOn(axiosClient, 'get').mockResolvedValue({ data: { ...receipt, ...state } });
  show();
  expect(await screen.findByText(label)).toBeTruthy();
  expect(screen.queryByAltText('Mã QR chuyển khoản')).toBeNull();
  expect(screen.queryByRole('link', { name: 'Mở BIDV SmartBanking' })).toBeNull();
  expect(get.mock.calls.some(([path]) => String(path).endsWith('sepay-payment'))).toBe(false);
});

it('submits SEPAY and keeps the created order when cart refresh fails', async () => {
  const post = vi.spyOn(axiosClient, 'post').mockResolvedValue({ data: receipt });
  vi.spyOn(axiosClient, 'get').mockImplementation(async (path) => ({ data: String(path).endsWith('sepay-payment')
    ? transferInfo : receipt }));
  state.refresh.mockRejectedValue(new Error('cart unavailable'));
  show('/checkout');
  const user = userEvent.setup();
  await user.click(screen.getByRole('radio', { name: /Chuyển khoản SePay/ }));
  await user.click(screen.getByRole('checkbox'));
  await user.click(screen.getByRole('button', { name: 'Đặt hàng' }));
  await waitFor(() => expect(post).toHaveBeenCalledTimes(1));
  expect(post.mock.calls[0][1]).toMatchObject({ paymentMethod: 'SEPAY' });
  expect(await screen.findByText('ORD-42')).toBeTruthy();
});

it('retries a restored request with the same key and payload after a lost response', async () => {
  const key = '7f681c63-b9d3-4a5e-bc38-0866a3915b23';
  sessionStorage.setItem('ecobook-checkout:7', JSON.stringify({ key, form: {
    fullName: 'Customer', phone: '0901234567', email: 'buyer@example.test', address: '123 Test Street',
    note: '', consent: true, paymentMethod: 'SEPAY',
  }, promotionCode: null }));
  const post = vi.spyOn(axiosClient, 'post').mockResolvedValue({ data: { ...receipt, paymentStatus: 'PAID' } });
  vi.spyOn(axiosClient, 'get').mockResolvedValue({ data: { ...receipt, paymentStatus: 'PAID' } });
  show('/checkout');
  await userEvent.setup().click(await screen.findByRole('button', { name: 'Thử lại yêu cầu đặt hàng' }));
  expect(await screen.findByText('ORD-42')).toBeTruthy();
  expect(post.mock.calls[0][2]?.headers).toMatchObject({ 'Idempotency-Key': key, Authorization: 'Bearer token-a' });
  expect(post.mock.calls[0][1]).toMatchObject({ paymentMethod: 'SEPAY', promotionCode: null });
  expect(post.mock.calls[0][0]).toBe('/orders?recoverOnly=true');
  expect(sessionStorage.getItem('ecobook-checkout:7')).toBeNull();
});

it('hides QR when the server confirms payment and stops polling', async () => {
  vi.useFakeTimers();
  let paid = false;
  const get = vi.spyOn(axiosClient, 'get').mockImplementation(async (path) => ({ data: String(path).endsWith('sepay-payment')
    ? transferInfo
    : { ...receipt, paymentStatus: paid ? 'PAID' : 'UNPAID' } }));
  show();
  await act(async () => { await vi.advanceTimersByTimeAsync(100); });
  expect(screen.getByAltText('Mã QR chuyển khoản')).toBeTruthy();
  paid = true;
  await act(async () => { await vi.advanceTimersByTimeAsync(3100); });
  expect(screen.queryByAltText('Mã QR chuyển khoản')).toBeNull();
  expect(screen.getByText(/SePay · Đã thanh toán/)).toBeTruthy();
  const calls = get.mock.calls.length;
  await act(async () => { await vi.advanceTimersByTimeAsync(10000); });
  expect(get.mock.calls.length).toBe(calls);
});

it('allows editing after a definitively rejected checkout', async () => {
  vi.spyOn(axiosClient, 'post').mockRejectedValue({ isAxiosError: true,
    response: { status: 400, data: { code: 'EMPTY_CART', detail: 'Cart changed' } } });
  show('/checkout');
  const user = userEvent.setup();
  await user.click(screen.getByRole('checkbox'));
  await user.click(screen.getByRole('button', { name: 'Đặt hàng' }));
  await waitFor(() => expect(screen.getByRole('button', { name: 'Đặt hàng' })).toBeTruthy());
  expect(sessionStorage.getItem('ecobook-checkout:7')).toBeNull();
});

it('refreshes a rejected voucher and requires confirmation with a new request key', async () => {
  state.promotionCode = 'TEN';
  state.refresh.mockImplementation(async () => { state.promotionCode = null; });
  const post = vi.spyOn(axiosClient, 'post').mockRejectedValueOnce({ isAxiosError: true,
    response: { status: 400, data: { code: 'INVALID_PROMOTION', detail: 'Voucher đã hết hạn' } } }).mockResolvedValue({ data: receipt });
  vi.spyOn(axiosClient, 'get').mockResolvedValue({ data: receipt });
  show('/checkout');
  const user = userEvent.setup();
  await user.click(screen.getByRole('checkbox'));
  await user.click(screen.getByRole('button', { name: 'Đặt hàng' }));
  await waitFor(() => expect(state.refresh).toHaveBeenCalled());
  expect((screen.getByRole('checkbox') as HTMLInputElement).checked).toBe(false);
  expect(screen.getByDisplayValue('123 Test Street')).toBeTruthy();
  await user.click(screen.getByRole('checkbox'));
  await user.click(screen.getByRole('button', { name: 'Đặt hàng' }));
  await waitFor(() => expect(post).toHaveBeenCalledTimes(2));
  expect(post.mock.calls[0][1]).toMatchObject({ promotionCode: 'TEN' });
  expect(post.mock.calls[1][1]).toMatchObject({ promotionCode: null });
  expect(post.mock.calls[1][2]?.headers?.['Idempotency-Key']).not.toBe(post.mock.calls[0][2]?.headers?.['Idempotency-Key']);
});

it('blocks form submission while the cart is applying a voucher', async () => {
  state.busy = true;
  const post = vi.spyOn(axiosClient, 'post');
  show('/checkout');
  const user = userEvent.setup();
  await user.click(screen.getByRole('checkbox'));
  await user.click(screen.getByRole('button', { name: 'Đặt hàng' }));
  expect(post).not.toHaveBeenCalled();
});

it('does not replay checkout while guest cart merge is pending', async () => {
  sessionStorage.setItem('ecobook-checkout:7', JSON.stringify({
    key: '7f681c63-b9d3-4a5e-bc38-0866a3915b23', form: {
      fullName: 'Customer', phone: '0901234567', email: 'buyer@example.test', address: '123 Test Street',
      note: '', consent: true, paymentMethod: 'SEPAY',
    }, promotionCode: null,
  }));
  state.mergePending = true;
  const post = vi.spyOn(axiosClient, 'post');
  show('/checkout');
  const retry = await screen.findByRole('button', { name: 'Thử lại yêu cầu đặt hàng' });
  expect(retry.hasAttribute('disabled')).toBe(true);
  await userEvent.setup().click(retry);
  expect(post).not.toHaveBeenCalled();
});

it('hides a cached QR after its API reports payments disabled', async () => {
  let disabled = false;
  vi.spyOn(axiosClient, 'get').mockImplementation(async (path) => {
    if (String(path).endsWith('sepay-payment')) {
      if (disabled) throw { isAxiosError: true,
        response: { status: 503, data: { code: 'SEPAY_DISABLED', detail: 'Payments paused' } } };
      return { data: transferInfo };
    }
    return { data: receipt };
  });
  show();
  expect(await screen.findByAltText('Mã QR chuyển khoản')).toBeTruthy();
  disabled = true;
  await act(async () => { await client.refetchQueries({ queryKey: ['sepay-payment'] }); });
  expect(await screen.findByText('Payments paused')).toBeTruthy();
  expect(screen.queryByAltText('Mã QR chuyển khoản')).toBeNull();
  expect(screen.queryByRole('link', { name: 'Mở BIDV SmartBanking' })).toBeNull();
});

it('asks to confirm the current cart when a recovered request never created an order', async () => {
  sessionStorage.setItem('ecobook-checkout:7', JSON.stringify({
    key: '7f681c63-b9d3-4a5e-bc38-0866a3915b23', form: {
      fullName: 'Customer', phone: '0901234567', email: 'buyer@example.test', address: '123 Test Street',
      note: '', consent: true, paymentMethod: 'SEPAY',
    }, promotionCode: null,
  }));
  vi.spyOn(axiosClient, 'post').mockRejectedValue({ isAxiosError: true,
    response: { status: 409, data: { code: 'CHECKOUT_RECONFIRM_REQUIRED', detail: 'Confirm current cart' } } });
  show('/checkout');
  await userEvent.setup().click(await screen.findByRole('button', { name: 'Thử lại yêu cầu đặt hàng' }));
  expect(await screen.findByRole('button', { name: 'Đặt hàng' })).toBeTruthy();
  expect((screen.getByRole('checkbox') as HTMLInputElement).checked).toBe(false);
  expect(state.refresh).toHaveBeenCalled();
  expect(sessionStorage.getItem('ecobook-checkout:7')).toBeNull();
});
