import { useEffect, useRef, useState, type FormEvent } from "react";
import api from "../../../config/axios";
import type { ApiResponse } from "../../../types/api";
import UserNotice from "../../../components/feedback/UserNotice";
import { getApiErrorMessage } from "../../auth/utils/apiError";
import { formatVnd } from "../../jobs/utils/jobFormat";
import OperatorModal from "./OperatorModal";

type Info = { kind: string; amount: number; transactionAt: string; expectedOccurredAt: string; originalOccurredAt: string | null; timeZone: string };
const kinds: Record<string, string> = { TOPUP: "Nạp tiền", CONNECTION_FEE: "Phí kết nối", REFUND: "Hoàn phí", ADMIN_CREDIT: "Quản trị viên cộng tiền" };

export default function AdminLedgerDateForm({ entryId, onClose, onSaved }: { entryId: string; onClose: () => void; onSaved: () => void }) {
  const [data, setData] = useState<Info | null>(null);
  const [time, setTime] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [revision, setRevision] = useState(0);
  const lock = useRef(false);

  useEffect(() => {
    const controller = new AbortController();
    void api.get<ApiResponse<Info>>(`/admin/ledger/${entryId}/date`, { signal: controller.signal }).then(response => {
      if (!controller.signal.aborted) {
        setData(response.data.result); setTime(response.data.result.transactionAt); setError("");
      }
    }).catch(error => { if (!controller.signal.aborted) setError(getApiErrorMessage(error, "Không tải được ngày giao dịch.")); });
    return () => controller.abort();
  }, [entryId, revision]);

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!data || lock.current || !time || !reason.trim()) return;
    lock.current = true; setBusy(true); setError("");
    try {
      await api.patch(`/admin/ledger/${entryId}/date`, { transactionAt: time, expectedOccurredAt: data.expectedOccurredAt, reason: reason.trim() });
      onSaved();
    } catch (error) {
      setError(getApiErrorMessage(error, "Không lưu được ngày giao dịch. Tải lại ngày mới nhất để tránh ghi đè thay đổi khác."));
    } finally { lock.current = false; setBusy(false); }
  }

  return <OperatorModal title="Chỉnh ngày giờ giao dịch ví" onClose={() => { if (!lock.current) onClose(); }}>
    {error && <UserNotice error message={error}/>}
    <p>Ngày mới áp dụng cho sổ ví, giao dịch liên quan và biểu đồ. Chỉ đổi ngày ghi nhận, không chạy lại giao dịch hay thay đổi số dư.</p>
    {data && <form onSubmit={save}><fieldset disabled={busy}>
      <p><strong>{kinds[data.kind] || data.kind}</strong> · {formatVnd(data.amount)}</p>
      <p className="op-muted">Múi giờ: {data.timeZone}. Có thể chọn ngày quá khứ hoặc tương lai. Ngày gốc và lý do được lưu để đối soát.</p>
      {data.originalOccurredAt && <p className="op-muted">Ngày gốc: {new Date(data.originalOccurredAt).toLocaleString("vi-VN", { timeZone: data.timeZone })}</p>}
      <label>Ngày giờ giao dịch<input aria-label="Ngày giờ giao dịch" type="datetime-local" step="1" required value={time} onChange={event => setTime(event.target.value)}/></label>
      <label>Lý do<textarea required maxLength={500} value={reason} onChange={event => setReason(event.target.value)}/></label>
      <div className="op-modal-actions"><button className="op-button" disabled={!reason.trim()}>{busy ? "Đang lưu…" : "Lưu ngày và cập nhật thống kê"}</button></div>
    </fieldset></form>}
    <button type="button" className="op-button secondary" disabled={busy} onClick={() => { setData(null); setRevision(value => value + 1); }}>Tải lại ngày mới nhất</button>
  </OperatorModal>;
}
