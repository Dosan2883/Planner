import "./style.css";

type Page = "home" | "calendar" | "memo" | "settings";

// 각 페이지의 디자인 기준 크기이며 실제 창 크기에 맞춰 fitScene에서 배율을 계산합니다.
const sizes: Record<Page, { width: number; height: number }> = {
  home: { width: 529, height: 737 },
  calendar: { width: 1696, height: 1112 },
  memo: { width: 882, height: 1233 },
  settings: { width: 1322.5, height: 1842.5 },
};

const viewport = document.querySelector<HTMLElement>("#viewport")!;
const scene = document.querySelector<HTMLElement>("#scene")!;
const controlsOverlay = document.querySelector<HTMLElement>("#window-controls-overlay")!;
let currentPage: Page = "home";

// 정적 이미지 자산을 페이지 마크업에 넣는 HTML 문자열로 만듭니다.
function image(name: string, className = "", extension: "svg" | "png" = "svg"): string {
  return `<img class="${className}" src="./assets/${name}.${extension}" alt="" draggable="false" />`;
}

// 최소화·최대화·닫기 창 제어 버튼 마크업을 생성합니다.
function windowControlsMarkup(): string {
  return `
    <div class="window-controls" aria-label="창 제어">
      <button class="minimize-control" data-window="minimize" aria-label="최소화"><span></span></button>
      <button class="maximize-control" data-window="maximize" aria-label="최대화"></button>
      <button class="close-control" data-window="close" aria-label="닫기">
        ${image("home-close2", "close-diagonal")}
        ${image("home-close2", "close-diagonal reverse")}
      </button>
    </div>`;
}

controlsOverlay.innerHTML = `${windowControlsMarkup()}<div class="page-overlay"></div>`;
const pageOverlay = controlsOverlay.querySelector<HTMLElement>(".page-overlay")!;

// 캘린더·메모·설정 화면으로 이동하는 홈 타일을 구성합니다.
function homeMarkup(): string {
  return `
    <div class="home-page">
      <header class="home-title">D - DAY Planner</header>
      <button class="home-tile calendar-tile" data-page="calendar" aria-label="캘린더 열기">
        <span class="tile-label">캘린더</span>
        <span class="calendar-icon">${image("calendar-logo", "calendar-logo-image", "png")}</span>
      </button>
      <button class="home-tile memo-tile" data-page="memo" aria-label="메모 열기">
        <span class="tile-label">메모</span>
        <span class="memo-icon">
          ${image("home-memo-icon", "memo-paper")}
          ${image("home-memo-rule", "memo-rule rule-one")}
          ${image("home-memo-rule", "memo-rule rule-two")}
          ${image("home-memo-rule", "memo-rule rule-three")}
        </span>
      </button>
      <button class="settings-tile" data-page="settings" aria-label="설정 열기">
        <span>설정</span>
        ${image("home-gear", "settings-icon")}
      </button>
    </div>`;
}

// 샘플 날짜와 D-Day 영역이 포함된 달력 목업 화면을 구성합니다.
function calendarMarkup(): string {
  const dates = [
    "9/27", "9/28", "9/29", "9/30", "1", "2", "3",
    "4", "5", "6", "7", "8", "9", "10",
    "11", "12", "13", "14", "15", "16", "17",
    "18", "19", "20", "21", "22", "23", "24",
    "25", "26", "27", "28", "29", "30", "31",
  ];
  const rows = dates.reduce<string[]>((result, date, index) => {
    const cell = `<div class="date-cell ${date.includes("/") ? "outside-month" : ""} ${date === "7" ? "highlight-blue" : ""} ${date === "8" ? "highlight-peach" : ""}">${date}</div>`;
    const rowIndex = Math.floor(index / 7);
    result[rowIndex] = (result[rowIndex] ?? "") + cell;
    return result;
  }, []);

  return `
    <div class="calendar-page">
      <div class="month-title">
        <button class="round-button">${image("calendar-chevron-left")}</button>
        <div><strong>10월</strong><span>2026년</span></div>
        <button class="round-button">${image("calendar-chevron-right")}</button>
      </div>
      <div class="weekdays">${["일", "월", "화", "수", "목", "금", "토"].map((day) => `<span>${day}</span>`).join("")}</div>
      <div class="calendar-grid">${rows.map((row) => `<div class="week-row">${row}</div>`).join("")}</div>
      ${image("calendar-divider", "calendar-divider")}
      <div class="dday-label">D - DAY</div>
      <div class="calendar-plus">${image("calendar-plus", "calendar-plus-image")}</div>
    </div>`;
}

// 현재 정적 예시 메모 두 건을 보여 주는 메모 목업 화면을 구성합니다.
function memoMarkup(): string {
  return `
    <div class="memo-page">
      <button class="round-button memo-back" data-page="home" aria-label="홈으로 돌아가기">${image("calendar-back")}</button>
      <div class="memo-header-divider"></div>
      <h1>메모</h1>
      <span class="memo-first-date">2026년 10월 ?일 ??:??</span>
      <p class="memo-first">내용 1</p>
      ${image("memo-line", "memo-divider")}
      <span class="memo-second-date">2026년 10월 ?일 ??:??</span>
      <p class="memo-second">내용 2</p>
      ${image("memo-plus", "memo-plus")}
    </div>`;
}

// 화면·캘린더·메모·동기화 등 설정 목업 섹션과 카테고리 메뉴를 구성합니다.
function settingsMarkup(): string {
  const toggle = (enabled: boolean) => image(`settings-toggle-${enabled ? "on" : "off"}`, "settings-toggle");
  const row = (label: string, value: string, hasChevron = false) => `
    <div class="settings-row ${hasChevron || label === "마지막 동기화" || label === "앱 버전" ? "compact" : ""}">
      <span>${label}</span><span class="settings-value">${value}${hasChevron ? image("settings-chevron-right", "settings-chevron") : ""}</span>
    </div>`;
  const toggleRow = (label: string, enabled: boolean) => `
    <div class="settings-row"><span>${label}</span>${toggle(enabled)}</div>`;
  const section = (id: string, title: string, content: string) => `
    <section class="settings-section" data-settings-section="${id}"><h2>${title}</h2><div class="settings-card">${content}</div></section>`;
  const action = (label: string, variant = "") => `<button class="settings-action ${variant}">${label}</button>`;

  return `
    <div class="settings-page">
      <button class="round-button settings-back" data-page="home" aria-label="홈으로 돌아가기">${image("calendar-back")}</button>
      <div class="settings-header-divider"></div>
      <button type="button" class="settings-category-trigger" aria-label="카테고리 표시"></button>
      <nav class="settings-sidebar" aria-label="설정 카테고리">
        <h2>카테고리</h2>
        <button type="button" class="settings-category active" data-settings-target="screen">화면</button>
        <button type="button" class="settings-category" data-settings-target="dday">D-DAY / 캘린더</button>
        <button type="button" class="settings-category" data-settings-target="memo">메모</button>
        <button type="button" class="settings-category" data-settings-target="sync">동기화</button>
        <button type="button" class="settings-category" data-settings-target="device">기기 관리</button>
        <button type="button" class="settings-category" data-settings-target="data">데이터</button>
        <button type="button" class="settings-category" data-settings-target="other">기타</button>
      </nav>
      <main class="settings-content">
        <h1>설정</h1>
        ${section("screen", "화면", `${toggleRow("다크 모드", true)}<div class="settings-divider"></div>${toggleRow("시스템 테마 사용", false)}`)}
        ${section("dday", "D-DAY / 캘린더", `${row("주 시작 요일", "일요일", true)}<div class="settings-divider"></div>${toggleRow("지난 D-DAY 표시", true)}<div class="settings-divider"></div>${toggleRow("D-DAY 알림", true)}`)}
        ${section("memo", "메모", `${toggleRow("자동 저장", true)}<div class="settings-divider"></div>${toggleRow("삭제 전 확인", true)}`)}
        ${section("sync", "동기화", `${toggleRow("자동 동기화", true)}<div class="settings-divider"></div>${toggleRow("Wi-Fi에서만 동기화", false)}<div class="settings-divider"></div>${row("마지막 동기화", "2026.10.07 15:20")}<div class="settings-actions">${action("지금 동기화")}</div>`)}
        ${section("device", "기기 관리", `${row("연결된 기기", "2대", true)}<div class="settings-actions">${action("새 기기 연결")}${action("QR 코드 생성")}</div>`)}
        ${section("data", "데이터", `<div class="settings-actions vertical">${action("데이터 백업")}${action("데이터 복원")}${action("전체 데이터 초기화", "danger")}</div>`)}
        ${section("other", "기타", `${row("앱 버전", "1.0.0")}<div class="settings-actions">${action("개발자 문의")}</div>`)}
      </main>
    </div>`;
}

// 화면별 마크업을 교체하고 이동·설정 탐색 이벤트와 창 크기 변경을 연결합니다.
function render(page: Page): void {
  currentPage = page;
  const { width, height } = sizes[page];
  scene.style.width = `${width}px`;
  scene.style.height = `${height}px`;
  scene.className = `scene ${page}-scene`;
  scene.innerHTML = page === "home" ? homeMarkup() : page === "calendar" ? calendarMarkup() : page === "memo" ? memoMarkup() : settingsMarkup();
  void scene.offsetWidth;
  scene.classList.add("page-enter");
  pageOverlay.innerHTML = page === "calendar" ? `
    <div class="calendar-overlay" style="--calendar-scale: ${Math.min(viewport.clientHeight / height, 1)}">
      <button class="round-button calendar-back-pinned" data-page="home" aria-label="홈으로 돌아가기">${image("calendar-back")}</button>
    </div>` : "";
  const pageButtons = [...scene.querySelectorAll<HTMLButtonElement>("button[data-page]"), ...pageOverlay.querySelectorAll<HTMLButtonElement>("button[data-page]")];
  pageButtons.forEach((button) => {
    const destination = button.dataset.page as Page | undefined;
    if (destination && destination in sizes) button.addEventListener("click", () => render(destination));
  });
  if (page === "settings") {
    const settingsContent = scene.querySelector<HTMLElement>(".settings-content");
    const categoryButtons = [...scene.querySelectorAll<HTMLButtonElement>("[data-settings-target]")];
    const sections = [...scene.querySelectorAll<HTMLElement>("[data-settings-section]")];
    // 현재 보이는 설정 영역에 맞춰 왼쪽 카테고리의 선택 표시를 바꿉니다.
    const activateCategory = (id: string) => {
      categoryButtons.forEach((button) => button.classList.toggle("active", button.dataset.settingsTarget === id));
    };

    categoryButtons.forEach((button) => {
      button.addEventListener("click", () => {
        const id = button.dataset.settingsTarget;
        const target = sections.find((section) => section.dataset.settingsSection === id);
        if (!settingsContent || !id || !target) return;
        activateCategory(id);
        settingsContent.scrollTo({
          top: target.offsetTop - settingsContent.offsetTop,
          behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth",
        });
      });
    });

    settingsContent?.addEventListener("scroll", () => {
      const section = [...sections].reverse().find((item) =>
        item.offsetTop - settingsContent.offsetTop <= settingsContent.scrollTop + 24,
      );
      if (section?.dataset.settingsSection) activateCategory(section.dataset.settingsSection);
    });
  }
  viewport.classList.toggle("calendar-viewport", page === "calendar");
  viewport.classList.toggle("settings-viewport", page === "settings");
  fitScene();
  window.plannerWindow.navigate(page);
}

// 창 크기에 맞춰 일반 페이지, 넓은 달력, 세로 설정 화면을 각각 배율 조정합니다.
function fitScene(): void {
  const { width, height } = sizes[currentPage];
  if (currentPage === "settings") {
    const scale = Math.min(viewport.clientWidth / width, viewport.clientHeight / height);
    scene.style.position = "relative";
    scene.style.left = "0";
    scene.style.top = "0";
    scene.style.marginLeft = "0";
    scene.style.width = `${width * scale}px`;
    scene.style.height = `${height * scale}px`;
    scene.style.transform = "none";
    const settings = scene.querySelector<HTMLElement>(".settings-page");
    if (settings) {
      settings.style.width = `${width}px`;
      settings.style.height = `${height}px`;
      settings.style.transform = `scale(${scale})`;
      settings.style.transformOrigin = "top left";
    }
    viewport.scrollTop = 0;
    viewport.scrollLeft = 0;
    return;
  }

  if (currentPage === "calendar") {
    const scale = Math.min(viewport.clientHeight / height, 1);
    const renderedWidth = width * scale;
    scene.style.position = "relative";
    scene.style.left = "0";
    scene.style.top = "0";
    scene.style.marginLeft = `${Math.max(0, (viewport.clientWidth - renderedWidth) / 2)}px`;
    scene.style.width = `${renderedWidth}px`;
    scene.style.height = `${height * scale}px`;
    scene.style.transform = "none";
    const calendar = scene.querySelector<HTMLElement>(".calendar-page");
    if (calendar) calendar.style.transform = `scale(${scale})`;
    controlsOverlay.querySelector<HTMLElement>(".calendar-overlay")?.style.setProperty("--calendar-scale", `${scale}`);
    viewport.scrollLeft = Math.max(0, (renderedWidth - viewport.clientWidth) / 2);
    return;
  }

  scene.style.position = "absolute";
  scene.style.left = "50%";
  scene.style.top = "50%";
  scene.style.marginLeft = "0";
  const scale = Math.min(viewport.clientWidth / width, viewport.clientHeight / height);
  scene.style.transform = `translate(-50%, -50%) scale(${scale})`;
  scene.style.width = `${width}px`;
  scene.style.height = `${height}px`;
  viewport.scrollLeft = 0;
}

// 창 제어 버튼 입력을 preload가 제공한 안전한 IPC 함수로 전달합니다.
document.body.addEventListener("click", (event) => {
  const target = event.target;
  if (!(target instanceof Element)) return;

  const control = target.closest<HTMLElement>("[data-window]")?.dataset.window;
  if (control === "minimize") window.plannerWindow.minimize();
  if (control === "maximize") window.plannerWindow.toggleMaximize();
  if (control === "close") window.plannerWindow.close();
});

// 달력 화면에서 세로 휠 입력을 가로 스크롤로 바꿉니다.
viewport.addEventListener("wheel", (event) => {
  if (currentPage !== "calendar" || Math.abs(event.deltaY) <= Math.abs(event.deltaX)) return;
  viewport.scrollLeft += event.deltaY;
  event.preventDefault();
}, { passive: false });

// 상단 비버튼 영역을 드래그해 프레임리스 앱 창을 이동합니다.
let draggingPointer: number | null = null;
viewport.addEventListener("pointerdown", (event) => {
  if (event.button !== 0 || event.clientY > 96) return;
  if (event.target instanceof Element && event.target.closest("button")) return;

  draggingPointer = event.pointerId;
  viewport.setPointerCapture(event.pointerId);
  window.plannerWindow.startWindowDrag(event.screenX, event.screenY);
});

viewport.addEventListener("pointermove", (event) => {
  if (draggingPointer === event.pointerId) {
    window.plannerWindow.moveWindowDrag(event.screenX, event.screenY);
  }
});

// 포인터를 놓거나 취소했을 때 창 이동과 포인터 캡처를 정리합니다.
function stopWindowDrag(event: PointerEvent): void {
  if (draggingPointer !== event.pointerId) return;
  draggingPointer = null;
  window.plannerWindow.endWindowDrag();
  if (viewport.hasPointerCapture(event.pointerId)) viewport.releasePointerCapture(event.pointerId);
}

viewport.addEventListener("pointerup", stopWindowDrag);
viewport.addEventListener("pointercancel", stopWindowDrag);

window.addEventListener("resize", fitScene);
window.addEventListener("keydown", (event) => {
  if (event.key === "Escape" && currentPage !== "home") render("home");
});

render("home");
