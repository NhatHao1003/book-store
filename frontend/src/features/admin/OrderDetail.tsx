import { useState } from 'react';
import { Modal } from 'antd';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { transitionOrder } from './adminApi';
import { dateTime, orderLabels, Pager, StatusBadge } from './adminUi';
import { formatCurrency } from '../../utils/formatCurrency';
import { apiError } from '../../api/axiosClient';
import type { OrderDetail as OrderDetailData, OrderStatus } from './adminTypes';

export default function OrderDetail({ order: data, onChanged, onClose }: { order: OrderDetailData; onChanged: () => void; onClose: () => void }) {
  const { order } = data;
  const client = useQueryClient();
  const [reason, setReason] = useState('');
  const [cancelling, setCancelling] = useState(false);
  const [invalid, setInvalid] = useState(false);
  const [page, setPage] = useState(0);
  const itemPage = Math.min(page, Math.max(0, Math.ceil(order.items.length / 15) - 1));
  const canCancel = ['PENDING', 'CONFIRMED'].includes(order.status) && order.paymentStatus === 'UNPAID';
  const showCancellation = cancelling && canCancel;
  const next: Partial<Record<OrderStatus, OrderStatus>> = { PENDING: 'CONFIRMED', CONFIRMED: 'SHIPPING', SHIPPING: 'DELIVERED' };
  const actions: Record<string, string> = { CONFIRMED: 'Xác nhận đơn', SHIPPING: 'Chuyển sang đang giao', DELIVERED: 'Hoàn tất & ghi nhận đã thu tiền' };
  const mutation = useMutation({ mutationFn: (targetStatus: OrderStatus) => transitionOrder(order.id, { expectedStatus: order.status, targetStatus, reason: targetStatus === 'CANCELLED' ? reason.trim() : undefined }),
    onSuccess: (_, targetStatus) => {
      setCancelling(false); onChanged();
      if (targetStatus === 'CANCELLED') {
        void client.invalidateQueries({ queryKey: ['admin', 'books'] });
        void client.invalidateQueries({ queryKey: ['books'] });
        void client.invalidateQueries({ queryKey: ['book'] });
      }
    },
    onError: () => { void client.invalidateQueries({ queryKey: ['admin', 'order', order.id] }); void client.invalidateQueries({ queryKey: ['admin', 'orders'] }); } });
  return <Modal open title={`Đơn #${order.id}`} footer={null} onCancel={mutation.isPending ? undefined : onClose} closable={!mutation.isPending} maskClosable={!mutation.isPending} width={760}>
    <div className="admin-order-detail"><p className="admin-detail-meta">{order.code} · {dateTime(order.createdAt)} · {order.paymentMethod}</p><StatusBadge status={order.status} />
      <h3>Thông tin giao hàng</h3><p><strong>{order.receiverName}</strong> · {data.receiverPhone}<br />{data.email}<br />{data.shippingAddress}</p>{data.note && <p>Ghi chú: {data.note}</p>}
      <h3>Sách trong đơn</h3><div className="admin-table-wrap admin-order-items" key={itemPage} role="region" aria-label="Sách trong đơn" tabIndex={0}><table className="admin-table"><thead><tr><th>Sách</th><th>SL</th><th>Thành tiền</th></tr></thead><tbody>{order.items.slice(itemPage * 15, (itemPage + 1) * 15).map((item, i) => <tr key={`${item.bookId}-${i}`}><td>{item.bookTitle}<small>{formatCurrency(item.unitPrice)} / cuốn</small></td><td>{item.quantity}</td><td>{formatCurrency(item.lineTotal)}</td></tr>)}</tbody></table></div>
      {order.items.length > 15 && <Pager page={itemPage} totalPages={Math.ceil(order.items.length / 15)} totalItems={order.items.length} onPage={setPage} />}
      <dl className="admin-totals"><div><dt>Tiền sách</dt><dd>{formatCurrency(order.subtotal)}</dd></div><div><dt>Giảm giá</dt><dd>−{formatCurrency(order.discountAmount)}</dd></div><div><dt>Phí giao hàng</dt><dd>{formatCurrency(order.shippingFee)}</dd></div><div className="admin-total"><dt>Tổng thanh toán</dt><dd>{formatCurrency(order.total)}</dd></div></dl><StatusBadge status={order.paymentStatus} />
      <h3>Lịch sử xử lý</h3><ol className="admin-timeline">{data.history.map((h, i) => <li key={i}><strong>{orderLabels[h.status] ?? h.status}</strong><small>{dateTime(h.changedAt)} · {h.changedByName ?? 'Dữ liệu lịch sử'}</small>{h.note && <p>{h.note}</p>}</li>)}</ol>
      {showCancellation && <form id="cancel-order" onSubmit={e => { e.preventDefault(); if (!reason.trim()) { setInvalid(true); return; } mutation.mutate('CANCELLED'); }}><label className="admin-cancel-label">Lý do hủy<textarea autoFocus required maxLength={255} rows={3} value={reason} onChange={e => { setReason(e.target.value); setInvalid(false); }} /></label><p className="admin-footnote">Hủy đơn sẽ hoàn tồn kho và lượt sử dụng mã giảm giá đúng một lần.</p>{invalid && <p role="alert">Vui lòng nhập lý do hủy.</p>}</form>}
      {mutation.error && <p role="alert" className="admin-error">{apiError(mutation.error)}</p>}
      <div className="admin-actions">{!showCancellation && canCancel && <button className="button outline admin-danger" onClick={() => setCancelling(true)} disabled={mutation.isPending}>Hủy đơn</button>}
        {showCancellation ? <><button className="button outline" disabled={mutation.isPending} onClick={() => setCancelling(false)}>Quay lại</button><button className="button admin-danger" type="submit" form="cancel-order" disabled={mutation.isPending}>Xác nhận hủy đơn</button></> : next[order.status] && <button className="button" disabled={mutation.isPending} onClick={() => mutation.mutate(next[order.status]!)}>{mutation.isPending ? 'Đang cập nhật…' : actions[next[order.status]!]}</button>}</div>
    </div>
  </Modal>;
}
