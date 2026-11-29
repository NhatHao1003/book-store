import { useEffect, useRef } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { RefreshCw, CheckCircle2, AlertCircle } from 'lucide-react';
import { getAiOverview, getVectorSyncState, startVectorSync } from './adminApi';
import { dateTime, QueryState } from './adminUi';
import { apiError } from '../../api/axiosClient';
import type { SyncState } from './adminTypes';

const isBusy = (state?: SyncState) => !!state && (state.status === 'QUEUED' || state.status === 'RUNNING' || state.queuedBooks > 0);
export default function AiPage() {
  const client = useQueryClient();
  const overview = useQuery({ queryKey: ['admin', 'ai'], queryFn: getAiOverview, refetchOnWindowFocus: false, retry: false });
  const sync = useQuery({ queryKey: ['admin', 'vector-sync'], queryFn: getVectorSyncState, enabled: !!overview.data, refetchOnWindowFocus: false,
    refetchInterval: query => isBusy(query.state.data) ? 1000 : false, retry: false });
  const state = sync.data ?? overview.data?.synchronization;
  const busy = isBusy(state);
  const wasBusy = useRef(false);
  useEffect(() => {
    if (wasBusy.current && !busy) void client.invalidateQueries({ queryKey: ['admin', 'ai'] });
    wasBusy.current = busy;
  }, [busy, client]);
  const mutation = useMutation({ mutationFn: startVectorSync, onSuccess: result => {
    client.setQueryData(['admin', 'vector-sync'], result);
    if (!isBusy(result)) void client.invalidateQueries({ queryKey: ['admin', 'ai'] });
  }, onError: () => { void sync.refetch(); } });
  const data = overview.data;
  const semantic = data?.features.find(f => f.id === 'SEMANTIC');
  const vectors = data?.vectors;
  const configured = semantic?.enabled && semantic.configured && semantic.initialized;
  const mismatch = !!vectors && ((vectors.missingBooks ?? 0) + (vectors.staleBooks ?? 0) + (vectors.extraVectors ?? 0) > 0);
  const hasError = state?.status === 'ERROR';
  const canSync = configured && vectors?.available && !busy && !mutation.isPending && (mismatch || hasError);
  const blockedReason = !configured ? 'Tìm kiếm ngữ nghĩa chưa bật hoặc chưa đủ cấu hình. Cập nhật cấu hình ở backend trước khi đồng bộ.' : !vectors?.available ? 'Chưa đọc được bảng vector. Kiểm tra database và cấu trúc bảng trước khi đồng bộ.' : '';
  return <>
    <div className="admin-heading"><div><p className="admin-eyebrow">KẾT NỐI & DỮ LIỆU</p><h1>Tích hợp AI</h1></div><button className="button outline" disabled={overview.isFetching} onClick={() => { void overview.refetch(); void sync.refetch(); }}><RefreshCw size={16} /> Cập nhật thông tin</button></div>
    <p className="admin-intro">Theo dõi các chức năng AI và giữ dữ liệu tìm kiếm đồng bộ với kệ sách.</p>
    <QueryState pending={overview.isPending} error={overview.error} retry={() => void overview.refetch()} />
    {data && <><div className="admin-table-wrap admin-ai-features"><table className="admin-table"><thead><tr><th>Chức năng</th><th>Nhà cung cấp / Model</th><th>Cấu hình</th><th>Hoạt động gần nhất</th></tr></thead><tbody>
      {data.features.map(feature => <tr key={feature.id}><td><strong>{feature.id === 'CHAT' ? 'Trợ lý tư vấn sách' : 'Tìm kiếm theo ngữ nghĩa'}</strong><small>{feature.dimensions ? `${feature.dimensions} chiều · MariaDB Vector` : 'Chatbot'}</small></td><td>{feature.provider}<small>{feature.model}</small></td>
        <td><span className={`admin-badge ${feature.enabled && feature.configured && feature.initialized ? '' : 'admin-badge-pending'}`}>{!feature.enabled ? 'Đã tắt' : !feature.configured ? 'Thiếu API key' : !feature.initialized ? 'Chưa khởi tạo được' : 'Đã bật · Đã cấu hình'}</span></td><td>{feature.lastOperation.status === 'NEVER' ? 'Chưa có kết quả trong phiên này' : feature.lastOperation.status === 'SUCCEEDED' ? 'Thành công' : 'Gặp lỗi'}<small>{dateTime(feature.lastOperation.at)}</small></td></tr>)}
    </tbody></table></div><p className="admin-footnote">Đã cấu hình không xác nhận dịch vụ luôn kết nối được. Kết quả gần nhất được ghi nhận từ lời gọi thật và đặt lại khi backend khởi động.</p>
      <section className="admin-vector-panel" aria-label="Dữ liệu vector ngữ nghĩa"><div className="admin-heading"><div><p className="admin-eyebrow">DỮ LIỆU TÌM KIẾM</p><h2>Chỉ mục vector ngữ nghĩa</h2></div><span className={`admin-badge ${busy || mismatch || hasError || !vectors?.available ? 'admin-badge-pending' : ''}`}>{busy ? 'Đang xử lý' : !vectors?.available ? 'Không đọc được dữ liệu' : mismatch || hasError ? 'Cần đồng bộ' : 'Đã đồng bộ'}</span></div>
        <div className="admin-vector-counts"><div><strong>{vectors?.activeVectors ?? '—'} <span>/ {vectors?.activeBooks ?? '—'}</span></strong><p>Vector của sách đang bán / Sách đang bán</p></div><div><strong>{vectors?.matchedBooks ?? '—'} <span>/ {vectors?.activeBooks ?? '—'}</span></strong><p>Sách có vector đúng nội dung</p></div></div>
        <dl className="admin-totals"><div><dt>Tổng vector lưu trong database</dt><dd>{vectors?.totalVectors ?? '—'}</dd></div><div><dt>Sách chưa có vector</dt><dd>{vectors?.missingBooks ?? '—'}</dd></div><div><dt>Vector có nội dung cũ</dt><dd>{vectors?.staleBooks ?? '—'}</dd></div><div><dt>Vector dư cần gỡ</dt><dd>{vectors?.extraVectors ?? '—'}</dd></div></dl>
        <p className="admin-detail-meta">Kiểm tra lúc {dateTime(vectors?.checkedAt ?? null)} · UTC+7</p>
        {busy && <p role="status" className="admin-notice">Đang xử lý {state?.queuedBooks} tác vụ; đã kiểm tra {state?.processedBooks} sách, thay đổi {state?.changedBooks} vector. Bạn có thể tiếp tục làm việc ở mục khác.</p>}
        {hasError && <p role="alert" className="admin-error"><AlertCircle size={17} /> Lượt đồng bộ gặp lỗi. Dữ liệu đã xử lý thành công được giữ lại; hãy kiểm tra dịch vụ và thử lại.</p>}
        {blockedReason && <p className="admin-warning">{blockedReason}</p>}
        {mutation.error && <p role="alert" className="admin-error">{apiError(mutation.error)}</p>}
        {sync.error && <p role="alert" className="admin-error">Không đọc được tiến độ. <button className="admin-link" onClick={() => void sync.refetch()}>Thử lại</button></p>}
        <div className="admin-vector-action"><button className="button" disabled={!canSync} onClick={() => mutation.mutate()}>{busy || mutation.isPending ? <RefreshCw size={16} /> : <CheckCircle2 size={16} />}{busy || mutation.isPending ? 'Đang đồng bộ…' : hasError ? 'Thử lại' : !mismatch && vectors?.available ? 'Đã đồng bộ đầy đủ' : 'Đồng bộ lại'}</button><span>Chỉ xử lý dữ liệu thiếu, cũ hoặc dư.</span></div>
      </section></>}
    <p className="admin-footnote">Sách thay đổi sẽ tự yêu cầu cập nhật vector. Hệ thống không chạy lịch đồng bộ hoặc quét danh mục khi khởi động. “Cập nhật thông tin” chỉ đọc database, không gọi Gemini.</p>
  </>;
}
