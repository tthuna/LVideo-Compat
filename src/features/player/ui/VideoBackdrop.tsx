import { useEffect, useRef, useState } from "react";
import { useTranslation } from "@/languages";
import { cn } from "@/shared/lib";
import { isLocalTrackId, localTrackAudioUrl } from "@/shared/media/local";
import { usePlayerStore } from "@/shared/playback/store/playerStore";
import {
  MAX_VIDEO_BLUR,
  useVideoBackdropStore,
  type VideoBackdropPlace,
} from "@/shared/preferences/videoBackdropStore";
import { Slider } from "@/shared/ui";

const MAX_DRIFT_S = 0.25;
const SYNC_EVENTS = [
  "play",
  "playing",
  "pause",
  "waiting",
  "seeked",
  "ratechange",
  "timeupdate",
  "loadedmetadata",
] as const;

function followAudio(video: HTMLVideoElement, audio: HTMLAudioElement) {
  const sync = () => {
    if (audio.src !== video.src) {
      video.pause();
      return;
    }
    video.playbackRate = audio.playbackRate;
    if (Math.abs(video.currentTime - audio.currentTime) > MAX_DRIFT_S)
      video.currentTime = audio.currentTime;
    if (audio.paused) video.pause();
    else if (video.paused) void video.play().catch(() => {});
  };
  for (const type of SYNC_EVENTS) audio.addEventListener(type, sync);
  video.addEventListener("loadedmetadata", sync);
  sync();
  return () => {
    for (const type of SYNC_EVENTS) audio.removeEventListener(type, sync);
    video.removeEventListener("loadedmetadata", sync);
  };
}

function LocalVideo({
  trackId,
  place,
}: {
  trackId: string;
  place: VideoBackdropPlace;
}) {
  const { t } = useTranslation();
  const videoRef = useRef<HTMLVideoElement>(null);
  const [hasPicture, setHasPicture] = useState(false);
  const blur = useVideoBackdropStore((state) => state.blur[place]);
  const setBlur = useVideoBackdropStore((state) => state.setBlur);

  useEffect(() => {
    const video = videoRef.current;
    const audio = document.getElementById("liner-audio");
    if (!video || !(audio instanceof HTMLAudioElement)) return;
    return followAudio(video, audio);
  }, []);

  return (
    <>
      <video
        ref={videoRef}
        src={localTrackAudioUrl(trackId)}
        muted
        playsInline
        preload="auto"
        aria-hidden="true"
        onLoadedData={(event) =>
          setHasPicture(event.currentTarget.videoWidth > 0)
        }
        className="pointer-events-none absolute inset-0 h-full w-full object-cover transition-opacity duration-300 ease-out"
        style={{
          opacity: hasPicture ? (place === "page" ? 0.28 : 1) : 0,
          filter: blur > 0 ? `blur(${blur}px)` : undefined,
          // the blur fades the edges out, so they are pushed outside the frame
          transform: blur > 0 ? `scale(${1 + blur / 130})` : undefined,
        }}
      />
      {hasPicture && (
        <div
          data-no-window-drag
          className={cn(
            "absolute bottom-[16px] left-[16px] z-20 flex items-center gap-[10px] opacity-0 transition-opacity duration-200 focus-within:opacity-100",
            place === "page"
              ? "group-hover/video-page:opacity-100"
              : "group-hover/video-fullscreen:opacity-100",
          )}
        >
          <span
            aria-hidden="true"
            className="h-[16px] w-[16px] shrink-0 rounded-full bg-linear-to-b from-text-primary to-transparent"
          />
          <Slider
            value={blur}
            onChange={(value) => setBlur(place, value)}
            max={MAX_VIDEO_BLUR}
            unit=" px"
            showValue={false}
            ariaLabel={t("player.video_blur")}
            className="w-[180px]"
          />
        </div>
      )}
    </>
  );
}

/** Picture of the local video being played, silent and following the player's audio element. */
export function VideoBackdrop({ place }: { place: VideoBackdropPlace }) {
  const trackId = usePlayerStore((state) => state.currentTrack?.id);
  if (!trackId || !isLocalTrackId(trackId)) return null;
  return <LocalVideo key={trackId} trackId={trackId} place={place} />;
}
