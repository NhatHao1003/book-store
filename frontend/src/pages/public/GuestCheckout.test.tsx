// @vitest-environment jsdom
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { Provider } from 'react-redux';
import { Link, MemoryRouter, Route, Routes } from 'react-router-dom';
import {
  AxiosError,
  CanceledError,
  type InternalAxiosRequestConfig,
} from 'axios';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { axiosClient } from '../../api/axiosClient';
import { asBook, type BookResponse, type Cart } from '../../api/contracts';
import BookCard from '../../components/book/BookCard';
import { CartProvider, useCart } from '../../hooks/useCart';
import { store } from '../../store';
import { authenticated, signedOut } from '../../store/authSlice';
import {
  bindMerge,
  GUEST_KEY,
  PENDING_KEY,
  prepareMerge,
  readGuest,
  saveGuest,
} from '../../features/cart/guestCart';
import CheckoutPage from '../account/CheckoutPage';
import AuthPage from './AuthPage';

vi.hoisted(() => {
  const values = new Map<string, string>();
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => values.set(key, value),
    removeItem: (key: string) => values.delete(key),
    clear: () => values.clear(),
  });
});

const book: BookResponse = {
  id: 1,
  title: 'Sách trong giỏ của khách',
  author: 'Tác giả',
  publisher: 'NXB Trẻ',
  category: 'Văn học',
  categoryId: 1,
  price: 150000,
  originalPrice: 200000,
  stock: 5,
  coverUrl: '',
  rating: 4.8,
  reviewCount: 3,
  description: '',
  bestseller: false,
  newRelease: false,
};

function emptyCart(): Cart {
  return {
    items: [],
    count: 0,
    subtotal: 0,
    shippingFee: 0,
    discountAmount: 0,
    total: 0,
    promotionCode: null,
    freeShippingThreshold: 300000,
  };
}

const originalAdapter = axiosClient.defaults.adapter;
let client: QueryClient;
let sessionCart: Cart;
let holdNextCartRead: boolean;
let pendingCartRead: (() => void) | undefined;
let failAuthenticatedCartRead: boolean;
let failLogin: boolean;
let mergeKeys: string[];

function response(config: InternalAxiosRequestConfig, data: unknown) {
  return {
    config,
    data: structuredClone(data),
    headers: {},
    status: 200,
    statusText: 'OK',
  };
}

function Catalog() {
  const { count } = useCart();
  return (
    <>
      <p role="status">Giỏ có {count} cuốn</p>
      <BookCard book={asBook(book)} />
      <Link to="/checkout">Thanh toán</Link>
    </>
  );
}

function renderFlow(path = '/') {
  render(
    <Provider store={store}>
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[path]}>
          <CartProvider>
            <Link to="/">Trang sách</Link>
            <Routes>
              <Route
                path="/"
                element={<Catalog />}
              />
              <Route
                path="/checkout"
                element={<CheckoutPage />}
              />
              <Route
                path="/login"
                element={<AuthPage />}
              />
            </Routes>
          </CartProvider>
        </MemoryRouter>
      </QueryClientProvider>
    </Provider>,
  );
}

beforeEach(() => {
  localStorage.clear();
  sessionCart = emptyCart();
  holdNextCartRead = false;
  pendingCartRead = undefined;
  failAuthenticatedCartRead = false;
  failLogin = false;
  mergeKeys = [];
  store.dispatch(signedOut());
  client = new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  });
  axiosClient.defaults.adapter = async (config) => {
    if (
      (config.method === 'get' && config.url === '/cart') ||
      config.url === '/cart/guest/preview'
    ) {
      if (failAuthenticatedCartRead && config.headers.Authorization) {
        throw new AxiosError(
          'Cart unavailable',
          'ERR_BAD_RESPONSE',
          config,
          undefined,
          {
            ...response(config, {
              detail: 'Chưa tải được giỏ hàng. Vui lòng thử lại.',
            }),
            status: 503,
          },
        );
      }
      if (holdNextCartRead) {
        holdNextCartRead = false;
        return new Promise((resolve, reject) => {
          pendingCartRead = () => {
            if (config.signal?.aborted) {
              reject(new CanceledError());
              return;
            }
            // A late request with the pre-login session ID can set a new,
            // empty session cookie after the server rotates the login session.
            sessionCart = emptyCart();
            resolve(response(config, sessionCart));
          };
        });
      }
      return response(config, sessionCart);
    }
    if (
      config.method === 'post' &&
      (config.url === '/cart/guest/items' || config.url === '/cart/items')
    ) {
      sessionCart = {
        ...emptyCart(),
        items: [{ book, quantity: 1, lineTotal: book.price, available: true }],
        count: 1,
        subtotal: book.price,
        shippingFee: 30000,
        total: book.price + 30000,
      };
      return response(config, sessionCart);
    }
    if (config.url === '/cart/merge') {
      mergeKeys.push(JSON.parse(config.data).mergeKey);
      if (failAuthenticatedCartRead)
        throw new AxiosError(
          'Merge unavailable',
          'ERR_BAD_RESPONSE',
          config,
          undefined,
          {
            ...response(config, {
              detail: 'Chưa tải được giỏ hàng. Vui lòng thử lại.',
            }),
            status: 503,
          },
        );
      const payload = JSON.parse(config.data);
      return response(config, {
        cart: sessionCart,
        mergeKey: payload.mergeKey,
        mergedBookCount: payload.items.length,
        skippedItems: [],
      });
    }
    if (config.method === 'post' && config.url === '/auth/login') {
      if (failLogin) {
        throw new AxiosError(
          'Invalid credentials',
          'ERR_BAD_RESPONSE',
          config,
          undefined,
          {
            ...response(config, {
              detail: 'Email hoặc mật khẩu không chính xác.',
            }),
            status: 401,
          },
        );
      }
      pendingCartRead?.();
      return response(config, {
        token: 'test-customer-token',
        user: {
          id: 1,
          fullName: 'Khách mua sách',
          email: 'customer@example.test',
          phone: '0912345678',
          address: '123 Đường kiểm thử',
          role: 'CUSTOMER',
        },
      });
    }
    throw new Error(`Unexpected request: ${config.method} ${config.url}`);
  };
});

afterEach(() => {
  cleanup();
  client.clear();
  axiosClient.defaults.adapter = originalAdapter;
  store.dispatch(signedOut());
});

describe('Guest cart through login and checkout', () => {
  it('allows login and account additions when guest storage cannot be read', async () => {
    const getItem = vi.spyOn(localStorage, 'getItem').mockImplementation(() => {
      throw new Error('access denied');
    });
    try {
      const user = userEvent.setup();
      renderFlow('/login');
      await user.type(screen.getByLabelText('Email'), 'customer@example.test');
      await user.type(screen.getByLabelText('Mật khẩu'), 'TestPass123');
      await user.click(screen.getByRole('button', { name: 'Đăng nhập' }));
      await screen.findByText('Giỏ có 0 cuốn');
      const add = screen.getByRole('button', { name: 'Thêm vào giỏ' });
      await waitFor(() =>
        expect((add as HTMLButtonElement).disabled).toBe(false),
      );
      await user.click(add);
      await screen.findByText('Giỏ có 1 cuốn');
      expect(store.getState().auth.user?.id).toBe(1);
      expect(mergeKeys).toEqual([]);
    } finally {
      getItem.mockRestore();
    }
  });

  it('allows an admin account cart with denied guest storage', async () => {
    store.dispatch(
      authenticated({
        token: 'admin-token',
        user: {
          id: 2,
          role: 'ADMIN',
          fullName: 'Admin',
          email: 'admin@example.test',
          phone: '0912345678',
          address: null,
        },
      }),
    );
    const getItem = vi.spyOn(localStorage, 'getItem').mockImplementation(() => {
      throw new Error('access denied');
    });
    try {
      renderFlow();
      await waitFor(() =>
        expect(
          client.getQueryData<Cart>(['cart', 'account:2', 'current'])?.count,
        ).toBe(0),
      );
      expect(mergeKeys).toEqual([]);
    } finally {
      getItem.mockRestore();
    }
  });

  it('preserves readable malformed storage and asks for explicit recovery', async () => {
    localStorage.setItem(GUEST_KEY, '{');
    const user = userEvent.setup();
    renderFlow('/login');
    await user.type(screen.getByLabelText('Email'), 'customer@example.test');
    await user.type(screen.getByLabelText('Mật khẩu'), 'TestPass123');
    await user.click(screen.getByRole('button', { name: 'Đăng nhập' }));
    expect((await screen.findByRole('alert')).textContent).toContain(
      'Dữ liệu giỏ khách không hợp lệ',
    );
    expect(store.getState().auth.user).toBeNull();
    expect(localStorage.getItem(GUEST_KEY)).toBe('{');
  });

  it('prunes missing preview IDs so a full snapshot can accept new books', async () => {
    saveGuest(
      Array.from({ length: 100 }, (_, i) => ({ bookId: i + 1, quantity: 1 })),
      readGuest().revision,
    );
    renderFlow();
    await waitFor(() => expect(readGuest().items).toEqual([]));
    const add = screen.getByRole('button', { name: 'Thêm vào giỏ' });
    await waitFor(() =>
      expect((add as HTMLButtonElement).disabled).toBe(false),
    );
    await userEvent.setup().click(add);
    await screen.findByText('Giỏ có 1 cuốn');
    expect(readGuest().items).toEqual([{ bookId: 1, quantity: 1 }]);
  });

  it('does not prune a snapshot already frozen for merge', async () => {
    saveGuest([{ bookId: 100, quantity: 1 }], readGuest().revision);
    const pending = prepareMerge()!;
    renderFlow();
    await waitFor(() =>
      expect(
        client.getQueryData<Cart>(['cart', 'guest', pending.revision]),
      ).toBeDefined(),
    );
    expect(readGuest().revision).toBe(pending.revision);
    expect(readGuest().items).toEqual(pending.items);
    expect(JSON.parse(localStorage.getItem(PENDING_KEY)!).mergeKey).toBe(
      pending.mergeKey,
    );
  });
  it('recovers the same owner-bound merge key after bootstrap', async () => {
    saveGuest([{ bookId: 1, quantity: 1 }], readGuest().revision);
    const pending = bindMerge(1)!;
    store.dispatch(
      authenticated({
        token: 'restored-token',
        user: {
          id: 1,
          role: 'CUSTOMER',
          fullName: 'Customer',
          email: 'customer@example.test',
          phone: '0912345678',
          address: null,
        },
      }),
    );
    renderFlow();
    await waitFor(() => expect(mergeKeys).toEqual([pending.mergeKey]));
    await waitFor(() => expect(localStorage.getItem(PENDING_KEY)).toBeNull());
    expect(localStorage.getItem(GUEST_KEY)).toBeNull();
  });

  it('skips merging for admin and keeps the guest snapshot', async () => {
    saveGuest([{ bookId: 1, quantity: 1 }], readGuest().revision);
    prepareMerge();
    store.dispatch(
      authenticated({
        token: 'admin-token',
        user: {
          id: 2,
          role: 'ADMIN',
          fullName: 'Admin',
          email: 'admin@example.test',
          phone: '0912345678',
          address: null,
        },
      }),
    );
    renderFlow();
    await waitFor(() => expect(localStorage.getItem(PENDING_KEY)).toBeNull());
    expect(readGuest().items).toEqual([{ bookId: 1, quantity: 1 }]);
    expect(mergeKeys).toEqual([]);
  });
  it.each([false, true])(
    'keeps the guest book after login (late guest cart request: %s)',
    async (lateRequest) => {
      const user = userEvent.setup();
      renderFlow();
      await waitFor(() =>
        expect(
          client
            .getQueriesData<Cart>({ queryKey: ['cart'] })
            .find(([, data]) => data)?.[1],
        ).toBeDefined(),
      );
      await user.click(screen.getByRole('button', { name: 'Thêm vào giỏ' }));
      await screen.findByText('Giỏ có 1 cuốn');

      if (lateRequest) {
        holdNextCartRead = true;
        act(() => {
          void client.invalidateQueries({ queryKey: ['cart'] });
        });
        await waitFor(() => expect(pendingCartRead).toBeDefined());
      }

      await user.click(screen.getByRole('link', { name: 'Thanh toán' }));
      await user.click(
        screen.getByRole('link', { name: 'Đăng nhập / Đăng ký' }),
      );
      await user.type(screen.getByLabelText('Email'), 'customer@example.test');
      await user.type(screen.getByLabelText('Mật khẩu'), 'TestPass123');
      await user.click(screen.getByRole('button', { name: 'Đăng nhập' }));

      expect(
        await screen.findByRole('heading', { name: 'Mang tri thức về nhà' }),
      ).toBeTruthy();
      expect(screen.getAllByText(book.title).length).toBeGreaterThan(0);
      expect(screen.queryByText('Bạn chưa chọn cuốn sách nào')).toBeNull();
      expect(
        client.getQueryData<Cart>(['cart', 'account:1', 'current'])?.count,
      ).toBe(1);
    },
  );

  it('waits for the guest preview before allowing the first add', async () => {
    holdNextCartRead = true;
    renderFlow();
    await waitFor(() => expect(pendingCartRead).toBeDefined());
    expect(
      (
        screen.getByRole('button', {
          name: 'Thêm vào giỏ',
        }) as HTMLButtonElement
      ).disabled,
    ).toBe(true);
    await act(async () => pendingCartRead?.());
    await waitFor(() =>
      expect(
        (
          screen.getByRole('button', {
            name: 'Thêm vào giỏ',
          }) as HTMLButtonElement
        ).disabled,
      ).toBe(false),
    );
  });

  it('keeps the login page and reports a failed cart reload instead of opening empty checkout', async () => {
    const user = userEvent.setup();
    renderFlow();
    await waitFor(() =>
      expect(
        client
          .getQueriesData<Cart>({ queryKey: ['cart'] })
          .find(([, data]) => data)?.[1],
      ).toBeDefined(),
    );
    await user.click(screen.getByRole('button', { name: 'Thêm vào giỏ' }));
    await screen.findByText('Giỏ có 1 cuốn');
    await user.click(screen.getByRole('link', { name: 'Thanh toán' }));
    await user.click(screen.getByRole('link', { name: 'Đăng nhập / Đăng ký' }));
    await user.type(screen.getByLabelText('Email'), 'customer@example.test');
    await user.type(screen.getByLabelText('Mật khẩu'), 'TestPass123');
    failAuthenticatedCartRead = true;
    await user.click(screen.getByRole('button', { name: 'Đăng nhập' }));

    expect((await screen.findByRole('alert')).textContent).toContain(
      'Chưa tải được giỏ hàng. Vui lòng thử lại.',
    );
    expect(
      screen.getByRole('heading', { name: 'Đăng nhập EcoBook' }),
    ).toBeTruthy();
    expect(screen.queryByText('Bạn chưa chọn cuốn sách nào')).toBeNull();
    const retryKey = JSON.parse(localStorage.getItem(PENDING_KEY)!).mergeKey;
    expect(localStorage.getItem(GUEST_KEY)).not.toBeNull();
    failAuthenticatedCartRead = false;
    await user.click(screen.getByRole('button', { name: 'Thử gộp giỏ lại' }));
    await screen.findByRole('heading', { name: 'Mang tri thức về nhà' });
    expect(mergeKeys.every((key) => key === retryKey)).toBe(true);
    expect(localStorage.getItem(PENDING_KEY)).toBeNull();
  });

  it('restores the guest preview load after a failed login so the guest can still add books', async () => {
    const user = userEvent.setup();
    holdNextCartRead = true;
    failLogin = true;
    renderFlow('/login?redirect=/checkout');
    await waitFor(() => expect(pendingCartRead).toBeDefined());
    await user.type(screen.getByLabelText('Email'), 'customer@example.test');
    await user.type(screen.getByLabelText('Mật khẩu'), 'WrongPassword');
    await user.click(screen.getByRole('button', { name: 'Đăng nhập' }));
    expect((await screen.findByRole('alert')).textContent).toContain(
      'Email hoặc mật khẩu không chính xác.',
    );

    await user.click(screen.getByRole('link', { name: 'Trang sách' }));
    const add = screen.getByRole('button', { name: 'Thêm vào giỏ' });
    await waitFor(() =>
      expect((add as HTMLButtonElement).disabled).toBe(false),
    );
    await user.click(add);
    expect(await screen.findByText('Giỏ có 1 cuốn')).toBeTruthy();
  });
});
