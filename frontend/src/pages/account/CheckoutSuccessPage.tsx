import { CircleCheck, ArrowRight } from 'lucide-react';
import { Link, useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import CheckoutSteps from '../../components/common/CheckoutSteps';
import { formatCurrency as money } from '../../utils/formatCurrency';
import { axiosClient, apiError } from '../../api/axiosClient';
import type { OrderReceipt } from '../../api/contracts';
import { useAppSelector } from '../../store/hooks';

export default function CheckoutSuccessPage() {
  const [params] = useSearchParams();
  const id = params.get('order');
  const token = useAppSelector((s) => s.auth.token);
  const query = useQuery({
    queryKey: ['order', id, token],
    enabled: !!id && !!token,
    queryFn: async () =>
      (await axiosClient.get<OrderReceipt>(`/orders/${id}`)).data,
  });
  const receipt = query.data;
  return (
    <main className="container inner-page">
      <CheckoutSteps step={3} />
      <section className="success-panel panel">
        {receipt ? (
          <>
            <span className="success-icon">
              <CircleCheck
                size={54}
                strokeWidth={1.4}
              />
            </span>
            <span className="eyebrow">CẢM ƠN BẠN ĐÃ GHÉ ECOBOOK</span>
            <h1>Đặt hàng thành công!</h1>
            <p>
              Cảm ơn {receipt.receiverName}. Đơn hàng đã được lưu và đang chờ
              xác nhận.
            </p>
            <div className="receipt">
              <div>
                <span>Mã đơn hàng</span>
                <strong>{receipt.code}</strong>
              </div>
              <div>
                <span>Sách đã chọn</span>
                <strong>{receipt.count} cuốn</strong>
              </div>
              <div>
                <span>Tổng thanh toán</span>
                <strong>{money(receipt.total)}</strong>
              </div>
              <div>
                <span>Thanh toán</span>
                <strong>COD · Chưa thanh toán</strong>
              </div>
            </div>
            <p>Vui lòng giữ mã đơn để đối chiếu khi nhận hàng.</p>
          </>
        ) : (
          <>
            <h1>
              {query.isFetching ? 'Đang tải đơn hàng…' : 'Thông tin đơn hàng'}
            </h1>
            <p role="status">
              {query.error
                ? apiError(query.error)
                : !token
                  ? 'Vui lòng đăng nhập tài khoản đã đặt hàng.'
                  : !id
                    ? 'Chưa có mã đơn hàng để hiển thị.'
                    : ''}
            </p>
            {query.error && (
              <button
                className="button"
                onClick={() => void query.refetch()}
              >
                Thử lại
              </button>
            )}
            {!token && (
              <Link
                className="button"
                to="/login"
              >
                Đăng nhập
              </Link>
            )}
          </>
        )}
        <div className="tw-flex tw-gap-3 tw-justify-center tw-flex-wrap">
          <Link
            to="/account"
            className="button outline"
          >
            Xem lịch sử đơn hàng
          </Link>
          <Link
            to="/"
            className="button"
          >
            Tiếp tục khám phá sách <ArrowRight size={17} />
          </Link>
        </div>
      </section>
    </main>
  );
}
