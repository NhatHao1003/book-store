import { ArrowRight, ShieldCheck, Tag, Truck, X } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useState } from 'react';
import { Button } from 'antd';
import { useCart } from '../../hooks/useCart';
import { apiError } from '../../api/axiosClient';
import { useAppSelector } from '../../store/hooks';
import { formatCurrency as money } from '../../utils/formatCurrency';
import VoucherPicker from '../../features/promotions/VoucherPicker';

export default function OrderSummary({
  checkout = false,
  submitting = false,
}: {
  checkout?: boolean;
  submitting?: boolean;
}) {
  const { cart, count, busy, applyPromotion, removePromotion } = useCart();
  const user = useAppSelector((s) => s.auth.user);
  const [code, setCode] = useState('');
  const [error, setError] = useState('');
  const [applying, setApplying] = useState(false);
  const [pickerOpen, setPickerOpen] = useState(false);
  if (!cart) return null;
  const unavailable = cart.items.some((i) => !i.available);
  const apply = async () => {
    setApplying(true);
    setError('');
    try {
      if (cart.promotionCode) await removePromotion();
      else await applyPromotion(code);
    } catch (e) {
      setError(apiError(e));
    } finally {
      setApplying(false);
    }
  };
  return (
    <aside className="summary panel">
      <h2>Tóm tắt đơn hàng</h2>
      <p className="muted">{count} cuốn sách đang chờ bạn</p>
      <div className="summary-line">
        <span>Tạm tính</span>
        <b>{money(cart.subtotal)}</b>
      </div>
      <div className="summary-line">
        <span>Phí giao hàng</span>
        <b>{cart.shippingFee === 0 ? 'Miễn phí' : money(cart.shippingFee)}</b>
      </div>
      {cart.discountAmount > 0 && (
        <div className="summary-line green">
          <span>Giảm giá</span>
          <b>−{money(cart.discountAmount)}</b>
        </div>
      )}
      <div className="shipping-hint">
        <Truck size={17} />
        <span>
          {cart.subtotal < cart.freeShippingThreshold ? (
            <>
              Thêm{' '}
              <strong>
                {money(cart.freeShippingThreshold - cart.subtotal)}
              </strong>{' '}
              để được miễn phí giao hàng.
            </>
          ) : (
            'Đơn hàng được miễn phí giao hàng!'
          )}
        </span>
      </div>
      <div className="shipping-meter">
        <span
          style={{
            width: `${Math.min((cart.subtotal / cart.freeShippingThreshold) * 100, 100)}%`,
          }}
        />
      </div>
      <div className="coupon">
        <label htmlFor="coupon">
          <Tag size={15} /> Mã giảm giá
        </label>
        {user?.role === 'CUSTOMER' && <Button htmlType="button" className="voucher-open" disabled={busy || applying || submitting} onClick={() => setPickerOpen(true)}>Chọn voucher</Button>}
        <div>
          <input
            id="coupon"
            value={cart.promotionCode ?? code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="Nhập mã giảm giá"
            disabled={!!cart.promotionCode || applying}
          />
          <Button
            htmlType="button"
            aria-label={cart.promotionCode ? 'Bỏ mã giảm giá' : 'Áp dụng mã'}
            disabled={applying || busy || !count || user?.role !== 'CUSTOMER'}
            onClick={() => void apply()}
          >
            {cart.promotionCode ? (
              <X size={16} />
            ) : applying ? (
              'Đang kiểm tra…'
            ) : (
              'Áp dụng'
            )}
          </Button>
        </div>
        <small
          className={error ? 'field-error' : 'muted'}
          role="status"
        >
          {error ||
            (cart.promotionCode
              ? `Đã áp dụng ${cart.promotionCode}`
              : user?.role === 'CUSTOMER'
                ? 'Mã giảm giá sẽ được kiểm tra tại cửa hàng.'
                : 'Đăng nhập Customer để áp dụng mã giảm giá.')}
        </small>
      </div>
      <VoucherPicker open={pickerOpen} onClose={() => setPickerOpen(false)} />
      <div className="summary-total">
        <span>Tổng thanh toán</span>
        <strong>{money(cart.total)}</strong>
      </div>
      {unavailable && (
        <p className="field-error">
          Có sách không khả dụng hoặc vượt tồn kho. Vui lòng sửa giỏ hàng.
        </p>
      )}
      <small className="tax-note">
        Giá và ưu đãi được xác nhận lại khi đặt hàng
      </small>
      {checkout ? (
        <Button
          className="button full"
          type="primary"
          htmlType="submit"
          form="checkout-form"
          disabled={
            submitting ||
            applying ||
            busy ||
            unavailable ||
            !count ||
            user?.role !== 'CUSTOMER'
          }
        >
          {submitting ? 'Đang đặt hàng…' : 'Xác nhận đặt hàng'}{' '}
          <ArrowRight size={17} />
        </Button>
      ) : (
        <Link
          className={`button full ${count && !busy && !unavailable ? '' : 'disabled'}`}
          to="/checkout"
        >
          Tiến hành thanh toán <ArrowRight size={17} />
        </Link>
      )}
      <p className="safe-note">
        <ShieldCheck size={14} /> Thanh toán khi nhận hàng · COD
      </p>
    </aside>
  );
}
