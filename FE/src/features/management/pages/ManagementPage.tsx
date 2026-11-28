import { RowNumberHeader, RowNumberCell } from "../components/TableRowNumber";
import AdminLedgerDateForm from "../components/AdminLedgerDateForm";
import AdminConnectionDatesForm from "../components/AdminConnectionDatesForm";
import AdminTopUpDateForm from "../components/AdminTopUpDateForm";
import AdminMatchScheduleForm from "../components/AdminMatchScheduleForm";
import { getOperatorPage } from "../../../services/operatorPageService";
import AdminWalletCreditForm from "../components/AdminWalletCreditForm";
import UserNotice from "../../../components/feedback/UserNotice";
import { type FormEvent, useCallback, useEffect, useState } from "react";
import api from "../../../config/axios";
import VndInput from "../../../components/ui/VndInput";
import { AppIcon } from "../../../components/ui/AppIcon";
import ImageViewer from "../../../components/ui/ImageViewer";
import OperatorModal from "../components/OperatorModal";
import { PageHeading, FilterBar, Pagination, StatusBadge, useOperatorFilters, operatorLabels } from "../components/OperatorUi";
import type { ApiResponse } from "../../../types/api";
import type { JobPost } from "../../../types/job";
import { formatVnd } from "../../jobs/utils/jobFormat";
import { getApiErrorMessage } from "../../auth/utils/apiError";

type Row = Record<string, string | number | boolean | null>;
type Settings = { consumerFee: number; providerFee: number; minTopUp: number; maxTopUp: number; topUpEnabled: boolean; paymentWindowMinutes: number; ratingDelayMinutes: number; facePhotoUploadEnabled?: boolean };
type Action = { title: string; url: string; method: "post" | "patch"; body: Record<string, string | number | boolean | null>; summary: string; role?: string };
const sections: Record<string, { title: string; subtitle: string; url: string; columns: string[] }> = {
  jobs: { title: "Quản lý bài đăng", subtitle: "Kiểm tra nội dung, ảnh gốc và trạng thái hiển thị.", url: "/staff/jobs", columns: ["title", "status", "hidden", "ownerName", "scheduledDate", "startTime"] },
  users: { title: "Quản lý tài khoản", subtitle: "Quản lý vai trò và trạng thái hoạt động.", url: "/admin/users", columns: ["fullName", "email", "role", "active", "balance"] },
  matches: { title: "Quản lý kết nối", subtitle: "Theo dõi tất cả matching, điều chỉnh lịch công việc hoặc xử lý hoàn phí.", url: "/admin/matches", columns: ["title", "consumerName", "providerName", "scheduledDate", "startTime", "expectedEndAt", "consumerPaymentStatus", "providerPaymentStatus", "consumerPaidAt", "providerPaidAt", "connectionSucceededAt", "paymentDeadlineAt", "status"] },
  topups: { title: "Đơn nạp tiền", subtitle: "Theo dõi đơn payOS và thời điểm cộng tiền vào ví.", url: "/admin/topups", columns: ["orderCode", "ownerName", "amount", "status", "createdAt"] },
  ledger: { title: "Sổ giao dịch ví", subtitle: "Lịch sử nạp tiền, trừ phí và hoàn phí.", url: "/admin/ledger", columns: ["ownerName", "kind", "amount", "balanceAfter", "occurredAt"] },
  audit: { title: "Nhật ký quản trị", subtitle: "Các thay đổi quan trọng về tiền, tài khoản, cấu hình và kết quả xử lý. Thao tác xem hoặc nhận xử lý thông thường được lọc khỏi danh sách.", url: "/admin/audit", columns: ["action", "actorName", "actorEmail", "detail", "occurredAt"] },
  settings: { title: "Phí & giới hạn nạp", subtitle: "Cấu hình phí kết nối, ví và phương thức xác minh danh tính.", url: "/admin/settings", columns: [] },
};
const labels: Record<string, string> = { consumerPaidAt: "Người thuê thanh toán lúc", providerPaidAt: "Người nhận thanh toán lúc", paidAt: "Hoàn tất thanh toán lúc", connectionSucceededAt: "Kết nối thành công lúc", scheduledDate: "Ngày làm việc", startTime: "Giờ bắt đầu", expectedEndAt: "Dự kiến kết thúc", paymentDeadlineAt: "Hạn thanh toán", consumerPaymentStatus: "Phí người thuê", providerPaymentStatus: "Phí người nhận", paymentStatus: "Thanh toán tổng", originalOccurredAt: "Ngày giao dịch gốc", originalCreatedAt: "Ngày tạo đơn gốc", originalCreditedAt: "Ngày cộng tiền gốc", actorEmail: "Email người thực hiện", actorName: "Tên người thực hiện", ownerName: "Người dùng", consumerName: "Người thuê", providerName: "Người nhận việc", id: "Mã", fullName: "Họ tên", email: "Email", role: "Vai trò", active: "Hoạt động", balance: "Số dư ví", amount: "Số tiền", balanceAfter: "Số dư sau", kind: "Loại giao dịch", description: "Nội dung", occurredAt: "Thời gian", ownerId: "Chủ tài khoản", status: "Trạng thái", targetType: "Loại báo cáo", targetId: "Đối tượng", reporterId: "Người báo cáo", reason: "Nội dung báo cáo", resolution: "Phản hồi", createdAt: "Ngày tạo", title: "Tiêu đề", hidden: "Kiểm duyệt", action: "Sự kiện", detail: "Chi tiết", actorId: "ID tài khoản người thực hiện", orderCode: "Mã đơn", checkoutUrl: "Link thanh toán", paymentLinkId: "Mã cổng", requestId: "Mã yêu cầu", creditedAt: "Đã cộng tiền", consumerId: "Người thuê", providerId: "Người nhận việc", dedupeKey: "Mã chống lặp", resolvedAt: "Ngày xử lý", resolvedBy: "Người xử lý", ratingOpensAt: "Mở đánh giá", ratingClosesAt: "Đóng đánh giá" };
const stateLabels: Record<string, string> = { OPEN: "Mới", IN_REVIEW: "Đang xem xét", RESOLVED: "Đã giải quyết", REJECTED: "Từ chối", PENDING: "Chờ xử lý", PAID: "Đã thanh toán", CREDITED: "Đã cộng ví", CANCELLED: "Đã hủy", REFUNDED: "Đã hoàn", USER: "Người dùng", STAFF: "Nhân viên", ADMIN: "Quản trị viên", JOB: "Bài đăng", MATCH: "Kết nối", CONNECTION_FEE: "Phí kết nối", TOPUP: "Nạp tiền", REFUND: "Hoàn phí" };
function display(key: string, value: Row[string]) {
  if (value === null || value === undefined || value === "") return "—";
  if (["balance", "balanceAfter", "amount"].includes(key)) return formatVnd(Number(value));
  if (["consumerPaidAt", "providerPaidAt", "paidAt", "connectionSucceededAt", "originalOccurredAt", "originalCreatedAt", "originalCreditedAt", "createdAt", "occurredAt", "creditedAt", "resolvedAt", "paymentDeadlineAt", "expectedEndAt", "ratingOpensAt", "ratingClosesAt"].includes(key)) return new Date(String(value)).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" });
  if (key === "hidden") return value ? "Đang ẩn" : "Hiển thị";
  if (typeof value === "boolean") return value ? "Hoạt động" : "Đã khóa";
  return operatorLabels[String(value)] || stateLabels[String(value)] || String(value);
}

export default function ManagementPage({ panel }: { panel: string }) {
  const section = sections[panel];
  const { page, size, setSize, setPage, search, state: filter, apply } = useOperatorFilters(); const [last, setLast] = useState(true); const [total, setTotal] = useState(0);
  const [rows, setRows] = useState<Row[]>([]); const [settings, setSettings] = useState<Settings | null>(null);
  const [loading, setLoading] = useState(true); const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState(""); const [error, setError] = useState("");

  const [creditBusy,setCreditBusy]=useState(false);
  const [creditUser,setCreditUser]=useState<Row|null>(null);
  const [connectionDateId,setConnectionDateId]=useState<string|null>(null);
  const [ledgerDateId,setLedgerDateId]=useState<string|null>(null);
  const [topupDateOrder,setTopupDateOrder]=useState<string|null>(null);
  const [scheduleMatchId, setScheduleMatchId] = useState<string | null>(null);
  const [detail, setDetail] = useState<Row | null>(null); const [job, setJob] = useState<JobPost | null>(null);
  const [image, setImage] = useState<{ url: string; name: string } | null>(null);
  const [action, setAction] = useState<Action | null>(null); const [reason, setReason] = useState(""); const [role, setRole] = useState("USER");
  const load = useCallback(async (signal?: AbortSignal) => {
    setLoading(true);
    try {
      if (panel === "settings") {
        const response = await api.get<ApiResponse<Settings>>(section.url, { signal });
        if (signal?.aborted) return;
        setSettings(response.data.result);
      } else {
        const result = await getOperatorPage<Row>(section.url, { page, size, search, state: filter }, signal);
        if (signal?.aborted) return;
        setRows(result.content); setLast(result.last); setTotal(result.totalElements);
      }
      setError("");
    } catch (e) { if (!signal?.aborted) { setRows([]); setError(getApiErrorMessage(e, "Không thể tải dữ liệu.")); } }
    finally { if (!signal?.aborted) setLoading(false); }
  }, [page, size, panel, section.url, search, filter]);
  useEffect(() => { const controller = new AbortController(); const timer = window.setTimeout(() => void load(controller.signal), 0); return () => { clearTimeout(timer); controller.abort(); }; }, [load]);
  async function viewJob(id: string) {
    setError(""); setDetail(null);
    try { setJob((await api.get<ApiResponse<JobPost>>(`/staff/jobs/${id}`)).data.result); }
    catch (e) { setError(getApiErrorMessage(e, "Không thể mở bài đăng.")); }
  }
  function startAction(next: Action) { setDetail(null); setAction(next); setReason(""); setRole(next.role || "USER"); setError(""); }
  async function confirm(e: FormEvent) {
    e.preventDefault(); if (!action || busy || !reason.trim()) return;
    setBusy(true);
    try {
      const body = { ...action.body, ...(action.role ? { role } : {}), reason: reason.trim() };
      await api[action.method](action.url, body); setAction(null); setDetail(null); setMessage("Đã cập nhật thành công."); await load();
    } catch (e) { setError(getApiErrorMessage(e, "Thao tác không thành công.")); }
    finally { setBusy(false); }
  }
  async function saveSettings(e: FormEvent) {
    e.preventDefault(); if (!settings || busy) return;
    setBusy(true); setError(""); setMessage("");
    try { await api.put("/admin/settings", settings); setMessage("Đã lưu cấu hình. Phí và thời gian mới áp dụng cho matching mới."); await load(); }
    catch (e) { setError(getApiErrorMessage(e, "Không thể lưu cấu hình.")); }
    finally { setBusy(false); }
  }
  async function saveIdentitySettings() {
    if (!settings || busy) return;
    setBusy(true); setError(""); setMessage("");
    try {
      const response = await api.patch<ApiResponse<Settings>>("/admin/settings/identity", { facePhotoUploadEnabled: settings.facePhotoUploadEnabled === true });
      setSettings(current => current ? { ...current, facePhotoUploadEnabled: response.data.result.facePhotoUploadEnabled === true } : current);
      setMessage(response.data.result.facePhotoUploadEnabled ? "Đã bật tải ảnh khuôn mặt. Hồ sơ dùng ảnh tải lên cần ADMIN xét duyệt." : "Đã tắt tải ảnh khuôn mặt. Người dùng tiếp tục quét trực tiếp bằng camera.");
    } catch (error) { setError(getApiErrorMessage(error, "Không lưu được phương thức xác minh.")); }
    finally { setBusy(false); }
  }
  function actions(row: Row) {
    const buttons = [];
    if(panel === "ledger" && ["TOPUP","CONNECTION_FEE","REFUND","ADMIN_CREDIT"].includes(String(row.kind))) buttons.push(<button key="ledger-date" className="op-row-button" onClick={()=>{setDetail(null);setLedgerDateId(String(row.id));}}>Chỉnh ngày giờ</button>);
    if(panel === "matches" && row.paymentStatus !== "REFUNDED" && [row.consumerPaymentStatus,row.providerPaymentStatus].includes("PAID")) buttons.push(<button key="payment-dates" className="op-row-button" onClick={()=>{setDetail(null);setConnectionDateId(String(row.id));}}>Chỉnh ngày thanh toán</button>);
    if(panel === "topups" && row.status === "PAID") buttons.push(<button key="date" className="op-row-button" onClick={()=>{setDetail(null);setTopupDateOrder(String(row.orderCode));}}>Chỉnh ngày giao dịch</button>);
    if (panel === "matches") buttons.push(<button key="schedule" className="op-row-button primary" disabled={busy} onClick={() => { setDetail(null); setScheduleMatchId(String(row.id)); }}>Chỉnh lịch</button>);
    if(panel === "users" && row.role === "USER") buttons.push(<button key="credit" className="op-row-button primary" onClick={()=>setCreditUser(row)}>Cộng tiền ví</button>);
    if (panel === "jobs") buttons.push(<button key="view" className="op-row-button primary" onClick={() => void viewJob(String(row.id))}>Xem bài & ảnh</button>);
    if (panel === "jobs") buttons.push(<button key="hide" className="op-row-button" disabled={busy} onClick={() => startAction({ title: row.hidden ? "Hiện lại bài đăng" : "Ẩn bài đăng", summary: String(row.title), url: `/staff/jobs/${row.id}/visibility`, method: "patch", body: { hidden: !row.hidden } })}>{row.hidden ? "Hiện bài" : "Ẩn bài"}</button>);
    if (panel === "users" && row.role !== "ADMIN") {
      buttons.push(<button key="role" className="op-row-button" disabled={busy} onClick={() => startAction({ title: "Thay đổi vai trò", summary: String(row.fullName), url: `/admin/users/${row.id}`, method: "patch", body: { active: row.active }, role: String(row.role) })}>Đổi vai trò</button>);
      buttons.push(<button key="active" className="op-row-button" disabled={busy} onClick={() => startAction({ title: row.active ? "Khóa tài khoản" : "Mở tài khoản", summary: String(row.fullName), url: `/admin/users/${row.id}`, method: "patch", body: { role: row.role, active: !row.active } })}>{row.active ? "Khóa" : "Mở khóa"}</button>);
    }
    if (panel === "matches" && row.status !== "EXPIRED" && row.paymentStatus !== "REFUNDED" && [row.consumerPaymentStatus,row.providerPaymentStatus].includes("PAID")) buttons.push(<button key="refund" className="op-row-button danger" disabled={busy} onClick={() => startAction({ title: "Hoàn phí về ví", summary: "Hoàn các khoản phí thực tế đã trả và khóa liên hệ/chat của kết nối này. " + String(row.title), url: `/admin/matches/${row.id}/refund`, method: "post", body: {} })}>Hoàn phí</button>);
    return buttons;
  }
  const filtered = rows;
  const choices: Record<string,string[]> = { jobs: ["DRAFT","PUBLISHED","COMPLETED","CANCELLED","HIDDEN","VISIBLE"], users: ["USER","STAFF","ADMIN","ACTIVE_USER","LOCKED_USER"], matches: ["WAITING_PAYMENT","CONNECTED","COMPLETED","DISCONNECTED","EXPIRED"], topups: ["CREATED","PENDING","PAID","CANCELLED","EXPIRED"], ledger: ["TOPUP","CONNECTION_FEE","REFUND","ADMIN_CREDIT"], audit: ["LEDGER_DATE_CHANGE","CONNECTION_DATE_CHANGE","TOPUP_DATE_CHANGE","IDENTITY_ADMIN_EXEMPTION","ADMIN_WALLET_CREDIT","CONNECTION_REFUND","USER_ACCESS","JOB_VISIBILITY","FEE_SETTINGS","RATING_SETTINGS","MATCHING_REQUIREMENTS_SETTINGS","REGISTRATION_EMAIL_SETTINGS","IDENTITY_PHOTO_UPLOAD_SETTINGS","MATCH_SCHEDULE_CHANGE","IDENTITY_APPROVE","IDENTITY_REJECT","IDENTITY_MANUAL_APPROVAL","IDENTITY_OWNERSHIP_TRANSFER","IDENTITY_DOCUMENT_CORRECTION","IDENTITY_REGISTRY_BACKFILL","REPORT_RESOLVE","REPORT_RESOLVED","REPORT_REJECTED"] };
  const options = Object.fromEntries((choices[panel] || []).map(key => [key,operatorLabels[key] || key]));
  return <div>
    <PageHeading title={section.title} description={section.subtitle} actions={<button className="op-button secondary" disabled={loading || busy} onClick={() => void load()}><AppIcon name="refresh" className="op-icon" />Làm mới</button>} />
    {message && <p className="op-notice" role="status">{message}</p>}
    {error && !action && <UserNotice message={error} error />}
    {panel === "settings" ? settings && <form className="op-settings-layout" onSubmit={saveSettings}><section className="op-card"><header><div><h2>Phí kết nối</h2><p>Matching đã chốt giữ nguyên mức phí cũ.</p></div><span className="op-pill">VNĐ</span></header><div className="op-field-grid">{([{ key: "consumerFee", label: "Người thuê trả" }, { key: "providerFee", label: "Người nhận việc trả" }, { key: "minTopUp", label: "Nạp tối thiểu" }, { key: "maxTopUp", label: "Nạp tối đa" }] as const).map((f) => <label key={f.key}>{f.label}<VndInput required value={String(settings[f.key])} onValueChange={(v) => setSettings({ ...settings, [f.key]: Number(v) })} /></label>)}</div><div className="op-field-grid mt-5"><label>Thời hạn thanh toán (phút)<input type="number" min={1} max={43200} step={1} required value={settings.paymentWindowMinutes ?? 1440} onChange={(e) => setSettings({ ...settings, paymentWindowMinutes: Number(e.target.value) })} /></label><label>Chờ mở đánh giá sau kết thúc (phút)<input type="number" min={0} max={43200} step={1} required value={settings.ratingDelayMinutes ?? 360} onChange={(e) => setSettings({ ...settings, ratingDelayMinutes: Number(e.target.value) })} /></label></div><p className="op-muted mt-3">360 phút = 6 giờ. Đánh giá mở trong 7 ngày. Matching đã tạo giữ nguyên các mốc thời gian.</p><label className="op-switch-row"><span><strong>Cho phép nạp tiền</strong><small>Backend cần khóa payOS và cấu hình hợp lệ.</small></span><input type="checkbox" checked={settings.topUpEnabled} onChange={(e) => setSettings({ ...settings, topUpEnabled: e.target.checked })} /></label><div className="op-form-footer"><button className="op-button" disabled={busy}>{busy ? "Đang lưu…" : "Lưu cấu hình"}</button></div></section><div className="space-y-4"><aside className="op-card op-setting-note"><AppIcon name="info" className="op-kpi-icon" /><h2>Phí của nền tảng</h2><p>Đây là phí mở kết nối, tách biệt với tiền công của công việc.</p><p>Liên hệ và chat chỉ mở sau khi cả hai bên đã trả phí từ ví.</p></aside><section className="op-card"><header><div><h2>Xác minh danh tính</h2><p>Mặc định yêu cầu quét khuôn mặt bằng camera.</p></div></header><label className="op-switch-row"><span><strong>Cho phép tải ảnh khuôn mặt</strong><small>Bật: người dùng có thể chọn ảnh thay bước quét. Vẫn cần selfie trực tiếp và ADMIN xét duyệt. Tắt: chỉ dùng camera cho bước quét mới.</small></span><input type="checkbox" aria-label="Cho phép tải ảnh khuôn mặt" checked={settings.facePhotoUploadEnabled === true} disabled={busy} onChange={e => setSettings({ ...settings, facePhotoUploadEnabled: e.target.checked })} /></label><div className="op-form-footer"><button type="button" className="op-button" disabled={busy} onClick={() => void saveIdentitySettings()}>{busy ? "Đang lưu…" : "Lưu phương thức xác minh"}</button></div></section></div></form> : <section className="op-card op-table-card"><FilterBar allLabel={panel === "audit" ? "Tất cả sự kiện" : undefined} placeholder={panel === "audit" ? "Tìm tên, email, ID hoặc nội dung…" : undefined} search={search} state={filter} options={options} onApply={apply} total={total} /><div className="op-table-scroll" aria-busy={loading}><table className={`op-table ${panel === "matches" ? "op-connection-table" : ""}`}><thead><tr><RowNumberHeader/>{section.columns.map((key) => <th key={key} scope="col" className={["balance","amount","balanceAfter"].includes(key) ? "op-money-heading" : ""}>{labels[key]}</th>)}<th scope="col">Thao tác</th></tr></thead><tbody>{!loading && filtered.map((row, i) => <tr key={String(row.id || row.orderCode || i)}><RowNumberCell index={i} page={page} size={size}/>{section.columns.map((key) => <td key={key}>{["status", "role", "kind", "active", "hidden", "consumerPaymentStatus", "providerPaymentStatus", "paymentStatus"].includes(key) ? <StatusBadge value={key === "status" && panel === "matches" && row.status === "ACTIVE" ? (row.paymentStatus === "PAID" ? "CONNECTED" : "WAITING_PAYMENT") : key === "hidden" ? !row[key] : row[key]} label={key === "status" && panel === "matches" && row.status === "ACTIVE" ? (row.paymentStatus === "PAID" ? "Đã kết nối" : "Chờ thanh toán") : display(key, row[key])} /> : <span className={`op-cell ${["title","fullName","ownerName","consumerName","providerName"].includes(key) ? "op-cell-primary" : ""} ${["amount","balance","balanceAfter"].includes(key) ? "op-money" : ""} ${key.endsWith("Id") ? "op-mono" : ""}`} title={String(row[key] ?? "")}>{display(key, row[key])}</span>}</td>)}<td><div className="op-row-actions"><button className="op-row-button" onClick={() => setDetail(row)}>Chi tiết</button>{actions(row)}</div></td></tr>)}</tbody></table>{loading ? <div className="op-empty" role="status">Đang tải dữ liệu…</div> : !filtered.length && <div className="op-empty"><AppIcon name={search || filter ? "search" : "list"} className="op-empty-icon" /><h3>{search || filter ? "Không tìm thấy kết quả phù hợp" : "Chưa có dữ liệu"}</h3><p>{search || filter ? "Thử thay đổi từ khóa hoặc xóa bộ lọc." : "Dữ liệu mới sẽ xuất hiện tại đây."}</p></div>}</div><Pagination page={page} last={last} total={total} loading={loading || busy} onPage={setPage} size={size} onSize={setSize} /></section>}
    {loading && panel === "settings" && <p role="status">Đang tải cấu hình…</p>}
    {ledgerDateId && <AdminLedgerDateForm entryId={ledgerDateId} onClose={()=>setLedgerDateId(null)} onSaved={()=>{setLedgerDateId(null);setMessage("Đã cập nhật ngày giao dịch, dữ liệu liên quan và thống kê.");void load();}}/>}
    {connectionDateId && <AdminConnectionDatesForm matchId={connectionDateId} onClose={()=>setConnectionDateId(null)} onSaved={()=>{setConnectionDateId(null);setMessage("Đã cập nhật ngày thanh toán, sổ ví và doanh thu.");void load();}}/>}
    {topupDateOrder && <AdminTopUpDateForm order={topupDateOrder} onClose={()=>setTopupDateOrder(null)} onSaved={()=>{setTopupDateOrder(null);setMessage("Đã cập nhật ngày giao dịch, sổ ví và thống kê.");void load();}}/>}
    {scheduleMatchId && <AdminMatchScheduleForm key={scheduleMatchId} matchId={scheduleMatchId} onClose={() => setScheduleMatchId(null)} onSaved={() => { setScheduleMatchId(null); setMessage("Đã cập nhật lịch bài đăng và toàn bộ matching liên quan."); void load(); }} />}
    {detail && <OperatorModal variant="drawer" title="Chi tiết bản ghi" onClose={() => setDetail(null)}><dl className="op-detail-list">{Object.entries(detail).map(([key, v]) => <div key={key}><dt>{panel === "audit" && key === "id" ? "ID bản ghi nhật ký" : labels[key] || key}</dt><dd className="whitespace-pre-line break-words">{display(key, v)}</dd></div>)}</dl><div className="op-modal-actions">{actions(detail)}</div></OperatorModal>}
    {creditUser && <OperatorModal title="ADMIN cộng tiền vào ví" onClose={()=>{if(!creditBusy)setCreditUser(null);}}><AdminWalletCreditForm userId={String(creditUser.id)} name={String(creditUser.fullName)} onDone={()=>void load()} onBusyChange={setCreditBusy}/></OperatorModal>}
    {action && <OperatorModal title={action.title} onClose={() => { if (!busy) setAction(null); }}><form onSubmit={confirm}><p className="op-muted">{action.summary}</p>{action.role && <label>Vai trò mới<select value={role} onChange={(e) => setRole(e.target.value)}><option value="USER">Người dùng</option><option value="STAFF">Nhân viên</option><option value="ADMIN">Quản trị viên</option></select></label>}<label>Lý do xử lý<textarea required maxLength={1000} rows={4} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Nhập nội dung để lưu vào lịch sử xử lý…" /></label>{error && <UserNotice message={error} error />}<div className="op-modal-actions"><button type="button" className="op-button secondary" disabled={busy} onClick={() => setAction(null)}>Hủy</button><button className={`op-button ${action.title.includes("Hoàn") || action.title.includes("Khóa") || action.title.includes("Ẩn") ? "danger" : ""}`} disabled={busy || !reason.trim()}>{busy ? "Đang xử lý…" : "Xác nhận"}</button></div></form></OperatorModal>}
    {job && !image && <OperatorModal variant="wide" title={job.title} onClose={() => setJob(null)}><p className="op-job-description">{job.description}</p><p className="op-muted">{job.location} · {job.scheduledDate} · {formatVnd(job.budgetAmount)}</p><div className="op-job-images">{job.media.map((m) => <button key={m.id} onClick={() => setImage({ url: m.url, name: m.originalName })}><img src={m.url} alt={m.originalName} /></button>)}</div></OperatorModal>}
    {image && <ImageViewer image={image} onClose={() => setImage(null)} />}
  </div>;
}
