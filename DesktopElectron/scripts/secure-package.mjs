import { createPackage } from "@electron/asar";
import { flipFuses, getCurrentFuseWire, FuseState, FuseV1Options, FuseVersion } from "@electron/fuses";

const [appDirectory, archive, executable] = process.argv.slice(2);
if (!appDirectory || !archive || !executable) throw new Error("Expected app directory, archive and executable");
await createPackage(appDirectory, archive);
await flipFuses(executable, {
  version: FuseVersion.V1,
  [FuseV1Options.RunAsNode]: false,
  [FuseV1Options.EnableNodeOptionsEnvironmentVariable]: false,
  [FuseV1Options.EnableNodeCliInspectArguments]: false,
  [FuseV1Options.OnlyLoadAppFromAsar]: true,
});
const fuses = await getCurrentFuseWire(executable);
for (const option of [FuseV1Options.RunAsNode, FuseV1Options.EnableNodeOptionsEnvironmentVariable, FuseV1Options.EnableNodeCliInspectArguments]) {
  if (fuses[option] !== FuseState.DISABLE) throw new Error(`Electron fuse ${option} was not disabled`);
}
if (fuses[FuseV1Options.OnlyLoadAppFromAsar] !== FuseState.ENABLE) throw new Error("Electron ASAR-only fuse was not enabled");
