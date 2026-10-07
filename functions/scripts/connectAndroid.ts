/**
 * Forwards the Auth, Functions, Firestore and Storage emulator ports to every connected Android device or
 * emulator, so debug builds reach them at 127.0.0.1 (see the root README). Needed again
 * whenever the device restarts or Android Studio restarts adb. Never fails the caller:
 * with no device attached it just says so.
 */
import { execFileSync } from "node:child_process";
import { existsSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const PORTS = [9099, 5001, 8080, 9199];

function findAdb(): string | undefined {
  const exe = process.platform === "win32" ? "adb.exe" : "adb";
  const sdkRoots = [
    process.env.ANDROID_HOME,
    process.env.ANDROID_SDK_ROOT,
    process.env.LOCALAPPDATA && join(process.env.LOCALAPPDATA, "Android", "Sdk"),
    join(homedir(), "Library", "Android", "sdk"),
    join(homedir(), "Android", "Sdk"),
  ];
  for (const root of sdkRoots) {
    if (root && existsSync(join(root, "platform-tools", exe))) return join(root, "platform-tools", exe);
  }
  return undefined;
}

function devices(adb: string): string[] {
  return execFileSync(adb, ["devices"], { encoding: "utf8" })
    .split(/\r?\n/)
    .slice(1)
    .map((line) => line.split(/\s+/))
    .filter(([serial, state]) => serial && state === "device")
    .map(([serial]) => serial);
}

function main(): void {
  const adb = findAdb();
  if (!adb) {
    console.log("Android: adb not found (set ANDROID_HOME). Skipping port forwarding.");
    return;
  }
  const serials = devices(adb);
  if (serials.length === 0) {
    console.log("Android: no emulator or device connected. Start one, then run `npm run android`.");
    return;
  }
  for (const serial of serials) {
    for (const port of PORTS) {
      execFileSync(adb, ["-s", serial, "reverse", `tcp:${port}`, `tcp:${port}`]);
    }
    console.log(`Android: ${serial} can reach the emulators (ports ${PORTS.join(", ")}).`);
  }
}

try {
  main();
} catch (error) {
  console.log(`Android: port forwarding failed (${error instanceof Error ? error.message : "unknown error"}).`);
}
