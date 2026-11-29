import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, Search, BookOpen, Pencil } from 'lucide-react';
import { getAdminBook, getAdminBooks, getCatalogOptions } from './adminApi';
import { Pager, QueryState, StatusBadge, useAdminFilters } from './adminUi';
import { formatCurrency } from '../../utils/formatCurrency';
import { apiError } from '../../api/axiosClient';
import BookEditor from './BookEditor';
import type { BookDetail } from './adminTypes';

export default function BooksPage() {
  const { filters, draft, setDraft, setFilter } = useAdminFilters();
  const client = useQueryClient();
  const books = useQuery({ queryKey: ['admin', 'books', filters], queryFn: ({ signal }) => getAdminBooks(filters, signal) });
  const options = useQuery({ queryKey: ['admin', 'catalog-options'], queryFn: getCatalogOptions });
  const [editor, setEditor] = useState<{ book: BookDetail | null } | null>(null);
  const [opening, setOpening] = useState(false);
  const [error, setError] = useState('');
  const [saved, setSaved] = useState(false);
  async function edit(id: number) {
    setOpening(true); setError('');
    try { setEditor({ book: await getAdminBook(id) }); } catch (e) { setError(apiError(e)); } finally { setOpening(false); }
  }
  function onSaved() {
    setEditor(null); setSaved(true);
    void client.invalidateQueries({ queryKey: ['admin', 'books'] });
    void client.invalidateQueries({ queryKey: ['books'] });
    void client.invalidateQueries({ queryKey: ['book'] });
    void client.invalidateQueries({ queryKey: ['admin', 'ai'] });
  }
  return <section className="admin-list-page">
    <div className="admin-list-toolbar">
      <div className="admin-heading"><div><p className="admin-eyebrow">DANH MỤC CỬA HÀNG</p><h1>Kệ sách của cửa hàng</h1></div>
        <button className="button" disabled={!options.data} onClick={() => { setEditor({ book: null }); setSaved(false); }}><Plus size={17} /> Thêm sách</button></div>
      <p className="admin-intro">Chăm chút từng đầu sách, từ thông tin giới thiệu đến những cuốn còn trên kệ.</p>
      {saved && <p className="admin-success" role="status">Đã lưu sách. Cập nhật tìm kiếm được xử lý riêng. <Link to="/admin/ai">Xem tình trạng AI →</Link></p>}
      {error && <p role="alert" className="admin-error">{error}</p>}
      <div className="admin-filters"><label className="admin-search"><Search size={17} /><input aria-label="Tìm sách" placeholder="Tên sách, tác giả…" value={draft} onChange={e => setDraft(e.target.value)} /></label>
        <label>Trạng thái<select value={filters.status ?? ''} onChange={e => setFilter('status', e.target.value)}><option value="">Tất cả trạng thái</option><option value="ACTIVE">Đang bán</option><option value="INACTIVE">Ngừng bán</option></select></label>
        <label>Thể loại<select value={filters.categoryId ?? ''} onChange={e => setFilter('categoryId', e.target.value)}><option value="">Tất cả thể loại</option>{options.data?.categories.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}</select></label></div>
    </div>
    <QueryState pending={books.isPending} error={books.error ?? options.error} retry={() => { void books.refetch(); void options.refetch(); }} />
    {books.data && <><div className="admin-table-wrap" key={JSON.stringify(filters)} role="region" aria-label="Danh sách sách" tabIndex={0}><table className="admin-table"><thead><tr><th>Sách / Tác giả</th><th>Giá bán</th><th>Tồn kho</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>
      {books.data.items.map(book => <tr key={book.id}><td><div className="admin-book-cell">{book.coverUrl ? <img src={book.coverUrl} alt="" loading="lazy" /> : <BookOpen size={26} />}<div><strong>{book.title}</strong><small>{book.author ?? 'Chưa có tác giả'} · #{book.id}</small></div></div></td>
        <td>{formatCurrency(book.price)}</td><td>{book.stock ? `${book.stock} cuốn` : <span className="admin-badge admin-badge-pending">Hết hàng</span>}</td><td>{book.status === 'ACTIVE' ? <span className="admin-badge">Đang bán</span> : <StatusBadge status={book.status} />}</td>
        <td><div className="admin-row-actions"><button type="button" className="admin-row-button admin-row-button-edit" disabled={opening || !options.data} onClick={() => void edit(book.id)} aria-label={`Chỉnh sửa ${book.title}`}><Pencil size={15} aria-hidden="true" />Sửa</button></div></td></tr>)}
      {!books.data.items.length && <tr><td colSpan={5} className="admin-empty">Chưa có sách phù hợp với bộ lọc.</td></tr>}
    </tbody></table></div><Pager {...books.data} onPage={p => setFilter('page', String(p))} /></>}
    <p className="admin-footnote">Ngừng bán sẽ ẩn sách khỏi cửa hàng và gỡ vector tìm kiếm. Các đơn hàng cũ được giữ nguyên.</p>
    {editor && options.data && <BookEditor key={editor.book?.id ?? 'new'} book={editor.book} options={options.data} onSaved={onSaved} onCancel={() => setEditor(null)} />}
  </section>;
}
