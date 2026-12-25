export function element<K extends keyof HTMLElementTagNameMap>(tag: K, text = "", className = ""): HTMLElementTagNameMap[K] {
  const node = document.createElement(tag);
  node.textContent = text;
  node.className = className;
  return node;
}

export function button(text: string, action: () => void, className = ""): HTMLButtonElement {
  const node = element("button", text, className);
  node.type = "button";
  node.addEventListener("click", action);
  return node;
}

export function confirmAction(parent: HTMLElement, message: string, action: string): Promise<boolean> {
  const dialog = element("dialog", "", "planner-dialog");
  dialog.setAttribute("aria-label", action);
  dialog.append(element("p", message), button("취소", () => dialog.close("cancel")),
    button(action, () => dialog.close("yes"), "primary-action"));
  parent.append(dialog);
  return new Promise(resolve => {
    dialog.addEventListener("close", () => {
      dialog.remove();
      resolve(dialog.returnValue === "yes");
    }, { once: true });
    dialog.showModal();
  });
}

export function dateKey(date: Date): string {
  const year = String(date.getFullYear()).padStart(4, "0");
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return [year, month, day].join("-");
}

export function localDate(key: string): Date {
  const [year, month, day] = key.split("-").map(Number);
  const date = new Date(0);
  date.setFullYear(year, month - 1, day);
  date.setHours(0, 0, 0, 0);
  return date;
}
export const dateAndTime = (timestamp: string) => new Date(timestamp).toLocaleString("ko-KR");
export const labelForNote = (text: string) => text.split(/\r?\n/)[0].trim() || "제목 없는 메모";

export type ImageMarkup = (name: string, className?: string) => string;
