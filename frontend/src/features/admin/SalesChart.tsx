import { useId, useState } from 'react';
import type { DailySales } from './storeStatisticsApi';
import { formatCurrency as money } from '../../utils/formatCurrency';
import { Pager } from './adminUi';

export default function SalesChart({ daily }: { daily: DailySales[] }) {
  const [metric, setMetric] = useState<'revenue' | 'completedOrders'>('revenue');
  const [page, setPage] = useState(0);
  const currentPage = Math.min(page, Math.max(0, Math.ceil(daily.length / 15) - 1));
  const id = useId();
  const max = Math.max(1, ...daily.map(day => day[metric]));
  const points = daily.map((day, index) => ({ ...day,
    x: 64 + index / Math.max(1, daily.length - 1) * 624,
    y: 192 - day[metric] / max * 160,
  }));
  const path = points.map((p, i) => `${i ? 'L' : 'M'}${p.x},${p.y}`).join(' ');
  const label = metric === 'revenue' ? 'Doanh thu tiền sách' : 'Đơn hoàn tất';
  const number = (value: number) => value.toLocaleString('vi-VN', { notation: 'compact', maximumFractionDigits: 1 });
  return <section className="store-panel store-chart" aria-label="Xu hướng bán hàng">
    <div className="store-section-heading">
      <div><h2>Nhịp bán hàng</h2><p>Theo ngày hoàn tất đơn · UTC+7</p></div>
      <div className="store-switch" aria-label="Chỉ số biểu đồ">
        <button type="button" aria-pressed={metric === 'revenue'} onClick={() => setMetric('revenue')}>Doanh thu</button>
        <button type="button" aria-pressed={metric === 'completedOrders'} onClick={() => setMetric('completedOrders')}>Số đơn</button>
      </div>
    </div>
    <svg viewBox="0 0 720 235" role="img" aria-labelledby={id}>
      <title id={id}>{label} theo ngày; xem bảng số liệu bên dưới để đọc giá trị chi tiết.</title>
      {[0, 0.5, 1].map(ratio => <g key={ratio}>
        <line x1="64" x2="688" y1={192 - ratio * 160} y2={192 - ratio * 160} className="store-grid-line" />
        <text x="54" y={196 - ratio * 160} textAnchor="end">{number(max * ratio)}</text>
      </g>)}
      {points.length > 0 && <>
        <path d={`${path} L${points[points.length - 1].x},192 L64,192 Z`} className="store-chart-area" />
        <path d={path} className="store-chart-line" />
        {points.map((point, index) => <g key={point.day}>
          <circle cx={point.x} cy={point.y} r={points.length > 60 ? 2 : 3.5} className="store-chart-point">
            <title>{point.day}: {metric === 'revenue' ? money(point.revenue) : `${point.completedOrders} đơn`}</title>
          </circle>
          {(index === 0 || index === points.length - 1 || index % Math.max(1, Math.ceil(points.length / 5)) === 0)
            && <text x={point.x} y="218" textAnchor="middle">{point.day.slice(8)}/{point.day.slice(5, 7)}</text>}
        </g>)}
      </>}
    </svg>
    <details className="store-chart-data"><summary>Xem bảng số liệu theo ngày</summary>
      <div className="admin-table-wrap" key={currentPage} tabIndex={0} role="region" aria-label="Số liệu theo ngày"><table className="admin-table"><caption className="admin-sr-only">Doanh thu và đơn hoàn tất theo ngày</caption>
        <thead><tr><th scope="col">Ngày</th><th scope="col">Doanh thu tiền sách</th><th scope="col">Đơn hoàn tất</th></tr></thead>
        <tbody>{daily.slice(currentPage * 15, (currentPage + 1) * 15).map(day => <tr key={day.day}><td>{day.day}</td><td>{money(day.revenue)}</td><td>{day.completedOrders}</td></tr>)}</tbody>
      </table></div>
      <Pager page={currentPage} totalPages={Math.ceil(daily.length / 15)} totalItems={daily.length} onPage={setPage} />
    </details>
  </section>;
}
