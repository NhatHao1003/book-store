import { ShoppingCart, Check } from 'lucide-react';
import { useState } from 'react';
import { Button, Rate } from 'antd';
import { Link, useSearchParams } from 'react-router-dom';
import type { Book } from '../../types/book';
import { useCart } from '../../hooks/useCart';
import { formatCurrency as money } from '../../utils/formatCurrency';
import BookCover from './BookCover';
import FavoriteButton from './FavoriteButton';
import { trackEvent } from '../../features/tracking/trackEvent';

export default function BookCard({
  book,
  trackingSource,
  recommendation = false,
}: {
  book: Book;
  trackingSource?: 'CATALOG' | 'SEARCH' | 'CHAT';
  recommendation?: boolean;
}) {
  const [params] = useSearchParams();
  const trackingState = {
    trackingSource:
      trackingSource ??
      (recommendation
        ? 'CHAT'
        : params.get('q')?.trim()
          ? 'SEARCH'
          : 'CATALOG'),
  };
  const trackRecommendation = () => {
    if (recommendation)
      void trackEvent({
        eventId: crypto.randomUUID(),
        eventType: 'RECOMMENDATION_CLICK',
        bookId: book.id,
        source: 'CHAT',
      });
  };
  const { add, items, busy } = useCart();
  const [added, setAdded] = useState(false);
  const full =
    (items.find((i) => i.book.id === book.id)?.quantity ?? 0) >= book.stock;
  return (
    <article className="book-card">
      <FavoriteButton id={book.id} title={book.title} />
      <Link
        className="book-cover-link"
        to={`/books/${book.id}`}
        state={trackingState}
        onClick={trackRecommendation}
        onAuxClick={(e) => {
          if (e.button === 1) trackRecommendation();
        }}
        aria-label={`Xem chi tiết ${book.title}`}
      >
        <div className="cover-wrap">
          <BookCover book={book} />
          <span className="book-tag">{book.tag}</span>
          <span className="discount">
            −{Math.round((1 - book.price / book.originalPrice) * 100)}%
          </span>
        </div>
      </Link>
      <div className="rating">
        <Rate
          disabled
          allowHalf
          value={Number(book.rating)}
          style={{ fontSize: 13 }}
        />
        <small>
          {book.reviewCount > 0
            ? `${Number(book.rating).toFixed(1)} · ${book.reviewCount} đánh giá`
            : 'Chưa có đánh giá'}
        </small>
      </div>
      <h3 title={book.title}>
        <Link
          className="book-detail-link"
          to={`/books/${book.id}`}
          state={trackingState}
          onClick={trackRecommendation}
          onAuxClick={(e) => {
            if (e.button === 1) trackRecommendation();
          }}
        >
          {book.title}
        </Link>
      </h3>
      <p
        className="author"
        title={book.author}
      >
        {book.author}
      </p>
      <div className="price">
        <strong>{money(book.price)}</strong>
        <del>{money(book.originalPrice)}</del>
      </div>
      <Button
        type="default"
        className="add-button"
        disabled={full || busy || book.stock === 0}
        onClick={async () => {
          try {
            await add(book);
            setAdded(true);
          } catch {
            setAdded(false);
          }
        }}
        onBlur={() => setAdded(false)}
      >
        {added ? <Check size={15} /> : <ShoppingCart size={15} />}
        {book.stock === 0
          ? 'Hết hàng'
          : full
            ? 'Đã đạt số lượng tồn'
            : added
              ? 'Đã thêm · Thêm nữa'
              : 'Thêm vào giỏ'}
      </Button>
    </article>
  );
}
