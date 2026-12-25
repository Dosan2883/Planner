import type { PlannerBridge } from "../shared/bridge";

declare global {
  interface Window {
    plannerWindow: PlannerBridge;
  }
}
