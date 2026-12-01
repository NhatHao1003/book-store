import { useState } from 'react';
import axios from 'axios';
import { Modal } from 'antd';
import { Search, Lock, Unlock, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { deleteAdminAccount, getAdminAccounts, setAccountStatus } from './adminApi';
import { Pager, QueryState, StatusBadge, useAdminFilters } from './adminUi';
import { apiError } from '../../api/axiosClient';
import type { AccountRow } from './adminTypes';

export default function AccountsPage() {
  const { filters, draft, setDraft, setFilter } = useAdminFilters();
  const client = useQueryClient();
  const query = useQuery({ queryKey: ['admin', 'accounts', filters], queryFn: ({ signal }) => getAdminAccounts(filters, signal) });
  const [selected, setSelected] = useState<AccountRow | null>(null);
  const [deleting, setDeleting] = useState<AccountRow | null>(null);
  const [notice, setNotice] = useState('');
  const [staleError, setStaleError] = useState('');
  const mutation = useMutation({ mutationFn: (account: AccountRow) => setAccountStatus(account.id, account.status === 'ACTIVE' ? 'BLOCKED' : 'ACTIVE'), onSuccess: () => { setSelected(null); void client.invalidateQueries({ queryKey: ['admin', 'accounts'] }); } });
  const removal = useMutation({
    mutationFn: deleteAdminAccount,
    onSuccess: () => {
      setDeleting(null);
      if (query.data?.items.length === 1 && filters.page > 0) setFilter('page', String(filters.page - 1));
      setStaleError('');
      setNotice('Đã xóa tài khoản.');
      void client.invalidateQueries({ queryKey: ['admin', 'accounts'] });
    },
    onError: (err) => {
      if (axios.isAxiosError(err) && err.response?.status === 404) {
        setDeleting(null);
        setNotice('');
        setStaleError('Dữ liệu đã được xóa hoặc không còn tồn tại.');
        void query.refetch();
      }
    },
  });
  return <section className="admin-list-page">
    <div className="admin-list-toolbar">
      <div className="admin-heading"><div><p className="admin-eyebrow">KẾT NỐI VỚI BẠN ĐỌC</p><h1>Tài khoản khách hàng</h1></div></div>
      <p className="admin-intro">Tra cứu khách hàng và quản lý trạng thái truy cập. Lịch sử mua hàng luôn được giữ lại.</p>
      {notice && <p role="status" className="admin-success">{notice}</p>}
      {(staleError || (removal.error && !deleting)) && <p role="alert" className="admin-error">{staleError || apiError(removal.error)}</p>}
      <div className="admin-filters"><label className="admin-search"><Search size={17} /><input aria-label="Tìm khách hàng" placeholder="Tên, email, số điện thoại…" value={draft} onChange={e => setDraft(e.target.value)} /></label>
        <label>Trạng thái<select value={filters.status ?? ''} onChange={e => setFilter('status', e.target.value)}><option value="">Tất cả trạng thái</option><option value="PENDING_VERIFICATION">Chờ xác minh</option><option value="ACTIVE">Hoạt động</option><option value="BLOCKED">Đã khóa</option></select></label></div>
    </div>
    <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()} />
    {query.data && <><div className="admin-table-wrap" key={JSON.stringify(filters)} role="region" aria-label="Danh sách tài khoản" tabIndex={0}><table className="admin-table"><thead><tr><th>Khách hàng</th><th>Liên hệ</th><th>Địa chỉ</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>
      {query.data.items.map(a => <tr key={a.id}><td><strong>{a.fullName}</strong><small>Khách hàng · #{a.id}</small></td><td>{a.email}<small>{a.phone}</small></td><td className="admin-address">{a.address || 'Chưa cập nhật'}</td><td><StatusBadge status={a.status} /></td>
        <td><div className="admin-row-actions">{a.status !== 'PENDING_VERIFICATION' && <button type="button" className={`admin-row-button ${a.status === 'ACTIVE' ? 'admin-row-button-warning' : ''}`} disabled={mutation.isPending || removal.isPending} aria-label={a.status === 'ACTIVE' ? 'Khóa tài khoản' : 'Mở khóa'} title={`${a.status === 'ACTIVE' ? 'Khóa' : 'Mở khóa'} ${a.fullName}`} onClick={() => { mutation.reset(); setSelected(a); }}>{a.status === 'ACTIVE' ? <Lock size={15} aria-hidden="true" /> : <Unlock size={15} aria-hidden="true" />}{a.status === 'ACTIVE' ? 'Khóa' : 'Mở khóa'}</button>}<button type="button" className="admin-row-button admin-row-button-danger" disabled={mutation.isPending || removal.isPending} aria-label={`Xóa ${a.fullName}`} onClick={() => { removal.reset(); setNotice(''); setStaleError(''); setDeleting(a); }}><Trash2 size={15} aria-hidden="true" />Xóa</button></div></td></tr>)}
      {!query.data.items.length && <tr><td colSpan={5} className="admin-empty">Chưa có khách hàng phù hợp.</td></tr>}
    </tbody></table></div><Pager {...query.data} onPage={p => setFilter('page', String(p))} /></>}
    <p className="admin-footnote">Khóa tài khoản sẽ chặn phiên đăng nhập hiện tại. Mở khóa cho phép khách đăng nhập lại bằng một phiên mới.</p>
    <Modal open={selected !== null} title={selected?.status === 'ACTIVE' ? 'Khóa tài khoản?' : 'Mở khóa tài khoản?'} footer={null} onCancel={mutation.isPending ? undefined : () => setSelected(null)} closable={!mutation.isPending} maskClosable={!mutation.isPending}>
      {selected && <><p><strong>{selected.fullName}</strong><br />{selected.email}</p><p className="admin-intro">{selected.status === 'ACTIVE' ? 'Khách sẽ không thể tiếp tục sử dụng tài khoản. Đơn hàng và dữ liệu đã có vẫn được giữ nguyên.' : 'Khách có thể đăng nhập trở lại. Token cũ đã thu hồi sẽ không được khôi phục.'}</p>
        {mutation.error && <p role="alert" className="admin-error">{apiError(mutation.error)}</p>}
        <div className="admin-actions"><button className="button outline" disabled={mutation.isPending} onClick={() => setSelected(null)}>Quay lại</button><button className={`button ${selected.status === 'ACTIVE' ? 'admin-danger' : ''}`} disabled={mutation.isPending} onClick={() => mutation.mutate(selected)}>{mutation.isPending ? 'Đang cập nhật…' : selected.status === 'ACTIVE' ? 'Xác nhận khóa' : 'Xác nhận mở khóa'}</button></div></>}
    </Modal>
    {deleting && <Modal open title="Xóa tài khoản?" footer={null} onCancel={removal.isPending ? undefined : () => setDeleting(null)} closable={!removal.isPending} maskClosable={!removal.isPending}>
      <p>Bạn muốn xóa tài khoản <strong>{deleting.fullName}</strong> ({deleting.email})? Thao tác này không thể hoàn tác.</p>
      {removal.error && <p role="alert" className="admin-error">{apiError(removal.error)}</p>}
      <div className="admin-actions"><button className="button outline" disabled={removal.isPending} onClick={() => setDeleting(null)}>Hủy</button><button className="button" disabled={removal.isPending} onClick={() => removal.mutate(deleting.id)}>{removal.isPending ? 'Đang xóa…' : 'Xác nhận xóa'}</button></div>
    </Modal>}
  </section>;
}
