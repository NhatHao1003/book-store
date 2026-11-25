export const GUEST_KEY = 'ecobook-guest-cart:v1';
export const PENDING_KEY = 'ecobook-pending-cart:v1';
export type GuestItem = { bookId: number; quantity: number };
export type GuestSnapshot = {
  version: 1;
  revision: string;
  items: GuestItem[];
};
export type PendingMerge = GuestSnapshot & {
  mergeKey: string;
  accountId: number | null;
};
const uuid = (value: unknown): value is string =>
  typeof value === 'string' &&
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value);
const invalid = () =>
  new Error('Dữ liệu giỏ khách không hợp lệ. Hãy xóa giỏ khách để tiếp tục.');
export class GuestStorageUnavailable extends Error {
  constructor() {
    super(
      'Trình duyệt không cho phép đọc giỏ khách. Giỏ khách không thể lưu bền; hãy đăng nhập để dùng giỏ tài khoản.',
    );
  }
}
function readStorage(key: string) {
  try {
    return localStorage.getItem(key);
  } catch {
    throw new GuestStorageUnavailable();
  }
}
export function validateSnapshot(value: unknown): GuestSnapshot {
  const data = value as GuestSnapshot;
  if (
    !data ||
    data.version !== 1 ||
    !uuid(data.revision) ||
    !Array.isArray(data.items) ||
    data.items.length > 100
  )
    throw invalid();
  const ids = new Set<number>();
  for (const item of data.items) {
    if (
      !item ||
      !Number.isInteger(item.bookId) ||
      item.bookId < 1 ||
      item.bookId > 2147483647 ||
      !Number.isInteger(item.quantity) ||
      item.quantity < 1 ||
      item.quantity > 999 ||
      ids.has(item.bookId)
    )
      throw invalid();
    ids.add(item.bookId);
  }
  return {
    version: 1,
    revision: data.revision,
    items: data.items.map(({ bookId, quantity }) => ({ bookId, quantity })),
  };
}
export function readGuest(): GuestSnapshot {
  const raw = readStorage(GUEST_KEY);
  if (!raw) return { version: 1, revision: 'empty', items: [] };
  try {
    return validateSnapshot(JSON.parse(raw));
  } catch {
    throw invalid();
  }
}
export function readPending(): PendingMerge | null {
  const raw = readStorage(PENDING_KEY);
  if (!raw) return null;
  try {
    const data = JSON.parse(raw) as PendingMerge;
    const snapshot = validateSnapshot(data);
    if (
      !uuid(data.mergeKey) ||
      (data.accountId !== null &&
        (!Number.isSafeInteger(data.accountId) || data.accountId < 1))
    )
      throw invalid();
    return { ...snapshot, mergeKey: data.mergeKey, accountId: data.accountId };
  } catch {
    throw invalid();
  }
}
function changed() {
  window.dispatchEvent(new Event('guest-cart-change'));
}
export function saveGuest(items: GuestItem[], revision: string) {
  if (readPending())
    throw new Error(
      'Giỏ khách đang chờ gộp. Hãy đăng nhập và thử gộp lại hoặc bỏ giỏ khách.',
    );
  if (readGuest().revision !== revision)
    throw new Error('Giỏ khách đã thay đổi ở tab khác. Vui lòng tải lại.');
  const snapshot = validateSnapshot({
    version: 1,
    revision: crypto.randomUUID(),
    items,
  });
  localStorage.setItem(GUEST_KEY, JSON.stringify(snapshot));
  changed();
  return snapshot;
}
export function prepareMerge(): PendingMerge | null {
  const pending = readPending();
  if (pending) return pending;
  const guest = readGuest();
  if (!guest.items.length) return null;
  const next = { ...guest, mergeKey: crypto.randomUUID(), accountId: null };
  localStorage.setItem(PENDING_KEY, JSON.stringify(next));
  changed();
  return next;
}
export function bindMerge(accountId: number): PendingMerge | null {
  const pending = prepareMerge();
  if (!pending) return null;
  if (pending.accountId !== null && pending.accountId !== accountId)
    throw new Error(
      'Giỏ đang chờ gộp với tài khoản khác. Đăng nhập lại đúng tài khoản hoặc bỏ giỏ khách.',
    );
  const guest = readGuest();
  // An empty snapshot can mean the previous confirmation cleared it before pending cleanup failed.
  if (guest.revision !== pending.revision && guest.revision !== 'empty')
    throw new Error(
      'Giỏ khách đã thay đổi ở tab khác. Bỏ bản giỏ khách để tiếp tục.',
    );
  const next = { ...pending, accountId };
  localStorage.setItem(PENDING_KEY, JSON.stringify(next));
  return next;
}
export function finishMerge(pending: PendingMerge) {
  const guest = readGuest();
  if (
    (guest.revision !== pending.revision && guest.revision !== 'empty') ||
    readPending()?.mergeKey !== pending.mergeKey
  )
    throw new Error(
      'Giỏ đã được gộp nhưng bản khách thay đổi ở tab khác. Bỏ bản giỏ khách để tránh gộp trùng.',
    );
  localStorage.removeItem(GUEST_KEY);
  // Keep the receipt key until the guest snapshot is safely cleared.
  localStorage.removeItem(PENDING_KEY);
  changed();
}
export function skipAdminMerge() {
  if (readPending()?.accountId === null) {
    localStorage.removeItem(PENDING_KEY);
    changed();
  }
}
export function discardGuest() {
  localStorage.removeItem(GUEST_KEY);
  localStorage.removeItem(PENDING_KEY);
  changed();
}
