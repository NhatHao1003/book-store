import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { ArrowUpRight, BookOpen, CircleDollarSign, PackageCheck, ReceiptText } from 'lucide-react';
import { apiError } from '../../api/axiosClient';
import { formatCurrency as money } from '../../utils/formatCurrency';
import { getStoreStatistics } from './storeStatisticsApi';
import SalesChart from './SalesChart';
import './store-statistics.css';

function localDay(date: Date) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Bangkok', year: 'numeric', month: '2-digit', day: '2-digit' }).format(date);
}
function presetRange(days: number) {
  const to = localDay(new Date());
  const from = new Date(`${to}T00:00:00Z`);
  from.setUTCDate(from.getUTCDate() - days + 1);
  return { from: from.toISOString().slice(0, 10), to };
}
function growth(current: number, previous: number) {
  if (!previous) return current ? 'Kỳ trước bằng 0' : 'Không đổi';
  const percent = (current - previous) / previous * 100;
  return `${percent > 0 ? '+' : ''}${percent.toLocaleString('vi-VN', { maximumFractionDigits: 1 })}%`;
}

export default function StoreStatisticsPage() {
  const [range, setRange] = useState(() => presetRange(30));
  const [draft, setDraft] = useState(range);
  const [preset, setPreset] = useState('30 ngày');
  const [top, setTop] = useState(5);
  const [validation, setValidation] = useState('');
  const query = useQuery({ queryKey: ['admin', 'statistics', range.from, range.to, top],
    queryFn: ({ signal }) => getStoreStatistics(range.from, range.to, top, signal), retry: false });
  const data = query.data;
  function choosePreset(label: string, days: number) {
    const next = presetRange(days);
    if (label === 'Tháng này') next.from = next.to.slice(0, 8) + '01';
    setDraft(next); setRange(next); setPreset(label); setValidation('');
  }
  const cards = data ? [
    { label: 'Doanh thu tiền sách', value: data.summary.revenue, old: data.previousSummary.revenue, money: true, icon: CircleDollarSign },
    { label: 'Đơn hoàn tất', value: data.summary.completedOrders, old: data.previousSummary.completedOrders, money: false, icon: PackageCheck },
    { label: 'Số cuốn bán được', value: data.summary.unitsSold, old: data.previousSummary.unitsSold, money: false, icon: BookOpen },
    { label: 'Giá trị đơn trung bình', value: data.summary.averageOrderValue, old: data.previousSummary.averageOrderValue, money: true, icon: ReceiptText },
  ] : [];
  return <div className="store-statistics">
    <header className="admin-heading"><div><p className="admin-eyebrow">VẬN HÀNH CỬA HÀNG</p><h1>Thống kê cửa hàng</h1>
      <p className="admin-intro">Theo dõi doanh thu, sách bán chạy và tình trạng đơn hàng.</p></div>
      <Link className="store-text-link" to="/admin/orders">Quản lý đơn hàng <ArrowUpRight size={16} /></Link>
    </header>
    <form className="store-panel store-range" onSubmit={event => {
      event.preventDefault();
      const days = (Date.parse(draft.to) - Date.parse(draft.from)) / 86400000 + 1;
      if (!Number.isFinite(days) || days < 1 || days > 366) { setValidation('Chọn khoảng ngày hợp lệ, tối đa 366 ngày.'); return; }
      setValidation('');
      if (range.from === draft.from && range.to === draft.to) void query.refetch();
      else setRange({ ...draft });
    }}>
      <div className="store-presets" aria-label="Khoảng thời gian nhanh">
        {([['Hôm nay', 1], ['7 ngày', 7], ['30 ngày', 30], ['Tháng này', 1]] as const).map(([label, days]) =>
          <button key={label} type="button" aria-pressed={preset === label} onClick={() => choosePreset(label, days)}>{label}</button>)}
        {!preset && <span>Tùy chọn</span>}
      </div>
      <div className="store-range-inputs">
        <label>Từ ngày<input type="date" required value={draft.from} onChange={e => { setDraft({ ...draft, from: e.target.value }); setPreset(''); }} /></label>
        <label>Đến ngày<input type="date" required value={draft.to} onChange={e => { setDraft({ ...draft, to: e.target.value }); setPreset(''); }} /></label>
        <button className="button" disabled={query.isFetching}>Áp dụng / Làm mới</button>
        <span className="store-muted">UTC+7 · Tối đa 366 ngày</span>
      </div>
      {validation && <p className="store-error" role="alert">{validation}</p>}
    </form>
    {query.isPending && <p role="status">Đang tải thống kê cửa hàng…</p>}
    {query.isError && <div className="store-panel store-error" role="alert"><p>{apiError(query.error)}</p>
      {data && <p>Chưa làm mới được. Số liệu bên dưới là lần tải trước.</p>}
      <button className="button outline" onClick={() => void query.refetch()}>Thử lại</button></div>}
    {data && <>
      <p className="store-period">Đang xem {data.from} → {data.to}{query.isFetching ? ' · Đang cập nhật…' : ''}
        <span>So với {data.previousFrom} → {data.previousTo} · cùng số ngày</span></p>
      <section className="store-kpis" aria-label="Tổng quan kinh doanh">
        {cards.map(card => <article className="store-panel store-kpi" key={card.label}>
          <div><span>{card.label}</span><card.icon size={19} aria-hidden="true" /></div>
          <strong>{card.money ? money(card.value) : card.value.toLocaleString('vi-VN')}</strong>
          <small className={card.value < card.old ? 'store-decrease' : card.value > card.old ? 'store-increase' : ''}>{growth(card.value, card.old)}</small>
        </article>)}
      </section>
      <p className="store-definition">Doanh thu tiền sách = tiền hàng − giảm giá của đơn đã giao, đã thanh toán; tính theo ngày hoàn tất và chưa gồm phí vận chuyển.</p>
      {(data.dataQuality.undatedCompletedOrders > 0 || data.dataQuality.undatedPaidOrders > 0) && <p className="store-notice" role="status">
        Dữ liệu cũ: {data.dataQuality.undatedCompletedOrders} đơn hoàn tất và {data.dataQuality.undatedPaidOrders} đơn đã thanh toán thiếu ngày ghi nhận trên toàn cửa hàng. Các đơn thiếu ngày chưa được tính vào chỉ số tương ứng theo kỳ.
      </p>}
      {data.summary.completedOrders === 0 && <p className="store-notice" role="status">Chưa có đơn hoàn tất trong khoảng ngày này.</p>}
      <div className="store-main-grid">
        <SalesChart key={`${data.from}:${data.to}`} daily={data.daily} />
        <section className="store-panel" aria-label="Tình trạng đơn hàng">
          <div className="store-section-heading"><div><h2>Tình trạng đơn hàng</h2><p>Các đơn được tạo trong kỳ đã chọn</p></div></div>
          <p className="store-order-total"><strong>{data.orders.createdOrders.toLocaleString('vi-VN')}</strong> đơn được tạo</p>
          <ul className="store-status-list">{[
            ['Chờ xác nhận', data.orders.pendingOrders], ['Đã xác nhận', data.orders.confirmedOrders],
            ['Đang giao', data.orders.shippingOrders], ['Đã giao', data.orders.deliveredOrders], ['Đã hủy', data.orders.cancelledOrders],
          ].map(([label, count]) => <li key={label}>
            <span>{label}</span><meter aria-label={String(label)} min={0} max={Math.max(1, data.orders.createdOrders)} value={Number(count)} />
            <strong>{Number(count).toLocaleString('vi-VN')}</strong>
          </li>)}</ul>
          <p className="store-muted">Tỷ lệ hủy: {data.orders.createdOrders ? (data.orders.cancelledOrders / data.orders.createdOrders * 100).toLocaleString('vi-VN', { maximumFractionDigits: 1 }) : '0'}%</p>
        </section>
      </div>
      <section className="store-panel store-bestsellers" aria-label="Sách bán chạy">
        <div className="store-section-heading"><div><h2>Sách bán chạy</h2><p>Số cuốn trong đơn đã giao, đã thanh toán trong kỳ</p></div>
          <label className="store-top-label">Số sách hiển thị<select value={top} onChange={e => setTop(Number(e.target.value))}><option value={5}>Top 5</option><option value={10}>Top 10</option></select></label>
        </div>
        <div className="admin-table-wrap"><table className="admin-table"><caption className="admin-sr-only">Xếp hạng sách bán chạy</caption>
          <thead><tr><th scope="col">Hạng</th><th scope="col">Sách</th><th scope="col">Số cuốn</th><th scope="col">Số đơn có sách</th><th scope="col">Tiền hàng trước giảm</th><th scope="col">Tồn hiện tại</th></tr></thead>
          <tbody>{data.topBooks.map((book, index) => <tr key={book.bookId}>
            <td><span className="store-rank">{index + 1}</span></td><td><strong>{book.title}</strong><small className="admin-cell-note">#{book.bookId}</small></td>
            <td>{book.quantity.toLocaleString('vi-VN')}</td><td>{book.orderCount.toLocaleString('vi-VN')}</td><td>{money(book.grossSales)}</td>
            <td>{book.stock === null ? 'Không còn trong danh mục' : <span className={book.stock <= 5 ? 'store-stock-warning' : ''}>{book.stock} cuốn{book.stock <= 5 ? ' · Cần bổ sung' : ''}</span>}</td>
          </tr>)}
          {!data.topBooks.length && <tr><td colSpan={6} className="admin-empty">Chưa có sách bán thành công trong kỳ này.</td></tr>}
          </tbody></table></div>
        <p className="store-muted">Tiền hàng theo giá trong đơn, trước giảm giá chung và không gồm vận chuyển. Cảnh báo tồn khi còn tối đa 5 cuốn.</p>
      </section>
      <div className="store-bottom-grid">
        <section className="store-panel"><div className="store-section-heading"><div><h2>Tiền đã ghi nhận thanh toán</h2><p>Theo ngày thanh toán · gồm phí vận chuyển</p></div></div>
          <strong className="store-collected">{money(data.payments.collectedAmount)}</strong>
          <p className="store-muted">{data.payments.paidOrders.toLocaleString('vi-VN')} đơn · có thể gồm SePay chưa giao</p>
          <dl className="store-money-list"><div><dt>Thanh toán khi nhận hàng</dt><dd>{money(data.payments.codAmount)}</dd></div>
            <div><dt>Chuyển khoản SePay</dt><dd>{money(data.payments.sepayAmount)}</dd></div></dl>
        </section>
        <section className="store-panel"><div className="store-section-heading"><div><h2>Chi tiết giá trị bán hàng</h2><p>Các đơn hoàn tất trong kỳ</p></div></div>
          <dl className="store-money-list"><div><dt>Tiền hàng trước giảm</dt><dd>{money(data.summary.revenue + data.summary.discounts)}</dd></div>
            <div><dt>Giảm giá đã áp dụng</dt><dd>{money(data.summary.discounts)}</dd></div>
            <div><dt>Doanh thu tiền sách</dt><dd>{money(data.summary.revenue)}</dd></div>
            <div><dt>Phí vận chuyển thu khách</dt><dd>{money(data.summary.shippingFees)}</dd></div></dl>
          <p className="store-muted">{data.orders.unpaidOrders} đơn tạo trong kỳ còn chưa thanh toán: {money(data.orders.unpaidAmount)} (không gồm đơn hủy).</p>
        </section>
      </div>
      <aside className="store-notice store-attention"><span><strong>{data.overduePendingOrders.toLocaleString('vi-VN')} đơn chờ xác nhận quá 48 giờ</strong><br />Toàn cửa hàng, tính tại thời điểm tải báo cáo.</span>
        <Link className="store-text-link" to="/admin/orders?status=PENDING">Xem đơn chờ <ArrowUpRight size={16} /></Link>
      </aside>
    </>}
  </div>;
}
