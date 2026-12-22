let globalIS = null
const DEBUG_QUICKPICK = false;
const qpLog = (...args) => {
        if (DEBUG_QUICKPICK) console.info(...args);
};

const quickpickIsEditableTarget = (target) => {
        const el = target && target.nodeType === 1 ? target : document.activeElement
        if (!el) return false
        const tag = (el.tagName || "").toLowerCase()
        if (tag === "input" || tag === "textarea" || tag === "select") return true
        if (el.isContentEditable) return true
        if (el.closest && el.closest(".monaco-editor, .afield-palette, .quick-input-widget")) return true
        return false
}

// `show-cheatsheet` in ~/.afield/keybindings.yaml, "?" by default.
const quickpickIsHelpShortcut = (e) =>
        window.fieldKeybindings
                ? window.fieldKeybindings.matches(e, "show-cheatsheet")
                : (e.key === "?" && !e.ctrlKey && !e.metaKey && !e.altKey)

const initQuickPick = (is) => {
        globalIS = is.IQuickInputService

        // Expose the quick input module so other scripts (e.g. bootstrapMonaco.js) can access service identifiers.
        window.globalIS = is

        window.addEventListener("keydown", (e) => {
                if (quickpickIsHelpShortcut(e) && !quickpickIsEditableTarget(e.target)) {
                        e.preventDefault()
                        e.stopPropagation()
                        if (typeof showCheatsheet === "function") showCheatsheet()
                        return
                }

                const focused = document.activeElement
                const canvasReaderFocused = focused?.matches?.('[data-field-canvas-keyboard="true"]') && !quickpickIsEditableTarget(e.target)
                if (focused === document.body || canvasReaderFocused) {
                        qpLog(e.key)

                        let k = e.key
                        let found = lastActions.find(x => {
                                qpLog(" testing ", x)
                                let a = x.canvasKeybinding && x.canvasKeybinding(e)
                                qpLog(" got ", a)
                                return a
                        })
                        if (found) {
                                // A command may focus a new text input; consume its triggering character first.
                                e.preventDefault()
                                e.stopPropagation()
                                qpLog(" running ")
                                found.run()
                        }
                }
        })
}
window.initQuickPick = initQuickPick

let allActions = {
        base: []
}
// expose for other modules (docs iframe handler, etc.)
window.allActions = allActions

let lastActions = []
window.lastActions = lastActions
let monacoActionDisposers = new Map()

function normalizeActionsById(actions) {
        const byId = new Map()
        for (const action of actions || []) {
                if (!action || !action.id) continue
                byId.set(action.id, action)
        }
        return [...byId.values()]
}

function updateActions() {
        if (typeof window.refreshLayerShortcutActions === "function") {
                window.refreshLayerShortcutActions()
        }
        let all = []
        Object.keys(allActions).forEach(key => {
                all.push(...allActions[key])
        })
        setActions(all)
}

function setActions(actions) {
        actions = normalizeActionsById(actions)

        // Resolve every action's `keys` default against ~/.afield/keybindings.yaml before registering,
        // so both the Monaco binding and the canvas predicate come from the same (possibly rebound) spec.
        if (window.fieldKeybindings) {
                actions.forEach(a => window.fieldKeybindings.installOnAction(a))
                window.fieldKeybindings.scheduleInventoryReport()
        }

        let add = []
        let remove = []
        for (let a of actions) {
                let found = lastActions.find(x => x.id === a.id)
                if (!found) add.push(a)
                else if (found.label !== a.label || found.detail !== a.detail) {
                        remove.push(found)
                        add.push(a)
                }
        }

        for (let a of lastActions) {
                let found = actions.find(x => x.id === a.id)
                if (!found) remove.push(a)
        }

        for (let a of remove) {
                const disposer = monacoActionDisposers.get(a.id) || a.disposer
                if (disposer) {
                        disposer.dispose()
                }
                monacoActionDisposers.delete(a.id)
                delete a.disposer
        }

        if (window.globalEditor) for (let a of add) {
                const existing = monacoActionDisposers.get(a.id)
                if (existing) existing.dispose()
                a.disposer = globalEditor.addAction(a)
                monacoActionDisposers.set(a.id, a.disposer)
        }

        lastActions = actions
        window.lastActions = lastActions
}
window.updateActions = updateActions
window.setActions = setActions

/**
 * Drops every Monaco registration so the next updateActions() re-adds them all. Monaco snapshots an
 * action's keybinding when it is registered, so reloading keybindings.yaml has to tear the
 * registrations down — re-resolving the specs in place would have no effect.
 */
function resetActionRegistrations() {
        for (const disposer of monacoActionDisposers.values()) {
                if (disposer) disposer.dispose()
        }
        monacoActionDisposers.clear()
        lastActions.forEach(a => { delete a.disposer })
        lastActions = []
        window.lastActions = lastActions
}
window.resetActionRegistrations = resetActionRegistrations

// --- Anywhere palette support ---
const anywhereProviders = []
const usageKey = "quickpick_anywhere_usage"
let anywhereUsage = {}
const ANYWHERE_RESULT_LIMIT = 150
const SEMANTIC_PALETTE_RESULT_LIMIT = 24

// load usage eagerly so reranking has data even before the first palette open
loadUsage()

function ensureEditor() {
        let ed = window.globalEditor
        if (!ed && window.monaco && window.monaco.editor && typeof window.monaco.editor.getEditors === "function") {
                const editors = window.monaco.editor.getEditors()
                if (editors && editors.length > 0) {
                        ed = editors[0]
                        window.globalEditor = ed
                }
        }
        if (ed && typeof ed.focus === "function") {
                ed.focus()
        }
        return ed
}
window.ensureEditor = ensureEditor

function triggerQuickInput(run) {
        const editorContainer = document.querySelector('.monaco-editor-container')
        const textarea = document.querySelector("textarea.inputarea.monaco-mouse-cursor-text")
        if (editorContainer) {
                editorContainer.style.opacity = "1"
                editorContainer.style.visibility = "visible"
        }
        if (textarea) {
            try { textarea.focus() } catch (e) {}
        }
        try {
                run()
        } finally {
                // qpLog("quick input fallback", e)
                if (textarea) try { textarea.blur() } catch (_) {}
                const findInput = document.querySelector(".monaco-findInput .input")
                if (findInput) try { findInput.focus() } catch (_) {}
                const qi = document.querySelector('.quick-input-widget')
                if (qi) {
                        qi.style.visibility = "visible"
                        qi.style.display = "block"
                        qi.style.boxShadow = "none"
                }
                if (editorContainer) editorContainer.style.visibility = "hidden"
        }
}
window.triggerQuickInput = triggerQuickInput
window.ensureEditor = ensureEditor

let quickInputCommand = null
let quickInputCommandEditor = null

function loadUsage() {
        try {
                const raw = localStorage.getItem(usageKey)
                if (raw) anywhereUsage = JSON.parse(raw)
        } catch (e) {
                console.warn("failed to load anywhere usage", e)
        }
}

function saveUsage() {
        try {
                localStorage.setItem(usageKey, JSON.stringify(anywhereUsage))
        } catch (e) {
                console.warn("failed to save anywhere usage", e)
        }
}

function bumpUsage(key) {
        const now = Date.now()
        const entry = anywhereUsage[key] || { count: 0, last: 0 }
        entry.count += 1
        entry.last = now
        anywhereUsage[key] = entry
        saveUsage()
}

function registerAnywhereProvider(id, fetcher) {
        qpLog("[anywhere] register provider", id)
        anywhereProviders.push({ id, fetcher })
}
window.registerAnywhereProvider = registerAnywhereProvider

const currentDocumentNameForSemantic = () => {
        const raw = window.currentDocumentFilename || ""
        const text = String(raw || "").trim()
        if (!text) return ""
        return text.split(/[\\/]/).filter(Boolean).pop() || text
}

function boxElements() {
        return Array.from(document.getElementsByClassName("box") || [])
}

function boxTitle(box) {
        if (!box) return ""
        const ds = box.dataset || {}
        const textCandidate =
                ds.title ||
                ds.name ||
                box.name ||
                box.title ||
                (box.querySelector?.(".boxtitle, .title, .name, .boxname")?.textContent)
        const raw = (textCandidate || box.textContent || "").trim()
        if (raw) return raw.split("\n")[0].trim()
        return box.uid || ""
}

const anywhereScopes = {
        control: ["control"], controls: ["control"],
        box: ["box"], boxes: ["box"],
        property: ["box-prop"], properties: ["box-prop"], prop: ["box-prop"],
        docs: ["docs"], doc: ["docs"],
        command: ["command"], commands: ["command"], cmd: ["command"],
        macro: ["macro"], macros: ["macro"],
        guide: ["guide"], guides: ["guide"],
        links: ["passage-source", "passage-backlink"], sources: ["passage-source"], backlinks: ["passage-backlink"],
        workspace: ["workspace"], document: ["workspace"], documents: ["workspace"],
        code: ["box-prop", "semantic"], semantic: ["semantic"],
}
const anywherePrefixScopes = { ">": ["control"], "?": ["docs"], "`": ["box-prop", "semantic"], ",": ["box"] }

function paletteAnywhereQuery(value) {
        const query = String(value || "").trim()
        const prefixProviders = anywherePrefixScopes[query[0]]
        if (prefixProviders) return { query: query.slice(1).trim(), providers: prefixProviders }
        const match = /^([a-z-]+):\s*(.*)$/i.exec(query)
        const providers = match && anywhereScopes[match[1].toLowerCase()]
        return Array.isArray(providers) ? { query: match[2].trim(), providers } : { query, providers: null }
}

function paletteControlLabel(control) {
        return String(control.querySelector(".field-label")?.textContent ||
                control.getAttribute("aria-label") || control.querySelector("button")?.textContent || "")
                .replace(/\s+/g, " ").trim()
}

function paletteControls(box) {
        return [...box.querySelectorAll(".outputArea .field-control")].filter(control => control.closest(".box") === box)
}

function paletteControlChannel(control) {
        return control.closest(".disclosure")?.__disclosureId || ""
}

function paletteControlId(control) {
        return control.dataset.sliderId || control.dataset.controlId || control.querySelector("input, textarea, select, button")?.id || ""
}

function paletteResolveControl(target) {
        const box = selectBoxByUid(target.boxId)
        if (!box) return null
        if (target.element.isConnected && target.element.closest(".box") === box) return target.element
        const sameId = target.controlId && paletteControls(box).find(control => paletteControlId(control) === target.controlId)
        if (sameId) return sameId
        return paletteControls(box).filter(control => paletteControlLabel(control) === target.label &&
                paletteControlChannel(control) === target.channel)[target.occurrence] || null
}

function paletteControlValue(control) {
        const input = control.querySelector("input, textarea, select")
        if (input?.type === "checkbox") return input.checked ? "On" : "Off"
        if (input?.type === "password") return input.value ? "••••••••" : ""
        if (input?.type === "file") return [...input.files || []].map(file => file.name).join(", ") || "No file selected"
        if (input) return input.value
        if (control.classList.contains("field-button")) return control.querySelector("button")?.getAttribute("aria-pressed") === "true" ? "Held" : "Released"
        return control.querySelector(".field-value")?.textContent.trim() || control.dataset.value || ""
}

async function paletteRevealControl(target) {
        const box = selectBoxByUid(target.boxId)
        if (!box || !paletteResolveControl(target)) return
        applySelection(box, null, async () => {
                let control = paletteResolveControl(target)
                if (!control) return
                const panels = []
                for (let panel = control.closest(".disclosure"); panel; panel = panel.parentElement?.closest(".disclosure")) panels.unshift(panel)
                panels.forEach(panel => window.disclosureInterface?.(panel.closest(".disclosure-group"))?.open(panel.__disclosureId))
                // Wait for selection/editor layout and disclosure sizing before measuring the target.
                let previous = "", stable = 0
                for (let i = 0; i < 60 && stable < 3; i++) {
                        await new Promise(requestAnimationFrame)
                        if (!(window.selectedList || []).includes(box)) return
                        control = paletteResolveControl(target)
                        if (!control) return
                        if (window.globalEditor && (window.currentSelectedCode?.[0] !== box ||
                                window.currentSelectedProperty !== window.selectedProperty)) { stable = 0; continue }
                        const r = control.getBoundingClientRect()
                        const editorElement = document.querySelector(".monaco-editor-container")
                        const editor = editorElement?.getBoundingClientRect(), editorStyle = editorElement && getComputedStyle(editorElement)
                        const next = [r.width, r.height, editor?.left, editor?.width].map(v => Math.round(v || 0)).join(",") +
                                `:${editorStyle?.visibility}:${editorStyle?.opacity}`
                        stable = next === previous ? stable + 1 : 0
                        previous = next
                }
                // Scroll only the output's own scrollers; the canvas moves through its camera.
                for (let parent = control.parentElement; parent && parent !== box; parent = parent.parentElement) {
                        const style = getComputedStyle(parent), r = parent.getBoundingClientRect(), c = control.getBoundingClientRect()
                        const scale = parent.offsetWidth ? r.width / parent.offsetWidth : 1
                        if (/auto|scroll/.test(style.overflowY) && (c.top < r.top || c.bottom > r.bottom)) parent.scrollTop += (c.top + c.height / 2 - r.top - r.height / 2) / scale
                        if (/auto|scroll/.test(style.overflowX) && (c.left < r.left || c.right > r.right)) parent.scrollLeft += (c.left + c.width / 2 - r.left - r.width / 2) / scale
                }
                window.frameControlElement?.(control)
                control.classList.add("afield-control-reveal")
                setTimeout(() => control.classList.remove("afield-control-reveal"), 1600)
        })
}

function paletteMountControlPreview(doc, target) {
        const host = doc.querySelector(".afield-palette-control-preview")
        if (!host) return
        let previous = ""
        const render = () => {
                const control = paletteResolveControl(target)
                const value = control ? paletteControlValue(control) : "No longer available"
                doc.querySelector(".afield-palette-control-value").textContent = value
                if (!control) { host.replaceChildren(); return }
                const snapshot = control.outerHTML + value
                if (snapshot === previous) return
                previous = snapshot
                const clone = control.cloneNode(true)
                ;[clone, ...clone.querySelectorAll("*")].forEach(node => {
                        for (const attr of [...node.attributes]) {
                                if (/^on/i.test(attr.name) || ["id", "for", "data-slider-id", "data-control-id", "aria-labelledby", "aria-describedby"].includes(attr.name)) node.removeAttribute(attr.name)
                        }
                })
                clone.querySelectorAll("script, iframe").forEach(node => node.remove())
                clone.dataset.send = "false"
                clone.inert = true
                const originals = control.querySelectorAll("input, textarea, select")
                clone.querySelectorAll("input, textarea, select").forEach((input, i) => {
                        if (input.type !== "file") input.value = originals[i].value
                        if (input.type === "checkbox") input.checked = originals[i].checked
                })
                host.replaceChildren(clone)
        }
        render()
        const timer = setInterval(() => { if (!host.isConnected) clearInterval(timer); else render() }, 150)
        return () => clearInterval(timer)
}

function bootstrapAnywhereProviders() {
        if (bootstrapAnywhereProviders._installed) return
        bootstrapAnywhereProviders._installed = true

        const propertyNames = [
                "code",
                "vertex",
                "vertex_fragment",
                "vertex_s",
                "fragment",
                "fragment_s",
                "compute",
                "compute_s",
                "task",
                "task_s",
                "mesh",
                "mesh_s",
                "raygen",
                "raygen_s",
                "miss",
                "miss_s",
                "closesthit",
                "closesthit_s",
                "anyhit",
                "anyhit_s",
                "intersection",
                "intersection_s",
                "callable",
                "callable_s",
                "preamble",
                "metadata",
        ]

        registerAnywhereProvider("control", query => {
                const results = []
                for (const box of boxElements()) {
                        if (!box.uid) continue
                        const occurrences = new Map()
                        for (const element of paletteControls(box)) {
                                const label = paletteControlLabel(element)
                                if (!label) continue
                                const channel = paletteControlChannel(element), key = JSON.stringify([channel, label])
                                const occurrence = occurrences.get(key) || 0
                                occurrences.set(key, occurrence + 1)
                                const boxId = box.uid, name = paletteBoxName(box)
                                if (query && !Number.isFinite(paletteFuzzyScore(query, `${label} ${name} ${channel}`))) continue
                                const controlTarget = { boxId, label, channel, occurrence, element, controlId: paletteControlId(element) }
                                results.push({ id: JSON.stringify([boxId, channel, label, occurrence]), label, boxId,
                                        description: [name, channel].filter(Boolean).join(" · "), detail: paletteControlValue(element),
                                        icon: "co", controlTarget, exactMatch: !!query && label.toLowerCase() === query.toLowerCase(),
                                        score: query && label.toLowerCase().includes(query.toLowerCase()) ? 32 : 0,
                                        run: () => paletteRevealControl(controlTarget) })
                        }
                }
                return results
        })

        registerAnywhereProvider("command", query => collectDocumentCommandItems()
                .filter(item => !query || Number.isFinite(paletteFuzzyScore(query, `${item.label} ${item.detail}`)))
                .map(item => ({ ...item, category: "Commands", commandItem: item })))

        // Box name / id provider
        registerAnywhereProvider("box", (query) => {
                const q = (query || "").toLowerCase()
                const results = []
                const boxes = boxElements()
                boxes.forEach((box) => {
                        const title = boxTitle(box)
                        const uid = box.uid || title || "(unknown)"
                        if (q && !Number.isFinite(paletteFuzzyScore(q, [[title, 1], [uid, 0.8]]))) return
                        results.push({
                                id: uid,
                                label: title || uid,
                                description: "Box",
                                detail: "",
                                boxId: uid,
                                property: null,
                                run: () => selectBoxByUid(uid)
                        })
                })
                qpLog("[anywhere] box provider enumeration", { boxes: boxes.length, results: results.length })
                return results
        })

        // Box property text search provider
        registerAnywhereProvider("box-prop", (query) => {
                const q = (query || "").toLowerCase()
                const results = []
                const boxes = boxElements()
                boxes.forEach((box) => {
                        const uid = box.uid || ""
                        const title = boxTitle(box) || uid
                        propertyNames.forEach((prop) => {
                                const val = box[prop]
                                if (typeof val !== "string" || !val) return
                                const words = q.split(/\s+/).filter(Boolean)
                                const valLower = val.toLowerCase()
                                if (q && !words.every((w) => valLower.includes(w))
                                        && !Number.isFinite(paletteFuzzyScore(q, `${title} ${prop}`))) return
                                let preview = val.replace(/\s+/g, " ")
                                if (q) {
                                        const idx = preview.toLowerCase().indexOf(words[0] || q)
                                        if (idx >= 0) {
                                                const start = Math.max(0, idx - 20)
                                                const end = Math.min(preview.length, idx + (words[0] || q).length + 60)
                                                preview = (start > 0 ? "…" : "") + preview.slice(start, end) + (end < preview.length ? "…" : "")
                                        } else {
                                                preview = preview.slice(0, 80)
                                        }
                                } else {
                                        preview = preview.slice(0, 80)
                                }
                                results.push({
                                        id: `${uid}-${prop}`,
                                        label: `${title} / ${prop}`,
                                        description: preview,
                                        detail: "",
                                        boxId: uid,
                                        property: prop,
                                        score: 1,
                                        run: () => {
                                                const el = selectBoxByUid(uid)
                                                setSelectedProperty(prop)
                                                return el
                                        }
                                })
                        })
                })
                qpLog("[anywhere] box-prop enumeration", { boxes: boxes.length, props: propertyNames.length, results: results.length, query: q })
                return results
        })

        registerAnywhereProvider("guide", async (query) => {
                if (typeof window.showDocumentGuide !== "function") return []
                const q = String(query || "").trim().toLowerCase()
                let guides = []
                try { guides = await window.documentGuidePaletteList?.() || [] }
                catch (error) { console.warn("document guide list failed", error) }
                return [{
                        id: "document-viewer",
                        label: "Document Viewer",
                        description: "Browse this document’s Markdown guides and notes",
                        detail: "Open the guide reader at the last page you were reading.",
                        score: 36,
                        exactMatch: q === "document viewer",
                        run: () => window.showDocumentGuide(),
                }, ...guides.map(guide => ({
                        id: `document-guide-${guide.path}`,
                        label: guide.title || guide.path,
                        // A note's path is its box, not a file: describe it by what it is.
                        description: guide.kind === "note" ? `box notes · ${guide.uid}` : guide.path,
                        detail: guide.kind === "note"
                                ? "Read this box’s notes in the document viewer."
                                : guide.kind === "docs" ? `Open ${guide.docs} in the docs pane.`
                                : "Read this Markdown file in the document viewer.",
                        path: guide.path,
                        score: 36,
                        exactMatch: !!q && [guide.title, guide.path, guide.path.split('/').pop()]
                                .some(value => String(value || '').toLowerCase() === q),
                        run: () => window.showDocumentGuide(guide.path),
                }))].filter(item => Number.isFinite(paletteFuzzyScore(query,
                        `${item.label} ${item.description} ${item.detail} Document Guides`)))
        })

        for (const direction of ["source", "backlink"]) {
                registerAnywhereProvider(`passage-${direction}`, (query) =>
                        (window.queryTextFrameLinks?.({query, direction}) || []).slice(0, 40).map(link => ({
                                id: `${link.destinationUid}-${link.passageId || link.href}-${link.occurrence}`,
                                label: direction === "source" ? `Source: ${link.sourceName}` : `Backlink: ${link.destinationName}`,
                                description: `${link.kind} · ${link.sourceName} → ${link.destinationName}${link.lost ? " · lost" : ""}`,
                                detail: link.text.replace(/\s+/g, " ").slice(0, 240),
                                icon: direction === "source" ? "↗" : "↶",
                                score: 25,
                                serverRanked: true,
                                run: () => window.followTextFrameLink?.(link, direction),
                        }))
                )
        }

        let macroCache = null
        let macroCacheAt = 0
        const macroCacheTtlMs = 750
        const loadMacrosForPalette = () => {
                const now = Date.now()
                if (macroCache && now - macroCacheAt < macroCacheTtlMs) return Promise.resolve(macroCache)
                if (typeof window.macroPaletteList !== "function") return Promise.resolve([])
                return Promise.resolve(window.macroPaletteList())
                        .then((items) => {
                                macroCache = Array.from(items || [])
                                macroCacheAt = Date.now()
                                return macroCache
                        })
                        .catch((error) => {
                                console.warn("macro palette list failed", error)
                                return []
                        })
        }

        registerAnywhereProvider("macro", (query) => {
                const q = (query || "").trim().toLowerCase()
                return loadMacrosForPalette().then((macros) => {
                        const selectedCount = paletteSelectedBoxes().length
                        return macros.map((macro) => {
                                const name = String(macro.name || "")
                                const scope = String(macro.scope || "document")
                                const projectName = String(macro.projectName || "")
                                if (q && !Number.isFinite(paletteFuzzyScore(q, [[name, 1], [`${scope} macro run`, 0.6]]))) return null
                                const exact = q && name.toLowerCase() === q
                                const starts = q && name.toLowerCase().startsWith(q)
                                return {
                                        id: `macro-${scope}-${projectName}-${name}`,
                                        label: `Run macro: ${name}`,
                                        description: `${scope}${projectName ? ` · ${projectName}` : ""}`,
                                        detail: selectedCount > 0 ? `Runs against ${selectedCount} selected box${selectedCount === 1 ? "" : "es"}` : "Runs in the current document",
                                        scope,
                                        projectName,
                                        macroName: name,
                                        score: 18 + (exact ? 12 : starts ? 6 : 0),
                                        run: () => {
                                                if (typeof window.macroPaletteRun !== "function") {
                                                        console.warn("macroPaletteRun unavailable")
                                                        return
                                                }
                                                Promise.resolve(window.macroPaletteRun(name, scope, projectName))
                                                        .catch((error) => {
                                                                const message = error && (error.message || String(error)) || "Macro run failed"
                                                                if (typeof window.notify === "function") window.notify(message, "error")
                                                                else console.warn(message)
                                                        })
                                        }
                                }
                        }).filter(Boolean)
                })
        })

        // Semantic provider (AI4). A single embedding pass with no corpus
        // filter searches every indexed corpus at once — the current document
        // and the rest of the workspace ("workspace"), the Field source tree
        // ("field-internals", i.e. src/), and the AI4-indexed documentation
        // ("documentation", i.e. public/docs/**/*.md). Hits are split into
        // categories by corpus below; current-document hits keep the strongest
        // boost so local matches still surface first.
        registerAnywhereProvider("semantic", (query) => {
                const q = String(query || "").trim()
                if (q.length < 3) return []
                const currentDoc = currentDocumentNameForSemantic()
                return paletteSemanticSearch(q, {
                        limit: 30,
                        includeSource: true,
                        timeoutMs: 3000,
                }).then((hits) => hits.map((hit, index) => {
                        const corpus = String(hit.corpus || "").toLowerCase()
                        let category
                        let score
                        if (corpus === "documentation") {
                                category = "Documentation"
                                score = 30 - index * 0.01
                        } else if (corpus === "field-internals") {
                                category = "Field Source (src/)"
                                score = 28 - index * 0.01
                        } else if (currentDoc && hit.documentName && hit.documentName === currentDoc) {
                                category = "Semantic in Current Document"
                                score = 34 - index * 0.01
                        } else {
                                category = "Semantic in Workspace"
                                score = 30 - index * 0.01
                        }
                        return paletteItemForSemanticHit(hit, {
                                prefix: `semantic-${corpus || "workspace"}`,
                                category,
                                score,
                        })
                })).catch((error) => {
                        console.warn("semantic palette search failed", error)
                        return []
                })
        })

        // Documentation text (/api/docs-search): page titles, headings, code examples and prose,
        // matched literally so an identifier from an example (`once.renderer`) finds its page.
        const docsCategories = {
                page: "Docs Pages",
                section: "Docs Sections",
                code: "Docs Code Examples",
                text: "Docs Text",
        }
        const docsScores = { page: 28, section: 26, code: 24, text: 18 }
        registerAnywhereProvider("docs", (query) => {
                const q = String(query || "").trim()
                if (q.length < 2) return []
                return fetch(`/api/docs-search?${new URLSearchParams({ q, limit: "40" })}`, { cache: "no-store" })
                        .then((response) => response.ok ? response.json() : { hits: [] })
                        .then((payload) => (payload.hits || []).map((hit, index) => ({
                                id: `docs-${hit.kind}-${hit.page}-${hit.line}`,
                                category: docsCategories[hit.kind] || "Docs",
                                label: hit.kind === "page" ? hit.pageTitle
                                        : hit.kind === "section" ? hit.heading
                                        : hit.snippet,
                                description: hit.kind === "page" ? hit.page
                                        : [hit.pageTitle, hit.heading].filter(Boolean).join(" › "),
                                icon: hit.kind === "code" ? "{}" : "doc",
                                path: `${hit.page}:${hit.line}`,
                                language: hit.language || "",
                                docsHit: hit,
                                serverRanked: true,
                                score: (docsScores[hit.kind] || 12) - index * 0.01,
                                run: () => {
                                        if (typeof window.switchToDocsIframe === "function") window.switchToDocsIframe(hit.url)
                                        else window.open(hit.url, "_blank")
                                },
                        })))
                        .catch((error) => {
                                console.warn("docs palette search failed", error)
                                return []
                        })
        })

        // Other documents: the /welcome workspace search, which also returns the bundled starting
        // points and templates. Those open as an editable copy, exactly as /welcome opens them.
        const openWorkspaceDocument = (filename) => {
                window.location.href = `/index.html?${new URLSearchParams({ file: filename })}`
        }
        const openBundledDocument = async (name) => {
                try {
                        const response = await fetch(`/api/starting-points/open?${new URLSearchParams({ name })}`, {
                                method: "POST",
                                cache: "no-store",
                        })
                        if (!response.ok) throw new Error(`HTTP ${response.status}`)
                        const payload = await response.json()
                        if (payload && payload.filename) openWorkspaceDocument(payload.filename)
                } catch (error) {
                        const message = `Could not open ${name}: ${error.message}`
                        if (typeof window.notify === "function") window.notify(message, "error")
                        else console.warn(message)
                }
        }
        const workspaceCategories = {
                "starting-point": "Starting Points",
                "template": "Templates",
        }
        registerAnywhereProvider("workspace", (query) => {
                const q = String(query || "").trim()
                if (q.length < 2) return []
                const params = new URLSearchParams({ q, maxDocuments: "12", maxMatchesPerDocument: "3", maxScanMillis: "1500" })
                const current = currentDocumentNameForSemantic()
                return fetch(`/api/workspace-search?${params}`, { cache: "no-store" })
                        .then((response) => response.ok ? response.json() : { documents: [] })
                        .then((payload) => (payload.documents || [])
                                .filter((doc) => doc.kind !== "project" && !((doc.kind || "document") === "document" && doc.filename === current))
                                .map((doc, index) => {
                                        const kind = doc.kind || ""
                                        const bundled = kind === "starting-point" || kind === "template"
                                        const match = (doc.matches || [])[0] || {}
                                        const exact = doc.filename.toLowerCase() === q.toLowerCase()
                                        return {
                                                id: `workspace-${kind}-${doc.filename}`,
                                                category: workspaceCategories[kind] || "Workspace Documents",
                                                label: doc.filename,
                                                description: match.snippet
                                                        ? `${match.boxName} / ${match.property}: ${match.snippet}`
                                                        : `${doc.numBoxes} boxes`,
                                                icon: bundled ? "sp" : "fd",
                                                workspaceDoc: doc,
                                                serverRanked: true,
                                                exactMatch: exact && bundled,
                                                score: (kind === "starting-point" ? 20 : bundled ? 14 : 12) + (exact ? 8 : 0) - index * 0.01,
                                                run: () => bundled ? openBundledDocument(doc.filename) : openWorkspaceDocument(doc.filename),
                                        }
                                }))
                        .catch((error) => {
                                console.warn("workspace palette search failed", error)
                                return []
                        })
        })
}
window.bootstrapAnywhereProviders = bootstrapAnywhereProviders
bootstrapAnywhereProviders()

function selectBoxByUid(uid) {
        const boxes = document.getElementsByClassName("box")
        for (let i = 0; i < boxes.length; i++) {
                const box = boxes[i]
                if (box.uid === uid) {
                        return box
                }
        }
        return null
}

function setSelectedProperty(prop) {
        if (!prop) return
        window.selectedProperty = prop
        window.currentSelectedProperty = prop
}

let highlightedBox = null
function clearHoverHighlight() {
        if (!highlightedBox) return
        if (highlightedBox.__qpPrevOutline !== undefined) {
                highlightedBox.style.outline = highlightedBox.__qpPrevOutline
                delete highlightedBox.__qpPrevOutline
        } else {
                highlightedBox.style.outline = ""
        }
        if (highlightedBox.__qpPrevOutlineOffset !== undefined) {
                highlightedBox.style.outlineOffset = highlightedBox.__qpPrevOutlineOffset
                delete highlightedBox.__qpPrevOutlineOffset
        } else {
                highlightedBox.style.outlineOffset = ""
        }
        highlightedBox = null
}

function highlightBox(uid) {
        const el = selectBoxByUid(uid)
        if (!el) {
                clearHoverHighlight()
                return
        }
        if (highlightedBox === el) return
        clearHoverHighlight()
        el.__qpPrevOutline = el.style.outline
        el.__qpPrevOutlineOffset = el.style.outlineOffset
        el.style.outline = "2px dashed #5af"
        el.style.outlineOffset = "8px"
        highlightedBox = el
}

function applySelection(box, property, onSelected) {
        if (!box) return
        const w = window

        if (typeof w.deselectBox !== "function" || typeof w.selectBox !== "function") {
                console.error("applySelection requires deselectBox/selectBox from Main.kt")
                throw new Error("Selection APIs unavailable")
        }

        // Ensure even the currently-selected box is cycled through deselect/select
        (w.selectedList || []).slice().forEach((b) => w.deselectBox(b))
        w.deselectBox(box)
        setTimeout(() => {
                w.selectBox(box)
                setSelectedProperty(property || w.selectedProperty || "code")
                onSelected?.()
        }, 200)
}
window.applySelection = applySelection

// A small, slowly fading nudge toward things picked before, inside each group. The strong
// effect is the "Recent" group the palette pulls to the top (palettePromoteRecent); this only
// breaks near-ties further down. The result limit applies after the palette's own matching,
// so a large document's matching boxes are not cut before they are scored.
function rerank(results) {
        const now = Date.now()
        return results.map((r) => {
                const key = `${r.provider}:${r.id}`
                const u = anywhereUsage[key] || { count: 0, last: 0 }
                const freq = 3 * Math.log(u.count + 1)
                const recency = u.last ? 15 * Math.pow(0.5, Math.max(0, now - u.last) / (2 * 24 * 3600e3)) : 0
                const base = r.score || 0
                return { ...r, score: base + freq + recency, usageKey: key }
        }).sort((a, b) => Number(!!b.exactMatch) - Number(!!a.exactMatch) || b.score - a.score)
}

const paletteEscapeHtml = (value) =>
        String(value ?? "")
                .replace(/&/g, "&amp;")
                .replace(/</g, "&lt;")
                .replace(/>/g, "&gt;")
                .replace(/"/g, "&quot;")
                .replace(/'/g, "&#39;")

const paletteProviderTitle = (provider) => {
        const titles = {
                "box": "Boxes",
                "control": "Controls",
                "command": "Commands",
                "box-prop": "Properties",
                "semantic": "Semantic",
                "semantic-current": "Semantic in Current Document",
                "field": "Field",
                "editor": "Editor",
                "macro": "Macros",
                "guide": "Document Guides",
                "passage-source": "Link Sources",
                "passage-backlink": "Backlinks",
                "docs": "Docs",
                "workspace": "Workspace Documents",
                "option": "Options",
        }
        return titles[provider] || String(provider || "Other").replace(/[-_]+/g, " ").replace(/\b\w/g, (m) => m.toUpperCase())
}

const paletteIconFor = (item) => {
        if (item.icon) return item.icon
        if (item.provider === "macro") return "ma"
        if (item.provider === "guide") return "md"
        if (item.property) return "pr"
        if (item.boxId) return "bx"
        if (item.category === "Editor") return "ed"
        if (item.category === "Properties") return "pr"
        return "cmd"
}

// paletteFuzzyScore / paletteFuzzyMatch live in paletteFuzzy.js (loaded first).

const paletteRenderLabel = (label, query) => {
        const text = String(label || "")
        const hit = String(query || "").trim() ? paletteFuzzyMatch(query, text) : null
        if (!hit || !hit.positions.length) return paletteEscapeHtml(text)
        const marked = new Set(hit.positions)
        let html = ""
        for (let i = 0; i < text.length;) {
                const on = marked.has(i)
                let k = i
                while (k < text.length && marked.has(k) === on) k++
                const chunk = paletteEscapeHtml(text.slice(i, k))
                html += on ? `<span class="afield-palette-match">${chunk}</span>` : chunk
                i = k
        }
        return html
}

const PALETTE_SHADER_KEYWORDS = new Set([
        "attribute", "break", "buffer", "case", "centroid", "coherent", "const", "continue", "default",
        "discard", "do", "else", "flat", "for", "groupshared", "highp", "if", "in", "inline", "inout",
        "invariant", "layout", "lowp", "mediump", "namespace", "noperspective", "out", "override",
        "patch", "precision", "public", "readonly", "restrict", "return", "sample", "shared", "smooth",
        "static", "struct", "subroutine", "switch", "uniform", "varying", "volatile", "while", "writeonly"
])

const PALETTE_SHADER_TYPES = new Set([
        "void", "bool", "int", "uint", "float", "double", "half",
        "vec2", "vec3", "vec4", "ivec2", "ivec3", "ivec4", "uvec2", "uvec3", "uvec4", "bvec2", "bvec3", "bvec4",
        "dvec2", "dvec3", "dvec4", "mat2", "mat3", "mat4", "mat2x2", "mat2x3", "mat2x4", "mat3x2", "mat3x3",
        "mat3x4", "mat4x2", "mat4x3", "mat4x4", "dmat2", "dmat3", "dmat4",
        "float2", "float3", "float4", "float2x2", "float3x3", "float4x4", "half2", "half3", "half4",
        "int2", "int3", "int4", "uint2", "uint3", "uint4", "bool2", "bool3", "bool4", "vector", "matrix",
        "sampler1D", "sampler2D", "sampler3D", "samplerCube", "sampler2DArray", "samplerCubeArray",
        "isampler2D", "usampler2D", "image1D", "image2D", "image3D", "imageCube", "atomic_uint",
        "SamplerState", "SamplerComparisonState", "Texture1D", "Texture2D", "Texture3D", "TextureCube",
        "RWTexture1D", "RWTexture2D", "RWTexture3D", "StructuredBuffer", "RWStructuredBuffer",
        "ByteAddressBuffer", "RWByteAddressBuffer", "ConstantBuffer", "RaytracingAccelerationStructure"
])

const PALETTE_SHADER_LITERALS = new Set(["true", "false", "nullptr"])

const PALETTE_SHADER_BUILTINS = new Set([
        "abs", "acos", "all", "any", "asin", "atan", "ceil", "clamp", "cos", "cross", "degrees", "determinant",
        "distance", "dot", "dFdx", "dFdy", "ddx", "ddy", "equal", "exp", "exp2", "faceforward", "floor", "fract",
        "frac", "fwidth", "greaterThan", "greaterThanEqual", "inversesqrt", "length", "lessThan", "lessThanEqual",
        "lerp", "log", "log2", "max", "min", "mix", "mod", "mul", "normalize", "not", "notEqual", "pow", "radians",
        "reflect", "refract", "round", "rsqrt", "saturate", "sign", "sin", "smoothstep", "sqrt", "step", "tan",
        "tex2D", "texture", "textureGrad", "textureLod", "transpose",
        "gl_FragCoord", "gl_FragDepth", "gl_GlobalInvocationID", "gl_InstanceIndex", "gl_LocalInvocationID",
        "gl_Position", "gl_VertexIndex", "SV_Position", "SV_Target", "SV_DispatchThreadID", "SV_GroupID",
        "SV_GroupIndex", "SV_GroupThreadID", "SV_VertexID", "SV_InstanceID"
])

const paletteShaderLanguages = new Set(["glsl", "slang"])

const paletteHighlightShaderCode = (source) => {
        let out = ""
        let i = 0
        let lineStart = true
        const text = String(source || "")
        const push = (className, value) => {
                out += `<span class="${className}">${paletteEscapeHtml(value)}</span>`
        }

        while (i < text.length) {
                const ch = text[i]
                const next = text[i + 1]

                if (lineStart && ch === "#") {
                        const end = text.indexOf("\n", i)
                        const stop = end === -1 ? text.length : end
                        push("hljs-meta", text.slice(i, stop))
                        i = stop
                        lineStart = false
                        continue
                }

                if (ch === "/" && next === "/") {
                        const end = text.indexOf("\n", i)
                        const stop = end === -1 ? text.length : end
                        push("hljs-comment", text.slice(i, stop))
                        i = stop
                        lineStart = false
                        continue
                }

                if (ch === "/" && next === "*") {
                        const end = text.indexOf("*/", i + 2)
                        const stop = end === -1 ? text.length : end + 2
                        push("hljs-comment", text.slice(i, stop))
                        lineStart = text.slice(i, stop).endsWith("\n")
                        i = stop
                        continue
                }

                if (ch === "\"" || ch === "'") {
                        const quote = ch
                        let j = i + 1
                        while (j < text.length) {
                                if (text[j] === "\\" && j + 1 < text.length) {
                                        j += 2
                                        continue
                                }
                                if (text[j] === quote) {
                                        j++
                                        break
                                }
                                j++
                        }
                        push("hljs-string", text.slice(i, j))
                        i = j
                        lineStart = false
                        continue
                }

                const attribute = text.slice(i).match(/^\[[A-Za-z_][A-Za-z0-9_]*(?:\s*\([^)\]]*\))?\]/)
                if (attribute) {
                        push("hljs-meta", attribute[0])
                        i += attribute[0].length
                        lineStart = false
                        continue
                }

                const number = text.slice(i).match(/^(?:0x[0-9a-fA-F]+|(?:\d+\.\d*|\.\d+|\d+)(?:[eE][+-]?\d+)?)[uUlLfFhH]?/)
                if (number) {
                        push("hljs-number", number[0])
                        i += number[0].length
                        lineStart = false
                        continue
                }

                const ident = text.slice(i).match(/^[A-Za-z_][A-Za-z0-9_]*/)
                if (ident) {
                        const word = ident[0]
                        if (PALETTE_SHADER_KEYWORDS.has(word)) push("hljs-keyword", word)
                        else if (PALETTE_SHADER_TYPES.has(word)) push("hljs-type", word)
                        else if (PALETTE_SHADER_LITERALS.has(word)) push("hljs-literal", word)
                        else if (PALETTE_SHADER_BUILTINS.has(word) || word.startsWith("gl_") || word.startsWith("SV_")) push("hljs-built_in", word)
                        else out += paletteEscapeHtml(word)
                        i += word.length
                        lineStart = false
                        continue
                }

                out += paletteEscapeHtml(ch)
                lineStart = ch === "\n" || (lineStart && /\s/.test(ch))
                i++
        }

        return out
}

const paletteTextPreview = (text, empty = "No preview available", language = "") => {
        const raw = String(text || "")
        if (!raw.trim()) return `<div class="afield-palette-doc-empty">${paletteEscapeHtml(empty)}</div>`
        const trimmed = raw.length > 5000 ? `${raw.slice(0, 5000)}\n...` : raw
        const languageClass = language ? ` class="language-${paletteEscapeHtml(language)}"` : ""
        if (paletteShaderLanguages.has(String(language || "").toLowerCase())) {
                return `<pre class="afield-palette-code"><code${languageClass} data-palette-highlighted="shader">${paletteHighlightShaderCode(trimmed)}</code></pre>`
        }
        return `<pre class="afield-palette-code"><code${languageClass}>${paletteEscapeHtml(trimmed)}</code></pre>`
}

const paletteSemanticSearch = async (query, options = {}) => {
        const q = String(query || "").trim()
        if (!q) return []
        const controller = options.timeoutMs || options.signal ? new AbortController() : null
        let timeoutId = null
        if (controller && options.signal) {
                if (options.signal.aborted) controller.abort()
                else options.signal.addEventListener("abort", () => controller.abort(), { once: true })
        }
        if (controller && options.timeoutMs) {
                timeoutId = setTimeout(() => controller.abort(), Math.max(250, Number(options.timeoutMs) || 2500))
        }
        const body = {
                query: q,
                limit: Math.max(1, Math.min(Number(options.limit) || SEMANTIC_PALETTE_RESULT_LIMIT, 50)),
                corpus: options.corpus || "",
                documentName: options.documentName || "",
                boxId: options.boxId || "",
                property: options.property || "",
                rebuildIfEmpty: false,
                includeSource: options.includeSource !== false,
                includeCapsule: !!options.includeCapsule,
        }
        const response = await fetch("/api/semantic-search/query", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                cache: "no-store",
                signal: controller ? controller.signal : undefined,
                body: JSON.stringify(body),
        }).finally(() => {
                if (timeoutId) clearTimeout(timeoutId)
        })
        try {
                const payload = await response.json().catch(() => ({}))
                if (!response.ok) throw new Error(payload.error || `HTTP ${response.status}`)
                if (payload.success === false) {
                        const message = payload.message || "semantic search unavailable"
                        if (payload.status && payload.status.indexStale) console.warn(`${message}; semantic index is stale`)
                        return []
                }
                return Array.isArray(payload.results) ? payload.results : []
        } finally {
                if (timeoutId) clearTimeout(timeoutId)
        }
}

const paletteSemanticTitle = (hit) => {
        const box = hit.boxName || hit.title || hit.symbol || hit.path || "Semantic result"
        const property = hit.property || hit.kind || ""
        return property ? `${box} / ${property}` : box
}

const paletteSemanticDescription = (hit) => {
        const parts = []
        if (hit.documentName) parts.push(hit.documentName)
        if (hit.language) parts.push(hit.language)
        if (hit.line > 0) parts.push(`line ${hit.line}`)
        const score = Number(hit.score)
        if (Number.isFinite(score)) parts.push(score.toFixed(3))
        return parts.join(" · ")
}

const paletteSemanticPreview = (item) => {
        const hit = item.semanticHit || item
        const bits = [
                `<div class="afield-palette-doc-title">${paletteEscapeHtml(paletteSemanticTitle(hit))}</div>`,
                `<div class="afield-palette-doc-meta">${paletteEscapeHtml(paletteSemanticDescription(hit))}</div>`,
        ]
        if (hit.path) {
                // Codebase hits (project src/ or -sources.jar) can open their real source
                // region via /api/source; workspace paths stay plain text (no dead link).
                const line = Math.max(0, Number(hit.line) || 0)
                const viewable = /^(\.\/)?src\//.test(hit.path) || hit.path.startsWith("jar:")
                const label = `${paletteEscapeHtml(hit.path)}${line > 0 ? `:${line}` : ""}`
                const inner = viewable
                        ? `<a class="afield-palette-source-link" href="#" data-source-view data-path="${paletteEscapeHtml(hit.path)}" data-line="${line}" title="View source"><code>${label}</code></a>`
                        : `<code>${label}</code>`
                bits.push(`<div class="afield-palette-doc-source"><span>path</span>${inner}</div>`)
        }
        if (hit.boxId) {
                bits.push(`<div class="afield-palette-doc-source"><span>box uid</span><code>${paletteEscapeHtml(hit.boxId)}</code></div>`)
        }
        if (String(hit.corpus || "").toLowerCase() === "documentation" || String(hit.kind || "") === "docs-section") {
                const docUrl = docsUrlForHit(hit)
                if (docUrl) {
                        bits.push(`<div class="afield-palette-doc-source"><span>docs</span><a class="afield-palette-source-link" href="#" data-doc-open data-url="${paletteEscapeHtml(docUrl)}" title="Open documentation"><code>${paletteEscapeHtml(docUrl)}</code></a></div>`)
                }
                bits.push(`<p class="afield-palette-doc-muted">Press Enter to open this documentation page.</p>`)
        }
        bits.push(paletteTextPreview(hit.sourcePreview || hit.capsule || hit.signature || "", "No indexed source preview", hit.language || ""))
        return bits.join("")
}

// Zensical (use_directory_urls: true) slugifies a heading into a URL anchor:
// lowercase, drop punctuation, collapse whitespace/hyphens into single hyphens.
const docsAnchorForTitle = (title) => {
        const t = String(title || "").trim().toLowerCase()
        if (!t) return ""
        return t.replace(/[^\w\s-]/g, "").trim().replace(/[\s-]+/g, "-")
}

// Convert an indexed documentation path (e.g. "public/docs/colors_examples.md")
// into the rendered docs-site URL. Zensical builds with use_directory_urls, so
// "foo.md" -> "foo/" and "index.md" -> the directory root.
const docsUrlForHit = (hit) => {
        let rel = String(hit && hit.path || "").trim()
        if (!rel) return null
        rel = rel.replace(/^(\.\/)?public\/docs\//i, "").replace(/\.md$/i, "")
        rel = rel.replace(/(^|\/)index$/i, "$1")
        const base = window.defaultDocsIframeUrl || "https://openendedgroup.com/field4/"
        let url = base.endsWith("/") ? base : base + "/"
        if (rel) url += rel.replace(/^\/+/, "").replace(/\/?$/, "/")
        const anchor = docsAnchorForTitle(hit && (hit.symbol || hit.title))
        if (anchor) url += "#" + anchor
        return url
}

const openDocumentationHit = (hit) => {
        const url = docsUrlForHit(hit)
        if (!url) return
        if (typeof window.switchToDocsIframe === "function") window.switchToDocsIframe(url)
        else window.open(url, "_blank")
}

const runSemanticHit = (hit) => {
        if (!hit) return
        // Documentation hits (AI4 "documentation" corpus) open the rendered doc
        // page in the docs iframe rather than navigating to a box property.
        if (String(hit.corpus || "").toLowerCase() === "documentation" || String(hit.kind || "") === "docs-section") {
                openDocumentationHit(hit)
                return
        }
        const uid = String(hit.boxId || "").trim()
        const property = String(hit.property || "code").trim() || "code"
        const line = Math.max(1, Number(hit.line) || 1)
        if (uid && typeof window.navigateToBoxProperty === "function") {
                window.navigateToBoxProperty(uid, property, line, line)
                return
        }
        if (uid) {
                const el = selectBoxByUid(uid)
                if (el) applySelection(el, property)
        }
}

const paletteItemForSemanticHit = (hit, options = {}) => {
        const line = Math.max(0, Number(hit.line) || 0)
        const idParts = [
                options.prefix || "semantic",
                hit.id || "",
                hit.documentName || "",
                hit.boxId || "",
                hit.property || "",
                line || "",
        ].join(":")
        return {
                id: idParts,
                label: paletteSemanticTitle(hit),
                description: paletteSemanticDescription(hit),
                detail: hit.path || hit.symbol || "",
                icon: "se",
                category: options.category || "Semantic",
                boxId: hit.boxId || "",
                property: hit.property || "",
                line,
                language: hit.language || "",
                path: hit.path || "",
                semanticHit: hit,
                score: Number(options.score) || Number(hit.score) || 0,
                previewHtml: () => paletteSemanticPreview({ semanticHit: hit }),
                run: () => runSemanticHit(hit),
        }
}

const palettePlatformIsMac = () => !!(navigator.platform && /Mac/i.test(navigator.platform))

const paletteMonacoKeyCode = (...names) => {
        if (!window.monaco || !monaco.KeyCode) return undefined
        for (const name of names) {
                const value = monaco.KeyCode[name]
                if (Number.isFinite(Number(value))) return Number(value)
        }
        return undefined
}

const paletteKeyLabelForCode = (code) => {
        if (!Number.isFinite(Number(code))) return ""
        const keyCode = Number(code)
        for (let i = 0; i <= 9; i++) {
                if (keyCode === paletteMonacoKeyCode(`Digit${i}`, `KEY_${i}`)) return String(i)
        }
        for (let i = 0; i < 26; i++) {
                const letter = String.fromCharCode(65 + i)
                if (keyCode === paletteMonacoKeyCode(`Key${letter}`, `KEY_${letter}`)) return letter
        }
        const fixed = [
                [["Backspace"], "Backspace"],
                [["Tab"], "Tab"],
                [["Enter"], "Enter"],
                [["Escape"], "Esc"],
                [["Space"], "Space"],
                [["PageUp"], "PageUp"],
                [["PageDown"], "PageDown"],
                [["End"], "End"],
                [["Home"], "Home"],
                [["LeftArrow"], "Left"],
                [["UpArrow"], "Up"],
                [["RightArrow"], "Right"],
                [["DownArrow"], "Down"],
                [["Insert"], "Insert"],
                [["Delete"], "Delete"],
                [["Quote", "US_QUOTE"], "'"],
                [["Semicolon", "US_SEMICOLON"], ";"],
                [["Comma", "US_COMMA"], ","],
                [["Period", "US_DOT"], "."],
                [["Slash", "US_SLASH"], "/"],
                [["Backslash", "US_BACKSLASH"], "\\"],
                [["BracketLeft", "US_OPEN_SQUARE_BRACKET"], "["],
                [["BracketRight", "US_CLOSE_SQUARE_BRACKET"], "]"],
                [["Minus", "US_MINUS"], "-"],
                [["Equal", "US_EQUAL"], "="],
                [["Backquote", "US_BACKTICK"], "`"],
        ]
        for (const [names, label] of fixed) {
                if (keyCode === paletteMonacoKeyCode(...names)) return label
        }
        for (let i = 1; i <= 24; i++) {
                if (keyCode === paletteMonacoKeyCode(`F${i}`)) return `F${i}`
        }
        return ""
}

const paletteShortcutForKeybinding = (binding) => {
        const raw = Number(binding)
        if (!Number.isFinite(raw) || !window.monaco || !monaco.KeyMod) return ""
        const mac = palettePlatformIsMac()
        const parts = []
        if (raw & monaco.KeyMod.CtrlCmd) parts.push(mac ? "Cmd" : "Ctrl")
        if (raw & monaco.KeyMod.Shift) parts.push("Shift")
        if (raw & monaco.KeyMod.Alt) parts.push(mac ? "Opt" : "Alt")
        if (monaco.KeyMod.WinCtrl && (raw & monaco.KeyMod.WinCtrl)) parts.push(mac ? "Ctrl" : "Win")
        const key = paletteKeyLabelForCode(raw & 0xff)
        if (key) parts.push(key)
        return parts.join("+")
}

const paletteActionKeybindings = (action) => {
        if (!action) return []
        const direct = action.keybindings || action._keybindings
        if (direct && typeof direct[Symbol.iterator] === "function") return Array.from(direct)
        if (Number.isFinite(Number(action.keybinding))) return [Number(action.keybinding)]
        if (action._kbOpts && Number.isFinite(Number(action._kbOpts.primary))) return [Number(action._kbOpts.primary)]
        if (action._kbOpts && action._kbOpts.kbExpr && Number.isFinite(Number(action._kbOpts.kbExpr.primary))) {
                return [Number(action._kbOpts.kbExpr.primary)]
        }
        return []
}

const paletteShortcutForAction = (action) =>
        paletteActionKeybindings(action)
                .map(paletteShortcutForKeybinding)
                .filter(Boolean)
                .join("  ")

const PALETTE_PROPERTY_INFO = {
        code: ["Kotlin (main)", "Main live Kotlin code for the selected box. Run it to produce outputs, mutate properties, or drive graphics state."],
        vertex: ["Vertex Shader (GLSL)", "GLSL vertex stage inherited by graphics modules that use this box."],
        fragment: ["Fragment Shader (GLSL)", "GLSL fragment stage, often the quickest place to sketch material and image behavior."],
        stackSL: ["StackSL Shader Function", "StackSL shader function source for Field's stack-oriented shader workflow."],
        rectSL: ["RectSL Scene", "RectSL source: an animated scene of rectangles, drawn in the window above the box when its parent is a RectSL root."],
        vertex_fragment: ["Shared Vertex+Fragment Shader (Slang)", "Slang source shared by vertex and fragment shader stages."],
        compute: ["Compute Shader (GLSL)", "GLSL compute shader source for GPU data generation or transformation."],
        task: ["Task Shader (GLSL)", "GLSL task shader stage used with mesh shader pipelines."],
        mesh: ["Mesh Shader (GLSL)", "GLSL mesh shader stage used to generate geometry on the GPU."],
        raygen: ["Ray Generation Shader (GLSL)", "Ray tracing ray-generation stage."],
        miss: ["Miss Shader (GLSL)", "Ray tracing miss stage."],
        closesthit: ["Closest Hit Shader (GLSL)", "Ray tracing closest-hit stage."],
        anyhit: ["Any Hit Shader (GLSL)", "Ray tracing any-hit stage."],
        intersection: ["Intersection Shader (GLSL)", "Ray tracing custom intersection stage."],
        callable: ["Callable Shader (GLSL)", "Ray tracing callable shader stage."],
        vertex_s: ["Vertex Shader (Slang)", "Slang vertex shader stage."],
        fragment_s: ["Fragment Shader (Slang)", "Slang fragment shader stage."],
        compute_s: ["Compute Shader (Slang)", "Slang compute shader stage."],
        task_s: ["Task Shader (Slang)", "Slang task shader stage."],
        mesh_s: ["Mesh Shader (Slang)", "Slang mesh shader stage."],
        raygen_s: ["Ray Generation Shader (Slang)", "Slang ray-generation stage."],
        miss_s: ["Miss Shader (Slang)", "Slang miss stage."],
        closesthit_s: ["Closest Hit Shader (Slang)", "Slang closest-hit stage."],
        anyhit_s: ["Any Hit Shader (Slang)", "Slang any-hit stage."],
        intersection_s: ["Intersection Shader (Slang)", "Slang custom intersection stage."],
        callable_s: ["Callable Shader (Slang)", "Slang callable shader stage."],
        preamble: ["Kotlin (preamble)", "Kotlin definitions that support the main code property."],
        introduction: ["Kotlin (introduction)", "Introductory Kotlin source for examples and guided documents."],
        attic: ["Kotlin (attic)", "A scratch holding area for code you may want later."],
        notes: ["Notes (Markdown)", "Markdown notes for the selected box."],
        metadata: ["Metadata", "YAML metadata about this box."],
        textFrame: ["Text frame settings", "YAML typography and sizing for a text frame."],
        contents: ["File contents", "Plain file-like contents associated with this box."],
}

const PALETTE_PROPERTY_LANGUAGE = {
        code: "kotlin",
        vertex: "glsl",
        fragment: "glsl",
        stackSL: "stacksl",
        rectSL: "rectsl",
        vertex_fragment: "slang",
        compute: "glsl",
        task: "glsl",
        mesh: "glsl",
        raygen: "glsl",
        miss: "glsl",
        closesthit: "glsl",
        anyhit: "glsl",
        intersection: "glsl",
        callable: "glsl",
        vertex_s: "slang",
        fragment_s: "slang",
        compute_s: "slang",
        task_s: "slang",
        mesh_s: "slang",
        raygen_s: "slang",
        miss_s: "slang",
        closesthit_s: "slang",
        anyhit_s: "slang",
        intersection_s: "slang",
        callable_s: "slang",
        preamble: "kotlin",
        introduction: "kotlin",
        attic: "kotlin",
        notes: "markdown",
        metadata: "yaml",
        textFrame: "yaml",
        contents: "plaintext",
}

const palettePropertyInfo = (property) =>
        PALETTE_PROPERTY_INFO[property] || [property || "Property", "A named property on the selected box."]

const palettePropertyLanguage = (property, box) => {
        if (property === "code" && box && typeof box.code_language === "string" && box.code_language.trim()) {
                return box.code_language.trim()
        }
        if (property === "contents" && box && typeof box.contents_language === "string" && box.contents_language.trim()) {
                return box.contents_language.trim()
        }
        return PALETTE_PROPERTY_LANGUAGE[property] || "plaintext"
}

const palettePropertyCursorPosition = (box, property) => {
        const fallback = { lineNumber: 1, column: 1 }
        if (!box || !property) return fallback
        try {
                const selected = window.currentSelectedCode || []
                const currentProperty = window.currentSelectedProperty || window.selectedProperty || "code"
                if (selected.length === 1 && selected[0] === box && currentProperty === property && window.globalEditor) {
                        const position = window.globalEditor.getPosition && window.globalEditor.getPosition()
                        const lineNumber = Number(position && position.lineNumber)
                        const column = Number(position && position.column)
                        if (lineNumber > 0) return { lineNumber, column: column > 0 ? column : 1 }
                }
        } catch (_) {}
        const raw = box[`${property}_editorState`]
        if (typeof raw !== "string" || !raw.trim()) return fallback
        try {
                const state = JSON.parse(raw)
                const cursor = Array.isArray(state.cursorState) ? state.cursorState[0] : null
                const selection = cursor && cursor.selection
                const position = cursor && cursor.position
                const lineNumber = Math.max(1, Number(
                        selection?.positionLineNumber ||
                        selection?.selectionStartLineNumber ||
                        position?.lineNumber ||
                        1
                ) || 1)
                const column = Math.max(1, Number(
                        selection?.positionColumn ||
                        selection?.selectionStartColumn ||
                        position?.column ||
                        1
                ) || 1)
                return { lineNumber, column }
        } catch (_) {
                return fallback
        }
}

const paletteExcerptForProperty = (text, cursor, radius = 5) => {
        const lines = String(text || "").replace(/\r\n/g, "\n").split("\n")
        if (!lines.length) return { text: "", start: 1, end: 1, centerLine: 1 }
        const target = Math.max(1, Math.min(lines.length, Number(cursor && cursor.lineNumber) || 1))
        const column = Math.max(1, Number(cursor && cursor.column) || 1)
        const start = Math.max(1, target - radius)
        const end = Math.min(lines.length, start + radius * 2)
        const excerptLines = lines.slice(start - 1, end)
        const cursorIndex = target - start
        if (cursorIndex >= 0 && cursorIndex < excerptLines.length) {
                const line = excerptLines[cursorIndex] || ""
                const visualColumn = Math.max(1, Math.min(column, line.length + 1))
                excerptLines.splice(cursorIndex + 1, 0, `${" ".repeat(visualColumn - 1)}^`)
        }
        if (start > 1) excerptLines.unshift("...")
        if (end < lines.length) excerptLines.push("...")
        return {
                text: excerptLines.join("\n"),
                start,
                end,
                centerLine: target,
        }
}

const paletteSelectedBoxes = () => {
        const sources = [window.selectedList, window.currentSelectedCode, window.selected]
        for (const source of sources) {
                const boxes = Array.from(source || [])
                if (boxes.length) return boxes
        }
        return []
}

const paletteBoxUid = (box) => box && (box.uid || box.getAttribute?.("uid") || "")

const paletteBoxName = (box) => {
        const uid = paletteBoxUid(box)
        return boxTitle(box) || uid || "(unnamed)"
}

const paletteBoxListHtml = (boxes, empty = "No boxes selected") => {
        if (!boxes || !boxes.length) return `<div class="afield-palette-doc-empty">${paletteEscapeHtml(empty)}</div>`
        return `<div class="afield-palette-box-list">` + boxes.map((box, index) => {
                const uid = paletteBoxUid(box)
                return `<div class="afield-palette-box-line"><span>${index + 1}</span><strong>${paletteEscapeHtml(paletteBoxName(box))}</strong><code>${paletteEscapeHtml(uid)}</code></div>`
        }).join("") + `</div>`
}

const paletteBoxLabel = (uid) => {
        const box = selectBoxByUid(uid)
        return boxTitle(box) || uid || ""
}

const palettePreviewForAnywhere = (item) => {
        if (!item) return ""
        if (item.controlTarget) return [
                `<div class="afield-palette-doc-title">${paletteEscapeHtml(item.label)}</div>`,
                `<div class="afield-palette-doc-meta">${paletteEscapeHtml(item.description)}</div>`,
                `<p class="afield-palette-control-value"></p>`,
                `<div class="afield-palette-control-preview"></div>`,
                `<p class="afield-palette-doc-muted">Press Enter to select the box and centre this control beside the editor.</p>`,
        ].join("")
        if (item.commandItem) return palettePreviewForAction(item.commandItem)
        if (item.provider === "guide") return [
                `<div class="afield-palette-doc-title">${paletteEscapeHtml(item.label)}</div>`,
                `<div class="afield-palette-doc-meta">${paletteEscapeHtml(item.path || "Current document")}</div>`,
                `<p>${paletteEscapeHtml(item.detail)}</p>`,
                `<p class="afield-palette-doc-muted">Press Enter to open the document viewer.</p>`,
        ].join("")
        if (item.provider === "semantic" || item.provider === "semantic-current" || item.semanticHit) {
                return paletteSemanticPreview(item)
        }
        if (item.docsHit) {
                const hit = item.docsHit
                const bits = [
                        `<div class="afield-palette-doc-title">${paletteEscapeHtml(hit.pageTitle)}</div>`,
                        `<div class="afield-palette-doc-meta">${paletteEscapeHtml([hit.heading, `${hit.page}:${hit.line}`].filter(Boolean).join(" · "))}</div>`,
                ]
                bits.push(`<div class="afield-palette-docs-frame-wrap"><iframe class="afield-palette-docs-frame" tabindex="-1" title="${paletteEscapeHtml(hit.pageTitle)}"></iframe></div>`)
                bits.push(`<p class="afield-palette-doc-muted">Press Enter to open this in the documentation panel.</p>`)
                return bits.join("")
        }
        if (item.workspaceDoc) {
                const doc = item.workspaceDoc
                const kind = doc.kind || "document"
                const bundled = kind === "starting-point" || kind === "template"
                const bits = [
                        `<div class="afield-palette-doc-title">${paletteEscapeHtml(doc.filename)}</div>`,
                        `<div class="afield-palette-doc-meta">${paletteEscapeHtml(bundled ? (kind === "template" ? "Template" : "Starting point") : "Workspace document")} · ${paletteEscapeHtml(doc.numBoxes)} boxes</div>`,
                ]
                ;(doc.matches || []).forEach((m) => {
                        bits.push(`<p><b>${paletteEscapeHtml(m.boxName)}</b> / ${paletteEscapeHtml(m.property)}${m.line ? `:${paletteEscapeHtml(m.line)}` : ""}<br><code>${paletteEscapeHtml(m.snippet)}</code></p>`)
                })
                bits.push(`<p class="afield-palette-doc-muted">${bundled
                        ? "Press Enter to open an editable copy in your workspace."
                        : "Press Enter to open this document."}</p>`)
                return bits.join("")
        }
        if (item.provider === "macro") {
                const bits = [
                        `<div class="afield-palette-doc-title">${paletteEscapeHtml(item.macroName || item.label || "")}</div>`,
                        `<div class="afield-palette-doc-meta">${paletteEscapeHtml(item.scope || "document")} macro${item.projectName ? ` · ${paletteEscapeHtml(item.projectName)}` : ""}</div>`,
                ]
                if (item.detail) bits.push(`<p>${paletteEscapeHtml(item.detail)}</p>`)
                bits.push(`<p class="afield-palette-doc-muted">Press Enter to run this macro.</p>`)
                return bits.join("")
        }
        const box = item.boxId ? selectBoxByUid(item.boxId) : null
        const title = item.boxId ? paletteBoxLabel(item.boxId) : item.label
        const bits = [
                `<div class="afield-palette-doc-title">${paletteEscapeHtml(title || item.label || "")}</div>`,
        ]
        if (item.property && box && typeof box[item.property] === "string") {
                bits.push(`<div class="afield-palette-doc-meta">${paletteEscapeHtml(item.property)} on ${paletteEscapeHtml(item.boxId)}</div>`)
                bits.push(paletteTextPreview(box[item.property], "Property is empty", palettePropertyLanguage(item.property, box)))
        } else {
                if (item.boxId) bits.push(`<div class="afield-palette-doc-meta">${paletteEscapeHtml(item.boxId)}</div>`)
                if (item.description) bits.push(`<p>${paletteEscapeHtml(item.description)}</p>`)
                if (item.detail) bits.push(`<p class="afield-palette-doc-muted">${paletteEscapeHtml(item.detail)}</p>`)
        }
        return bits.join("")
}

// The rendered docs page, live in the preview pane. Loading waits for the selection to rest, so
// arrowing through a list of hits does not load every page on the way; the matching block is then
// scrolled to and outlined, since a heading anchor only gets near a code example.
let paletteDocsFrameTimer = null
const paletteMountDocsFrame = (docEl, hit, query) => {
        clearTimeout(paletteDocsFrameTimer)
        const frame = docEl && docEl.querySelector(".afield-palette-docs-frame")
        if (!frame) return
        paletteDocsFrameTimer = setTimeout(() => {
                if (!frame.isConnected) return
                frame.dataset.hitUrl = hit.url
                frame.addEventListener("load", () => paletteMarkDocsHit(frame, hit, query), { once: true })
                frame.src = hit.url
        }, 160)
}

const paletteMarkDocsHit = (frame, hit, query) => {
        let doc
        try { doc = frame.contentDocument } catch (_) { return }
        if (!doc || !doc.body) return
        const style = doc.createElement("style")
        // The embedded page is a reference card: drop the site chrome and keep the article.
        style.textContent = `
                .md-header, .md-tabs, .md-sidebar, .md-footer, .md-top { display: none !important; }
                .md-main__inner { margin-top: 0 !important; }
                .md-content { max-width: none !important; margin: 0 !important; }
                .afield-palette-docs-mark { outline: 2px solid #f55 !important; outline-offset: 3px; border-radius: 3px; }
        `
        doc.head && doc.head.appendChild(style)
        const needles = [hit.snippet, query].map((t) => String(t || "").replace(/…/g, "").trim().toLowerCase()).filter(Boolean)
        const selector = hit.kind === "code" ? "pre"
                : hit.kind === "text" ? "p, li, td, dd, blockquote"
                : "h1, h2, h3, h4, h5, h6"
        const candidates = Array.from(doc.querySelectorAll(selector))
        let target = null
        for (const needle of needles) {
                target = candidates.find((el) => String(el.textContent || "").toLowerCase().includes(needle))
                if (target) break
        }
        if (!target) return
        target.classList.add("afield-palette-docs-mark")
        target.scrollIntoView({ block: "center" })
}

const paletteEvaluateDocJs = (item) => {
        if (!item || !item.docJs) return ""
        const selection = paletteSelectedBoxes()
        try {
                const expression = new Function("action", "selection", "boxes", "escapeHtml", `return (${item.docJs});`)
                return expression(item.action || item, selection, selection, paletteEscapeHtml) || ""
        } catch (expressionError) {
                try {
                        const body = new Function("action", "selection", "boxes", "escapeHtml", item.docJs)
                        return body(item.action || item, selection, selection, paletteEscapeHtml) || ""
                } catch (bodyError) {
                        console.warn("palette docJs failed", expressionError, bodyError)
                        return `<div class="afield-palette-doc-empty">Documentation script failed</div>`
                }
        }
}

const palettePreviewForPropertyAction = (item) => {
        const prop = item.propertyPreview
        if (!prop) return ""
        const property = prop.property
        const box = prop.box
        const value = String(prop.value || "")
        const [title, description] = palettePropertyInfo(property)
        const language = palettePropertyLanguage(property, box)
        const bits = [
                `<div class="afield-palette-doc-title">${paletteEscapeHtml(title)}</div>`,
                `<p>${paletteEscapeHtml(description)}</p>`,
        ]
        if (!value.trim()) {
                bits.push(`<div class="afield-palette-warning">This property is empty. Switching to it is useful when you mean to author new ${paletteEscapeHtml(property)} content.</div>`)
                return bits.join("")
        }
        const cursor = palettePropertyCursorPosition(box, property)
        const excerpt = paletteExcerptForProperty(value, cursor)
        bits.push(paletteTextPreview(excerpt.text, "Property is empty", language))
        return bits.join("")
}

const paletteSelectionPreviewForAction = (item) => {
        const id = String(item && item.id || "")
        const boxes = paletteSelectedBoxes()
        if (id === "delete-box") {
                return `<div class="afield-palette-doc-title">Delete selected boxes</div>` +
                        `<div class="afield-palette-warning">This removes the selected boxes from the document.</div>` +
                        paletteBoxListHtml(boxes, "No boxes selected")
        }
        if (id === "-copy" || id === "copy-selection") {
                return `<div class="afield-palette-doc-title">${paletteEscapeHtml(item.label || "Copy selection")}</div>` +
                        `<p>${paletteEscapeHtml(item.detail || "Copy or duplicate the selected boxes.")}</p>` +
                        paletteBoxListHtml(boxes, "No boxes selected")
        }
        if (id === "export-selection-edn" || id === "save-as-template") {
                return `<div class="afield-palette-doc-title">${paletteEscapeHtml(item.label || "Selection")}</div>` +
                        `<p>${paletteEscapeHtml(item.detail || "Use the current selection.")}</p>` +
                        paletteBoxListHtml(boxes, "No boxes selected")
        }
        if (id === "connect" || id === "disconnect" || id === "nest-into") {
                const source = boxes[0]
                const targets = boxes.slice(1)
                const verb = id === "connect" ? "Connect" : id === "disconnect" ? "Disconnect" : "Nest"
                const relationship = id === "connect"
                        ? "The first selected box becomes the parent/source. The remaining boxes become children/targets."
                        : id === "disconnect"
                                ? "The first selected box is disconnected from the remaining selected boxes."
                                : "The remaining selected boxes move into the first selected box's nest."
                return `<div class="afield-palette-doc-title">${verb} boxes</div>` +
                        `<p>${paletteEscapeHtml(relationship)}</p>` +
                        `<div class="afield-palette-doc-source"><span>source</span><code>${paletteEscapeHtml(source ? paletteBoxName(source) : "none")}</code></div>` +
                        `<div class="afield-palette-doc-source"><span>targets</span><code>${paletteEscapeHtml(targets.length ? targets.map(paletteBoxName).join(", ") : "none")}</code></div>` +
                        paletteBoxListHtml(boxes, "Select at least two boxes")
        }
        if (id === "un-nest" || id === "normalize-nested-pan" || id === "move-to-active-layer") {
                return `<div class="afield-palette-doc-title">${paletteEscapeHtml(item.label || "")}</div>` +
                        `<p>${paletteEscapeHtml(item.detail || "")}</p>` +
                        paletteBoxListHtml(boxes, "No boxes selected")
        }
        return ""
}

const palettePreviewForAction = (item) => {
        if (item && item.docHtml) return item.docHtml
        const evaluated = paletteEvaluateDocJs(item)
        if (evaluated) return String(evaluated)
        if (item && item.propertyPreview) return palettePreviewForPropertyAction(item)
        const selectionPreview = paletteSelectionPreviewForAction(item)
        if (selectionPreview) return selectionPreview
        const bits = [`<div class="afield-palette-doc-title">${paletteEscapeHtml(item.label || "")}</div>`]
        if (item.description) bits.push(`<div class="afield-palette-doc-meta">${paletteEscapeHtml(item.description)}</div>`)
        if (item.detail) bits.push(`<p>${paletteEscapeHtml(item.detail)}</p>`)
        if (item.id) bits.push(`<div class="afield-palette-doc-source"><span>id</span><code>${paletteEscapeHtml(item.id)}</code></div>`)
        const prop = item.propertyPreview
        if (prop) {
                bits.push(`<div class="afield-palette-doc-source"><span>property</span><code>${paletteEscapeHtml(prop.property)}</code></div>`)
                bits.push(paletteTextPreview(prop.value, "Property is empty", palettePropertyLanguage(prop.property, prop.box)))
        }
        return bits.join("")
}

class FieldPaletteController {
        constructor() {
                this.items = []
                this.activeIndex = -1
                this.generation = 0
                this.pendingGeneration = 0
                this.acceptWhenReady = false
                this.options = {}
                this.root = this.createRoot()
        }

        createRoot() {
                const root = document.createElement("div")
                root.className = "afield-palette"
                root.style.display = "none"
                root.innerHTML = `
                        <div class="afield-palette-shell">
                                <div class="afield-palette-header">
                                        <div class="afield-palette-title"></div>
                                        <input class="afield-palette-input" type="text" spellcheck="false" autocomplete="off">
                                </div>
                                <div class="afield-palette-hint"></div>
                                <div class="afield-palette-body">
                                        <div class="afield-palette-list" role="listbox"></div>
                                        <div class="afield-palette-doc" role="region" aria-label="Palette preview"></div>
                                </div>
                        </div>
                `
                document.body.appendChild(root)
                root.addEventListener("keydown", (event) => {
                        if (event.key === "Escape") this.closeFromKeyboard(event)
                }, true)
                root.addEventListener("keyup", (event) => {
                        if (event.key === "Escape") {
                                event.preventDefault()
                                event.stopPropagation()
                                if (typeof event.stopImmediatePropagation === "function") event.stopImmediatePropagation()
                        }
                }, true)
                root.addEventListener("mousedown", (event) => {
                        if (event.target === root) this.hide({ restoreFocus: true })
                        else event.preventDefault()
                })
                root.addEventListener("click", (event) => {
                        const srcLink = event.target.closest("[data-source-view]")
                        if (srcLink) {
                                event.preventDefault()
                                this.viewSource(srcLink)
                                return
                        }
                        const docLink = event.target.closest("[data-doc-open]")
                        if (docLink) {
                                event.preventDefault()
                                const url = docLink.getAttribute("data-url")
                                if (url) {
                                        if (typeof window.switchToDocsIframe === "function") window.switchToDocsIframe(url)
                                        else window.open(url, "_blank")
                                        this.hide({ restoreFocus: false })
                                }
                                return
                        }
                        const row = event.target.closest(".afield-palette-row")
                        if (!row) return
                        // A click takes the row it hit, even one still showing from the previous keystroke.
                        this.setActive(Number(row.dataset.index || 0))
                        this.accept({ immediate: true })
                })
                root.querySelector(".afield-palette-input").addEventListener("input", () => this.refresh())
                root.querySelector(".afield-palette-input").addEventListener("keydown", (event) => this.onKeyDown(event))
                return root
        }

        input() { return this.root.querySelector(".afield-palette-input") }
        list() { return this.root.querySelector(".afield-palette-list") }
        doc() { return this.root.querySelector(".afield-palette-doc") }
        searchQuery() { return this.options.searchQuery ? this.options.searchQuery(this.input().value || "") : this.input().value || "" }

        open(options = {}) {
                this.endPrompt()
                this.options = options
                this.generation++
                this.root.querySelector(".afield-palette-title").textContent = options.title || "Palette"
                const hint = this.root.querySelector(".afield-palette-hint")
                hint.textContent = options.hint || ""
                hint.style.display = options.hint ? "block" : "none"
                const input = this.input()
                input.value = options.query || ""
                input.placeholder = options.placeholder || "Type to filter..."
                this.root.style.display = "grid"
                this.items = []
                this.activeIndex = -1
                this.acceptWhenReady = false
                this.renderLoading()
                this.refresh()
                requestAnimationFrame(() => {
                        input.focus()
                        input.select()
                })
        }

        /**
         * Ask for one line of text in the palette's own frame: the title, the input and a hint line
         * that shows `validate`'s message. Resolves with the accepted text, or null on Escape.
         */
        prompt(options = {}) {
                this.hide()
                return new Promise((resolve) => {
                        this.options = {}
                        this.items = []
                        this.activeIndex = -1
                        this.promptState = { options, resolve }
                        this.root.classList.add("is-prompt")
                        this.root.querySelector(".afield-palette-body").style.display = "none"
                        this.root.querySelector(".afield-palette-title").textContent = options.title || "Enter a value"
                        this.setPromptHint(options.hint || "", false)
                        const input = this.input()
                        input.value = options.value || ""
                        input.placeholder = options.placeholder || ""
                        this.root.style.display = "grid"
                        requestAnimationFrame(() => {
                                input.focus()
                                input.select()
                        })
                })
        }

        setPromptHint(text, isError) {
                const hint = this.root.querySelector(".afield-palette-hint")
                hint.textContent = text
                hint.style.display = text ? "block" : "none"
                hint.classList.toggle("is-error", !!isError)
        }

        acceptPrompt() {
                const state = this.promptState
                if (!state) return
                const value = this.input().value
                const problem = typeof state.options.validate === "function" ? state.options.validate(value) : null
                if (problem) {
                        this.setPromptHint(problem, true)
                        return
                }
                state.accepted = true
                this.hide()
                state.resolve(value)
        }

        // Leave prompt mode; an unaccepted prompt resolves null.
        endPrompt() {
                const state = this.promptState
                if (!state) return
                this.promptState = null
                this.root.classList.remove("is-prompt")
                this.root.querySelector(".afield-palette-body").style.display = ""
                this.root.querySelector(".afield-palette-hint").classList.remove("is-error")
                if (!state.accepted) state.resolve(null)
        }

        hide(options = {}) {
                if (this.root.style.display === "none") return
                this.endPrompt()
                this.previewDispose?.()
                this.previewDispose = null
                const input = this.input()
                if (input) {
                        try { input.blur() } catch (_) {}
                }
                this.root.style.display = "none"
                this.items = []
                this.activeIndex = -1
                this.acceptWhenReady = false
                this.pendingGeneration = 0
                clearTimeout(this.staleTimer)
                this.list().classList.remove("is-stale")
                this.generation++
                if (typeof this.options.onHide === "function") this.options.onHide()
                if (options.restoreFocus) {
                        requestAnimationFrame(() => {
                                try { ensureEditor() } catch (_) {}
                        })
                }
        }

        closeFromKeyboard(event) {
                event.preventDefault()
                event.stopPropagation()
                if (typeof event.stopImmediatePropagation === "function") event.stopImmediatePropagation()
                this.hide({ restoreFocus: true })
        }

        renderLoading() {
                this.previewDispose?.()
                this.previewDispose = null
                this.list().innerHTML = `<div class="afield-palette-empty"><span class="afield-suggest-spinner" aria-hidden="true"></span></div>`
                this.doc().innerHTML = `<div class="afield-palette-doc-empty"></div>`
        }

        async refresh() {
                if (this.promptState) {
                        const hint = this.promptState.options.hint || ""
                        this.setPromptHint(hint, false)
                        return
                }
                const generation = ++this.generation
                const value = this.input().value || ""
                const query = this.searchQuery()
                // Providers can be asynchronous. The previous query's list stays on screen until the
                // new one is ready, so typing does not blank and regrow the palette on every key;
                // Enter pressed meanwhile waits for the new list (accept), so it never takes a
                // result from the previous query.
                this.pendingGeneration = generation
                this.acceptWhenReady = false
                // Dim the old rows only if the new ones are slow (a cold semantic search), so
                // ordinary typing shows no change at all until the new list replaces the old.
                clearTimeout(this.staleTimer)
                this.staleTimer = setTimeout(() => {
                        if (this.pendingGeneration === generation) this.list().classList.add("is-stale")
                }, 300)
                let source = []
                try {
                        source = this.options.getItems
                                ? await Promise.resolve(this.options.getItems(value))
                                : (this.options.items || [])
                } catch (error) {
                        console.warn("palette items failed", error)
                }
                if (generation !== this.generation) return
                this.pendingGeneration = 0
                clearTimeout(this.staleTimer)
                this.list().classList.remove("is-stale")
                this.items = this.groupOrderItems(this.rankItems(source || [], query))
                this.activeIndex = this.items.length ? 0 : -1
                this.render(query)
                if (this.acceptWhenReady) {
                        this.acceptWhenReady = false
                        this.accept()
                }
        }

        rankItems(items, query) {
                const q = String(query || "").trim()
                const tokens = q.toLowerCase().split(/\s+/).filter(Boolean)
                const substringMatch = (haystack) => {
                        if (!tokens.length) return 0
                        const lower = String(haystack || "").toLowerCase()
                        if (!tokens.every((token) => lower.includes(token))) return -Infinity
                        return tokens.reduce((score, token) => {
                                const index = lower.indexOf(token)
                                return score + (index === 0 ? 10 : 5) - Math.min(index, 40) * 0.05
                        }, 0)
                }
                const ranked = items
                        .map((item, index) => {
                                const haystack = [item.label, item.description, item.detail, item.id, item.category].filter(Boolean).join(" ")
                                const fields = [[item.label, 1], [[item.description, item.detail].filter(Boolean).join(" "), 0.6], [[item.id, item.category].filter(Boolean).join(" "), 0.4]]
                                // Server-ranked results (docs, workspace search) already matched the query, often
                                // in text the row does not show; keep their order rather than re-score them.
                                const fuzzy = item.serverRanked ? 60
                                        : this.options.matchMode === "substring"
                                        ? substringMatch(haystack)
                                        : paletteFuzzyScore(q, fields)
                                const score = (item.score || 0) + fuzzy - index * 0.001
                                return { item, score, fuzzy, index }
                        })
                        .filter((entry) => !q || Number.isFinite(entry.fuzzy))
                        .sort((a, b) => Number(!!b.item.exactMatch) - Number(!!a.item.exactMatch) || b.score - a.score || a.index - b.index)
                // Things picked recently lead, as their own group, when the palette tracks usage.
                const { recent, rest } = typeof this.options.usage === "function"
                        ? palettePromoteRecent(ranked, { query: q, usage: this.options.usage })
                        : { recent: [], rest: ranked }
                const ordered = [
                        ...recent.map((entry) => ({ ...entry.item, category: "Recent" })),
                        ...rest.map((entry) => entry.item),
                ]
                const limit = Number(this.options.limit) || 0
                return limit > 0 ? ordered.slice(0, limit) : ordered
        }

        groupOrderItems(items) {
                const ordered = []
                this.groupedItemsFor(items).forEach((group) => {
                        group.entries.forEach(({ item }) => ordered.push(item))
                })
                return ordered
        }

        groupedItemsFor(items) {
                const groups = []
                const byTitle = new Map()
                ;(items || []).forEach((item, index) => {
                        const title = item.category || paletteProviderTitle(item.provider)
                        let group = byTitle.get(title)
                        if (!group) {
                                group = { title, entries: [] }
                                byTitle.set(title, group)
                                groups.push(group)
                        }
                        group.entries.push({ item, index })
                })
                return groups
        }

        groupedItems() {
                return this.groupedItemsFor(this.items)
        }

        render(query) {
                if (!this.items.length) {
                        this.list().innerHTML = `<div class="afield-palette-empty">No matches</div>`
                        this.doc().innerHTML = `<div class="afield-palette-doc-empty">No preview available</div>`
                        if (typeof this.options.onActive === "function") this.options.onActive(null)
                        return
                }
                const html = []
                this.groupedItems().forEach((group) => {
                        html.push(`<div class="afield-palette-section">${paletteEscapeHtml(group.title)}</div>`)
                        group.entries.forEach(({ item, index }) => {
                                const active = index === this.activeIndex ? " is-active" : ""
                                const unset = item.propertyPreview && !String(item.propertyPreview.value || "").trim() ? " is-unset-property" : ""
                                const shortcut = item.shortcut || paletteShortcutForAction(item.action || item)
                                html.push(`
                                        <div class="afield-palette-row${active}${unset}" role="option" aria-selected="${index === this.activeIndex}" data-index="${index}">
                                                <div class="afield-palette-icon">${paletteEscapeHtml(String(paletteIconFor(item)).slice(0, 3))}</div>
                                                <div class="afield-palette-main">
                                                        <div class="afield-palette-label">${paletteRenderLabel(item.label, query)}</div>
                                                        <div class="afield-palette-detail">${paletteEscapeHtml(item.description || item.detail || item.id || "")}</div>
                                                </div>
                                                <div class="afield-palette-shortcut">${paletteEscapeHtml(shortcut)}</div>
                                        </div>
                                `)
                        })
                })
                this.list().innerHTML = html.join("")
                this.renderDoc()
                const active = this.list().querySelector(".afield-palette-row.is-active")
                if (active) this.scrollActiveIntoView(active)
        }

        scrollActiveIntoView(active) {
                const list = this.list()
                if (!list || !active) return
                active.scrollIntoView({ block: "nearest" })
                const section = list.querySelector(".afield-palette-section")
                const sectionHeight = section ? section.getBoundingClientRect().height : 0
                const listRect = list.getBoundingClientRect()
                const activeRect = active.getBoundingClientRect()
                const topLimit = listRect.top + sectionHeight
                if (activeRect.top < topLimit) {
                        list.scrollTop -= topLimit - activeRect.top
                } else if (activeRect.bottom > listRect.bottom) {
                        list.scrollTop += activeRect.bottom - listRect.bottom
                }
        }

        renderDoc() {
                const item = this.items[this.activeIndex]
                // A docs page already loaded for this same hit stays put while typing refines the
                // query; reloading its iframe on every key is the preview's own flicker.
                const frame = this.doc().querySelector(".afield-palette-docs-frame")
                if (item && item.docsHit && frame && frame.dataset.hitUrl === item.docsHit.url) {
                        if (typeof this.options.onActive === "function") this.options.onActive(item)
                        return
                }
                this.previewDispose?.()
                this.previewDispose = null
                if (!item) {
                        this.doc().innerHTML = `<div class="afield-palette-doc-empty">No preview available</div>`
                        return
                }
                if (typeof item.previewHtml === "function") this.doc().innerHTML = item.previewHtml(item)
                else if (item.previewHtml) this.doc().innerHTML = item.previewHtml
                else this.doc().innerHTML = palettePreviewForAction(item)
                if (item.docsHit) paletteMountDocsFrame(this.doc(), item.docsHit, this.searchQuery())
                if (item.controlTarget) this.previewDispose = paletteMountControlPreview(this.doc(), item.controlTarget)
                if (typeof this.options.onActive === "function") this.options.onActive(item)
                if (window.hljs && typeof window.hljs.highlightElement === "function") {
                        this.doc().querySelectorAll("pre code").forEach((block) => {
                                if (block.dataset && block.dataset.paletteHighlighted) return
                                try { window.hljs.highlightElement(block) } catch (_) {}
                        })
                }
        }

        // Toggle the real source region (GET /api/source) inline in the preview pane
        // for a codebase hit — fuller than the indexed capsule, syntax-highlighted.
        viewSource(link) {
                const doc = this.doc()
                if (!doc) return
                const existing = doc.querySelector(".afield-palette-source-code")
                if (existing) { existing.remove(); return }
                const params = new URLSearchParams({
                        path: link.getAttribute("data-path") || "",
                        line: link.getAttribute("data-line") || "-1",
                        context: "80",
                })
                fetch(`/api/source?${params.toString()}`)
                        .then((r) => (r.ok ? r.json() : null))
                        .then((res) => {
                                if (!res || !res.found || !res.code) return
                                if (doc.querySelector(".afield-palette-source-code")) return
                                const lang = res.language || "kotlin"
                                const block = document.createElement("div")
                                block.className = "afield-palette-source-code"
                                block.innerHTML =
                                        `<div class="afield-palette-doc-source"><span>source</span><code>${paletteEscapeHtml(res.path)}:${res.startLine}</code></div>` +
                                        `<pre class="afield-palette-code"><code class="language-${paletteEscapeHtml(lang)}">${paletteEscapeHtml(res.code)}</code></pre>`
                                doc.appendChild(block)
                                if (window.hljs && typeof window.hljs.highlightElement === "function") {
                                        block.querySelectorAll("pre code").forEach((b) => { try { window.hljs.highlightElement(b) } catch (_) {} })
                                }
                                block.scrollIntoView({ block: "nearest" })
                        })
                        .catch(() => {})
        }

        setActive(index) {
                if (!this.items.length) return
                this.activeIndex = Math.max(0, Math.min(this.items.length - 1, index))
                this.render(this.searchQuery())
        }

        move(delta) {
                this.setActive(this.activeIndex + delta)
        }

        accept(options = {}) {
                if (this.pendingGeneration && !options.immediate) {
                        this.acceptWhenReady = true
                        return
                }
                const item = this.items[this.activeIndex]
                if (!item) return
                this.hide()
                if (typeof item.run === "function") item.run()
        }

        onKeyDown(event) {
                if (this.promptState) {
                        if (event.key === "Enter") {
                                event.preventDefault()
                                event.stopPropagation()
                                this.acceptPrompt()
                        } else if (event.key === "Escape") {
                                this.closeFromKeyboard(event)
                        }
                        return
                }
                const key = String(event.key || "").toLowerCase()
                const repeatCommandPalette = (event.ctrlKey || event.metaKey) && event.shiftKey && !event.altKey && key === "p"
                if (repeatCommandPalette && this.options.includeEditor && typeof window.openFieldCommandPalette === "function") {
                        event.preventDefault()
                        event.stopPropagation()
                        window.openFieldCommandPalette({ includeEditor: false, editor: window.globalEditor })
                } else if (event.key === "ArrowDown") {
                        event.preventDefault()
                        this.move(1)
                } else if (event.key === "ArrowUp") {
                        event.preventDefault()
                        this.move(-1)
                } else if (event.key === "PageDown") {
                        event.preventDefault()
                        this.move(8)
                } else if (event.key === "PageUp") {
                        event.preventDefault()
                        this.move(-8)
                } else if (event.key === "Enter" || event.key === "Tab") {
                        event.preventDefault()
                        // Accept hides and blurs the palette synchronously. Keep this same key
                        // from then reaching canvas shortcuts with document.body as the focus.
                        event.stopPropagation()
                        this.accept()
                } else if (event.key === "Escape") {
                        this.closeFromKeyboard(event)
                }
        }
}

let fieldPaletteController = null

/** A one-line text prompt in the command palette's style; resolves the text, or null if cancelled. */
window.fieldTextPrompt = (options = {}) => fieldPalette().prompt(options)
function fieldPalette() {
        if (!fieldPaletteController) fieldPaletteController = new FieldPaletteController()
        return fieldPaletteController
}

window.addEventListener("keydown", (event) => {
        if (event.key !== "Escape" && event.key !== "Esc") return
        if (!fieldPaletteController || !fieldPaletteController.root) return
        if (fieldPaletteController.root.style.display === "none") return
        fieldPaletteController.closeFromKeyboard(event)
}, true)

function openAnywherePalette() {
        ensureEditor()
        fieldPalette().open({
                title: "Open Anything",
                placeholder: "Search controls, boxes, commands, docs, links, or text...",
                hint: "> controls · ? docs · ` code · , box names",
                searchQuery: value => paletteAnywhereQuery(value).query,
                getItems: async (value) => {
                        const { query, providers } = paletteAnywhereQuery(value)
                        qpLog("[anywhere] query", query, "providers", anywhereProviders.length)
                        const pending = []
                        anywhereProviders.forEach((p) => {
                                if (providers && !providers.includes(p.id)) return
                                try {
                                        const res = p.fetcher(query)
                                        pending.push(Promise.resolve(res).then((items) => {
                                                qpLog("[anywhere] provider result", p.id, items && items.length)
                                                const scopedItems = providers?.includes("box-prop") && p.id === "semantic"
                                                        ? (items || []).filter(item => String(item.semanticHit?.corpus || "").toLowerCase() !== "documentation") : items || []
                                                return scopedItems.map((it, idx) => ({
                                                        provider: p.id,
                                                        category: it.category || paletteProviderTitle(p.id),
                                                        id: it.id || `${p.id}-${idx}-${it.label}`,
                                                        label: it.label,
                                                        description: it.description || "",
                                                        detail: it.detail || "",
                                                        icon: it.icon || "",
                                                        boxId: it.boxId,
                                                        property: it.property,
                                                        line: it.line,
                                                        language: it.language || "",
                                                        path: it.path || "",
                                                        semanticHit: it.semanticHit || null,
                                                        scope: it.scope || "",
                                                        projectName: it.projectName || "",
                                                        macroName: it.macroName || "",
                                                        operationCount: it.operationCount || 0,
                                                        score: it.score || 0,
                                                        exactMatch: !!it.exactMatch,
                                                        docsHit: it.docsHit || null,
                                                        serverRanked: !!it.serverRanked,
                                                        workspaceDoc: it.workspaceDoc || null,
                                                        controlTarget: it.controlTarget || null,
                                                        commandItem: it.commandItem || null,
                                                        runSource: it.run,
                                                }))
                                        }))
                                } catch (e) {
                                        console.warn("provider threw", p.id, e)
                                }
                        })
                        const results = rerank((await Promise.all(pending)).flat())
                        return results.map((r) => ({
                                ...r,
                                previewHtml: () => palettePreviewForAnywhere(r),
                                run: () => {
                                        bumpUsage(r.usageKey)
                                        if (r.boxId && !r.controlTarget) {
                                                const el = selectBoxByUid(r.boxId)
                                                // Frame once the delayed reselection lands, so a box
                                                // picked from off screen is brought into view, not just selected.
                                                applySelection(el, r.property, () => {
                                                        const selectedNow = window.selectedList || []
                                                        if (selectedNow.length === 1 && selectedNow[0] === el) window.frameSelected?.()
                                                })
                                        }
                                        if (typeof r.runSource === "function") r.runSource()
                                }
                        }))
                },
                onActive: (item) => {
                        if (item && item.boxId) highlightBox(item.boxId); else clearHoverHighlight()
                },
                usage: (item) => item.usageKey && anywhereUsage[item.usageKey],
                limit: ANYWHERE_RESULT_LIMIT,
                onHide: clearHoverHighlight,
        })
}
window.openAnywherePalette = openAnywherePalette

function getQuickInputCommand(ed) {
        if (!ed) return null
        if (quickInputCommand && quickInputCommandEditor === ed) return quickInputCommand
        quickInputCommand = ed.addCommand(0, (accessor, func) => {
                let quickInputService = accessor.get(globalIS)
                func(quickInputService)
        })
        quickInputCommandEditor = ed
        return quickInputCommand
}

const commandSkipIds = new Set([
        "editor.action.quickCommand",
        "embedded-command-palette",
])

const paletteBaseActionId = (id) => {
        const text = String(id || "")
        const index = text.lastIndexOf(":")
        return index >= 0 ? text.substring(index + 1) : text
}

const paletteCommandIdentity = (item) => {
        const id = item && item.id ? paletteBaseActionId(item.id) : ""
        return id || String(item && item.label || "")
}

const paletteActionMetadata = (action, editor) => {
        const metadata = editor && editor.afieldActionMetadata
        if (!metadata || !action) return null
        const id = String(action.id || "")
        return metadata[id] || metadata[paletteBaseActionId(id)] || null
}

const propertyPreviewForAction = (action) => {
        const id = paletteBaseActionId(action && action.id)
        if (!id.startsWith("switch-property-")) return null
        const property = id.substring("switch-property-".length)
        const selected = paletteSelectedBoxes()
        const box = selected[0]
        const value = box && typeof box[property] === "string" ? box[property] : ""
        return { property, value, box }
}

const palettePropertySwitchKeybindings = (property) => {
        if (!window.monaco || !monaco.KeyMod) return []
        const keys = {
                code: "KeyM",
                vertex: "KeyV",
                fragment: "KeyF",
                stackSL: "KeyM",
                rectSL: "KeyM",
                vertex_fragment: "KeyP",
                compute: "KeyD",
        }
        const keyName = keys[property]
        if (!keyName) return []
        const keyCode = paletteMonacoKeyCode(keyName, keyName.replace("Key", "KEY_"))
        return keyCode ? [monaco.KeyMod.Alt | keyCode] : []
}

const normalizeCommandAction = (action, category, editor) => {
        if (!action || !action.id) return null
        const actionId = String(action.id || "")
        const baseId = paletteBaseActionId(actionId)
        if (commandSkipIds.has(actionId) || commandSkipIds.has(baseId)) return null
        const label = action.label || action.alias || action.id
        if (!label || label === "Command Palette") return null
        const metadata = paletteActionMetadata(action, editor)
        const metadataSource = metadata || action
        // Monaco's registered action may omit custom fields from the original descriptor.
        const availabilitySource = typeof metadataSource.isAvailable === "function"
                ? metadataSource
                : (window.lastActions || []).find((registered) => registered.id === action.id)
        if (typeof availabilitySource?.isAvailable === "function" && !availabilitySource.isAvailable()) return null
        const propertyPreview = propertyPreviewForAction(action)
        const itemCategory = propertyPreview ? "Properties" : category
        return {
                id: action.id,
                label,
                description: action.description || action.alias || "",
                detail: action.detail || action.id,
                category: itemCategory,
                propertyPreview,
                keybindings: paletteActionKeybindings(metadataSource),
                shortcut: action.shortcut || metadataSource.shortcut || paletteShortcutForAction(metadataSource),
                docHtml: action.docHtml || metadataSource.docHtml || "",
                docJs: action.docJs || metadataSource.docJs || "",
                action: metadataSource,
                previewHtml: (item) => palettePreviewForAction(item),
                run: () => {
                        const runnerOwner = typeof action.run === "function" || typeof action._run === "function"
                                ? action
                                : metadataSource
                        const runner = runnerOwner.run || runnerOwner._run
                        if (typeof runner === "function") runner.call(runnerOwner, editor || window.globalEditor)
                },
        }
}

const collectDocumentCommandItems = () => {
        if (typeof updateActions === "function") {
                try { updateActions() } catch (e) { console.warn("updateActions failed", e) }
        }
        return paletteDedupeCommandItems([
                similarCodeCommandItem(),
                ...collectPropertyCommandItems(),
                ...(window.lastActions || [])
                .map((action) => normalizeCommandAction(action, "Document", window.globalEditor))
                .filter(Boolean),
        ].filter(Boolean))
}

const paletteMergeCommandItem = (target, source) => {
        if (!target || !source) return target
        const sourceKeybindings = source.keybindings || paletteActionKeybindings(source.action || source)
        if ((!target.keybindings || !target.keybindings.length) && sourceKeybindings && sourceKeybindings.length) {
                target.keybindings = sourceKeybindings
        }
        const sourceShortcut = source.shortcut || paletteShortcutForAction(source.action || source)
        if (!target.shortcut && sourceShortcut) target.shortcut = sourceShortcut
        if (!target.docHtml && source.docHtml) target.docHtml = source.docHtml
        if (!target.docJs && source.docJs) target.docJs = source.docJs
        return target
}

const paletteDedupeCommandItems = (items) => {
        const result = []
        const byKey = new Map()
        ;(items || []).forEach((item) => {
                const key = paletteCommandIdentity(item)
                const existing = byKey.get(key)
                if (existing) {
                        paletteMergeCommandItem(existing, item)
                } else {
                        byKey.set(key, item)
                        result.push(item)
                }
        })
        return result
}

const currentCodeContextForSemanticSearch = () => {
        const selected = paletteSelectedBoxes()
        const box = selected.length === 1 ? selected[0] : (window.currentSelectedCode && window.currentSelectedCode[0]) || null
        const property = String(window.currentSelectedProperty || window.selectedProperty || "code")
        const value = box && typeof box[property] === "string" ? box[property] : ""
        if (!box || !value.trim()) return null

        let queryText = ""
        let line = 1
        let column = 1
        const editor = window.globalEditor
        try {
                const currentSelected = window.currentSelectedCode || []
                const selectedProperty = window.currentSelectedProperty || window.selectedProperty || "code"
                if (editor && currentSelected.length === 1 && currentSelected[0] === box && selectedProperty === property) {
                        const selection = editor.getSelection && editor.getSelection()
                        const model = editor.getModel && editor.getModel()
                        const position = editor.getPosition && editor.getPosition()
                        line = Number(position && position.lineNumber) || line
                        column = Number(position && position.column) || column
                        if (selection && model && typeof selection.isEmpty === "function" && !selection.isEmpty()) {
                                queryText = model.getValueInRange(selection)
                        }
                }
        } catch (_) {}

        if (!queryText.trim()) {
                const cursor = palettePropertyCursorPosition(box, property)
                line = Number(cursor.lineNumber) || line
                column = Number(cursor.column) || column
                queryText = paletteExcerptForProperty(value, cursor, 10).text
        }
        queryText = String(queryText || "").replace(/^\s*\.\.\.\s*$/gm, "").trim()
        if (!queryText) return null
        if (queryText.length > 5000) queryText = queryText.slice(0, 5000)
        return {
                queryText,
                box,
                boxId: paletteBoxUid(box),
                boxName: paletteBoxName(box),
                property,
                line,
                column,
                language: palettePropertyLanguage(property, box),
                documentName: currentDocumentNameForSemantic(),
        }
}

const similarCodeCommandItem = () => ({
        id: "find-similar-code",
        label: "Find similar code",
        description: "Semantic search from the current cursor context",
        detail: "Searches current document, workspace, Field internals, and indexed documentation.",
        category: "Search",
        icon: "se",
        score: 30,
        previewHtml: () => {
                const context = currentCodeContextForSemanticSearch()
                if (!context) {
                        return `<div class="afield-palette-doc-title">Find similar code</div>` +
                                `<div class="afield-palette-warning">Select a box with code or place the editor cursor in a non-empty property.</div>`
                }
                return [
                        `<div class="afield-palette-doc-title">Find similar code</div>`,
                        `<div class="afield-palette-doc-meta">${paletteEscapeHtml(context.documentName || "current document")} · ${paletteEscapeHtml(context.boxName || context.boxId)} · ${paletteEscapeHtml(context.property)}:${paletteEscapeHtml(context.line)}</div>`,
                        paletteTextPreview(context.queryText, "No cursor context", context.language),
                ].join("")
        },
        run: () => openSimilarCodePalette(),
})

async function openSimilarCodePalette() {
        const context = currentCodeContextForSemanticSearch()
        if (!context) {
                const message = "Select a box with code or place the editor cursor in a non-empty property."
                if (typeof window.notify === "function") window.notify(message, "warning")
                else console.warn(message)
                return
        }
        const title = "Find Similar Code"
        let cachedItems = null
        fieldPalette().open({
                title,
                placeholder: "Filter similar code results...",
                hint: `${context.boxName || context.boxId} · ${context.property}:${context.line}`,
                matchMode: "substring",
                getItems: async () => {
                        if (cachedItems) return cachedItems
                        let hits = []
                        try {
                                hits = await paletteSemanticSearch(context.queryText, {
                                        limit: 32,
                                        includeSource: true,
                                        includeCapsule: true,
                                })
                        } catch (error) {
                                console.warn("Find similar code failed", error)
                                cachedItems = [{
                                        id: "find-similar-code-error",
                                        label: "Semantic search unavailable",
                                        description: error && error.message ? error.message : "Could not query the semantic index.",
                                        detail: "Try rebuilding the semantic index from /welcome.",
                                        category: "Search",
                                        icon: "!",
                                        score: 0,
                                        previewHtml: () => `<div class="afield-palette-doc-title">Semantic search unavailable</div>` +
                                                `<div class="afield-palette-warning">${paletteEscapeHtml(error && error.message ? error.message : "Could not query the semantic index.")}</div>`,
                                }]
                                return cachedItems
                        }
                        cachedItems = hits
                                .filter((hit) => !(hit.boxId === context.boxId && hit.property === context.property && Math.abs((Number(hit.line) || 1) - context.line) <= 2))
                                .map((hit, index) => paletteItemForSemanticHit(hit, {
                                        prefix: "similar-code",
                                        category: hit.corpus === "workspace"
                                                ? (hit.documentName === context.documentName ? "Similar in Current Document" : "Similar in Workspace")
                                                : (hit.corpus === "documentation" ? "Similar Documentation" : "Similar Field Internals"),
                                        score: 50 - index * 0.01,
                                }))
                        return cachedItems
                },
        })
}
window.openSimilarCodePalette = openSimilarCodePalette

const collectPropertyCommandItems = () => {
        const selected = paletteSelectedBoxes()
        const box = selected.length === 1 ? selected[0] : null
        if (!box) return []
        const uid = paletteBoxUid(box)
        const priority = [
                "code", "fragment", "vertex", "stackSL", "rectSL", "vertex_fragment",
                "compute", "task", "mesh", "preamble", "notes", "metadata",
                "contents", "attic", "introduction",
        ]
        const names = [
                ...priority,
                ...Object.keys(PALETTE_PROPERTY_INFO).filter((name) => !priority.includes(name)),
        ]
        return names.map((property, index) => {
                const [title, description] = palettePropertyInfo(property)
                const value = typeof box[property] === "string" ? box[property] : ""
                const keybindings = palettePropertySwitchKeybindings(property)
                const action = {
                        id: `switch-property-${property}`,
                        label: `Switch to ${property}`,
                        description: title,
                        detail: description,
                        run: () => {
                                if (uid && typeof window.switchToProperty === "function") {
                                        window.switchToProperty(uid, property)
                                } else {
                                        window.currentSelectedProperty = property
                                        window.selectedProperty = property
                                }
                        },
                }
                return {
                        id: action.id,
                        label: action.label,
                        description: title,
                        detail: description,
                        category: "Properties",
                        score: 24 - index * 0.01,
                        propertyPreview: { property, value, box },
                        keybindings,
                        shortcut: keybindings.map(paletteShortcutForKeybinding).filter(Boolean).join("  "),
                        action,
                        previewHtml: (item) => palettePreviewForAction(item),
                        run: action.run,
                }
        })
}

const collectEditorCommandItems = (editor) => {
        const ed = editor || window.globalEditor
        if (!ed) return []
        const actions = []
        try {
                if (typeof ed.getSupportedActions === "function") actions.push(...ed.getSupportedActions())
        } catch (_) {}
        try {
                const raw = ed._actions
                if (raw && typeof raw.values === "function") actions.push(...raw.values())
                else if (raw) Object.keys(raw).forEach((key) => actions.push(raw[key]))
        } catch (_) {}
        const seen = new Set()
        return actions
                .map((action) => normalizeCommandAction(action, "Editor", ed))
                .filter(Boolean)
                .filter((item) => {
                        const key = item.id || item.label
                        if (seen.has(key)) return false
                        seen.add(key)
                        return true
                })
}

// Editor actions that are about the selected box, so the canvas palette lists them too.
const boxScopedEditorCommandIds = new Set(["ai-chat", "ai-chat-panel"])

const collectBoxScopedEditorCommandItems = () => {
        const shown = window.currentSelectedCode || []
        const selected = paletteSelectedBoxes()
        // Both act on the box in the main editor: offer them only when that is the one selected box.
        if (selected.length !== 1 || shown.length !== 1 || shown[0] !== selected[0]) return []
        return collectEditorCommandItems(window.globalEditor)
                .filter((item) => boxScopedEditorCommandIds.has(paletteBaseActionId(item.id)))
}

function openFieldCommandPalette(options = {}) {
        const includeEditor = !!options.includeEditor
        const editor = options.editor || window.globalEditor
        const shortcut = navigator.platform && /Mac/i.test(navigator.platform)
                ? "Cmd+Shift+P"
                : "Ctrl+Shift+P"
        const documentItems = collectDocumentCommandItems()
        const editorItems = includeEditor ? collectEditorCommandItems(editor) : collectBoxScopedEditorCommandItems()
        const items = paletteDedupeCommandItems([...documentItems, ...editorItems])
        fieldPalette().open({
                includeEditor,
                title: includeEditor ? "Command Palette" : "Document Commands",
                placeholder: includeEditor ? "Run an editor or Field command..." : "Run a document command...",
                hint: includeEditor ? `Press ${shortcut} again for document-level commands.` : "",
                items,
                query: options.query || "",
        })
}
window.openFieldCommandPalette = openFieldCommandPalette

const globalPickMenu_custom = (options) => {
        const items = (options || []).map((opt, index) => ({
                id: opt.id || `option-${index}-${opt.label || ""}`,
                label: opt.label || "",
                description: opt.description || "",
                detail: opt.detail || "",
                keybindings: paletteActionKeybindings(opt),
                shortcut: opt.shortcut || paletteShortcutForAction(opt),
                docHtml: opt.docHtml || "",
                docJs: opt.docJs || "",
                category: "Options",
                previewHtml: (item) => palettePreviewForAction(item),
                run: () => {
                        if (typeof opt.run === "function") {
                                qpLog("selection has happened, ", opt)
                                opt.run()
                        }
                },
        }))
        fieldPalette().open({
                title: "Select",
                placeholder: "Filter options...",
                items,
        })
}
window.globalPickMenu_custom = globalPickMenu_custom

const globalPickMenu = () => {
        openFieldCommandPalette({ includeEditor: false, editor: window.globalEditor })
}
window.globalPickMenu = globalPickMenu
