// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  readGuest,
  saveGuest,
  readPending,
  prepareMerge,
  bindMerge,
  finishMerge,
  skipAdminMerge,
  validateSnapshot,
  GUEST_KEY,
  PENDING_KEY,
} from './guestCart';

beforeEach(() => {
  localStorage.clear();
  vi.restoreAllMocks();
});
describe('durable guest carts', () => {
  it('persists only IDs and quantities across reloads', () => {
    saveGuest([{ bookId: 2, quantity: 3 }], readGuest().revision);
    expect(readGuest().items).toEqual([{ bookId: 2, quantity: 3 }]);
  });
  it.each([
    '{',
    JSON.stringify({ version: 2 }),
    JSON.stringify({
      version: 1,
      revision: crypto.randomUUID(),
      items: [{ bookId: 1, quantity: 0 }],
    }),
  ])('rejects malformed snapshots', (raw) => {
    localStorage.setItem(GUEST_KEY, raw);
    expect(() => readGuest()).toThrow();
  });
  it('does not pretend a denied write succeeded', () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('denied');
    });
    expect(() =>
      saveGuest([{ bookId: 1, quantity: 1 }], readGuest().revision),
    ).toThrow();
    expect(readGuest().items).toEqual([]);
  });
  it('rejects duplicate IDs, oversized carts and invalid numeric limits', () => {
    const snapshot = { version: 1, revision: crypto.randomUUID() };
    for (const items of [
      [
        { bookId: 1, quantity: 1 },
        { bookId: 1, quantity: 2 },
      ],
      Array.from({ length: 101 }, (_, i) => ({ bookId: i + 1, quantity: 1 })),
      [{ bookId: 2147483648, quantity: 1 }],
      [{ bookId: 1, quantity: 1000 }],
      [{ bookId: 1.5, quantity: 1 }],
    ])
      expect(() => validateSnapshot({ ...snapshot, items })).toThrow();
  });
  it('admin skip preserves guest items and an already bound customer retry', () => {
    saveGuest([{ bookId: 1, quantity: 1 }], readGuest().revision);
    prepareMerge();
    skipAdminMerge();
    expect(readPending()).toBeNull();
    expect(readGuest().items).toHaveLength(1);
    bindMerge(5);
    skipAdminMerge();
    expect(readPending()?.accountId).toBe(5);
  });
  it('clears guest quantities only after a matching confirmation', () => {
    saveGuest([{ bookId: 1, quantity: 2 }], readGuest().revision);
    const pending = bindMerge(5)!;
    finishMerge(pending);
    expect(readGuest().items).toEqual([]);
    expect(readPending()).toBeNull();
  });
  it('resumes the same receipt when pending cleanup failed after guest removal', () => {
    saveGuest([{ bookId: 1, quantity: 2 }], readGuest().revision);
    const pending = bindMerge(5)!;
    const remove = Storage.prototype.removeItem;
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(function (
      this: Storage,
      key,
    ) {
      if (key === PENDING_KEY) throw new Error('storage temporarily denied');
      return remove.call(this, key);
    });
    expect(() => finishMerge(pending)).toThrow();
    expect(readGuest().items).toEqual([]);
    expect(readPending()?.mergeKey).toBe(pending.mergeKey);
    vi.restoreAllMocks();
    const retry = bindMerge(5)!;
    expect(retry.mergeKey).toBe(pending.mergeKey);
    expect(retry.items).toEqual([{ bookId: 1, quantity: 2 }]);
    finishMerge(retry);
    expect(readPending()).toBeNull();
  });
  it('retains a stable retry key and binds it to one account', () => {
    saveGuest([{ bookId: 1, quantity: 1 }], readGuest().revision);
    const pending = prepareMerge()!;
    bindMerge(5);
    expect(prepareMerge()?.mergeKey).toBe(pending.mergeKey);
    expect(() => bindMerge(6)).toThrow();
    expect(readPending()?.accountId).toBe(5);
  });
  it('validates persisted pending copies before sending any merge', () => {
    saveGuest([{ bookId: 1, quantity: 1 }], readGuest().revision);
    const pending = prepareMerge()!;
    for (const changes of [
      { mergeKey: 'invalid' },
      { accountId: -1 },
      { accountId: '5' },
      { items: [{ bookId: 1, quantity: 1000 }] },
    ]) {
      localStorage.setItem(
        PENDING_KEY,
        JSON.stringify({ ...pending, ...changes }),
      );
      expect(() => readPending()).toThrow();
      expect(() => bindMerge(5)).toThrow();
      expect(readGuest().items).toEqual([{ bookId: 1, quantity: 1 }]);
    }
  });
  it('never clears a changed revision after confirmed merge', () => {
    saveGuest([{ bookId: 1, quantity: 1 }], readGuest().revision);
    const pending = prepareMerge()!;
    localStorage.setItem(
      GUEST_KEY,
      JSON.stringify({
        ...readGuest(),
        revision: crypto.randomUUID(),
        items: [{ bookId: 2, quantity: 1 }],
      }),
    );
    expect(() => finishMerge(pending)).toThrow();
    expect(readGuest().items[0].bookId).toBe(2);
    expect(localStorage.getItem(PENDING_KEY)).not.toBeNull();
  });
});
