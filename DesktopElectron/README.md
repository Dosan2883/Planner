# Planner Desktop (Electron + TypeScript)

The desktop-only frontend is implemented with Electron, TypeScript, and Vite. It opens on Home and switches to the October 2026 Calendar or Memo screen. The prototype screens are static; Home navigation, the back buttons, Escape-to-Home, and window controls are enabled.

From this directory in PowerShell:

```powershell
npm install
npm start
```

`npm start` type-checks and builds the renderer and Electron process before opening the desktop app. Android remains separate and unchanged.
