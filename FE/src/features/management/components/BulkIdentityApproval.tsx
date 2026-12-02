import IdentityApprovalWarnings from "./IdentityApprovalWarnings";
import type { ApprovalCheck } from "../../../services/identityApprovalService";
import { RowNumberHeader, RowNumberCell } from "./TableRowNumber";
import { useEffect, useRef, useState } from "react";
import api from "../../../config/axios";
import type { ApiResponse } from "../../../types/api";
import type { PageResponse } from "../../../types/job";
import UserNotice from "../../../components/feedback/UserNotice";
import { getApiErrorMessage } from "../../auth/utils/apiError";
import OperatorModal from "./OperatorModal";

type Account = { cutoff: string; id: string; fullName: string; email: string | null };
type Selection = { all: boolean; ids: string[]; excluded: string[]; cutoff?: string };
type Confirmation = Selection & { search: string; count: number };
const emptySelection = (): Selection => ({ all: false, ids: [], excluded: [] });

export default function BulkIdentityApproval({ onApproved }: { onApproved?: () => void }) {
  const [rows, setRows] = useState<Account[]>([]), [total, setTotal] = useState(0), [page, setPage] = useState(0);
  const [search, setSearch] = useState(""), [draft, setDraft] = useState(""), [revision, setRevision] = useState(0);
  const [selection, setSelection] = useState<Selection>(emptySelection);
  const [loading, setLoading] = useState(true), [busy, setBusy] = useState(false);
  const [error, setError] = useState(""), [message, setMessage] = useState(""), [reason, setReason] = useState("");
  const [confirm, setConfirm] = useState<Confirmation | null>(null);
  const [warnings, setWarnings] = useState<ApprovalCheck[]>([]), [acknowledged, setAcknowledged] = useState(false), [completed, setCompleted] = useState(0);
  const lock = useRef(false);
  const cutoff = selection.all ? selection.cutoff : undefined;
  const selectedCount = selection.all ? Math.max(0, total - selection.excluded.length) : selection.ids.length;
  const checked = (id: string) => selection.all ? !selection.excluded.includes(id) : selection.ids.includes(id);

  useEffect(() => {
    const controller = new AbortController();
    void api.get<ApiResponse<PageResponse<Account>>>("/admin/identities/unapproved", {
      params: { page, size: 10, search, cutoff }, signal: controller.signal,
    }).then(response => {
      if (!controller.signal.aborted) { setRows(response.data.result.content); setTotal(response.data.result.totalElements); }
    }).catch(error => { if (!controller.signal.aborted) setError(getApiErrorMessage(error, "Không tải được tài khoản chưa duyệt.")); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [page, search, cutoff, revision]);

  function toggle(ids: string[], value: boolean) {
    if (busy || loading) return;
    const current = new Set(selection.all ? selection.excluded : selection.ids);
    for (const id of ids) {
      if (selection.all ? !value : value) current.add(id); else current.delete(id);
    }
    if (current.size > (selection.all ? 10000 : 100)) {
      setError(selection.all ? "Có thể loại trừ tối đa 10.000 tài khoản trong một lượt." : "Đã chọn 100 tài khoản. Dùng Chọn tất cả để chọn toàn bộ kết quả rồi bỏ chọn tài khoản cần loại trừ.");
      return;
    }
    setError(""); setSelection(selection.all ? { ...selection, excluded: [...current] } : { ...selection, ids: [...current] });
  }

  async function approve() {
    if (lock.current || !reason.trim() || !confirm || warnings.length > 0 && !acknowledged) return;
    lock.current = true; setBusy(true); setError(""); setMessage("");
    let done = completed;
    try {
      let remaining: number;
      do {
        const response = await api.post<ApiResponse<{ approved: number; remaining: number; warnings?: ApprovalCheck[] }>>("/admin/identities/approve-selection", {
          all: confirm.all, cutoff: confirm.cutoff, userIds: confirm.all ? [] : confirm.ids,
          warningTokens: acknowledged ? Object.fromEntries(warnings.map(w => [w.userId, w.token])) : {},
          excludedUserIds: confirm.all ? confirm.excluded : [], search: confirm.search, reason: reason.trim(),
        });
        if (response.data.result.warnings?.length) {
          setWarnings(response.data.result.warnings); setAcknowledged(false); setCompleted(done);
          return;
        }
        done += response.data.result.approved; remaining = response.data.result.remaining;
        if (confirm.all && remaining > 0 && response.data.result.approved === 0) throw new Error("Không có tài khoản mới được xử lý.");
      } while (confirm.all && remaining > 0);
      setMessage(`Đã xác thực ${done} tài khoản theo phê duyệt ADMIN. Đã gửi thông báo tới người dùng.`);
      setConfirm(null); setReason(""); setWarnings([]); setAcknowledged(false); setCompleted(0); setSelection(emptySelection()); setPage(0);
    } catch (error) {
      setCompleted(done);
      setError(`Đã duyệt ${done} tài khoản. ` + getApiErrorMessage(error, "Phần còn lại chưa hoàn tất; tải lại danh sách để thử lại."));
    } finally {
      lock.current = false; setBusy(false); setLoading(true); setRevision(value => value + 1);
      if (done > completed) onApproved?.();
    }
  }

  const pageSelected = rows.filter(row => checked(row.id)).length;
  return <section className="op-card my-5"><header><div><h2>Tài khoản chưa được duyệt</h2><p>Bao gồm tài khoản chưa gửi ảnh, chưa quét mặt/CCCD hoặc hồ sơ chưa đạt. Chỉ liệt kê tài khoản người dùng đang hoạt động.</p></div></header>
    <p className="op-muted">Tài khoản được ADMIN duyệt sẽ được tính là Đã xác thực. Nguồn phê duyệt được ghi rõ; dữ liệu quét và giấy tờ cũ vẫn được giữ nguyên.</p>
    {error && <UserNotice error message={error}/ >}{message && <UserNotice tone="success" message={message}/>}
    <form className="op-table-toolbar" onSubmit={event => { event.preventDefault(); setError(""); setSearch(draft.trim()); setPage(0); setSelection(emptySelection()); setLoading(true); setRevision(value => value + 1); }}>
      <input aria-label="Tìm tài khoản chưa duyệt" maxLength={100} placeholder="Tìm tên hoặc email…" value={draft} onChange={event => setDraft(event.target.value)} disabled={busy}/>
      <button className="op-button secondary" disabled={busy}>Tìm kiếm / Làm mới</button><span>{total} tài khoản chưa duyệt</span>
    </form>
    <p role="status" className="op-muted">{selection.all ? `Đã chọn toàn bộ kết quả tìm kiếm, trừ ${selection.excluded.length} tài khoản. Lựa chọn được giữ khi chuyển trang.` : `Đã chọn ${selectedCount} tài khoản.`}</p>
    <div className="op-table-scroll"><table className="op-table"><thead><tr><RowNumberHeader/><th><input type="checkbox" aria-label="Chọn toàn bộ trang" disabled={busy || loading || !rows.length}
      checked={rows.length > 0 && pageSelected === rows.length} ref={input => { if (input) input.indeterminate = pageSelected > 0 && pageSelected < rows.length; }}
      onChange={event => toggle(rows.map(row => row.id), event.target.checked)}/></th><th>Tài khoản</th><th>Email</th></tr></thead>
      <tbody>{rows.map((row, index) => <tr key={row.id}><RowNumberCell index={index} page={page} size={10}/><td><input type="checkbox" aria-label={`Chọn ${row.fullName}`} checked={checked(row.id)} disabled={busy || loading} onChange={event => toggle([row.id], event.target.checked)}/></td><td>{row.fullName}</td><td>{row.email || "Chưa có email"}</td></tr>)}</tbody>
    </table></div>{loading && <p role="status">Đang tải…</p>}
    <div className="op-modal-actions">
      <button className="op-button secondary" disabled={busy || loading || page === 0} onClick={() => { setLoading(true); setPage(value => value - 1); }}>Trang trước</button><span>Trang {page + 1}</span>
      <button className="op-button secondary" disabled={busy || loading || (page + 1) * 10 >= total} onClick={() => { setLoading(true); setPage(value => value + 1); }}>Trang sau</button>
      {!selection.all && <button className="op-button secondary" disabled={busy || loading || !total || !rows[0]?.cutoff} onClick={() => { setLoading(true); setSelection({ all: true, ids: [], excluded: [], cutoff: rows[0].cutoff }); }}>Chọn tất cả</button>}
      {(selection.all || selectedCount > 0) && <button className="op-button secondary" disabled={busy || loading} onClick={() => { if (selection.all) setLoading(true); setSelection(emptySelection()); }}>Bỏ chọn tất cả</button>}
      {selectedCount > 0 && <button className="op-button" disabled={busy || loading} onClick={() => { setConfirm({ ...selection, ids: [...selection.ids], excluded: [...selection.excluded], search, count: selectedCount }); setReason(""); setWarnings([]); setAcknowledged(false); setCompleted(0); }}>Duyệt {selectedCount} đã chọn</button>}
    </div>
    {confirm && <OperatorModal title="Xác nhận duyệt xác thực" onClose={() => { if (!lock.current) setConfirm(null); }}>
      <p>{confirm.all ? `Duyệt ${confirm.count} tài khoản trong kết quả tìm kiếm, gồm các trang chưa mở; loại trừ ${confirm.excluded.length} tài khoản đã bỏ chọn.` : `Duyệt ${confirm.count} tài khoản đã chọn.`} Các tài khoản được tính là Đã xác thực theo quyết định ADMIN. Thao tác và lý do được lưu vào nhật ký.</p>
      {completed > 0 && <p role="status">Đã duyệt {completed} tài khoản. Những tài khoản có cảnh báo bên dưới chưa được duyệt.</p>}
      {warnings.length > 0 && <IdentityApprovalWarnings checks={warnings} acknowledged={acknowledged} onAcknowledge={setAcknowledged} busy={busy}/>}
      <label>Lý do<textarea required maxLength={500} disabled={busy} value={reason} onChange={event => setReason(event.target.value)}/></label>
      {error && <UserNotice error message={error}/>}
      <button className="op-button" disabled={busy || !reason.trim() || warnings.length > 0 && !acknowledged} onClick={() => void approve()}>{busy ? "Đang duyệt…" : "Xác nhận duyệt"}</button>
    </OperatorModal>}
  </section>;
}
