import { useState } from 'react';
import { Modal, Select } from 'antd';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { createAdminAuthor, saveAdminBook } from './adminApi';
import { apiError } from '../../api/axiosClient';
import type { BookDetail, BookWriteRequest, CatalogOptions, Option } from './adminTypes';

const cleanAuthorName = (name: string) => name.normalize('NFC').replace(/\s+/gu, ' ').trim();
const authorNameKey = (name: string) => cleanAuthorName(name).toLowerCase();
const authorSearchKey = (name: string) => authorNameKey(name).normalize('NFD').replace(/\p{M}/gu, '').replace(/đ/g, 'd');

export default function BookEditor({ book, options, onSaved, onCancel }: { book: BookDetail | null; options: CatalogOptions; onSaved: () => void; onCancel: () => void }) {
  const client = useQueryClient();
  const [form, setForm] = useState<BookWriteRequest>(book ?? { title: '', categoryId: options.categories[0]?.id ?? 0, authorId: null, publisherId: null, price: 1000, originalPrice: 1000, stock: 0, coverUrl: '', description: '', bestseller: false, newRelease: false, status: 'ACTIVE', version: null });
  const [confirmInactive, setConfirmInactive] = useState(false);
  const [authorSearch, setAuthorSearch] = useState('');
  const [authorOpen, setAuthorOpen] = useState(false);
  const [addedAuthors, setAddedAuthors] = useState<Option[]>([]);
  const [authorSelectionError, setAuthorSelectionError] = useState(false);
  const authorMutation = useMutation({ mutationFn: (name: string) => createAdminAuthor(name), onSuccess: async author => {
    await client.cancelQueries({ queryKey: ['admin', 'catalog-options'] });
    setAddedAuthors(previous => [...previous.filter(a => a.id !== author.id), author]);
    setForm(previous => ({ ...previous, authorId: author.id }));
    setAuthorSearch('');
    setAuthorOpen(false);
    setAuthorSelectionError(false);
    client.setQueryData<CatalogOptions>(['admin', 'catalog-options'], current => current && ({
      ...current, authors: [...current.authors.filter(a => a.id !== author.id), author],
    }));
  }, onError: (_error, name) => { setAuthorSearch(name); setAuthorOpen(true); } });
  const mutation = useMutation({ mutationFn: () => saveAdminBook(book?.id ?? null, form), onSuccess: onSaved });
  const busy = mutation.isPending || authorMutation.isPending;
  const authors = [...new Map([...options.authors, ...addedAuthors].map(author => [author.id, author])).values()];
  const newAuthorName = cleanAuthorName(authorSearch);
  const canCreateAuthor = !!newAuthorName && !authors.some(author => authorNameKey(author.name) === authorNameKey(newAuthorName));
  function set<K extends keyof BookWriteRequest>(key: K, value: BookWriteRequest[K]) { setForm(previous => ({ ...previous, [key]: value })); }
  function clearAuthorDraft() { setAuthorSearch(''); setAuthorSelectionError(false); authorMutation.reset(); }
  return <Modal open title={book ? 'Chỉnh sửa sách' : 'Thêm đầu sách'} onCancel={busy ? undefined : onCancel} closable={!busy} maskClosable={!busy} footer={null} width={740}>
    <form className="admin-form" onSubmit={e => { e.preventDefault(); if (busy) return; if (newAuthorName) { setAuthorSelectionError(true); return; } if (!form.title.trim() || form.originalPrice < form.price || (book?.status === 'ACTIVE' && form.status === 'INACTIVE' && !confirmInactive)) return; mutation.mutate(); }}>
      <div className="admin-form-grid">
        <label className="admin-wide">Tên sách<input required maxLength={500} value={form.title} onChange={e => set('title', e.target.value)} /></label>
        <label htmlFor="book-category">Thể loại<Select id="book-category" showSearch optionFilterProp="label" value={form.categoryId} options={options.categories.map(c => ({ value: c.id, label: c.name }))} onChange={value => set('categoryId', value)} /></label>
        <label htmlFor="book-author" onChangeCapture={event => {
          // Select clears its search on close; only actual input edits may discard a draft.
          const input = event.target;
          if (input instanceof HTMLInputElement && input.id === 'book-author') {
            setAuthorSearch(input.value); setAuthorSelectionError(false);
            if (authorMutation.isError) authorMutation.reset();
          }
        }}>Tác giả<Select<number | 'new-author'> id="book-author" showSearch allowClear
          placeholder="Nhập tên để tìm hoặc thêm tác giả" value={form.authorId} searchValue={authorSearch}
          open={authorOpen} onOpenChange={setAuthorOpen}
          loading={authorMutation.isPending} disabled={busy}
          options={[
            ...authors.map(author => ({ value: author.id, label: author.name })),
            ...(canCreateAuthor ? [{ value: 'new-author' as const, label: `Thêm tác giả “${newAuthorName}”`, disabled: newAuthorName.length > 255 }] : []),
          ]}
          filterOption={(input, option) => option?.value === 'new-author' || authorSearchKey(String(option?.label ?? '')).includes(authorSearchKey(input))}
          onChange={value => {
            if (value === 'new-author') { setAuthorSelectionError(false); authorMutation.mutate(newAuthorName); return; }
            set('authorId', value ?? null);
            if (value == null) clearAuthorDraft();
          }}
          onSelect={value => { if (value !== 'new-author') clearAuthorDraft(); }}
        />
          {newAuthorName.length > 255 && <span role="alert" className="admin-error">Tên tác giả tối đa 255 ký tự.</span>}
          {authorSelectionError && <span role="alert" className="admin-error">Chọn tác giả trong danh sách hoặc thêm tác giả trước khi lưu sách.</span>}
          {authorMutation.error && <span role="alert" className="admin-error">{apiError(authorMutation.error)} Hãy thử thêm tác giả lại.</span>}
        </label>
        <label htmlFor="book-publisher">Nhà xuất bản<Select id="book-publisher" showSearch allowClear optionFilterProp="label" placeholder="Chọn nhà xuất bản" value={form.publisherId ?? undefined} options={options.publishers.map(c => ({ value: c.id, label: c.name }))} onChange={value => set('publisherId', value ?? null)} /></label>
        <label>Giá bán (đồng)<input type="number" required min="0.01" max="9999999999.99" step="0.01" value={form.price} onChange={e => set('price', Number(e.target.value))} /></label>
        <label>Giá bìa (đồng)<input type="number" required min={form.price} max="9999999999.99" step="0.01" value={form.originalPrice} onChange={e => set('originalPrice', Number(e.target.value))} /></label>
        <label>Tồn kho<input type="number" required min="0" max="2147483647" step="1" value={form.stock} onChange={e => set('stock', Number(e.target.value))} /></label>
        <label>Trạng thái sách<select value={form.status} onChange={e => set('status', e.target.value as BookWriteRequest['status'])}><option value="ACTIVE">Đang bán</option><option value="INACTIVE">Ngừng bán</option></select></label>
        <label className="admin-wide">Đường dẫn ảnh bìa<input type="url" pattern="https?://[^\s]+" required maxLength={2000} value={form.coverUrl} onChange={e => set('coverUrl', e.target.value)} /></label>
        <label className="admin-wide">Mô tả<textarea rows={5} maxLength={20000} value={form.description ?? ''} onChange={e => set('description', e.target.value)} /></label>
        <label className="admin-checkbox"><input type="checkbox" checked={form.bestseller} onChange={e => set('bestseller', e.target.checked)} /> Sách bán chạy</label>
        <label className="admin-checkbox"><input type="checkbox" checked={form.newRelease} onChange={e => set('newRelease', e.target.checked)} /> Sách mới phát hành</label>
      </div>
      {book?.status === 'ACTIVE' && form.status === 'INACTIVE' && <label className="admin-checkbox admin-warning"><input type="checkbox" required checked={confirmInactive} onChange={e => setConfirmInactive(e.target.checked)} /> Tôi xác nhận ngừng bán và ẩn sách khỏi cửa hàng.</label>}
      {mutation.error && <p role="alert" className="admin-error">{apiError(mutation.error)} Bạn có thể đóng biểu mẫu và tải lại sách nếu dữ liệu vừa thay đổi.</p>}
      <p className="admin-footnote">Tìm kiếm được cập nhật sau khi lưu. Thay giá, kho hoặc ảnh không tạo lại embedding.</p>
      <div className="admin-actions"><button type="button" className="button outline" disabled={busy} onClick={onCancel}>Để sau</button><button className="button" disabled={busy || !form.categoryId}>{mutation.isPending ? 'Đang lưu…' : 'Lưu sách'}</button></div>
    </form>
  </Modal>;
}
