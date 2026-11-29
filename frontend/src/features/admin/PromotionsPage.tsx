import { useState } from 'react';
import { Eye, Power, PowerOff } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getAdminPromotion, getAdminPromotions, setPromotionStatus } from './adminApi';
import { dateTime, Pager, promotionLabels, QueryState, StatusBadge, useAdminFilters } from './adminUi';
import { formatCurrency } from '../../utils/formatCurrency';
import { apiError } from '../../api/axiosClient';
import PromotionEditor from './PromotionEditor';
import type { PromotionRow } from './adminTypes';

export default function PromotionsPage() {
  const { filters, draft, setDraft, setFilter } = useAdminFilters();
  const client = useQueryClient();
  const promotions = useQuery({ queryKey: ['admin', 'promotions', filters], queryFn: ({ signal }) => getAdminPromotions(filters, signal) });
  const [editor, setEditor] = useState<{ promotion: PromotionRow | null } | null>(null);
  const [opening, setOpening] = useState(false);
  const [error, setError] = useState('');
  const [saved, setSaved] = useState(false);
  function invalidate() { for (const queryKey of [['admin', 'promotions'], ['available-vouchers'], ['cart']]) void client.invalidateQueries({ queryKey }); setSaved(true); }
  const status = useMutation({ mutationFn: (promotion: PromotionRow) => setPromotionStatus(promotion.id, !promotion.active), onSuccess: invalidate });
  async function edit(id: number) { setOpening(true); setError(''); try { setEditor({ promotion: await getAdminPromotion(id) }); } catch (e) { setError(apiError(e)); } finally { setOpening(false); } }
  return <section className="admin-list-page">
    <div className="admin-list-toolbar">
      <div className="admin-heading"><h1>Khuyến mãi</h1><button className="button" onClick={() => { setSaved(false); setEditor({ promotion: null }); }}>Thêm khuyến mãi</button></div>
      <p className="admin-intro">Voucher mới giảm theo phần trăm và bắt buộc có mức giảm tối đa. Mỗi đơn dùng một voucher.</p>
      {saved && <p role="status" className="admin-success">Đã cập nhật khuyến mãi.</p>}
      {(error || status.error) && <p role="alert" className="admin-error">{error || apiError(status.error)}</p>}
      <div className="admin-filters"><label className="admin-search">Tìm mã hoặc tên<input value={draft} onChange={e => setDraft(e.target.value)} /></label><label>Trạng thái<select value={filters.status ?? ''} onChange={e => setFilter('status', e.target.value)}><option value="">Tất cả trạng thái</option>{Object.entries(promotionLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label></div>
    </div>
    <QueryState pending={promotions.isPending} error={promotions.error} retry={() => void promotions.refetch()} />
    {promotions.data && <><div className="admin-table-wrap" key={JSON.stringify(filters)} role="region" aria-label="Danh sách khuyến mãi" tabIndex={0}><table className="admin-table"><thead><tr><th>Mã / Tên</th><th>Mức giảm / Điều kiện</th><th>Thời gian Việt Nam</th><th>Lượt sử dụng</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>
      {promotions.data.items.map(p => <tr key={p.id}><td><strong>{p.code}</strong><small className="admin-cell-note">{p.name}</small></td><td>{p.discountType === 'PERCENT' ? `${p.discountValue}%` : formatCurrency(p.discountValue)}<small className="admin-cell-note">Tối thiểu {formatCurrency(p.minOrderValue)} · {p.maxDiscountAmount === null ? 'Chưa có trần' : `Tối đa ${formatCurrency(p.maxDiscountAmount)}`}</small></td><td>{dateTime(p.startAt)}<small className="admin-cell-note">đến {dateTime(p.endAt)}</small></td><td>{p.usedCount}/{p.usageLimit}</td><td><StatusBadge status={p.status} /></td><td><div className="admin-row-actions"><button type="button" className="admin-row-button" disabled={opening || status.isPending} aria-label={`Chi tiết ${p.code}`} onClick={() => void edit(p.id)}><Eye size={15} aria-hidden="true" />Chi tiết</button><button type="button" className={`admin-row-button ${p.active ? 'admin-row-button-warning' : ''}`} disabled={status.isPending} aria-label={`${p.active ? 'Tắt' : 'Bật'} ${p.code}`} onClick={() => status.mutate(p)}>{p.active ? <PowerOff size={15} aria-hidden="true" /> : <Power size={15} aria-hidden="true" />}{p.active ? 'Tắt' : 'Bật'}</button></div></td></tr>)}
      {!promotions.data.items.length && <tr><td colSpan={6} className="admin-empty">Chưa có khuyến mãi phù hợp.</td></tr>}
    </tbody></table></div><Pager {...promotions.data} onPage={page => setFilter('page', String(page))} /></>}
    {editor && <PromotionEditor key={editor.promotion?.id ?? 'new'} promotion={editor.promotion} onCancel={() => setEditor(null)} onSaved={() => { setEditor(null); invalidate(); }} />}
  </section>;
}
