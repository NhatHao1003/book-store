import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { Rate, Popconfirm } from 'antd';
import { apiError } from '../../api/axiosClient';
import { reviewApi } from './reviewApi';
import { useRefreshReviews } from './useBookReviews';
import type { MyReview } from './reviewTypes';

export default function ReviewForm({ bookId, review, onSaved }: { bookId: number; review: MyReview | null; onSaved: () => void }) {
  const [editing, setEditing] = useState(!review);
  const [rating, setRating] = useState(review?.rating ?? 0);
  const [comment, setComment] = useState(review?.comment ?? '');
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const refresh = useRefreshReviews();
  const save = useMutation({
    mutationFn: () => review ? reviewApi.update(bookId, { rating, comment: comment.trim(), version: review.version }) : reviewApi.create(bookId, { rating, comment: comment.trim() }),
    onSuccess: async () => { setEditing(false); await refresh(); onSaved(); },
    onError: e => { setError(apiError(e)); },
  });
  const remove = useMutation({
    mutationFn: () => reviewApi.remove(bookId),
    onSuccess: async () => { await refresh(); onSaved(); },
    onError: e => setError(apiError(e)),
  });
  const busy = save.isPending || remove.isPending;
  return <div className="review-own">
    <h3>{review ? 'Đánh giá của bạn' : 'Chia sẻ cảm nhận của bạn'}</h3>
    <p>Bạn có thể đánh giá dù chưa mua sách tại EcoBook. Mỗi tài khoản có một đánh giá cho mỗi cuốn sách.</p>
    {review?.status === 'HIDDEN' && <p className="review-notice">Đánh giá đang bị ẩn bởi quản trị viên. Chỉnh sửa nội dung sẽ không tự công khai lại.</p>}
    {editing ? <form onSubmit={e => {
      e.preventDefault(); setError(''); setSuccess('');
      if (!Number.isInteger(rating) || rating < 1 || rating > 5 || !comment.trim() || comment.trim().length > 2000) {
        setError('Chọn từ 1 đến 5 sao và viết bình luận từ 1 đến 2.000 ký tự.'); return;
      }
      save.mutate();
    }}>
      <label id="review-rating-label">Điểm đánh giá</label>
      <div role="radiogroup" aria-labelledby="review-rating-label"><Rate aria-labelledby="review-rating-label" value={rating} onChange={setRating} disabled={busy} /></div>
      <label htmlFor="review-comment">Bình luận</label>
      <textarea id="review-comment" value={comment} maxLength={2000} rows={4} disabled={busy} onChange={e => setComment(e.target.value)} placeholder="Điều bạn thích, điểm cần cải thiện, cuốn sách phù hợp với ai…" />
      <small>{comment.length}/2.000 ký tự</small>
      <div className="review-actions"><button className="button" disabled={busy}>{save.isPending ? 'Đang lưu…' : review ? 'Lưu thay đổi' : 'Gửi đánh giá'}</button>
        {review && <button className="button outline" type="button" disabled={busy} onClick={() => { setEditing(false); setError(''); }}>Hủy chỉnh sửa</button>}
      </div>
    </form> : review ? <>
      <Rate disabled value={review.rating} /><p className="review-comment">{review.comment}</p>
      <div className="review-actions"><button className="button outline" disabled={busy} onClick={() => { setRating(review.rating); setComment(review.comment); setEditing(true); setError(''); }}>Sửa đánh giá</button>
        <Popconfirm title="Xóa đánh giá của bạn?" description="Bạn có thể viết đánh giá mới sau khi xóa." onConfirm={() => { setError(''); remove.mutate(); }} okText="Xóa" cancelText="Giữ lại" disabled={busy}>
          <button className="button outline" disabled={busy}>Xóa đánh giá</button>
        </Popconfirm>
      </div>
    </> : null}
    {error && <p role="alert" className="field-error">{error} <button type="button" onClick={() => { setSuccess('Đang tải lại đánh giá…'); void refresh(); }}>Tải lại đánh giá</button></p>}
    {success && <p role="status">{success}</p>}
  </div>;
}
