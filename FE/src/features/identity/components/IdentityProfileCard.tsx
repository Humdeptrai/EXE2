import { Link } from "react-router-dom";
import type { Eligibility } from "../../../services/identityService";

export default function IdentityProfileCard({ state, error }: { state: Eligibility | null; error: string }) {
  if (state?.adminApproved) return <div className="min-w-0 rounded-2xl border border-emerald-200 bg-emerald-50 p-4 sm:col-span-2"><p className="font-bold text-emerald-800">✓ Đã xác thực · ADMIN phê duyệt</p><p className="mt-2 text-sm text-emerald-800">Tài khoản được tính là đã xác thực theo phê duyệt của ADMIN. Kết quả quét khuôn mặt và CCCD cũ được giữ nguyên. Phí kết nối và yêu cầu thông tin hồ sơ vẫn áp dụng.</p></div>;
  const verified = state?.identityVerified === true && state.selfieVerified && state.documentConfirmed;
  const pending = state?.identityStatus === "REVIEW_REQUIRED" || state?.identityStatus === "PROCESSING";
  const rejected = state?.identityStatus === "REJECTED";
  const failed = state?.identityStatus === "ERROR";
  const loading = !state && !error;
  return <div className="min-w-0 rounded-2xl border border-slate-200 p-4 sm:col-span-2">
    <p className="text-xs font-bold text-slate-400">Xác minh danh tính</p>
    <div className="mt-2 flex items-start gap-2">
      <span aria-hidden="true" className={`grid h-6 w-6 shrink-0 place-items-center rounded-full text-sm font-extrabold ${verified ? "bg-emerald-100 text-emerald-700" : loading ? "bg-slate-100 text-slate-500" : "bg-red-100 text-red-600"}`}>{verified ? "✓" : loading ? "…" : "!"}</span>
      <div className="min-w-0">
        <p className={`font-bold ${verified ? "text-emerald-700" : loading ? "text-slate-500" : "text-red-600"}`}>{loading ? "Đang kiểm tra trạng thái…" : error ? "Chưa tải được trạng thái xác minh" : verified ? "Đã xác minh" : rejected ? "Hồ sơ xác minh bị từ chối" : failed ? "Chưa thể xác minh tự động" : pending ? "Chưa hoàn tất xác minh" : "Bạn chưa xác minh danh tính"}</p>
        {!loading && !verified && <p className={`mt-1 text-sm leading-6 ${state?.matchingRequirementsEnabled === false ? "text-slate-600" : "text-red-600"}`}>{error || (state?.matchingRequirementsEnabled === false ? "Xác minh hiện là tùy chọn khi đăng hoặc nhận việc. Bạn vẫn có thể xác minh khuôn mặt, selfie và CCCD để bổ sung hồ sơ." : pending ? "Hồ sơ chưa hoàn tất xác minh. Bạn có thể thực hiện lại hoặc nhờ ADMIN kiểm tra bổ sung; hiện chưa thể đăng hoặc nhận việc." : "Vui lòng quét khuôn mặt, chụp selfie và cung cấp CCCD hai mặt để xác minh trước khi đăng bài hoặc nhận việc.")}</p>}
        {!loading && !verified && pending && <Link to="/onboarding?next=%2Fprofile" className="mt-2 inline-flex min-h-11 items-center font-bold text-[#007f95] underline underline-offset-4">Xem hồ sơ xác minh</Link>}
      </div>
    </div>
  </div>;
}
