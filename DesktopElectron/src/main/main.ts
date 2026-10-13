import { app, BrowserWindow, ipcMain, screen } from "electron";
import path from "node:path";

type Page = "home" | "calendar" | "memo" | "settings";

// 페이지별 기본 창 크기를 정해 이동할 때 콘텐츠가 잘리지 않도록 합니다.
const pageSizes: Record<Page, { width: number; height: number }> = {
  home: { width: 460, height: 640 },
  calendar: { width: 976, height: 640 },
  memo: { width: 460, height: 640 },
  settings: { width: 460, height: 640 },
};

let mainWindow: BrowserWindow | null = null;
let dragStart: { pointerX: number; pointerY: number; windowX: number; windowY: number } | null = null;

// 화면 종류에 맞게 창 크기를 조정하고 작업 표시줄 영역 안에 유지합니다.
function fitWindowToPage(page: Page): void {
  if (!mainWindow || mainWindow.isDestroyed()) return;

  if (mainWindow.isMaximized()) mainWindow.unmaximize();
  const previousBounds = mainWindow.getBounds();
  const workArea = screen.getDisplayMatching(previousBounds).workArea;
  const size = pageSizes[page];
  const scale = Math.min(1, (workArea.width - 32) / size.width, (workArea.height - 48) / size.height);
  const width = Math.round(size.width * scale);
  const height = Math.round(size.height * scale);
  const centeredX = Math.round(previousBounds.x + previousBounds.width / 2 - width / 2);
  const centeredY = Math.round(previousBounds.y + previousBounds.height / 2 - height / 2);
  const x = Math.max(workArea.x, Math.min(centeredX, workArea.x + workArea.width - width));
  const y = Math.max(workArea.y, Math.min(centeredY, workArea.y + workArea.height - height));
  mainWindow.setBounds({ x, y, width, height });
}

// 보안 설정을 적용한 투명 프레임리스 창을 만들고 렌더러 화면을 불러옵니다.
function createWindow(): void {
  mainWindow = new BrowserWindow({
    width: pageSizes.home.width,
    height: pageSizes.home.height,
    minWidth: 360,
    minHeight: 280,
    show: false,
    frame: false,
    transparent: true,
    backgroundColor: "#00000000",
    resizable: true,
    title: "D - DAY Planner",
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });

  mainWindow.once("ready-to-show", () => mainWindow?.show());
  mainWindow.loadFile(path.join(__dirname, "../dist/index.html"));
  mainWindow.on("closed", () => {
    mainWindow = null;
  });
}

// 렌더러에서 요청한 페이지 전환에 맞춰 메인 창의 크기를 조정합니다.
ipcMain.on("planner:navigate", (_event, page: Page) => {
  if (page in pageSizes) fitWindowToPage(page);
});

// 최소화·최대화·닫기 버튼과 제목 영역 드래그를 메인 프로세스에서 처리합니다.
ipcMain.on("planner:minimize", () => mainWindow?.minimize());
ipcMain.on("planner:toggle-maximize", () => {
  if (!mainWindow) return;
  if (mainWindow.isMaximized()) mainWindow.unmaximize();
  else mainWindow.maximize();
});
ipcMain.on("planner:close", () => mainWindow?.close());
ipcMain.on("planner:drag-start", (_event, pointerX: number, pointerY: number) => {
  if (!mainWindow || mainWindow.isDestroyed()) return;
  const [windowX, windowY] = mainWindow.getPosition();
  dragStart = { pointerX, pointerY, windowX, windowY };
});
ipcMain.on("planner:drag-move", (_event, pointerX: number, pointerY: number) => {
  if (!mainWindow || mainWindow.isDestroyed() || !dragStart) return;
  mainWindow.setPosition(
    Math.round(dragStart.windowX + pointerX - dragStart.pointerX),
    Math.round(dragStart.windowY + pointerY - dragStart.pointerY),
  );
});
ipcMain.on("planner:drag-end", () => {
  dragStart = null;
});

// Electron 초기화가 끝난 뒤 첫 창을 열고, 플랫폼별 앱 종료·재활성화를 처리합니다.
app.whenReady().then(createWindow);

app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});

app.on("activate", () => {
  if (BrowserWindow.getAllWindows().length === 0) createWindow();
});
