import { useState } from "react";
import { Viewer } from "../feedback/IdentityImageViewer";

/** Only render with an avatar URL already revealed by the owning screen/API. */
export default function AvatarImage({ src, name, className }: { src: string; name: string; className: string }) {
  const [open, setOpen] = useState(false);
  return <span className={`block shrink-0 ${className}`}
    onPointerDown={event => event.stopPropagation()} onPointerMove={event => event.stopPropagation()}
    onPointerUp={event => event.stopPropagation()} onPointerCancel={event => event.stopPropagation()}
    onClick={event => event.stopPropagation()}>
    <button type="button" aria-label={`Xem ảnh đại diện của ${name}`} title="Xem ảnh đại diện"
      className="block h-full w-full cursor-zoom-in overflow-hidden rounded-[inherit] border-0 bg-transparent p-0 outline-offset-4"
      onClick={() => setOpen(true)}>
      <img src={src} alt={`Ảnh đại diện ${name}`} className="h-full w-full rounded-[inherit] object-cover" />
    </button>
    {open && <Viewer key={src} src={src} alt={`Ảnh đại diện ${name}`} close={() => setOpen(false)} />}
  </span>;
}
