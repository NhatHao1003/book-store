import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery, useMutation } from '@tanstack/react-query';
import { Rate } from 'antd';
import { Eye, EyeOff } from 'lucide-react';
import { useAppSelector } from '../../store/hooks';
import { apiError } from '../../api/axiosClient';
import { reviewApi } from './reviewApi';
import { useRefreshReviews } from './useBookReviews';
import type { AdminReview } from './reviewTypes';
import { Pager } from '../admin/adminUi';
import './reviews.css';

export default function AdminReviewsPage() {
  const accountId = useAppSelector(s => s.auth.user?.id);
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const query = useQuery({ queryKey: ['admin-reviews', accountId, status, page], queryFn: ({ signal }) => reviewApi.queue(status, page, signal), retry: false });
  return <section className="review-admin admin-list-page">
    <div className="admin-list-toolbar">
    <span className="eyebrow">QUẢN TRỊ · ĐÁNH GIÁ SÁCH</span><h1>Kiểm duyệt đánh giá</h1>
    <p>Ẩn nội dung vi phạm hoặc khôi phục đánh giá. Mỗi thao tác cần ghi lý do; đánh giá bị ẩn không tính vào rating sách.</p>
    <div className="review-filter"><label htmlFor="review-status">Trạng thái</label><select id="review-status" value={status} onChange={e => { setStatus(e.target.value); setPage(0); }}>
      <option value="">Tất cả</option><option value="VISIBLE">Đang hiển thị</option><option value="HIDDEN">Đang ẩn</option></select>
      <button className="button outline" onClick={() => void query.refetch()}>Làm mới</button></div>
    </div>
    {query.isPending && <p role="status">Đang tải đánh giá…</p>}
    {query.isError && <p role="alert">{apiError(query.error)}</p>}
    <div className="admin-review-list" key={`${accountId}:${status}:${page}`} role="region" aria-label="Danh sách đánh giá" tabIndex={0}>
      {query.data?.items.length === 0 && <p>Không có đánh giá phù hợp.</p>}
      {query.data?.items.map(r => <ModerationCard key={`${r.id}:${r.version}`} review={r} />)}
    </div>
    {query.data && <Pager page={page} totalPages={query.data.totalPages} totalItems={query.data.totalElements} onPage={setPage} />}
  </section>;
}
function ModerationCard({ review }: { review: AdminReview }) {
  const [reason, setReason] = useState('');
  const [error, setError] = useState('');
  const refresh = useRefreshReviews();
  const mutation = useMutation({ mutationFn: () => reviewApi.moderate(review.id, review.status === 'VISIBLE' ? 'HIDDEN' : 'VISIBLE', reason.trim(), review.version),
    onSuccess: refresh, onError: e => setError(apiError(e)) });
  return <article className="panel review-item">
    <div className="review-item-head"><Link to={`/books/${review.bookId}#book-reviews`}><strong>{review.bookTitle}</strong></Link><span className="review-badge">{review.status === 'VISIBLE' ? 'Đang hiển thị' : 'Đang ẩn'}</span></div>
    <p>{review.displayName}</p><Rate disabled value={review.rating} /><p className="review-comment">{review.comment}</p>
    {review.moderationReason && <p>Lý do gần nhất: {review.moderationReason}</p>}
    <form onSubmit={e => { e.preventDefault(); setError(''); if (!reason.trim()) { setError('Vui lòng nhập lý do.'); return; } mutation.mutate(); }}>
      <label htmlFor={`reason-${review.id}`}>Lý do kiểm duyệt</label><textarea id={`reason-${review.id}`} required maxLength={500} rows={2} value={reason} onChange={e => setReason(e.target.value)} disabled={mutation.isPending} />
      <button className="button outline" disabled={mutation.isPending}>{review.status === 'VISIBLE' ? <EyeOff size={15} aria-hidden="true" /> : <Eye size={15} aria-hidden="true" />}{mutation.isPending ? 'Đang lưu…' : review.status === 'VISIBLE' ? 'Ẩn đánh giá' : 'Khôi phục đánh giá'}</button>
    </form>{error && <p role="alert" className="field-error">{error}</p>}
  </article>;
}
