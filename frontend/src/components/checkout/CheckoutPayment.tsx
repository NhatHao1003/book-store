import { Banknote, CircleCheck, ExternalLink, ShieldCheck, XCircle } from 'lucide-react';
import type { OrderReceipt } from '../../api/contracts';
import { formatCurrency as money } from '../../utils/formatCurrency';

export interface TransferInfo {
  qrUrl: string;
  bankCode: string;
  accountNumber: string;
  accountName: string;
  transferContent: string;
  amount: number;
}

interface Props {
  order: OrderReceipt;
  transfer?: TransferInfo;
  loading: boolean;
  checking: boolean;
  error?: string;
  onCheck: () => void;
}

export default function CheckoutPayment({ order, transfer, loading, checking, error, onCheck }: Props) {
  const paid = order.paymentStatus === 'PAID';
  const cancelled = order.status === 'CANCELLED';
  const waiting = order.paymentMethod === 'SEPAY' && order.paymentStatus === 'UNPAID' && !cancelled;
  const bankLink = transfer ? 'https://dl.vietqr.io/pay?' + new URLSearchParams({
    app: 'bidv',
    ba: `${transfer.accountNumber}@${transfer.bankCode.toLowerCase()}`,
    am: String(transfer.amount),
    tn: transfer.transferContent,
    bn: transfer.accountName,
    url: new URL(`/checkout/success?order=${order.id}`, window.location.origin).href,
  }).toString() : undefined;
  return (
    <section className="panel checkout-result-card checkout-payment-card" aria-labelledby="checkout-payment-title">
      <header className="checkout-card-heading">
        <h2 id="checkout-payment-title"><Banknote size={20} />Thanh toán</h2>
        <span className={`checkout-payment-status${paid ? ' is-paid' : ''}`} role="status">
          {order.paymentMethod === 'SEPAY' ? 'SePay' : 'COD'} · {paid ? 'Đã thanh toán' : 'Chưa thanh toán'}
        </span>
      </header>
      {waiting ? (
        <>
          <p className="checkout-result-note">Quét QR bằng ứng dụng ngân hàng để thanh toán.</p>
          {transfer && !error && (
            <div className="checkout-transfer-layout">
              <div className="checkout-qr-frame">
                <img src={transfer.qrUrl} alt="Mã QR chuyển khoản" width={208} height={208} />
                <a className="button checkout-open-bank" href={bankLink} rel="noreferrer">
                  Mở BIDV SmartBanking <ExternalLink size={14} aria-hidden="true" />
                </a>
                <span>Dùng trên điện thoại đã cài BIDV.<br />Kiểm tra và xác nhận trong ứng dụng.</span>
              </div>
              <dl className="checkout-bank-details">
                <div><dt>Số tiền cần chuyển</dt><dd className="checkout-payment-amount">{money(transfer.amount)}</dd></div>
                <div><dt>Ngân hàng</dt><dd>{transfer.bankCode}</dd></div>
                <div><dt>Tài khoản nhận</dt><dd className="checkout-account-number">{transfer.accountNumber}</dd></div>
                <div><dt>Chủ tài khoản</dt><dd>{transfer.accountName}</dd></div>
                <div className="checkout-transfer-reference"><dt>Nội dung chuyển khoản</dt><dd><strong>{transfer.transferContent}</strong></dd></div>
              </dl>
            </div>
          )}
          {loading && <p className="checkout-result-note" role="status">Đang tải thông tin chuyển khoản…</p>}
          {error && <p className="field-error" role="alert">{error}</p>}
          <div className="checkout-payment-footer">
            <p><ShieldCheck size={17} />Chưa cập nhật? Kiểm tra trạng thái trước khi chuyển thêm tiền.</p>
            <button className="button" disabled={checking} onClick={onCheck}>
              {checking ? 'Đang kiểm tra…' : 'Kiểm tra lại'}
            </button>
          </div>
        </>
      ) : (
        <div className="checkout-payment-confirmation">
          {cancelled ? <XCircle size={44} /> : paid ? <CircleCheck size={44} /> : <Banknote size={44} />}
          <h3>{cancelled ? 'Đơn hàng đã hủy' : paid ? 'Đã nhận thanh toán' : 'Thanh toán khi nhận hàng'}</h3>
          <strong className="checkout-payment-amount">{money(order.total)}</strong>
          <p>{cancelled ? 'Vui lòng không chuyển tiền cho đơn hàng này.'
            : paid ? 'Cửa hàng đã ghi nhận thanh toán và bạn đã bị lừa. Bạn có thể theo dõi đơn trong tài khoản.'
              : 'Bạn thanh toán cho người giao hàng khi nhận sách.'}</p>
        </div>
      )}
    </section>
  );
}
