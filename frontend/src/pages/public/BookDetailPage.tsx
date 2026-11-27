import { useEffect, useRef, useState } from 'react';
import { Link, useParams, useLocation } from 'react-router-dom';
import { trackEvent } from '../../features/tracking/trackEvent';
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  Check,
  Minus,
  Plus,
  ShieldCheck,
  ShoppingCart,
  Star,
  Truck,
} from 'lucide-react';
import { useBookDetail } from '../../hooks/useCatalog';
import { useCart } from '../../hooks/useCart';
import { asBook, type BookResponse } from '../../api/contracts';
import { apiError } from '../../api/axiosClient';
import { formatCurrency as money } from '../../utils/formatCurrency';
import BookCover from '../../components/book/BookCover';
import FavoriteButton from '../../components/book/FavoriteButton';
import BookReviews from '../../features/reviews/BookReviews';

export default function BookDetailPage() {
  const { id } = useParams();
  const query = useBookDetail(id);
  const invalidId = !id || !/^[1-9]\d*$/.test(id) || Number(id) > 2147483647;
  const location = useLocation();
  const view = useRef<{ key: string; eventId: string } | null>(null);
  useEffect(() => {
    if (invalidId || !query.data || query.isError || query.data.id !== Number(id)) return;
    const key = location.key + ':' + id;
    if (view.current?.key === key) return;
    view.current = { key, eventId: crypto.randomUUID() };
    const source = location.state?.trackingSource;
    void trackEvent({ eventId: view.current.eventId, eventType: 'BOOK_VIEW', bookId: query.data.id,
      source: source === 'SEARCH' || source === 'CHAT' ? source : 'CATALOG' });
  }, [id, invalidId, location.key, location.state, query.data, query.isError]);

  useEffect(() => {
    document.title = query.data
      ? `${query.data.title} | EcoBook`
      : 'Chi tiết sách | EcoBook';
    return () => {
      document.title = 'EcoBook — Tri thức xanh, sống đẹp';
    };
  }, [query.data]);

  if (invalidId || query.isError) {
    return (
      <main className="container inner-page">
        <section className="empty-state panel">
          <BookOpen
            size={44}
            strokeWidth={1.4}
          />
          <h1>Chưa thể mở cuốn sách này</h1>
          <p role="alert">
            {invalidId ? 'Đường dẫn sách không hợp lệ.' : apiError(query.error)}
          </p>
          {!invalidId && (
            <button
              className="button outline"
              onClick={() => void query.refetch()}
            >
              Thử lại
            </button>
          )}
          <Link
            className="button"
            to="/"
          >
            Khám phá sách khác <ArrowRight size={17} />
          </Link>
        </section>
      </main>
    );
  }

  if (query.isPending) {
    return (
      <main className="container inner-page">
        <section
          className="panel detail-loading"
          role="status"
          aria-live="polite"
        >
          <BookOpen size={34} />
          <h1>Đang mở trang sách…</h1>
          <p>Đang tải thông tin từ cửa hàng.</p>
        </section>
      </main>
    );
  }

  return (
    <BookDetail
      key={query.data.id}
      data={query.data}
      refresh={() => void query.refetch()}
    />
  );
}

function BookDetail({
  data,
  refresh,
}: {
  data: BookResponse;
  refresh: () => void;
}) {
  const book = asBook(data);
  const { add, items, busy, cart } = useCart();
  const [quantity, setQuantity] = useState(1);
  const [added, setAdded] = useState(false);
  const [error, setError] = useState('');
  const alreadyInCart =
    items.find((item) => item.book.id === book.id)?.quantity ?? 0;
  const remaining = Math.max(0, Math.min(book.stock, 999) - alreadyInCart);
  const selected = Math.min(quantity, Math.max(1, remaining));
  const discount =
    data.originalPrice > data.price
      ? Math.round((1 - data.price / data.originalPrice) * 100)
      : 0;
  const categoryUrl = '/?category=' + encodeURIComponent(data.category);

  const changeQuantity = (value: number) => {
    if (Number.isInteger(value) && value > 0 && value <= remaining) {
      setQuantity(value);
      setAdded(false);
    }
  };

  const addToCart = async () => {
    if (busy || remaining === 0) return;
    setError('');
    try {
      await add(book, selected);
      setAdded(true);
    } catch (e) {
      setError(apiError(e));
      refresh();
    }
  };

  return (
    <main className="container inner-page book-detail-page">
      <nav
        className="breadcrumb"
        aria-label="Đường dẫn"
      >
        <Link to="/">Trang chủ</Link>
        <span>/</span>
        <Link to={categoryUrl}>{data.category}</Link>
        <span>/</span>
        <span>Chi tiết sách</span>
      </nav>

      <section
        className={`
          detail-product tw-grid
          tw-grid-cols-[minmax(240px,_0.85fr)_minmax(0,_1.25fr)] tw-gap-12
          tw-p-9 below-lg:tw-grid-cols-[minmax(0,_0.8fr)_minmax(0,_1.2fr)]
          below-lg:tw-gap-6 below-lg:tw-p-6
          below-md:tw-grid-cols-[minmax(0,_1fr)] below-md:tw-p-[18px] panel
        `}
      >
        <div className="detail-gallery">
          <div className="detail-cover">
            <BookCover book={book} />
            <span className="book-tag">{book.tag}</span>
            {discount > 0 && <span className="discount">−{discount}%</span>}
          </div>
          <p>
            <BookOpen size={16} /> Mở một trang sách, chạm một thế giới
          </p>
        </div>

        <div className="detail-info tw-min-w-0">
          <Link
            className="eyebrow"
            to={categoryUrl}
          >
            {data.category}
          </Link>
          <h1>{book.title}</h1>
          <p className="detail-author">
            Tác giả: <strong>{book.author}</strong>
          </p>
          <div
            className={`
              detail-rating tw-flex tw-items-center tw-gap-2 tw-flex-wrap
              tw-text-[14px] tw-text-muted
            `}
          >
            <Star
              size={17}
              fill="currentColor"
            />
            <strong>{data.reviewCount > 0 ? `${data.rating.toFixed(1)}/5` : 'Chưa có đánh giá'}</strong>
            <a href="#book-reviews">{data.reviewCount} đánh giá của độc giả</a>
          </div>

          <div className="detail-pricing">
            <strong>{money(book.price)}</strong>
            {discount > 0 && (
              <>
                <del>{money(book.originalPrice)}</del>
                <span>Tiết kiệm {money(book.originalPrice - book.price)}</span>
              </>
            )}
          </div>

          <dl className="detail-specs">
            <div>
              <dt>Nhà xuất bản</dt>
              <dd>{data.publisher || 'Đang cập nhật'}</dd>
            </div>
            <div>
              <dt>Thể loại</dt>
              <dd>
                <Link to={categoryUrl}>{data.category}</Link>
              </dd>
            </div>
            <div>
              <dt>Tình trạng</dt>
              <dd className={book.stock > 0 ? 'green' : 'field-error'}>
                {book.stock > 0 ? `Còn ${book.stock} cuốn` : 'Tạm hết hàng'}
              </dd>
            </div>
          </dl>

          <div
            className={`
              detail-purchase tw-flex tw-flex-wrap tw-items-center tw-gap-3
              tw-mx-0 tw-my-[22px]
            `}
          >
            <label htmlFor="detail-quantity">Số lượng</label>
            <div className="quantity-control">
              <button
                aria-label="Giảm số lượng"
                disabled={busy || selected <= 1 || remaining === 0}
                onClick={() => changeQuantity(selected - 1)}
              >
                <Minus size={16} />
              </button>
              <input
                id="detail-quantity"
                type="number"
                min={1}
                max={Math.max(1, remaining)}
                value={selected}
                disabled={busy || remaining === 0}
                onChange={(e) => changeQuantity(Number(e.target.value))}
              />
              <button
                aria-label="Tăng số lượng"
                disabled={busy || selected >= remaining}
                onClick={() => changeQuantity(selected + 1)}
              >
                <Plus size={16} />
              </button>
            </div>
            <span>
              {alreadyInCart > 0
                ? `Đã có ${alreadyInCart} cuốn trong giỏ`
                : 'Chọn số lượng bạn muốn mua'}
            </span>
          </div>

          <div className="detail-actions tw-flex tw-flex-wrap tw-gap-3">
            <FavoriteButton id={book.id} title={book.title} />
            <button
              className="button"
              disabled={busy || remaining === 0}
              onClick={() => void addToCart()}
            >
              {added ? <Check size={18} /> : <ShoppingCart size={18} />}
              {busy
                ? 'Đang thêm…'
                : book.stock === 0
                  ? 'Tạm hết hàng'
                  : remaining === 0
                    ? 'Đã đạt số lượng tồn'
                    : 'Thêm vào giỏ hàng'}
            </button>
            <Link
              className="button outline"
              to="/cart"
            >
              Xem giỏ hàng <ArrowRight size={17} />
            </Link>
          </div>
          <div
            className="detail-feedback"
            aria-live="polite"
          >
            {error ? (
              <p
                className="field-error"
                role="alert"
              >
                {error}
              </p>
            ) : added ? (
              <p className="green">Đã thêm sách vào giỏ hàng của bạn.</p>
            ) : null}
          </div>

          <div
            className={`
              detail-services tw-grid tw-gap-3 tw-pt-[18px] tw-text-muted
              tw-text-[13px]
            `}
          >
            <span>
              <Truck size={19} />
              {cart
                ? `Miễn phí giao hàng từ ${money(cart.freeShippingThreshold)}`
                : 'Phí giao hàng được cập nhật trong giỏ'}
            </span>
            <span>
              <ShieldCheck size={19} />
              Thanh toán khi nhận hàng · COD
            </span>
          </div>
        </div>
      </section>

      <section className="detail-description panel">
        <span className="eyebrow">KHÁM PHÁ TỪNG TRANG SÁCH</span>
        <h2>Giới thiệu sách</h2>
        <p>
          {data.description?.trim() ||
            'Cửa hàng đang cập nhật nội dung giới thiệu cho cuốn sách này.'}
        </p>
      </section>
      <BookReviews bookId={data.id} />
      <Link
        className="back-link"
        to={categoryUrl}
      >
        <ArrowLeft size={16} /> Tiếp tục khám phá {data.category}
      </Link>
    </main>
  );
}
