import { useState } from 'react';
import { Modal, Select } from 'antd';
import { useMutation } from '@tanstack/react-query';
import { saveAdminBook } from './adminApi';
import { apiError } from '../../api/axiosClient';
import type { BookDetail, BookWriteRequest, CatalogOptions } from './adminTypes';

export default function BookEditor({ book, options, onSaved, onCancel }: { book: BookDetail | null; options: CatalogOptions; onSaved: () => void; onCancel: () => void }) {
  const [form, setForm] = useState<BookWriteRequest>(book ?? { title: '', categoryId: options.categories[0]?.id ?? 0, authorId: null, publisherId: null, price: 1000, originalPrice: 1000, stock: 0, coverUrl: '', description: '', bestseller: false, newRelease: false, status: 'ACTIVE', version: null });
  const [confirmInactive, setConfirmInactive] = useState(false);
  const mutation = useMutation({ mutationFn: () => saveAdminBook(book?.id ?? null, form), onSuccess: onSaved });
  function set<K extends keyof BookWriteRequest>(key: K, value: BookWriteRequest[K]) { setForm(previous => ({ ...previous, [key]: value })); }
  return <Modal open title={book ? 'Chỉnh sửa sách' : 'Thêm đầu sách'} onCancel={mutation.isPending ? undefined : onCancel} closable={!mutation.isPending} maskClosable={!mutation.isPending} footer={null} width={740}>
    <form className="admin-form" onSubmit={e => { e.preventDefault(); if (!form.title.trim() || form.originalPrice < form.price || (book?.status === 'ACTIVE' && form.status === 'INACTIVE' && !confirmInactive)) return; mutation.mutate(); }}>
      <div className="admin-form-grid">
        <label className="admin-wide">Tên sách<input required maxLength={500} value={form.title} onChange={e => set('title', e.target.value)} /></label>
        <label htmlFor="book-category">Thể loại<Select id="book-category" showSearch optionFilterProp="label" value={form.categoryId} options={options.categories.map(c => ({ value: c.id, label: c.name }))} onChange={value => set('categoryId', value)} /></label>
        <label htmlFor="book-author">Tác giả<Select id="book-author" showSearch allowClear optionFilterProp="label" placeholder="Chọn tác giả" value={form.authorId ?? undefined} options={options.authors.map(c => ({ value: c.id, label: c.name }))} onChange={value => set('authorId', value ?? null)} /></label>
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
      <div className="admin-actions"><button type="button" className="button outline" disabled={mutation.isPending} onClick={onCancel}>Để sau</button><button className="button" disabled={mutation.isPending || !form.categoryId}>{mutation.isPending ? 'Đang lưu…' : 'Lưu sách'}</button></div>
    </form>
  </Modal>;
}
