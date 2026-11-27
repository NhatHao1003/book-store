import {
  createContext,
  useContext,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { message } from 'antd';
import { axiosClient, apiError } from '../api/axiosClient';
import { asBook, type Cart, type CartMergeResponse } from '../api/contracts';
import type { Book } from '../types/book';
import type { Account } from '../store/authSlice';
import { useAppSelector } from '../store/hooks';
import { store } from '../store';
import {
  bindMerge,
  discardGuest,
  finishMerge,
  GuestStorageUnavailable,
  prepareMerge,
  readGuest,
  readPending,
  saveGuest,
  skipAdminMerge,
  type GuestItem,
} from '../features/cart/guestCart';

function cartHeaders(owner: string, token: string | null) {
  const auth = store.getState().auth;
  const current = auth.token ? `account:${auth.user?.id}` : 'guest';
  if (current !== owner || auth.token !== token)
    throw new Error('Tài khoản đã thay đổi. Hãy thử lại.');
  return { Authorization: token ? `Bearer ${token}` : (false as const) };
}

function useCartValue() {
  const client = useQueryClient();
  const { token, user, bootstrapError } = useAppSelector((s) => s.auth);
  const [, rerender] = useState(0);
  const [localError, setLocalError] = useState<Error | null>(null);
  const owner = token ? (user ? `account:${user.id}` : 'bootstrap') : 'guest';
  const currentOwner = useRef(owner);
  currentOwner.current = owner;
  const running = useRef<{ owner: string; token: string | null } | null>(null);
  const lastPromotion = useRef<{ owner: string; token: string | null; code: string | null } | null>(null);
  let guest;
  let storageError: Error | null = null;
  let pending = null;
  try {
    guest = readGuest();
    pending = readPending();
  } catch (e) {
    storageError = e as Error;
  }
  const guestError =
    storageError instanceof GuestStorageUnavailable && user && token
      ? null
      : storageError;
  const key = ['cart', owner, owner === 'guest' ? guest?.revision : 'current'];
  useEffect(() => {
    const reload = () => {
      setLocalError(null);
      rerender((n) => n + 1);
    };
    window.addEventListener('storage', reload);
    window.addEventListener('guest-cart-change', reload);
    return () => {
      window.removeEventListener('storage', reload);
      window.removeEventListener('guest-cart-change', reload);
    };
  }, []);
  useEffect(
    () => () => {
      void client.cancelQueries({ queryKey: ['cart', owner] });
      client.removeQueries({ queryKey: ['cart', owner] });
    },
    [owner, client],
  );

  async function loadAccount(
    account: Account,
    accountToken: string | null,
    signal?: AbortSignal,
  ): Promise<Cart> {
    const headers = cartHeaders(`account:${account.id}`, accountToken);
    if (account.role === 'ADMIN') {
      try {
        skipAdminMerge();
      } catch (e) {
        if (!(e instanceof GuestStorageUnavailable)) throw e;
      }
      return (await axiosClient.get<Cart>('/cart', { signal, headers })).data;
    }
    let merge;
    try {
      merge = bindMerge(account.id);
    } catch (e) {
      if (!(e instanceof GuestStorageUnavailable)) throw e;
    }
    if (merge) {
      const { data } = await axiosClient.post<CartMergeResponse>(
        '/cart/merge',
        { mergeKey: merge.mergeKey, items: merge.items },
        { signal, headers },
      );
      if (signal?.aborted)
        throw new Error('Tài khoản đã thay đổi. Hãy thử lại.');
      cartHeaders(`account:${account.id}`, accountToken);
      if (data.mergeKey !== merge.mergeKey)
        throw new Error('Xác nhận gộp giỏ không hợp lệ.');
      finishMerge(merge);
      if (data.skippedItems.length)
        message.warning(
          `Không gộp được: ${data.skippedItems.map((i) => `${i.title ?? `Sách #${i.bookId}`} (${i.reason})`).join(', ')}`,
          10,
        );
      void client.invalidateQueries({ queryKey: ['recommendations'] });
      return data.cart;
    }
    return (await axiosClient.get<Cart>('/cart', { signal, headers })).data;
  }
  const query = useQuery({
    queryKey: key,
    enabled: owner !== 'bootstrap' && !guestError,
    retry: false,
    queryFn: async ({ signal }) => {
      if (user && token) return loadAccount(user, token, signal);
      const headers = cartHeaders('guest', null);
      const snapshot = readGuest();
      const { data } = await axiosClient.post<Cart>(
        '/cart/guest/preview',
        { items: snapshot.items },
        { signal, headers },
      );
      if (data.items.length < snapshot.items.length) {
        message.warning('Một số sách không còn tồn tại trong danh mục.');
        if (
          !signal.aborted &&
          currentOwner.current === 'guest' &&
          !readPending() &&
          readGuest().revision === snapshot.revision
        ) {
          const next = saveGuest(
            data.items.map((i) => ({
              bookId: i.book.id,
              quantity: i.quantity,
            })),
            snapshot.revision,
          );
          client.setQueryData(['cart', 'guest', next.revision], data);
        }
      }
      return data;
    },
  });
  type Operation = {
    method: 'post' | 'put' | 'delete';
    id?: number;
    quantity?: number;
    promotion?: boolean;
    code?: string;
    owner: string;
    token: string | null;
    key: typeof key;
  };
  const isCurrent = (op: { owner: string; token: string | null }) => {
    const auth = store.getState().auth;
    return currentOwner.current === op.owner && auth.token === op.token
      && (auth.token ? `account:${auth.user?.id}` : 'guest') === op.owner;
  };
  useEffect(() => {
    if (!query.data) return;
    const previous = lastPromotion.current;
    const code = query.data.promotionCode;
    if (previous?.owner === owner && previous.token === token && previous.code && !code && query.data.count > 0)
      message.warning(`Mã ${previous.code} không còn hợp lệ và đã được gỡ khỏi giỏ hàng.`);
    lastPromotion.current = { owner, token, code };
    void client.invalidateQueries({ queryKey: ['available-vouchers', owner] });
  }, [query.data, owner, token, client]);
  const mutation = useMutation({
    mutationFn: async (op: Operation) => {
      if (currentOwner.current !== op.owner || op.owner === 'bootstrap')
        throw new Error('Tài khoản đã thay đổi. Hãy thử lại.');
      const headers = cartHeaders(op.owner, op.token);
      try {
        if (readPending())
          throw new Error('Cần hoàn tất gộp giỏ khách trước khi sửa giỏ.');
      } catch (e) {
        if (op.owner === 'guest' || !(e instanceof GuestStorageUnavailable))
          throw e;
      }
      if (op.owner !== 'guest') {
        if (op.code !== undefined) {
          const { data } = await axiosClient.post<{ cart: Cart }>(
            '/promotions/validate', { code: op.code }, { headers },
          );
          return data.cart;
        }
        const url = op.promotion
          ? '/cart/promotion'
          : op.method === 'post'
            ? '/cart/items'
            : `/cart/items/${op.id}`;
        return (
          await axiosClient.request<Cart>({
            method: op.method,
            url,
            headers,
            data:
              op.method === 'post'
                ? { bookId: op.id, quantity: op.quantity }
                : { quantity: op.quantity },
          })
        ).data;
      }
      if (op.promotion)
        throw new Error('Vui lòng đăng nhập để dùng mã giảm giá.');
      const snapshot = readGuest();
      let data: Cart;
      if (op.method === 'post')
        data = (
          await axiosClient.post<Cart>(
            '/cart/guest/items',
            { items: snapshot.items, bookId: op.id, quantity: op.quantity },
            { headers },
          )
        ).data;
      else {
        const items =
          op.method === 'delete'
            ? snapshot.items.filter((i) => i.bookId !== op.id)
            : snapshot.items.map((i) =>
                i.bookId === op.id ? { ...i, quantity: op.quantity! } : i,
              );
        data = (
          await axiosClient.post<Cart>(
            '/cart/guest/preview',
            { items },
            { headers },
          )
        ).data;
        if (
          op.method === 'put' &&
          !data.items.find((i) => i.book.id === op.id)?.available
        )
          throw new Error('Số lượng vượt tồn kho hoặc sách ngừng bán.');
      }
      if (currentOwner.current !== op.owner)
        throw new Error('Tài khoản đã thay đổi. Hãy thử lại.');
      cartHeaders(op.owner, op.token);
      const items: GuestItem[] = data.items.map((i) => ({
        bookId: i.book.id,
        quantity: i.quantity,
      }));
      const next = saveGuest(items, snapshot.revision);
      client.setQueryData(['cart', 'guest', next.revision], data);
      return data;
    },
    onMutate: async (op) => {
      await client.cancelQueries({ queryKey: op.key, exact: true });
    },
    onSuccess: (data, op) => {
      if (!isCurrent(op)) return;
      if (op.promotion && op.method === 'delete')
        lastPromotion.current = { owner: op.owner, token: op.token, code: null };
      if (op.owner !== 'guest') client.setQueryData(op.key, data);
      if (op.method === 'post')
        void client.invalidateQueries({ queryKey: ['recommendations'] });
    },
    onError: (e, op) => {
      if (isCurrent(op) && !op.promotion) message.error(apiError(e));
    },
  });
  const error =
    guestError ??
    localError ??
    (bootstrapError
      ? new Error('Không tải được tài khoản. Vui lòng tải lại trang.')
      : null) ??
    query.error;
  const blocked = !!pending;
  const run = (op: Omit<Operation, 'owner' | 'token' | 'key'>) => {
    if (running.current && isCurrent(running.current))
      return Promise.reject(new Error('Giỏ hàng đang được cập nhật. Vui lòng chờ.'));
    const operation = { ...op, owner, token, key };
    running.current = operation;
    return mutation.mutateAsync(operation).finally(() => {
      if (running.current === operation) running.current = null;
    });
  };
  return {
    cart: query.data,
    items: query.data?.items.map((i) => ({ ...i, book: asBook(i.book) })) ?? [],
    count: query.data?.count ?? 0,
    loading: !error && query.isPending,
    error,
    busy: (mutation.isPending && !!mutation.variables && isCurrent(mutation.variables)) || query.isPending || !!error || blocked,
    mergePending: blocked,
    prepareAuthentication: () => {
      try {
        return prepareMerge();
      } catch (e) {
        if (!(e instanceof GuestStorageUnavailable)) throw e;
        message.warning(e.message);
        return null;
      }
    },
    finishAuthentication: (account: Account) => {
      const accountToken = store.getState().auth.token;
      return client.fetchQuery({
        queryKey: ['cart', `account:${account.id}`, 'current'],
        queryFn: ({ signal }) => loadAccount(account, accountToken, signal),
        staleTime: 0,
        retry: false,
      });
    },
    discardGuest: () => {
      try {
        discardGuest();
        setLocalError(null);
        void client.invalidateQueries({ queryKey: ['cart'] });
      } catch (e) {
        setLocalError(e as Error);
      }
    },
    refresh: async (options?: { throwOnError?: boolean }) => {
      setLocalError(null);
      rerender((n) => n + 1);
      await client.invalidateQueries({ queryKey: ['cart'] }, options);
    },
    add: (book: Book, quantity = 1) =>
      run({ method: 'post', id: book.id, quantity }),
    update: (id: number, quantity: number) => {
      if (Number.isInteger(quantity) && quantity > 0 && quantity <= 999)
        void run({ method: 'put', id, quantity }).catch(() => {});
    },
    remove: (id: number) => {
      void run({ method: 'delete', id }).catch(() => {});
    },
    removePromotion: () => run({ method: 'delete', promotion: true }),
    applyPromotion: async (code: string) => {
      if (user?.role !== 'CUSTOMER' || !token || blocked)
        throw new Error('Vui lòng đăng nhập và hoàn tất gộp giỏ.');
      await run({ method: 'post', promotion: true, code });
    },
  };
}
const Context = createContext<ReturnType<typeof useCartValue> | null>(null);
export function CartProvider({ children }: { children: ReactNode }) {
  const value = useCartValue();
  return <Context.Provider value={value}>{children}</Context.Provider>;
}
export function useCart() {
  const value = useContext(Context);
  if (!value) throw new Error('CartProvider required');
  return value;
}
