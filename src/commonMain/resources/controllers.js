(function () {
  const params = new URLSearchParams(window.location.search);
  const area = document.querySelector("#touch-area");
  const thumb = document.querySelector("#thumb");
  const connection = document.querySelector("#connection");
  const readout = document.querySelector("#readout");
  const saveValue = document.querySelector("#save-value");
  const restoreValue = document.querySelector("#restore-value");
  const selectionLock = document.querySelector("#selection-lock");
  const lockBinding = document.querySelector("#lock-binding");
  const unlockBinding = document.querySelector("#unlock-binding");
  const launch = document.querySelector("#launch");
  const stop = document.querySelector("#stop");
  const padControls = document.querySelector("#pad-controls");
  const groupState = document.querySelector("#group-state");
  const groupControls = document.querySelector("#group-controls");
  const outputsState = document.querySelector("#outputs-state");
  const outputsControls = document.querySelector("#outputs-controls");
  const outputsList = document.querySelector("#outputs-list");
  const chatState = document.querySelector("#chat-state");
  const selectState = document.querySelector("#select-state");
  const editorState = document.querySelector("#editor-state");
  const chatFrameHost = document.querySelector("#chat-frame-host");
  const selectFrameHost = document.querySelector("#select-frame-host");
  const editorFrameHost = document.querySelector("#editor-frame-host");

  const pages = ["pad", "controls", "outputs", "bookmarks", "chat", "select", "editor"];

  const state = {
    socket: null,
    reconnectTimer: null,
    controlPollTimer: null,
    activePointerId: null,
    activeControlId: null,
    last: { x: 0.5, y: 0.5 },
    page: pages.includes(params.get("page")) ? params.get("page") : "pad",
    axis: ["x", "y", "xy"].includes(params.get("axis")) ? params.get("axis") : "y",
    sendMode: ["absolute", "delta", "both"].includes(params.get("send")) ? params.get("send") : "absolute",
    debounceMs: clampNumber(Number.parseInt(params.get("debounceMs") || "200", 10), 0, 5000),
    maxExecutionMs: clampNumber(Number.parseInt(params.get("maxExecutionMs") || "750", 10), 0, 60000),
    controlsSignature: "",
    outputsSignature: "",
    outputsControlsSignature: "",
    outputsUid: null,
    outputCards: new Map(),
    pinned: null,
    pollGeneration: 0,
    controlInfo: null,
    outputsInfo: null,
    chatFrame: null,
    workspaceFrame: null,
    workspaceReady: false,
    resolvedDocument: params.get("file") || params.get("document") || "",
  };

  function targetQuery() {
    const query = new URLSearchParams();
    const file = params.get("file") || params.get("document");
    if (file) query.set("file", file);
    if (params.get("scratch")) query.set("scratch", params.get("scratch"));
    if (params.get("sessionKey")) query.set("sessionKey", params.get("sessionKey"));
    return query.toString();
  }

  function connect() {
    const protocol = window.location.protocol === "https:" ? "wss" : "ws";
    const query = targetQuery();
    state.socket = new WebSocket(`${protocol}://${window.location.host}/controllers/ws?${query}`);

    state.socket.addEventListener("open", () => {
      setConnectionState("online");
    });

    state.socket.addEventListener("close", () => {
      setConnectionState("offline");
      window.clearTimeout(state.reconnectTimer);
      state.reconnectTimer = window.setTimeout(connect, 500);
    });

    state.socket.addEventListener("error", () => {
      setConnectionState("error");
    });
  }

  function setConnectionState(status) {
    connection.textContent = status;
    connection.dataset.state = status;
  }

  function clamp(value, min, max) {
    return Math.min(Math.max(value, min), max);
  }

  function clampNumber(value, min, max) {
    if (!Number.isFinite(value)) return min;
    return clamp(value, min, max);
  }

  function formatNumber(value, places) {
    if (!Number.isFinite(value)) return "0";
    const digits = clampNumber(Number.parseInt(String(places), 10), 0, 6);
    return Number(value).toFixed(digits);
  }

  function pointerToValues(event, phase) {
    const rect = area.getBoundingClientRect();
    const px = clamp(event.clientX - rect.left, 0, rect.width);
    const py = clamp(event.clientY - rect.top, 0, rect.height);
    const x = rect.width ? px / rect.width : 0;
    const y = rect.height ? 1 - py / rect.height : 0;
    const dx = phase === "start" ? 0 : x - state.last.x;
    const dy = phase === "start" ? 0 : y - state.last.y;

    state.last = { x, y };
    return { phase, x, y, dx, dy };
  }

  function renderPad(values) {
    thumb.style.left = `${clamp(values.x, 0, 1) * 100}%`;
    thumb.style.top = `${(1 - clamp(values.y, 0, 1)) * 100}%`;
    const ariaValue = state.axis === "x" ? values.x : values.y;
    thumb.setAttribute("aria-valuenow", String(Math.round(clamp(ariaValue, 0, 1) * 1000)));
    if (state.page === "pad") readout.textContent = `x ${values.x.toFixed(3)} y ${values.y.toFixed(3)}`;
  }

  function renderGroupReadout() {
    if (state.page !== "controls") return;
    const info = state.controlInfo;
    if (!info || !info.selectedUid) {
      readout.textContent = "no group";
      return;
    }
    readout.textContent = `${info.selectedName || info.selectedUid} ${info.controls.length}`;
  }

  function send(payload) {
    if (!state.socket || state.socket.readyState !== WebSocket.OPEN) return;
    state.socket.send(JSON.stringify({
      debounceMs: state.debounceMs,
      maxExecutionMs: state.maxExecutionMs,
      ...payload,
    }));
  }

  // Embedded output widgets use the same callbacks as the canvas. Keep them on
  // this controller's document socket instead of importing another Field client.
  window.addEventListener("message", (event) => {
    const message = event.data;
    if (event.origin !== window.location.origin || !message?.fieldControllerOutput) return;
    if (![...state.outputCards.values()].some((card) => card.frame?.contentWindow === event.source)) return;
    const p = message.payload || {};
    const controlId = String(p.controlId || p.sliderId || "");
    if (!controlId) return;
    switch (message.type) {
      case "slider-update":
        if (Number.isFinite(p.value)) send({ type: "slider", controlId, value: p.value });
        break;
      case "string-update":
        if (typeof p.value === "string") send({ type: "string", controlId, text: p.value });
        break;
      case "checkbox-update": send({ type: "checkbox", controlId, checked: Boolean(p.value) }); break;
      case "button-update": send({ type: "button", controlId, pressed: Boolean(p.pressed) }); break;
      case "vec2-update": send({ type: "vec2", controlId, x: p.x, y: p.y }); break;
      case "color-update": send({ type: "color", controlId, r: p.r, g: p.g, b: p.b, a: p.a }); break;
    }
  });

  function sendTouch(values) {
    send({
      type: "touch",
      sendMode: state.sendMode,
      valueAxis: state.axis,
      ...values,
    });
  }

  function sendRelease(values) {
    send({
      type: "release",
      phase: "release",
      valueAxis: state.axis,
      x: values.x,
      y: values.y,
      dx: values.dx || 0,
      dy: values.dy || 0,
    });
  }

  function commandLabel(command) {
    switch (command) {
      case "save": return "saved";
      case "restore": return "restored";
      case "lock": return "locked";
      case "unlock": return "unlocked";
      case "launch": return "launch";
      case "stop": return "stop";
      default: return command;
    }
  }

  function flashCommandButton(button, command) {
    if (!button) return;
    button.classList.remove("command-feedback");
    void button.offsetWidth;
    button.classList.add("command-feedback");
    readout.textContent = commandLabel(command).toUpperCase();
    window.clearTimeout(button._fieldFeedbackTimer);
    button._fieldFeedbackTimer = window.setTimeout(() => {
      button.classList.remove("command-feedback");
      if (state.page === "pad") renderPad({ x: state.last.x, y: state.last.y, dx: 0, dy: 0 });
      else renderGroupReadout();
    }, 420);
  }

  function sendCommand(command, button) {
    flashCommandButton(button, command);
    send({
      type: "command",
      command,
      valueAxis: state.axis,
      x: 1,
      y: 1,
    });
  }

  function handlePointer(event, phase) {
    if (state.activePointerId !== null && event.pointerId !== state.activePointerId) return;
    event.preventDefault();
    const values = pointerToValues(event, phase);
    renderPad(values);
    sendTouch(values);
  }

  function releasePointer(event) {
    if (state.activePointerId === null || event.pointerId !== state.activePointerId) return;
    event.preventDefault();
    const values = pointerToValues(event, "release");
    renderPad(values);
    sendTouch(values);
    sendRelease(values);
    state.activePointerId = null;
  }

  function setActive(selector, attr, value) {
    document.querySelectorAll(selector).forEach((button) => {
      button.classList.toggle("active", button.getAttribute(attr) === value);
    });
  }

  function setPage(page) {
    if (page === 'bookmarks') destination = state.page === 'outputs' ? 'outputs' : 'controls';
    state.page = pages.includes(page) ? page : "pad";
    state.pollGeneration++;
    updateSelectionLock();
    updateHistory();
    const visiblePage = state.page === "editor" ? "select" : state.page;
    document.querySelectorAll("[data-controller-page]").forEach((element) => {
      element.classList.toggle("active", element.getAttribute("data-controller-page") === visiblePage);
    });
    padControls.style.display = state.page === "pad" ? "" : "none";
    setActive("[data-page]", "data-page", state.page);
    if (state.page === "controls") {
      fetchControlGroup();
      renderGroupReadout();
    } else if (state.page === "outputs") {
      fetchOutputs();
      renderGroupReadout();
    } else if (state.page === "bookmarks") {
      showBookmarks();
    } else if (state.page === "chat") {
      ensureChatFrame();
    } else if (state.page === "select") {
      ensureWorkspaceFrame(selectFrameHost, true);
    } else if (state.page === "editor") {
      ensureWorkspaceFrame(selectFrameHost, false);
    } else {
      renderPad({ x: state.last.x, y: state.last.y, dx: 0, dy: 0 });
    }
  }

  async function resolveDocument() {
    if (state.resolvedDocument && state.controlInfo) return state.resolvedDocument;
    try {
      const response = await fetch(controlsUrl(), { cache: "no-store" });
      if (response.ok) {
        const info = await response.json();
        state.controlInfo = info;
        if (!state.resolvedDocument) state.resolvedDocument = String(info.document || "").trim();
      }
    } catch (_error) {
    }
    return state.resolvedDocument;
  }

  function fieldProjectionUrl(documentName, extra) {
    const query = new URLSearchParams();
    query.set("file", documentName);
    query.set("shaderSelectionContext", `controllers-mobile:${documentName}`);
    query.set("controllerMobile", "1");
    if (params.get("scratch")) query.set("scratch", params.get("scratch"));
    if (params.get("sessionKey")) query.set("sessionKey", params.get("sessionKey"));
    Object.entries(extra).forEach(([key, value]) => query.set(key, value));
    return `/index.html?${query.toString()}`;
  }

  function applyKnownSelection(frame) {
    if (state.pinned) return;
    const info = state.controlInfo;
    const win = frame && frame.contentWindow;
    if (!info || !info.selectedUid || !win || !win.fieldBackdoorUiReady) return;
    const selected = win.selectedList;
    const currentUid = selected && selected.length === 1 && selected[0] && selected[0].uid || "";
    if (currentUid === info.selectedUid && (win.selectedProperty || "code") === (info.selectedProperty || "code")) return;
    if (typeof win.navigateToBoxProperty === "function") {
      win.navigateToBoxProperty(info.selectedUid, info.selectedProperty || "code");
    }
  }

  async function ensureChatFrame() {
    const documentName = await resolveDocument();
    if (state.page !== "chat") return;
    if (!documentName) {
      chatState.textContent = "Open a Field document first";
      return;
    }
    chatState.textContent = "AI4 · follows the selected box";
    if (!state.chatFrame) {
      const frame = document.createElement("iframe");
      frame.className = "remote-frame";
      frame.title = "AI4 chat for the selected Field box";
      frame.allow = "clipboard-read; clipboard-write";
      frame.src = fieldProjectionUrl(documentName, { noeditor: "1", controllerChat: "1" });
      frame.addEventListener("load", () => {
        const ready = () => {
          const win = frame.contentWindow;
          if (!win || !win.fieldBackdoorUiReady) {
            window.setTimeout(ready, 100);
            return;
          }
          applyKnownSelection(frame);
        };
        ready();
      });
      state.chatFrame = frame;
    }
    if (!chatFrameHost.contains(state.chatFrame)) chatFrameHost.replaceChildren(state.chatFrame);
  }

  function workspaceWindow() {
    return state.workspaceFrame && state.workspaceFrame.contentWindow;
  }

  function selectedWorkspaceBox() {
    const win = workspaceWindow();
    const selected = win && win.selectedList;
    return selected && selected.length === 1 ? selected[0] : null;
  }

  function updateWorkspaceState() {
    const box = selectedWorkspaceBox();
    const win = workspaceWindow();
    const name = box && (box.name || box.getAttribute?.("data-name") || box.textContent || "");
    const property = win && win.selectedProperty || "code";
    const label = box ? `${String(name).trim() || "Selected box"} · ${property}` : "Select a box or property";
    selectState.textContent = label;
    editorState.textContent = box ? label : "Select a box to edit";
  }

  function openWorkspacePalette() {
    const win = workspaceWindow();
    if (!win || !state.workspaceReady) return;
    if (typeof win.openAnywherePalette === "function") {
      win.openAnywherePalette();
    } else {
      window.setTimeout(openWorkspacePalette, 120);
    }
  }

  function workspacePaletteIsOpen() {
    const win = workspaceWindow();
    const palette = win && win.document && win.document.querySelector(".afield-palette");
    return !!palette && win.getComputedStyle(palette).display !== "none";
  }

  function closeWorkspacePalette() {
    const win = workspaceWindow();
    if (!win) return;
    const palette = win.document && win.document.querySelector(".afield-palette");
    if (!palette || palette.style.display === "none") return;
    win.document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true }));
  }

  function attachWorkspaceListeners(frame) {
    const win = frame.contentWindow;
    if (!win) return;
    win.addEventListener("field-selection-changed", () => {
      window.setTimeout(() => {
        updateWorkspaceState();
        if (state.page === "select" && selectedWorkspaceBox() && !workspacePaletteIsOpen()) setPage("editor");
      }, 260);
    });
  }

  async function ensureWorkspaceFrame(host, openPalette) {
    const documentName = await resolveDocument();
    if (!["select", "editor"].includes(state.page) || host !== selectFrameHost) return;
    if (!documentName) {
      (openPalette ? selectState : editorState).textContent = "Open a Field document first";
      return;
    }
    if (!state.workspaceFrame) {
      const frame = document.createElement("iframe");
      frame.className = "remote-frame workspace-frame";
      frame.title = "Field box picker and editor";
      frame.allow = "clipboard-read; clipboard-write";
      frame.src = fieldProjectionUrl(documentName, { editorOnly: "1" });
      frame.addEventListener("load", () => {
        const ready = () => {
          const win = frame.contentWindow;
          if (!win || !win.fieldBackdoorUiReady) {
            window.setTimeout(ready, 100);
            return;
          }
          state.workspaceReady = true;
          attachWorkspaceListeners(frame);
          applyKnownSelection(frame);
          updateWorkspaceState();
          if (state.page === "select") openWorkspacePalette();
        };
        ready();
      });
      state.workspaceFrame = frame;
    }
    if (!host.contains(state.workspaceFrame)) host.replaceChildren(state.workspaceFrame);
    if (openPalette) openWorkspacePalette(); else closeWorkspacePalette();
    updateWorkspaceState();
  }

  function readLocal(key, fallback) {
    try { return JSON.parse(localStorage.getItem(key)) ?? fallback; }
    catch { return fallback; }
  }

  function writeLocal(key, value) {
    try { localStorage.setItem(key, JSON.stringify(value)); }
    catch { readout.textContent = 'Device storage unavailable'; }
  }

  // This is the controller's trail, not browser history or a document undo stack.
  const trail = [];
  let cursor = -1, navigating = false, destination = 'controls';
  const back = document.querySelector('#box-back');
  const forward = document.querySelector('#box-forward');
  function updateHistory() {
    document.querySelector('#box-history').hidden = !['controls', 'outputs', 'bookmarks'].includes(state.page);
    back.disabled = navigating || cursor <= 0;
    forward.disabled = navigating || cursor + 1 >= trail.length;
    back.title = trail[cursor - 1]?.name || 'Previous box';
    forward.title = trail[cursor + 1]?.name || 'Next box';
  }

  function rememberBox(info) {
    if (navigating || !info.selectedUid) return;
    const entry = { uid: info.selectedUid, name: info.selectedName || info.selectedUid,
      property: info.selectedProperty || 'code', document: info.document };
    if (trail[cursor]?.document !== entry.document) {
      trail.length = 0;
      cursor = -1;
    }
    if (trail[cursor]?.uid !== entry.uid) {
      trail.splice(++cursor);
      if (cursor >= 100) { trail.shift(); cursor--; }
    }
    trail[cursor] = entry;
    updateHistory();
  }

  // Load the actual Field canvas only on first navigation. Import in its own
  // realm so restoreBookmarkSlot and send use that document's existing socket.
  let canvasReady;
  function bookmarkCanvas() {
    if (canvasReady) return canvasReady;
    const frame = document.createElement('iframe');
    frame.title = 'Field bookmark view';
    frame.src = fieldProjectionUrl(state.resolvedDocument, { noeditor: '1' });
    canvasReady = new Promise((resolve, reject) => {
      const timeout = setTimeout(() => {
        canvasReady = null;
        frame.remove();
        reject(new Error('Canvas unavailable — tap Bookmarks to retry'));
      }, 30000);
      frame.addEventListener('load', () => {
        const win = frame.contentWindow;
        const script = win.document.createElement('script');
        script.type = 'module';
        script.textContent = `import {restoreBookmarkSlot, send} from '/afield.mjs';
          window.controllerBookmarks = {restoreBookmarkSlot, send};`;
        win.document.head.append(script);
        function ready() {
          if (!frame.isConnected) return;
          if (!win.fieldBackdoorUiReady || !win.controllerBookmarks || !win.document.querySelector('.box')) {
            setTimeout(ready, 100);
            return;
          }
          clearTimeout(timeout);
          installBookmarkMap(frame);
          resolve(win);
        }
        ready();
      });
      document.querySelector('#bookmark-canvas').replaceChildren(frame);
    });
    return canvasReady;
  }

  // A read-only touch surface: gestures move Field's camera, never the boxes
  // or controls underneath. A tap selects a box without running its code.
  function installBookmarkMap(frame) {
    const win = frame.contentWindow;
    const surface = document.createElement('div');
    surface.className = 'bookmark-map-touch';
    surface.setAttribute('aria-hidden', 'true');
    const fingers = new Map();
    let tap = null;
    function point(event) {
      const rect = frame.getBoundingClientRect();
      return { x: event.clientX - rect.left, y: event.clientY - rect.top };
    }
    function pose() {
      const [a, b = a] = fingers.values();
      return { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2,
        span: Math.max(1, Math.hypot(a.x - b.x, a.y - b.y)) };
    }
    function wheel(at, dx, dy, zoom) {
      win.document.querySelector('.field-main-viewport')?.dispatchEvent(new win.WheelEvent('wheel', {
        bubbles: true, cancelable: true, clientX: at.x, clientY: at.y,
        deltaX: dx, deltaY: dy, ctrlKey: zoom,
      }));
    }
    surface.addEventListener('pointerdown', event => {
      surface.setPointerCapture(event.pointerId);
      const p = point(event);
      tap = fingers.size ? null : p;
      fingers.set(event.pointerId, p);
    });
    surface.addEventListener('pointermove', event => {
      if (!fingers.has(event.pointerId)) return;
      const p = point(event);
      if (tap && Math.hypot(p.x - tap.x, p.y - tap.y) < 8) return;
      tap = null;
      const before = pose();
      fingers.set(event.pointerId, p);
      const after = pose();
      wheel(after, before.x - after.x, before.y - after.y, false);
      if (fingers.size === 2 && before.span !== after.span) {
        // Field's ctrl-wheel zoom multiplies the camera scale by exp(-dy/1000).
        wheel(after, 0, 1000 * Math.log(before.span / after.span), true);
      }
    });
    surface.addEventListener('pointerup', event => {
      if (!fingers.delete(event.pointerId) || !tap) return;
      const p = point(event);
      const moved = Math.hypot(p.x - tap.x, p.y - tap.y);
      tap = null;
      if (moved >= 8) return;
      const box = win.document.elementsFromPoint(p.x, p.y).find(el => el.matches('.box') && el.uid && el.uid !== 'root');
      if (box) visit({ uid: box.uid, name: box.name || box.uid, document: state.resolvedDocument, property: 'code' });
    });
    surface.addEventListener('lostpointercapture', event => {
      fingers.delete(event.pointerId);
      tap = null;
    });
    surface.addEventListener('wheel', event => {
      event.preventDefault();
      wheel(point(event), event.deltaX, event.deltaY, event.ctrlKey || event.metaKey);
    }, { passive: false });
    frame.after(surface);
  }

  function canvasBoxes(win) {
    return new Map(Array.from(win.document.querySelectorAll('.box'), box => [box.uid, box]));
  }

  async function visit(entry, index = null, slot = null) {
    if (navigating || state.activeControlId) return;
    navigating = true;
    const page = state.page;
    const target = page === 'bookmarks' ? destination : page;
    const generation = ++state.pollGeneration;
    updateHistory();
    readout.textContent = 'Opening ' + entry.name;
    try {
      const win = await bookmarkCanvas();
      if (generation !== state.pollGeneration) return;
      if (!canvasBoxes(win).has(entry.uid)) throw new Error('Box no longer available');
      if (slot) win.controllerBookmarks.restoreBookmarkSlot(slot, false);
      else win.navigateToBoxProperty(entry.uid, entry.property);
      // A repeat selection in this frame may be deduplicated even though a
      // different client has since selected another box.
      win.controllerBookmarks.send('controller-selection', { selectedUids: [entry.uid], property: entry.property });
      for (let i = 0; i < 25; i++) {
        const response = await fetch(`/controllers/${target}?${targetQuery()}`, { cache: 'no-store' });
        const info = await response.json();
        if (generation !== state.pollGeneration) return;
        if (info.selectedUid === entry.uid && info.document === entry.document) {
          if (index !== null) cursor = index;
          if (state.pinned) state.pinned = { ...entry };
          navigating = false;
          rememberBox(info);
          if (target === 'outputs') { state.outputsInfo = info; renderOutputs(info); }
          else { state.controlInfo = info; renderControlGroup(info); }
          setPage(target);
          document.querySelector(`[data-controller-page="${target}"]`).scrollTop = 0;
          return;
        }
        await new Promise(resolve => setTimeout(resolve, 100));
      }
      throw new Error('Selection not confirmed');
    } catch (error) { readout.textContent = error.message; }
    finally { navigating = false; updateHistory(); }
  }

  back.addEventListener('click', () => visit(trail[cursor - 1], cursor - 1));
  forward.addEventListener('click', () => visit(trail[cursor + 1], cursor + 1));

  // Stay just inside the system edge. Never take a drag from a widget or pad.
  let edge;
  document.addEventListener('pointerdown', event => {
    edge = null;
    if (event.pointerType !== 'touch' || !event.isPrimary || !event.target.closest('.control-page')) return;
    if (event.target.closest('button, input, textarea, select, iframe, .phone-control, .bookmark-map-touch')) return;
    const x = event.clientX;
    if (x < 44 || innerWidth - x < 44) edge = { id: event.pointerId, x, y: event.clientY };
  });
  document.addEventListener('pointercancel', () => { edge = null; });
  document.addEventListener('pointerup', event => {
    const start = edge;
    edge = null;
    if (start?.id !== event.pointerId) return;
    const dx = event.clientX - start.x;
    if (Math.abs(dx) < 72 || Math.abs(dx) < 2 * Math.abs(event.clientY - start.y)) return;
    if (start.x < 44 && dx > 0) back.click();
    if (start.x >= 44 && dx < 0) forward.click();
  });

  function bookmarkButton(text, action) {
    const button = document.createElement('button');
    button.textContent = text;
    button.addEventListener('click', action);
    return button;
  }

  function renderShortcuts() {
    const list = document.querySelector('#box-bookmarks');
    const key = JSON.stringify(['field.boxes', state.resolvedDocument, params.get('sessionKey')]);
    const saved = readLocal(key, []);
    const current = trail[cursor];
    const add = bookmarkButton(current ? `+ Bookmark ${current.name}` : 'Select a box to bookmark it', () => {
      writeLocal(key, [...saved, current]);
      renderShortcuts();
    });
    add.disabled = !current || saved.some(entry => entry.uid === current.uid);
    list.replaceChildren(add);
    for (const entry of saved) {
      const row = document.createElement('div');
      const remove = bookmarkButton('×', () => {
        writeLocal(key, saved.filter(item => item.uid !== entry.uid));
        renderShortcuts();
      });
      remove.setAttribute('aria-label', `Remove ${entry.name} from this device`);
      row.append(bookmarkButton(entry.name, () => visit(entry)), remove);
      list.append(row);
    }
  }

  let bookmarkSource;
  function refreshBookmarkList(win) {
    // The root's properties arrive after the initial canvas ready signal.
    const root = Array.from(win.document.querySelectorAll('.box')).find(box => box.uid === 'root');
    const source = root?.bookmarks || '{}';
    if (source === bookmarkSource) return;
    bookmarkSource = source;
    const list = document.querySelector('#field-bookmarks');
    const boxes = canvasBoxes(win);
    const marks = JSON.parse(source).bookmarks || [];
    list.textContent = marks.length ? '' : 'No Field bookmarks';
    for (const mark of marks.sort((a, b) => a.id.localeCompare(b.id))) {
      const slot = Number(mark.id.replace('bookmark_', ''));
      const box = boxes.get(mark.selectedBox);
      const name = mark.name?.trim();
      const label = name && !/^Bookmark\s*\d+$/i.test(name) ? name : box?.name || `Bookmark ${slot}`;
      const select = box && mark.restoreSelection !== false;
      list.append(bookmarkButton(`${slot} · ${label}${select ? '' : ' · view'}`, () => {
        if (select) visit({ uid: box.uid, name: box.name || label, document: state.resolvedDocument,
          property: mark.editedProperty || 'code' }, null, slot);
        else {
          win.controllerBookmarks.restoreBookmarkSlot(slot, false);
          document.querySelector('#bookmark-canvas').scrollIntoView({ block: 'nearest' });
        }
      }));
    }
  }

  async function showBookmarks() {
    const list = document.querySelector('#field-bookmarks');
    readout.textContent = 'Box bookmarks · this device';
    list.textContent = 'Loading Field bookmarks…';
    try {
      if (!state.resolvedDocument || !trail.length) await resolveDocument();
      if (state.page !== 'bookmarks') return;
      if (!trail.length && state.controlInfo) rememberBox(state.controlInfo);
      if (!state.resolvedDocument) throw new Error('Open a Field document first');
      renderShortcuts();
      const win = await bookmarkCanvas();
      bookmarkSource = null;
      const generation = state.pollGeneration;
      function refresh() {
        if (generation !== state.pollGeneration || state.page !== 'bookmarks') return;
        refreshBookmarkList(win);
        setTimeout(refresh, 700);
      }
      refresh();
    } catch (error) { list.textContent = error.message; }
  }

  function visibleInfo() {
    if (state.page === "controls") return state.controlInfo;
    if (state.page === "outputs") return state.outputsInfo;
    return null;
  }

  function updateSelectionLock() {
    const locked = !!state.pinned;
    selectionLock.disabled = !locked && !visibleInfo()?.selectedUid;
    selectionLock.setAttribute("aria-pressed", String(locked));
    selectionLock.setAttribute("aria-label", locked ? "Unlock Group and Outputs" : "Lock Group and Outputs to this box");
    selectionLock.querySelector("b").textContent = locked ? "Unlock" : "Lock";
    selectionLock.title = locked ? `Follow Field again (locked to ${state.pinned.name})` : "Lock Group and Outputs to this box";
  }

  selectionLock.addEventListener("click", () => {
    const info = visibleInfo();
    if (!state.pinned && !info?.selectedUid) return;
    state.pinned = state.pinned ? null : {
      uid: info.selectedUid, name: info.selectedName || info.selectedUid, document: info.document,
    };
    if (state.pinned) {
      // Never expose another box's cached controls when switching locked tabs.
      if (state.controlInfo?.selectedUid !== info.selectedUid) {
        state.controlInfo = info;
        renderControlGroup(info);
      }
      if (state.outputsInfo?.selectedUid !== info.selectedUid) {
        state.outputsInfo = { ...info, outputs: [] };
        renderOutputs(state.outputsInfo);
      }
    }
    state.pollGeneration++;
    updateSelectionLock();
    fetchControlGroup();
    fetchOutputs();
  });

  function controlsUrl(page = "controls") {
    const query = new URLSearchParams(targetQuery());
    if (state.pinned) {
      query.set("pinnedUid", state.pinned.uid);
      if (state.pinned.document) query.set("file", state.pinned.document);
    }
    return `/controllers/${page}?${query}`;
  }

  // Discard late responses across a tab or lock change. A server predating
  // pinnedUid may still return the desktop selection: keep the visible widgets.
  function acceptPoll(info, generation) {
    return generation === state.pollGeneration && !navigating && !state.activeControlId &&
      (!state.pinned || info.selectedUid === state.pinned.uid);
  }

  async function fetchControlGroup() {
    if (state.page !== "controls") return;
    const generation = state.pollGeneration;
    try {
      const response = await fetch(controlsUrl(), { cache: "no-store" });
      if (!response.ok) return;
      const info = await response.json();
      if (!acceptPoll(info, generation)) return;
      state.controlInfo = info;
      rememberBox(info);
      updateSelectionLock();
      if (!state.resolvedDocument && info.document) state.resolvedDocument = String(info.document);
      renderControlGroup(info);
    } catch (_error) {
      if (!state.controlInfo) {
        groupState.textContent = "Controls unavailable";
      }
    }
  }

  async function fetchOutputs() {
    if (state.page !== "outputs") return;
    const generation = state.pollGeneration;
    try {
      const response = await fetch(controlsUrl("outputs"), { cache: "no-store" });
      if (!response.ok) return;
      const info = await response.json();
      if (!acceptPoll(info, generation)) return;
      state.outputsInfo = info;
      rememberBox(info);
      updateSelectionLock();
      if (!state.resolvedDocument && info.document) state.resolvedDocument = String(info.document);
      renderOutputs(info);
    } catch (_error) {
      if (!state.outputsInfo) outputsState.textContent = "Outputs unavailable";
    }
  }

  function renderOutputs(info) {
    const outputs = Array.isArray(info.outputs) ? info.outputs : [];
    const controls = Array.isArray(info.controls) ? info.controls : [];
    const visibleOutputs = outputs.filter((output) => !isNativeControlDuplicate(output, controls));
    const signature = JSON.stringify({ uid: info.selectedUid || "", outputs: visibleOutputs, controls });
    if (signature === state.outputsSignature || state.activeControlId) return;
    state.outputsSignature = signature;
    const page = outputsList.closest(".control-page");
    const scrollTop = page.scrollTop;
    const scrollLeft = page.scrollLeft;
    const uid = info.selectedUid || "";
    if (uid !== state.outputsUid) {
      state.outputsUid = uid;
      state.outputsControlsSignature = "";
      state.outputCards.clear();
      outputsControls.replaceChildren();
      outputsList.replaceChildren();
    }
    if (!info.selectedUid) {
      outputsState.textContent = "Select one box in Field";
      return;
    }
    outputsState.textContent = `${info.selectedName || info.selectedUid} · ${visibleOutputs.length} output${visibleOutputs.length === 1 ? "" : "s"}`;
    const controlsSignature = JSON.stringify(controls.map(controlLayoutSnapshot));
    if (controlsSignature !== state.outputsControlsSignature) {
      state.outputsControlsSignature = controlsSignature;
      outputsControls.replaceChildren(...controls.map(control => renderMarkedControl(control, info)));
    }
    updateMeterDisplays(controls);
    updateArrayDisplays(controls);

    const channels = new Set(visibleOutputs.map((output) => output.channel));
    for (const [channel, card] of state.outputCards) {
      if (!channels.has(channel)) {
        card.shell.remove();
        state.outputCards.delete(channel);
      }
    }
    let cursor = outputsList.firstChild;
    for (const output of visibleOutputs) {
      let card = state.outputCards.get(output.channel);
      if (!card) {
        card = renderOutputArea(output);
        state.outputCards.set(output.channel, card);
      } else {
        updateOutputArea(card, output);
      }
      // Moving an iframe's ancestor can reload it too. Leave existing cards exactly
      // where they are unless the channel order actually changed.
      if (card.shell !== cursor) outputsList.insertBefore(card.shell, cursor);
      cursor = card.shell.nextSibling;
    }
    if (!controls.length && !visibleOutputs.length) outputsState.textContent = `${info.selectedName || "selected"} has no outputs yet`;
    if (controls.length && !visibleOutputs.length) outputsState.textContent = `${info.selectedName || "selected"} · controls only`;
    page.scrollTop = scrollTop;
    page.scrollLeft = scrollLeft;
  }

  function controlLayoutSnapshot(control) {
    if (control.type === "meter") return { ...control, value: null };
    if (ARRAY_TYPES.has(control.type)) return { ...control, value: null, text: null, x: null, y: null };
    return control;
  }

  function isNativeControlDuplicate(output, controls) {
    if (!controls.length) return false;
    const doc = new DOMParser().parseFromString(String(output?.html || ""), "text/html");
    const roots = [...doc.body.children].filter((node) => !["STYLE", "SCRIPT"].includes(node.tagName));
    if (roots.length !== 1 || !roots[0].classList.contains("control-group")) return false;
    const ids = [...roots[0].querySelectorAll("[data-control-id], [data-slider-id], [data-vec2-id], [data-checkbox-id], [data-string-id], [data-color-id], input[id], button[id], select[id], textarea[id]")]
      .map((node) => node.dataset.controlId || node.dataset.sliderId || node.dataset.vec2Id ||
        node.dataset.checkboxId || node.dataset.stringId || node.dataset.colorId || node.id).filter(Boolean);
    const nativeIds = new Set(controls.map((control) => control.id));
    return ids.length > 0 && ids.every((id) => nativeIds.has(id));
  }

  function isLinesOutput(output) {
    return String(output && output.html || "").includes("data-afield-lines-output=\"true\"");
  }

  function isFLineEditorOutput(output) {
    return String(output && output.html || "").includes("data-field-fline-editor=\"true\"");
  }

  function fLineEditorAspect(output) {
    const html = String(output && output.html || "");
    if (!html) return null;
    try {
      const doc = new DOMParser().parseFromString(html, "text/html");
      const sceneScript = doc.querySelector(".field-fline-editor-scene");
      const scene = sceneScript ? JSON.parse(sceneScript.textContent || "{}") : null;
      const width = Number(scene && scene.width);
      const height = Number(scene && scene.height);
      if (Number.isFinite(width) && Number.isFinite(height) && width > 0 && height > 0) {
        return { width, height, value: width / height };
      }
    } catch (_error) {
      return null;
    }
    return null;
  }

  function renderOutputArea(output) {
    const shell = document.createElement("article");
    shell.className = "phone-output-card";
    shell.dataset.channel = output.channel;
    const title = document.createElement("div");
    title.className = "phone-output-title";
    title.textContent = output.channel || "output";
    const host = document.createElement("div");
    host.className = "phone-output-frame-host";
    shell.append(title, host);
    const card = { shell, host, frame: null, pending: null, output: null, nextOutput: output };
    updateOutputArea(card, output);
    return card;
  }

  function outputFrameScroll(frame) {
    try {
      const doc = frame.contentDocument;
      const elements = [...doc.body.querySelectorAll("*")].filter((node) => node.scrollTop || node.scrollLeft).map((node) => {
        const path = [];
        for (let cursor = node; cursor && cursor !== doc.body; cursor = cursor.parentElement) {
          path.unshift([...cursor.parentElement.children].indexOf(cursor));
        }
        return { path, top: node.scrollTop, left: node.scrollLeft };
      });
      return { top: frame.contentWindow.scrollY, left: frame.contentWindow.scrollX, elements };
    } catch (_) { return null; }
  }

  function restoreOutputFrameScroll(frame, saved) {
    if (!saved) return;
    try {
      frame.contentWindow.scrollTo(saved.left, saved.top);
      for (const entry of saved.elements) {
        let node = frame.contentDocument.body;
        for (const index of entry.path) node = node?.children[index];
        if (node) { node.scrollTop = entry.top; node.scrollLeft = entry.left; }
      }
    } catch (_) { /* The output may have navigated to an external page. */ }
  }

  function canPatchOutput(output) {
    return !isLinesOutput(output) && !isFLineEditorOutput(output) &&
      !/\bfield-control\b/.test(String(output.html || "")) &&
      !/<(?:script|iframe|canvas|video|audio|object|embed)\b/i.test(String(output.html || ""));
  }

  function updateOutputArea(card, output) {
    card.nextOutput = output;
    if (card.pending || (card.output && card.output.html === output.html)) return;

    // Plain HTML (for example a live statistics table) needs no document navigation.
    // Keep its iframe window and the reader's position instead of showing a blank
    // document at every poll. Scripted outputs still get a fresh execution context below.
    if (card.frame && canPatchOutput(card.output) && canPatchOutput(output)) {
      const saved = outputFrameScroll(card.frame);
      const page = outputsList.closest(".control-page");
      const top = page.scrollTop;
      const left = page.scrollLeft;
      card.frame.contentDocument.body.innerHTML = output.html || "";
      card.output = output;
      resizeOutputFrame(card.frame, true);
      restoreOutputFrameScroll(card.frame, saved);
      page.scrollTop = top;
      page.scrollLeft = left;
      return;
    }

    const linesOutput = isLinesOutput(output);
    const flineEditorOutput = isFLineEditorOutput(output);
    const flineEditorFrame = flineEditorOutput ? fLineEditorAspect(output) : null;
    const frame = document.createElement("iframe");
    frame.className = "phone-output-frame";
    frame.style.visibility = "hidden";
    if (card.frame) frame.classList.add("phone-output-frame-pending");
    if (linesOutput || flineEditorOutput) frame.classList.add("phone-output-frame-lines");
    if (flineEditorFrame) {
      frame.dataset.outputKind = "fline-editor";
      frame.dataset.flineEditorAspect = String(flineEditorFrame.value);
    }
    frame.setAttribute("sandbox", "allow-scripts allow-forms allow-same-origin allow-popups allow-pointer-lock");
    frame.srcdoc = outputFrameHtml(output, linesOutput, flineEditorOutput, flineEditorFrame);
    card.pending = frame;
    frame.addEventListener("load", () => {
      if (!card.shell.isConnected || card.pending !== frame) return;
      const page = outputsList.closest(".control-page");
      const top = page.scrollTop;
      const left = page.scrollLeft;
      const saved = card.frame ? outputFrameScroll(card.frame) : null;
      resizeOutputFrame(frame, true);
      card.shell.classList.toggle("phone-output-lines", linesOutput || flineEditorOutput);
      card.frame?.remove();
      frame.classList.remove("phone-output-frame-pending");
      frame.style.visibility = "";
      card.frame = frame;
      card.pending = null;
      card.output = output;
      restoreOutputFrameScroll(frame, saved);
      page.scrollTop = top;
      page.scrollLeft = left;
      // A slow scripted frame must finish rather than being cancelled by every poll.
      // Coalesce updates received while it loaded to the latest output.
      updateOutputArea(card, card.nextOutput);
    }, { once: true });
    card.host.appendChild(frame);
  }

  function outputFrameHtml(output, linesOutput, flineEditorOutput, flineEditorFrame) {
    const modeClass = [
      linesOutput ? "field-controller-lines-frame" : "",
      flineEditorOutput ? "field-controller-fline-editor-frame" : "",
    ].filter(Boolean).join(" ");
    const flineAspectStyle = flineEditorFrame
      ? ` style="--field-fline-editor-aspect:${flineEditorFrame.width} / ${flineEditorFrame.height}"`
      : "";
    const embeddedControls = !flineEditorOutput && /\bfield-control\b/.test(String(output.html || ""));
    const widgetRuntime = (flineEditorOutput || embeddedControls) ? `<script src="/relativePointer.js"></script><script src="/sliders.js"></script>` : "";
    const widgetBridge = embeddedControls ? `<link rel="stylesheet" href="/field.css"><script>
      window.afield = { send: function(type, payload) {
        window.parent.postMessage({fieldControllerOutput:true, type:type, payload:payload}, ${JSON.stringify(window.location.origin)});
      }};
      document.addEventListener('DOMContentLoaded', function() {
        // Older running Field sessions can still supply the previous card copy.
        document.querySelectorAll('.stack-auto-card .slot > div:first-child .muted').forEach(function(el) {
          el.textContent = el.textContent.replace(' · the window shows your whole shader', '');
        });
        document.querySelectorAll('.stack-auto-card .slotkeys > .muted').forEach(function(el) {
          if (el.textContent.startsWith('A key keeps every number at once.')) el.remove();
        });
      });
    </script>` : "";
    const linesScript = linesOutput ? `
      <script>
        (function () {
          function number(value, fallback) {
            var n = Number(value);
            return Number.isFinite(n) ? n : fallback;
          }

          function fitLinesOutput() {
            document.querySelectorAll(".afield-lines-output").forEach(function (container) {
              var svg = container.querySelector("svg");
              if (!svg) return;
              if (container.__fieldControllerLinesState) return;

              var x = number(container.dataset.afieldBoundsX, 0);
              var y = number(container.dataset.afieldBoundsY, 0);
              var w = number(container.dataset.afieldBoundsW, 0);
              var h = number(container.dataset.afieldBoundsH, 0);

              if (!(w > 0) || !(h > 0)) {
                var existing = (svg.getAttribute("viewBox") || "").trim().split(/\\s+/).map(Number);
                if (existing.length === 4 && existing.every(Number.isFinite)) {
                  x = existing[0];
                  y = existing[1];
                  w = existing[2];
                  h = existing[3];
                } else {
                  w = number(svg.getAttribute("width"), svg.clientWidth || 1);
                  h = number(svg.getAttribute("height"), svg.clientHeight || 1);
                }
              }

              w = Math.max(w, 1);
              h = Math.max(h, 1);
              var pad = Math.max(2, Math.max(w, h) * 0.04);
              var viewX = x - pad;
              var viewY = y - pad;
              var viewW = w + pad * 2;
              var viewH = h + pad * 2;
              var state = {
                base: { x: viewX, y: viewY, w: viewW, h: viewH },
                view: { x: viewX, y: viewY, w: viewW, h: viewH },
                dragging: false,
                lastX: 0,
                lastY: 0
              };
              container.__fieldControllerLinesState = state;

              function applyView() {
                svg.setAttribute("viewBox", [state.view.x, state.view.y, state.view.w, state.view.h].join(" "));
                svg.style.aspectRatio = state.view.w + " / " + state.view.h;
                container.style.aspectRatio = state.view.w + " / " + state.view.h;
              }

              function svgPoint(event) {
                var rect = svg.getBoundingClientRect();
                var px = rect.width ? (event.clientX - rect.left) / rect.width : 0.5;
                var py = rect.height ? (event.clientY - rect.top) / rect.height : 0.5;
                return {
                  x: state.view.x + px * state.view.w,
                  y: state.view.y + py * state.view.h
                };
              }

              function zoomAt(event, factor) {
                var point = svgPoint(event);
                var nextW = Math.max(0.001, state.view.w * factor);
                var nextH = Math.max(0.001, state.view.h * factor);
                state.view.x = point.x - (point.x - state.view.x) * (nextW / state.view.w);
                state.view.y = point.y - (point.y - state.view.y) * (nextH / state.view.h);
                state.view.w = nextW;
                state.view.h = nextH;
                applyView();
              }

              svg.addEventListener("wheel", function (event) {
                event.preventDefault();
                zoomAt(event, Math.exp(event.deltaY * 0.001));
              }, { passive: false });

              svg.addEventListener("pointerdown", function (event) {
                if (event.button != null && event.button !== 0) return;
                state.dragging = true;
                state.lastX = event.clientX;
                state.lastY = event.clientY;
                svg.setPointerCapture && svg.setPointerCapture(event.pointerId);
                svg.style.cursor = "grabbing";
                event.preventDefault();
              });

              svg.addEventListener("pointermove", function (event) {
                if (!state.dragging) return;
                var rect = svg.getBoundingClientRect();
                var dx = rect.width ? (event.clientX - state.lastX) / rect.width * state.view.w : 0;
                var dy = rect.height ? (event.clientY - state.lastY) / rect.height * state.view.h : 0;
                state.view.x -= dx;
                state.view.y -= dy;
                state.lastX = event.clientX;
                state.lastY = event.clientY;
                applyView();
                event.preventDefault();
              });

              function endDrag(event) {
                state.dragging = false;
                svg.style.cursor = "grab";
                if (event && svg.releasePointerCapture) {
                  try { svg.releasePointerCapture(event.pointerId); } catch (_error) {}
                }
              }

              svg.addEventListener("pointerup", endDrag);
              svg.addEventListener("pointercancel", endDrag);
              svg.addEventListener("dblclick", function () {
                state.view = { x: state.base.x, y: state.base.y, w: state.base.w, h: state.base.h };
                applyView();
              });

              svg.setAttribute("preserveAspectRatio", "xMidYMid meet");
              svg.removeAttribute("height");
              svg.style.width = "100%";
              svg.style.height = "auto";
              svg.style.cursor = "grab";
              svg.style.touchAction = "none";
              applyView();
            });
          }

          if (document.readyState === "loading") {
            document.addEventListener("DOMContentLoaded", fitLinesOutput);
          } else {
            fitLinesOutput();
          }
          window.addEventListener("load", fitLinesOutput);
        })();
      </script>
    ` : "";
    return `<!doctype html><html><head><base target="_blank"><meta name="viewport" content="width=device-width,initial-scale=1"><link rel="stylesheet" href="/iosevka.css">${widgetBridge}<style>
      :root{--field-font:"Iosevka Web",monospace;--field-font-system:var(--field-font);--field-font-code:var(--field-font);--field-font-code-fallback:var(--field-font);--field-font-weight:300;}
      html,body{margin:0;background:#050505;color:#ddd;font-family:"Iosevka Web",monospace;font-weight:300;overflow-wrap:anywhere;}
      pre,code,kbd,samp,button,input,select,textarea{font-family:inherit;}
      [style*="font-family:monospace"],[style*="font-family: monospace"]{font-family:"Iosevka Web",monospace!important;}
      body{width:100%;min-width:0;}
      img,svg,canvas,video,iframe{max-width:100%;}
      iframe{width:100%;}
      table{max-width:100%;display:block;overflow:auto;}
      .stack-auto-card{width:100%!important;max-width:100%;box-sizing:border-box;}
      .field-controller-lines-frame{overflow:hidden;}
      .field-controller-lines-frame .afield-lines-output{display:block;width:100%;max-width:100%;overflow:hidden;}
      .field-controller-lines-frame .afield-lines-output>svg,
      .field-controller-lines-frame .afield-lines-output svg{display:block;width:100%!important;height:auto!important;max-width:100%;}
      .field-controller-fline-editor-frame{overflow:hidden;}
      .field-controller-fline-editor-frame .field-fline-editor-shell{width:100%!important;max-width:100%!important;overflow:hidden;aspect-ratio:var(--field-fline-editor-aspect,4 / 3);}
      .field-controller-fline-editor-frame .field-fline-editor-canvas{display:block!important;width:100%!important;height:100%!important;max-width:100%!important;}
    </style>${widgetRuntime}</head><body class="${modeClass}"${flineAspectStyle}>${output.html || ""}${linesScript}</body></html>`;
  }

  function resizeOutputFrame(frame, scheduleFollowup = false) {
    if (!frame.isConnected) return;
    try {
      if (frame.dataset.outputKind === "fline-editor") {
        const aspect = Number(frame.dataset.flineEditorAspect || "0");
        const width = frame.clientWidth || frame.getBoundingClientRect().width || 320;
        if (Number.isFinite(aspect) && aspect > 0 && width > 0) {
          const height = Math.max(160, Math.min(900, Math.ceil(width / aspect)));
          frame.style.height = `${height + 8}px`;
          if (scheduleFollowup) {
            window.setTimeout(() => resizeOutputFrame(frame), 150);
            window.setTimeout(() => resizeOutputFrame(frame), 500);
          }
          return;
        }
      }
      const doc = frame.contentDocument;
      const root = doc.documentElement;
      const body = doc.body;
      const rootRect = root ? root.getBoundingClientRect() : { height: 0 };
      const bodyRect = body ? body.getBoundingClientRect() : { height: 0 };
      const rawHeight = Math.max(
        root ? root.scrollHeight : 0,
        body ? body.scrollHeight : 0,
        rootRect.height || 0,
        bodyRect.height || 0
      );
      const height = Math.max(96, Math.min(900, Math.ceil(rawHeight)));
      frame.style.height = `${height + 8}px`;
      if (scheduleFollowup) {
        window.setTimeout(() => resizeOutputFrame(frame), 150);
        window.setTimeout(() => resizeOutputFrame(frame), 500);
      }
    } catch (_error) {
      frame.style.height = "220px";
    }
  }

  function renderControlGroup(info) {
    const controls = Array.isArray(info.controls) ? info.controls : [];
    const signature = JSON.stringify({
      uid: info.selectedUid || "",
      property: info.selectedProperty || "",
      // A meter's value changes on every poll and must not force a re-render; see updateMeterDisplays.
      // Nor may an array control's value or playhead: see updateArrayDisplays.
      controls: controls.map(controlLayoutSnapshot),
    });
    if (signature === state.controlsSignature || state.activeControlId) {
      updateMeterDisplays(controls);
      updateArrayDisplays(controls);
      renderGroupReadout();
      return;
    }
    state.controlsSignature = signature;
    groupControls.replaceChildren();

    if (!info.selectedUid) {
      groupState.textContent = "Select one box in Field";
      renderGroupReadout();
      return;
    }
    if (!controls.length) {
      groupState.textContent = `${info.selectedName || "selected"} has no controlGroup`;
      renderGroupReadout();
      return;
    }

    groupState.textContent = info.selectedName || info.selectedUid;
    controls.forEach((control) => {
      groupControls.appendChild(renderMarkedControl(control, info));
    });
    updateMeterDisplays(controls);
    updateArrayDisplays(controls);
    renderGroupReadout();
  }

  function renderMarkedControl(control, info) {
    const shell = renderControl(control);
    const label = shell.querySelector('.phone-control-label');
    if (!label) return shell;
    const key = JSON.stringify(['field.favorite', info.document, info.selectedUid, control.id]);
    shell.dataset.favoriteKey = key;
    shell.classList.toggle('favorite', readLocal(key, false));
    let timer, x, y;
    function cancel() {
      clearTimeout(timer);
      timer = null;
    }
    label.addEventListener('contextmenu', event => event.preventDefault());
    label.addEventListener('pointerdown', event => {
      cancel();
      if (!event.isPrimary || event.button !== 0) return;
      x = event.clientX;
      y = event.clientY;
      label.setPointerCapture(event.pointerId);
      timer = setTimeout(() => {
        if (!label.isConnected) return;
        const marked = !shell.classList.contains('favorite');
        writeLocal(key, marked);
        document.querySelectorAll('[data-favorite-key]').forEach(node => {
          if (node.dataset.favoriteKey === key) node.classList.toggle('favorite', marked);
        });
      }, 550);
    });
    label.addEventListener('pointermove', event => {
      if (timer && Math.hypot(event.clientX - x, event.clientY - y) > 10) cancel();
    });
    for (const type of ['pointerup', 'pointercancel', 'lostpointercapture']) label.addEventListener(type, cancel);
    return shell;
  }

  function renderControl(control) {
    switch (control.type) {
      case "vec2": return renderVec2Control(control);
      case "checkbox": return renderCheckboxControl(control);
      case "button": return renderButtonControl(control);
      case "meter": return renderMeterControl(control);
      case "string":
      case "file": return renderStringControl(control);
      case "color": return renderColorControl(control);
      case "multislider":
      case "matrix":
      case "range":
      case "menu":
      case "gesture": return renderArrayControl(control);
      default: return renderSliderControl(control);
    }
  }

  /**
   * A momentary button on a touch surface.
   *
   * `touchend` and `touchcancel` matter more here than anywhere: a finger that slides off the button, or
   * a press that the browser reinterprets as a scroll, must not leave the control held. As on the
   * desktop the release is guarded, so exactly one is sent per press.
   */
  function renderButtonControl(control) {
    const parts = controlShell(control, "");
    const button = document.createElement("button");
    button.type = "button";
    button.className = "phone-button";
    button.textContent = "hold";
    let held = false;

    const press = (event) => {
      if (event && event.preventDefault) event.preventDefault();
      if (held) return;
      held = true;
      button.classList.add("held");
      setControlValueText(control.id, "down");
      send({ type: "button", controlId: control.id, pressed: true });
    };
    const release = () => {
      if (!held) return;
      held = false;
      button.classList.remove("held");
      setControlValueText(control.id, "");
      send({ type: "button", controlId: control.id, pressed: false });
    };

    button.addEventListener("pointerdown", press);
    button.addEventListener("touchstart", press, { passive: false });
    ["pointerup", "pointercancel", "pointerleave", "touchend", "touchcancel"].forEach((name) => {
      button.addEventListener(name, release);
    });
    window.addEventListener("pointerup", release);
    window.addEventListener("blur", release);

    parts.shell.appendChild(button);
    return parts.shell;
  }

  const ARRAY_TYPES = new Set(["multislider", "matrix", "range", "menu", "gesture"]);

  /**
   * A multislider, matrix, range slider or menu (afield/visualizers.kt).
   *
   * Builds the markup the canvas builds and leaves drawing and gestures to arrayControls.js, so the
   * phone and the canvas cannot disagree about how a sweep or a paint stroke behaves. The container
   * is marked data-send="false": arrayControls.js then reports each throttled change as a
   * `field-array-input` event, which this page sends over its own socket.
   */
  function renderArrayControl(control) {
    const parts = controlShell(control, "");
    const kind = control.type;
    const box = document.createElement("div");
    box.className = `field-array field-${kind} phone-array`;
    Object.assign(box.dataset, {
      kind,
      controlId: control.id,
      values: control.text || "",
      send: "false",
      min: String(control.min ?? 0),
      max: String(control.max ?? 1),
      step: String(control.step ?? 0),
      count: String(control.columns || 1),
      rows: String(control.rows || 1),
      columns: String(control.columns || 1),
      states: String(control.states || 2),
      xMin: String(control.xMin ?? -1),
      xMax: String(control.xMax ?? 1),
      yMin: String(control.yMin ?? -1),
      yMax: String(control.yMax ?? 1),
      x: String(control.x ?? 0),
      y: String(control.y ?? 0),
    });
    if (control.polar) box.dataset.polar = "true";
    // A pen gesture's take is (t, x, y, pressure, tiltX, tiltY, twist) sevens: `columns` carries its stride.
    if (kind === "gesture" && control.columns === 7) box.dataset.stride = "7";

    const svg = (classes, viewBox, style) => {
      const el = document.createElementNS("http://www.w3.org/2000/svg", "svg");
      el.setAttribute("class", `array-visual ${classes}`);
      el.setAttribute("viewBox", viewBox);
      if (!control.polar) el.setAttribute("preserveAspectRatio", "none");
      el.setAttribute("style", style);
      return el;
    };
    const dial = "width:min(100%, 320px);height:auto;aspect-ratio:1";

    if (kind === "multislider") {
      box.appendChild(control.polar
        ? svg("polar-visual multislider-visual", "0 0 200 200", dial)
        : svg("multislider-visual", `0 0 ${control.columns || 1} 1`, "height:140px"));
    } else if (kind === "matrix") {
      if (control.polar) {
        box.appendChild(svg("polar-visual matrix-visual matrix-polar", "0 0 200 200", dial));
      } else {
        const grid = document.createElement("div");
        grid.className = "array-visual matrix-visual";
        grid.style.gridTemplateColumns = `repeat(${control.columns || 1}, 1fr)`;
        box.appendChild(grid);
      }
    } else if (kind === "range") {
      if (control.polar) {
        box.appendChild(svg("polar-visual range-visual range-polar", "0 0 200 200", dial));
      } else {
        const track = document.createElement("div");
        track.className = "array-visual range-visual";
        track.innerHTML = '<div class="range-track"></div><div class="range-fill"></div>' +
          '<div class="range-thumb" data-end="0"></div><div class="range-thumb" data-end="1"></div>' +
          '<div class="range-playhead"></div>';
        box.appendChild(track);
      }
    } else if (kind === "gesture") {
      box.appendChild(svg("polar-visual gesture-visual", "0 0 200 200", dial));
    } else if (kind === "menu") {
      const select = document.createElement("select");
      select.className = "field-menu-select phone-menu";
      (control.options || []).forEach((option, i) => {
        const el = document.createElement("option");
        el.value = String(i);
        el.textContent = option;
        select.appendChild(el);
      });
      select.value = String(Number((control.text || "0").split(",")[0]) || 0);
      box.appendChild(select);
    }
    parts.shell.appendChild(box);
    return parts.shell;
  }

  /**
   * Brings array controls up to date in place: a value changed elsewhere, and the playhead the box is
   * driving. Never under a finger — the gesture this phone is making wins until it lets go.
   */
  function updateArrayDisplays(controls) {
    const api = window.FieldArrayControls;
    if (!api) return;
    controls.forEach((control) => {
      if (!ARRAY_TYPES.has(control.type)) return;
      document.querySelectorAll(`.field-array[data-control-id="${CSS.escape(control.id)}"]`).forEach((box) => {
        if (control.value != null) api.setPlayhead(box, control.value);
        if (api.isActive(box)) return;
        if (control.type === "gesture" && control.x != null && control.y != null &&
            (String(control.x) !== box.dataset.x || String(control.y) !== box.dataset.y)) {
          box.dataset.x = String(control.x);
          box.dataset.y = String(control.y);
          api.render(box);
        }
        if (control.text == null || control.text === box.dataset.values) return;
        box.dataset.values = control.text;
        if (control.type === "menu") {
          const select = box.querySelector("select");
          if (select && document.activeElement !== select) select.value = String(Number(control.text.split(",")[0]) || 0);
        }
        api.render(box);
      });
    });
  }

  document.addEventListener("field-vec2-input", (event) => {
    const { controlId, x, y } = event.detail || {};
    if (controlId) send({ type: "vec2", controlId, x, y });
  });

  document.addEventListener("field-array-input", (event) => {
    const { controlId, values } = event.detail || {};
    if (controlId) send({ type: "array", controlId, values });
  });

  /** A read-only level bar. No listeners at all — a meter reports and cannot be touched. */
  function renderMeterControl(control) {
    const spec = lawFor(control);
    const value = Number(control.value ?? control.min ?? 0);
    const parts = controlShell(control, controlValueText(control, spec, value));

    const track = document.createElement("div");
    track.className = "phone-meter";
    const fill = document.createElement("div");
    fill.className = "phone-meter-fill";
    fill.dataset.meterFor = control.id;
    fill.style.width = `${meterFraction(control, spec, value) * 100}%`;
    track.appendChild(fill);
    parts.shell.appendChild(track);
    return parts.shell;
  }

  function meterFraction(control, spec, value) {
    if (spec) return window.FieldControlLaw.normalizedFor(spec, value);
    const min = Number(control.min ?? 0);
    const max = Number(control.max ?? 1);
    return max === min ? 0 : clamp((Number(value) - min) / (max - min), 0, 1);
  }

  /**
   * Moves the meters in place, without re-rendering the group.
   *
   * A meter's value changes on every poll, so if it were part of the render signature the whole control
   * group would be rebuilt every 450 ms — throwing away the DOM, and with it any slider the hand happens
   * to be on. So `renderControlGroup` strips meter values out of the signature and calls this instead.
   */
  function updateMeterDisplays(controls) {
    controls.forEach((control) => {
      if (control.type !== "meter") return;
      const spec = lawFor(control);
      const value = Number(control.value ?? control.min ?? 0);
      document.querySelectorAll(`[data-meter-for="${CSS.escape(control.id)}"]`).forEach((fill) => {
        fill.style.width = `${meterFraction(control, spec, value) * 100}%`;
      });
      setControlValueText(control.id, controlValueText(control, spec, value));
    });
  }

  function controlShell(control, valueText) {
    const shell = document.createElement("div");
    shell.className = `phone-control phone-control-${control.type || "slider"}`;
    shell.classList.toggle("phone-control-inline",
      !["vec2", "multislider", "matrix", "range", "gesture"].includes(control.type));

    const header = document.createElement("div");
    header.className = "phone-control-header";

    const label = document.createElement("div");
    label.className = "phone-control-label";
    label.textContent = control.label || control.id || "control";
    if (control.hoverText) {
      label.dataset.hoverText = control.hoverText;
      label.dataset.hoverHtml = control.hoverHtml || "";
    }

    const value = document.createElement("div");
    value.className = "phone-control-value";
    value.textContent = valueText || "";
    value.dataset.valueFor = control.id;

    header.append(label, value);
    shell.appendChild(header);
    // No hover on a touch surface, so a control's tooltip is a line under its label: clamped to two
    // lines, a tap opens the rest.
    if (control.hoverText) {
      const tip = document.createElement("div");
      tip.className = "phone-control-tooltip";
      tip.appendChild(safeControlHoverMarkdown(control.hoverHtml));
      tip.addEventListener("click", () => tip.classList.toggle("open"));
      shell.appendChild(tip);
      shell.title = control.hoverText;
    }
    return { shell, value };
  }

  function setControlValueText(controlId, text) {
    document.querySelectorAll(`[data-value-for="${CSS.escape(controlId)}"]`).forEach((value) => { value.textContent = text; });
  }

  /**
   * The law a control record declares, via the module `controllers.html` loads ahead of this file.
   *
   * Returning `null` when `controlLaws.js` is missing is what keeps a stale cache from breaking the
   * tablet outright: every caller below falls back to the linear behaviour this file has always had.
   */
  function lawFor(control) {
    if (!window.FieldControlLaw) return null;
    const spec = window.FieldControlLaw.spec(control);
    return spec.law === "linear" && !spec.significantDigits ? null : spec;
  }

  /** A control's value as text, deferring to the law's adaptive decimals when it has one. */
  function controlValueText(control, spec, value) {
    const number = spec ? window.FieldControlLaw.format(spec, value) : formatNumber(value, control.decimalPlaces ?? 2);
    return number + (control.unit ? ` ${control.unit}` : "");
  }

  function renderSliderControl(control) {
    const min = Number(control.min ?? 0);
    const max = Number(control.max ?? 1);
    const step = Number(control.step ?? 0.01);
    const spec = lawFor(control);
    const value = clampNumber(Number(control.value ?? min), Math.min(min, max), Math.max(min, max));
    const parts = controlShell(control, controlValueText(control, spec, value));

    const input = document.createElement("input");
    input.className = "phone-range";
    input.type = "range";
    if (spec) {
      // A nonlinear control's <input type=range> runs over TRAVEL, 0..1, and the law turns travel into
      // the value — the same way the desktop slider treats a pointer position. Handing the native range
      // element the value bounds instead would put the handle in the wrong place, which is the bug being
      // fixed here rather than a cosmetic difference.
      input.min = "0";
      input.max = "1";
      input.step = "0.001";
      input.value = String(window.FieldControlLaw.normalizedFor(spec, value));
      input.dataset.law = spec.law;
    } else {
      input.min = String(min);
      input.max = String(max);
      input.step = String(step);
      input.value = String(value);
    }
    input.addEventListener("pointerdown", () => { state.activeControlId = control.id; });
    input.addEventListener("pointerup", () => { state.activeControlId = null; });
    input.addEventListener("pointercancel", () => { state.activeControlId = null; });
    input.addEventListener("input", () => {
      const raw = Number(input.value);
      const next = spec
        ? window.FieldControlLaw.quantize(spec, window.FieldControlLaw.valueAt(spec, raw))
        : raw;
      setControlValueText(control.id, controlValueText(control, spec, next));
      send({ type: "slider", controlId: control.id, value: next });
    });

    parts.shell.appendChild(input);
    return parts.shell;
  }

  function vec2Clamp(control, x, y) {
    return {
      x: clampNumber(x, Number(control.xMin ?? -1), Number(control.xMax ?? 1)),
      y: clampNumber(y, Number(control.yMin ?? -1), Number(control.yMax ?? 1)),
    };
  }

  function renderVec2Control(control) {
    const places = control.decimalPlaces ?? 2;
    const initial = vec2Clamp(control, Number(control.x ?? 0), Number(control.y ?? 0));
    const parts = controlShell(control, `${formatNumber(initial.x, places)} ${formatNumber(initial.y, places)}`);

    const pad = document.createElement("div");
    pad.className = "phone-vec2-pad";
    const handle = document.createElement("div");
    handle.className = "phone-vec2-handle";
    pad.appendChild(handle);

    function positionFor(value) {
      const xMin = Number(control.xMin ?? -1);
      const xMax = Number(control.xMax ?? 1);
      const yMin = Number(control.yMin ?? -1);
      const yMax = Number(control.yMax ?? 1);
      const xNorm = xMax === xMin ? 0.5 : (value.x - xMin) / (xMax - xMin);
      const yNorm = yMax === yMin ? 0.5 : (value.y - yMin) / (yMax - yMin);
      handle.style.left = `${clamp(xNorm, 0, 1) * 100}%`;
      handle.style.top = `${(1 - clamp(yNorm, 0, 1)) * 100}%`;
    }

    function valueFromPointer(event) {
      const rect = pad.getBoundingClientRect();
      const px = clamp(event.clientX - rect.left, 0, rect.width);
      const py = clamp(event.clientY - rect.top, 0, rect.height);
      const xMin = Number(control.xMin ?? -1);
      const xMax = Number(control.xMax ?? 1);
      const yMin = Number(control.yMin ?? -1);
      const yMax = Number(control.yMax ?? 1);
      return vec2Clamp(control, xMin + (px / rect.width) * (xMax - xMin), yMax - (py / rect.height) * (yMax - yMin));
    }

    function update(event) {
      event.preventDefault();
      const next = valueFromPointer(event);
      positionFor(next);
      setControlValueText(control.id, `${formatNumber(next.x, places)} ${formatNumber(next.y, places)}`);
      send({ type: "vec2", controlId: control.id, x: next.x, y: next.y });
    }

    pad.addEventListener("pointerdown", (event) => {
      state.activeControlId = control.id;
      pad.setPointerCapture(event.pointerId);
      update(event);
    });
    pad.addEventListener("pointermove", (event) => {
      if (state.activeControlId === control.id) update(event);
    });
    ["pointerup", "pointercancel", "lostpointercapture"].forEach((eventName) => {
      pad.addEventListener(eventName, () => {
        if (state.activeControlId === control.id) state.activeControlId = null;
      });
    });

    positionFor(initial);
    parts.shell.appendChild(pad);
    return parts.shell;
  }

  function renderCheckboxControl(control) {
    const checked = Boolean(control.checked);
    const parts = controlShell(control, checked ? "ON" : "OFF");
    const button = document.createElement("button");
    button.type = "button";
    button.className = "phone-toggle";
    button.classList.toggle("active", checked);
    button.textContent = checked ? "on" : "off";
    button.addEventListener("click", () => {
      const next = !button.classList.contains("active");
      button.classList.toggle("active", next);
      button.textContent = next ? "on" : "off";
      setControlValueText(control.id, next ? "ON" : "OFF");
      send({ type: "checkbox", controlId: control.id, checked: next });
    });
    parts.shell.appendChild(button);
    return parts.shell;
  }

  function renderStringControl(control) {
    const text = control.text || "";
    const parts = controlShell(control, "");
    const input = document.createElement("input");
    input.className = "phone-text-input";
    input.type = "text";
    input.value = text;
    input.addEventListener("change", () => {
      send({ type: "string", controlId: control.id, text: input.value });
    });
    parts.shell.appendChild(input);
    return parts.shell;
  }

  function colorToHex(control) {
    const r = Math.round(clampNumber(Number(control.r ?? 1), 0, 1) * 255);
    const g = Math.round(clampNumber(Number(control.g ?? 1), 0, 1) * 255);
    const b = Math.round(clampNumber(Number(control.b ?? 1), 0, 1) * 255);
    return `#${[r, g, b].map((v) => v.toString(16).padStart(2, "0")).join("")}`;
  }

  function hexToRgb(hex) {
    const clean = String(hex || "#ffffff").replace("#", "");
    const value = Number.parseInt(clean, 16);
    if (!Number.isFinite(value)) return { r: 1, g: 1, b: 1 };
    return {
      r: ((value >> 16) & 255) / 255,
      g: ((value >> 8) & 255) / 255,
      b: (value & 255) / 255,
    };
  }

  function renderColorControl(control) {
    const alpha = clampNumber(Number(control.a ?? 1), 0, 1);
    const parts = controlShell(control, formatNumber(alpha, 2));
    const row = document.createElement("div");
    row.className = "phone-color-row";

    const color = document.createElement("input");
    color.type = "color";
    color.className = "phone-color-input";
    color.value = colorToHex(control);

    const alphaInput = document.createElement("input");
    alphaInput.className = "phone-range";
    alphaInput.type = "range";
    alphaInput.min = "0";
    alphaInput.max = "1";
    alphaInput.step = "0.01";
    alphaInput.value = String(alpha);

    function sendColor() {
      const rgb = hexToRgb(color.value);
      const a = Number(alphaInput.value);
      setControlValueText(control.id, formatNumber(a, 2));
      send({ type: "color", controlId: control.id, r: rgb.r, g: rgb.g, b: rgb.b, a });
    }

    color.addEventListener("input", sendColor);
    alphaInput.addEventListener("input", sendColor);
    row.append(color, alphaInput);
    parts.shell.appendChild(row);
    return parts.shell;
  }

  area.addEventListener("pointerdown", (event) => {
    state.activePointerId = event.pointerId;
    area.setPointerCapture(state.activePointerId);
    handlePointer(event, "start");
  });

  area.addEventListener("pointermove", (event) => {
    if (event.pointerId === state.activePointerId) handlePointer(event, "move");
  });

  area.addEventListener("pointerup", releasePointer);
  area.addEventListener("pointercancel", releasePointer);
  area.addEventListener("lostpointercapture", () => {
    if (state.activePointerId !== null) {
      sendRelease({ x: state.last.x, y: state.last.y, dx: 0, dy: 0 });
      state.activePointerId = null;
    }
  });

  thumb.addEventListener("keydown", (event) => {
    const step = event.shiftKey ? 0.05 : 0.01;
    const keys = {
      ArrowLeft: [-step, 0],
      ArrowRight: [step, 0],
      ArrowUp: [0, step],
      ArrowDown: [0, -step],
    };

    if (!keys[event.key]) return;
    event.preventDefault();
    const [dx, dy] = keys[event.key];
    const next = {
      x: clamp(state.last.x + dx, 0, 1),
      y: clamp(state.last.y + dy, 0, 1),
    };
    const values = {
      phase: "move",
      x: next.x,
      y: next.y,
      dx: next.x - state.last.x,
      dy: next.y - state.last.y,
    };
    state.last = next;
    renderPad(values);
    sendTouch(values);
  });

  document.querySelectorAll("[data-page]").forEach((button) => {
    button.addEventListener("click", () => {
      setPage(button.getAttribute("data-page"));
    });
  });

  document.querySelectorAll("[data-axis]").forEach((button) => {
    button.addEventListener("click", () => {
      const nextAxis = button.getAttribute("data-axis");
      state.axis = ["x", "y", "xy"].includes(nextAxis) ? nextAxis : "y";
      setActive("[data-axis]", "data-axis", state.axis);
      renderPad({ x: state.last.x, y: state.last.y, dx: 0, dy: 0 });
    });
  });

  document.querySelectorAll("[data-mode]").forEach((button) => {
    button.addEventListener("click", () => {
      const nextMode = button.getAttribute("data-mode");
      state.sendMode = ["absolute", "delta", "both"].includes(nextMode) ? nextMode : "absolute";
      setActive("[data-mode]", "data-mode", state.sendMode);
    });
  });

  saveValue.addEventListener("click", () => sendCommand("save", saveValue));
  restoreValue.addEventListener("click", () => sendCommand("restore", restoreValue));
  lockBinding.addEventListener("click", () => sendCommand("lock", lockBinding));
  unlockBinding.addEventListener("click", () => sendCommand("unlock", unlockBinding));
  launch.addEventListener("click", () => sendCommand("launch", launch));
  stop.addEventListener("click", () => sendCommand("stop", stop));

  setActive("[data-axis]", "data-axis", state.axis);
  setActive("[data-mode]", "data-mode", state.sendMode);
  connect();
  setPage(state.page);
  state.controlPollTimer = window.setInterval(() => { fetchControlGroup(); fetchOutputs(); }, 450);
  renderPad({ x: state.last.x, y: state.last.y, dx: 0, dy: 0 });
})();
