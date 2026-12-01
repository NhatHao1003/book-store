import { useState } from 'react';
import axios from 'axios';
import { Modal } from 'antd';
import { Eye, Power, PowerOff, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { deleteAdminPromotion, getAdminPromotion, getAdminPromotions, setPromotionStatus } from './adminApi';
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
  const [deleting, setDeleting] = useState<PromotionRow | null>(null);
  const [opening, setOpening] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  function invalidate(message = 'Đã cập nhật khuyến mãi.') {
    for (const queryKey of [['admin', 'promotions'], ['available-vouchers'], ['cart']]) void client.invalidateQueries({ queryKey });
    setError('');
    setNotice(message);
  }
  const status = useMutation({ mutationFn: (promotion: PromotionRow) => setPromotionStatus(promotion.id, !promotion.active), onSuccess: () => invalidate() });
  const removal = useMutation({
    mutationFn: deleteAdminPromotion,
    onSuccess: () => {
      setDeleting(null);
      if (promotions.data?.items.length === 1 && filters.page > 0) setFilter('page', String(filters.page - 1));
      invalidate('Đã xóa khuyến mãi.');
    },
    onError: (err) => {
      if (axios.isAxiosError(err) && err.response?.status === 404) {
        setDeleting(null);
        setNotice('');
        setError('Dữ liệu đã được xóa hoặc không còn tồn tại.');
        void promotions.refetch();
      }
    },
  });
  async function edit(id: number) { setOpening(true); setError(''); try { setEditor({ promotion: await getAdminPromotion(id) }); } catch (e) { setError(apiError(e)); } finally { setOpening(false); } }
  return <section className="admin-list-page">
    <div className="admin-list-toolbar">
      <div className="admin-heading"><h1>Khuyến mãi</h1><button className="button" onClick={() => { setNotice(''); setError(''); setEditor({ promotion: null }); }}>Thêm khuyến mãi</button></div>
      <p className="admin-intro">Voucher mới giảm theo phần trăm và bắt buộc có mức giảm tối đa. Mỗi đơn dùng một voucher.</p>
      {notice && <p role="status" className="admin-success">{notice}</p>}
      {(error || status.error || (removal.error && !deleting)) && <p role="alert" className="admin-error">{error || apiError(status.error ?? removal.error)}</p>}
      <div className="admin-filters"><label className="admin-search">Tìm mã hoặc tên<input value={draft} onChange={e => setDraft(e.target.value)} /></label><label>Trạng thái<select value={filters.status ?? ''} onChange={e => setFilter('status', e.target.value)}><option value="">Tất cả trạng thái</option>{Object.entries(promotionLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label></div>
    </div>
    <QueryState pending={promotions.isPending} error={promotions.error} retry={() => void promotions.refetch()} />
    {promotions.data && <><div className="admin-table-wrap" key={JSON.stringify(filters)} role="region" aria-label="Danh sách khuyến mãi" tabIndex={0}><table className="admin-table"><thead><tr><th>Mã / Tên</th><th>Mức giảm / Điều kiện</th><th>Thời gian Việt Nam</th><th>Lượt sử dụng</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>
      {promotions.data.items.map(p => <tr key={p.id}><td><strong>{p.code}</strong><small className="admin-cell-note">{p.name}</small></td><td>{p.discountType === 'PERCENT' ? `${p.discountValue}%` : formatCurrency(p.discountValue)}<small className="admin-cell-note">Tối thiểu {formatCurrency(p.minOrderValue)} · {p.maxDiscountAmount === null ? 'Chưa có trần' : `Tối đa ${formatCurrency(p.maxDiscountAmount)}`}</small></td><td>{dateTime(p.startAt)}<small className="admin-cell-note">đến {dateTime(p.endAt)}</small></td><td>{p.usedCount}/{p.usageLimit}</td><td><StatusBadge status={p.status} /></td><td><div className="admin-row-actions"><button type="button" className="admin-row-button" disabled={opening || status.isPending || removal.isPending} aria-label={`Chi tiết ${p.code}`} onClick={() => void edit(p.id)}><Eye size={15} aria-hidden="true" />Chi tiết</button><button type="button" className={`admin-row-button ${p.active ? 'admin-row-button-warning' : ''}`} disabled={status.isPending || removal.isPending} aria-label={`${p.active ? 'Tắt' : 'Bật'} ${p.code}`} onClick={() => status.mutate(p)}>{p.active ? <PowerOff size={15} aria-hidden="true" /> : <Power size={15} aria-hidden="true" />}{p.active ? 'Tắt' : 'Bật'}</button><button type="button" className="admin-row-button admin-row-button-danger" disabled={status.isPending || removal.isPending} aria-label={`Xóa ${p.code}`} onClick={() => { removal.reset(); setNotice(''); setError(''); setDeleting(p); }}><Trash2 size={15} aria-hidden="true" />Xóa</button></div></td></tr>)}
      {!promotions.data.items.length && <tr><td colSpan={6} className="admin-empty">Chưa có khuyến mãi phù hợp.</td></tr>}
    </tbody></table></div><Pager {...promotions.data} onPage={page => setFilter('page', String(page))} /></>}
    {editor && <PromotionEditor key={editor.promotion?.id ?? 'new'} promotion={editor.promotion} onCancel={() => setEditor(null)} onSaved={() => { setEditor(null); invalidate(); }} />}
    {deleting && <Modal open title="Xóa khuyến mãi?" footer={null} onCancel={removal.isPending ? undefined : () => setDeleting(null)} closable={!removal.isPending} maskClosable={!removal.isPending}>
      <p>Bạn muốn xóa khuyến mãi <strong>{deleting.code}</strong> ({deleting.name})? Thao tác này không thể hoàn tác.</p>
      {removal.error && <p role="alert" className="admin-error">{apiError(removal.error)}</p>}
      <div className="admin-actions"><button className="button outline" disabled={removal.isPending} onClick={() => setDeleting(null)}>Hủy</button><button className="button" disabled={removal.isPending} onClick={() => removal.mutate(deleting.id)}>{removal.isPending ? 'Đang xóa…' : 'Xác nhận xóa'}</button></div>
    </Modal>}
  </section>;
}
