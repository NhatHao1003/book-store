import { useSearchParams } from 'react-router-dom';
import { Search } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { getAdminOrder, getAdminOrders } from './adminApi';
import { dateTime, orderLabels, Pager, QueryState, StatusBadge, useAdminFilters } from './adminUi';
import { formatCurrency } from '../../utils/formatCurrency';
import OrderDetail from './OrderDetail';

export default function OrdersPage() {
  const { filters, draft, setDraft, setFilter } = useAdminFilters();
  const [params, setParams] = useSearchParams();
  const selected = Number(params.get('order')) || null;
  const query = useQuery({ queryKey: ['admin', 'orders', filters], queryFn: ({ signal }) => getAdminOrders(filters, signal) });
  const detail = useQuery({ queryKey: ['admin', 'order', selected], queryFn: () => getAdminOrder(selected!), enabled: selected !== null });
  function select(id: number | null) { setParams(previous => { const next = new URLSearchParams(previous); if (id) next.set('order', String(id)); else next.delete('order'); return next; }); }
  return <>
    <div className="admin-heading"><div><p className="admin-eyebrow">VẬN HÀNH MỖI NGÀY</p><h1>Xử lý đơn hàng</h1></div></div>
    <p className="admin-intro">Từ lúc bạn đọc đặt sách đến khi những trang sách được trao tận tay.</p>
    <div className="admin-filters"><label className="admin-search"><Search size={17} /><input aria-label="Tìm đơn hàng" placeholder="Mã đơn, người nhận…" value={draft} onChange={e => setDraft(e.target.value)} /></label>
      <label>Trạng thái<select value={filters.status ?? ''} onChange={e => setFilter('status', e.target.value)}><option value="">Tất cả trạng thái</option>{Object.entries(orderLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
      <label>Từ ngày<input type="date" value={filters.from ?? ''} onChange={e => setFilter('from', e.target.value)} /></label><label>Đến ngày<input type="date" min={filters.from} value={filters.to ?? ''} onChange={e => setFilter('to', e.target.value)} /></label></div>
    <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()} />
    {query.data && <><div className="admin-table-wrap"><table className="admin-table"><thead><tr><th>Mã đơn / Ngày đặt</th><th>Người nhận</th><th>Tổng tiền</th><th>Trạng thái</th><th><span className="admin-sr-only">Thao tác</span></th></tr></thead><tbody>
      {query.data.items.map(o => <tr key={o.id}><td><strong>{o.code}</strong><small>{dateTime(o.createdAt)} · {o.paymentMethod}</small></td><td>{o.receiverName}</td><td>{formatCurrency(o.total)}<small>{o.paymentStatus === 'PAID' ? 'Đã thanh toán' : 'Chưa thanh toán'}</small></td><td><StatusBadge status={o.status} /></td><td><button className="admin-link" onClick={() => select(o.id)}>Xem đơn →</button></td></tr>)}
      {!query.data.items.length && <tr><td colSpan={5} className="admin-empty">Chưa có đơn hàng phù hợp.</td></tr>}
    </tbody></table></div><Pager {...query.data} onPage={p => setFilter('page', String(p))} /></>}
    {selected && <QueryState pending={detail.isPending} error={detail.error} retry={() => void detail.refetch()} />}
    {selected && detail.data && <OrderDetail key={selected} order={detail.data} onChanged={() => { void query.refetch(); void detail.refetch(); }} onClose={() => select(null)} />}
    <p className="admin-footnote">Mỗi lần chuyển trạng thái đều lưu lịch sử. Đơn đã giao hoặc đã hủy không thể chuyển lùi.</p>
  </>;
}
