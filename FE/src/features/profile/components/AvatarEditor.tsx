import { useEffect, useId, useRef, useState, type KeyboardEvent, type PointerEvent } from "react";
import { createPortal } from "react-dom";
import { AppIcon } from "../../../components/ui/AppIcon";
import { getApiErrorMessage } from "../../auth/utils/apiError";
import { avatarCrop, captureAvatar, exportAvatar, initialAvatarView, panAvatar } from "./avatarCrop";
import "./avatar-editor.css";

export type AvatarSource = { kind: "file"; file: File } | { kind: "camera" };
type Props = { source: AvatarSource; onSave: (file: File) => Promise<void>; onClose: () => void };
type LoadedImage = { image: HTMLImageElement; url: string; width: number; height: number };

export default function AvatarEditor({ source, onSave, onClose }: Props) {
  const titleId = useId(), hintId = useId();
  const dialog = useRef<HTMLDialogElement>(null), video = useRef<HTMLVideoElement>(null);
  const mounted = useRef(false), working = useRef(false);
  const pointers = useRef(new Map<number, { x: number; y: number }>());
  const [file, setFile] = useState<File | null>(source.kind === "file" ? source.file : null);
  const [loaded, setLoaded] = useState<LoadedImage | null>(null);
  const [view, setView] = useState(initialAvatarView);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false), [ready, setReady] = useState(false);
  const [cameraAttempt, setCameraAttempt] = useState(0);
  const cameraActive = source.kind === "camera" && !file;

  useEffect(() => {
    mounted.current = true;
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    const overflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    const element = dialog.current;
    element?.showModal();
    return () => {
      mounted.current = false;
      element?.close();
      document.body.style.overflow = overflow;
      previous?.focus({ preventScroll: true });
    };
  }, []);

  useEffect(() => {
    if (!file) return;
    let cancelled = false;
    const url = URL.createObjectURL(file), image = new Image();
    image.onload = () => {
      if (cancelled) return;
      if (!image.naturalWidth || !image.naturalHeight || image.naturalWidth * image.naturalHeight > 40_000_000) {
        setError("Ảnh có kích thước quá lớn hoặc không đọc được. Vui lòng chọn ảnh nhỏ hơn.");
        return;
      }
      setLoaded({ image, url, width: image.naturalWidth, height: image.naturalHeight });
    };
    image.onerror = () => { if (!cancelled) setError("Không đọc được ảnh. Vui lòng chọn ảnh JPEG, PNG hoặc WEBP khác."); };
    image.src = url;
    return () => { cancelled = true; image.onload = null; image.onerror = null; URL.revokeObjectURL(url); };
  }, [file]);

  useEffect(() => {
    if (!cameraActive) return;
    let cancelled = false, stream: MediaStream | null = null;
    const element = video.current;
    void (async () => {
      try {
        if (!navigator.mediaDevices?.getUserMedia) throw new Error("Trình duyệt chưa hỗ trợ camera. Hãy đóng cửa sổ và chọn ảnh từ máy.");
        stream = await navigator.mediaDevices.getUserMedia({ audio: false, video: { facingMode: "user", width: { ideal: 1280 }, height: { ideal: 1280 } } });
        if (cancelled || !element) { stream.getTracks().forEach(track => track.stop()); return; }
        element.srcObject = stream;
        await element.play();
      } catch (failure) {
        stream?.getTracks().forEach(track => track.stop());
        if (!cancelled) setError(failure instanceof Error && failure.message.startsWith("Trình duyệt") ? failure.message : "Không mở được camera. Hãy cấp quyền camera và thử lại, hoặc đóng cửa sổ để chọn ảnh từ máy.");
      }
    })();
    return () => {
      cancelled = true;
      stream?.getTracks().forEach(track => track.stop());
      if (element) element.srcObject = null;
    };
  }, [cameraActive, cameraAttempt]);

  function close() { if (!working.current) onClose(); }

  async function capture() {
    if (working.current || !video.current || !ready) return;
    working.current = true; setBusy(true); setError("");
    try {
      const captured = await captureAvatar(video.current);
      if (mounted.current) { setFile(captured); setReady(false); setView(initialAvatarView); }
    } catch (failure) { if (mounted.current) setError(getApiErrorMessage(failure, "Không chụp được ảnh. Vui lòng thử lại.")); }
    finally { working.current = false; if (mounted.current) setBusy(false); }
  }

  async function save() {
    if (working.current || !loaded) return;
    working.current = true; setBusy(true); setError("");
    try {
      const cropped = await exportAvatar(loaded.image, view);
      if (!mounted.current) return;
      await onSave(cropped);
      if (mounted.current) onClose();
    } catch (failure) { if (mounted.current) setError(getApiErrorMessage(failure, "Không lưu được ảnh đại diện. Bạn có thể thử lại.")); }
    finally { working.current = false; if (mounted.current) setBusy(false); }
  }

  function pointerMove(event: PointerEvent<HTMLDivElement>) {
    const previous = pointers.current.get(event.pointerId);
    if (!previous || !loaded || busy) return;
    const before = [...pointers.current.values()];
    pointers.current.set(event.pointerId, { x: event.clientX, y: event.clientY });
    if (pointers.current.size === 2) {
      const [a, b] = before, [c, d] = [...pointers.current.values()];
      const distance = Math.hypot(a.x - b.x, a.y - b.y);
      if (distance > 0) setView(v => ({ ...v, zoom: Math.min(4, Math.max(1, v.zoom * Math.hypot(c.x - d.x, c.y - d.y) / distance)) }));
    } else if (pointers.current.size === 1) {
      const size = event.currentTarget.getBoundingClientRect().width;
      if (size) setView(v => panAvatar(loaded.width, loaded.height, v, (event.clientX - previous.x) / size, (event.clientY - previous.y) / size));
    }
  }

  function moveWithKeys(event: KeyboardEvent<HTMLDivElement>) {
    if (!loaded || busy) return;
    const movements: Record<string, [number, number]> = { ArrowLeft: [-.025, 0], ArrowRight: [.025, 0], ArrowUp: [0, -.025], ArrowDown: [0, .025] };
    const movement = movements[event.key];
    if (!movement) return;
    event.preventDefault();
    setView(v => panAvatar(loaded.width, loaded.height, v, ...movement));
  }

  const crop = loaded ? avatarCrop(loaded.width, loaded.height, view) : null;
  return createPortal(<dialog ref={dialog} className="hf-avatar-editor" aria-labelledby={titleId} onCancel={event => { event.preventDefault(); close(); }}>
    <div className="hf-avatar-editor-heading"><h2 id={titleId}>{cameraActive ? "Chụp ảnh đại diện" : "Căn chỉnh ảnh đại diện"}</h2>
      <button type="button" aria-label="Đóng căn chỉnh ảnh" disabled={busy} onClick={close}><AppIcon name="close" className="h-5 w-5" /></button></div>
    {cameraActive ? <>
      <p>Đặt khuôn mặt trong khung rồi chụp. Bạn có thể căn chỉnh ảnh sau khi chụp.</p>
      <div className="hf-avatar-camera-stage"><video ref={video} autoPlay muted playsInline onLoadedData={() => setReady(true)} /><span aria-hidden="true" /></div>
      {!ready && !error && <p role="status">Đang mở camera…</p>}
    </> : <>
      <p id={hintId}>Kéo ảnh hoặc dùng phím mũi tên để căn chỉnh. Phóng to bằng thanh bên dưới hoặc chụm hai ngón.</p>
      {loaded && crop ? <>
        <div className="hf-avatar-crop-stage" role="group" aria-label="Khung căn chỉnh ảnh tròn" aria-describedby={hintId} aria-disabled={busy} tabIndex={busy ? -1 : 0}
          onPointerDown={event => {
            if (busy || event.button !== 0) return;
            event.preventDefault(); event.currentTarget.focus({ preventScroll: true });
            event.currentTarget.setPointerCapture(event.pointerId);
            pointers.current.set(event.pointerId, { x: event.clientX, y: event.clientY });
          }} onPointerMove={pointerMove} onPointerUp={event => pointers.current.delete(event.pointerId)} onPointerCancel={event => pointers.current.delete(event.pointerId)} onLostPointerCapture={event => pointers.current.delete(event.pointerId)} onKeyDown={moveWithKeys}>
          <img src={loaded.url} alt="Ảnh đang căn chỉnh" draggable={false} style={{ width: `${100 * loaded.width / crop.size}%`, height: `${100 * loaded.height / crop.size}%`, left: `${-100 * crop.x / crop.size}%`, top: `${-100 * crop.y / crop.size}%` }} />
        </div>
        <label className="hf-avatar-zoom">Phóng to <output>{Math.round(view.zoom * 100)}%</output><input aria-label="Phóng to ảnh đại diện" type="range" min="1" max="4" step="0.01" value={view.zoom} disabled={busy} onChange={event => setView(v => ({ ...v, zoom: Number(event.target.value) }))} /></label>
        <button className="hf-avatar-text-button" type="button" disabled={busy} onClick={() => setView(initialAvatarView)}>Căn giữa lại</button>
      </> : !error && <p role="status">Đang đọc ảnh…</p>}
      <p>Chỉ phần ảnh trong khung tròn sẽ xuất hiện trên ảnh đại diện. Bấm Lưu ảnh đại diện để xác nhận.</p>
    </>}
    {error && <p className="hf-avatar-editor-error" role="alert">{error}</p>}
    <div className="hf-avatar-editor-actions"><button type="button" className="secondary" disabled={busy} onClick={close}>Hủy</button>
      {cameraActive ? <>{error && <button type="button" className="secondary" onClick={() => { setError(""); setReady(false); setCameraAttempt(v => v + 1); }}>Thử lại camera</button>}
        <button type="button" disabled={!ready || busy || Boolean(error)} onClick={() => void capture()}>{busy ? "Đang chụp…" : "Chụp ảnh"}</button></> : <>
        {source.kind === "camera" && <button type="button" className="secondary" disabled={busy} onClick={() => { setLoaded(null); setFile(null); setError(""); pointers.current.clear(); }}>Chụp lại</button>}
        <button type="button" disabled={!loaded || busy} onClick={() => void save()}>{busy ? "Đang lưu…" : "Lưu ảnh đại diện"}</button>
      </>}
    </div>
  </dialog>, document.body);
}
