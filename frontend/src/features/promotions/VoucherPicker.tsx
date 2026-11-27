import { useEffect, useRef, useState } from 'react';
import { Modal } from 'antd';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Tag } from 'lucide-react';
import { useAppSelector } from '../../store/hooks';
import { useCart } from '../../hooks/useCart';
import { apiError } from '../../api/axiosClient';
import type { AvailableVoucher } from '../../api/contracts';
import { formatCurrency as money } from '../../utils/formatCurrency';
import { getAvailableVouchers } from './promotionApi';

function reason(voucher: AvailableVoucher) {
  if (voucher.reasonCode === 'MIN_ORDER_NOT_MET') return `Mua thêm ${money(voucher.missingAmount)} để áp dụng`;
  return ({ EMPTY_CART: 'Thêm sách vào giỏ để áp dụng', USAGE_LIMIT_REACHED: 'Voucher đã hết lượt', DISABLED: 'Voucher đã tạm dừng', NOT_STARTED: 'Voucher chưa bắt đầu', EXPIRED: 'Voucher đã hết hạn' } as Record<string, string>)[voucher.reasonCode ?? ''] ?? 'Voucher chưa đủ điều kiện áp dụng';
}

export default function VoucherPicker({ open, onClose }: { open: boolean; onClose: () => void }) {
  const user = useAppSelector(s => s.auth.user);
  const token = useAppSelector(s => s.auth.token);
  const { cart, busy, loading, error: cartError, mergePending, applyPromotion } = useCart();
  const client = useQueryClient();
  const owner = user ? `account:${user.id}` : 'guest';
  const actor = `${owner}:${token}`;
  const current = useRef({ actor, open });
  current.current = { actor, open };
  const [selection, setSelection] = useState<{ actor: string; code: string } | null>(null);
  const [failure, setFailure] = useState<{ actor: string; message: string } | null>(null);
  const eligibleUser = user?.role === 'CUSTOMER' && !!token;
  const selecting = selection?.actor === actor;
  const query = useQuery({
    queryKey: ['available-vouchers', owner, token, {
      items: cart?.items.map(i => [i.book.id, i.quantity]), subtotal: cart?.subtotal, promotionCode: cart?.promotionCode,
    }],
    enabled: open && eligibleUser && !!cart && !loading && !cartError && !mergePending,
    queryFn: ({ signal }) => getAvailableVouchers(token!, signal),
    staleTime: 0, retry: false, refetchOnMount: 'always',
  });
  useEffect(() => {
    current.current = { actor, open };
    setFailure(null);
    return () => {
      current.current = { actor: '', open: false };
      void client.cancelQueries({ queryKey: ['available-vouchers', owner, token] });
    };
  }, [open, owner, token, client]);
  // Keep callbacks from an old account or a closed modal from affecting the next view.
  const isCurrent = () => current.current.actor === actor && current.current.open;
  const select = async (code: string) => {
    if (busy || selecting) return;
    setFailure(null); setSelection({ actor, code });
    try {
      await applyPromotion(code);
      if (isCurrent()) onClose();
    } catch (error) {
      if (isCurrent()) {
        setFailure({ actor, message: apiError(error) });
        void query.refetch();
      }
    } finally {
      setSelection(previous => previous?.actor === actor ? null : previous);
    }
  };
  return <Modal open={open} title="Chọn voucher" footer={null} onCancel={onClose} closable={!selecting} maskClosable={!selecting} keyboard={!selecting} width={620}>
    {!eligibleUser ? <p>Đăng nhập tài khoản Customer để chọn voucher.</p>
      : mergePending ? <p role="status">Vui lòng hoàn tất gộp giỏ trước khi chọn voucher.</p>
        : cartError ? <p role="alert">{apiError(cartError)}</p>
          : loading || query.isPending ? <p role="status">Đang tải voucher…</p>
            : query.isError ? <div><p role="alert">{apiError(query.error)}</p><button className="button outline" onClick={() => void query.refetch()}>Thử lại</button></div>
              : <div className="voucher-list">
                {failure?.actor === actor && <p className="field-error" role="alert">{failure.message}</p>}
                {!query.data?.length && <p>Chưa có voucher khả dụng</p>}
                {query.data?.map(voucher => {
                  const selected = cart?.promotionCode === voucher.code;
                  return <article className={`voucher-option${voucher.eligible ? '' : ' voucher-unavailable'}`} key={voucher.id}>
                    <div className="voucher-symbol" aria-hidden="true"><Tag size={24} /></div>
                    <div className="voucher-details"><strong>{voucher.name}</strong><code>{voucher.code}</code>
                      <p>{voucher.discountType === 'PERCENT' ? `Giảm ${voucher.discountValue}%` : `Giảm ${money(voucher.discountValue)}`}</p>
                      {voucher.maxDiscountAmount != null && <small>Tối đa {money(voucher.maxDiscountAmount)}</small>}
                      <small>Đơn sách từ {money(voucher.minOrderValue)}</small>
                      <small>Hết hạn: {new Date(voucher.endAt).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' })} (giờ Việt Nam)</small>
                      {!voucher.eligible && <p className="voucher-reason">{reason(voucher)}</p>}
                      {voucher.eligible && <small>Dự kiến giảm {money(voucher.discountAmount)}</small>}
                    </div>
                    <button type="button" className="button outline" disabled={!voucher.eligible || busy || selecting || selected} aria-label={selected ? `Đang áp dụng ${voucher.code}` : `Chọn ${voucher.code}`} onClick={() => void select(voucher.code)}>
                      {selected ? 'Đang áp dụng' : selecting && selection.code === voucher.code ? 'Đang áp dụng…' : 'Chọn'}
                    </button>
                  </article>;
                })}
                <p className="muted voucher-note">Voucher được kiểm tra lại khi đặt hàng. Chọn voucher chưa giữ lượt sử dụng.</p>
              </div>}
  </Modal>;
}
