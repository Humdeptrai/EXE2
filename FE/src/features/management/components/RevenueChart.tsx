import { RowNumberHeader, RowNumberCell } from "./TableRowNumber";
import { useId, useState } from "react";
import { formatVnd } from "../../jobs/utils/jobFormat";
import { buildRevenueSeries, revenueScale, type RevenueBucket } from "./revenueModel";
import "./revenue.css";
export type { RevenueBucket } from "./revenueModel";

export default function RevenueChart({ days, today }: { days: RevenueBucket[]; today: string }) {
  const [selected, setSelected] = useState<string | null>(null);
  const id = useId();
  return <div className="op-revenue-chart-list">
    <nav className="op-revenue-chart-nav" aria-label="Chuyển đến biểu đồ">
      <a className="op-button secondary" href={`#${id}-fees`}>Biểu đồ phí kết nối thuần</a>
      <a className="op-button secondary" href={`#${id}-topups`}>Biểu đồ nạp tiền vào ví</a>
    </nav>
    <RevenueMetricChart id={`${id}-fees`} days={days} today={today} metric="fees" selected={selected} onSelect={setSelected}/>
    <RevenueMetricChart id={`${id}-topups`} days={days} today={today} metric="topups" selected={selected} onSelect={setSelected}/>
  </div>;
}

function RevenueMetricChart({ id, days, today, metric, selected, onSelect }: {
  id: string; days: RevenueBucket[]; today: string; metric: "fees" | "topups";
  selected: string | null; onSelect: (date: string) => void;
}) {
  const { rows, totalFees, totalTopups } = buildRevenueSeries(days, today);
  type Row = typeof rows[number];
  const daily = (day: Row) => metric === "fees" ? day.netFees : day.topups;
  const cumulative = (day: Row) => metric === "fees" ? day.cumulativeFees : day.cumulativeTopups;
  const recorded = rows.filter(day => day.available);
  const scale = revenueScale(recorded.flatMap(day => [daily(day), cumulative(day)]));
  const left = 100, top = 36, width = 640, height = 220;
  const x = (i: number) => left + (i + 0.5) / Math.max(1, rows.length) * width;
  const y = (value: number) => top + height - (value - scale.min) / (scale.max - scale.min) * height;
  const barWidth = Math.min(16, width / Math.max(1, rows.length) * .6);
  const bucket = recorded.find(day => day.date === selected) || recorded.at(-1);
  const chosen = bucket ? rows.findIndex(day => day.date === bucket.date) : -1;
  const last = recorded.at(-1);
  const path = recorded.map((day, i) => `${i ? "L" : "M"}${x(rows.findIndex(row => row.date === day.date))},${y(cumulative(day))}`).join(" ");
  const ticks = [...new Set([0, Math.floor((rows.length - 1) / 2), rows.length - 1])].filter(i => i >= 0 && i < rows.length);
  const dateLabel = (date: string) => date.split("-").reverse().join("/");
  const metricLabel = metric === "fees" ? "Phí kết nối thuần" : "Tiền nạp vào ví";
  const total = metric === "fees" ? totalFees : totalTopups;

  return <section id={id} className="op-revenue-chart-panel" data-revenue-metric={metric} aria-labelledby={`${id}-title`}>
    <h3 id={`${id}-title`}>{metricLabel}</h3>
    <p className="op-revenue-help">{metric === "fees" ? "Phí thuần = phí đã thu − phí đã hoàn. Cột thể hiện phí thuần từng ngày; đường thể hiện phí thuần lũy kế tháng." : "Cột thể hiện tiền nạp vào ví từng ngày; đường thể hiện tiền nạp lũy kế tháng. Số liệu theo ngày giao dịch sau khi admin chỉnh sửa."}</p>
    <div className="op-revenue-total"><span>{metricLabel} trong tháng</span><strong data-testid="chart-month-total">{formatVnd(total)}</strong></div>
    <div className="op-revenue-legend"><span><i className="op-legend-bar"/>Từng ngày</span><span><i className="op-legend-line"/>Lũy kế trong tháng</span></div>
    <div className="op-revenue-selection" aria-live="polite">{bucket ? <>
      <span>Ngày {dateLabel(bucket.date)}{bucket.date === today ? " · Hôm nay (chưa hết ngày)" : bucket.date > today ? " · Giao dịch ghi nhận ngày tương lai" : ""}</span>
      <span>{metric === "fees" ? "Phí thuần trong ngày" : "Nạp vào ví trong ngày"}: <strong data-testid="chart-selected-daily">{formatVnd(daily(bucket))}</strong></span>
      <span>{metric === "fees" ? "Phí thuần lũy kế" : "Tiền nạp lũy kế"} đến ngày này: <strong data-testid="chart-selected-cumulative">{formatVnd(cumulative(bucket))}</strong></span>
    </> : "Chưa có ngày phát sinh trong kỳ này."}</div>
    <div className="op-revenue-plot"><svg viewBox="0 0 820 300" role="img" aria-label={`Biểu đồ ${metricLabel.toLowerCase()}: cột từng ngày và đường lũy kế tháng. Đơn vị đồng.`}>
      {scale.ticks.map(value => <g key={value}><line x1={left} x2={left + width} y1={y(value)} y2={y(value)} stroke="#dce8eb" strokeDasharray="4 5"/><text x={left - 12} y={y(value) + 4} textAnchor="end" fontSize="12" fill="#526b74">{new Intl.NumberFormat("vi-VN").format(value)}</text></g>)}
      <text x="6" y="16" fontSize="12" fill="#526b74">VNĐ</text>
      <text x={left} y="16" fontSize="12" fontWeight="700" fill="#526b74">{metricLabel} · Cột từng ngày / Đường lũy kế</text>
      <line x1={left} x2={left + width} y1={y(0)} y2={y(0)} stroke="#526b74"/>
      {rows.map((day, i) => day.available && <rect key={day.date} data-series="daily" data-date={day.date} data-value={daily(day)} x={x(i) - barWidth / 2} y={Math.min(y(0), y(daily(day)))} width={barWidth} height={Math.abs(y(0) - y(daily(day)))} fill="#007f95" opacity={chosen === i ? .6 : .28}/>)}
      {recorded.length > 0 && <path data-series="cumulative" d={path} fill="none" stroke="#007f95" strokeWidth="3"/>}
      {chosen >= 0 && <line x1={x(chosen)} x2={x(chosen)} y1={top} y2={top + height} stroke="#007f95" strokeDasharray="3 5"/>}
      {rows.map((day, i) => day.available && <g key={day.date} role="button" tabIndex={0} data-date={day.date}
        aria-label={`${metricLabel} ngày ${dateLabel(day.date)}: trong ngày ${formatVnd(daily(day))}; lũy kế ${formatVnd(cumulative(day))}`}
        onClick={() => onSelect(day.date)} onMouseEnter={() => onSelect(day.date)} onFocus={() => onSelect(day.date)}
        onKeyDown={event => { if (event.key === "Enter" || event.key === " ") { event.preventDefault(); onSelect(day.date); } }}>
        <title>{`${metricLabel} · ${dateLabel(day.date)} · Trong ngày: ${formatVnd(daily(day))} · Lũy kế: ${formatVnd(cumulative(day))}`}</title>
        <rect x={x(i) - width / Math.max(1, rows.length) / 2} y={top} width={width / Math.max(1, rows.length)} height={height} fill="transparent"/>
        <circle data-series="cumulative-point" data-value={cumulative(day)} cx={x(i)} cy={y(cumulative(day))} r={chosen === i ? 5 : 3} fill="#007f95"/>
      </g>)}
      {bucket && <text data-testid="chart-point-label" x={x(chosen)} y={Math.max(18, y(cumulative(bucket)) - 12)} textAnchor="middle" fontSize="12" fontWeight="700" fill="#526b74">{formatVnd(cumulative(bucket))}</text>}
      {last && bucket?.date !== last.date && <text x={x(rows.findIndex(day => day.date === last.date)) + 8} y={y(cumulative(last)) + 4} fontSize="12" fontWeight="700" fill="#526b74">{formatVnd(cumulative(last))}</text>}
      {ticks.map(i => <text key={i} x={x(i)} y="282" textAnchor="middle" fontSize="13" fill="#526b74">{rows[i].date.slice(-2)}</text>)}
    </svg></div>
    <div className="op-chart-days" aria-label={`Chọn ngày xem ${metricLabel.toLowerCase()}`}>{rows.map(day => <button key={day.date} disabled={!day.available} aria-pressed={bucket?.date === day.date} className={bucket?.date === day.date ? "selected" : ""} onClick={() => onSelect(day.date)} aria-label={`${metricLabel} ngày ${day.date}: ${day.available ? formatVnd(daily(day)) : "Chưa đến ngày, chưa có giao dịch"}`}>{Number(day.date.slice(-2))}</button>)}</div>
    <p className="op-revenue-help">Ngày tương lai có giao dịch vẫn được vẽ đúng ngày ghi nhận. Chọn điểm hoặc ngày bên dưới để xem chi tiết trên cả hai biểu đồ.</p>
    {bucket && <dl className="op-day-breakdown">{metric === "fees" ? <><div><dt>Phí đã thu trong ngày</dt><dd>{formatVnd(bucket.fees)}</dd></div><div><dt>Phí đã hoàn trong ngày</dt><dd>{formatVnd(bucket.refunds)}</dd></div><div><dt>Phí thuần trong ngày</dt><dd>{formatVnd(bucket.netFees)}</dd></div></> : <><div><dt>Nạp vào ví trong ngày</dt><dd>{formatVnd(bucket.topups)}</dd></div><div><dt>Tiền nạp lũy kế đến ngày này</dt><dd>{formatVnd(bucket.cumulativeTopups)}</dd></div></>}</dl>}
    <details className="op-revenue-data"><summary>Xem chi tiết {metricLabel.toLowerCase()} từng ngày và lũy kế</summary><div className="op-table-scroll"><table className="op-table">
      <thead><tr><RowNumberHeader/><th>Ngày</th>{metric === "fees" && <><th>Phí đã thu</th><th>Phí đã hoàn</th></>}<th>{metricLabel} trong ngày</th><th>{metricLabel} lũy kế</th></tr></thead>
      <tbody>{recorded.map((day, index) => <tr key={day.date}><RowNumberCell index={index}/><td>{dateLabel(day.date)}</td>{metric === "fees" && <><td>{formatVnd(day.fees)}</td><td>{formatVnd(day.refunds)}</td></>}<td>{formatVnd(daily(day))}</td><td>{formatVnd(cumulative(day))}</td></tr>)}</tbody>
      <tfoot><tr><th colSpan={2}>Tổng tháng</th>{metric === "fees" && <><td>{formatVnd(rows.reduce((sum, day) => sum + day.fees, 0))}</td><td>{formatVnd(rows.reduce((sum, day) => sum + day.refunds, 0))}</td></>}<td>{formatVnd(total)}</td><td>{formatVnd(total)}</td></tr></tfoot>
    </table></div></details>
  </section>;
}
