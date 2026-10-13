export {};

// 렌더러에서 사용할 수 있도록 preload가 공개한 창 제어 API 타입을 선언합니다.
declare global {
  interface Window {
    plannerWindow: {
      navigate: (page: "home" | "calendar" | "memo" | "settings") => void;
      minimize: () => void;
      toggleMaximize: () => void;
      close: () => void;
      startWindowDrag: (screenX: number, screenY: number) => void;
      moveWindowDrag: (screenX: number, screenY: number) => void;
      endWindowDrag: () => void;
    };
  }
}
