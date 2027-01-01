import { localTrackAudioUrl, toLocalTrackId } from "./localTrackIds";

const MAX_SIDE = 640;
const TIMEOUT_MS = 15_000;

/** JPEG frame taken a quarter into the file, or null when it holds no readable picture */
export async function captureVideoThumbnail(
  fileId: string,
): Promise<Uint8Array | null> {
  const video = document.createElement("video");
  video.crossOrigin = "anonymous";
  video.muted = true;
  video.preload = "auto";
  const signal = AbortSignal.timeout(TIMEOUT_MS);
  const reached = (type: "loadedmetadata" | "seeked") =>
    new Promise<void>((resolve, reject) => {
      const fail = () => reject(new Error("unreadable video"));
      video.addEventListener(type, () => resolve(), { once: true, signal });
      video.addEventListener("error", fail, { once: true, signal });
      signal.addEventListener("abort", fail, { once: true });
    });
  try {
    const metadata = reached("loadedmetadata");
    video.src = localTrackAudioUrl(toLocalTrackId(fileId));
    await metadata;
    if (!video.videoWidth || !video.videoHeight) return null;
    const seeked = reached("seeked");
    video.currentTime = Number.isFinite(video.duration)
      ? video.duration / 4
      : 0.1;
    await seeked;
    const scale = Math.min(
      1,
      MAX_SIDE / Math.max(video.videoWidth, video.videoHeight),
    );
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(video.videoWidth * scale));
    canvas.height = Math.max(1, Math.round(video.videoHeight * scale));
    const context = canvas.getContext("2d");
    if (!context) return null;
    context.drawImage(video, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, "image/jpeg", 0.85),
    );
    return blob ? new Uint8Array(await blob.arrayBuffer()) : null;
  } catch {
    return null;
  } finally {
    video.removeAttribute("src");
    video.load();
  }
}
