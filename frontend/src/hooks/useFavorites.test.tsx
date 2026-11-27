// @vitest-environment jsdom
import { act, cleanup, renderHook } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import { useFavorites } from './useFavorites';
const auth = vi.hoisted(() => ({ user: { id: 1 } as { id: number } | null, token: null as string | null }));
vi.mock('../store/hooks', () => ({ useAppSelector: (select: (state: unknown) => unknown) => select({ auth }) }));
afterEach(() => { cleanup(); localStorage.clear(); vi.restoreAllMocks(); auth.user = { id: 1 }; auth.token = null; });

it('persists IDs and synchronizes consumers without sharing accounts', () => {
  const first = renderHook(() => useFavorites());
  const second = renderHook(() => useFavorites());
  act(() => first.result.current.toggle(12));
  expect(second.result.current.ids).toEqual([12]);
  expect(JSON.parse(localStorage.getItem('ecobook-favorites:1')!)).toEqual([12]);
  auth.user = { id: 2 };
  first.rerender();
  expect(first.result.current.ids).toEqual([]);
  auth.user = { id: 1 };
  first.rerender();
  act(() => first.result.current.toggle(12));
  expect(first.result.current.ids).toEqual([]);
});

it('does not read or write guest favorites during account bootstrap', () => {
  auth.token = 'saved-token';
  auth.user = null;
  localStorage.setItem('ecobook-favorites:guest', '[9]');
  const { result, rerender } = renderHook(() => useFavorites());
  expect(result.current.ids).toEqual([]);
  expect(() => result.current.toggle(12)).toThrow();
  expect(localStorage.getItem('ecobook-favorites:guest')).toBe('[9]');
  auth.user = { id: 1 };
  rerender();
  act(() => result.current.toggle(12));
  expect(localStorage.getItem('ecobook-favorites:1')).toBe('[12]');
});

it('ignores malformed storage and invalid IDs and reports storage failures', () => {
  localStorage.setItem('ecobook-favorites:1', '{broken');
  const { result, rerender } = renderHook(() => useFavorites());
  expect(result.current.ids).toEqual([]);
  localStorage.setItem('ecobook-favorites:1', '[1,1,-2,"3",2147483648]');
  rerender();
  expect(result.current.ids).toEqual([1]);
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('Storage unavailable'); });
  expect(() => result.current.toggle(2)).toThrow('Storage unavailable');
  expect(result.current.ids).toEqual([1]);
});
