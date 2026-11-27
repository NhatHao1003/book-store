import { ArrowRight } from 'lucide-react';
import { Link, useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import CheckoutSteps from '../../components/common/CheckoutSteps';
import CheckoutOrderDetails from '../../components/checkout/CheckoutOrderDetails';
import CheckoutPayment, { type TransferInfo } from '../../components/checkout/CheckoutPayment';
import { axiosClient, apiError } from '../../api/axiosClient';
import type { OrderReceipt } from '../../api/contracts';
import { useAppSelector } from '../../store/hooks';

export default function CheckoutSuccessPage() {
  const [params] = useSearchParams();
  const id = params.get('order');
  const token = useAppSelector((s) => s.auth.token);
  const validId = !!id && /^[1-9]\d{0,18}$/.test(id) && BigInt(id) <= 9223372036854775807n;
  const [pollStartedAt, setPollStartedAt] = useState(Date.now);
  useEffect(() => { setPollStartedAt(Date.now()); }, [id, token]);
  const query = useQuery({
    queryKey: ['order', id, token],
    enabled: validId && !!token,
    queryFn: async ({ signal }) =>
      (await axiosClient.get<OrderReceipt>(`/orders/${id}`, {
        signal, headers: { Authorization: `Bearer ${token}` },
      })).data,
    refetchInterval: (q) => q.state.data?.paymentMethod === 'SEPAY'
      && q.state.data.paymentStatus === 'UNPAID' && q.state.data.status !== 'CANCELLED'
      && Date.now() - pollStartedAt < 300000 ? 3000 : false,
  });
  const receipt = query.data;
  const waiting = receipt?.paymentMethod === 'SEPAY' && receipt.paymentStatus === 'UNPAID'
    && receipt.status !== 'CANCELLED';
  const transfer = useQuery({
    queryKey: ['sepay-payment', id, token],
    enabled: validId && !!token && waiting && !query.isError,
    retry: false,
    queryFn: async ({ signal }) => (await axiosClient.get<TransferInfo>(`/orders/${id}/sepay-payment`, {
      signal, headers: { Authorization: `Bearer ${token}` },
    })).data,
  });
  const paymentError = query.error || transfer.error;
  return (
    <main className="container inner-page checkout-result">
      {receipt ? (
        <>
          <header className="checkout-result-heading">
            <div>
              <span className="eyebrow">ĐƠN HÀNG ECOBOOK</span>
              <h1>{receipt.status === 'CANCELLED' ? 'Đơn hàng đã hủy'
                : receipt.paymentStatus === 'PAID' ? 'Đã thanh toán' : 'Đơn hàng đã được tạo'}</h1>
            </div>
            <CheckoutSteps step={3} />
          </header>
          <div className="checkout-result-layout">
            <CheckoutOrderDetails order={receipt} />
            <CheckoutPayment order={receipt} transfer={transfer.data}
              loading={transfer.isFetching} checking={query.isFetching}
              error={paymentError ? apiError(paymentError) : undefined}
              onCheck={() => {
                setPollStartedAt(Date.now());
                void query.refetch();
                if (transfer.isError) void transfer.refetch();
              }} />
          </div>
        </>
      ) : (
        <section className="panel checkout-result-empty">
          <CheckoutSteps step={3} />
          <h1>{query.isFetching ? 'Đang tải đơn hàng…' : 'Thông tin đơn hàng'}</h1>
          <p role="status">{query.error ? apiError(query.error)
            : !token ? 'Vui lòng đăng nhập tài khoản đã đặt hàng.'
              : !validId ? 'Mã đơn hàng không hợp lệ.' : ''}</p>
          {query.error && <button className="button" onClick={() => void query.refetch()}>Thử lại</button>}
          {!token && <Link className="button" to={'/login?redirect=' + encodeURIComponent(
            validId ? `/checkout/success?order=${id}` : '/checkout',
          )}>Đăng nhập</Link>}
        </section>
      )}
      <nav className="checkout-result-actions" aria-label="Thao tác sau đặt hàng">
        <Link to="/account?tab=orders" className="button outline">Xem lịch sử đơn hàng</Link>
        <Link to="/" className="checkout-continue-link">Tiếp tục khám phá sách <ArrowRight size={16} /></Link>
      </nav>
    </main>
  );
}
