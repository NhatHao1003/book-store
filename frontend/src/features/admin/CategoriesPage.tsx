import { useState } from 'react';
import axios from 'axios';
import { Modal } from 'antd';
import { Pencil, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { deleteAdminCategory, getAdminCategories } from './adminApi';
import { Pager, QueryState, useAdminFilters } from './adminUi';
import { apiError } from '../../api/axiosClient';
import CategoryEditor from './CategoryEditor';
import type { CategoryRow } from './adminTypes';

export default function CategoriesPage() {
  const { filters, draft, setDraft, setFilter } = useAdminFilters();
  const client = useQueryClient();
  const categories = useQuery({ queryKey: ['admin', 'categories', filters], queryFn: ({ signal }) => getAdminCategories(filters, signal) });
  const [editor, setEditor] = useState<{ category: CategoryRow | null } | null>(null);
  const [deleting, setDeleting] = useState<CategoryRow | null>(null);
  const [notice, setNotice] = useState('');
  const [staleError, setStaleError] = useState('');
  function invalidate(message: string) {
    for (const queryKey of [['categories'], ['admin', 'categories'], ['admin', 'catalog-options'], ['admin', 'books'], ['books'], ['book'], ['cart'], ['recommendations'], ['admin', 'ai']]) void client.invalidateQueries({ queryKey });
    setStaleError('');
    setNotice(message);
  }
  const removal = useMutation({
    mutationFn: deleteAdminCategory,
    onSuccess: () => {
      setDeleting(null);
      if (categories.data?.items.length === 1 && filters.page > 0) setFilter('page', String(filters.page - 1));
      invalidate('Đã xóa thể loại.');
    },
    onError: (err) => {
      if (axios.isAxiosError(err) && err.response?.status === 404) {
        setDeleting(null);
        setNotice('');
        setStaleError('Dữ liệu đã được xóa hoặc không còn tồn tại.');
        void categories.refetch();
      }
    },
  });
  return <section className="admin-list-page">
    <div className="admin-list-toolbar">
      <div className="admin-heading"><h1>Thể loại sách</h1><button className="button" onClick={() => { setEditor({ category: null }); setNotice(''); setStaleError(''); }}>Thêm thể loại</button></div>
      <p className="admin-intro">Quản lý tên và đường dẫn thể loại. Chỉ xóa được thể loại chưa có sách.</p>
      {notice && <p role="status" className="admin-success">{notice}</p>}
      {(staleError || (removal.error && !deleting)) && <p role="alert" className="admin-error">{staleError || apiError(removal.error)}</p>}
      <div className="admin-filters"><label className="admin-search">Tìm thể loại<input value={draft} onChange={e => setDraft(e.target.value)} /></label></div>
    </div>
    <QueryState pending={categories.isPending} error={categories.error} retry={() => void categories.refetch()} />
    {categories.data && <><div className="admin-table-wrap" key={JSON.stringify(filters)} role="region" aria-label="Danh sách thể loại" tabIndex={0}><table className="admin-table"><thead><tr><th>ID</th><th>Tên thể loại</th><th>Slug</th><th>Số sách</th><th>Thao tác</th></tr></thead><tbody>
      {categories.data.items.map(category => <tr key={category.id}><td>{category.id}</td><td>{category.name}</td><td>{category.slug}</td><td>{category.bookCount}</td><td><div className="admin-row-actions"><button type="button" className="admin-row-button admin-row-button-edit" disabled={removal.isPending} aria-label={`Chỉnh sửa ${category.name}`} onClick={() => setEditor({ category })}><Pencil size={15} aria-hidden="true" />Sửa</button><button type="button" className="admin-row-button admin-row-button-danger" disabled={removal.isPending} aria-label={`Xóa ${category.name}`} onClick={() => { removal.reset(); setNotice(''); setStaleError(''); setDeleting(category); }}><Trash2 size={15} aria-hidden="true" />Xóa</button></div></td></tr>)}
      {!categories.data.items.length && <tr><td colSpan={5} className="admin-empty">Chưa có thể loại phù hợp.</td></tr>}
    </tbody></table></div><Pager {...categories.data} onPage={page => setFilter('page', String(page))} /></>}
    {editor && <CategoryEditor key={editor.category?.id ?? 'new'} category={editor.category} onCancel={() => setEditor(null)} onSaved={() => { setEditor(null); invalidate('Đã cập nhật thể loại. Tìm kiếm được đồng bộ sau khi lưu.'); }} />}
    {deleting && <Modal open title="Xóa thể loại?" footer={null} onCancel={removal.isPending ? undefined : () => setDeleting(null)} closable={!removal.isPending} maskClosable={!removal.isPending}>
      <p>Bạn muốn xóa thể loại “{deleting.name}”? Thao tác này không thể hoàn tác.</p>
      {removal.error && <p role="alert" className="admin-error">{apiError(removal.error)}</p>}
      <div className="admin-actions"><button className="button outline" disabled={removal.isPending} onClick={() => setDeleting(null)}>Hủy</button><button className="button" disabled={removal.isPending} onClick={() => removal.mutate(deleting.id)}>{removal.isPending ? 'Đang xóa…' : 'Xác nhận xóa'}</button></div>
    </Modal>}
  </section>;
}
