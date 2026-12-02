import { AppIcon } from "../../../components/ui/AppIcon";
import { StatusBadge } from "./OperatorUi";
import { hasApprovalWarning, type ApprovalCheck } from "../../../services/identityApprovalService";
import type { useIdentityApprovalCheck } from "./useIdentityApprovalCheck";

const kindLabels: Record<string, string> = { DOCUMENT: "Trùng số CCCD", FACE: "Nghi trùng khuôn mặt", IMAGE: "Trùng ảnh CCCD" };
export default function IdentityApprovalWarnings({ checks, acknowledged, onAcknowledge, busy = false }: {
  checks: ApprovalCheck[]; acknowledged: boolean; onAcknowledge: (value: boolean) => void; busy?: boolean;
}) {
  const warnings = checks.filter(hasApprovalWarning);
  if (!warnings.length) return <p role="status">Chưa phát hiện trùng danh tính trong dữ liệu có thể đối chiếu.</p>;
  return <section className="op-card" style={{ padding: 16, marginBlock: 16, overflowWrap: "anywhere" }}>
    <h3 style={{ display: "flex", gap: 8, alignItems: "center" }}><AppIcon name="info" className="op-icon"/><StatusBadge value="REVIEW_REQUIRED" label="Cảnh báo trước khi duyệt"/></h3>
    <div role="alert">{warnings.map(check => <article key={check.userId} style={{ marginBlock: 16 }}>
      <p><strong>{check.accountName || "Người dùng"}</strong> · {check.email || "Chưa có email"}</p>
      <p>{check.message}</p>
      {check.conflicts.length > 0 && <ul>{check.conflicts.map(conflict => <li key={`${conflict.userId}-${conflict.kind}`}>
        <strong>{kindLabels[conflict.kind] || conflict.kind}:</strong> {conflict.accountName || "Tài khoản cũ"} · {conflict.email || "Chưa có email"}
        <p className="op-muted">ID tài khoản liên quan: {conflict.userId}{conflict.similarity != null ? ` · Điểm tương đồng: ${conflict.similarity.toFixed(3)}` : ""}</p>
      </li>)}</ul>}
    </article>)}</div>
    <p>ADMIN vẫn có thể duyệt sau khi đối chiếu. Tài khoản và quyền xác thực của người dùng cũ được giữ nguyên.</p>
    <label style={{ display: "flex", alignItems: "flex-start", gap: 8 }}><input type="checkbox" checked={acknowledged} disabled={busy} onChange={e => onAcknowledge(e.target.checked)}/>Tôi đã xem cảnh báo, kiểm tra các tài khoản liên quan và vẫn muốn duyệt.</label>
  </section>;
}
export function SingleApprovalCheck({ state, busy }: { state: ReturnType<typeof useIdentityApprovalCheck>; busy: boolean }) {
  if (state.loading || !state.check && !state.error) return <p role="status">Đang kiểm tra trùng CCCD và khuôn mặt…</p>;
  if (state.error) return <div role="alert"><p>{state.error}</p><button className="op-button secondary" disabled={busy} onClick={state.reload}>Kiểm tra lại danh tính</button></div>;
  return <IdentityApprovalWarnings checks={state.check ? [state.check] : []} acknowledged={state.acknowledged} onAcknowledge={state.setAcknowledged} busy={busy}/>;
}
