import { createContext, useContext, type ReactNode } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { message } from 'antd';
import { axiosClient, apiError } from '../api/axiosClient';
import { asBook, type Cart } from '../api/contracts';
import type { Book } from '../types/book';

function useCartValue() {
  const client = useQueryClient();
  const query = useQuery({
    queryKey: ['cart'],
    queryFn: async ({ signal }) =>
      (await axiosClient.get<Cart>('/cart', { signal })).data,
  });
  const mutation = useMutation({
    mutationFn: async ({
      method,
      url,
      body,
    }: {
      method: 'post' | 'put' | 'delete';
      url: string;
      body?: unknown;
    }) => (await axiosClient.request<Cart>({ method, url, data: body })).data,
    onMutate: async () => {
      await client.cancelQueries({ queryKey: ['cart'] });
    },
    onSuccess: (data) => client.setQueryData(['cart'], data),
    onError: (e) => {
      message.error(apiError(e));
      void client.invalidateQueries({ queryKey: ['cart'] });
    },
  });
  const cart = query.data;
  return {
    cart,
    items: cart?.items.map((i) => ({ ...i, book: asBook(i.book) })) ?? [],
    count: cart?.count ?? 0,
    loading: query.isPending,
    error: query.error,
    busy: mutation.isPending || query.isPending || query.isError,
    refresh: (options?: { throwOnError?: boolean }) =>
      client.invalidateQueries({ queryKey: ['cart'] }, options),
    add: (book: Book, quantity = 1) =>
      mutation.mutateAsync({
        method: 'post',
        url: '/cart/items',
        body: { bookId: book.id, quantity },
      }),
    update: (id: number, quantity: number) => {
      if (Number.isInteger(quantity) && quantity > 0)
        mutation.mutate({
          method: 'put',
          url: `/cart/items/${id}`,
          body: { quantity },
        });
    },
    remove: (id: number) =>
      mutation.mutate({ method: 'delete', url: `/cart/items/${id}` }),
    removePromotion: () =>
      mutation.mutateAsync({ method: 'delete', url: '/cart/promotion' }),
    applyPromotion: async (code: string) => {
      const { data } = await axiosClient.post<{ cart: Cart }>(
        '/promotions/validate',
        { code },
      );
      client.setQueryData(['cart'], data.cart);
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
