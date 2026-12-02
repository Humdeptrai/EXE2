import { SingleApprovalCheck } from "../components/IdentityApprovalWarnings";
import { useIdentityApprovalCheck } from "../components/useIdentityApprovalCheck";
import { RowNumberHeader, RowNumberCell } from "../components/TableRowNumber";
import BulkIdentityApproval from "../components/BulkIdentityApproval";
import UserNotice from "../../../components/feedback/UserNotice";
import { getOperatorPage } from "../../../services/operatorPageService";
import { useCallback, useEffect, useState } from "react";
import IdentityImageViewer from "../../../components/feedback/IdentityImageViewer";
import IdentityAppeals from "../../identity/components/IdentityAppeals";
import api from "../../../config/axios";
import { useAuth } from "../../../context/AuthContext";
import type { ApiResponse } from "../../../types/api";
import { getApiErrorMessage } from "../../auth/utils/apiError";
import OperatorModal from "../components/OperatorModal";
import { PageHeading, FilterBar, Pagination, StatusBadge, useOperatorFilters } from "../components/OperatorUi";

type State = { userId: string; accountName?: string; status: string; reason: string | null; submittedAt: string | null; verifiedAt: string | null; adminApproved?: boolean; hasDossier?: boolean };
type Dossier = { verification: State; fullName: string | null; documentData: string | null; similarity: number | null; live: boolean | null; documentNumber: string | null; pending: boolean; version: number; selfiePresent: boolean; activeVerified: boolean; demoFields?: string[] };
const labels: Record<string, string> = { NOT_SUBMITTED: "Chưa gửi", PROCESSING: "Đang xử lý", REVIEW_REQUIRED: "Cần kiểm tra bổ sung", VERIFIED: "Đã xác thực", REJECTED: "Chưa đạt", ERROR: "Lỗi dịch vụ" };
function PrivateImage({ user, kind, sample = false }: { user: string; kind: string; sample?: boolean }) {
  const [url, setUrl] = useState(""); const [error, setError] = useState("");
  useEffect(() => {
    const controller = new AbortController(); let objectUrl = "";
    void api.get(`/admin/identities/${user}/images/${kind}`, { responseType: "blob", signal: controller.signal })
      .then(r => { if (!controller.signal.aborted) { objectUrl = URL.createObjectURL(r.data); setUrl(objectUrl); } })
      .catch(e => { if (!controller.signal.aborted) setError(getApiErrorMessage(e, "Không tải được ảnh riêng tư.")); });
    return () => { controller.abort(); if (objectUrl) URL.revokeObjectURL(objectUrl); };
  }, [user, kind]);
  return <figure style={{ margin: 0 }}><figcaption>{kind === "front" ? "Mặt trước CCCD" : kind === "back" ? "Mặt sau CCCD" : kind === "selfie" ? "Selfie chụp trực tiếp" : "Khuôn mặt đã quét"}{sample ? " · Ảnh minh hoạ DEMO" : ""}</figcaption>{url ? <IdentityImageViewer src={url} alt={kind} style={{ width: "100%", maxHeight: 360, objectFit: "contain", borderRadius: 12 }} /> : <p>{error || "Đang tải ảnh…"}</p>}</figure>;
}
export default function IdentityReviewPage() {
  const { user } = useAuth(); const admin = user?.role === "ADMIN";
  const [approvedDetail,setApprovedDetail] = useState<State|null>(null);
  const [documentNumber, setDocumentNumber] = useState(""); const [correctionReason, setCorrectionReason] = useState("");
  const [reviewName, setReviewName] = useState(""); const [reviewReason, setReviewReason] = useState(""); const [reviewing, setReviewing] = useState(false);
  const [rows, setRows] = useState<State[]>([]); const { page, size, setSize, setPage, search, state, apply } = useOperatorFilters(); const [total,setTotal] = useState(0); const [last, setLast] = useState(true);
  const [backfillMessage, setBackfillMessage] = useState<{ tone: "success" | "info"; text: string } | null>(null);
  const [error, setError] = useState(""); const [loading, setLoading] = useState(false); const [detail, setDetail] = useState<Dossier | null>(null);
  const approvalCheck = useIdentityApprovalCheck(admin && detail?.pending ? detail.verification.userId : undefined, detail?.version);
  const load = useCallback(async (signal?: AbortSignal) => {
    setLoading(true); setError("");
    try { const result = await getOperatorPage<State>("/staff/identity-accounts", { page, size, search, state }, signal); if (signal?.aborted) return; setRows(result.content); setLast(result.last); setTotal(result.totalElements); }
    catch (e) { if (!signal?.aborted) { setRows([]); setTotal(0); setError(getApiErrorMessage(e, "Chưa tải được danh sách xác thực đầy đủ. Vui lòng thử lại sau khi hệ thống cập nhật.")); } } finally { if (!signal?.aborted) setLoading(false); }
  }, [page, size, search, state]);
  useEffect(() => { const c = new AbortController(); const timer = setTimeout(() => void load(c.signal), 0); return () => { clearTimeout(timer); c.abort(); }; }, [load]);
  async function view(id: string) {
    setError("");
    try { const r = await api.get<ApiResponse<Dossier>>(`/admin/identities/${id}`); setDetail(r.data.result); setDocumentNumber(r.data.result.documentNumber || ""); setCorrectionReason(""); setReviewName(""); setReviewReason(""); }
    catch (e) { setError(getApiErrorMessage(e, "Không xem được hồ sơ.")); }
  }
  useEffect(() => {
    const inspect = new URLSearchParams(window.location.search).get("inspect");
    if (!admin || !inspect) return;
    const timer = window.setTimeout(() => void view(inspect), 0);
    return () => window.clearTimeout(timer);
  }, [admin]);
  async function review(approved: boolean) {
    if (!detail || reviewing || approved && !approvalCheck.canApprove) return;
    setReviewing(true); setError("");
    try {
      await api.post(`/admin/identities/${detail.verification.userId}/review`, {
        approved, warningToken: approved && approvalCheck.acknowledged ? approvalCheck.check?.token : undefined, transferIdentity: false, version: detail.version, submittedAt: detail.verification.submittedAt, fullName: reviewName.trim(), reason: reviewReason.trim(),
      });
      setDetail(null); await load();
    } catch (e) { setError(getApiErrorMessage(e, "Không xử lý được hồ sơ. Hãy tải lại nếu hồ sơ đã thay đổi.")); if (approved) approvalCheck.reload(); }
    finally { setReviewing(false); }
  }
  async function correctDocument() {
    if (!detail || reviewing) return;
    setReviewing(true); setError("");
    try {
      const r = await api.patch<ApiResponse<Dossier>>(`/admin/identities/${detail.verification.userId}/document-number`, { documentNumber, reason: correctionReason.trim(), pending: detail.pending, version: detail.version });
      setDetail(r.data.result); setCorrectionReason(""); await load();
    } catch (e) { setError(getApiErrorMessage(e, "Không sửa được số CCCD. Hãy tải lại hồ sơ.")); }
    finally { setReviewing(false); }
  }
  async function backfill() {
    if (reviewing) return;
    setReviewing(true); setError(""); setBackfillMessage(null);
    try {
      const response = await api.post<ApiResponse<{ processed: number; remaining: number; needsReview: string[] }>>("/admin/identity-registry/backfill");
      const { processed, remaining, needsReview } = response.data.result;
      const progress = `Đã lập chỉ mục ${processed} hồ sơ. ${remaining ? `Còn ${remaining} hồ sơ chưa có chỉ mục.` : "Không còn hồ sơ cần lập chỉ mục."}`;
      const followUp = needsReview.length ? ` Cần kiểm tra ảnh cũ của: ${needsReview.join(", ")}.` : remaining ? " Bấm lập chỉ mục để xử lý lượt tiếp theo." : "";
      setBackfillMessage({ tone: remaining || needsReview.length ? "info" : "success", text: progress + followUp });
    } catch (e) { setError(getApiErrorMessage(e, "Không lập được chỉ mục danh tính.")); }
    finally { setReviewing(false); }
  }
  return <div><PageHeading title="Hồ sơ xác thực" description={admin ? "Xác minh tự động và các hồ sơ cần ADMIN kiểm tra bổ sung." : "Theo dõi trạng thái xác minh. Thông tin CCCD riêng tư chỉ dành cho ADMIN."} actions={<button className="op-button secondary" disabled={loading} onClick={() => void load()}>Làm mới</button>} />
    {admin && <BulkIdentityApproval onApproved={() => void load()}/>}
    {admin && <><button className="op-button secondary" disabled={reviewing} onClick={() => void backfill()}>Lập chỉ mục danh tính cũ (tối đa 5 hồ sơ/lượt)</button>{backfillMessage && <UserNotice tone={backfillMessage.tone} message={backfillMessage.text} onClose={() => setBackfillMessage(null)} />}<IdentityAppeals /></>}
    {error && <p className="op-notice" role="alert">{error}</p>}
    <section className="op-card op-table-card"><div className="op-section-heading"><h2>Tất cả hồ sơ xác thực</h2><p>Hiển thị toàn bộ tài khoản. Tài khoản được ADMIN duyệt tính là Đã xác thực; tài khoản chưa được duyệt và chưa gửi hồ sơ hiện Chưa gửi. Ngày gửi hiển thị ngày tạo tài khoản nếu chưa có ngày gửi hồ sơ.</p></div><FilterBar search={search} state={state} options={labels} onApply={apply} total={total} /><div className="op-table-scroll"><table className="op-table"><thead><tr><RowNumberHeader/><th>Tài khoản</th><th>Trạng thái</th><th>Ngày gửi</th><th>Kết quả</th>{admin && <th>Hồ sơ riêng tư</th>}</tr></thead><tbody>{rows.map((r, index) => <tr key={r.userId}><RowNumberCell index={index} page={page} size={size}/><td className="op-cell-primary" title={r.userId}>{r.accountName || "Chưa có tên"}</td><td><StatusBadge value={r.status} label={labels[r.status]} /></td><td>{r.submittedAt ? new Date(r.submittedAt).toLocaleString("vi-VN") : "—"}</td><td>{r.reason}</td>{admin && <td><div className="op-row-actions">{r.adminApproved && <button className="op-row-button" onClick={() => setApprovedDetail(r)}>Xem thông tin duyệt</button>}{(r.hasDossier !== false || r.status === "VERIFIED") && <button className="op-row-button primary" onClick={() => void view(r.userId)}>Xem CCCD & khuôn mặt</button>}</div></td>}</tr>)}</tbody></table>{loading && <p role="status">Đang tải…</p>}{!loading && !rows.length && <p className="op-empty">Chưa có hồ sơ</p>}</div><Pagination page={page} last={last} total={total} loading={loading} onPage={setPage} size={size} onSize={setSize} /></section>
    {approvedDetail && <OperatorModal title="Tài khoản đã xác thực" onClose={() => setApprovedDetail(null)}><p><strong>{approvedDetail.accountName || "Người dùng"}</strong></p><StatusBadge value="VERIFIED" label="Đã xác thực"/><p>{approvedDetail.reason}</p><p>Nguồn xác thực: ADMIN phê duyệt. Kết quả quét và giấy tờ cũ được lưu riêng để đối soát.</p><p className="op-mono">ID tài khoản: {approvedDetail.userId}</p></OperatorModal>}
    {detail && <OperatorModal variant="wide" title="Hồ sơ danh tính riêng tư" onClose={() => { if (!reviewing) setDetail(null); }}>
      {!!detail.demoFields?.length && <UserNotice tone="info" message="Hồ sơ có dữ liệu DEMO: ảnh minh hoạ và thông tin mẫu bổ sung cho phần còn thiếu. Đây không phải bằng chứng quét mặt/CCCD thật. Dữ liệu thật đã có được giữ nguyên."/>}<div className="op-review-summary"><StatusBadge value={detail.verification.status} label={labels[detail.verification.status]} /><p><strong>Lý do / kết quả:</strong> {detail.verification.reason || "Chưa có thông tin"}</p></div><p>Họ tên {detail.demoFields?.includes("fullName") ? "minh hoạ theo tài khoản" : "được xác nhận"}: {detail.fullName || "Chưa xác thực"}</p><p>{detail.demoFields?.includes("documentNumber") ? "Mã hồ sơ DEMO (không phải số CCCD)" : "Số CCCD"}: {detail.documentNumber || "Chưa có"}</p><p>Điểm so khớp: {detail.similarity ?? "—"} · Kiểm tra động tác/PAD: {detail.live ? "Đạt kiểm tra của nguồn xử lý" : "Chưa đạt"}</p><section className="op-evidence-section"><h3>{detail.demoFields?.length ? "Ảnh hồ sơ và minh hoạ" : "Bằng chứng xác minh"}</h3><div className="op-identity-images">{(detail.selfiePresent || detail.demoFields?.length || detail.verification.status === "VERIFIED" || rows.some(row => row.userId === detail.verification.userId && row.status === "VERIFIED") ? ["front", "back", "face", "selfie"] : ["front", "back", "face"]).map(kind => <PrivateImage key={`${detail.verification.userId}-${detail.pending}-${detail.version}-${kind}`} user={detail.verification.userId} kind={kind} sample={detail.demoFields?.includes(kind)} />)}</div></section><details><summary>Nội dung OCR và thông tin kiểm tra</summary><pre style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere", fontSize: 12 }}>{detail.documentData || "Chưa có dữ liệu"}</pre></details><p className="op-muted">Hồ sơ VERIFIED có thể được xác minh tự động hoặc duyệt thủ công; xem lý do để biết nguồn xác minh. ADMIN có thể duyệt thủ công khi đủ ảnh. Hệ thống kiểm tra và cảnh báo trùng CCCD/khuôn mặt trước khi duyệt; cảnh báo cần được xác nhận riêng. Tài khoản đã xác minh khác được giữ nguyên. Kiểm tra này không xác nhận giấy tờ do cơ quan nhà nước cấp.</p>
      {admin && detail.pending && <SingleApprovalCheck state={approvalCheck} busy={reviewing}/>}
      {detail.activeVerified && detail.pending && <p className="op-notice">Đây là bản cập nhật. Hồ sơ đã xác minh vẫn có hiệu lực cho đến khi bản mới được duyệt.</p>}
      {!detail.selfiePresent && <p className="op-notice">Chưa có selfie thật trong hồ sơ. Ảnh DEMO (nếu có) chỉ dùng để minh hoạ.</p>}
      {admin && !detail.demoFields?.includes("documentNumber") && <section style={{ display: "grid", gap: 12, margin: "16px 0" }}>
        <label>Số CCCD (12 chữ số)<input className="op-input" inputMode="numeric" maxLength={12} value={documentNumber} onChange={e => setDocumentNumber(e.target.value.replace(/\D/g, ""))} disabled={reviewing} /></label>
        <label>Lý do sửa sau khi đối chiếu ảnh<textarea className="op-input" maxLength={300} value={correctionReason} onChange={e => setCorrectionReason(e.target.value)} disabled={reviewing} /></label>
        <button className="op-button secondary" disabled={reviewing || !/^\d{12}$/.test(documentNumber) || !correctionReason.trim()} onClick={() => void correctDocument()}>Lưu số CCCD và ghi lịch sử sửa</button>
        {error && <p className="op-notice" role="alert">{error}</p>}
      </section>}
      {admin && detail.pending && detail.verification.status === "REVIEW_REQUIRED" && <section style={{ display: "grid", gap: 12 }}>
        <label>Họ tên trên CCCD đã kiểm tra<input className="op-input" style={{ display: "block", width: "100%", marginTop: 6 }} value={reviewName} maxLength={100} disabled={reviewing} onChange={e => setReviewName(e.target.value)} /></label>
        <label>Lý do duyệt / từ chối<textarea className="op-input" style={{ display: "block", width: "100%", marginTop: 6 }} value={reviewReason} maxLength={500} disabled={reviewing} onChange={e => setReviewReason(e.target.value)} /></label>
        {error && <p className="op-notice" role="alert">{error}</p>}
        <button className="op-button" disabled={reviewing || !approvalCheck.canApprove || !detail.selfiePresent || reviewName.trim().length < 2 || !reviewReason.trim()} onClick={() => void review(true)}>Tôi đã kiểm tra hồ sơ — duyệt xác minh</button>
        <button className="op-button danger" disabled={reviewing || !reviewReason.trim()} onClick={() => void review(false)}>Từ chối và yêu cầu gửi lại</button>
      </section>}</OperatorModal>}
  </div>;
}
