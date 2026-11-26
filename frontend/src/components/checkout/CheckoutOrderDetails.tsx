import { PackageCheck } from 'lucide-react';
import type { OrderReceipt } from '../../api/contracts';
import { formatCurrency as money } from '../../utils/formatCurrency';

export default function CheckoutOrderDetails({ order }: { order: OrderReceipt }) {
  return (
    <section className="panel checkout-result-card" aria-labelledby="checkout-order-title">
      <header className="checkout-card-heading">
        <h2 id="checkout-order-title"><PackageCheck size={20} />Thông tin đơn hàng</h2>
        <span className="checkout-order-code">{order.code}</span>
      </header>
      <dl className="checkout-detail-list">
        <div><dt>Người nhận</dt><dd>{order.receiverName}</dd></div>
        {order.receiverPhone && <div><dt>Số điện thoại</dt><dd>{order.receiverPhone}</dd></div>}
        {order.shippingAddress && <div><dt>Địa chỉ giao</dt><dd>{order.shippingAddress}</dd></div>}
        <div><dt>Số lượng</dt><dd>{order.count} cuốn sách</dd></div>
        <div><dt>Ngày đặt</dt><dd>{new Date(order.createdAt).toLocaleDateString('vi-VN')}</dd></div>
      </dl>
      <dl className="checkout-detail-list checkout-order-totals">
        <div><dt>Tiền sách</dt><dd>{money(order.subtotal)}</dd></div>
        <div><dt>Phí vận chuyển</dt><dd>{order.shippingFee === 0 ? 'Miễn phí' : money(order.shippingFee)}</dd></div>
        {order.discountAmount > 0 && <div><dt>Giảm giá</dt><dd className="green">−{money(order.discountAmount)}</dd></div>}
        <div className="checkout-grand-total"><dt>Tổng thanh toán</dt><dd>{money(order.total)}</dd></div>
      </dl>
      {order.note && <p className="checkout-result-note">Ghi chú: {order.note}</p>}
    </section>
  );
}
