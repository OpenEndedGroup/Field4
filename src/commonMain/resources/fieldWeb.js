// The bar above a `Box.web(...)` page: back, forward and an address field (`.field-web`, written
// by `webPanel` in LiveOutputIframe.kt). The page is a cross-origin iframe, so this page cannot
// read its location; Field's Electron window can, through the live output-iframe bridge, which
// evaluates `location.href` inside the frame. Elsewhere the address is what the bar last loaded.
//
// History is the bar's own, one list per page: the tab's history would also step through every
// other output iframe and could take the Field page itself back.
// The editor and all bars share a separate list of recent addresses for autocomplete.
//
// A page with a web profile is a <webview> (Field's Electron window only). A webview has its own
// history and tells us where it is, so for one the bar uses that instead.
(() => {
  const PREFIX = "field-live-iframe-";
  const pages = new WeakMap();
  const historyKey = "field.web.history.v1";
  const historyLimit = 100;
  const suggestionLimit = 8;
  let recentUrls = [];

  function readHistory() {
    try {
      const entries = JSON.parse(localStorage.getItem(historyKey));
      if (Array.isArray(entries)) return entries.filter(url => typeof url === "string");
    } catch (_) {}
    return recentUrls;
  }

  function remember(url) {
    let parsed;
    try { parsed = new URL(url); } catch (_) { return; }
    if (!["http:", "https:"].includes(parsed.protocol) || parsed.username || parsed.password) return;
    const value = parsed.href;
    const entries = readHistory();
    if (entries[0] === value) return;
    recentUrls = [value, ...entries.filter(entry => entry !== value)].slice(0, historyLimit);
    try { localStorage.setItem(historyKey, JSON.stringify(recentUrls)); } catch (_) {}
  }

  function suggestions(text, exclude) {
    const query = text.trim().toLowerCase();
    return readHistory().filter(url => url !== exclude && url.toLowerCase().includes(query)).slice(0, suggestionLimit);
  }

  window.fieldWebHistory = {
    completions(model, { lineNumber, column }) {
      const line = model.getLineContent(lineNumber);
      const before = line.slice(0, column - 1);
      const opening = /(?<![\w.])(?:thisBox\s*\.\s*)?web\s*\(\s*(?:url\s*=\s*)?"$/;
      // Match a regular Kotlin string, including escaped characters, with the caret in its contents.
      const literal = before.match(/"(?:[^"\\$]|\\["\\$])*$/);
      if (!literal) return null;
      let call = before.slice(0, literal.index + 1);
      for (let previous = lineNumber - 1; previous >= 1 && /^\s*(?:url\s*=\s*)?"$/.test(call); previous--) {
        call = model.getLineContent(previous) + "\n" + call;
      }
      const match = call.match(opening);
      if (!match) return null;
      // Skip apparent calls inside another string or a comment on the same line.
      const code = call.slice(0, match.index);
      if (code.trimEnd().endsWith(".") ||
          !/^(?:[^"'/]|\/(?![/*])|"(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*')*$/.test(code)) return null;
      const after = line.slice(column - 1).match(/^(?:[^"\\]|\\.)*(?=")/);
      const contents = literal[0].slice(1).replace(/\\(["\\$])/g, "$1");
      return {
        start: literal.index + 2,
        end: column + (after?.[0].length || 0),
        urls: suggestions(contents),
      };
    },
  };

  function stateOf(frame) {
    let state = pages.get(frame);
    if (!state) {
      // `Box.web` names the frame in its HTML; Electron knows a frame only by that first name.
      const name = frame.getAttribute("data-field-live-name") || "";
      state = { history: [frame.src], index: 0, pending: frame.src, observedUrl: frame.src, asking: false,
        name: name.startsWith(PREFIX) ? name : null };
      pages.set(frame, state);
      remember(frame.src);
    }
    return state;
  }

  function partsOf(frame) {
    const panel = frame.closest(".field-web");
    return panel && {
      back: panel.querySelector('[data-field-web="back"]'),
      forward: panel.querySelector('[data-field-web="forward"]'),
      address: panel.querySelector(".field-web-url"),
    };
  }

  function show(frame) {
    const state = stateOf(frame);
    const parts = partsOf(frame);
    if (!parts) return;
    parts.back.disabled = state.index <= 0;
    parts.forward.disabled = state.index >= state.history.length - 1;
    if (document.activeElement !== parts.address) parts.address.value = state.history[state.index];
  }

  // A navigation this bar asked for settles into its own entry (following any redirect); any
  // other change of address is a link followed inside the page, and becomes a new entry.
  function observed(frame, url) {
    if (!url || url === "about:blank") return;
    const state = stateOf(frame);
    if (url !== state.observedUrl) {
      state.observedUrl = url;
      remember(url);
    }
    if (state.pending !== null) {
      state.history[state.index] = url;
      state.pending = null;
    } else if (url !== state.history[state.index]) {
      state.history.splice(state.index + 1);
      state.history.push(url);
      state.index = state.history.length - 1;
    }
    show(frame);
  }

  async function ask(frame) {
    const state = stateOf(frame);
    const bridge = window.fieldElectron?.outputIframe;
    if (!bridge || !state.name || state.asking || !frame.isConnected) return;
    state.asking = true;
    try {
      const answer = await bridge({
        id: state.name.slice(PREFIX.length), frameName: state.name, frameUrl: state.history[state.index],
        operation: "evaluate", javascript: "location.href", timeoutMillis: 2000,
      });
      if (typeof answer?.value === "string") observed(frame, answer.value);
    } catch (_) {
      // A page mid-navigation, or a tab that is not the active one: the next look will do.
    } finally {
      state.asking = false;
    }
  }

  function go(frame, url) {
    const state = stateOf(frame);
    state.pending = url;
    frame.src = url;
    show(frame);
  }

  function address(text) {
    const trimmed = text.trim();
    if (!trimmed) return null;
    return /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(trimmed) ? trimmed : "https://" + trimmed;
  }

  const frameOf = element => element.closest(".field-web")?.querySelector(".field-web-page");
  const isWebview = element => element?.tagName === "WEBVIEW";

  // A webview's bar reads the webview itself: listen once to each one found.
  const watched = new WeakSet();
  function watchWebview(view) {
    if (watched.has(view)) return;
    watched.add(view);
    let lastUrl = view.getAttribute("src");
    remember(lastUrl);
    const update = () => {
      const parts = partsOf(view);
      if (!parts) return;
      let back = false, forward = false, url = view.getAttribute("src") || "";
      try { back = view.canGoBack(); forward = view.canGoForward(); url = view.getURL() || url; } catch (_) {}
      if (url !== lastUrl) {
        lastUrl = url;
        remember(url);
      }
      parts.back.disabled = !back;
      parts.forward.disabled = !forward;
      if (document.activeElement !== parts.address) parts.address.value = url;
    };
    for (const name of ["did-navigate", "did-navigate-in-page", "did-stop-loading", "dom-ready"]) {
      view.addEventListener(name, update);
    }
  }
  const watchWebviews = () => document.querySelectorAll("webview.field-web-page").forEach(watchWebview);
  new MutationObserver(watchWebviews).observe(document.documentElement, { childList: true, subtree: true });

  let activeAddress;
  let activeOption = -1;
  let nextListId = 0;

  function selectOption(index) {
    const { input, list } = activeAddress;
    activeOption = index;
    for (const [i, option] of Array.from(list.children).entries()) {
      option.setAttribute("aria-selected", i === index ? "true" : "false");
    }
    const option = list.children[index];
    if (option) {
      input.setAttribute("aria-activedescendant", option.id);
      if (option.offsetTop < list.scrollTop) list.scrollTop = option.offsetTop;
      const bottom = option.offsetTop + option.offsetHeight;
      if (bottom > list.scrollTop + list.clientHeight) list.scrollTop = bottom - list.clientHeight;
    } else input.removeAttribute("aria-activedescendant");
  }

  function closeSuggestions() {
    if (!activeAddress) return;
    const { input, list } = activeAddress;
    selectOption(-1);
    list.hidden = true;
    input.setAttribute("aria-expanded", "false");
    activeAddress = null;
  }

  function showSuggestions(input, query) {
    closeSuggestions();
    const urls = suggestions(query, input.value);
    if (urls.length === 0) return;
    const bar = input.closest(".field-web-bar");
    let list = bar.querySelector(".field-web-suggestions");
    if (!list) {
      list = document.createElement("div");
      list.className = "field-web-suggestions field-transient";
      list.hidden = true;
      list.id = `field-web-suggestions-${++nextListId}`;
      list.setAttribute("role", "listbox");
      list.setAttribute("aria-label", "Recent addresses");
      bar.append(list);
      input.setAttribute("role", "combobox");
      input.setAttribute("aria-autocomplete", "list");
      input.setAttribute("aria-controls", list.id);
    }
    list.replaceChildren(...urls.map((url, i) => {
      const option = document.createElement("div");
      option.id = `${list.id}-${i}`;
      option.setAttribute("role", "option");
      option.textContent = url;
      option.title = url;
      return option;
    }));
    activeAddress = { input, list };
    selectOption(-1);
    list.style.left = `${input.offsetLeft}px`;
    list.style.right = `${bar.clientWidth - input.offsetLeft - input.offsetWidth}px`;
    list.style.maxHeight = `${Math.max(24, input.closest(".field-web").clientHeight - bar.offsetHeight)}px`;
    list.hidden = false;
    list.scrollTop = 0;
    input.setAttribute("aria-expanded", "true");
  }

  function navigate(input, frame, text) {
    const url = address(text);
    if (!url) return;
    remember(url);
    input.value = url;
    if (isWebview(frame)) {
      frame.loadURL(url).catch(() => {});
    } else {
      const state = stateOf(frame);
      state.history.splice(state.index + 1);
      state.history.push(url);
      state.index = state.history.length - 1;
      go(frame, url);
    }
    input.blur();
  }

  document.addEventListener("input", event => {
    if (event.target.matches?.(".field-web-url")) showSuggestions(event.target, event.target.value);
  });
  document.addEventListener("focusout", event => {
    if (event.target === activeAddress?.input) closeSuggestions();
  });
  document.addEventListener("mousedown", event => {
    if (activeAddress?.list.contains(event.target)) event.preventDefault();
  });

  document.addEventListener("click", event => {
    const option = event.target.closest?.('.field-web-suggestions [role="option"]');
    if (activeAddress && option?.parentElement === activeAddress.list) {
      const input = activeAddress.input;
      navigate(input, frameOf(input), option.textContent);
      return;
    }
    const button = event.target.closest?.("[data-field-web]");
    const frame = button && frameOf(button);
    if (!frame || button.disabled) return;
    if (isWebview(frame)) {
      if (button.dataset.fieldWeb === "back") frame.goBack(); else frame.goForward();
      return;
    }
    const state = stateOf(frame);
    const step = button.dataset.fieldWeb === "back" ? -1 : 1;
    const index = state.index + step;
    if (index < 0 || index >= state.history.length) return;
    state.index = index;
    go(frame, state.history[index]);
  });

  document.addEventListener("keydown", event => {
    const input = event.target.closest?.(".field-web-url");
    const frame = input && frameOf(input);
    if (!frame || event.isComposing) return;
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      if (!activeAddress) showSuggestions(input, "");
      if (activeAddress) {
        const last = activeAddress.list.children.length - 1;
        const next = event.key === "ArrowDown" ? Math.min(last, activeOption + 1)
          : activeOption < 0 ? last : Math.max(0, activeOption - 1);
        selectOption(next);
        event.preventDefault();
      }
    } else if (event.key === "Enter") {
      const option = activeAddress?.list.children[activeOption];
      navigate(input, frame, option?.textContent ?? input.value);
      event.preventDefault();
    } else if (event.key === "Escape") {
      if (activeAddress) {
        closeSuggestions();
      } else if (isWebview(frame)) {
        try { input.value = frame.getURL(); } catch (_) {}
        input.blur();
      } else {
        const state = stateOf(frame);
        input.value = state.history[state.index];
        input.blur();
      }
      event.preventDefault();
    }
    event.stopPropagation();
  }, true);

  // Load does not bubble, but a capturing listener on the document hears every iframe's.
  document.addEventListener("load", event => {
    const frame = event.target;
    if (!(frame instanceof HTMLIFrameElement) || !frame.classList.contains("field-web-page")) return;
    stateOf(frame);
    if (window.fieldElectron?.outputIframe) ask(frame);
    else observed(frame, frame.src);
  }, true);

  // Sites that change their address without a load (history.pushState) are only seen by looking.
  setInterval(() => {
    if (document.hidden) return;
    for (const frame of document.querySelectorAll("iframe.field-web-page")) ask(frame);
  }, 1500);
})();
