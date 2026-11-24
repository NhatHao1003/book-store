import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Rate } from 'antd';
import { ShieldCheck, MessageSquare } from 'lucide-react';
import { useAppSelector } from '../../store/hooks';
import { apiError } from '../../api/axiosClient';
import { useBookReviews, useMyReview } from './useBookReviews';
import ReviewForm from './ReviewForm';
import './reviews.css';

const date = (value: string) => new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeZone: 'Asia/Bangkok' }).format(new Date(value));
export default function BookReviews({ bookId }: { bookId: number }) {
  const user = useAppSelector(s => s.auth.user);
  const token = useAppSelector(s => s.auth.token);
  return <Reviews key={`${bookId}:${user?.id ?? 'guest'}`} bookId={bookId} accountId={user?.id} bootstrapping={!!token && !user} />;
}
function Reviews({ bookId, accountId, bootstrapping }: { bookId: number; accountId?: number; bootstrapping: boolean }) {
  const [page, setPage] = useState(0);
  const [saved, setSaved] = useState('');
  const query = useBookReviews(bookId, page);
  const own = useMyReview(bookId, accountId);
  return <section id="book-reviews" className="book-reviews panel" aria-labelledby="reviews-title">
    <span className="eyebrow">GÓC NHÌN TỪ ĐỘC GIẢ</span>
    <h2 id="reviews-title"><MessageSquare size={25} /> Đánh giá cuốn sách</h2>
    {query.isPending && <p role="status">Đang tải đánh giá…</p>}
    {query.isError && <p role="alert">{apiError(query.error)} <button className="button outline" onClick={() => void query.refetch()}>Thử lại</button></p>}
    {query.data && <>
      <div className="review-summary">
        <div className="review-average"><strong>{query.data.summary.averageRating?.toFixed(1) ?? '—'}<small>/5</small></strong>
          <Rate disabled allowHalf value={query.data.summary.averageRating ?? 0} />
          <p>{query.data.summary.reviewCount ? `${query.data.summary.reviewCount} đánh giá của độc giả` : 'Chưa có đánh giá'}</p>
        </div>
        <div className="review-distribution" aria-label="Phân bố số sao">{[5, 4, 3, 2, 1].map(star => {
          const count = query.data.summary.starCounts[String(star)] ?? 0;
          return <div key={star}><span>{star} sao</span><meter aria-label={`${star} sao`} min={0} max={Math.max(1, query.data.summary.reviewCount)} value={count} /><span>{count}</span></div>;
        })}</div>
      </div>
      <p className="review-legend"><ShieldCheck size={17} /> Nhãn “Đã mua tại cửa hàng” được xác minh từ đơn đã giao của tài khoản. Mọi đánh giá đều được tính điểm như nhau.</p>
    </>}
    {bootstrapping ? <p role="status">Đang kiểm tra đăng nhập…</p> : accountId ? <>
      {own.isPending && <p role="status">Đang tải đánh giá của bạn…</p>}
      {own.isError && <p role="alert">{apiError(own.error)} <button onClick={() => void own.refetch()}>Tải lại đánh giá của bạn</button></p>}
      {own.isSuccess && <ReviewForm key={`${accountId}:${own.data?.id ?? 'new'}:${own.data?.version ?? 0}`} bookId={bookId} review={own.data} onSaved={() => { setSaved('Đã cập nhật đánh giá.'); setPage(0); }} />}
    </> : <div className="review-login"><h3>Bạn nghĩ gì về cuốn sách này?</h3><p>Đăng nhập để chia sẻ cảm nhận, kể cả khi bạn chưa mua sách tại cửa hàng.</p>
      <Link className="button" to={`/login?redirect=${encodeURIComponent(`/books/${bookId}#book-reviews`)}`}>Đăng nhập để đánh giá</Link></div>}
    {saved && <p role="status" className="green">{saved}</p>}
    {query.data && <div className="review-list">
      {query.data.items.length === 0 && <p>Chưa có bình luận trên trang này. Hãy chia sẻ cảm nhận đầu tiên của bạn.</p>}
      {query.data.items.map(review => <article className="review-item" key={review.id}>
        <div className="review-item-head"><strong>{review.displayName}</strong><span className={`review-badge ${review.verifiedPurchase ? 'verified' : ''}`}>
          {review.verifiedPurchase && <ShieldCheck size={14} />}{review.verifiedPurchase ? 'Đã mua tại cửa hàng' : 'Chưa xác minh mua tại cửa hàng'}</span></div>
        <div className="review-item-meta"><Rate disabled value={review.rating} /><time dateTime={review.createdAt}>{date(review.createdAt)}</time>{review.updatedAt !== review.createdAt && <small>Đã chỉnh sửa</small>}</div>
        <p className="review-comment">{review.comment}</p>
      </article>)}
      {query.data.totalPages > 1 && <nav className="review-pagination" aria-label="Phân trang đánh giá"><button className="button outline" disabled={page === 0 || query.isFetching} onClick={() => setPage(page - 1)}>Trang trước</button>
        <span>Trang {page + 1}/{query.data.totalPages}</span><button className="button outline" disabled={page + 1 >= query.data.totalPages || query.isFetching} onClick={() => setPage(page + 1)}>Trang sau</button></nav>}
    </div>}
  </section>;
}
