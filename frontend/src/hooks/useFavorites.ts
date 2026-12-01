import { useSyncExternalStore } from 'react';
import { useAppSelector } from '../store/hooks';

function subscribe(onChange: () => void) {
  window.addEventListener('storage', onChange);
  window.addEventListener('favorites-changed', onChange);
  return () => {
    window.removeEventListener('storage', onChange);
    window.removeEventListener('favorites-changed', onChange);
  };
}

function read(key: string) {
  try { return localStorage.getItem(key) ?? '[]'; }
  catch { return '[]'; }
}

function parse(value: string): number[] {
  try {
    const data: unknown = JSON.parse(value);
    return Array.isArray(data) ? [...new Set(data.filter((id): id is number => Number.isInteger(id) && id > 0 && id <= 2147483647))] : [];
  } catch { return []; }
}

export function useFavorites() {
  const user = useAppSelector(s => s.auth.user);
  const accountId = user?.id;
  const token = useAppSelector(s => s.auth.token);
  const bootstrapError = useAppSelector(s => s.auth.bootstrapError);
  const ready = !token || accountId != null;
  const authenticated = Boolean(token && accountId != null && user?.role === 'CUSTOMER');
  // shortcut: browser-local IDs, use a server API when cross-device sync is needed.
  const key = `ecobook-favorites:${accountId ?? 'guest'}`;
  const raw = useSyncExternalStore(subscribe, () => ready && authenticated ? read(key) : '[]');
  const ids = parse(raw);
  const toggle = (id: number) => {
    if (!ready) throw new Error('Chưa tải xong tài khoản. Vui lòng thử lại.');
    if (!authenticated) throw new Error('Vui lòng đăng nhập bằng tài khoản khách hàng để sử dụng chức năng yêu thích.');
    if (!Number.isInteger(id) || id <= 0 || id > 2147483647) return;
    const current = parse(read(key));
    localStorage.setItem(key, JSON.stringify(current.includes(id) ? current.filter(item => item !== id) : [...current, id]));
    window.dispatchEvent(new Event('favorites-changed'));
  };
  return { ids, toggle, ready, authenticated, bootstrapError };
}
