import { useRef, useState } from "react";
import AvatarEditor, { type AvatarSource } from "./AvatarEditor";
import AvatarImage from "../../../components/ui/AvatarImage";

type Props = {
  avatarUrl?: string | null;
  initials: string;
  disabled: boolean;
  onSave: (file: File) => Promise<void>;
  onDelete: () => Promise<void>;
};

export default function AvatarPicker({ avatarUrl, initials, disabled, onSave, onDelete }: Props) {
  const input = useRef<HTMLInputElement>(null);
  const [source, setSource] = useState<AvatarSource | null>(null);
  const [error, setError] = useState("");
  function choose(file?: File) {
    if (!file || disabled) return;
    if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) { setError("Ảnh đại diện chỉ hỗ trợ JPEG, PNG hoặc WEBP."); return; }
    if (!file.size || file.size > 5 * 1024 * 1024) { setError("Vui lòng chọn ảnh có dung lượng từ 1 byte đến 5 MB."); return; }
    setError(""); setSource({ kind: "file", file });
  }
  return <div className="rounded-2xl border border-slate-200 p-4">
    <p className="text-sm font-extrabold">Ảnh đại diện</p>
    <p className="mt-1 text-xs leading-5 text-slate-500">Chọn ảnh JPEG, PNG, WEBP tối đa 5 MB hoặc chụp ảnh mới, rồi căn chỉnh trong khung tròn trước khi lưu.</p>
    <div className="mt-4 flex flex-wrap items-center gap-4">
      {avatarUrl ? <AvatarImage src={avatarUrl} name="bạn" className="h-24 w-24 rounded-full border border-slate-200" />
        : <div role="img" aria-label="Chưa có ảnh đại diện trong hồ sơ" className="grid h-24 w-24 shrink-0 place-items-center rounded-full bg-[#dff3f6] text-2xl font-extrabold text-[#007f95]">{initials || "HF"}</div>}
      <div className="min-w-0 flex-1"><p className="text-xs font-bold text-slate-500">{avatarUrl ? "Ảnh đã lưu" : "Chưa có ảnh đại diện"}</p>
        <div className="mt-2 flex flex-wrap gap-2">
          <button type="button" disabled={disabled} onClick={() => input.current?.click()} className="min-h-11 rounded-xl bg-[#007f95] px-4 py-2 text-sm font-extrabold text-white disabled:opacity-50">Chọn ảnh</button>
          <button type="button" disabled={disabled} onClick={() => { setError(""); setSource({ kind: "camera" }); }} className="min-h-11 rounded-xl border border-[#007f95] px-4 py-2 text-sm font-extrabold text-[#007f95] disabled:opacity-50">Chụp ảnh</button>
          {avatarUrl && <button type="button" disabled={disabled} onClick={() => void onDelete()} className="min-h-11 rounded-xl border border-red-200 px-4 py-2 text-sm font-extrabold text-red-600 disabled:opacity-50">Xóa ảnh</button>}
        </div>
      </div>
    </div>
    <input ref={input} type="file" aria-label="Chọn tệp ảnh đại diện" accept="image/jpeg,image/png,image/webp" className="sr-only" disabled={disabled} onChange={event => { const file = event.target.files?.[0]; event.target.value = ""; choose(file); }} />
    {error && <p role="alert" className="mt-3 text-sm text-red-600">{error}</p>}
    {source && <AvatarEditor source={source} onSave={onSave} onClose={() => setSource(null)} />}
  </div>;
}
