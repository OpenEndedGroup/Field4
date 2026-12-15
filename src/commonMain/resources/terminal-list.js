// The terminals afield/app/server/terminal.kt is holding, each with Open and Kill: closing a
// terminal's page only detaches it, so this list is where a detached one is found and ended.
// `/terminals.html` is the whole page; the Routines page mounts it where the running-terminal cap
// refuses a new one.
//
//   import { terminalList } from "/terminal-list.js";
//   container.append(terminalList({ refreshMs: 3000, onChange: list => ... }));

const STYLE = `
.terminal-list { display: grid; gap: 6px; }
.terminal-list .terminal-row { display: grid; grid-template-columns: 1fr auto; gap: 4px 12px; align-items: center;
  padding: 8px 10px; border: 1px solid rgba(255,255,255,.12); border-radius: 8px; }
.terminal-list .terminal-row.exited { opacity: .55; }
.terminal-list .terminal-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.terminal-list .terminal-meta { grid-column: 1; opacity: .7; font-size: .9em; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.terminal-list .terminal-meta .detached { color: #e5a00d; }
.terminal-list .terminal-actions { grid-column: 2; grid-row: 1 / span 2; display: flex; gap: 6px; }
.terminal-list button, .terminal-list a.terminal-open { font: inherit; color: inherit; background: rgba(255,255,255,.06);
  border: 1px solid rgba(255,255,255,.2); border-radius: 5px; padding: 3px 10px; cursor: pointer; text-decoration: none; }
.terminal-list button.terminal-kill:hover { border-color: #ff5a5a; color: #ff8a8a; }
.terminal-list .terminal-empty { opacity: .7; }
`;

function ensureStyle() {
  if (document.getElementById("terminal-list-style")) return;
  const style = document.createElement("style");
  style.id = "terminal-list-style";
  style.textContent = STYLE;
  document.head.append(style);
}

function node(tag, attrs = {}, ...children) {
  const n = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v == null) continue;
    if (k === "text") n.textContent = v;
    else if (k.startsWith("on")) n.addEventListener(k.slice(2), v);
    else n.setAttribute(k, v);
  }
  n.append(...children.flat().filter(c => c != null));
  return n;
}

/** "3m", "2h 05m", "1d 4h": how long ago [ms] was. */
export function ago(ms) {
  const s = Math.max(0, Math.round((Date.now() - ms) / 1000));
  if (s < 60) return `${s}s`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m}m`;
  const h = Math.floor(m / 60);
  if (h < 24) return `${h}h ${String(m % 60).padStart(2, "0")}m`;
  return `${Math.floor(h / 24)}d ${h % 24}h`;
}

export async function fetchTerminals() {
  const response = await fetch("/api/terminal");
  if (!response.ok) throw new Error(`${response.status} ${await response.text()}`);
  return response.json();
}

export async function killTerminal(id) {
  const response = await fetch(`/api/terminal/${encodeURIComponent(id)}/kill`, { method: "POST" });
  if (!response.ok) throw new Error(`${response.status} ${await response.text()}`);
  return response.json();
}

function row(info, refresh) {
  const url = `/terminal.html?id=${encodeURIComponent(info.id)}`;
  const state = !info.running ? `exited ${info.exitCode ?? ""}`.trim()
    : info.viewers > 0 ? `open in ${info.viewers} page${info.viewers === 1 ? "" : "s"}` : null;
  const quiet = info.running && info.lastOutputAtEpochMs ? ` · last output ${ago(info.lastOutputAtEpochMs)} ago` : "";
  const meta = node("div", { class: "terminal-meta", title: info.directory },
    state ? state : node("span", { class: "detached", text: "detached, no page open" }),
    ` · started ${ago(info.startedAtEpochMs)} ago${quiet} · ${info.kind} · ${info.directory}`);
  const kill = info.running ? node("button", { class: "terminal-kill", type: "button", text: "Kill",
    title: "end the process and everything it started",
    onclick: async (event) => {
      if (!confirm(`End "${info.title}"?`)) return;
      event.target.disabled = true;
      try { await killTerminal(info.id); } catch (error) { alert(String(error.message || error)); }
      // The process takes a moment to exit; the reader thread marks it then.
      setTimeout(refresh, 400);
    } }) : null;
  return node("div", { class: `terminal-row${info.running ? "" : " exited"}`, "data-terminal-id": info.id },
    node("div", { class: "terminal-title", text: info.title, title: info.title }),
    node("div", { class: "terminal-actions" },
      node("a", { class: "terminal-open", href: url, target: "_blank", rel: "noopener", text: "Open" }), kill),
    meta);
}

/**
 * An element listing the terminals, running ones first, refreshed every [refreshMs] while it is in
 * the document. [onlyRunning] leaves out the exited ones Field still keeps; [onChange] gets each list.
 */
export function terminalList({ refreshMs = 3000, onlyRunning = false, onChange = null } = {}) {
  ensureStyle();
  const root = node("div", { class: "terminal-list" }, node("div", { class: "terminal-empty", text: "Reading…" }));
  let timer = null;
  const refresh = async () => {
    try {
      const list = (await fetchTerminals())
        .filter(t => !onlyRunning || t.running)
        .sort((a, b) => (b.running - a.running) || (b.startedAtEpochMs - a.startedAtEpochMs));
      root.replaceChildren(...(list.length ? list.map(t => row(t, refresh))
        : [node("div", { class: "terminal-empty", text: onlyRunning ? "No terminals are running." : "Field holds no terminals." })]));
      onChange?.(list);
    } catch (error) {
      root.replaceChildren(node("div", { class: "terminal-empty", text: `Could not list terminals: ${error.message || error}` }));
    }
  };
  refresh();
  if (refreshMs > 0) timer = setInterval(() => { if (root.isConnected) refresh(); else clearInterval(timer); }, refreshMs);
  root.refresh = refresh;
  return root;
}
