import { contextBridge, ipcRenderer } from "electron";

// 필요한 창 제어만 제한적으로 노출하고 Node/Electron 객체는 렌더러에서 숨깁니다.
contextBridge.exposeInMainWorld("plannerWindow", {
  navigate: (page: "home" | "calendar" | "memo" | "settings") => ipcRenderer.send("planner:navigate", page),
  minimize: () => ipcRenderer.send("planner:minimize"),
  toggleMaximize: () => ipcRenderer.send("planner:toggle-maximize"),
  close: () => ipcRenderer.send("planner:close"),
  startWindowDrag: (screenX: number, screenY: number) => ipcRenderer.send("planner:drag-start", screenX, screenY),
  moveWindowDrag: (screenX: number, screenY: number) => ipcRenderer.send("planner:drag-move", screenX, screenY),
  endWindowDrag: () => ipcRenderer.send("planner:drag-end"),
});
