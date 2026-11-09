import {
  ArrowLeft,
  Minus,
  Plus,
  Trash2,
  ShoppingBag,
  Leaf,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import { Popconfirm } from 'antd';
import { useCart } from '../../hooks/useCart';
import { formatCurrency as money } from '../../utils/formatCurrency';
import BookCover from '../../components/book/BookCover';
import CheckoutSteps from '../../components/common/CheckoutSteps';
import OrderSummary from '../../components/cart/OrderSummary';

export default function CartPage() {
  const { items, count, update, remove, busy, loading, error } = useCart();
  if (loading || error) return null;
  return (
    <main className="container inner-page">
      <div className="breadcrumb">
        <Link to="/">Trang chủ</Link>
        <span>/</span>
        <span>Giỏ hàng</span>
      </div>
      <CheckoutSteps step={1} />
      <div className="page-title">
        <span className="eyebrow">NHỮNG TRANG SÁCH BẠN ĐÃ CHỌN</span>
        <h1>
          Giỏ hàng của bạn <small>({count} cuốn)</small>
        </h1>
        <p>Kiểm tra lại một chút, rồi mang cả thế giới tri thức về nhà.</p>
      </div>
      {items.length ? (
        <div
          className={`
            purchase-layout tw-grid tw-grid-cols-[minmax(0,_1fr)_345px]
            tw-gap-[25px] tw-items-start
            compact:tw-grid-cols-[minmax(0,_1fr)_310px] compact:tw-gap-[18px]
            tablet:tw-grid-cols-[1fr]
          `}
        >
          <div>
            <section className="cart-list panel">
              <div className="cart-table-heading">
                <span>Sản phẩm</span>
                <span>Số lượng</span>
                <span>Thành tiền</span>
                <span />
              </div>
              {items.map(({ book, quantity, available }) => (
                <article
                  className="cart-row"
                  key={book.id}
                >
                  <div
                    className={`
                      cart-product tw-flex tw-gap-[17px] tw-items-center tw-min-w-0
                      compact:tw-col-[1] tablet:tw-gap-3
                    `}
                  >
                    <BookCover
                      book={book}
                      small
                    />
                    <div>
                      <small className="green">{book.category}</small>
                      <h2>{book.title}</h2>
                      <p>{book.author}</p>
                      <strong>{money(book.price)}</strong>{' '}
                      <del>{money(book.originalPrice)}</del>
                      <small className="stock-note">
                        {available
                          ? `Còn ${book.stock} cuốn`
                          : `Không khả dụng hoặc vượt tồn (${book.stock} cuốn)`}
                      </small>
                    </div>
                  </div>
                  <div className="quantity-control">
                    <button
                      aria-label={`Giảm số lượng ${book.title}`}
                      disabled={busy || quantity <= 1}
                      onClick={() => update(book.id, quantity - 1)}
                    >
                      <Minus size={14} />
                    </button>
                    <input
                      aria-label={`Số lượng ${book.title}`}
                      type="number"
                      disabled={busy}
                      min={1}
                      max={book.stock}
                      value={quantity}
                      onChange={(e) => update(book.id, Number(e.target.value))}
                    />
                    <button
                      aria-label={`Tăng số lượng ${book.title}`}
                      disabled={busy || quantity >= book.stock}
                      onClick={() => update(book.id, quantity + 1)}
                    >
                      <Plus size={14} />
                    </button>
                  </div>
                  <strong className="line-total">
                    {money(book.price * quantity)}
                  </strong>
                  <Popconfirm
                    title="Xóa sách khỏi giỏ?"
                    description={`Bạn muốn bỏ “${book.title}” khỏi giỏ hàng?`}
                    onConfirm={() => remove(book.id)}
                    okText="Xóa sách"
                    cancelText="Giữ lại"
                  >
                    <button
                      className="remove-button"
                      aria-label={`Xóa ${book.title}`}
                    >
                      <Trash2 size={18} />
                    </button>
                  </Popconfirm>
                </article>
              ))}
            </section>
            <div className="cart-bottom">
              <Link
                to="/"
                className="back-link"
              >
                <ArrowLeft size={16} /> Tiếp tục khám phá sách
              </Link>
              <span>
                <Leaf size={15} /> Mỗi cuốn sách, một hạt mầm tri thức
              </span>
            </div>
            <div className="note-box">
              <ShoppingBag size={21} />
              <div>
                <strong>Giỏ hàng được lưu theo phiên</strong>
                <p>
                  Bạn có thể tải lại trang mà không mất giỏ hàng. Đăng xuất sẽ
                  xóa giỏ hàng trong phiên.
                </p>
              </div>
            </div>
          </div>
          <OrderSummary />
        </div>
      ) : (
        <section className="empty-state panel">
          <span className="empty-icon">
            <ShoppingBag
              size={44}
              strokeWidth={1.3}
            />
          </span>
          <h2>Giỏ hàng đang chờ những cuốn sách hay</h2>
          <p>
            Hành trình mới bắt đầu từ một trang sách.
            <br />
            Khám phá tủ sách EcoBook và chọn cuốn sách dành cho bạn nhé.
          </p>
          <Link
            className="button"
            to="/"
          >
            Khám phá sách ngay <ArrowLeft size={16} />
          </Link>
        </section>
      )}
    </main>
  );
}
