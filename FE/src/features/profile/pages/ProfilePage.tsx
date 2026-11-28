import IdentityOutcomeNotice from "../../identity/components/IdentityOutcomeNotice";
import { NotificationContext } from "../../../context/NotificationContext";
import type { IdentityOutcome } from "../../../services/identityService";
import ChangePasswordForm from "../components/ChangePasswordForm";
import ProfileSkills from "../components/ProfileSkills";
import LocationField from "../../location/LocationField";
import SavedAddresses from "../../location/SavedAddresses";
import { locationService, type Activity } from "../../location/locationService";
import ReputationSummary from "../../rating/components/ReputationSummary";
import { useNavigate, useSearchParams } from "react-router-dom";
import IdentityProgressFields from "../../identity/components/IdentityProgressFields";
import type { IdentityProgress } from "../../../services/identityService";
import IdentityPrivateFields from "../../identity/components/IdentityPrivateFields";
import type { MyIdentity } from "../../../services/identityService";
import IdentityProfileCard from "../../identity/components/IdentityProfileCard";
import { identityService, onboardingUrl, safeNext, type Eligibility } from "../../../services/identityService";
import UserNotice from "../../../components/feedback/UserNotice";
import { useContext, useEffect, useState, type FormEvent } from "react";
import { AppIcon } from "../../../components/ui/AppIcon";
import { useAuth } from "../../../context/AuthContext";
import { ratingService } from "../../../services/ratingService";
import { getApiErrorMessage } from "../../auth/utils/apiError";
import type { UpdateProfileRequest, User } from "../../../types/auth";
import type { UserReputation } from "../../../types/rating";

type ProfileField = "fullName" | "phone" | "location" | "bio" | "tags";
const fieldLabels: Record<ProfileField, string> = {
  fullName: "họ tên", phone: "số điện thoại", location: "khu vực", bio: "giới thiệu", tags: "kỹ năng & sở thích",
};

function savedForm(user: User | null): UpdateProfileRequest {
  return {
    fullName: user?.fullName || "", phone: user?.phone || "", avatarUrl: user?.avatarUrl || "",
    bio: user?.bio || "", location: user?.location || "", tags: user?.tags || [],
  };
}

export default function ProfilePage() {
  const { user } = useAuth();
  return <UserProfile key={user?.id || "guest"} />;
}

function UserProfile() {
  const { user, updateProfile, uploadAvatar, deleteAvatar, logout } = useAuth();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const onboarding = params.get("onboarding") === "1";
  const next = safeNext(params.get("next"));
  const [editing, setEditing] = useState(onboarding || params.get("skills") === "1" || !user?.profileCompleted);
  useEffect(() => {
    if (!onboarding) return;
    const timer = window.setTimeout(() => setEditing(true), 0);
    return () => window.clearTimeout(timer);
  }, [onboarding]);
  const [form, setForm] = useState<UpdateProfileRequest>(() => savedForm(user));
  const [activity, setActivity] = useState<Activity | null>(null);
  const [savedActivity, setSavedActivity] = useState<Activity | null>(null);
  const [activityLoaded, setActivityLoaded] = useState(false);
  useEffect(() => { const c = new AbortController(); void locationService.activity(c.signal).then(a => { if (!c.signal.aborted) { setActivity(a); setSavedActivity(a); if (a) setForm(f => ({ ...f, location: a.place.area })); } }).catch(() => undefined).finally(() => { if (!c.signal.aborted) setActivityLoaded(true); }); return () => c.abort(); }, []);
  const [saving, setSaving] = useState<ProfileField | "all" | null>(null);
  const [avatarSaving, setAvatarSaving] = useState(false);
  const [message, setMessage] = useState<{ type: "success" | "error"; text: string } | null>(null);
  const [reputation, setReputation] = useState<UserReputation | null>(null);

  useEffect(() => {
    if (!user?.id) return;
    let active = true;
    const loadReputation = () => {
      void ratingService.getUserReputation(user.id)
        .then((result) => { if (active) setReputation(result); })
        .catch(() => { if (active) setReputation(null); });
    };
    loadReputation();
    window.addEventListener("handsfree:rating-updated", loadReputation);
    return () => { active = false; window.removeEventListener("handsfree:rating-updated", loadReputation); };
  }, [user?.id]);

  const [verificationProgress, setVerificationProgress] = useState<IdentityProgress | null>(null);
  const [identity, setIdentity] = useState<Eligibility | null>(null);
  const [identityOutcome, setIdentityOutcome] = useState<IdentityOutcome | null>(null);
  const notificationContext = useContext(NotificationContext);
  const [privateIdentity, setPrivateIdentity] = useState<MyIdentity | null>(null);
  const [identityError, setIdentityError] = useState("");
  const [identityLoaded, setIdentityLoaded] = useState(false);
  const [identityRefresh, setIdentityRefresh] = useState(0);
  useEffect(() => notificationContext?.subscribeNotifications(item => {
    if (item.type.startsWith("IDENTITY_")) setIdentityRefresh(value => value + 1);
  }), [notificationContext]);
  useEffect(() => {
    const refresh = () => { if (document.visibilityState === "visible") setIdentityRefresh(value => value + 1); };
    const timer = window.setInterval(refresh, 30000);
    window.addEventListener("focus", refresh);
    document.addEventListener("visibilitychange", refresh);
    return () => { window.clearInterval(timer); window.removeEventListener("focus", refresh); document.removeEventListener("visibilitychange", refresh); };
  }, []);
  useEffect(() => {
    const controller = new AbortController();
    void identityService.profile(controller.signal).then(result => {
      if (controller.signal.aborted) return;
      setIdentityOutcome(result.outcome || result.personal?.verification || null);
      setPrivateIdentity(result.personal); setVerificationProgress(result.progress);
      setIdentity(result.eligibility); setIdentityError(""); setIdentityLoaded(true);
    }).catch(error => {
      if (!controller.signal.aborted) {
        setIdentityError(getApiErrorMessage(error, "Không tải được trạng thái xác minh. Vui lòng thử lại."));
      }
    });
    return () => controller.abort();
  }, [user?.id, user?.updatedAt, identityRefresh]);

  const identityFields = identityLoaded ? <>
    <IdentityOutcomeNotice outcome={identity?.adminApproved ? null : identityOutcome} previousVerified={identity?.identityVerified === true} />
    <IdentityProfileCard state={identity} error={identityError} />
    <IdentityPrivateFields state={privateIdentity} progress={verificationProgress} outcomeStatus={identityOutcome?.status} onChanged={() => setIdentityRefresh(value => value + 1)} />
    {!identity?.adminApproved && <IdentityProgressFields state={verificationProgress} verified={identity?.identityVerified === true} />}
  </> : <div className="min-w-0 rounded-2xl border border-slate-200 bg-slate-50 p-4 sm:col-span-2" role="status">
    <p className="font-bold text-slate-600">{identityError || "Đang tải thông tin xác minh đã lưu…"}</p>
    {identityError ? <button type="button" className="mt-2 min-h-11 font-bold text-[#007f95]" onClick={() => { setIdentityError(""); setIdentityRefresh(value => value + 1); }}>Thử lại</button>
      : <div className="mt-3 h-12 animate-pulse rounded-xl bg-slate-200" />}
  </div>;

  // Count saved fields only; editing an unsaved draft must not report 100%.
  const completedItems = [
    Boolean(user?.fullName?.trim()),
    Boolean(user?.location?.trim()),
    Boolean(user?.bio?.trim()),
    Boolean(user?.tags?.length),
    /^0\d{9}$/.test(user?.phone?.trim() || ""),
    Boolean(user?.email?.trim()),
    Boolean(user?.avatarUrl?.trim()),
    identity?.identityVerified === true,
    identity?.adminApproved === true || identity?.selfieVerified === true || verificationProgress?.selfiePassed === true,
    identity?.identityVerified === true || verificationProgress?.scanPassed === true || verificationProgress?.facePhotoUploaded === true,
    identity?.identityVerified === true || verificationProgress?.frontPassed === true,
    identity?.identityVerified === true || verificationProgress?.backPassed === true,
    identity?.adminApproved === true || identity?.documentConfirmed === true,
  ];
  const progress = Math.floor(completedItems.filter(Boolean).length * 100 / completedItems.length);

  function setField<K extends keyof UpdateProfileRequest>(field: K, value: UpdateProfileRequest[K]) {
    setForm((current) => ({ ...current, [field]: value }));
  }

  async function saveField(field: ProfileField) {
    if (!user || saving || avatarSaving) return;
    const value = field === "tags" ? form.tags : form[field].trim();
    if (field === "fullName" && !value.length) {
      setMessage({ type: "error", text: "Họ tên không được để trống." });
      return;
    }
    if (field === "phone" && value && !/^0\d{9}$/.test(String(value))) {
      setMessage({ type: "error", text: "Số điện thoại phải gồm 10 số và bắt đầu bằng 0." });
      return;
    }
    setSaving(field);
    setMessage(null);
    try {
      // The existing API takes a full profile. Use saved values for every other
      // field so this action neither submits nor discards unrelated drafts.
      const updated = await updateProfile({
        ...savedForm(user), [field]: value,
        ...(field === "location" && activity && activity.place.area === value ? { activityLocation: activity } : {}),
      });
      const saved = savedForm(updated);
      setForm(current => ({ ...current, [field]: saved[field] }));
      if (field === "location") setSavedActivity(activity && activity.place.area === saved.location ? activity : null);
      setMessage({ type: "success", text: `Đã lưu ${fieldLabels[field]}.` });
    } catch (error) {
      setMessage({ type: "error", text: getApiErrorMessage(error, `Không thể lưu ${fieldLabels[field]}.`) });
    } finally {
      setSaving(null);
    }
  }

  function fieldSave(field: ProfileField) {
    const saved = savedForm(user)[field];
    const draft = form[field];
    const changed = field === "tags" ? JSON.stringify(draft) !== JSON.stringify(saved)
      : String(draft).trim() !== String(saved);
    const locationChanged = field === "location" && JSON.stringify(activity) !== JSON.stringify(savedActivity);
    const dirty = changed || locationChanged;
    return <div className="mt-2 flex flex-wrap items-center justify-end gap-2 text-xs">
      {dirty ? <span className="font-medium text-amber-700">Chưa lưu</span>
        : saved.length > 0 && <span className="font-bold text-emerald-700">✓ Đã lưu</span>}
      <button type="button" disabled={Boolean(saving) || avatarSaving || !dirty || (field === "location" && !activityLoaded)}
        onClick={() => void saveField(field)}
        className="min-h-10 rounded-xl bg-[#007f95] px-4 py-2 text-xs font-extrabold text-white disabled:opacity-60">
        {saving === field ? "Đang lưu…" : `Lưu ${fieldLabels[field]}`}
      </button>
    </div>;
  }

  function toggleTag(tag: string) {
    setMessage(null);
    setForm((current) => {
      if (current.tags.includes(tag)) {
        return { ...current, tags: current.tags.filter((item) => item !== tag) };
      }
      if (current.tags.length >= 8) {
        setMessage({ type: "error", text: "Bạn chỉ được chọn tối đa 8 kỹ năng hoặc sở thích." });
        return current;
      }
      return { ...current, tags: [...current.tags, tag] };
    });
  }


  async function handleAvatarChange(file: File | undefined) {
    if (!file) return;
    if (!(["image/jpeg", "image/png", "image/webp"] as const).includes(file.type as "image/jpeg" | "image/png" | "image/webp")) {
      setMessage({ type: "error", text: "Ảnh đại diện chỉ hỗ trợ JPEG, PNG hoặc WEBP." });
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      setMessage({ type: "error", text: "Ảnh đại diện không được vượt quá 5 MB." });
      return;
    }
    setAvatarSaving(true);
    setMessage(null);
    try {
      const updated = await uploadAvatar(file);
      setField("avatarUrl", updated.avatarUrl || "");
      setMessage({ type: "success", text: "Đã cập nhật ảnh đại diện." });
    } catch (error) {
      setMessage({ type: "error", text: getApiErrorMessage(error, "Không thể tải ảnh đại diện lúc này.") });
    } finally {
      setAvatarSaving(false);
    }
  }

  async function handleDeleteAvatar() {
    setAvatarSaving(true);
    setMessage(null);
    try {
      await deleteAvatar();
      setField("avatarUrl", "");
      setMessage({ type: "success", text: "Đã xóa ảnh đại diện." });
    } catch (error) {
      setMessage({ type: "error", text: getApiErrorMessage(error, "Không thể xóa ảnh đại diện lúc này.") });
    } finally {
      setAvatarSaving(false);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (onboarding && (!form.fullName.trim() || !/^0\d{9}$/.test(form.phone.trim()) || !form.location.trim())) {
      setMessage({ type: "error", text: "Vui lòng điền họ tên, số điện thoại hợp lệ và nơi ở trước khi tiếp tục." });
      return;
    }
    if (saving || avatarSaving) return;
    setSaving("all");
    setMessage(null);
    try {
      const updated = await updateProfile({
        ...form,
        fullName: form.fullName.trim(),
        phone: form.phone.trim(),
        avatarUrl: form.avatarUrl.trim(),
        bio: form.bio.trim(),
        location: form.location.trim(),
        activityLocation: activity && activity.place.area === form.location.trim() ? activity : undefined,
      });
      setForm(savedForm(updated));
      setMessage({ type: "success", text: (identity?.matchingRequirementsEnabled === false || identity?.identityVerified) ? "Đã lưu thông tin hồ sơ." : "Đã lưu thông tin hồ sơ. Bạn cần hoàn tất xác thực danh tính để đăng hoặc nhận việc." });
      if (onboarding && updated.profileCompleted && updated.phone && updated.location) {
        navigate(onboardingUrl(next), { replace: true });
      }
      if (activity && activity.place.area === form.location.trim()) setSavedActivity(activity);
      setEditing(false);
    } catch (error) {
      setMessage({ type: "error", text: getApiErrorMessage(error, "Không thể cập nhật hồ sơ lúc này.") });
    } finally {
      setSaving(null);
    }
  }

  const addressBook = <SavedAddresses onChange={() => {
          void locationService.activity().then(a => {
            setSavedActivity(a);
            if (!editing) { setActivity(a); setForm(f => ({ ...f, location: a?.place.area || user?.location || "" })); }
          }).catch(() => undefined);
        }} />;

  const initials = user?.fullName
    .split(" ")
    .filter(Boolean)
    .slice(-2)
    .map((part) => part[0])
    .join("")
    .toUpperCase();

  return (
    <div className="hf-page hf-page-profile grid min-w-0 gap-4 sm:gap-5 xl:grid-cols-[minmax(0,1fr)_340px]">
      {onboarding && <div className="rounded-2xl bg-[#eaf7f9] p-5 text-[#006b82]" style={{ gridColumn: "1 / -1" }}><p className="text-sm font-extrabold">HOÀN THIỆN TÀI KHOẢN · BƯỚC 1</p><h1 className="mt-1 text-xl font-extrabold">Thông tin cơ bản</h1><p className="mt-2">Bổ sung thông tin bên dưới. Ở bước tiếp theo, bạn có thể bắt đầu xác thực khuôn mặt hoặc chọn để sau.</p></div>}
      <section className="min-w-0 overflow-hidden rounded-3xl border border-slate-200 bg-white shadow-sm">
        <div className="h-24 bg-gradient-to-r from-[#007f95] to-[#66bdc6] sm:h-36" />
        <div className="px-4 pb-5 sm:px-8 sm:pb-6">
          <div className="flex min-w-0 flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
            <div className="flex min-w-0 items-start gap-3 sm:gap-4">
              {user?.avatarUrl ? (
                <img src={user.avatarUrl} alt="Ảnh đại diện" className="-mt-11 h-20 w-20 shrink-0 rounded-full border-4 border-white bg-white object-cover shadow-md sm:-mt-14 sm:h-28 sm:w-28" />
              ) : (
                <div className="-mt-11 grid h-20 w-20 shrink-0 place-items-center rounded-full border-4 border-white bg-[#dff3f6] text-xl font-extrabold text-[#007f95] shadow-md sm:-mt-14 sm:h-28 sm:w-28 sm:text-2xl">
                  {initials || "HF"}
                </div>
              )}
              <div className="min-w-0 pb-1 pt-3 sm:pt-4">
                <h1 className="break-words text-xl font-extrabold leading-tight sm:text-3xl">{user?.fullName}</h1>
                <p className="mt-1 flex min-w-0 items-start gap-1.5 text-xs font-bold leading-5 text-slate-500 sm:text-sm">
                  <AppIcon name="location" className="mt-0.5 h-4 w-4 shrink-0" />
                  <span className="min-w-0 break-words">{(editing ? form.location.trim() : savedActivity?.place.area || user?.location) || "Chưa cập nhật khu vực"}
                    {editing && form.location.trim() !== (savedActivity?.place.area || user?.location || "") && <span className="ml-2 inline-block rounded-md bg-amber-50 px-1.5 py-0.5 text-[10px] font-bold text-amber-700">Chưa lưu</span>}
                  </span>
                </p>
              </div>
            </div>
            <button
              type="button"
              disabled={Boolean(saving) || avatarSaving}
              onClick={() => {
                if (!editing) { setForm({ ...savedForm(user), location: savedActivity?.place.area || user?.location || "" }); setActivity(savedActivity); }
                setEditing((value) => !value); setMessage(null);
              }}
              className="inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-xl bg-[#007f95] px-4 py-2.5 text-sm font-extrabold text-white sm:w-auto"
            >
              <AppIcon name="edit" className="h-4 w-4" />
              {editing ? "Đóng chỉnh sửa" : "Chỉnh sửa hồ sơ"}
            </button>
          </div>

          <div className="mt-5 grid gap-3 sm:grid-cols-2">
            <ReputationSummary value={reputation?.asConsumer} label="Uy tín thuê việc" />
            <ReputationSummary value={reputation?.asProvider} label="Uy tín nhận việc" />
          </div>

          {!editing && (
            <div className="mt-7 space-y-6">
              <div>
                <h2 className="text-sm font-extrabold uppercase tracking-[0.12em] text-slate-400">Giới thiệu</h2>
                <p className="mt-2 whitespace-pre-line leading-7 text-slate-600">{user?.bio || "Bạn chưa thêm phần giới thiệu bản thân."}</p>
              </div>
              <div>
                <h2 className="text-sm font-extrabold uppercase tracking-[0.12em] text-slate-400">Kỹ năng & sở thích</h2>
                <div className="mt-3 flex flex-wrap gap-2">
                  {user?.tags.length ? user.tags.map((tag) => (
                    <span key={tag} className="rounded-full bg-[#e7f5f7] px-3 py-1.5 text-sm font-bold text-[#007f95]">{tag}</span>
                  )) : <p className="text-sm text-slate-500">Chưa có kỹ năng hoặc sở thích nào.</p>}
                </div>
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="rounded-2xl border border-slate-200 p-4"><p className="text-xs font-bold text-slate-400">Email</p><p className="mt-1 break-all font-bold">{user?.email || "Không có"}</p></div>
                <div className="rounded-2xl border border-slate-200 p-4"><p className="text-xs font-bold text-slate-400">Số điện thoại</p><p className="mt-1 font-bold">{user?.phone || "Chưa cập nhật"}</p></div>
                <div className="min-w-0 sm:col-span-2">{addressBook}</div>
                {identityFields}
              </div>
            </div>
          )}

          {editing && (
            <form onSubmit={handleSubmit} className="mt-6 space-y-5 sm:mt-7">
              <fieldset disabled={Boolean(saving) || avatarSaving} className="min-w-0 space-y-5">
              <div className="grid gap-4 sm:grid-cols-2">
                <div><label className="block text-sm font-extrabold">Họ và tên *
                  <input value={form.fullName} onChange={(e) => setField("fullName", e.target.value)} maxLength={100} required className="mt-2 min-h-12 w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-base font-medium outline-none focus:border-[#007f95] focus:ring-2 focus:ring-[#cbe9ed]" />
                </label>{fieldSave("fullName")}</div>
                <div><label className="block text-sm font-extrabold">Số điện thoại (cần khi đăng/nhận việc)
                  <input required={onboarding} pattern="0[0-9]{9}" value={form.phone} onChange={(e) => setField("phone", e.target.value.replace(/\D/g, "").slice(0, 10))} inputMode="numeric" placeholder="0901234567" className="mt-2 min-h-12 w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-base font-medium outline-none focus:border-[#007f95] focus:ring-2 focus:ring-[#cbe9ed]" />
                </label>{fieldSave("phone")}</div>
              </div>
              {addressBook}
              <div><p className="text-sm font-extrabold">Nơi ở / khu vực hoạt động *</p><LocationField title="Chọn khu vực hoạt động" disabled={!activityLoaded} value={activity?.place} fallback={form.location} onChange={p => { setActivity({ place: { ...p, address: p.area }, radiusKm: p.latitude == null ? null : activity?.radiusKm || null }); setField("location", p.area); }} /><p className="mt-2 text-xs leading-5 text-slate-500">Người khác chỉ thấy tên khu vực. Tâm vị trí dùng để gợi ý tìm việc; địa chỉ nhà riêng nằm trong danh sách riêng tư.</p>
              <label className="mt-3 block text-xs font-bold">Phạm vi tìm việc mặc định<select className="mt-2 min-h-11 w-full rounded-xl border border-slate-200 bg-white px-3 text-base" value={activity?.radiusKm || ""} disabled={activity?.place.latitude == null} onChange={e => setActivity(a => a ? { ...a, radiusKm: e.target.value ? Number(e.target.value) : null } : a)}><option value="">Không giới hạn</option>{[1,3,5,10,20].map(km => <option key={km} value={km}>{km} km</option>)}</select></label>{fieldSave("location")}</div>
              <div className="rounded-2xl border border-slate-200 p-4">
                <p className="text-sm font-extrabold">Ảnh đại diện</p>
                <p className="mt-1 text-xs leading-5 text-slate-500">JPEG, PNG hoặc WEBP · tối đa 5 MB. Khi Cloudinary được bật, ảnh sẽ được lưu trên CDN.</p>
                <div className="mt-3 flex flex-wrap gap-2">
                  <label className={`inline-flex min-h-11 cursor-pointer items-center justify-center rounded-xl bg-[#007f95] px-4 py-2 text-sm font-extrabold text-white ${avatarSaving ? "pointer-events-none opacity-60" : ""}`}>
                    {avatarSaving ? "Đang xử lý..." : "Chọn ảnh"}
                    <input type="file" accept="image/jpeg,image/png,image/webp" className="sr-only" disabled={avatarSaving} onChange={(event) => void handleAvatarChange(event.target.files?.[0])} />
                  </label>
                  {user?.avatarUrl && (
                    <button type="button" disabled={avatarSaving} onClick={() => void handleDeleteAvatar()} className="min-h-11 rounded-xl border border-red-200 px-4 py-2 text-sm font-extrabold text-red-600 disabled:opacity-50">
                      Xóa ảnh
                    </button>
                  )}
                </div>
              </div>
              <div><label className="block text-sm font-extrabold">Giới thiệu bản thân (không bắt buộc)
                <textarea value={form.bio} onChange={(e) => setField("bio", e.target.value)} maxLength={500} rows={5} placeholder="Chia sẻ ngắn về kinh nghiệm, cách làm việc và thời gian bạn thường rảnh..." className="mt-2 min-h-32 w-full resize-y rounded-xl border border-slate-300 bg-white px-4 py-3 text-base font-medium leading-6 outline-none focus:border-[#007f95] focus:ring-2 focus:ring-[#cbe9ed]" />
                <span className="mt-1 block text-right text-xs font-bold text-slate-400">{form.bio.length}/500</span>
              </label>{fieldSave("bio")}</div>
              <div><ProfileSkills selected={form.tags} toggle={toggleTag} />{fieldSave("tags")}</div>

              <div className="grid gap-3 sm:grid-cols-2">{identityFields}</div>

              {message && <UserNotice message={message.text} tone={message.type} />}

              <button disabled={Boolean(saving) || avatarSaving} className="min-h-12 w-full rounded-xl bg-[#007f95] px-5 py-3.5 font-extrabold text-white shadow-[0_10px_25px_rgba(0,127,149,0.2)] disabled:opacity-60">
                {saving ? "Đang lưu..." : onboarding ? "Lưu và tiếp tục" : "Lưu hồ sơ"}
              </button>
              </fieldset>
            </form>
          )}

          {!editing && message && <UserNotice message={message.text} tone={message.type} />}
        </div>
      </section>

      <aside className="min-w-0 space-y-4 sm:space-y-5">
        <ChangePasswordForm />

        <section className="rounded-[26px] border border-slate-200 bg-white p-5 shadow-sm">
          <div className="flex items-center justify-between"><h2 className="font-extrabold">Mức độ hoàn thiện</h2><span className="font-extrabold text-[#007f95]">{identityLoaded ? `${progress}%` : "Đang tải…"}</span></div>
          <div role="progressbar" aria-label="Mức độ hoàn thiện hồ sơ" aria-valuemin={0} aria-valuemax={100} aria-valuenow={identityLoaded ? progress : undefined} className="mt-3 h-2 overflow-hidden rounded-full bg-slate-100"><div className="h-full rounded-full bg-[#007f95] transition-all" style={{ width: identityLoaded ? `${progress}%` : "0%" }} /></div>
          <div className="mt-4 space-y-3 text-sm">
            {[
              ["Họ và tên", completedItems[0]],
              ["Khu vực", completedItems[1]],
              ["Giới thiệu", completedItems[2]],
              ["Ít nhất 1 kỹ năng", completedItems[3]],
              ["Số điện thoại", completedItems[4]],
              ["Email", completedItems[5]],
              ["Ảnh đại diện", completedItems[6]],
              ["Xác minh danh tính", completedItems[7]],
              ["Selfie đã xác minh", completedItems[8]],
              [verificationProgress?.facePhotoUploaded ? "Ảnh khuôn mặt tải lên" : "Quét khuôn mặt", completedItems[9]],
              ["CCCD mặt trước", completedItems[10]],
              ["CCCD mặt sau", completedItems[11]],
              ["Số CCCD đã xác nhận", completedItems[12]],
            ].map(([label, saved], index) => {
              const done = index >= 7 && !identityLoaded ? null : saved;
              return (
              <div key={String(label)} className="flex items-center gap-2">
                <span className={`grid h-5 w-5 place-items-center rounded-full text-xs font-extrabold ${done == null ? "bg-slate-100 text-slate-500" : done ? "bg-emerald-100 text-emerald-700" : "bg-red-50 text-red-600"}`}>{done == null ? "…" : done ? "✓" : "!"}</span>
                <span className={done ? "font-bold text-slate-700" : "text-slate-400"}>{String(label)}</span>
              </div>
            ); })}
          </div>
          <p className="mt-4 rounded-xl bg-[#f0f8fa] p-3 text-xs leading-5 text-[#526b72]">Hoàn thiện tất cả các mục và xác minh danh tính để đạt 100%. Tiến trình chỉ tính thông tin đã lưu. Ảnh đại diện không bắt buộc để đăng hoặc nhận việc.</p>
        </section>

        <section className="rounded-[26px] border border-slate-200 bg-white p-5 shadow-sm">
          <h2 className="font-extrabold">Nghiệp vụ chế độ</h2>
          <p className="mt-2 text-sm leading-6 text-slate-500">Chuyển chế độ chỉ thay đổi trải nghiệm hiện tại. Quyền hệ thống và các công việc đang hoạt động không bị mất.</p>
        </section>

        <button type="button" onClick={() => void logout()} className="flex min-h-12 w-full items-center justify-center gap-2 rounded-2xl border border-red-200 bg-white px-5 py-3 font-extrabold text-red-600 lg:hidden">
          <AppIcon name="logout" className="h-5 w-5" /> Đăng xuất
        </button>
      </aside>
    </div>
  );
}
