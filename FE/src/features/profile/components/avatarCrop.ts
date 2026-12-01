export type AvatarView = { zoom: number; x: number; y: number };
export const initialAvatarView: AvatarView = { zoom: 1, x: 0, y: 0 };

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value));

/** Source coordinates shared by the circular preview and the exported square. */
export function avatarCrop(width: number, height: number, view: AvatarView) {
  if (!Number.isFinite(width) || !Number.isFinite(height) || width <= 0 || height <= 0) {
    throw new Error("Không đọc được kích thước ảnh. Vui lòng chọn ảnh khác.");
  }
  const size = Math.min(width, height) / clamp(view.zoom, 1, 4);
  return {
    size,
    x: (width - size) * (clamp(view.x, -1, 1) + 1) / 2,
    y: (height - size) * (clamp(view.y, -1, 1) + 1) / 2,
  };
}

/** Drag distances are fractions of the visible frame, independent of screen size. */
export function panAvatar(width: number, height: number, view: AvatarView, dx: number, dy: number): AvatarView {
  const crop = avatarCrop(width, height, view);
  return {
    ...view,
    x: width > crop.size ? clamp(view.x - 2 * dx * crop.size / (width - crop.size), -1, 1) : 0,
    y: height > crop.size ? clamp(view.y - 2 * dy * crop.size / (height - crop.size), -1, 1) : 0,
  };
}

function jpeg(canvas: HTMLCanvasElement): Promise<File> {
  return new Promise((resolve, reject) => canvas.toBlob(blob => {
    if (!blob) reject(new Error("Không xử lý được ảnh. Vui lòng thử lại."));
    else resolve(new File([blob], "avatar.jpg", { type: "image/jpeg" }));
  }, "image/jpeg", .92));
}

export async function exportAvatar(image: HTMLImageElement, view: AvatarView): Promise<File> {
  const crop = avatarCrop(image.naturalWidth, image.naturalHeight, view);
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 768;
  const context = canvas.getContext("2d");
  if (!context) throw new Error("Trình duyệt chưa hỗ trợ xử lý ảnh.");
  context.fillStyle = "#ffffff";
  context.fillRect(0, 0, 768, 768);
  context.drawImage(image, crop.x, crop.y, crop.size, crop.size, 0, 0, 768, 768);
  // Keep a square file; every avatar display applies its own circular mask.
  return jpeg(canvas);
}

export async function captureAvatar(video: HTMLVideoElement): Promise<File> {
  if (!video.videoWidth || !video.videoHeight) throw new Error("Camera chưa sẵn sàng. Vui lòng chờ một chút.");
  const ratio = Math.min(1, 1600 / Math.max(video.videoWidth, video.videoHeight));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(video.videoWidth * ratio);
  canvas.height = Math.round(video.videoHeight * ratio);
  const context = canvas.getContext("2d");
  if (!context) throw new Error("Trình duyệt chưa hỗ trợ chụp ảnh.");
  // Match the mirrored front-camera preview so framing stays the same after capture.
  context.translate(canvas.width, 0);
  context.scale(-1, 1);
  context.drawImage(video, 0, 0, canvas.width, canvas.height);
  return jpeg(canvas);
}
