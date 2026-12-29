import { send, sendWithReply } from "./afield.mjs";
import { profileHeatLines } from "./profileTimelineModel.js";

const LineHeatmap = (() => {
    let nextCountClass = 1; // each editor writes its own counts
    const STATE = new WeakMap();
    let requestSerial = 0;

    const LEVELS = 12;
    const HEATMAP_INSET_PX = 3;
    const HEATMAP_OVERHANG_PX = 10; // how far a band or bar runs past the number: the number's own box must not change, or it moves
    const STORAGE_KEYS = {
        churn: "afield.lineHeatmap.historyChurn.visible",
        exec: "afield.lineHeatmap.executionHistory.visible",
        live: "afield.lineHeatmap.liveLineHeat.visible"
    };
    // Live line heat (afield.runtime.bytecode.LineHeat): a line's heat is its execution count,
    // decaying with LIVE_TAU_MS; levels are log-scaled against a reference that decays more slowly,
    // so a line that stops running cools through the ramp and then disappears.
    const LIVE_TAU_MS = 800;
    const LIVE_REF_TAU_MS = 4000;
    const LIVE_FLOOR = 0.05;
    const LIVE_TICK_MS = 100;
    const LIVE_WATCH_REFRESH_MS = 5000;

    function clamp01(v) {
        return Math.max(0, Math.min(1, Number(v) || 0));
    }

    function lerp(a, b, t) {
        return a + (b - a) * t;
    }

    function interpolateStops(stops, t) {
        const value = clamp01(t);
        for (let i = 1; i < stops.length; i += 1) {
            const prev = stops[i - 1];
            const next = stops[i];
            if (value <= next[0]) {
                const local = (value - prev[0]) / Math.max(0.000001, next[0] - prev[0]);
                return [
                    lerp(prev[1][0], next[1][0], local),
                    lerp(prev[1][1], next[1][1], local),
                    lerp(prev[1][2], next[1][2], local)
                ];
            }
        }
        return stops[stops.length - 1][1];
    }

    function rybToRgb([r, y, b]) {
        const white = [1, 1, 1];
        const red = [1, 0, 0];
        const yellow = [1, 1, 0];
        const blue = [0.163, 0.373, 0.6];
        const violet = [0.5, 0, 0.5];
        const orange = [1, 0.5, 0];
        const green = [0, 0.66, 0.2];
        const black = [0.2, 0.094, 0];

        const c000 = white.map((v, i) => lerp(v, blue[i], b));
        const c100 = red.map((v, i) => lerp(v, violet[i], b));
        const c010 = yellow.map((v, i) => lerp(v, green[i], b));
        const c110 = orange.map((v, i) => lerp(v, black[i], b));
        const c00 = c000.map((v, i) => lerp(v, c100[i], r));
        const c10 = c010.map((v, i) => lerp(v, c110[i], r));
        return c00.map((v, i) => lerp(v, c10[i], y));
    }

    function rybHeatColor(level, alpha = 0.62) {
        const t = LEVELS <= 1 ? 0 : (level - 1) / (LEVELS - 1);
        const ryb = interpolateStops([
            [0.0, [0.0, 0.0, 1.0]],
            [0.55, [0.0, 1.0, 0.0]],
            [0.75, [1.0, 0.55, 0.0]],
            [1.0, [1.0, 0.0, 0.0]]
        ], t);
        const rgb = rybToRgb(ryb).map((v) => Math.round(clamp01(v) * 255));
        return `rgba(${rgb[0]}, ${rgb[1]}, ${rgb[2]}, ${alpha})`;
    }

    function storedVisible(kind) {
        try {
            return window.localStorage?.getItem(STORAGE_KEYS[kind]) === "true";
        } catch (_) {
            return false;
        }
    }

    function storeVisible(kind, value) {
        try {
            window.localStorage?.setItem(STORAGE_KEYS[kind], value ? "true" : "false");
        } catch (_) {
        }
    }

    function ensureStyles() {
        if (document.getElementById("afield-line-heatmap-styles")) return;
        const style = document.createElement("style");
        style.id = "afield-line-heatmap-styles";
        const rules = [];
        rules.push(`
.monaco-editor .line-numbers.afield-line-heat {
    --afield-line-heatmap-inset: ${HEATMAP_INSET_PX}px;
    --afield-line-heat-color: transparent;
    border-radius: 0;
    background: transparent;
}
.monaco-editor .line-numbers.afield-line-heat::before {
    content: "";
    position: absolute;
    top: 0;
    right: -${HEATMAP_OVERHANG_PX}px;
    bottom: 0;
    left: var(--afield-line-heatmap-inset);
    background: var(--afield-line-heat-color);
    pointer-events: none;
}
.monaco-editor .line-numbers.afield-line-heat-exec::after {
    content: "";
    position: absolute;
    left: calc(var(--afield-line-heatmap-inset) + 2px);
    bottom: 1px;
    height: 2px;
    width: calc((100% + ${HEATMAP_OVERHANG_PX - HEATMAP_INSET_PX - 2}px) * var(--afield-exec-bar-width, 0));
    background: var(--afield-exec-bar-color, transparent);
    pointer-events: none;
}
.monaco-editor .line-numbers.afield-line-heat.afield-line-heat-live {
    background: linear-gradient(to right, transparent 0 var(--afield-line-heatmap-inset), var(--afield-live-heat-color, transparent) var(--afield-line-heatmap-inset));
}
.monaco-editor .afield-line-heat-unreached {
    opacity: 0.38;
    filter: grayscale(1);
}
.monaco-editor .afield-line-heat-count::after {
    position: absolute;
    padding-left: 1em;
    white-space: pre;
    opacity: 0.62;
    font-size: 85%;
    font-style: normal;
    pointer-events: none;
}
.monaco-editor .afield-line-heat-pixels {
    background: rgba(255, 122, 24, 0.20);
}
.monaco-editor .afield-profile-heat {
    width: 6px !important;
    margin-left: 3px;
    pointer-events: none;
}
`);
        for (let i = 1; i <= LEVELS; i += 1) {
            const color = rybHeatColor(i, 0.58);
            const execColor = rybHeatColor(i, 0.88);
            const execWidth = Math.max(12, Math.round((i / LEVELS) * 100));
            rules.push(`
.monaco-editor .line-numbers.afield-line-heat-churn-${i} {
    --afield-line-heat-color: ${color};
}
.monaco-editor .line-numbers.afield-line-heat-exec-${i} {
    --afield-exec-bar-width: ${execWidth / 100};
    --afield-exec-bar-color: ${execColor};
}
.monaco-editor .line-numbers.afield-line-heat-live-${i} {
    --afield-live-heat-color: ${rybHeatColor(i, 0.30 + 0.55 * i / LEVELS)};
}
.monaco-editor .afield-profile-heat-cpu-${i} {
    background: rgba(72, 201, 255, ${0.14 + 0.86 * i / LEVELS});
}
.monaco-editor .afield-profile-heat-allocation-${i} {
    background: rgba(215, 173, 121, ${0.14 + 0.86 * i / LEVELS});
}`);
        }
        style.textContent = rules.join("\n");
        document.head.appendChild(style);
    }

    function stateFor(editor) {
        let state = STATE.get(editor);
        if (!state) {
            state = {
                churnDecorations: editor.createDecorationsCollection([]),
                execDecorations: editor.createDecorationsCollection([]),
                profileDecorations: editor.createDecorationsCollection([]),
                liveDecorations: editor.createDecorationsCollection([]),
                profile: null,
                live: { countClass: `afield-line-heat-count-${nextCountClass++}`, style: null, key: null, lines: new Map(), unreached: new Set(), absent: new Set(), note: "", ref: 0, last: 0, timer: null },
                pixelLine: 0,
                liveWatchKey: null,
                liveWatchSentAt: 0,
                churnLines: [],
                requestId: 0,
                execRequestId: 0,
                refreshTimer: null,
                visible: {
                    churn: storedVisible("churn"),
                    exec: storedVisible("exec"),
                    live: storedVisible("live")
                }
            };
            STATE.set(editor, state);
        }
        return state;
    }

    function selectedContext(editor) {
        const selected = window.currentSelectedCode || [];
        if (!editor || !editor.getModel || !selected || selected.length !== 1) return null;
        const uid = selected[0] && selected[0].uid;
        const property = String(window.currentSelectedProperty || window.selectedProperty || "code");
        const model = editor.getModel();
        if (!uid || !property || !model) return null;
        return {
            uid,
            property,
            text: model.getValue()
        };
    }

    function rpc(name, payload) {
        return new Promise((resolve) => {
            const callbackName = `line-heatmap-${name}-${Date.now()}-${requestSerial++}`;
            sendWithReply(name, payload || {}, callbackName, (_message, response) => {
                resolve(response || {});
            });
        });
    }

    function level(value, min, max) {
        const v = Number(value) || 0;
        const lo = Number(min) || 0;
        const m = Number(max) || 0;
        if (v <= 0 || m <= 0) return 0;
        if (m <= lo) return 1;
        const normalized = (Math.log1p(v) - Math.log1p(lo)) / Math.max(0.000001, Math.log1p(m) - Math.log1p(lo));
        return Math.max(1, Math.min(LEVELS, Math.round(normalized * (LEVELS - 1)) + 1));
    }

    function escapeHtml(text) {
        return String(text || "").replace(/[&<>"']/g, (ch) => ({
            "&": "&amp;",
            "<": "&lt;",
            ">": "&gt;",
            '"': "&quot;",
            "'": "&#39;"
        })[ch]);
    }

    function heatmapHoverLabel(title) {
        return {
            value: `<span style="font-size:70%">${escapeHtml(title)}</span>`,
            supportHtml: true
        };
    }

    function buildDecorations(lines, kind) {
        const values = lines.map((item) => Number(item.score || item.count || 0)).filter((v) => v > 0);
        const min = values.length ? Math.min(...values) : 0;
        const max = values.length ? Math.max(...values) : 0;
        return lines.map((item) => {
            const line = Math.max(1, Number(item.line) || 1);
            const score = Number(item.score || item.count || 0);
            const l = level(score, min, max);
            if (l <= 0) return null;
            const title = kind === "churn"
                ? `recent churn ${score.toFixed(2)} (${Number(item.count || 0)} changes)`
                : `execution activity ${Math.round(score)}`;
            return {
                range: new monaco.Range(line, 1, line, 1),
                options: {
                    isWholeLine: true,
                    lineNumberClassName: `afield-line-heat afield-line-heat-${kind} afield-line-heat-${kind}-${l}`,
                    stickiness: 1,
                    hoverMessage: heatmapHoverLabel(title)
                }
            };
        }).filter(Boolean);
    }

    async function refreshChurn(editor) {
        ensureStyles();
        const state = stateFor(editor);
        if (!state.visible.churn) {
            state.churnLines = [];
            state.churnDecorations.set([]);
            return;
        }
        const context = selectedContext(editor);
        if (!context) {
            state.churnLines = [];
            state.churnDecorations.set([]);
            return;
        }
        const requestId = ++state.requestId;
        const response = await rpc("history-line-churn", {
            uid: context.uid,
            property: context.property,
            propertyText: context.text,
            maxVersions: 160
        });
        if (requestId !== state.requestId) return;
        if (response.uid !== context.uid || response.property !== context.property) return;
        state.churnLines = Array.isArray(response.lines) ? response.lines : [];
        state.churnDecorations.set(buildDecorations(state.churnLines, "churn"));
    }

    async function refreshExecution(editor) {
        ensureStyles();
        const state = stateFor(editor);
        if (!state.visible.exec) {
            state.execDecorations.set([]);
            return;
        }
        const context = selectedContext(editor);
        if (!context) {
            state.execDecorations.set([]);
            return;
        }
        const requestId = ++state.execRequestId;
        const response = await rpc("transcript-line-activity", {
            uid: context.uid,
            property: context.property,
            propertyText: context.text,
            maxEntries: 4000
        });
        if (requestId !== state.execRequestId) return;
        if (response.uid !== context.uid || response.property !== context.property) return;
        state.execDecorations.set(buildDecorations(Array.isArray(response.lines) ? response.lines : [], "exec"));
    }

    function refresh(editor) {
        if (!editor) return;
        syncLiveWatch(editor);
        refreshProfile(editor);
        refreshExecution(editor);
        refreshChurn(editor);
    }

    function scheduleRefresh(editor, includeChurn = false) {
        if (!editor) return;
        syncLiveWatch(editor);
        refreshProfile(editor);
        const state = stateFor(editor);
        if (state.refreshTimer != null) clearTimeout(state.refreshTimer);
        state.refreshTimer = setTimeout(() => {
            state.refreshTimer = null;
            refreshExecution(editor);
            if (includeChurn) refreshChurn(editor);
        }, includeChurn ? 260 : 80);
    }

    function install(editor) {
        if (!editor || editor._afieldLineHeatmapInstalled) return;
        editor._afieldLineHeatmapInstalled = true;
        ensureStyles();
        stateFor(editor);
        installActions(editor);
        // The editor can change models or rewrite the current one when navigating between boxes.
        editor.onDidChangeModelContent(() => {
            stateFor(editor).profileDecorations.clear();
            clearLive(editor);
            scheduleRefresh(editor, true);
        });
        editor.onDidChangeModel(() => scheduleRefresh(editor, true));
        setTimeout(() => refresh(editor), 0);
    }

    function refreshProfile(editor) {
        if (!editor) return;
        const state = stateFor(editor), profile = state.profile;
        const lines = profileHeatLines(profile?.sources || [], selectedContext(editor));
        state.profileDecorations.set(lines.map(({line, weight, fraction, level}) => ({
            range: new monaco.Range(line, 1, line, 1),
            options: {
                isWholeLine: true, stickiness: 1,
                linesDecorationsClassName: `afield-profile-heat afield-profile-heat-${profile.kind}-${level}`,
                hoverMessage: {value: [
                    profile.kind === "cpu" ? `${weight} CPU samples` : `${(weight/1048576).toFixed(2)} MiB estimated allocation`,
                    `${(fraction*100).toFixed(1)}% of this box's hottest mapped line`,
                    `${profile.range[0].toFixed(2)}–${profile.range[1].toFixed(2)} ms · ${profile.self ? "top frame only" : "including callees"}`,
                    "Sampled evidence, not an exact line timer."
                ].join(" · ")}
            }
        })));
    }

    // FNV-1a over UTF-16 units with \r\n read as \n: LineHeat.codeHash on the server.
    function codeHash(text) {
        const s = String(text || "");
        let h = 0x811c9dc5 | 0;
        for (let i = 0; i < s.length; i += 1) {
            const c = s.charCodeAt(i);
            if (c === 13 && s.charCodeAt(i + 1) === 10) continue;
            h = Math.imul(h ^ c, 16777619);
        }
        return h | 0;
    }

    // Tell the server which box this editor has open while live heat is shown (it instruments that
    // box from its next run); re-sent now and then so a reconnected socket is watching again.
    function syncLiveWatch(editor, force = false) {
        if (!editor) return;
        const state = stateFor(editor);
        const context = state.visible.live ? selectedContext(editor) : null;
        const key = context ? `${context.uid}\u001f${context.property}` : null;
        const now = Date.now();
        if (key !== state.live.key) { clearLive(editor); state.pixelLine = 0; }
        state.live.key = key;
        if (key === state.liveWatchKey && !force && (key === null || now - state.liveWatchSentAt < LIVE_WATCH_REFRESH_MS)) return;
        state.liveWatchKey = key;
        state.liveWatchSentAt = now;
        if (context) send("line-heat-watch", { uid: context.uid, property: context.property, on: true });
        else send("line-heat-watch", { uid: "", property: "code", on: false });
    }

    function clearLive(editor) {
        const state = stateFor(editor);
        state.live.lines.clear();
        state.live.unreached = new Set();
        state.live.absent = new Set();
        state.live.note = "";
        state.live.ref = 0;
        if (state.live.timer != null) { clearInterval(state.live.timer); state.live.timer = null; }
        state.liveDecorations.clear();
    }

    // A shader's counts run from tens to hundreds of millions, where a scale from 1 calls everything hot, so its ramp
    // covers the four powers of ten below the hottest line.
    function liveLevel(entry, ref) {
        const heat = entry.heat;
        if (heat <= 0 || ref <= 0 || (entry.shader && heat < LIVE_FLOOR)) return 0;
        const t = entry.shader ? clamp01(1 + Math.log10(heat / ref) / 4) : Math.log1p(heat) / Math.max(0.000001, Math.log1p(ref));
        return Math.max(1, Math.min(LEVELS, Math.round(t * (LEVELS - 1)) + 1));
    }

    function paintLive(editor) {
        const state = stateFor(editor), live = state.live;
        const now = Date.now();
        const dt = live.last ? now - live.last : 0;
        live.last = now;
        const decay = Math.exp(-dt / LIVE_TAU_MS);
        let peak = 0;
        for (const [line, entry] of live.lines) {
            entry.heat *= decay;
            // A shader line keeps its printed count when it cools: the count is of the last frame, not of now.
            if (entry.heat < LIVE_FLOOR && !entry.label) live.lines.delete(line);
            else peak = Math.max(peak, entry.heat);
        }
        live.ref = Math.max(peak, live.ref * Math.exp(-dt / LIVE_REF_TAU_MS));
        const decorations = [];
        const counts = [];
        const model = editor.getModel();
        const lineCount = model ? model.getLineCount() : 0;
        for (const [line, entry] of live.lines) {
            const l = liveLevel(entry, live.ref);
            if (l <= 0 && !entry.label) continue;
            decorations.push({
                range: new monaco.Range(line, 1, line, 1),
                options: {
                    isWholeLine: true,
                    stickiness: 1,
                    ...(l > 0 ? { lineNumberClassName: `afield-line-heat afield-line-heat-live afield-line-heat-live-${l}` } : {}),
                    hoverMessage: heatmapHoverLabel(entry.detail || `line heat: ${entry.total} executions since watching (+${entry.delta} last update)`)
                }
            });
            if (entry.label && line <= lineCount) counts.push([line, entry.label]);
        }
        for (const [lines, why] of [[live.unreached, "never reached"], [live.absent, "not in the compiled shader: nothing calls this function, or an #if leaves it out"]]) {
            for (const line of lines) {
                if (line > lineCount) continue;
                decorations.push({
                    range: new monaco.Range(line, 1, line, model.getLineMaxColumn(line)),
                    options: { stickiness: 1, inlineClassName: "afield-line-heat-unreached", hoverMessage: heatmapHoverLabel(why) }
                });
            }
        }
        if (live.note && lineCount > 0) {
            decorations.push({ range: new monaco.Range(1, 1, 1, 1), options: { isWholeLine: true, hoverMessage: heatmapHoverLabel(live.note) } });
            if (live.lines.size === 0) counts.push([1, live.note]);
        }
        if (state.pixelLine > 0 && state.pixelLine <= lineCount) {
            decorations.push({
                range: new monaco.Range(state.pixelLine, 1, state.pixelLine, 1),
                options: { isWholeLine: true, className: "afield-line-heat-pixels" }
            });
        }
        writeCounts(state, counts);
        for (const [line] of counts) decorations.push(countAfter(model, line, live.countClass));
        state.liveDecorations.set(decorations);
        if (peak < LIVE_FLOOR && live.timer != null) { clearInterval(live.timer); live.timer = null; }
    }

    // A count drawn after the end of a line, out of the way of the cursor. It is CSS content and not Monaco's injected
    // text: word wrap counts injected text as part of the line, so lines would reflow as counts come and go while typing.
    function countAfter(model, line, name) {
        const end = model.getLineMaxColumn(line);
        return {
            range: new monaco.Range(line, end, line, end),
            options: { showIfCollapsed: true, afterContentClassName: `afield-line-heat-count ${name}-${line}` }
        };
    }

    function writeCounts(state, counts) {
        const live = state.live;
        if (!live.style) {
            live.style = document.createElement("style");
            document.head.appendChild(live.style);
        }
        const css = counts.map(([line, text]) => `.${live.countClass}-${line}::after { content: ${JSON.stringify(text)}; }`).join("\n");
        if (live.style.textContent !== css) live.style.textContent = css;
    }

    // Light the pixels whose fragment shader reaches `line`; the same line again, or 0, puts the picture back.
    function showPixels(editor, line) {
        const state = stateFor(editor);
        const context = selectedContext(editor);
        if (!context || context.property !== "fragment") return false;
        if (!state.visible.live) setVisible(editor, "live", true);
        state.pixelLine = line === state.pixelLine ? 0 : line;
        send("shader-line-pixels", { uid: context.uid, property: context.property, line: state.pixelLine });
        paintLive(editor);
        return true;
    }

    // One `line-heat` update (LineHeatUpdate). Dropped unless it is for the box and property this
    // editor shows and was mapped onto exactly the text the editor holds now.
    function applyLiveHeat(payload) {
        const editor = window.globalEditor;
        if (!editor || !payload) return false;
        install(editor);
        const state = stateFor(editor);
        if (!state.visible.live) return false;
        const context = selectedContext(editor);
        if (!context || context.uid !== String(payload.uid || "") || context.property !== String(payload.property || "code")) return false;
        if (codeHash(context.text) !== (Number(payload.codeHash) | 0)) { clearLive(editor); return false; }
        const live = state.live;
        if (live.lines.size === 0) live.last = Date.now();
        for (const item of Array.isArray(payload.lines) ? payload.lines : []) {
            const line = Number(item.line) || 0;
            const delta = Number(item.delta) || 0;
            const label = String(item.label || "");
            if (line < 1 || (delta <= 0 && !live.lines.has(line))) continue;
            const entry = live.lines.get(line) || { heat: 0, total: 0, delta: 0 };
            entry.heat += delta;
            entry.delta = delta;
            entry.label = label;
            entry.detail = String(item.detail || "");
            entry.shader = entry.detail !== ""; // only a shader's lines come with one
            entry.total = Number(item.total) || entry.total + delta;
            live.lines.set(line, entry);
        }
        live.unreached = new Set(payload.unreached || []);
        live.absent = new Set(payload.absent || []);
        live.note = String(payload.note || "");
        ensureStyles();
        paintLive(editor);
        if (live.timer == null && live.lines.size > 0) live.timer = setInterval(() => paintLive(editor), LIVE_TICK_MS);
        return true;
    }

    // Ephemeral capture data, independent of the persisted churn / execution-density toggles.
    function setProfile(editor, profile) {
        if (!editor) return;
        install(editor);
        stateFor(editor).profile = profile;
        refreshProfile(editor);
    }

    function setVisible(editor, kind, value) {
        if (!editor || (kind !== "churn" && kind !== "exec" && kind !== "live")) return;
        const state = stateFor(editor);
        state.visible[kind] = !!value;
        storeVisible(kind, state.visible[kind]);
        if (kind === "live") {
            if (!state.visible.live) clearLive(editor);
            syncLiveWatch(editor, true);
            return;
        }
        if (!state.visible[kind]) {
            if (kind === "churn") state.churnDecorations.set([]);
            else state.execDecorations.set([]);
            return;
        }
        if (kind === "churn") refreshChurn(editor);
        else refreshExecution(editor);
    }

    function toggleVisible(editor, kind) {
        const state = stateFor(editor);
        setVisible(editor, kind, !state.visible[kind]);
    }

    function installActions(editor) {
        if (!editor || editor._afieldLineHeatmapActionsInstalled || typeof editor.addAction !== "function") return;
        editor._afieldLineHeatmapActionsInstalled = true;
        // Monaco drops fields it does not know, so the command palette looks a command's documentation up here.
        const addDocumentedAction = (action) => {
            editor.addAction(action);
            editor.afieldActionMetadata = editor.afieldActionMetadata || {};
            editor.afieldActionMetadata[action.id] = action;
        };
        editor.addAction({
            id: "afield.toggleHistoryEditChurnHeatmap",
            label: "Toggle History Edit Churn Heatmap",
            run: () => toggleVisible(editor, "churn")
        });
        addDocumentedAction({
            id: "afield.toggleLiveLineHeat",
            label: "Toggle Live Line Heat",
            docHtml: `<div class="afield-palette-doc-title">Toggle Live Line Heat</div>
<p>Colours the editor's margin by how often each line runs. Choose it again to turn it off.</p>
<p><b>Kotlin</b>: counting starts the next time the box runs.</p>
<p><b>A shader</b>: counting starts at once. Each line shows how many times the last frame reached it, and lines that were never reached turn grey.</p>`,
            run: () => toggleVisible(editor, "live")
        });
        addDocumentedAction({
            id: "afield.showPixelsReachingLine",
            label: "Light Pixels Reaching This Line",
            docHtml: `<div class="afield-palette-doc-title">Light Pixels Reaching This Line</div>
<p>For a fragment shader: lights the pixels that reach the line the cursor is on, and dims the rest. Choose it again on the same line to put the picture back.</p>
<p>It turns Live Line Heat on if it is off.</p>`,
            run: () => showPixels(editor, editor.getPosition()?.lineNumber || 0)
        });
        editor.addAction({
            id: "afield.toggleExecutionHistoryHeatmap",
            label: "Toggle Execution History Heatmap",
            run: () => toggleVisible(editor, "exec")
        });
    }

    function scheduleExecutionRefreshFor(uid, property) {
        const editor = window.globalEditor;
        const context = selectedContext(editor);
        if (context && context.uid === String(uid || "") && context.property === String(property || "code")) {
            scheduleRefresh(editor, false);
        }
    }

    function recordExecution(payload) {
        if (!payload) return;
        const uid = String(payload.uid || "");
        const property = String(payload.property || "code");
        scheduleExecutionRefreshFor(uid, property);
    }

    function recordExecutionRange(uid, property, startLine, endLine) {
        scheduleExecutionRefreshFor(uid, property);
    }

    function liveState(editor = window.globalEditor) {
        if (!editor) return null;
        const state = stateFor(editor);
        return {
            visible: state.visible.live,
            watching: state.liveWatchKey,
            ref: state.live.ref,
            unreached: [...state.live.unreached],
            absent: [...state.live.absent],
            note: state.live.note,
            pixelLine: state.pixelLine,
            lines: [...state.live.lines].map(([line, e]) => ({ line, heat: e.heat, total: e.total, label: e.label || "", detail: e.detail || "", level: liveLevel(e, state.live.ref) }))
        };
    }

    return { install, refresh, scheduleRefresh, refreshExecution, refreshChurn, setVisible, toggleVisible, recordExecution, recordExecutionRange, setProfile, applyLiveHeat, showPixels, liveState, codeHash };
})();

window.LineHeatmap = LineHeatmap;
if (window.globalEditor) {
    setTimeout(() => LineHeatmap.install(window.globalEditor), 0);
}
