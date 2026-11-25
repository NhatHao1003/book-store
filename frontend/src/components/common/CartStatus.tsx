import { useCart } from '../../hooks/useCart';
import { apiError } from '../../api/axiosClient';

export default function CartStatus() {
  const { loading, error, refresh } = useCart();
  return error ? (
    <div
      className="container demo-notice"
      role="alert"
    >
      {apiError(error)} <button onClick={() => void refresh()}>Thử lại</button>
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
