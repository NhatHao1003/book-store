import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { apiError } from '../../api/axiosClient';
import { getAnalytics } from './analyticsApi';
import type { Analytics } from './trackingTypes';
import './analytics.css';

function localDay(date: Date) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Bangkok', year: 'numeric', month: '2-digit', day: '2-digit' }).format(date);
}
const labels: Record<keyof Analytics['summary'], string> = {
  activeVisitors: 'Khách có hoạt động', bookViews: 'Lượt xem sách', searches: 'Lượt tìm kiếm',
  cartAdds: 'Thao tác thêm giỏ', ordersCreated: 'Đơn được ghi nhận',
  chatMessages: 'Tin chat được tiếp nhận', recommendationClicks: 'Click gợi ý AI',
};

export default function AnalyticsPage() {
  const [range, setRange] = useState(() => ({ from: localDay(new Date(Date.now() - 6 * 86400000)), to: localDay(new Date()) }));
  const [draft, setDraft] = useState(range);
  const [validation, setValidation] = useState('');
  const query = useQuery({ queryKey: ['analytics', range.from, range.to], queryFn: () => getAnalytics(range.from, range.to), retry: false });
  return <main className="container inner-page analytics-page">
    <span className="eyebrow">QUẢN TRỊ · USER TRACKING</span>
    <h1>Hành vi khách hàng</h1>
    <p>Số liệu theo Asia/Bangkok (UTC+7). Khách là trình duyệt có hoạt động, có thể khác số người thật.</p>
    <form className="analytics-range panel" onSubmit={(e) => {
      e.preventDefault();
      const days = (Date.parse(draft.to) - Date.parse(draft.from)) / 86400000 + 1;
      if (!Number.isFinite(days) || days < 1 || days > 90) { setValidation('Chọn khoảng ngày hợp lệ, tối đa 90 ngày.'); return; }
      setValidation('');
      if (range.from === draft.from && range.to === draft.to) void query.refetch();
      else setRange({ ...draft });
    }}>
      <label>Từ ngày <input type="date" required value={draft.from} onChange={(e) => setDraft({ ...draft, from: e.target.value })} /></label>
      <label>Đến ngày <input type="date" required value={draft.to} onChange={(e) => setDraft({ ...draft, to: e.target.value })} /></label>
      <button className="button" disabled={query.isFetching}>Áp dụng / Làm mới</button>
      {validation && <p role="alert">{validation}</p>}
    </form>
    {query.isPending && <p role="status">Đang tải thống kê…</p>}
    {query.isError && <div className="panel" role="alert"><p>{apiError(query.error)}</p><button className="button" onClick={() => void query.refetch()}>Thử lại</button></div>}
    {query.data && <>
      <p>Đang xem: {query.data.from} → {query.data.to}{query.isFetching ? ' · Đang cập nhật…' : ''}</p>
      <section className="analytics-cards" aria-label="Tổng quan">
        {Object.entries(labels).map(([key, label]) => <article className="panel" key={key}><p>{label}</p><strong>{query.data.summary[key as keyof Analytics['summary']].toLocaleString('vi-VN')}</strong></article>)}
      </section>
      {query.data.engagement && <section className="panel">
        <h2>Điểm hành vi có trọng số: {query.data.engagement.totalScore.toLocaleString('vi-VN')}</h2>
        <p>Chính sách {query.data.engagement.policyVersion}: điểm = số lượt × trọng số. Đây là chỉ số ưu tiên hành vi; không phải doanh thu hay tỷ lệ chuyển đổi.</p>
        <table><thead><tr><th>Hành động</th><th>Trọng số</th><th>Số lượt</th><th>Điểm</th></tr></thead>
          <tbody>{query.data.engagement.actions.map(a => <tr key={a.eventType}><td>{a.eventType}</td><td>{a.weight}</td><td>{a.count}</td><td>{a.score}</td></tr>)}</tbody>
        </table>
      </section>}
      {query.data.summary.activeVisitors === 0 && <p role="status">Chưa có hoạt động trong khoảng ngày này.</p>}
      <section className="panel analytics-chart"><h2>Hoạt động theo ngày</h2><DailyChart daily={query.data.daily} /></section>
      <div className="analytics-tables">
        <section className="panel"><h2>10 sách được xem nhiều nhất</h2>
          {query.data.topBooks.length ? <table><thead><tr><th>Sách</th><th>Lượt xem</th></tr></thead><tbody>{query.data.topBooks.map(b => <tr key={b.bookId}><td>{b.title} <small>#{b.bookId}</small></td><td>{b.views}</td></tr>)}</tbody></table> : <p>Chưa có lượt xem sách.</p>}
        </section>
        <section className="panel"><h2>10 nội dung tìm kiếm phổ biến</h2>
          {query.data.topQueries.length ? <table><thead><tr><th>Nội dung</th><th>Chế độ</th><th>Lượt</th></tr></thead><tbody>{query.data.topQueries.map(q => <tr key={q.searchMode + ':' + q.query}><td>{q.query}</td><td>{{ hybrid: 'Kết hợp', keyword: 'Từ khóa', semantic: 'Ngữ nghĩa' }[q.searchMode] ?? q.searchMode}</td><td>{q.total}</td></tr>)}</tbody></table> : <p>Chưa có lượt tìm kiếm.</p>}
        </section>
      </div>
      <p>Tracking có thể thiếu do mạng hoặc đóng tab. “Đơn được ghi nhận” không dùng để đối soát doanh thu hay thay số đơn chính thức. Tin chat được tính khi tiếp nhận, kể cả khi AI trả lời lỗi.</p>
    </>}
  </main>;
}

function DailyChart({ daily }: { daily: Analytics['daily'] }) {
  const series = [ ['bookViews', 'Xem sách', '#246b4b'], ['searches', 'Tìm kiếm', '#a85f13'], ['chatMessages', 'Chat', '#5364be'] ] as const;
  const max = Math.max(1, ...daily.flatMap(d => [d.bookViews, d.searches, d.chatMessages]));
  const x = (i: number) => 48 + i * 700 / Math.max(1, daily.length - 1);
  const y = (n: number) => 200 - n / max * 160;
  return <>
    <svg viewBox="0 0 800 240" role="img" aria-label="Biểu đồ lượt xem sách, tìm kiếm và chat; bảng số liệu nằm bên dưới">
      {[0, 0.5, 1].map(f => <g key={f}><line x1="48" x2="748" y1={y(max * f)} y2={y(max * f)} stroke="#ddd" /><text x="4" y={y(max * f) + 5}>{Math.round(max * f)}</text></g>)}
      {series.map(([key, label, color]) => <g key={key}><polyline fill="none" stroke={color} strokeWidth="3" points={daily.map((d, i) => `${x(i)},${y(d[key])}`).join(' ')} />{daily.map((d, i) => <circle key={d.day} cx={x(i)} cy={y(d[key])} r="3" fill={color}><title>{d.day}: {label} {d[key]}</title></circle>)}</g>)}
      <text x="48" y="228">{daily[0]?.day}</text><text x="748" y="228" textAnchor="end">{daily.at(-1)?.day}</text>
    </svg>
    <div className="analytics-legend">{series.map(([key, label, color]) => <span key={key} style={{ color }}>● {label}</span>)}</div>
    <details><summary>Xem số liệu từng ngày</summary><table><thead><tr><th>Ngày</th><th>Xem sách</th><th>Tìm kiếm</th><th>Chat</th></tr></thead><tbody>{daily.map(d => <tr key={d.day}><td>{d.day}</td><td>{d.bookViews}</td><td>{d.searches}</td><td>{d.chatMessages}</td></tr>)}</tbody></table></details>
  </>;
}
