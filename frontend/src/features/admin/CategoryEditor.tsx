import { useState } from 'react';
import { Modal } from 'antd';
import { useMutation } from '@tanstack/react-query';
import { saveAdminCategory } from './adminApi';
import { apiError } from '../../api/axiosClient';
import type { CategoryRow } from './adminTypes';

function slugify(name: string) { return name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[đĐ]/g, 'd').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 150).replace(/-$/, ''); }

export default function CategoryEditor({ category, onSaved, onCancel }: { category: CategoryRow | null; onSaved: () => void; onCancel: () => void }) {
  const [name, setName] = useState(category?.name ?? '');
  const [slug, setSlug] = useState(category?.slug ?? '');
  const [slugEdited, setSlugEdited] = useState(!!category);
  const mutation = useMutation({ mutationFn: () => saveAdminCategory(category?.id ?? null, { name: name.trim(), slug: slug.trim() }), onSuccess: onSaved });
  return <Modal open title={category ? 'Chỉnh sửa thể loại' : 'Thêm thể loại'} footer={null} onCancel={mutation.isPending ? undefined : onCancel} closable={!mutation.isPending} maskClosable={!mutation.isPending}>
    <form className="admin-form" onSubmit={e => { e.preventDefault(); if (name.trim() && /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(slug.trim())) mutation.mutate(); }}>
      <fieldset disabled={mutation.isPending} className="admin-editor-fields">
        <label>Tên thể loại<input required maxLength={150} value={name} onChange={e => { setName(e.target.value); if (!slugEdited) setSlug(slugify(e.target.value)); }} /></label>
        <label>Slug<input required maxLength={150} pattern="[a-z0-9]+(-[a-z0-9]+)*" value={slug} onChange={e => { setSlugEdited(true); setSlug(e.target.value); }} /></label>
      </fieldset>
      {mutation.error && <p role="alert" className="admin-error">{apiError(mutation.error)}</p>}
      <div className="admin-actions"><button type="button" className="button outline" disabled={mutation.isPending} onClick={onCancel}>Hủy</button><button className="button" disabled={mutation.isPending}>Lưu thể loại</button></div>
    </form>
  </Modal>;
}
