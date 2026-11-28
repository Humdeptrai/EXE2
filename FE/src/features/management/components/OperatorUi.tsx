import { OPERATOR_PAGE_SIZES } from "../../../utils/operatorPagination";
import { useEffect, useState, type ReactNode } from "react";
import { useSearchParams } from "react-router-dom";
import { AppIcon } from "../../../components/ui/AppIcon";
export const operatorLabels: Record<string, string> = {
  LEDGER_DATE_CHANGE: "Chỉnh ngày giao dịch ví", CONNECTION_DATE_CHANGE: "Chỉnh ngày thanh toán phí kết nối",
  TOPUP_DATE_CHANGE: "Chỉnh ngày giao dịch nạp tiền", IDENTITY_ADMIN_EXEMPTION: "ADMIN duyệt miễn xác thực",
  REPORT_RESOLVE: "Kết quả xử lý báo cáo",
  REGISTRATION_EMAIL_SETTINGS: "Cấu hình xác thực email đăng ký",
  MATCH_SCHEDULE_CHANGE: "Điều chỉnh lịch công việc",
  MATCHING_REQUIREMENTS_SETTINGS: "Cấu hình điều kiện matching",
  IDENTITY_PHOTO_UPLOAD_SETTINGS: "Cấu hình tải ảnh khuôn mặt",
  WAITING_PAYMENT: "Chờ thanh toán", CONNECTED: "Đã kết nối", ACTIVE_USER: "Tài khoản hoạt động", LOCKED_USER: "Tài khoản bị khóa", HIDDEN: "Bài đang ẩn", VISIBLE: "Bài không bị ẩn", CREATED: "Đã tạo", JOB_VISIBILITY: "Ẩn / hiện bài", USER_ACCESS: "Quyền tài khoản", FEE_SETTINGS: "Cấu hình phí", RATING_SETTINGS: "Cấu hình đánh giá", CONNECTION_REFUND: "Hoàn phí", IDENTITY_APPROVE: "Duyệt danh tính", IDENTITY_REJECT: "Từ chối danh tính", IDENTITY_CLAIM: "Nhận xét duyệt", IDENTITY_RELEASE: "Hủy nhận xét duyệt", IDENTITY_VIEW: "Xem hồ sơ danh tính", IDENTITY_IMAGE_VIEW: "Xem ảnh xác minh", REPORT_CLAIM: "Nhận báo cáo", REPORT_RELEASE: "Hủy nhận báo cáo", REPORT_RESOLVED: "Giải quyết báo cáo", REPORT_REJECTED: "Từ chối báo cáo", IDENTITY_DOCUMENT_CORRECTION: "Sửa số CCCD", OPEN: "Mới gửi", IN_REVIEW: "Đang xử lý", REQUESTED: "Chờ tiếp nhận", PROCESSING: "Đang xử lý",
  REVIEW_REQUIRED: "Cần kiểm tra", NOT_SUBMITTED: "Chưa gửi", VERIFIED: "Đã xác minh", ERROR: "Lỗi dịch vụ",
  RESOLVED: "Đã giải quyết", REJECTED: "Từ chối", PENDING: "Chờ thanh toán", PAID: "Đã thanh toán", CREDITED: "Đã cộng ví", REFUNDED: "Đã hoàn phí",
  DRAFT: "Bản nháp", PUBLISHED: "Đang hiển thị", COMPLETED: "Hoàn thành", CANCELLED: "Đã hủy", EXPIRED: "Hết hạn", DISCONNECTED: "Đã ngắt", ACTIVE: "Đang hoạt động",
  IDENTITY_OWNERSHIP_TRANSFER: "Chuyển quyền định danh", IDENTITY_MANUAL_APPROVAL: "Duyệt danh tính thủ công", IDENTITY_REGISTRY_BACKFILL: "Lập chỉ mục danh tính",
  ADMIN_CREDIT: "ADMIN cộng bổ sung", ADMIN_WALLET_CREDIT: "ADMIN cộng tiền ví",
  USER: "Người dùng", STAFF: "Nhân viên", ADMIN: "Quản trị viên", TOPUP: "Nạp tiền", REFUND: "Hoàn phí", CONNECTION_FEE: "Phí kết nối",
};
export function StatusBadge({ value, label }: { value: string | number | boolean | null | undefined; label?: string }) {
  const state = String(value ?? "");
  const tone = ["APPROVED", "VERIFIED", "RESOLVED", "CONNECTED", "PAID", "CREDITED", "COMPLETED", "true"].includes(state) ? "success"
    : ["REJECTED", "ERROR", "CANCELLED", "EXPIRED", "DISCONNECTED", "false"].includes(state) ? "danger"
    : ["PROCESSING", "IN_REVIEW", "ACTIVE"].includes(state) ? "info"
    : ["OPEN", "REQUESTED", "WAITING_PAYMENT", "PENDING", "REVIEW_REQUIRED", "NOT_SUBMITTED"].includes(state) ? "warning" : "neutral";
  return <span className={`op-status ${tone}`}><i aria-hidden="true" />{label || operatorLabels[state] || state || "Chưa có dữ liệu"}</span>;
}
export function PageHeading({ title, description, actions }: { title: string; description: string; actions?: ReactNode }) {
  return <div className="op-page-heading"><div><p className="op-eyebrow">Vận hành HandsFree</p><h1>{title}</h1><p>{description}</p></div><div className="op-heading-actions">{actions}</div></div>;
}
export function FilterBar({ search, state, options, onApply, total, placeholder = "Tìm tên, mã hoặc nội dung…", allLabel = "Tất cả trạng thái" }: { search: string; state: string; options: Record<string,string>; onApply: (search: string, state: string) => void; total?: number; placeholder?: string; allLabel?: string }) {
  const [draft, setDraft] = useState(search);
  useEffect(() => setDraft(search), [search]);
  return <form className="op-table-toolbar" onSubmit={e => { e.preventDefault(); onApply(draft.trim(), state); }}>
    <label className="op-search"><span className="sr-only">Tìm kiếm</span><AppIcon name="search" className="op-icon" /><input maxLength={100} placeholder={placeholder} value={draft} onChange={e => setDraft(e.target.value)} /></label>
    <label className="op-filter-label"><span className="sr-only">Lọc trạng thái</span><select value={state} onChange={e => onApply(draft.trim(), e.target.value)}><option value="">{allLabel}</option>{Object.entries(options).map(([key,label]) => <option key={key} value={key}>{label}</option>)}</select></label>
    <button type="submit" className="op-button secondary">Tìm kiếm</button>{(search || state) && <button type="button" className="op-button quiet" onClick={() => { setDraft(""); onApply("", ""); }}>Xóa bộ lọc</button>}
    {total !== undefined && <span className="op-result-count"><strong>{total.toLocaleString("vi-VN")}</strong> kết quả</span>}
  </form>;
}

export function Pagination({ page, last, total, loading, onPage, size = 10, onSize }: { page: number; last: boolean; total?: number; loading?: boolean; onPage: (page: number) => void; size?: number; onSize?: (size: number) => void }) {
  return <footer className="op-pagination"><span>Trang <strong>{page + 1}</strong>{total !== undefined && ` / ${Math.max(1, Math.ceil(total / size))} · Hiển thị ${total ? Math.min(page * size + 1, total) : 0}–${Math.min((page + 1) * size, total)} trên ${total.toLocaleString("vi-VN")} kết quả`}</span><div>{onSize && <label className="op-filter-label">Mục / trang <select aria-label="Số mục mỗi trang" value={size} disabled={loading} onChange={e => onSize(Number(e.target.value))}>{OPERATOR_PAGE_SIZES.map(n => <option key={n} value={n}>{n}</option>)}</select></label>}<button type="button" className="op-button secondary" disabled={!page || loading} onClick={() => onPage(page - 1)}>← Trước</button><button type="button" className="op-button secondary" disabled={last || loading} onClick={() => onPage(page + 1)}>Tiếp →</button></div></footer>;
}
export function useOperatorFilters(prefix = "") {
  const [params, setParams] = useSearchParams();
  const search = params.get(prefix + "search") || "";
  const state = params.get(prefix + "state") || "";
  const rawSize = Number(params.get(prefix + "size") || 10);
  const size = OPERATOR_PAGE_SIZES.some(n => n === rawSize) ? rawSize : 10;
  const n = Number(params.get(prefix + "page") || 0);
  const page = Number.isSafeInteger(n) && n >= 0 ? n : 0;
  function apply(search: string, state: string) { setParams(previous => { const next = new URLSearchParams(previous); for (const [key,value] of [["search",search],["state",state]]) { if(value) next.set(prefix+key,value); else next.delete(prefix+key); } next.delete(prefix+"page"); return next; }); }
  function setPage(page: number) { setParams(previous => { const next = new URLSearchParams(previous); if(page) next.set(prefix+"page",String(page)); else next.delete(prefix+"page"); return next; }); }
  function setSize(value: number) {
    if (!OPERATOR_PAGE_SIZES.some(n => n === value)) return;
    setParams(previous => { const next = new URLSearchParams(previous); next.set(prefix+"size",String(value)); next.delete(prefix+"page"); return next; });
  }
  return { search, state, page, size, apply, setPage, setSize };
}
