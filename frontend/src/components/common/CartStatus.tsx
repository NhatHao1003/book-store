import { useCart } from '../../hooks/useCart';
import { apiError } from '../../api/axiosClient';

export default function CartStatus() {
  const { loading, error, refresh, mergePending, discardGuest } = useCart();
  return error || mergePending ? (
    <div
      className="container demo-notice"
      role="alert"
    >
      {error
        ? apiError(error)
        : 'Giỏ khách đang chờ gộp. Vui lòng đăng nhập đúng tài khoản để tiếp tục.'}{' '}
      <button onClick={() => void refresh()}>Thử lại</button>
      <button
        onClick={() => {
          if (window.confirm('Bỏ toàn bộ giỏ khách và trạng thái chờ gộp?'))
            discardGuest();
        }}
      >
        Bỏ giỏ khách
      </button>
    </div>
  ) : loading ? (
    <p
      className="container"
      role="status"
    >
      Đang tải giỏ hàng…
    </p>
  ) : null;
}
