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
    update: (id, text, version) => ipcRenderer.invoke("planner:notes:update", id, text, version),
    remove: (id, version) => ipcRenderer.invoke("planner:notes:remove", id, version),
  },
  todos: {
    list: date => ipcRenderer.invoke("planner:todos:list", date),
    create: (input, key) => ipcRenderer.invoke("planner:todos:create", input, key),
    update: (id, input, version) => ipcRenderer.invoke("planner:todos:update", id, input, version),
    complete: (id, completed, version) => ipcRenderer.invoke("planner:todos:complete", id, completed, version),
    remove: (id, version) => ipcRenderer.invoke("planner:todos:remove", id, version),
    addSubtask: (id, input, key) => ipcRenderer.invoke("planner:todos:add-subtask", id, input, key),
    completeSubtask: (id, subtaskId, completed, version) => ipcRenderer.invoke("planner:todos:complete-subtask", id, subtaskId, completed, version),
    removeSubtask: (id, subtaskId, version) => ipcRenderer.invoke("planner:todos:remove-subtask", id, subtaskId, version),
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
  devices: {
    run: action => ipcRenderer.invoke("planner:devices:run", action),
    onChange: listener => subscribe("planner:devices:change", listener),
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
