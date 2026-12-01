import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { apiError } from '../../api/axiosClient';
import type { ListParams } from './adminTypes';

export const orderLabels: Record<string, string> = { PENDING: 'Chờ xác nhận', CONFIRMED: 'Đã xác nhận', SHIPPING: 'Đang giao', DELIVERED: 'Hoàn tất', CANCELLED: 'Đã hủy' };
export const promotionLabels: Record<string, string> = { DISABLED: 'Đã tắt', UPCOMING: 'Chưa bắt đầu', EXPIRED: 'Đã hết hạn', EXHAUSTED: 'Hết lượt', ACTIVE: 'Hoạt động' };
export function StatusBadge({ status }: { status: string }) {
  const labels: Record<string, string> = { ...orderLabels, ...promotionLabels, PENDING_VERIFICATION: 'Chờ xác minh', INACTIVE: 'Ngừng bán', BLOCKED: 'Đã khóa', PAID: 'Đã thanh toán', UNPAID: 'Chưa thanh toán' };
  return <span className={`admin-badge admin-badge-${status.toLowerCase()}`}>{labels[status] ?? status}</span>;
}
export const dateTime = (value: string | null) => value ? new Date(value).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', dateStyle: 'short', timeStyle: 'short' }) : '—';

export function useAdminFilters() {
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const [draft, setDraft] = useState(q);
  useEffect(() => setDraft(q), [q]);
  useEffect(() => {
    if (draft === q) return;
    const timer = setTimeout(() => setParams(previous => {
      const next = new URLSearchParams(previous);
      if (draft.trim()) next.set('q', draft.trim()); else next.delete('q');
      next.delete('page'); return next;
    }, { replace: true }), 300);
    return () => clearTimeout(timer);
  }, [draft, q, setParams]);
  function setFilter(key: string, value: string) {
    setParams(previous => {
      const next = new URLSearchParams(previous);
      if (value) next.set(key, value); else next.delete(key);
      if (key !== 'page') next.delete('page'); return next;
    });
  }
  const parsedPage = Number(params.get('page') ?? 0);
  const categoryId = Number(params.get('categoryId'));
  const filters: ListParams = { page: Number.isSafeInteger(parsedPage) && parsedPage >= 0 ? parsedPage : 0, size: 15,
    q: q || undefined, status: params.get('status') || undefined, categoryId: categoryId > 0 ? categoryId : undefined,
    from: params.get('from') || undefined, to: params.get('to') || undefined };
  return { filters, draft, setDraft, setFilter };
}

export function QueryState({ pending, error, retry }: { pending: boolean; error: unknown; retry: () => void }) {
  if (pending) return <p role="status" className="admin-notice">Đang tải dữ liệu…</p>;
  if (error) return <div role="alert" className="admin-error"><p>{apiError(error)}</p><button className="button outline" onClick={retry}>Thử lại</button></div>;
  return null;
}
export function Pager({ page, totalPages, totalItems, onPage }: { page: number; totalPages: number; totalItems: number; onPage: (page: number) => void }) {
  return <div className="admin-pager"><span>{totalItems.toLocaleString('vi-VN')} kết quả · Trang {page + 1}/{Math.max(1, totalPages)}</span><div>
    <button aria-label="Trang trước" disabled={page === 0} onClick={() => onPage(page - 1)}>←</button>
    <button aria-label="Trang sau" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>→</button>
  </div></div>;
}
