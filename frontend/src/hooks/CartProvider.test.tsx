// @vitest-environment jsdom
import { act, cleanup, renderHook, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { Provider } from 'react-redux';
import { message } from 'antd';
import { AxiosError, type InternalAxiosRequestConfig } from 'axios';
import type { ReactNode } from 'react';
import { store } from '../store';
import { authenticated, signedOut } from '../store/authSlice';
import { axiosClient } from '../api/axiosClient';
import type { BookResponse, Cart } from '../api/contracts';
import { CartProvider, useCart } from './useCart';
import { PENDING_KEY } from '../features/cart/guestCart';

const book = { id: 1, title: 'Sách thử', price: 100000, originalPrice: 100000, stock: 10, rating: 0, reviewCount: 0 } as BookResponse;
const initial: Cart = { items: [{ book, quantity: 1, lineTotal: 100000, available: true }], count: 1, subtotal: 100000, shippingFee: 30000, discountAmount: 0, total: 130000, promotionCode: null, freeShippingThreshold: 300000 };
const discounted: Cart = { ...initial, promotionCode: 'TEN', discountAmount: 10000, total: 120000 };
const originalAdapter = axiosClient.defaults.adapter;
let client: QueryClient;
let remote: Cart;
let validate: (config: InternalAxiosRequestConfig) => Promise<unknown>;
let cartRead: (() => Promise<Cart>) | null;
function response(config: InternalAxiosRequestConfig, data: unknown) { return { config, data, headers: {}, status: 200, statusText: 'OK' }; }
function login(id = 1, token = `token-${id}`) {
  store.dispatch(authenticated({ token, user: { id, role: 'CUSTOMER', fullName: 'Customer', email: 'reader@example.test', phone: '0912345678', address: null } }));
}
function wrapper({ children }: { children: ReactNode }) {
  return <Provider store={store}><QueryClientProvider client={client}><CartProvider>{children}</CartProvider></QueryClientProvider></Provider>;
}
beforeEach(() => {
  localStorage.clear(); login(); remote = initial; cartRead = null;
  validate = async () => ({ cart: discounted });
  client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  axiosClient.defaults.adapter = async config => {
    if (config.url === '/cart' || config.url === '/cart/guest/preview') return response(config, cartRead ? await cartRead() : remote);
    if (config.url === '/promotions/validate') return response(config, await validate(config));
    if (config.url === '/cart/promotion') return response(config, initial);
    if (config.url === '/cart/items/1') return response(config, remote);
    throw new Error(`Unexpected request ${config.url}`);
  };
});
afterEach(() => { cleanup(); client.clear(); axiosClient.defaults.adapter = originalAdapter; store.dispatch(signedOut()); vi.restoreAllMocks(); });

it('includes apply in busy state and cancels an older cart refetch', async () => {
  const { result } = renderHook(useCart, { wrapper });
  await waitFor(() => expect(result.current.cart).toBeTruthy());
  let releaseCart!: (cart: Cart) => void;
  cartRead = () => new Promise(resolve => { releaseCart = resolve; });
  let refetch!: Promise<void>;
  act(() => { refetch = client.refetchQueries({ queryKey: ['cart'] }); });
  await waitFor(() => expect(releaseCart).toBeTypeOf('function'));
  let releaseApply!: (data: unknown) => void;
  validate = () => new Promise(resolve => { releaseApply = resolve; });
  let applying!: Promise<void>;
  act(() => { applying = result.current.applyPromotion('TEN'); });
  await waitFor(() => expect(releaseApply).toBeTypeOf('function'));
  expect(result.current.busy).toBe(true);
  await act(async () => { releaseApply({ cart: discounted }); await applying; });
  await act(async () => { releaseCart(initial); await refetch; });
  expect(result.current.cart?.promotionCode).toBe('TEN');
  expect(result.current.cart?.total).toBe(120000);
});

it.each([false, true])('ignores a late apply response from an old token (error: %s)', async error => {
  const toast = vi.spyOn(message, 'error');
  const { result } = renderHook(useCart, { wrapper });
  await waitFor(() => expect(result.current.cart).toBeTruthy());
  let finish!: () => void;
  validate = config => new Promise((resolve, reject) => { finish = () => error
    ? reject(new AxiosError('expired', 'ERR_BAD_RESPONSE', config, undefined, { ...response(config, {}), status: 401 }))
    : resolve({ cart: discounted }); });
  let applying!: Promise<unknown>;
  act(() => { applying = result.current.applyPromotion('TEN').catch(() => undefined); });
  await waitFor(() => expect(finish).toBeTypeOf('function'));
  act(() => { login(1, 'renewed-token'); });
  await act(async () => { finish(); await applying; });
  expect(store.getState().auth.token).toBe('renewed-token');
  expect(result.current.cart?.promotionCode).toBeNull();
  expect(toast).not.toHaveBeenCalled();
});

it('invalidates available vouchers after a cart mutation and warns once when a code becomes invalid', async () => {
  remote = discounted;
  const warning = vi.spyOn(message, 'warning');
  const invalidate = vi.spyOn(client, 'invalidateQueries');
  const { result } = renderHook(useCart, { wrapper });
  await waitFor(() => expect(result.current.cart?.promotionCode).toBe('TEN'));
  remote = initial;
  act(() => result.current.update(1, 2));
  await waitFor(() => expect(result.current.cart?.promotionCode).toBeNull());
  await waitFor(() => expect(warning).toHaveBeenCalledTimes(1));
  expect(invalidate.mock.calls.some(([options]) => options?.queryKey?.[0] === 'available-vouchers')).toBe(true);
  await act(async () => { await result.current.refresh(); });
  expect(warning).toHaveBeenCalledTimes(1);
});

it('does not warn when the customer deliberately removes a code', async () => {
  remote = discounted;
  const warning = vi.spyOn(message, 'warning');
  const { result } = renderHook(useCart, { wrapper });
  await waitFor(() => expect(result.current.cart?.promotionCode).toBe('TEN'));
  await act(async () => { await result.current.removePromotion(); });
  await waitFor(() => expect(result.current.cart?.promotionCode).toBeNull());
  expect(warning).not.toHaveBeenCalled();
});

it('does not apply vouchers as a guest or while a guest merge is pending', async () => {
  act(() => { store.dispatch(signedOut()); });
  const call = vi.fn(async () => ({ cart: discounted })); validate = call;
  const guest = renderHook(useCart, { wrapper });
  await waitFor(() => expect(guest.result.current.cart).toBeTruthy());
  await expect(guest.result.current.applyPromotion('TEN')).rejects.toThrow();
  expect(call).not.toHaveBeenCalled();
  guest.unmount();
  localStorage.setItem(PENDING_KEY, JSON.stringify({ version: 1, revision: crypto.randomUUID(), items: [{ bookId: 1, quantity: 1 }], mergeKey: crypto.randomUUID(), accountId: 2 }));
  login(1);
  const pending = renderHook(useCart, { wrapper });
  await waitFor(() => expect(pending.result.current.mergePending).toBe(true));
  await expect(pending.result.current.applyPromotion('TEN')).rejects.toThrow();
  expect(call).not.toHaveBeenCalled();
});
