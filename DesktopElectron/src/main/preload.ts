import { contextBridge, ipcRenderer, type IpcRendererEvent } from "electron";
import type { PlannerBridge } from "../shared/bridge";

function subscribe<T>(channel: string, listener: (value: T) => void): () => void {
  const handler = (_event: IpcRendererEvent, value: T) => listener(value);
  ipcRenderer.on(channel, handler);
  return () => { ipcRenderer.removeListener(channel, handler); };
}

const bridge: PlannerBridge = {
  notes: {
    list: () => ipcRenderer.invoke("planner:notes:list"),
    create: (text, requestId) => ipcRenderer.invoke("planner:notes:create", text, requestId),
    update: (id, text) => ipcRenderer.invoke("planner:notes:update", id, text),
    remove: id => ipcRenderer.invoke("planner:notes:remove", id),
  },
  todos: {
    list: date => ipcRenderer.invoke("planner:todos:list", date),
    create: input => ipcRenderer.invoke("planner:todos:create", input),
    update: (id, input) => ipcRenderer.invoke("planner:todos:update", id, input),
    complete: (id, completed) => ipcRenderer.invoke("planner:todos:complete", id, completed),
    remove: id => ipcRenderer.invoke("planner:todos:remove", id),
    addSubtask: (id, input) => ipcRenderer.invoke("planner:todos:add-subtask", id, input),
    completeSubtask: (id, subtaskId, completed) => ipcRenderer.invoke("planner:todos:complete-subtask", id, subtaskId, completed),
    removeSubtask: (id, subtaskId) => ipcRenderer.invoke("planner:todos:remove-subtask", id, subtaskId),
  },
  settings: {
    get: () => ipcRenderer.invoke("planner:settings:get"),
    update: patch => ipcRenderer.invoke("planner:settings:update", patch),
    onChange: listener => subscribe("planner:settings:change", listener),
  },
  sync: {
    test: address => ipcRenderer.invoke("planner:sync:test", address),
    run: () => ipcRenderer.invoke("planner:sync:run"),
    onUpdate: listener => subscribe("planner:sync:update", listener),
    downloadServer: () => ipcRenderer.invoke("planner:sync:download"),
  },
  onDataChange: listener => subscribe("planner:data:change", listener),
  navigate: page => ipcRenderer.send("planner:navigate", page),
  minimize: () => ipcRenderer.send("planner:minimize"),
  toggleMaximize: () => ipcRenderer.send("planner:toggle-maximize"),
  close: () => ipcRenderer.send("planner:close"),
  startWindowDrag: (screenX, screenY) => ipcRenderer.send("planner:drag-start", screenX, screenY),
  moveWindowDrag: (screenX, screenY) => ipcRenderer.send("planner:drag-move", screenX, screenY),
  endWindowDrag: () => ipcRenderer.send("planner:drag-end"),
};

contextBridge.exposeInMainWorld("plannerWindow", bridge);
