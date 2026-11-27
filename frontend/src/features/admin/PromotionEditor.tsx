import { useState } from 'react';
import { Modal } from 'antd';
import { useMutation } from '@tanstack/react-query';
import { createAdminPromotion, updateAdminPromotion } from './adminApi';
import { apiError } from '../../api/axiosClient';
import { formatCurrency } from '../../utils/formatCurrency';
import type { PromotionRow, PromotionUpdateRequest } from './adminTypes';

export function vietnamInput(value: string) {
  const parts = new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).formatToParts(new Date(value));
  const part = (type: string) => parts.find(p => p.type === type)?.value;
  return `${part('year')}-${part('month')}-${part('day')}T${part('hour')}:${part('minute')}`;
}
export function vietnamInstant(value: string) { return new Date(`${value}+07:00`).toISOString(); }

export default function PromotionEditor({ promotion, onSaved, onCancel }: { promotion: PromotionRow | null; onSaved: () => void; onCancel: () => void }) {
  const [code, setCode] = useState(promotion?.code ?? '');
  const [name, setName] = useState(promotion?.name ?? '');
  const [discountValue, setDiscountValue] = useState(String(promotion?.discountValue ?? 10));
  const [minOrderValue, setMinOrderValue] = useState(String(promotion?.minOrderValue ?? 0));
  const [maxDiscountAmount, setMaxDiscountAmount] = useState(promotion?.maxDiscountAmount == null ? '' : String(promotion.maxDiscountAmount));
  const [usageLimit, setUsageLimit] = useState(String(promotion?.usageLimit ?? 100));
  const [startAt, setStartAt] = useState(promotion ? vietnamInput(promotion.startAt) : '');
  const [endAt, setEndAt] = useState(promotion ? vietnamInput(promotion.endAt) : '');
  const [active, setActive] = useState(promotion?.active ?? true);
  const [error, setError] = useState('');
  const legacy = !!promotion && promotion.discountType !== 'PERCENT';
  const mutation = useMutation({ mutationFn: () => {
    const body: PromotionUpdateRequest = { name: name.trim(), discountValue: Number(discountValue), minOrderValue: Number(minOrderValue), maxDiscountAmount: Number(maxDiscountAmount), usageLimit: Number(usageLimit), startAt: vietnamInstant(startAt), endAt: vietnamInstant(endAt), active };
    return promotion ? updateAdminPromotion(promotion.id, body) : createAdminPromotion({ ...body, code: code.trim().toUpperCase() });
  }, onSuccess: onSaved });
  function submit(e: React.FormEvent) {
    e.preventDefault(); setError('');
    if (legacy || mutation.isPending) return;
    if (!name.trim() || !code.trim() || !discountValue || !minOrderValue || !maxDiscountAmount || !usageLimit || !startAt || !endAt) { setError('Vui lòng điền đầy đủ các trường bắt buộc, gồm mức giảm tối đa.'); return; }
    if (!Number.isFinite(Number(discountValue)) || Number(discountValue) <= 0 || Number(discountValue) > 100 || !/^\d+(\.\d{1,2})?$/.test(discountValue) || !Number.isInteger(Number(minOrderValue)) || Number(minOrderValue) < 0 || Number(minOrderValue) > 9999999999999 || !Number.isInteger(Number(maxDiscountAmount)) || Number(maxDiscountAmount) <= 0 || Number(maxDiscountAmount) > 9999999999999 || !Number.isInteger(Number(usageLimit)) || Number(usageLimit) < Math.max(1, promotion?.usedCount ?? 0) || Number(usageLimit) > 2147483647) { setError('Kiểm tra phần trăm, số tiền nguyên và giới hạn lượt sử dụng.'); return; }
    if (!/^[A-Z0-9_-]{1,50}$/.test(code.trim().toUpperCase())) { setError('Mã chỉ gồm chữ, số, dấu gạch ngang hoặc gạch dưới.'); return; }
    if (!Number.isFinite(Date.parse(`${startAt}+07:00`)) || !Number.isFinite(Date.parse(`${endAt}+07:00`)) || startAt >= endAt) { setError('Thời gian kết thúc phải sau thời gian bắt đầu.'); return; }
    mutation.mutate();
  }
  return <Modal open title={promotion ? 'Chi tiết khuyến mãi' : 'Thêm khuyến mãi'} footer={null} width={700} onCancel={mutation.isPending ? undefined : onCancel} closable={!mutation.isPending} maskClosable={!mutation.isPending}>
    <form className="admin-form" onSubmit={submit}>
      {legacy && <p className="admin-warning">Voucher cố định chỉ được xem và bật/tắt ở danh sách. Mức giảm: {formatCurrency(promotion.discountValue)}.</p>}
      <fieldset className="admin-editor-fields admin-form-grid" disabled={mutation.isPending || legacy}>
        <label>Mã voucher<input required maxLength={50} pattern="[A-Za-z0-9_-]+" readOnly={!!promotion} value={code} onChange={e => setCode(e.target.value)} /></label>
        <label>Tên khuyến mãi<input required maxLength={255} value={name} onChange={e => setName(e.target.value)} /></label>
        <label>{legacy ? 'Mức giảm (đồng)' : 'Mức giảm (%)'}<input required type="number" min="0.01" max={legacy ? undefined : 100} step="0.01" value={discountValue} onChange={e => setDiscountValue(e.target.value)} /></label>
        <label>Đơn tối thiểu (đồng)<input required type="number" min="0" max="9999999999999" step="1" value={minOrderValue} onChange={e => setMinOrderValue(e.target.value)} /></label>
        <label>Giảm tối đa (đồng)<input required type="number" min="1" max="9999999999999" step="1" value={maxDiscountAmount} onChange={e => setMaxDiscountAmount(e.target.value)} /></label>
        <label>Giới hạn lượt sử dụng<input required type="number" min={Math.max(1, promotion?.usedCount ?? 0)} max="2147483647" step="1" value={usageLimit} onChange={e => setUsageLimit(e.target.value)} /></label>
        <label>Bắt đầu (giờ Việt Nam)<input required type="datetime-local" value={startAt} onChange={e => setStartAt(e.target.value)} /></label>
        <label>Kết thúc (giờ Việt Nam)<input required type="datetime-local" value={endAt} onChange={e => setEndAt(e.target.value)} /></label>
        <label className="admin-checkbox"><input type="checkbox" checked={active} onChange={e => setActive(e.target.checked)} /> Kích hoạt</label>
      </fieldset>
      {promotion && <p>Đã sử dụng: {promotion.usedCount} lượt. Mã voucher không thể thay đổi.</p>}
      {(error || mutation.error) && <p role="alert" className="admin-error">{error || apiError(mutation.error)}</p>}
      <p className="admin-footnote">Giờ Việt Nam (UTC+07:00). Chọn voucher không giữ lượt. Thay đổi không làm đổi tiền của đơn đã tạo.</p>
      <div className="admin-actions"><button type="button" className="button outline" disabled={mutation.isPending} onClick={onCancel}>Đóng</button>{!legacy && <button className="button" disabled={mutation.isPending}>Lưu khuyến mãi</button>}</div>
    </form>
  </Modal>;
}
