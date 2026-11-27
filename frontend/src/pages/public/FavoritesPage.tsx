import { Link } from 'react-router-dom';
import { useQueries } from '@tanstack/react-query';
import { Heart } from 'lucide-react';
import { useFavorites } from '../../hooks/useFavorites';
import { axiosClient, apiError } from '../../api/axiosClient';
import { asBook, type BookResponse } from '../../api/contracts';
import BookCard from '../../components/book/BookCard';
import FavoriteButton from '../../components/book/FavoriteButton';

export default function FavoritesPage() {
  const { ids, ready, bootstrapError } = useFavorites();
  const queries = useQueries({ queries: ids.map(id => ({
    queryKey: ['book', String(id)],
    queryFn: async () => (await axiosClient.get<BookResponse>(`/books/${id}`)).data,
    retry: false,
  })) });
  if (!ready) return <main className="container inner-page favorites-page"><section className="panel empty-state"><h1>Sách yêu thích</h1><p role={bootstrapError ? 'alert' : 'status'}>{bootstrapError ? 'Chưa thể tải tài khoản. Vui lòng thử lại.' : 'Đang tải tài khoản…'}</p>{bootstrapError && <button className="button" onClick={() => window.location.reload()}>Thử lại</button>}</section></main>;
  return <main className="container inner-page favorites-page">
    <div className="account-heading"><span className="eyebrow">GÓC ĐỌC CỦA BẠN</span><h1>Sách yêu thích</h1><p>{ids.length} cuốn sách được lưu trên trình duyệt này.</p></div>
    {!ids.length ? <section className="panel empty-state"><Heart size={40} /><h2>Chưa có sách yêu thích</h2><p>Nhấn vào trái tim trên mỗi cuốn sách để lưu lại cho lần đọc sau.</p><Link to="/#catalog" className="button">Khám phá sách</Link></section>
      : <div className="favorites-grid">{queries.map((query, index) => query.data ? <BookCard key={ids[index]} book={asBook(query.data)} />
        : <section key={ids[index]} className="panel favorite-placeholder">{query.isError ? <><p role="alert">{apiError(query.error)}</p><button className="button outline" onClick={() => void query.refetch()}>Thử lại</button><FavoriteButton id={ids[index]} title={`sách #${ids[index]}`} /></> : <p role="status">Đang tải sách…</p>}</section>)}</div>}
  </main>;
}
