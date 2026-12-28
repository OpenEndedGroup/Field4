// What the decoration-based embedded-language editors (datalog.js, petri.js, faust.js, sonicpi.js,
// brief.js and rectsl.js) have in common: finding `#name` regions in Kotlin """...""" strings,
// keeping their decorations and markers current, and registering with Monaco and Field.
//
// A plain script rather than an ES module, because those six files are also read verbatim from the
// classpath and run under bare eval (the node probes, the `*EditorExtension.html()` pages). The
// browser loads it as the AMD dependency `bithero/embeddedRegions`; the Kotlin readers put this
// file in front of theirs (`withEmbeddedRegions`).
(function () {
  "use strict";

  const root = typeof window !== "undefined" ? window : globalThis;
  const triple = '"""';

  /** The Monaco namespace, wherever this page keeps it. */
  const monacoApi = () => root.globalMonaco || root.monaco || (typeof monaco !== "undefined" ? monaco : null);

  /** Text made safe for element content and quoted attributes. */
  const escapeHtml = (value) => String(value == null ? "" : value)
    .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;").replace(/'/g, "&#39;");

  /**
   * The Kotlin triple-quoted strings of `source` whose first non-blank line is `#name`. `markerStart`
   * is the offset of the `#`, `bodyStart` the offset after the header line, `close` that of the
   * closing quotes.
   */
  const scanHeaders = (source, name) => {
    const headerRe = new RegExp(
      "^(?:[ \\t]*(?:\\r?\\n|$))*[ \\t]*#" + name + "\\b[^\\n]*(?:\\r?\\n|$)", "i");
    const marker = new RegExp("#" + name + "\\b", "i");
    const hits = [];
    let cursor = 0;
    while (cursor < source.length) {
      const open = source.indexOf(triple, cursor);
      if (open < 0) break;
      const contentStart = open + triple.length;
      const close = source.indexOf(triple, contentStart);
      if (close < 0) break;
      const header = headerRe.exec(source.slice(contentStart, close));
      if (header) {
        hits.push({
          contentStart,
          markerStart: contentStart + header[0].search(marker),
          bodyStart: contentStart + header[0].length,
          close,
        });
      }
      cursor = close + triple.length;
    }
    return hits;
  };

  /**
   * The region lookups for the language `name`, which is both its header word and its model
   * language id. `ignoreCase` also matches a language id that is the display label ("Datalog").
   * `toRegion(source, name, hit)` shapes one `scanHeaders` hit; by default the region's source
   * starts after the header line.
   */
  const languageRegions = (name, { ignoreCase = false, toRegion = bodyRegion } = {}) => {
    const isLanguage = (model, id) => {
      const actual = model.getLanguageId && model.getLanguageId();
      return ignoreCase ? String(actual || "").toLowerCase() === id : actual === id;
    };

    /** The `#name` regions of a Kotlin model; empty for any other model. */
    const findEmbeddedRegions = (model) => {
      if (!model || !isLanguage(model, "kotlin")) return [];
      const source = model.getValue();
      return scanHeaders(source, name).map((hit) => toRegion(source, name, hit));
    };

    /** The whole buffer of a `name` model, or else the regions embedded in a Kotlin one. */
    const regionScopes = (model) => {
      if (!model) return [];
      if (isLanguage(model, name)) {
        const value = model.getValue();
        return [{ source: value, bodyStart: 0, bodyEnd: value.length, embedded: false }];
      }
      return findEmbeddedRegions(model);
    };

    /** The scope holding `offset`, or null. */
    const sourceScope = (model, offset) =>
      regionScopes(model).find((region) => region.bodyStart <= offset && offset <= region.bodyEnd) || null;

    return { findEmbeddedRegions, regionScopes, sourceScope };
  };

  /** A region whose source begins after the header line, which is not part of the program. */
  const bodyRegion = (source, name, hit) => ({
    source: source.slice(hit.bodyStart, hit.close),
    bodyStart: hit.bodyStart,
    bodyEnd: hit.close,
    headerStart: hit.markerStart,
    headerEnd: hit.markerStart + name.length + 1,
    embedded: true,
  });

  /** The Monaco range between two character offsets of `model`. */
  const rangeFromOffsets = (monaco, model, start, end) => {
    const s = model.getPositionAt(start);
    const e = model.getPositionAt(Math.max(start, end));
    return new monaco.Range(s.lineNumber, s.column, e.lineNumber, e.column);
  };

  /** Appends the token at region-local [start, end), skipping an empty one. */
  const pushToken = (tokens, kind, start, end, source, baseOffset) => {
    if (end <= start) return;
    tokens.push({ kind, start: baseOffset + start, end: baseOffset + end, text: source.slice(start, end) });
  };

  /** The first token touching `offset`, or null. */
  const tokenAt = (tokens, offset) =>
    tokens.find((token) => token.start <= offset && offset <= token.end) || null;

  /** Replaces the decorations `editor` holds under `key`, making the collection on first use. */
  const setCollection = (editor, key, decorations) => {
    if (!editor) return;
    if (!editor[key]) {
      editor[key] = editor.createDecorationsCollection ? editor.createDecorationsCollection([]) : { set: () => {} };
    }
    const collection = editor[key];
    if (collection && typeof collection.set === "function") collection.set(decorations);
  };

  /**
   * Sets `owner`'s markers on the editor's model from `analyze(region.source)`, whose issues have
   * region-local offsets. `label`, when given, is each marker's `source`.
   */
  const publishDiagnostics = (editor, scopes, analyze, owner, label) => {
    const monaco = monacoApi();
    const model = editor && editor.getModel && editor.getModel();
    if (!monaco || !monaco.editor || !model || typeof monaco.editor.setModelMarkers !== "function") return;
    const severityFor = (level) => {
      const S = monaco.MarkerSeverity;
      if (!S) return level === "error" ? 8 : 4;
      return level === "error" ? S.Error : S.Warning;
    };
    const markers = [];
    for (const region of scopes(model)) {
      for (const issue of analyze(region.source)) {
        const start = model.getPositionAt(region.bodyStart + issue.start);
        const end = model.getPositionAt(region.bodyStart + issue.end);
        markers.push({
          severity: severityFor(issue.severity),
          message: issue.message,
          ...(label ? { source: label } : {}),
          startLineNumber: start.lineNumber,
          startColumn: start.column,
          endLineNumber: end.lineNumber,
          endColumn: end.column,
        });
      }
    }
    monaco.editor.setModelMarkers(model, owner, markers);
  };

  /** The key a context badge is cached under: the edited box property, else `fallback`. */
  const contextKey = (editor, resolveContext, fallback) => {
    const resolved = resolveContext ? resolveContext(editor) : null;
    return resolved && resolved.uid && resolved.property ? resolved.uid + "::" + resolved.property : fallback;
  };

  /**
   * Runs `refresh` on a later tick, now and whenever the editor's text, model or model language
   * changes, and also when the cursor moves if `cursor` is set.
   */
  const refreshOnEdit = (editor, monaco, refresh, { cursor = false } = {}) => {
    const schedule = () => setTimeout(refresh, 0);
    if (cursor && editor.onDidChangeCursorPosition) editor.onDidChangeCursorPosition(schedule);
    if (editor.onDidChangeModelContent) editor.onDidChangeModelContent(schedule);
    if (editor.onDidChangeModel) editor.onDidChangeModel(schedule);
    // A model can be given its language in place, e.g. a box that becomes a Datalog box while open.
    const monacoForEvents = monaco || monacoApi();
    if (monacoForEvents && monacoForEvents.editor &&
        typeof monacoForEvents.editor.onDidChangeModelLanguage === "function") {
      monacoForEvents.editor.onDidChangeModelLanguage(schedule);
    }
    schedule();
  };

  /** Hands `extension` to the language-extension registry, queueing it if that is not loaded yet. */
  const registerExtension = (extension) => {
    if (root.FieldLanguageExtensions && typeof root.FieldLanguageExtensions.register === "function") {
      root.FieldLanguageExtensions.register(extension);
    } else {
      root.__fieldLanguageExtensionQueue = root.__fieldLanguageExtensionQueue || [];
      root.__fieldLanguageExtensionQueue.push(extension);
    }
  };

  /** Registers a standalone Monaco language (once) and sets its comment and bracket configuration. */
  const registerLanguage = (monaco, definition, configuration) => {
    if (!monaco || !monaco.languages || typeof monaco.languages.register !== "function") return;
    const alreadyRegistered = typeof monaco.languages.getLanguages === "function" &&
      monaco.languages.getLanguages().some((language) => language && language.id === definition.id);
    if (!alreadyRegistered) monaco.languages.register(definition);
    monaco.languages.setLanguageConfiguration(definition.id, configuration);
  };

  const api = {
    monacoApi,
    escapeHtml,
    scanHeaders,
    languageRegions,
    rangeFromOffsets,
    pushToken,
    tokenAt,
    setCollection,
    publishDiagnostics,
    contextKey,
    refreshOnEdit,
    registerExtension,
    registerLanguage,
  };
  root.FieldEmbeddedRegions = api;
  if (typeof define === "function" && define.amd) define("bithero/embeddedRegions", [], () => api);
})();
