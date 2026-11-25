// @vitest-environment jsdom
import { afterEach, expect, it } from 'vitest';
import { AxiosError } from 'axios';
import { axiosClient } from './axiosClient';
import { store } from '../store';
import { authenticated, signedOut } from '../store/authSlice';

const originalAdapter = axiosClient.defaults.adapter;
const login = (id: number) =>
  store.dispatch(
    authenticated({
      token: `token-${id}`,
      user: {
        id,
        role: 'CUSTOMER',
        fullName: 'Customer',
        email: 'customer@example.test',
        phone: '0912345678',
        address: null,
      },
    }),
  );
afterEach(() => {
  axiosClient.defaults.adapter = originalAdapter;
  store.dispatch(signedOut());
});

it('keeps an account request pinned when auth changes before the interceptor runs', async () => {
  const sent: unknown[] = [];
  axiosClient.defaults.adapter = async (config) => {
    sent.push(config.headers.get('Authorization'));
    return { config, data: {}, headers: {}, status: 200, statusText: 'OK' };
  };
  login(1);
  const request = axiosClient.post(
    '/cart/items',
    { bookId: 1, quantity: 1 },
    { headers: { Authorization: 'Bearer token-1' } },
  );
  login(2);
  await request;
  expect(sent).toEqual(['Bearer token-1']);
  expect(store.getState().auth.user?.id).toBe(2);
});

it('keeps an explicitly anonymous guest request anonymous after login', async () => {
  let sent: unknown;
  axiosClient.defaults.adapter = async (config) => {
    sent = config.headers.get('Authorization');
    return { config, data: {}, headers: {}, status: 200, statusText: 'OK' };
  };
  store.dispatch(signedOut());
  const request = axiosClient.post(
    '/cart/guest/items',
    { items: [], bookId: 1, quantity: 1 },
    { headers: { Authorization: false } },
  );
  login(2);
  await request;
  expect(sent).toBe(false);
});

it('does not sign out the new owner when a pinned old request returns 401', async () => {
  axiosClient.defaults.adapter = async (config) => {
    throw new AxiosError('expired', 'ERR_BAD_RESPONSE', config, undefined, {
      config,
      data: {},
      headers: {},
      status: 401,
      statusText: 'Unauthorized',
    });
  };
  login(1);
  const request = axiosClient.post(
    '/cart/merge',
    { mergeKey: crypto.randomUUID(), items: [] },
    { headers: { Authorization: 'Bearer token-1' } },
  );
  login(2);
  await expect(request).rejects.toThrow();
  expect(store.getState().auth.user?.id).toBe(2);
});
