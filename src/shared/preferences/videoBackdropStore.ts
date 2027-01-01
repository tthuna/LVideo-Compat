import { create } from "zustand";
import { persist, createJSONStorage } from "zustand/middleware";
import { debouncedStorage } from "@/shared/utils/storage";

export type VideoBackdropPlace = "page" | "fullscreen";

export const MAX_VIDEO_BLUR = 40;
const DEFAULT_BLUR: Record<VideoBackdropPlace, number> = {
  page: 8,
  fullscreen: 0,
};

interface VideoBackdropState {
  blur: Record<VideoBackdropPlace, number>;
  setBlur: (place: VideoBackdropPlace, blur: number) => void;
}

export const useVideoBackdropStore = create<VideoBackdropState>()(
  persist(
    (set) => ({
      blur: DEFAULT_BLUR,
      setBlur: (place, blur) =>
        set((state) => ({ blur: { ...state.blur, [place]: blur } })),
    }),
    {
      name: "liner_video_backdrop_v1",
      storage: createJSONStorage(() => debouncedStorage),
      partialize: (state) => ({ blur: state.blur }),
    },
  ),
);
