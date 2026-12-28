const fs = require("node:fs");
const { useAngleVulkan } = require("./gpu-policy.cjs");
const { remoteFieldUrl, isRemoteFieldUrl, configureRemoteSession } = require("./remote-field.cjs");
const { discoverRemoteFields } = require("./field-discovery.cjs");
const tabPanes = require("./tab-panes.cjs");
const path = require("node:path");
const { pathToFileURL } = require("node:url");
const {
  app,
  BrowserWindow,
  Menu,
  WebContentsView,
  ipcMain,
  screen,
  session,
  systemPreferences,
  dialog,
} = require("electron");

const APP_NAME = "Field4";
const APP_USER_MODEL_ID = "com.field4.desktop";
const APP_ICON_ICO = path.join(__dirname, "Field4.ico");
const APP_ICON_1024 = path.join(__dirname, "icon-1024.png");
const TAB_STRIP_PRELOAD = path.join(__dirname, "tabstrip-preload.js");
const FIELD_PRELOAD = path.join(__dirname, "field-preload.js");
// Chromium's generic `monospace` is Courier on macOS. It shows wherever a page names no font (a bare
// <textarea>, <pre>, <code>) or a stack falls through to `monospace` before Iosevka Web has loaded.
// Point the generic at a real coding font for every page, iframe included, in a Field tab.
const FIELD_DEFAULT_FONT_FAMILY = {
  monospace:
    process.platform === "darwin" ? "Menlo" : process.platform === "win32" ? "Consolas" : "DejaVu Sans Mono",
};
const TAB_STRIP_HEIGHT = 44;
// The bottom of the strip that the pages run up under: the band below a showing tab is the page
// itself, seen through the strip, so the tab joins its page (createTabStripMarkup's `joined`).
const TAB_STRIP_JOIN = 8;
const TAB_STRIP_REVEAL_ZONE_HEIGHT = 6;
const TAB_TRAFFIC_LIGHT_INSET = process.platform === "darwin" ? 88 : 12;
const TAB_WINDOW_CONTROL_INSET = process.platform === "win32" ? 150 : 12;
const NAV_BACK_TITLE =
  process.platform === "darwin" ? "Back (⌘[)" : "Back (Alt+Left)";
const NAV_FORWARD_TITLE =
  process.platform === "darwin" ? "Forward (⌘])" : "Forward (Alt+Right)";
const SHELL_BACKGROUND = "#000000";
const TAB_STRIP_BACKGROUND = "#2a2b2f";
// Welcome and the documentation paint their own #141414 page; their view matches it so the shell's
// black never shows behind them while they load.
const OWN_PAGE_BACKGROUND = "rgb(20, 20, 20)";
const ZOOM_LEVEL_STEP = 0.5;
const MIN_ZOOM_LEVEL = -8;
const MAX_ZOOM_LEVEL = 8;
// History screenshot budget -- see screenshotPayload(). Downscale to logical (non-retina) pixels,
// capped, and encode JPEG: the work runs on the input-routing thread, so it must stay cheap.
const HISTORY_SHOT_MAX_WIDTH = 1600;
const HISTORY_SHOT_JPEG_QUALITY = 70;
const HISTORY_SHOT_RESIZE_QUALITY = "good";
const TAB_STRIP_ASSET_BASE_URL = pathToFileURL(
  path.join(__dirname, "..", "public") + path.sep,
).toString();
const WITH_DEVTOOLS = ["1", "true", "yes", "on"].includes(
  String(process.env.WITH_DEVTOOLS || "").toLowerCase(),
);
const LOG_GPU_STATUS =
  process.platform === "linux" ||
  ["1", "true", "yes", "on"].includes(
    String(process.env.FIELD_ELECTRON_LOG_GPU || "").toLowerCase(),
  );

const DIAGNOSTIC_LOG_RETENTION = 20;
const diagnosticStartedAt = Date.now();
let diagnosticLogPath = null;
let diagnosticLogStream = null;


// AI4 push-to-talk (voiceInput.js). macOS only grants the microphone to an app that asks, and a
// page's getUserMedia alone reports a refusal as a bare "Permission denied". Asking here shows the
// system prompt the first time and lets the page say where to re-enable it after a "no".
async function onMicrophoneAccess() {
  if (process.platform !== "darwin") return "granted";
  let status = systemPreferences.getMediaAccessStatus("microphone");
  if (status === "not-determined") {
    await systemPreferences.askForMediaAccess("microphone");
    status = systemPreferences.getMediaAccessStatus("microphone");
  }
  diagnosticLog("microphone-access", { status });
  return status;
}
function diagnosticError(error) {
  if (!error) return null;
  return {
    name: error.name || "Error",
    message: error.message || String(error),
    stack: error.stack || null,
  };
}

function initializeDiagnosticLog() {
  try {
    const directory = path.join(app.getPath("userData"), "diagnostics");
    fs.mkdirSync(directory, { recursive: true });
    const stamp = new Date().toISOString().replace(/[:.]/g, "-");
    diagnosticLogPath = path.join(
      directory,
      `field4-desktop-${stamp}-${process.pid}.jsonl`,
    );
    fs.writeFileSync(diagnosticLogPath, "", "utf8");
    diagnosticLogStream = fs.createWriteStream(diagnosticLogPath, {
      flags: "a",
      encoding: "utf8",
    });
    diagnosticLogStream.on("error", (error) => {
      console.warn("[electron,diagnostic] diagnostic stream failed", error);
      diagnosticLogStream = null;
    });

    const oldLogs = fs
      .readdirSync(directory)
      .filter(
        (name) => name.startsWith("field4-desktop-") && name.endsWith(".jsonl"),
      )
      .map((name) => ({ name, path: path.join(directory, name) }))
      .sort((a, b) => b.name.localeCompare(a.name));
    oldLogs.slice(DIAGNOSTIC_LOG_RETENTION).forEach((entry) => {
      try {
        fs.unlinkSync(entry.path);
      } catch (_) {
        // Diagnostics must never interfere with startup.
      }
    });

    console.log(`[electron,diagnostic] writing ${diagnosticLogPath}`);
    diagnosticLog("desktop-start", {
      argv: process.argv.slice(1),
      platform: process.platform,
      electron: process.versions.electron,
      chrome: process.versions.chrome,
      node: process.versions.node,
    });
  } catch (error) {
    diagnosticLogPath = null;
    diagnosticLogStream = null;
    console.warn("[electron,diagnostic] diagnostics disabled", error);
  }
}

function diagnosticLog(event, details = {}) {
  if (!diagnosticLogStream) return;
  const record = {
    timestamp: new Date().toISOString(),
    elapsedMs: Date.now() - diagnosticStartedAt,
    pid: process.pid,
    event,
    details,
  };
  try {
    diagnosticLogStream.write(`${JSON.stringify(record)}\n`);
  } catch (error) {
    console.warn("[electron,diagnostic] could not queue diagnostic record", error);
  }
}

// Electron's default handler for an uncaught main-process error is a modal NSAlert
// ("A JavaScript error occurred in the main process"). A modal run loop stops Chromium
// servicing browser-process tasks, so every tab freezes mid-load — a newly opened tab
// commits its navigation and then renders black forever. Worse, the dialog is a small
// window that readily hides behind the main window or sits on another Space, so the app
// looks hung for no reason and only a restart clears it. Log and keep running instead:
// a broken tab is recoverable, a frozen browser process is not.
process.on("uncaughtException", (error) => {
  console.error("[electron,uncaught] main-process exception", error);
  diagnosticLog("main-process-uncaught-exception", {
    error: diagnosticError(error),
  });
});
process.on("unhandledRejection", (reason) => {
  console.error("[electron,uncaught] unhandled rejection", reason);
  diagnosticLog("main-process-unhandled-rejection", {
    error: diagnosticError(
      reason instanceof Error ? reason : new Error(String(reason)),
    ),
  });
});

app.setName(APP_NAME);
// A capture Electron (afield.tools.docs.ElectronCaptureBrowser) gets its own profile, so the user's
// per-host zoom, cookies and window state never reach a docs capture, and their running Field4 app
// keeps its profile to itself.
if (process.env.FIELD_ELECTRON_USER_DATA) {
  app.setPath("userData", process.env.FIELD_ELECTRON_USER_DATA);
}
if (process.platform === "win32") {
  app.setAppUserModelId(APP_USER_MODEL_ID);
}
process.title = APP_NAME;

function appendChromiumSwitchIfMissing(name, value) {
  if (!app.commandLine.hasSwitch(name)) {
    app.commandLine.appendSwitch(name, value);
  }
}

// Chromium keeps one --enable-features list; add to it rather than replacing what is there.
function enableChromiumFeature(feature) {
  const current = app.commandLine.hasSwitch("enable-features")
    ? app.commandLine.getSwitchValue("enable-features").split(",").filter(Boolean)
    : [];
  if (!current.includes(feature)) {
    app.commandLine.appendSwitch("enable-features", [...current, feature].join(","));
  }
}

// SharedArrayBuffer for every Field page, without cross-origin isolation. Threaded WebAssembly
// (Patchy's Qt build) needs it, and the only other way to get it is COOP/COEP headers on the
// whole Field page, which block every cross-origin iframe in every output area. Pages in an
// external browser still need AFIELD_CROSS_ORIGIN_ISOLATION=1 on the server for it.
enableChromiumFeature("SharedArrayBuffer");

function installChromiumGpuSwitches() {
  if (process.env.FIELD_ELECTRON_SOFTWARE_GPU === "1") {
    console.log("[electron,gpu] software GPU mode requested by FIELD_ELECTRON_SOFTWARE_GPU=1");
    return;
  }

  if (process.platform !== "linux") return;

  appendChromiumSwitchIfMissing("ozone-platform-hint", "auto");
  // The desktop must work on mixed GPUs and ordinary drivers. Let Chromium select its backend.
  // The offscreen browser-texture producer configures its own accelerated switches separately.
  if (!shouldUseAngleVulkan()) return;
  enableChromiumFeature("Vulkan");
  appendChromiumSwitchIfMissing("use-angle", "vulkan");
}

function shouldUseAngleVulkan() {
  return useAngleVulkan(process.platform, process.env.FIELD_ELECTRON_ANGLE_VULKAN);
}

installChromiumGpuSwitches();

function installLinuxFractionalGlyphPositioning() {
  if (process.platform !== "linux") return;
  if (process.env.FIELD_ELECTRON_FRACTIONAL_GLYPHS !== "1") return;

  // Chromium only enables subpixel glyph positioning above a 1x device scale.
  // Crossing that threshold by 0.1% preserves the visible 1x UI scale while
  // preventing monospaced advances from snapping to whole CSS pixels.
  appendChromiumSwitchIfMissing("force-device-scale-factor", "1.001");
}

installLinuxFractionalGlyphPositioning();

function logChromiumGpuSwitches() {
  const names = [
    "ignore-gpu-blocklist",
    "disable-gpu-process-crash-limit",
    "enable-gpu-rasterization",
    "enable-zero-copy",
    "enable-features",
    "use-angle",
    "ozone-platform-hint",
    "force-device-scale-factor",
    "disable-gpu",
    "disable-software-rasterizer",
  ];
  const switches = Object.fromEntries(
    names.map((name) => [
      name,
      app.commandLine.hasSwitch(name) ? app.commandLine.getSwitchValue(name) || true : false,
    ]),
  );
  console.log("[electron,gpu] requested switches", switches);
}

function appIconPath() {
  if (process.platform === "win32" && fs.existsSync(APP_ICON_ICO)) {
    return APP_ICON_ICO;
  }
  if (fs.existsSync(APP_ICON_1024)) {
    return APP_ICON_1024;
  }
  return undefined;
}

function normalizeUrl(target, base) {
  try {
    return new URL(String(target), base).toString();
  } catch (_) {
    return String(target || "");
  }
}

function filenameFromUrl(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    const file = parsed.searchParams.get("file");
    if (file && file.trim()) return file.trim();

    const pathname = parsed.pathname.replace(/\/+$/, "");
    if (pathname.endsWith("/welcome")) return "Welcome";
    if (isDocsUrl(rawUrl)) return "Documentation";
    if (pathname.endsWith("/dir")) return "Directory";
    if (pathname.endsWith("/code-use")) return "Code Use";
    if (pathname.endsWith("/index.html")) return "document";
    if (pathname.endsWith("/docs-pass.html")) return "Docs Pass";
    if (pathname.endsWith("/refactor-pass.html")) return "Refactoring";
    // Any other Field page (/history.html, /logs.html, ...) is named by its file, not the host.
    const page = pathname.match(/\/([^/]+)\.html$/);
    if (page) return page[1].charAt(0).toUpperCase() + page[1].slice(1);
    if (parsed.hostname) return parsed.hostname;
  } catch (_) {
    // Ignore invalid URLs and fall back below.
  }
  return "Welcome";
}

// A utility tab is any Field page that is not a document (welcome, terminal, docs pass, ...).
function isUtilityUrl(rawUrl) {
  return documentKeyFromUrl(rawUrl) === null;
}

function documentKeyFromUrl(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    const file = parsed.searchParams.get("file");
    if (!file || !file.trim()) return null;
    return `${parsed.origin}\u0000${file.trim()}`;
  } catch (_) {
    return null;
  }
}

function isWelcomeUrl(rawUrl) {
  try {
    return new URL(rawUrl).pathname.replace(/\/+$/, "").endsWith("/welcome");
  } catch (_) {
    return false;
  }
}

// `/field-docs/` is Field's mirror of the docs site; `/field4/` is the site itself.
function isDocsUrl(rawUrl) {
  try {
    return /\/(field-docs|field4)(\/|$)/.test(new URL(rawUrl).pathname.replace(/\/+$/, ""));
  } catch (_) {
    return false;
  }
}

function paintsOwnBackground(rawUrl) {
  return isWelcomeUrl(rawUrl) || isDocsUrl(rawUrl);
}

function titleForUrl(rawUrl) {
  return `${APP_NAME} — ${filenameFromUrl(rawUrl)}`;
}

function setViewBackground(view, color = SHELL_BACKGROUND) {
  if (!view || typeof view.setBackgroundColor !== "function") return;
  view.setBackgroundColor(color);
}

function colorForUrl(rawUrl) {
  return paintsOwnBackground(rawUrl) ? OWN_PAGE_BACKGROUND : SHELL_BACKGROUND;
}

function displayScaleFactor(win) {
  try {
    return screen.getDisplayMatching(win.getBounds()).scaleFactor || 1;
  } catch (_) {
    return 1;
  }
}

function installPageBackgroundGuard(tab) {
  const webContents = tab?.view?.webContents;
  if (!webContents) return;
  const insert = () => {
    if (webContents.isDestroyed()) return;
    if (paintsOwnBackground(webContents.getURL() || tab.url)) return;
    webContents
      .insertCSS(
        `
      html,
      body {
        background-color: ${SHELL_BACKGROUND} !important;
      }
    `,
      )
      .catch(() => {});
  };
  webContents.on("dom-ready", insert);
}

function createTabStripMarkup({ join = TAB_STRIP_JOIN } = {}) {
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="color-scheme" content="dark">
  <style>
    @font-face {
      font-family: "Iosevka Web";
      font-display: block;
      font-style: normal;
      font-stretch: semi-condensed;
      font-weight: 300;
      src: url("woff2/iosevka-semicondensedlight.woff2") format("woff2");
    }

    :root {
      --traffic-inset: ${TAB_TRAFFIC_LIGHT_INSET}px;
      --window-control-inset: ${TAB_WINDOW_CONTROL_INSET}px;
      --bg: #2a2b2f;
      --tab-bg: #1d1f23;
      --tab-hover-bg: #222428;
      --tab-active-bg: rgb(20, 20, 20);
      --tab-separator: #3b3d43;
      --tab-bottom-corner: 5px;
      --control-bg: #1d1f23;
      --text: rgba(242, 242, 242, 0.94);
      --text-soft: rgba(173, 173, 173, 0.88);
    }

    * {
      box-sizing: border-box;
      font-family: "Iosevka Web", "Iosevka", "Iosevka Term", "Iosevka Nerd Font", monospace;
      font-feature-settings: "dlig" 1, "TXTR" 1;
      font-stretch: semi-condensed;
      font-weight: 300;
      letter-spacing: 0;
    }

    /* The page is transparent below the strip: while a tab is dragged the view grows to cover the
       window (so the drag keeps the pointer however fast it moves) and draws the drop zones there. */
    html, body {
      margin: 0;
      width: 100%;
      height: 100%;
      overflow: hidden;
      background: transparent;
      color: var(--text);
      user-select: none;
    }

    #tabstrip {
      position: relative;
      height: ${TAB_STRIP_HEIGHT}px;
      display: flex;
      align-items: center;
      gap: 0;
      padding: 7px var(--window-control-inset) 0 var(--traffic-inset);
      -webkit-app-region: drag;
    }

    /* The strip's colour is a layer of its own, so it can have holes. Joined, its bottom band is cut
       away under each showing tab (--holes, set by markHoles()) and the page, which runs up under the
       strip, shows through: the tab and its page are one surface. */
    #tabstrip::before {
      content: "";
      position: absolute;
      inset: 0;
      background: var(--bg);
      pointer-events: none;
    }

    body.joined #tabstrip::before {
      -webkit-mask:
        linear-gradient(#000, #000) top / 100% calc(100% - ${join}px) no-repeat,
        var(--holes, linear-gradient(#000, #000)) bottom / 100% ${join}px no-repeat;
    }

    #tabstrip > * {
      position: relative;
      z-index: 1;
    }

    body.joined .tab,
    body.joined .tab.active,
    body.joined .tab.shown {
      border-bottom-color: transparent;
      background-clip: padding-box;
    }

    #tabs {
      flex: 0 1 auto;
      min-width: 0;
      display: flex;
      align-items: stretch;
      gap: 0;
      height: 100%;
      overflow-x: auto;
      scrollbar-width: none;
      -webkit-app-region: no-drag;
    }

    #tabs::-webkit-scrollbar {
      display: none;
    }

    .tab {
      position: relative;
      display: inline-flex;
      align-items: center;
      gap: 8px;
      min-width: 128px;
      max-width: 240px;
      padding: 0 10px 0 14px;
      border: 0;
      border-bottom: 8px solid transparent;
      background: transparent;
      color: var(--text-soft);
      cursor: pointer;
      height: 100%;
      margin: 0;
      opacity:0.5;
      font: "Iosevka Web";
    }

    .tab.active {
      border-bottom-color: var(--tab-active-bg);
      border-top-color: transparent;
      color: var(--text);
      opacity:1;
    }

    .tab:hover {
      color: var(--text);
    }

    .tab.utility {
      background: rgba(255, 255, 255, 0.04);
    }

    .tab.active:hover {
      border-bottom-color: var(--tab-active-bg);
    }

    /* In split view each pane's tabs sit above it, in a group as wide as the pane. The tab showing
       in the unfocused pane is joined to its page like the active tab, but dimmer. */
    .tab-group {
      position: relative;
      flex: 0 1 auto;
      min-width: 0;
      display: flex;
      align-items: stretch;
      height: 100%;
      overflow-x: auto;
      scrollbar-width: none;
    }

    .tab-group::-webkit-scrollbar {
      display: none;
    }

    .tab-group.left {
      flex: 0 0 auto;
    }

    .tab-group.right {
      margin-left: ${tabPanes.DIVIDER_WIDTH}px;
    }

    .tab-group.right::before {
      content: "";
      position: absolute;
      left: -${tabPanes.DIVIDER_WIDTH / 2 + 1}px;
      top: 6px;
      bottom: 8px;
      width: 1px;
      background: var(--tab-separator);
    }

    /* Tabs in a split group shrink to fit their pane, as a browser's do, before the group scrolls. */
    .tab-group.left .tab, .tab-group.right .tab {
      flex: 0 1 200px;
      min-width: 72px;
    }

    .tab.shown {
      border-bottom-color: var(--tab-active-bg);
      color: var(--text);
      opacity: 0.6;
    }

    body.dragging-tab .tab-group {
      overflow: visible;
    }

    /* Where a tab dragged down out of the strip would open. */
    #drop-zone {
      position: fixed;
      top: ${TAB_STRIP_HEIGHT + 8}px;
      bottom: 8px;
      width: calc(50% - 12px);
      box-sizing: border-box;
      border: 2px solid rgba(111, 155, 232, 0.85);
      border-radius: 8px;
      background: rgba(111, 155, 232, 0.16);
      display: flex;
      align-items: center;
      justify-content: center;
      pointer-events: none;
    }

    #drop-zone[hidden] { display: none; }
    #drop-zone.left { left: 8px; }
    #drop-zone.right { right: 8px; }

    #drop-zone span {
      padding: 6px 12px;
      border-radius: 5px;
      background: rgba(20, 20, 20, 0.85);
      color: var(--text);
      font-size: 15px;
    }

    /* Dragging a tab: it follows the pointer along the strip, and a bar marks where it will land. */
    .tab.dragging {
      z-index: 1;
      opacity: 1;
      background: var(--tab-hover-bg);
      transition: none;
    }

    .tab.dragging.out {
      opacity: 0.35;
    }

    .tab.drop-before {
      box-shadow: inset 2px 0 0 rgba(111, 155, 232, 0.9);
    }

    .tab.drop-after {
      box-shadow: inset -2px 0 0 rgba(111, 155, 232, 0.9);
    }

    body.dragging-tab, body.dragging-tab .tab {
      cursor: grabbing;
    }

    .tab-label {
      flex: 1 1 auto;
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      font-size: 12px;
      line-height: 1.2;
      text-align: left;
    }

    .tab-close,
    .tab-add {
      width: 22px;
      height: 22px;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      border-radius: 4px 4px 0 0;
      border: 0;
      background: transparent;
      color: inherit;
      cursor: pointer;
      font-size: 14px;
      line-height: 1;
    }

    .tab-close {
      opacity: 0;
      pointer-events: none;
      transition: opacity 0.12s ease, color 0.12s ease;
    }

    .tab:hover .tab-close,
    .tab:focus-within .tab-close {
      opacity: 1;
      pointer-events: auto;
    }

    .tab-close:hover {
      background: rgba(255, 255, 255, 0.1);
    }

    .tab-add {
      flex: 0 0 auto;
      width: 34px;
      height: 30px;
      margin-left: 8px;
      border-radius: 5px 5px 0 0;
      color: var(--text-soft);
      background: transparent;
      font-size: 24px;
      line-height: 1;
      -webkit-app-region: no-drag;
    }

    .tab-add:hover {
      background: transparent;
      color: var(--text);
    }

    /* Hidden while a Welcome tab is open, when it does nothing. Without this, the display above beats [hidden]. */
    .tab-add[hidden] {
      display: none;
    }

    .tab-spacer {
      flex: 1 1 auto;
      min-width: 12px;
    }

    #remote-open, #remote-form {
      -webkit-app-region: no-drag;
    }

    #remote-open {
      flex: 0 0 auto;
      /* Step over #tabstrip's top padding, as #page-tools does, so this sits level with back/forward. */
      margin-top: -7px;
      display: flex;
      align-items: center;
      justify-content: center;
    }

    #remote-form {
      display: flex;
      align-items: center;
      gap: 4px;
      width: 100%;
    }

    #remote-form[hidden], #tabstrip.connecting > :not(#remote-form) {
      display: none;
    }

    #remote-address, #remote-servers {
      min-width: 0;
      height: 26px;
      padding: 0 8px;
      border: 1px solid var(--tab-separator);
      border-radius: 4px;
      background: var(--tab-bg);
      color: var(--text);
    }

    #remote-address {
      flex: 1;
      outline: none;
    }

    #remote-server-picker {
      position: relative;
      min-width: 0;
      max-width: 40%;
    }

    #remote-servers {
      display: block;
      max-width: 100%;
      padding-inline-end: 28px;
      appearance: none;
      outline: none;
    }

    #remote-servers:focus-visible {
      background: var(--tab-hover-bg);
    }

    #remote-server-picker::after {
      content: "";
      position: absolute;
      inset-inline-end: 11px;
      top: 50%;
      width: 6px;
      height: 6px;
      border-right: 1px solid currentColor;
      border-bottom: 1px solid currentColor;
      transform: translateY(-70%) rotate(45deg);
      pointer-events: none;
    }

    #remote-server-picker:has(select:disabled)::after {
      opacity: 0.3;
    }

    /* Back/forward and find-in-page for the active page tab (Documentation and other utility pages).
       A document tab shows only the find bar, as its box search, while that is open. */
    #page-tools {
      flex: 0 0 auto;
      display: flex;
      align-items: center;
      gap: 6px;
      /* #tabstrip's 7px top padding seats the tabs on the page; step over it so these centre on the
         whole strip, not on the part below the padding. */
      height: calc(100% + 7px);
      margin-top: -7px;
      -webkit-app-region: no-drag;
    }

    #page-tools[hidden],
    #find[hidden],
    #nav[hidden] {
      display: none;
    }

    .tool-button {
      height: 24px;
      min-width: 26px;
      padding: 0 6px;
      border: 0;
      border-radius: 4px;
      background: transparent;
      color: var(--text-soft);
      cursor: pointer;
      font-size: 14px;
      line-height: 1;
    }

    .tool-button:hover:not(:disabled) {
      background: rgba(255, 255, 255, 0.1);
      color: var(--text);
    }

    .tool-button:disabled {
      opacity: 0.3;
      cursor: default;
    }

    #nav {
      display: flex;
      gap: 2px;
    }

    #find {
      display: flex;
      align-items: center;
      gap: 2px;
      height: 26px;
      padding: 0 2px 0 8px;
      border: 1px solid var(--tab-separator);
      border-radius: 5px;
      background: var(--tab-bg);
    }

    #find-input {
      width: 180px;
      border: 0;
      outline: none;
      background: transparent;
      color: var(--text);
      font-size: 12px;
      user-select: text;
    }

    #find-input::placeholder {
      color: var(--text-soft);
    }

    #find-count {
      min-width: 44px;
      padding-right: 4px;
      color: var(--text-soft);
      font-size: 11px;
      text-align: right;
      white-space: nowrap;
    }

    #find.no-match #find-count {
      color: #e8837c;
    }
  </style>
</head>
<body class="${join > 0 ? 'joined' : ''}">
  <div id="tabstrip">
    <div id="tabs"></div>
    <button id="tab-add" class="tab-add" type="button" aria-label="Open welcome tab">+</button>
    <form id="remote-form" hidden>
      <div id="remote-server-picker">
        <select id="remote-servers" aria-label="Discovered Fields" disabled></select>
      </div>
      <button id="remote-refresh" class="tool-button" type="button" aria-label="Refresh discovered Fields" title="Refresh discovered Fields">↻</button>
      <input id="remote-address" type="url" aria-label="Remote Field URL" placeholder="https://field-host:9092" required spellcheck="false" autocomplete="off">
      <button class="tool-button" type="submit">Connect</button>
      <button id="remote-cancel" class="tool-button" type="button">Cancel</button>
    </form>
    <div class="tab-spacer"></div>
    <div id="page-tools" hidden>
      <div id="find" hidden>
        <input id="find-input" type="text" placeholder="Find in page" spellcheck="false" autocomplete="off">
        <span id="find-count"></span>
        <button id="find-prev" class="tool-button" type="button" title="Previous match (Shift+Enter)">&uarr;</button>
        <button id="find-next" class="tool-button" type="button" title="Next match (Enter)">&darr;</button>
        <button id="find-close" class="tool-button" type="button" title="Close (Esc)">&times;</button>
      </div>
      <div id="nav" hidden>
        <button id="nav-back" class="tool-button" type="button" title="${NAV_BACK_TITLE}" disabled>&larr;</button>
        <button id="nav-forward" class="tool-button" type="button" title="${NAV_FORWARD_TITLE}" disabled>&rarr;</button>
      </div>
    </div>
    <button id="remote-open" class="tool-button" type="button" aria-label="Open remote Field" title="Open remote Field…"><svg width="15" height="15" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.3" aria-hidden="true"><circle cx="8" cy="8" r="6.3"/><ellipse cx="8" cy="8" rx="2.6" ry="6.3"/><path d="M1.9 6h12.2M1.9 10h12.2"/></svg></button>
  </div>
  <div id="drop-zone" hidden><span></span></div>
  <script>
    const tabsNode = document.getElementById('tabs');
    const addButton = document.getElementById('tab-add');
    const remoteButton = document.getElementById('remote-open');
    const remoteForm = document.getElementById('remote-form');
    const remoteAddress = document.getElementById('remote-address');
    const remoteServers = document.getElementById('remote-servers');
    const remoteRefresh = document.getElementById('remote-refresh');
    const tabStrip = document.getElementById('tabstrip');
    const pageTools = document.getElementById('page-tools');
    const navNode = document.getElementById('nav');
    const backButton = document.getElementById('nav-back');
    const forwardButton = document.getElementById('nav-forward');
    const findNode = document.getElementById('find');
    const findInput = document.getElementById('find-input');
    const findCount = document.getElementById('find-count');
    let welcomeOpen = false;
    let findTabId = null;
    let remoteSearch = 0;

    // The find bar is static DOM (render() rebuilds only #tabs), so typing in it never loses the caret.
    function renderPageTools(page) {
      pageTools.hidden = !page;
      if (!page) return;
      navNode.hidden = !page.navigable;
      backButton.disabled = !page.canGoBack;
      forwardButton.disabled = !page.canGoForward;
      const find = page.find || {};
      findNode.hidden = !find.open;
      if (page.tabId !== findTabId) {
        findInput.value = find.query || '';
        findTabId = page.tabId;
      }
      findInput.placeholder = find.placeholder || 'Find in page';
      const hasQuery = !!find.query;
      const matches = Number.isFinite(find.matches) ? find.matches : null;
      // Box search counts matches before you step to one ("12 matches"), then names the property
      // the active match is in ("3/12 · code"); find-in-page always has an active match.
      const detail = find.detail ? ' \u00b7 ' + find.detail : '';
      findCount.textContent =
        !hasQuery || matches === null ? ''
          : matches === 0 ? 'No matches'
          : find.active > 0 ? find.active + '/' + matches + detail
          : matches === 1 ? '1 match' : matches + ' matches';
      findNode.classList.toggle('no-match', hasQuery && matches === 0);
      if (find.open && find.focus) {
        findInput.focus();
        findInput.select();
      }
    }

    backButton.addEventListener('click', () => window.fieldTabs.navigate(-1));
    forwardButton.addEventListener('click', () => window.fieldTabs.navigate(1));
    findInput.addEventListener('input', () => window.fieldTabs.findQuery(findInput.value));
    findInput.addEventListener('keydown', (event) => {
      const mod = event.metaKey || event.ctrlKey;
      const key = event.key.toLowerCase();
      if (event.key === 'Enter' || (mod && key === 'g')) {
        event.preventDefault();
        window.fieldTabs.findStep(!event.shiftKey);
      } else if (event.key === 'Escape') {
        event.preventDefault();
        window.fieldTabs.findClose();
      } else if (mod && key === 'f') {
        event.preventDefault();
        findInput.select();
      }
    });
    document.getElementById('find-prev').addEventListener('click', () => window.fieldTabs.findStep(false));
    document.getElementById('find-next').addEventListener('click', () => window.fieldTabs.findStep(true));
    document.getElementById('find-close').addEventListener('click', () => window.fieldTabs.findClose());

    const dropZone = document.getElementById('drop-zone');
    const STRIP_HEIGHT = ${TAB_STRIP_HEIGHT};
    const DIVIDER_WIDTH = ${tabPanes.DIVIDER_WIDTH};
    // A drag in progress, and the state that arrived during it: rebuilding #tabs mid-drag would drop
    // the pointer capture, so render() waits until the drag ends.
    let drag = null;
    let pendingState = null;
    let suppressClick = false;
    let lastState = null;

    function escapeHtml(text) {
      return String(text)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
    }

    function tabHtml(tab) {
      const title = escapeHtml(tab.title || 'Welcome');
      const classes = (tab.active ? ' active' : tab.shown ? ' shown' : '') + (tab.utility ? ' utility' : '');
      return '<button type="button" class="tab' + classes + '" data-tab-id="' + escapeHtml(tab.id) +
        '" title="' + title + '" aria-pressed="' + (tab.active ? 'true' : 'false') + '">' +
        '<span class="tab-label">' + title + '</span>' +
        '<span class="tab-close" data-tab-close="' + escapeHtml(tab.id) + '" aria-label="Close ' + title + '">&times;</span>' +
        '</button>';
    }

    // Cut the strip's bottom band away under each showing tab (clipped to its group, which may be
    // scrolled), so the page beneath shows through. While a tab is dragged the band is whole.
    function markHoles() {
      if (!document.body.classList.contains('joined')) return;
      const spans = drag ? [] : Array.from(tabsNode.querySelectorAll('.tab.active, .tab.shown')).map((node) => {
        const rect = node.getBoundingClientRect();
        const clip = node.closest('.tab-group').getBoundingClientRect();
        return [Math.max(rect.left, clip.left), Math.min(rect.right, clip.right)];
      }).filter(([left, right]) => right - left > 1).sort((a, b) => a[0] - b[0]);
      if (!spans.length) {
        tabStrip.style.removeProperty('--holes');
        return;
      }
      const stops = ['#000 0px'];
      for (const [left, right] of spans) {
        stops.push('#000 ' + left + 'px', 'transparent ' + left + 'px', 'transparent ' + right + 'px', '#000 ' + right + 'px');
      }
      tabStrip.style.setProperty('--holes', 'linear-gradient(to right, ' + stops.join(', ') + ')');
    }
    tabsNode.addEventListener('scroll', markHoles, true);

    // Split, each pane's tabs sit in a group above it: the left group as wide as the left pane (less
    // the strip's inset for the window controls), the right group starting over the right pane.
    function render(state) {
      if (drag) {
        pendingState = state;
        return;
      }
      lastState = state;
      renderPageTools(state?.page || null);
      const tabs = Array.isArray(state?.tabs) ? state.tabs : [];
      welcomeOpen = tabs.some((tab) => tab.welcome);
      addButton.hidden = welcomeOpen;
      addButton.disabled = welcomeOpen;
      const byId = new Map(tabs.map((tab) => [tab.id, tab]));
      const groups = state?.panes?.split ? state.panes.groups : [{ tabIds: tabs.map((tab) => tab.id) }];
      const inset = tabsNode.getBoundingClientRect().left;
      tabsNode.innerHTML = groups.map((group, index) => {
        const side = groups.length === 2 ? (index === 0 ? ' left' : ' right') : '';
        const style = groups.length === 2 && index === 0
          ? ' style="width:' + Math.max(0, group.x + group.width - inset) + 'px"'
          : '';
        const tabsHtml = group.tabIds.map((id) => byId.get(id)).filter(Boolean).map(tabHtml).join('');
        return '<div class="tab-group' + side + '" data-group="' + index + '"' + style + '>' + tabsHtml + '</div>';
      }).join('');

      tabsNode.querySelectorAll('[data-tab-id]').forEach((node) => {
        node.addEventListener('click', (event) => {
          const closeNode = event.target.closest('[data-tab-close]');
          if (closeNode || suppressClick) return;
          window.fieldTabs.activateTab(node.getAttribute('data-tab-id'));
        });
        node.addEventListener('contextmenu', (event) => {
          event.preventDefault();
          window.fieldTabs.tabMenu(node.getAttribute('data-tab-id'));
        });
      });

      tabsNode.querySelectorAll('[data-tab-close]').forEach((node) => {
        node.addEventListener('click', (event) => {
          event.preventDefault();
          event.stopPropagation();
          window.fieldTabs.closeTab(node.getAttribute('data-tab-close'));
        });
      });
      markHoles();
    }
    window.addEventListener('resize', () => {
      if (!drag && lastState) render(lastState);
    });

    // Drag a tab along the strip to reorder it, into the other pane's group to move it there, or down
    // out of the strip onto the left or right half of the page to show it on that side. For as long
    // as a tab is pressed this view covers the whole window (the main process grows it, see
    // setStripExpanded), so the pointer never leaves it, however fast it moves.
    const DRAG_THRESHOLD = 5;
    function groupNodes() {
      return Array.from(tabsNode.querySelectorAll('.tab-group'));
    }
    function clearDropMarks() {
      tabsNode.querySelectorAll('.drop-before, .drop-after')
        .forEach((node) => node.classList.remove('drop-before', 'drop-after'));
    }
    // Where the dragged tab would land: below the strip, a side of the window; in it, a group and the
    // index of the tab it would sit before in that group (its length for the end).
    function dropTarget(clientX, clientY) {
      if (clientY > STRIP_HEIGHT + 4) return { side: clientX < window.innerWidth / 2 ? 'left' : 'right' };
      const groupsEls = groupNodes();
      let group = 0;
      if (groupsEls.length === 2 && clientX >= groupsEls[1].getBoundingClientRect().left - DIVIDER_WIDTH / 2) group = 1;
      const nodes = Array.from(groupsEls[group].querySelectorAll('[data-tab-id]'));
      let index = nodes.length;
      for (let i = 0; i < nodes.length; i += 1) {
        if (nodes[i] === drag.node) continue;
        const rect = nodes[i].getBoundingClientRect();
        if (clientX < rect.left + rect.width / 2) { index = i; break; }
      }
      return { group, index, nodes };
    }
    function showDropZone(side) {
      dropZone.hidden = !side;
      if (!side) return;
      const split = !!lastState?.panes?.split;
      dropZone.className = side;
      dropZone.firstElementChild.textContent = split
        ? (side === 'left' ? 'Move to the left' : 'Move to the right')
        : (side === 'left' ? 'Split left' : 'Split right');
    }
    function endDrag(commit, event) {
      const finished = drag;
      drag = null;
      if (!finished) return;
      document.body.classList.remove('dragging-tab');
      finished.node.classList.remove('dragging', 'out');
      finished.node.style.transform = '';
      clearDropMarks();
      showDropZone(null);
      try { finished.node.releasePointerCapture(finished.pointerId); } catch (_) {}
      if (finished.moved) {
        // The click that follows this pointerup belongs to the drag, not to "activate this tab".
        suppressClick = true;
        setTimeout(() => { suppressClick = false; }, 0);
      }
      const target = finished.target;
      if (commit && finished.moved && target) {
        if (target.side) window.fieldTabs.splitTab(finished.id, target.side);
        else window.fieldTabs.moveTab(finished.id, target.group, target.index);
      }
      window.fieldTabs.dragTab('end');
      if (pendingState) {
        const state = pendingState;
        pendingState = null;
        render(state);
      } else {
        markHoles();
      }
    }
    tabsNode.addEventListener('pointerdown', (event) => {
      if (event.button !== 0 || drag) return;
      const node = event.target.closest('[data-tab-id]');
      if (!node || event.target.closest('[data-tab-close]')) return;
      drag = {
        id: node.getAttribute('data-tab-id'),
        node,
        pointerId: event.pointerId,
        startX: event.clientX,
        startY: event.clientY,
        moved: false,
        target: null,
      };
      node.setPointerCapture(event.pointerId);
      window.fieldTabs.dragTab('start');
    });
    document.addEventListener('pointermove', (event) => {
      if (!drag || event.pointerId !== drag.pointerId) return;
      // A release this page never saw (the button is up): end the drag rather than leave the
      // expanded strip lying over the window.
      if (event.buttons === 0) {
        endDrag(false, event);
        return;
      }
      const dx = event.clientX - drag.startX;
      const dy = event.clientY - drag.startY;
      if (!drag.moved) {
        if (Math.hypot(dx, dy) < DRAG_THRESHOLD) return;
        drag.moved = true;
        document.body.classList.add('dragging-tab');
        drag.node.classList.add('dragging');
        markHoles();
      }
      clearDropMarks();
      const target = dropTarget(event.clientX, event.clientY);
      drag.target = target;
      if (target.side) {
        drag.node.classList.add('out');
        drag.node.style.transform = '';
        showDropZone(target.side);
        return;
      }
      showDropZone(null);
      drag.node.classList.remove('out');
      drag.node.style.transform = 'translateX(' + dx + 'px)';
      const nodes = target.nodes;
      const from = nodes.indexOf(drag.node);
      if (from >= 0 && (target.index === from || target.index === from + 1)) return;
      if (target.index < nodes.length) nodes[target.index].classList.add('drop-before');
      else if (nodes.length) nodes[nodes.length - 1].classList.add('drop-after');
    });
    document.addEventListener('pointerup', (event) => {
      if (drag && event.pointerId === drag.pointerId) endDrag(true, event);
    });
    document.addEventListener('pointercancel', (event) => {
      if (drag && event.pointerId === drag.pointerId) endDrag(false, event);
    });
    document.addEventListener('keydown', (event) => {
      if (drag && event.key === 'Escape') endDrag(false, null);
    });
    window.addEventListener('blur', () => endDrag(false, null));

    addButton.addEventListener('click', () => {
      if (welcomeOpen) return;
      window.fieldTabs.openWelcomeTab();
    });
    function closeRemoteForm() {
      remoteSearch++;
      remoteForm.hidden = true;
      tabStrip.classList.remove('connecting');
    }
    function cancelRemoteForm() {
      closeRemoteForm();
      remoteButton.focus();
    }
    async function findRemoteFields() {
      const search = ++remoteSearch;
      remoteServers.disabled = remoteRefresh.disabled = true;
      remoteServers.replaceChildren(new Option('Finding Fields…', ''));
      const fields = await window.fieldTabs.discoverRemoteFields().catch(() => []);
      if (search !== remoteSearch) return;
      remoteRefresh.disabled = false;
      remoteServers.disabled = !fields.length;
      const prompt = new Option(fields.length ? 'Discovered Fields' : 'No Fields found', '', true, true);
      prompt.disabled = true;
      prompt.hidden = fields.length > 0;
      remoteServers.replaceChildren(prompt);
      for (const field of fields) {
        const host = new URL(field.url).host;
        remoteServers.add(new Option(field.name + ' · ' + host + ' (' + field.source + ')', field.url));
      }
    }
    remoteButton.addEventListener('click', () => {
      tabStrip.classList.add('connecting');
      remoteForm.hidden = false;
      remoteAddress.focus();
      remoteAddress.select();
      findRemoteFields();
    });
    remoteRefresh.addEventListener('click', findRemoteFields);
    remoteServers.addEventListener('change', () => {
      if (!remoteServers.value) return;
      remoteAddress.value = remoteServers.value;
      remoteAddress.setCustomValidity('');
    });
    remoteAddress.addEventListener('input', () => remoteAddress.setCustomValidity(''));
    document.getElementById('remote-cancel').addEventListener('click', cancelRemoteForm);
    remoteForm.addEventListener('keydown', (event) => {
      if (event.key === 'Escape') cancelRemoteForm();
    });
    remoteForm.addEventListener('submit', async (event) => {
      event.preventDefault();
      const error = await window.fieldTabs.openRemoteTab(remoteAddress.value);
      if (error) {
        remoteAddress.setCustomValidity(error);
        remoteAddress.reportValidity();
      } else {
        closeRemoteForm();
      }
    });
    document.body.addEventListener('mouseenter', () => window.fieldTabs.revealTabs());
    document.body.addEventListener('mouseleave', () => {
      if (remoteForm.hidden && !drag) window.fieldTabs.hideTabs();
    });
    document.fonts?.ready?.then(markHoles);
    window.fieldTabs.onState(render);
    window.fieldTabs.ready();
  </script>
</body>
</html>`;
}

function createTabRevealMarkup() {
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="color-scheme" content="dark">
  <style>
    html,
    body {
      margin: 0;
      width: 100%;
      height: 100%;
      overflow: hidden;
      background: #000;
    }
  </style>
</head>
<body>
  <script>
    document.body.addEventListener('mouseenter', () => window.fieldTabs.revealTabs());
    document.body.addEventListener('mousemove', () => window.fieldTabs.revealTabs());
  </script>
</body>
</html>`;
}

// The bar between the two panes of a split view. Pressed, the view grows to cover both panes (see
// onDividerDrag), so the drag keeps the pointer however fast it moves, and draws the bar where the
// main process says it now is; let go, it shrinks back to the bar. A double-click puts the bar back
// in the middle.
function createPaneDividerMarkup() {
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="color-scheme" content="dark">
  <style>
    html, body {
      margin: 0;
      width: 100%;
      height: 100%;
      overflow: hidden;
      background: transparent;
      cursor: col-resize;
      user-select: none;
    }
    #bar {
      position: absolute;
      top: 0;
      bottom: 0;
      left: 0;
      width: 100%;
      background: ${TAB_STRIP_BACKGROUND};
    }
    #bar::after {
      content: "";
      position: absolute;
      left: 50%;
      top: 50%;
      width: 2px;
      height: 32px;
      margin: -16px 0 0 -1px;
      border-radius: 1px;
      background: rgba(173, 173, 173, 0.35);
    }
    body:hover #bar, body.dragging #bar {
      background: #3b3d43;
    }
    body.dragging #bar {
      width: ${tabPanes.DIVIDER_WIDTH}px;
    }
  </style>
</head>
<body>
  <div id="bar"></div>
  <script>
    const bar = document.getElementById('bar');
    let pointerId = null;
    window.fieldTabs.onDividerAt((at) => {
      document.body.classList.toggle('dragging', !!at);
      bar.style.left = at ? at.x + 'px' : '0';
    });
    document.body.addEventListener('pointerdown', (event) => {
      if (event.button !== 0) return;
      pointerId = event.pointerId;
      document.body.setPointerCapture(pointerId);
      window.fieldTabs.dragDivider('start');
    });
    const end = (event) => {
      if (pointerId === null || (event && event.pointerId !== pointerId)) return;
      pointerId = null;
      window.fieldTabs.dragDivider('end');
    };
    document.body.addEventListener('pointermove', (event) => {
      if (event.pointerId !== pointerId) return;
      // A release this page never saw: stop, rather than leave the bar covering both panes.
      if (event.buttons === 0) end(event);
      else window.fieldTabs.dragDivider('move');
    });
    document.body.addEventListener('pointerup', end);
    document.body.addEventListener('pointercancel', end);
    window.addEventListener('blur', () => end(null));
    document.body.addEventListener('dblclick', () => window.fieldTabs.dragDivider('reset'));
  </script>
</body>
</html>`;
}

function installAppMenu() {
  if (process.platform !== "darwin") return;

  const template = [
    {
      label: APP_NAME,
      submenu: [
        { role: "about" },
        { type: "separator" },
        { role: "services" },
        { type: "separator" },
        { role: "hide" },
        { role: "hideOthers" },
        { role: "unhide" },
        { type: "separator" },
        { role: "quit" },
      ],
    },
    {
      label: "Edit",
      submenu: [
        { role: "undo" },
        { role: "redo" },
        { type: "separator" },
        { role: "cut" },
        { role: "copy" },
        { role: "paste" },
        { role: "selectAll" },
      ],
    },
    {
      label: "View",
      submenu: [
        { role: "reload" },
        { role: "forceReload" },
        { role: "toggleDevTools" },
        { type: "separator" },
        { role: "resetZoom" },
        { role: "zoomIn" },
        { role: "zoomOut" },
        { type: "separator" },
        { role: "togglefullscreen" },
      ],
    },
    {
      label: "Window",
      submenu: [
        { role: "minimize" },
        { role: "zoom" },
        { type: "separator" },
        { role: "front" },
      ],
    },
    {
      label: "Presentation",
      submenu: [
        {
          label: "New Presentation…",
          click: () => require("./presentation").newPresentation(),
        },
        {
          label: "Present Current Guide",
          click: () => require("./presentation").presentCurrentGuide().catch(error => dialog.showErrorBox("Could not present guide", String(error))),
        },
        { type: "separator" },
        {
          label: "Open Motion Canvas Project…",
          click: () => require("./presentation").choosePresentation(),
        },
      ],
    },
  ];

  Menu.setApplicationMenu(Menu.buildFromTemplate(template));
}

function clampZoomLevel(level) {
  return Math.min(MAX_ZOOM_LEVEL, Math.max(MIN_ZOOM_LEVEL, level));
}

// Electron shows no context menu of its own, so without this a text field underlines a misspelling and
// offers no way to fix it. Only editable fields get one: the canvas, Monaco and the drawing layer handle
// their own right-clicks (they preventDefault, and then this event never fires).
function installEditableContextMenu(webContents) {
  webContents.on("context-menu", (_event, params) => {
    if (!params.isEditable) return;
    const template = [];
    const word = params.misspelledWord;
    if (word) {
      const guesses = (params.dictionarySuggestions || []).slice(0, 6);
      if (guesses.length === 0) template.push({ label: "No Guesses Found", enabled: false });
      guesses.forEach((guess) => template.push({ label: guess, click: () => webContents.replaceMisspelling(guess) }));
      template.push(
        { type: "separator" },
        { label: `Learn Spelling of "${word}"`, click: () => webContents.session.addWordToSpellCheckerDictionary(word) },
        { type: "separator" },
      );
    }
    const flags = params.editFlags || {};
    template.push(
      { role: "cut", enabled: !!flags.canCut },
      { role: "copy", enabled: !!flags.canCopy },
      { role: "paste", enabled: !!flags.canPaste },
      { type: "separator" },
      { role: "selectAll", enabled: !!flags.canSelectAll },
    );
    Menu.buildFromTemplate(template).popup();
  });
}

function installPageShortcuts(webContents) {
  if (process.platform === "darwin") return;
  webContents.on("before-input-event", (event, input) => {
    if (input.type !== "keyDown") return;
    if (!(input.control || input.meta)) return;

    const key = String(input.key || "");
    const code = String(input.code || "");
    const isReload = key.toLowerCase() === "r" || code === "KeyR";

    if (!input.alt && isReload) {
      event.preventDefault();
      if (input.shift) {
        webContents.reloadIgnoringCache();
      } else {
        webContents.reload();
      }
      return;
    }

    if (input.alt || input.shift) return;

    const isZoomIn =
      key === "+" ||
      key === "=" ||
      code === "Equal" ||
      code === "NumpadAdd";
    const isZoomOut =
      key === "-" ||
      code === "Minus" ||
      code === "NumpadSubtract";
    const isReset =
      key === "0" ||
      code === "Digit0" ||
      code === "Numpad0";

    if (!isZoomIn && !isZoomOut && !isReset) return;
    event.preventDefault();

    if (isReset) {
      webContents.setZoomLevel(0);
      return;
    }

    const delta = isZoomIn ? ZOOM_LEVEL_STEP : -ZOOM_LEVEL_STEP;
    webContents.setZoomLevel(
      clampZoomLevel(webContents.getZoomLevel() + delta),
    );
  });
}

function installDockIcon() {
  if (process.platform !== "darwin") return;
  if (!app.dock || typeof app.dock.setIcon !== "function") return;
  if (!fs.existsSync(APP_ICON_1024)) {
    console.warn(
      `[electron] Dock icon not found at ${APP_ICON_1024}. Add a 1024x1024 PNG there.`,
    );
    return;
  }

  app.dock.setIcon(APP_ICON_1024);
}

// The docs/backdoor capture Electron (afield.tools.docs.ElectronCaptureBrowser) sets
// FIELD_ELECTRON_CAPTURE_SIZE=WxH: the page area is opened at exactly that size, so a capture of that
// size needs no viewport emulation (which leaves the rest of a larger window black and flickering),
// and the window is shown without taking focus from whatever the person is doing.
const CAPTURE_SIZE = (() => {
  const m = /^(\d+)x(\d+)$/.exec(process.env.FIELD_ELECTRON_CAPTURE_SIZE || "");
  return m ? { width: Number(m[1]), height: Number(m[2]) } : null;
})();

function initialWindowBounds() {
  const { x, y, width, height } = screen.getPrimaryDisplay().workArea;
  if (CAPTURE_SIZE) {
    const w = CAPTURE_SIZE.width;
    const h = CAPTURE_SIZE.height + TAB_STRIP_HEIGHT;
    return { x: x + Math.max(0, width - w), y: y + Math.max(0, height - h), width: w, height: h, useContentSize: true };
  }
  const windowWidth = Math.floor(width * 0.8);
  const windowHeight = Math.floor(height * 0.8);

  return {
    x: x + Math.floor((width - windowWidth) / 2),
    y: y + Math.floor((height - windowHeight) / 2),
    width: windowWidth,
    height: windowHeight,
  };
}

function presentWindow(win) {
  if (!win || win.isDestroyed()) return;
  if (win.isMinimized()) win.restore();

  if (CAPTURE_SIZE) {
    win.showInactive();
    return;
  }

  win.show();

  if (process.platform === "darwin") {
    app.focus({ steal: true });
  } else if (typeof win.moveTop === "function") {
    win.moveTop();
  }

  win.focus();
}

function presentWindowOnStartup(win) {
  const present = () => presentWindow(win);
  setImmediate(present);
  setTimeout(present, 250);
}

function createMainWindow() {
  const initialUrl = normalizeUrl(
    process.env.APP_URL || "https://localhost:9092/welcome",
  );
  const welcomeUrl = normalizeUrl("/welcome", initialUrl);
  const windowBounds = initialWindowBounds();
  const win = new BrowserWindow({
    ...windowBounds,
    title: titleForUrl(initialUrl),
    icon: appIconPath(),
    backgroundColor: SHELL_BACKGROUND,
    autoHideMenuBar: true,
    titleBarStyle: "hidden",
    titleBarOverlay: {
      color: TAB_STRIP_BACKGROUND,
      symbolColor: "#eeeeee",
      height: TAB_STRIP_HEIGHT,
    },
    trafficLightPosition:
      process.platform === "darwin" ? { x: 16, y: 14 } : undefined,
  });
  diagnosticLog("window-created", {
    windowId: win.id,
    initialUrl,
    bounds: windowBounds,
  });

  if (process.platform !== "darwin") {
    win.removeMenu();
  }

  // The window's own webContents is never used (every page is a WebContentsView), so it never gets
  // a renderer, and a CDP client that auto-attaches to it waits forever: Playwright's
  // connectOverCDP hangs on its Page.enable. The docs capture path (afield.tools.docs.ElectronCaptureBrowser)
  // attaches over CDP, so when remote debugging is on, give it a page that answers.
  if (app.commandLine.hasSwitch("remote-debugging-port")) {
    win.webContents.loadURL("about:blank");
  }

  const tabStripView = new WebContentsView({
    webPreferences: {
      preload: TAB_STRIP_PRELOAD,
      contextIsolation: true,
      sandbox: false,
    },
  });
  // Transparent: the strip's page paints its own bar, and while a tab is pressed the view covers the
  // window (setStripExpanded) with the pages showing through.
  setViewBackground(tabStripView, "#00000000");
  // Pages run up under the strip's bottom band, so a showing tab joins its page. A capture window
  // (CAPTURE_SIZE) keeps the page exactly the size asked for, below the strip.
  const tabJoin = CAPTURE_SIZE ? 0 : TAB_STRIP_JOIN;
  const tabStripUrl = `data:text/html;charset=UTF-8,${encodeURIComponent(createTabStripMarkup({ join: tabJoin }))}`;
  win.contentView.addChildView(tabStripView);
  tabStripView.webContents.loadURL(tabStripUrl, {
    baseURLForDataURL: TAB_STRIP_ASSET_BASE_URL,
  });

  const tabRevealView = new WebContentsView({
    webPreferences: {
      preload: TAB_STRIP_PRELOAD,
      contextIsolation: true,
      sandbox: false,
    },
  });
  setViewBackground(tabRevealView);
  const tabRevealUrl = `data:text/html;charset=UTF-8,${encodeURIComponent(createTabRevealMarkup())}`;
  win.contentView.addChildView(tabRevealView);
  tabRevealView.webContents.loadURL(tabRevealUrl, {
    baseURLForDataURL: TAB_STRIP_ASSET_BASE_URL,
  });

  // Split view's divider, attached only while the window is split. Its page draws the bar; the view
  // itself is transparent, because while the bar is dragged it covers both panes.
  const chromeView = (markup, background) => {
    const view = new WebContentsView({
      webPreferences: {
        preload: TAB_STRIP_PRELOAD,
        contextIsolation: true,
        sandbox: false,
      },
    });
    setViewBackground(view, background);
    view.webContents.loadURL(`data:text/html;charset=UTF-8,${encodeURIComponent(markup)}`, {
      baseURLForDataURL: TAB_STRIP_ASSET_BASE_URL,
    });
    return view;
  };
  const dividerView = chromeView(createPaneDividerMarkup(), "#00000000");
  let dividerAttached = false;
  // While the divider or a tab is pressed, its view covers the whole content area (transparent but
  // for what it draws), so the pointer cannot leave it and every move and the release arrive there.
  let dividerDragging = false;
  let stripExpanded = false;

  let nextTabId = 0;
  let nextRemoteSessionId = 0;
  const tabs = [];
  const remoteSessions = new Map();
  // Which tabs are showing: one, or two side by side (tab-panes.cjs). `activeTabId` is the focused
  // one — the tab the strip's find bar, back/forward and the window title follow.
  const panes = tabPanes.createPanes();
  let activeTabId = null;
  const syncActiveTabId = () => {
    activeTabId = tabPanes.focusedTabId(panes);
  };
  const isShownTab = (tab) => !!tab && tabPanes.isShown(panes, tab.id);
  let tabStripRevealedInFullScreen = false;

  const currentBounds = () => {
    const [width, height] = win.getContentSize();
    return { width, height };
  };

  // A tab's WebContents can go away underneath us — a destroyed view, a renderer that
  // was torn down out of band — while the tab entry is still in `tabs`. Reading through
  // `tab.view.webContents` unguarded then throws, and an uncaught main-process throw
  // freezes the whole browser process behind a modal (see the uncaughtException handler
  // above). Every access goes through these two helpers instead.
  const liveContents = (tab) => {
    const contents = tab?.view?.webContents;
    if (!contents) return null;
    try {
      return contents.isDestroyed() ? null : contents;
    } catch (_) {
      return null;
    }
  };

  const contentsId = (tab) => liveContents(tab)?.id ?? null;

  const contentsUrl = (tab) => {
    const contents = liveContents(tab);
    if (!contents) return tab?.url || "";
    try {
      return contents.getURL() || tab.url;
    } catch (_) {
      return tab.url;
    }
  };

  // Drop tabs whose contents died without going through closeTab, so they can't be
  // handed back by activeTab()/existingTabForDocument() and re-thrown on next touch.
  const reapDeadTabs = () => {
    for (let i = tabs.length - 1; i >= 0; i -= 1) {
      if (liveContents(tabs[i])) continue;
      const [dead] = tabs.splice(i, 1);
      diagnosticLog("tab-reaped-dead-contents", {
        windowId: win.id,
        tabId: dead.id,
        url: dead.url,
      });
      tabPanes.removeTab(panes, dead.id);
      syncActiveTabId();
    }
  };

  const activeTab = () => tabs.find((tab) => tab.id === activeTabId) || null;

  const existingTabForDocument = (targetUrl, remoteOrigin, exceptTabId = null) => {
    const key = documentKeyFromUrl(targetUrl);
    if (!key) return null;
    reapDeadTabs();
    return (
      tabs.find(
        (tab) => tab.id !== exceptTabId && tab.remoteOrigin === remoteOrigin && documentKeyFromUrl(tab.url) === key,
      ) || null
    );
  };

  const tabTitle = (url, remoteOrigin) => {
    const title = filenameFromUrl(url);
    return remoteOrigin ? `${title} · ${new URL(remoteOrigin).host}` : title;
  };

  const remoteSession = (origin) => {
    if (!remoteSessions.has(origin)) {
      const isolatedSession = session.fromPartition(`field-remote:${win.id}:${++nextRemoteSessionId}`);
      configureRemoteSession(isolatedSession, origin, async (fingerprint) => {
        if (win.isDestroyed() || !tabs.some(tab => tab.remoteOrigin === origin && tab.connecting)) return false;
        const choice = await dialog.showMessageBox(win, {
          type: "warning",
          title: "Remote Field certificate",
          message: `Trust the self-signed certificate for ${origin}?`,
          detail: `Compare this SHA-256 fingerprint with the certificate on the Field computer.\n\n${fingerprint}`,
          buttons: ["Cancel", "Trust for This Session"],
          defaultId: 0,
          cancelId: 0,
        });
        if (choice.response === 1) return true;
        // Chromium caches certificate decisions. A fresh partition lets the user try again.
        remoteSessions.delete(origin);
        return false;
      });
      remoteSessions.set(origin, isolatedSession);
    }
    return remoteSessions.get(origin);
  };

  // A page tab (Documentation, Welcome, history, logs, ...) gets find-in-page in the tab strip, and
  // all but Welcome (whose links open new tabs) get back/forward. A document tab gets no back/forward
  // ("back" would leave the document), and its find bar searches boxes, not the page: the page decides
  // when Cmd+F means that (Monaco keeps its own Find) and runs the search itself (documentSearch.kt),
  // relayed over "field4-canvas-find" and answered on "field4-canvas-find-result".
  const isPageTab = (tab) => !!liveContents(tab) && isUtilityUrl(contentsUrl(tab));
  const isDocumentTab = (tab) => !!liveContents(tab) && !isUtilityUrl(contentsUrl(tab));
  const isFindTab = (tab) => isPageTab(tab) || isDocumentTab(tab);
  const isNavigableTab = (tab) => isPageTab(tab) && !isWelcomeUrl(contentsUrl(tab));

  const historyFlags = (tab) => {
    if (!isNavigableTab(tab)) return { canGoBack: false, canGoForward: false };
    try {
      const history = liveContents(tab).navigationHistory;
      return { canGoBack: history.canGoBack(), canGoForward: history.canGoForward() };
    } catch (_) {
      return { canGoBack: false, canGoForward: false };
    }
  };

  const findState = (tab) => {
    if (!tab.find) {
      tab.find = { open: false, query: "", matches: null, active: 0, detail: "", fresh: true, requestId: null };
    }
    return tab.find;
  };

  const pageToolsState = (tab, focusFind) => {
    const canvas = isDocumentTab(tab);
    if (!isPageTab(tab) && !(canvas && tab.find?.open)) return null;
    const find = findState(tab);
    return {
      tabId: tab.id,
      navigable: isNavigableTab(tab),
      ...historyFlags(tab),
      find: {
        open: find.open,
        query: find.query,
        matches: find.matches,
        active: find.active,
        // Which property the active box match is in ("code", "fragment", ...), shown after the count.
        detail: canvas ? find.detail : "",
        placeholder: canvas ? "Search boxes" : "Find in page",
        focus: !!focusFind,
      },
    };
  };

  const sendTabState = ({ focusFind = false } = {}) => {
    if (tabStripView.webContents.isDestroyed()) return;
    tabStripView.webContents.send("tabs-state", {
      // In strip order: the left group's tabs, then the right group's.
      tabs: tabPanes.allTabIds(panes)
        .map((id) => tabs.find((tab) => tab.id === id))
        .filter(Boolean)
        .map((tab) => ({
          id: tab.id,
          title: tab.title,
          active: tab.id === activeTabId,
          shown: isShownTab(tab),
          welcome: !tab.remoteOrigin && isWelcomeUrl(tab.url),
          utility: isUtilityUrl(tab.url),
        })),
      activeTabId,
      panes: paneState(),
      page: pageToolsState(activeTab(), focusFind),
    });
  };

  // What the strip needs to put each group's tabs above its pane: the panes' extents in the window.
  const paneState = () => {
    if (!tabPanes.isSplit(panes)) return { split: false, focused: 0 };
    const { width, height } = currentBounds();
    const placed = tabPanes.layout(panes, { width, height }).panes;
    return {
      split: true,
      focused: panes.focused,
      groups: panes.groups.map((tabIds, index) => ({ tabIds, x: placed[index].x, width: placed[index].width })),
    };
  };

  const syncWindowTitle = () => {
    const tab = activeTab();
    win.setTitle(tab ? `${APP_NAME} — ${tab.title}` : titleForUrl(welcomeUrl));
  };

  const isTabStripVisible = () =>
    !win.isFullScreen() || tabStripRevealedInFullScreen;

  // The strip and the reveal zone sit over the pages, and the divider over the gap between them.
  // Views are re-stacked only when that order has to change (a page was attached, the strip shown or
  // hidden, the divider added or removed): taking a view out and putting it back drops a press in
  // progress, which is what made a dragged divider let go as soon as the pointer left it.
  let chromeOrder = null;
  const ensureChromeOnTop = () => {
    const order = `${isTabStripVisible()}|${dividerAttached}`;
    if (order === chromeOrder) return;
    chromeOrder = order;
    for (const view of [dividerView, tabStripView, tabRevealView]) {
      try {
        win.contentView.removeChildView(view);
      } catch (_) {
        // Not attached.
      }
    }
    if (dividerAttached) win.contentView.addChildView(dividerView);
    // A hidden strip must be detached, not just shrunk to zero height: a WebContentsView keeps
    // answering the window's drag hit-test with its last `-webkit-app-region: drag` rectangle
    // while it stays attached, so in full screen the top TAB_STRIP_HEIGHT pixels of the canvas
    // went dead. Detaching it unregisters that drag region.
    if (isTabStripVisible()) win.contentView.addChildView(tabStripView);
    win.contentView.addChildView(tabRevealView);
  };

  // Attach the shown tabs' views and detach the rest. A detached page stops painting, which is
  // what keeps a window of many documents cheap.
  const syncShownViews = () => {
    for (const tab of tabs) {
      const shown = isShownTab(tab);
      if (shown === !!tab.attached) continue;
      try {
        if (shown) win.contentView.addChildView(tab.view);
        else win.contentView.removeChildView(tab.view);
      } catch (_) {
        // Already in that state.
      }
      tab.attached = shown;
      // A newly attached page went on top of the strip and the divider.
      if (shown) chromeOrder = null;
    }
    dividerAttached = tabPanes.isSplit(panes);
    if (!dividerAttached) dividerDragging = false;
  };

  const contentTop = () => (isTabStripVisible() ? TAB_STRIP_HEIGHT - tabJoin : 0);

  const applyLayout = () => {
    const { width, height } = currentBounds();
    const stripVisible = isTabStripVisible();
    const tabOffset = contentTop();
    tabStripView.setBounds({
      x: 0,
      y: 0,
      width,
      height: stripVisible ? (stripExpanded ? height : TAB_STRIP_HEIGHT) : 0,
    });
    tabRevealView.setBounds({
      x: 0,
      y: 0,
      width,
      height: stripVisible ? 0 : TAB_STRIP_REVEAL_ZONE_HEIGHT,
    });
    const placed = tabPanes.layout(panes, { width, height, top: tabOffset });
    for (const pane of placed.panes) {
      const tab = tabs.find((candidate) => candidate.id === pane.tabId);
      if (!tab) continue;
      tab.view.setBounds({ x: pane.x, y: pane.y, width: pane.width, height: pane.height });
    }
    // Tell each page how much of its top the strip now covers (field-preload.js, chromeInsetTop).
    const covered = stripVisible ? tabJoin : 0;
    for (const tab of tabs) sendChromeInset(tab, covered);
    if (placed.divider) {
      dividerView.setBounds(dividerDragging
        ? { x: 0, y: placed.divider.y, width, height: placed.divider.height }
        : placed.divider);
      if (!dividerView.webContents.isDestroyed()) {
        dividerView.webContents.send("divider-at", dividerDragging ? { x: placed.divider.x } : null);
      }
    }
    ensureChromeOnTop();
  };

  const sendChromeInset = (tab, covered, force = false) => {
    if (!force && tab.chromeInset === covered) return;
    const contents = liveContents(tab);
    if (!contents) return;
    tab.chromeInset = covered;
    contents.send("field4-chrome-inset", covered);
  };

  // A tab pressed in the strip: the strip covers the window until it is let go.
  const setStripExpanded = (expanded) => {
    if (stripExpanded === expanded) return;
    stripExpanded = expanded;
    applyLayout();
  };

  const maybeOpenDevTools = (tab) => {
    if (!WITH_DEVTOOLS || !tab || tab.devtoolsOpened) return;
    const contents = liveContents(tab);
    if (!contents) return;
    contents.openDevTools({ mode: "detach" });
    tab.devtoolsOpened = true;
  };

  const activateTab = (tabId) => {
    reapDeadTabs();
    const next = tabs.find((tab) => tab.id === tabId);
    if (!next) return;

    const previous = activeTab();
    tabPanes.showTab(panes, next.id);
    syncActiveTabId();
    diagnosticLog("tab-activated", {
      windowId: win.id,
      previousTabId: previous?.id || null,
      tabId: next.id,
      webContentsId: contentsId(next),
      url: contentsUrl(next),
      shownTabIds: panes.shown.slice(),
    });
    showPanes();
  };

  // After `panes` changed: attach and place the shown views, update the strip and title, and give
  // the focused page the keyboard.
  const showPanes = ({ focus = true } = {}) => {
    syncShownViews();
    applyLayout();
    syncWindowTitle();
    sendTabState();
    const next = activeTab();
    maybeOpenDevTools(next);
    if (focus && next) {
      setImmediate(() => {
        liveContents(next)?.focus();
      });
    }
  };

  const splitTabTo = (tabId, side) => {
    reapDeadTabs();
    if (!tabPanes.splitTab(panes, tabId, side)) return;
    syncActiveTabId();
    diagnosticLog("tab-split", { windowId: win.id, tabId, side, groups: panes.groups, shownTabIds: panes.shown.slice() });
    showPanes();
  };

  const unsplitPanes = () => {
    if (!tabPanes.isSplit(panes)) return;
    tabPanes.unsplit(panes);
    syncActiveTabId();
    diagnosticLog("tab-unsplit", { windowId: win.id, tabId: activeTabId });
    showPanes();
  };

  // A tab dropped in the strip: reordered within its group, or moved into the other one.
  const moveTab = (tabId, group, index) => {
    const shownBefore = panes.shown.join("|");
    if (!tabPanes.moveTab(panes, tabId, Math.floor(Number(group) || 0), Number(index))) return;
    syncActiveTabId();
    if (panes.shown.join("|") === shownBefore) {
      sendTabState();
      return;
    }
    diagnosticLog("tab-moved-group", { windowId: win.id, tabId, groups: panes.groups, shownTabIds: panes.shown.slice() });
    showPanes();
  };

  // A page clicked or typed in becomes the focused pane.
  const focusShownTab = (tab) => {
    const index = tabPanes.paneOf(panes, tab.id);
    if (index < 0 || index === panes.focused) return;
    tabPanes.focusPane(panes, index);
    syncActiveTabId();
    syncWindowTitle();
    sendTabState();
  };

  const closeTab = (tabId) => {
    const index = tabs.findIndex((tab) => tab.id === tabId);
    if (index === -1) return;
    const tab = tabs[index];
    diagnosticLog("tab-close-requested", {
      windowId: win.id,
      tabId: tab.id,
      webContentsId: contentsId(tab),
      url: contentsUrl(tab),
    });

    if (tabs.length === 1 && !tab.remoteOrigin) {
      if (!isWelcomeUrl(tab.url)) {
        tab.url = welcomeUrl;
        tab.title = filenameFromUrl(welcomeUrl);
        setViewBackground(tab.view, colorForUrl(welcomeUrl));
        liveContents(tab)?.loadURL(welcomeUrl);
      }
      activateTab(tab.id);
      return;
    }

    const wasShown = isShownTab(tab);
    tabs.splice(index, 1);

    try {
      win.contentView.removeChildView(tab.view);
    } catch (_) {
      // The tab may be inactive.
    }
    tab.attached = false;
    liveContents(tab)?.destroy();

    // Its pane shows a neighbour from the same group; a side's last tab ends the split.
    tabPanes.removeTab(panes, tabId);
    syncActiveTabId();
    if (!wasShown) {
      sendTabState();
      return;
    }
    if (activeTabId) {
      showPanes();
      return;
    }
    openTab(welcomeUrl);
  };

  const openTab = (
    targetUrl,
    { activate = true, baseUrl = initialUrl, remoteOrigin = null } = {},
  ) => {
    const normalizedUrl = normalizeUrl(targetUrl, baseUrl);
    if (remoteOrigin && !isRemoteFieldUrl(normalizedUrl, remoteOrigin)) return null;
    diagnosticLog("tab-open-requested", {
      windowId: win.id,
      targetUrl: String(targetUrl || ""),
      baseUrl,
      normalizedUrl,
      activate,
      activeTabId,
    });
    const existing = existingTabForDocument(normalizedUrl, remoteOrigin) ||
      (remoteOrigin && tabs.find(tab => tab.remoteOrigin === remoteOrigin && tab.url === normalizedUrl && liveContents(tab)));
    if (existing) {
      diagnosticLog("tab-open-reused", {
        windowId: win.id,
        tabId: existing.id,
        webContentsId: contentsId(existing),
        normalizedUrl,
      });
      activateTab(existing.id);
      return existing;
    }

    const tab = {
      id: `tab-${++nextTabId}`,
      url: normalizedUrl,
      title: tabTitle(normalizedUrl, remoteOrigin),
      remoteOrigin,
      connecting: !!remoteOrigin,
      devtoolsOpened: false,
      view: new WebContentsView({
        webPreferences: {
          contextIsolation: true,
          ...(remoteOrigin
            ? { session: remoteSession(remoteOrigin), sandbox: true }
            // A Field page may hold <webview>s: `Box.web(url, profile = ...)` pages, each in
            // its own profile's session (web-profiles.cjs refuses any other webview).
            : { preload: FIELD_PRELOAD, sandbox: false, webviewTag: true }),
          defaultFontFamily: FIELD_DEFAULT_FONT_FAMILY,
        },
      }),
    };
    diagnosticLog("tab-created", {
      windowId: win.id,
      tabId: tab.id,
      webContentsId: contentsId(tab),
      normalizedUrl,
    });
    setViewBackground(tab.view, colorForUrl(normalizedUrl));
    installPageBackgroundGuard(tab);
    installPageShortcuts(tab.view.webContents);
    installEditableContextMenu(tab.view.webContents);
    if (!remoteOrigin) {
      require("./web-profiles.cjs").installNavigationReports(tab.view.webContents, { log: diagnosticLog });
      require("./user-scripts.cjs").setLog(diagnosticLog);
      require("./user-scripts.cjs").watch(tab.view.webContents);
      require("./web-profiles.cjs").installProfileWebviews(tab.view.webContents, {
        session,
        log: diagnosticLog,
        onNewSession: profile => {
        require("./content-blocker.cjs").contentBlocker()?.attach(profile);
        require("./web-downloads.cjs").watchSession(profile);
      },
      });
    }

    const updateTitle = (url = contentsUrl(tab)) => {
      tab.url = url || tab.url;
      tab.title = tabTitle(tab.url, remoteOrigin);
      setViewBackground(tab.view, colorForUrl(tab.url));
      if (tab.id === activeTabId) {
        syncWindowTitle();
      }
      sendTabState();
    };

    tab.view.webContents.setWindowOpenHandler(({ url }) => {
      diagnosticLog("tab-window-open", {
        windowId: win.id,
        tabId: tab.id,
        webContentsId: contentsId(tab),
        currentUrl: contentsUrl(tab),
        targetUrl: url,
      });
      openTab(url, { activate: true, baseUrl: tab.url, remoteOrigin });
      return { action: "deny" };
    });

    let blockedRemoteRedirect = false;
    tab.view.webContents.on("will-redirect", (event) => {
      if (remoteOrigin && event.isMainFrame && !isRemoteFieldUrl(event.url, remoteOrigin)) {
        blockedRemoteRedirect = tab.connecting;
        event.preventDefault();
      }
    });

    tab.view.webContents.on("will-navigate", (event) => {
      const currentUrl = contentsUrl(tab);
      const target = normalizeUrl(event.url, currentUrl || initialUrl);
      if (remoteOrigin && !isRemoteFieldUrl(target, remoteOrigin)) {
        event.preventDefault();
        return;
      }
      const existing = existingTabForDocument(target, remoteOrigin, tab.id);
      if (existing) {
        diagnosticLog("tab-will-navigate", {
          windowId: win.id,
          tabId: tab.id,
          webContentsId: contentsId(tab),
          currentUrl,
          targetUrl: target,
          decision: "activate-existing-tab",
          existingTabId: existing.id,
        });
        event.preventDefault();
        activateTab(existing.id);
        return;
      }
      if (isWelcomeUrl(currentUrl) && !isWelcomeUrl(target)) {
        diagnosticLog("tab-will-navigate", {
          windowId: win.id,
          tabId: tab.id,
          webContentsId: contentsId(tab),
          currentUrl,
          targetUrl: target,
          decision: "open-new-tab",
        });
        event.preventDefault();
        openTab(target, { activate: true, baseUrl: currentUrl || initialUrl, remoteOrigin });
        return;
      }
      diagnosticLog("tab-will-navigate", {
        windowId: win.id,
        tabId: tab.id,
        webContentsId: contentsId(tab),
        currentUrl,
        targetUrl: target,
        decision: "allow",
      });
      setViewBackground(tab.view, colorForUrl(target));
    });

    const tabDetails = (details = {}) => ({
      windowId: win.id,
      tabId: tab.id,
      webContentsId: contentsId(tab),
      active: tab.id === activeTabId,
      url: contentsUrl(tab),
      ...details,
    });

    tab.view.webContents.on("did-start-loading", () => {
      diagnosticLog("tab-did-start-loading", tabDetails());
    });
    tab.view.webContents.on("did-start-navigation", (details) => {
      diagnosticLog(
        "tab-did-start-navigation",
        tabDetails({
          targetUrl: details.url,
          isMainFrame: details.isMainFrame,
          isSameDocument: details.isSameDocument,
        }),
      );
    });
    tab.view.webContents.on("did-redirect-navigation", (details) => {
      diagnosticLog(
        "tab-did-redirect-navigation",
        tabDetails({
          targetUrl: details.url,
          isMainFrame: details.isMainFrame,
          isSameDocument: details.isSameDocument,
        }),
      );
    });

    tab.view.webContents.on("did-navigate", (_event, url) => {
      tab.connecting = false;
      diagnosticLog("tab-did-navigate", tabDetails({ targetUrl: url }));
      // A new page: the find bar stays open with its query, but the old counts no longer apply.
      // A reloaded document has lost its box highlights, so its box search closes.
      if (tab.find) {
        tab.find.matches = null;
        tab.find.active = 0;
        tab.find.detail = "";
        tab.find.fresh = true;
        if (isDocumentTab(tab)) tab.find.open = false;
        if (tab.id === activeTabId) sendTabState();
      }
      updateTitle(url);
    });
    tab.view.webContents.on("found-in-page", (_event, result) => {
      const find = tab.find;
      if (!find || !find.query || result.requestId !== find.requestId) return;
      if (Number.isFinite(result.matches)) find.matches = result.matches;
      if (Number.isFinite(result.activeMatchOrdinal)) find.active = result.activeMatchOrdinal;
      if (tab.id === activeTabId) sendTabState();
    });
    tab.view.webContents.on("before-input-event", (event, input) => {
      if (input.type !== "keyDown" || input.key !== "Escape" || !tab.find?.open) return;
      if (input.meta || input.control || input.alt || input.shift) return;
      event.preventDefault();
      closeFind(tab);
    });
    tab.view.webContents.on("focus", () => focusShownTab(tab));
    tab.view.webContents.on("did-navigate-in-page", (_event, url) => {
      diagnosticLog("tab-did-navigate-in-page", tabDetails({ targetUrl: url }));
      updateTitle(url);
    });
    tab.view.webContents.on("dom-ready", () => {
      diagnosticLog("tab-dom-ready", tabDetails());
      // A new page starts knowing nothing of the strip over it.
      sendChromeInset(tab, isTabStripVisible() ? tabJoin : 0, true);
    });
    tab.view.webContents.on("did-finish-load", () => {
      diagnosticLog("tab-did-finish-load", tabDetails());
      updateTitle();
      if (tab.id === activeTabId) {
        maybeOpenDevTools(tab);
      }
    });
    tab.view.webContents.on("did-stop-loading", () => {
      diagnosticLog("tab-did-stop-loading", tabDetails());
    });
    tab.view.webContents.on(
      "did-fail-load",
      (_event, errorCode, errorDescription, validatedURL, isMainFrame) => {
        diagnosticLog(
          "tab-did-fail-load",
          tabDetails({
            errorCode,
            errorDescription,
            validatedURL,
            isMainFrame,
          }),
        );
      },
    );
    tab.view.webContents.on("preload-error", (_event, preloadPath, error) => {
      diagnosticLog(
        "tab-preload-error",
        tabDetails({ preloadPath, error: diagnosticError(error) }),
      );
    });
    tab.view.webContents.on("unresponsive", () => {
      diagnosticLog("tab-unresponsive", tabDetails());
      tab.view.webContents
        .getProcessMemoryInfo()
        .then((memory) =>
          diagnosticLog("tab-unresponsive-memory", tabDetails({ memory })),
        )
        .catch((error) =>
          diagnosticLog(
            "tab-unresponsive-memory-error",
            tabDetails({ error: diagnosticError(error) }),
          ),
        );
    });
    tab.view.webContents.on("responsive", () => {
      diagnosticLog("tab-responsive", tabDetails());
    });
    tab.view.webContents.on("render-process-gone", (_event, details) => {
      diagnosticLog("tab-render-process-gone", tabDetails({ ...details }));
    });
    tab.view.webContents.on(
      "console-message",
      (details) => {
        const item = {
          level: details.level,
          message: details.message,
          line: details.lineNumber,
          sourceId: details.sourceId,
        };
        if (
          item.level === "warning" ||
          item.level === "error" ||
          item.level === 2 ||
          item.level === 3
        ) {
          diagnosticLog("tab-console-message", tabDetails(item));
        }
      },
    );

    tabs.push(tab);
    tabPanes.addTab(panes, tab.id);
    if (activate) {
      activateTab(tab.id);
    } else {
      sendTabState();
    }
    diagnosticLog("tab-load-url-called", tabDetails({ targetUrl: normalizedUrl }));
    tab.view.webContents.loadURL(normalizedUrl).then(
      () => diagnosticLog("tab-load-url-resolved", tabDetails()),
      (error) => {
        diagnosticLog(
          "tab-load-url-rejected",
          tabDetails({ error: diagnosticError(error) }),
        );
        tab.connecting = false;
        const contents = liveContents(tab);
        if (!remoteOrigin || !contents || win.isDestroyed()) return;
        if (error.code === "ERR_ABORTED" && !blockedRemoteRedirect) return;
        const certificateCanceled = contents.session !== remoteSessions.get(remoteOrigin);
        closeTab(tab.id);
        if (certificateCanceled) return;
        dialog.showMessageBox(win, {
          type: "error",
          title: "Remote Field connection failed",
          message: `Could not open ${remoteOrigin}`,
          detail: blockedRemoteRedirect
            ? "The server redirected to a different origin. Enter its final Field URL."
            : String(error.code || error.message),
        }).catch(() => {});
      },
    );
    return tab;
  };

  const onRendererDiagnostic = (event, payload) => {
    const tab = tabs.find((candidate) => candidate.view.webContents === event.sender);
    if (!tab) return;
    diagnosticLog("renderer-diagnostic", {
      windowId: win.id,
      tabId: tab.id,
      webContentsId: event.sender.id,
      active: tab.id === activeTabId,
      url: event.sender.getURL() || tab.url,
      payload,
    });
  };
  ipcMain.on("field4-renderer-diagnostic", onRendererDiagnostic);

  const onTabIdentity = (event) => {
    const tab = tabs.find((candidate) => liveContents(candidate) === event.sender);
    if (!tab) return null;
    return {
      windowId: win.id,
      tabId: tab.id,
      webContentsId: event.sender.id,
      active: tab.id === activeTabId,
      // In split view two tabs are visible; `active` is the focused one, `pane` says which side.
      visible: isShownTab(tab),
      pane: tabPanes.paneName(panes, tab.id),
      title: tab.title,
      url: contentsUrl(tab),
      document: (() => {
        try { return new URL(contentsUrl(tab)).searchParams.get("file"); }
        catch (_) { return null; }
      })(),
      utility: isUtilityUrl(contentsUrl(tab)),
      diagnosticLogPath,
    };
  };
  ipcMain.handle("field4-tab-identity", onTabIdentity);

  const onlyFromStrip =
    (handler) =>
    (event, ...args) => {
      if (event.sender !== tabStripView.webContents) return;
      handler(...args);
    };
  const onlyFromChrome =
    (handler) =>
    (event, ...args) => {
      if (
        event.sender !== tabStripView.webContents &&
        event.sender !== tabRevealView.webContents
      )
        return;
      handler(...args);
    };

  const revealTabs = () => {
    if (!win.isFullScreen()) return;
    if (tabStripRevealedInFullScreen) return;
    tabStripRevealedInFullScreen = true;
    applyLayout();
  };

  const hideTabs = () => {
    if (!win.isFullScreen()) return;
    if (!tabStripRevealedInFullScreen) return;
    // In full screen the strip hides when the pointer leaves it; an open find bar keeps it shown.
    if (activeTab()?.find?.open) return;
    tabStripRevealedInFullScreen = false;
    applyLayout();
  };

  const navigateTab = (tab, direction) => {
    const { canGoBack, canGoForward } = historyFlags(tab);
    const contents = liveContents(tab);
    if (!contents) return;
    diagnosticLog("tab-history-navigate", { windowId: win.id, tabId: tab.id, direction, canGoBack, canGoForward });
    if (direction < 0 && canGoBack) contents.navigationHistory.goBack();
    else if (direction > 0 && canGoForward) contents.navigationHistory.goForward();
  };

  // Find in page: Electron's findInPage, driven from the find bar in the tab strip. `fresh` starts a
  // new find session (after the query or the page changed); a follow-up request steps to the next
  // or previous match. Counts come back through the tab's "found-in-page" event.
  //
  // In a document tab the same bar searches boxes instead: a fresh request sends the query to the
  // page and a follow-up steps through its matches; the page answers on "field4-canvas-find-result".
  const runFind = (tab, forward = true) => {
    const contents = liveContents(tab);
    if (!contents || !isFindTab(tab)) return;
    const find = findState(tab);
    if (isDocumentTab(tab)) {
      if (!find.query) {
        find.matches = null;
        find.active = 0;
        find.detail = "";
        sendTabState();
      }
      contents.send(
        "field4-canvas-find",
        find.fresh || !find.query ? { action: "query", query: find.query } : { action: "step", forward },
      );
      find.fresh = !find.query;
      return;
    }
    if (!find.query) {
      contents.stopFindInPage("clearSelection");
      find.matches = null;
      find.active = 0;
      find.fresh = true;
      sendTabState();
      return;
    }
    find.requestId = contents.findInPage(find.query, { forward, findNext: find.fresh });
    find.fresh = false;
  };

  const openFind = (tab) => {
    if (!isFindTab(tab) || tab.id !== activeTabId) return;
    const find = findState(tab);
    find.open = true;
    revealTabs();
    tabStripView.webContents.focus();
    sendTabState({ focusFind: true });
    if (find.query) {
      find.fresh = true;
      runFind(tab, true);
    }
  };

  const stepFind = (tab, forward) => {
    if (!isFindTab(tab)) return;
    const find = findState(tab);
    if (!find.query) {
      openFind(tab);
      return;
    }
    if (!find.open) {
      find.open = true;
      sendTabState();
    }
    runFind(tab, forward);
  };

  const setFindQuery = (tab, text) => {
    if (!isFindTab(tab)) return;
    const find = findState(tab);
    find.query = String(text || "").slice(0, 1000);
    find.fresh = true;
    runFind(tab, true);
  };

  const closeFind = (tab) => {
    const contents = liveContents(tab);
    if (!contents || !tab.find?.open) return;
    const find = tab.find;
    find.open = false;
    find.matches = null;
    find.active = 0;
    find.detail = "";
    find.fresh = true;
    if (isDocumentTab(tab)) {
      contents.send("field4-canvas-find", { action: "close" });
    } else {
      // Keep the active match selected, as a browser does, so Escape leaves you where you found it.
      contents.stopFindInPage("keepSelection");
    }
    sendTabState();
    if (tab.id === activeTabId) contents.focus();
  };

  const setCanvasFindResult = (tab, result) => {
    const find = tab.find;
    if (!find?.open || !result || typeof result !== "object") return;
    const matches = Number(result.matches);
    const active = Number(result.active);
    find.matches = Number.isFinite(matches) && matches >= 0 ? Math.floor(matches) : null;
    find.active = Number.isFinite(active) && active > 0 ? Math.floor(active) : 0;
    find.detail = typeof result.detail === "string" ? result.detail.slice(0, 80) : "";
    if (tab.id === activeTabId) sendTabState();
  };

  const onTabsReady = onlyFromStrip(() => sendTabState());
  const onTabActivate = onlyFromStrip((tabId) => activateTab(tabId));
  const onTabClose = onlyFromStrip((tabId) => closeTab(tabId));
  const onTabMove = onlyFromStrip((tabId, group, index) => moveTab(tabId, group, index));
  const onTabSplit = onlyFromStrip((tabId, side) => splitTabTo(tabId, side === "left" ? "left" : "right"));
  const onTabDrag = onlyFromStrip((phase) => setStripExpanded(phase === "start"));

  const onTabMenu = onlyFromStrip((tabId) => {
    const tab = tabs.find((candidate) => candidate.id === tabId);
    if (!tab) return;
    const split = tabPanes.isSplit(panes);
    const group = tabPanes.groupOf(panes, tabId);
    // Unsplit, a tab can leave for a side of its own only if another tab stays behind.
    const canSplit = split || tabs.length > 1;
    const template = [
      {
        label: split ? "Move to Left Pane" : "Split Left",
        enabled: canSplit && !(split && group === 0),
        click: () => splitTabTo(tabId, "left"),
      },
      {
        label: split ? "Move to Right Pane" : "Split Right",
        enabled: canSplit && !(split && group === 1),
        click: () => splitTabTo(tabId, "right"),
      },
    ];
    if (split) {
      template.push({ label: "Close Split View", click: () => unsplitPanes() });
    }
    template.push({ type: "separator" }, { label: "Close Tab", click: () => closeTab(tabId) });
    Menu.buildFromTemplate(template).popup({ window: win });
  });

  // Pressing the divider grows its view over both panes (applyLayout, while `dividerDragging`) so the
  // drag cannot lose the pointer; moves arrive at pointer rate, and the panes are placed at most once
  // per turn of the event loop. The position is the cursor's own.
  let dividerLayoutQueued = false;
  const onDividerDrag = (event, phase) => {
    if (event.sender !== dividerView.webContents || !tabPanes.isSplit(panes)) return;
    if (phase === "start") {
      dividerDragging = true;
      applyLayout();
      return;
    }
    if (phase === "reset") {
      tabPanes.setRatio(panes, 0.5);
    } else if (phase === "move" || phase === "end") {
      const x = screen.getCursorScreenPoint().x - win.getContentBounds().x;
      tabPanes.setRatio(panes, tabPanes.ratioAt(x, currentBounds().width));
      if (phase === "end") dividerDragging = false;
    } else {
      return;
    }
    if (phase === "end" || phase === "reset") {
      applyLayout();
      sendTabState();
      return;
    }
    if (dividerLayoutQueued) return;
    dividerLayoutQueued = true;
    setImmediate(() => {
      dividerLayoutQueued = false;
      applyLayout();
      sendTabState();
    });
  };
  const onOpenWelcomeTab = onlyFromStrip(() => {
    const existing = tabs.find((tab) => !tab.remoteOrigin && isWelcomeUrl(tab.url));
    if (existing) {
      activateTab(existing.id);
      return;
    }
    openTab(welcomeUrl, { activate: true });
  });
  const onOpenRemoteTab = (event, address) => {
    if (event.sender !== tabStripView.webContents) return;
    let url;
    try {
      url = remoteFieldUrl(address);
    } catch (_) {
      return "Enter an HTTP or HTTPS Field URL without credentials.";
    }
    if (url.pathname === "/" && !url.search && !url.hash) url.pathname = "/welcome";
    openTab(url.href, { remoteOrigin: url.origin });
  };
  let discoveryRequest = null;
  const onDiscoverRemoteFields = (event) => {
    if (event.sender !== tabStripView.webContents) return [];
    discoveryRequest ??= discoverRemoteFields(initialUrl, (url, options) => session.defaultSession.fetch(url, options))
      .finally(() => { discoveryRequest = null; });
    return discoveryRequest;
  };
  const onRevealTabs = onlyFromChrome(() => revealTabs());
  const onHideTabs = onlyFromChrome(() => hideTabs());
  const afterStripCommand = (tab) => {
    // A click in the strip focuses the strip; hand the keyboard back to the page.
    if (tab && tab.id === activeTabId && !tab.find?.open) liveContents(tab)?.focus();
  };
  const onStripNavigate = onlyFromStrip((direction) => {
    const tab = activeTab();
    navigateTab(tab, Math.sign(Number(direction) || 0));
    afterStripCommand(tab);
  });
  const onStripFindQuery = onlyFromStrip((text) => setFindQuery(activeTab(), text));
  const onStripFindStep = onlyFromStrip((forward) => stepFind(activeTab(), !!forward));
  const onStripFindClose = onlyFromStrip(() => closeFind(activeTab()));
  // The same commands from a page's own keys and mouse buttons (field-preload.js).
  const fromPageTab =
    (handler) =>
    (event, ...args) => {
      const tab = tabs.find((candidate) => liveContents(candidate) === event.sender);
      if (!tab || tab.id !== activeTabId || !isPageTab(tab)) return;
      handler(tab, ...args);
    };
  const onPageNavigate = fromPageTab((tab, direction) => navigateTab(tab, Math.sign(Number(direction) || 0)));
  const onPageFindOpen = fromPageTab((tab) => openFind(tab));
  const onPageFindStep = fromPageTab((tab, forward) => stepFind(tab, !!forward));
  // A document tab opens its box search, and reports its matches, from documentSearch.kt.
  const fromDocumentTab =
    (handler) =>
    (event, ...args) => {
      const tab = tabs.find((candidate) => liveContents(candidate) === event.sender);
      if (!tab || !isDocumentTab(tab)) return;
      handler(tab, ...args);
    };
  const onCanvasFindOpen = fromDocumentTab((tab) => openFind(tab));
  const onCanvasFindResult = fromDocumentTab((tab, result) => setCanvasFindResult(tab, result));
  // capturePage() hands back *device* pixels, so on a 2x display a 1644x988 window arrives as a
  // 3288x1976 image. Every step after it -- resize, encode, base64 -- is synchronous on the
  // browser/main thread, which is also the only thread that routes input to the renderers: a
  // millisecond spent here is a millisecond of keystroke latency in every open document (see the
  // canvas-capture note in Main.kt, where this showed up as a periodic Monaco typing hiccup).
  //
  // History displays these as 132x78 thumbnails and a viewport-sized preview, so logical
  // resolution and JPEG are ample. Full-res PNG cost ~540ms and a 2.3MB data URL per shot.
  const screenshotPayload = (image) => {
    if (!image || image.isEmpty()) return null;
    const size = image.getSize();
    if (!size.width || !size.height) return null;

    const logicalWidth = Math.round(size.width / displayScaleFactor(win));
    const targetWidth = Math.max(1, Math.min(HISTORY_SHOT_MAX_WIDTH, logicalWidth));

    const resizeStart = performance.now();
    const scaled =
      targetWidth < size.width
        ? image.resize({ width: targetWidth, quality: HISTORY_SHOT_RESIZE_QUALITY })
        : image;
    const encodeStart = performance.now();
    const jpeg = scaled.toJPEG(HISTORY_SHOT_JPEG_QUALITY);
    if (!jpeg || jpeg.length < 8) return null;
    const base64Start = performance.now();
    const base64 = jpeg.toString("base64");
    const encodedAt = performance.now();

    const scaledSize = scaled.getSize();
    return {
      dataUrl: `data:image/jpeg;base64,${base64}`,
      width: scaledSize.width,
      height: scaledSize.height,
      timings: {
        sourceWidth: size.width,
        outWidth: scaledSize.width,
        bytes: jpeg.length,
        resizeMs: +(encodeStart - resizeStart).toFixed(1),
        encodeMs: +(base64Start - encodeStart).toFixed(1),
        base64Ms: +(encodedAt - base64Start).toFixed(1),
      },
    };
  };
  const captureScreenshotPayload = async (capture) => {
    try {
      const startedAt = performance.now();
      const image = await capture();
      const capturedAt = performance.now();
      const payload = screenshotPayload(image);
      if (payload) {
        payload.timings.captureMs = +(capturedAt - startedAt).toFixed(1);
        payload.timings.mainThreadMs = +(performance.now() - startedAt).toFixed(1);
      }
      return payload;
    } catch (_) {
      return null;
    }
  };
  // A tab that is showing, in either pane of a split, may capture itself and reach its live frames;
  // a hidden tab may not.
  const shownTabFor = (sender) => tabs.find((tab) => isShownTab(tab) && liveContents(tab) === sender) || null;
  const onHistoryCaptureWindow = async (event) => {
    const tab = shownTabFor(event.sender);
    const contents = liveContents(tab);
    if (!contents || event.sender !== contents) return null;
    const payload =
      (await captureScreenshotPayload(() => contents.capturePage())) ||
      (await captureScreenshotPayload(() => win.capturePage()));
    if (payload) diagnosticLog("history-screenshot", payload.timings);
    return payload;
  };

  // This command reaches the user's live tab. The renderer first resolves the box and output
  // channel to one iframe and gives it a unique name; Electron resolves that name again in its
  // frame tree. No independently launched capture page or remote debugging port is involved.
  const onLiveOutputIframe = async (event, request) => {
    const tab = shownTabFor(event.sender);
    const contents = liveContents(tab);
    if (!contents || event.sender !== contents ||
        event.senderFrame?.routingId !== contents.mainFrame.routingId ||
        event.senderFrame?.processId !== contents.mainFrame.processId) {
      throw new Error("The requesting Field tab is no longer visible");
    }
    if (!request || typeof request.id !== "string" ||
        request.frameName !== `field-live-iframe-${request.id}`) {
      throw new Error("Invalid live iframe request");
    }
    // A page with a web profile is a <webview>: its own webContents, which this tab hosts.
    let guest = null;
    if (request.guestId != null) {
      guest = require("electron").webContents.fromId(Number(request.guestId));
      if (!guest || guest.isDestroyed() || guest.hostWebContents !== contents) {
        throw new Error(`Could not find the live webview for ${request.frameName}`);
      }
    }
    const candidates = guest ? [guest.mainFrame] : contents.mainFrame.framesInSubtree.filter(frame =>
      !frame.isDestroyed() && frame !== contents.mainFrame);
    let frames = guest ? candidates : candidates.filter(frame => frame.name === request.frameName);
    // WebFrameMain.name can retain the navigation-time name after an iframe is renamed. Ask each
    // child in its own context; this also works when that child is on another localhost origin.
    if (frames.length === 0) {
      const names = await Promise.all(candidates.map(async frame => {
        try { return await frame.executeJavaScript("window.name"); }
        catch (_) { return null; }
      }));
      frames = candidates.filter((_, index) => names[index] === request.frameName);
    }
    // A unique URL is useful for ordinary already-loaded frames whose page resets window.name.
    // If two frames share it, refuse to guess which one the box/channel phrase meant.
    if (frames.length === 0 && typeof request.frameUrl === "string") {
      frames = candidates.filter(frame => frame.url === request.frameUrl);
    }
    if (frames.length !== 1) {
      throw new Error(`Could not identify one live iframe for ${request.frameName}; found ${frames.length}`);
    }
    const frame = frames[0];
    const timeoutMillis = Math.max(1, Math.min(Number(request.timeoutMillis) || 10000, 120000));
    const work = async () => {
      if (request.operation === "evaluate") {
        const javascript = String(request.javascript || "");
        const source = JSON.stringify(javascript);
        try {
          const result = await frame.executeJavaScript(
            `Promise.resolve((0, eval)(${source})).then(value => JSON.stringify({ value }))`);
          return { value: JSON.parse(result).value, frameUrl: frame.url };
        } catch (error) {
          // A page whose Content-Security-Policy forbids eval (GitHub's does) refuses the wrapper.
          // executeJavaScript itself is not bound by the page's policy and returns the script's
          // last value, so run the script as it is; the value comes back by structured clone.
          if (!/EvalError|unsafe-eval/.test(String(error?.message || error))) throw error;
          const value = await frame.executeJavaScript(javascript);
          return { value: value === undefined ? undefined : JSON.parse(JSON.stringify(value)), frameUrl: frame.url };
        }
      }
      if (request.operation === "screenshot") {
        const rect = request.captureRect;
        if (!rect || ![rect.x, rect.y, rect.width, rect.height].every(Number.isFinite) ||
            rect.width <= 0 || rect.height <= 0 || rect.width > 8192 || rect.height > 8192) {
          throw new Error("Invalid live iframe screenshot rectangle");
        }
        // A <webview> (a page with a web profile) is its own webContents, composited apart from
        // this tab: capture it directly, or the picture may hold the tab's pixels around it only.
        const image = guest
          ? await guest.capturePage()
          : await contents.capturePage({
            x: Math.floor(rect.x), y: Math.floor(rect.y),
            width: Math.ceil(rect.width), height: Math.ceil(rect.height),
          });
        if (!image || image.isEmpty()) throw new Error("Electron captured no visible iframe pixels");
        const size = image.getSize();
        const scale = Math.min(1, 1600 / Math.max(size.width, size.height));
        const bounded = scale < 1
          ? image.resize({ width: Math.max(1, Math.round(size.width * scale)), quality: "best" })
          : image;
        const jpeg = bounded.toJPEG(85);
        return { value: `data:image/jpeg;base64,${jpeg.toString("base64")}`, frameUrl: frame.url };
      }
      if (request.operation === "devtools") {
        // DevTools for the tab, with this frame's <iframe> selected: Chromium resolves a point over
        // an out-of-process frame to its owner element. Its #document, and its entry in Console's
        // context menu, are the framed site. Detached, so the Field canvas keeps its size.
        // inspectElement takes the point in the tab's zoomed pixels.
        const rect = request.captureRect;
        if (!rect || ![rect.x, rect.y, rect.width, rect.height].every(Number.isFinite) ||
            rect.width <= 0 || rect.height <= 0) {
          throw new Error("The iframe has no visible area to inspect");
        }
        if (guest) {
          // A webview has DevTools of its own, showing its page directly.
          guest.openDevTools({ mode: "detach", activate: true });
          return { value: frame.url, frameUrl: frame.url };
        }
        const zoom = contents.getZoomFactor() || 1;
        const x = Math.round((rect.x + rect.width / 2) * zoom);
        const y = Math.round((rect.y + rect.height / 2) * zoom);
        if (!contents.isDevToolsOpened()) contents.openDevTools({ mode: "detach", activate: true });
        contents.inspectElement(x, y);
        contents.devToolsWebContents?.focus();
        return { value: frame.url, frameUrl: frame.url };
      }
      if (request.operation === "head") {
        // A RemoteJS head in this page, for the Javascript boxes under its web() box (page-heads.cjs).
        const value = await require("./page-heads.cjs").injectHead({ frame, contents, guest }, request.frameName,
          String(request.params?.socketUrl || ""), { log: diagnosticLog });
        return { value, frameUrl: frame.url };
      }
      if (request.operation === "blocking") {
        // Content blocking for the site this frame shows: its counts, and an allow-list switch.
        const blocker = require("./content-blocker.cjs").contentBlocker();
        if (!blocker) return { value: { mode: "off", enabled: false }, frameUrl: frame.url };
        const action = String(request.params?.action || "status");
        if (action === "allow" || action === "block") {
          blocker.setAllowed(blocker.statusFor(frame).site, action === "allow");
          frame.reload?.();
        } else if (action !== "status") {
          throw new Error(`Unknown blocking action '${action}'`);
        }
        return { value: blocker.statusFor(frame), frameUrl: frame.url };
      }
      if (request.operation === "cdp") {
        const debug = (guest || contents).debugger;
        if (!debug.isAttached()) debug.attach("1.3");
        const value = await debug.sendCommand(
          String(request.method || ""), request.params || {}, request.sessionId || undefined);
        return { value, frameUrl: frame.url };
      }
      throw new Error(`Unknown live iframe operation '${request.operation}'`);
    };
    let timer;
    try {
      return await Promise.race([
        work(),
        new Promise((_, reject) => {
          timer = setTimeout(() => reject(new Error(`Live iframe command timed out after ${timeoutMillis}ms`)), timeoutMillis);
        }),
      ]);
    } finally {
      clearTimeout(timer);
    }
  };

  ipcMain.on("field4-tabs-ready", onTabsReady);
  ipcMain.on("field4-tabs-activate", onTabActivate);
  ipcMain.on("field4-tabs-close", onTabClose);
  ipcMain.on("field4-tabs-move", onTabMove);
  ipcMain.on("field4-tabs-split", onTabSplit);
  ipcMain.on("field4-tabs-drag", onTabDrag);
  ipcMain.on("field4-tabs-menu", onTabMenu);
  ipcMain.on("field4-tabs-divider", onDividerDrag);
  ipcMain.on("field4-tabs-open-welcome", onOpenWelcomeTab);
  ipcMain.handle("field4-tabs-open-remote", onOpenRemoteTab);
  ipcMain.handle("field4-tabs-discover-remote", onDiscoverRemoteFields);
  ipcMain.on("field4-tabs-reveal", onRevealTabs);
  ipcMain.on("field4-tabs-hide", onHideTabs);
  ipcMain.on("field4-tabs-navigate", onStripNavigate);
  ipcMain.on("field4-tabs-find-query", onStripFindQuery);
  ipcMain.on("field4-tabs-find-step", onStripFindStep);
  ipcMain.on("field4-tabs-find-close", onStripFindClose);
  ipcMain.on("field4-tab-navigate", onPageNavigate);
  ipcMain.on("field4-tab-find-open", onPageFindOpen);
  ipcMain.on("field4-tab-find-step", onPageFindStep);
  ipcMain.on("field4-canvas-find-open", onCanvasFindOpen);
  ipcMain.on("field4-canvas-find-result", onCanvasFindResult);
  ipcMain.removeHandler("field4-history-capture-window");
  ipcMain.handle("field4-history-capture-window", onHistoryCaptureWindow);
  ipcMain.removeHandler("field4-web-profile");
  ipcMain.handle("field4-web-profile", (event, request) => {
    // Only a Field page (never a remote tab or a framed site) may reach a profile's cookies.
    const tab = shownTabFor(event.sender);
    const contents = liveContents(tab);
    if (!contents || event.sender !== contents || tab.remoteOrigin ||
        event.senderFrame?.routingId !== contents.mainFrame.routingId) {
      throw new Error("Web profiles answer only a visible Field tab");
    }
    return require("./web-profiles.cjs").handleProfileRequest(request, event.sender, {
      session,
      log: diagnosticLog,
      onNewSession: profile => {
        require("./content-blocker.cjs").contentBlocker()?.attach(profile);
        require("./web-downloads.cjs").watchSession(profile);
      },
    });
  });
  ipcMain.removeHandler("field4-live-output-iframe");
  ipcMain.handle("field4-live-output-iframe", onLiveOutputIframe);
  ipcMain.removeHandler("field4-microphone-access");
  ipcMain.handle("field4-microphone-access", onMicrophoneAccess);

  const relayout = () => applyLayout();
  const enterFullScreen = () => {
    tabStripRevealedInFullScreen = false;
    applyLayout();
  };
  const leaveFullScreen = () => {
    tabStripRevealedInFullScreen = false;
    applyLayout();
  };
  ["resize", "maximize", "unmaximize"].forEach((eventName) => {
    win.on(eventName, relayout);
  });
  win.on("enter-full-screen", enterFullScreen);
  win.on("leave-full-screen", leaveFullScreen);

  win.on("closed", () => {
    diagnosticLog("window-closed", { windowId: win.id });
    ipcMain.removeListener("field4-tabs-ready", onTabsReady);
    ipcMain.removeListener("field4-tabs-activate", onTabActivate);
    ipcMain.removeListener("field4-tabs-close", onTabClose);
    ipcMain.removeListener("field4-tabs-move", onTabMove);
    ipcMain.removeListener("field4-tabs-split", onTabSplit);
    ipcMain.removeListener("field4-tabs-drag", onTabDrag);
    ipcMain.removeListener("field4-tabs-menu", onTabMenu);
    ipcMain.removeListener("field4-tabs-divider", onDividerDrag);
    ipcMain.removeListener("field4-tabs-open-welcome", onOpenWelcomeTab);
    ipcMain.removeHandler("field4-tabs-open-remote");
    ipcMain.removeHandler("field4-tabs-discover-remote");
    ipcMain.removeListener("field4-tabs-reveal", onRevealTabs);
    ipcMain.removeListener("field4-tabs-hide", onHideTabs);
    ipcMain.removeListener("field4-tabs-navigate", onStripNavigate);
    ipcMain.removeListener("field4-tabs-find-query", onStripFindQuery);
    ipcMain.removeListener("field4-tabs-find-step", onStripFindStep);
    ipcMain.removeListener("field4-tabs-find-close", onStripFindClose);
    ipcMain.removeListener("field4-tab-navigate", onPageNavigate);
    ipcMain.removeListener("field4-tab-find-open", onPageFindOpen);
    ipcMain.removeListener("field4-tab-find-step", onPageFindStep);
    ipcMain.removeListener("field4-canvas-find-open", onCanvasFindOpen);
    ipcMain.removeListener("field4-canvas-find-result", onCanvasFindResult);
    ipcMain.removeHandler("field4-history-capture-window");
    ipcMain.removeHandler("field4-tab-identity");
    ipcMain.removeHandler("field4-kit-folder");
    ipcMain.removeListener("field4-renderer-diagnostic", onRendererDiagnostic);
  });

  const isFieldTab = (tab) => {
    try {
      if (!tab || tab.remoteOrigin) return false;
      const url = new URL(contentsUrl(tab));
      return url.origin === new URL(initialUrl).origin && url.pathname.endsWith('/index.html');
    } catch (_) { return false; }
  };
  const presentationFieldTab = () => (isFieldTab(activeTab()) ? activeTab() : tabs.find(isFieldTab));
  const isFieldServerTab = tab => {
    try { return tab && !tab.remoteOrigin && new URL(contentsUrl(tab)).origin === new URL(initialUrl).origin; }
    catch (_) { return false; }
  };
  const presentationServerTab = () => presentationFieldTab() ||
    (isFieldServerTab(activeTab()) ? activeTab() : tabs.find(isFieldServerTab));
  ipcMain.removeHandler("field4-kit-folder");
  ipcMain.handle("field4-kit-folder", async event => {
    const tab = tabs.find(t => liveContents(t) === event.sender);
    if (!isFieldServerTab(tab) || !isWelcomeUrl(contentsUrl(tab))) throw new Error("Choose kits from Field Welcome");
    const result = await dialog.showOpenDialog(win, {title: "Add a Field kit", properties: ["openDirectory"]});
    return result.canceled ? null : result.filePaths[0];
  });
  const presentationHost = {
    getFieldContents: () => { const tab = presentationFieldTab(); return tab && liveContents(tab); },
    openDocument: name => {
      const tab = presentationServerTab();
      const url = new URL(tab ? contentsUrl(tab) : initialUrl);
      url.pathname = '/index.html'; url.search = new URLSearchParams({file: name}).toString(); url.hash = '';
      return openTab(url.href, {activate: true});
    },
    openPreview: (url) => openTab(url, { activate: true }),
    getFieldUrl: () => {
      const fieldTab = presentationFieldTab();
      return fieldTab ? contentsUrl(fieldTab) : null;
    },
    getFieldInfo: async () => {
      const fieldTab = presentationServerTab();
      const contents = fieldTab && liveContents(fieldTab);
      if (!contents || contents.isDestroyed()) return null;
      return contents.executeJavaScript("fetch('/api/instance-info').then(response => response.ok ? response.json() : null)");
    },
    isFieldContents: (contents) => tabs.some(tab => isFieldTab(tab) && liveContents(tab) === contents),
    enableTypeScript: (paths) => {
      const fieldTab = presentationFieldTab();
      const contents = fieldTab && liveContents(fieldTab);
      if (!contents || contents.isDestroyed()) return;
      const send = () => {
        if (!contents.isDestroyed()) contents.send('field4-presentation-project', paths);
      };
      if (contents.isLoadingMainFrame()) contents.once('did-finish-load', send);
      else send();
    },
    attachSources: (paths) => {
      const fieldTab = presentationFieldTab();
      const contents = fieldTab && liveContents(fieldTab);
      if (!contents || contents.isDestroyed()) return false;
      contents.send('field4-presentation-sources', paths);
      activateTab(fieldTab.id);
      return true;
    },
  };
  require("./presentation").registerFieldHost(win, presentationHost);
  openTab(initialUrl, { activate: true });
  presentWindowOnStartup(win);
  return win;
}

async function logGpuStatus(label) {
  try {
    console.log(`[electron,gpu] ${label} feature status`, app.getGPUFeatureStatus());
  } catch (error) {
    console.warn(`[electron,gpu] ${label} feature status unavailable`, error);
  }

  try {
    console.log(`[electron,gpu] ${label} basic info`, await app.getGPUInfo("basic"));
  } catch (error) {
    console.warn(`[electron,gpu] ${label} basic info unavailable`, error);
  }
}

// A capture Electron (afield.tools.docs.ElectronCaptureBrowser) is owned by the Field JVM that launched it,
// and a JVM that dies without running its shutdown hooks would otherwise leave it running forever.
const ownerPid = Number(process.env.FIELD_ELECTRON_OWNER_PID || 0);
if (ownerPid > 0) {
  setInterval(() => {
    try {
      process.kill(ownerPid, 0);
    } catch (_) {
      app.quit();
    }
  }, 2000).unref();
}

app.whenReady().then(() => {
  initializeDiagnosticLog();
  if (LOG_GPU_STATUS) {
    logChromiumGpuSwitches();
  }
  installDockIcon();
  installAppMenu();
  // The desktop server uses a self-signed development certificate. Remote tabs have their
  // own sessions and use Chromium verification or a certificate the user explicitly trusts.
  const loopbackHosts = new Set(["localhost", "127.0.0.1", "::1"]);
  session.defaultSession.setCertificateVerifyProc(({ hostname }, callback) => {
    callback(loopbackHosts.has(hostname) ? 0 : -3);
  });
  require("./presentation").install();
  require("./rtt-view-host").install();
  require("./aaaframe-sign-in").install();
  // Output-area iframes show sites that refuse framing (X-Frame-Options, CSP frame-ancestors).
  require("./framing-relief.cjs").installFramingRelief(
    session.defaultSession,
    process.env.APP_URL || "https://localhost:9092/welcome",
    diagnosticLog,
  );
  // Downloads from web() pages land in the document's files (web-downloads.cjs).
  require("./web-downloads.cjs").configure({ fieldUrl: process.env.APP_URL || "https://localhost:9092/welcome", log: diagnosticLog });
  require("./web-downloads.cjs").watchSession(session.defaultSession);
  // Ads and trackers in framed and presented sites, on the same webRequest pipeline.
  require("./content-blocker.cjs").installContentBlocker(
    session.defaultSession,
    process.env.APP_URL || "https://localhost:9092/welcome",
    { app, log: diagnosticLog },
  ).catch(error => diagnosticLog("content-blocker-install-failed", { error: String(error?.stack || error) }));
  createMainWindow();
  if (process.env.FIELD_PRESENTATION_PROJECT) {
    require("./presentation").openPresentation(process.env.FIELD_PRESENTATION_PROJECT)
      .catch(error => console.error("[presentation]", error));
  }
  if (LOG_GPU_STATUS) {
    setTimeout(() => logGpuStatus("delayed"), 2000);
  }
});

app.on("activate", () => {
  if (BrowserWindow.getAllWindows().length === 0) {
    createMainWindow();
  }
});

app.on("window-all-closed", () => {
  diagnosticLog("desktop-window-all-closed");
  app.quit();
});

app.on("before-quit", () => {
  diagnosticLog("desktop-before-quit");
  diagnosticLogStream?.end();
});
