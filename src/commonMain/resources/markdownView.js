import { highlightCodeBlock } from "./codeHighlight.js";
import { aiChatMarkdownToHtml, textFrameMarkdownToHtml } from "./afield.mjs";
import { typesetAiChatMath } from "./aiChatMath.js";
import { classifyGuideLink, describeMacroYaml, docsPageUrl, guideAssetUrl, headingSlug, macroFenceLanguages } from "./documentGuideModel.js";

export const safeMarkdownUrl = (url, allowImageData = false) => {
        const raw = String(url || "").trim()
        if (!raw) return ""
        try {
                const parsed = new URL(raw, window.location.href)
                const protocol = parsed.protocol.toLowerCase()
                if (protocol === "http:" || protocol === "https:" || protocol === "mailto:" || (!allowImageData && (protocol === "field:" || protocol === "field-docs:"))) {
                        return raw
                }
                if (allowImageData && protocol === "data:" && /^data:image\/(png|jpeg|gif|webp);base64,/i.test(raw)) {
                        return raw
                }
                if (protocol === window.location.protocol && !/^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(raw)) {
                        return raw
                }
        } catch (_) {
                if (raw.startsWith("#") || raw.startsWith("/") || raw.startsWith("./") || raw.startsWith("../")) {
                        return raw
                }
        }
        return ""
}

const sanitizeNotesMarkdown = (root, options = {}) => {
        root.querySelectorAll("a[href]").forEach((link) => {
                const safe = safeMarkdownUrl(link.getAttribute("href"))
                if (safe) {
                        link.setAttribute("href", safe)
                        link.setAttribute("rel", "noopener noreferrer")
                } else {
                        link.removeAttribute("href")
                }
        })
        root.querySelectorAll("img[src]").forEach((img) => {
                const safe = safeMarkdownUrl(img.getAttribute("src"), true)
                if (safe) {
                        img.setAttribute("src", safe)
                        img.setAttribute("loading", options.eagerImages ? "eager" : "lazy")
                } else {
                        img.remove()
                }
        })
}

const noteAliases = { metal: "msl", msl: "msl", bend: "bend", "field-macro": "yaml", "field-transcript": "yaml" }

/**
 * A `field-macro` fence is an operation transcript the reader can run. Transcripts run long, so the
 * block is folded to one line: a play button, the YAML's title and its operation count. The fenced
 * block itself moves inside the fold unchanged, keeping its copy button and the `<code>` element
 * an editable reader maps source positions through. `fieldLinks.js` runs it.
 */
const mountMacroBlocks = (root) => {
        root.querySelectorAll(".ai-chat-code-block").forEach((block) => {
                if (!macroFenceLanguages.has(String(block.dataset.lang || "").toLowerCase())) return
                const yaml = block.querySelector("pre code")?.textContent || ""
                const {title, operations} = describeMacroYaml(yaml)
                const label = title || "Macro"
                const details = document.createElement("details")
                details.className = "field-macro-block"
                const summary = document.createElement("summary")
                const play = document.createElement("button")
                play.type = "button"
                play.className = "field-macro-play"
                // A drawn triangle, sized to the circle: the ▶ glyph renders as large as the text around it.
                play.innerHTML = `<svg viewBox="0 0 16 16" aria-hidden="true" focusable="false"><path d="M6.2 4.6v6.8l5.3-3.4z" fill="currentColor"/></svg>`
                play.title = `Run “${label}”`
                play.setAttribute("aria-label", `Run macro “${label}”`)
                const name = document.createElement("span")
                name.className = "field-macro-title"
                name.textContent = label
                const meta = document.createElement("span")
                meta.className = "field-macro-meta"
                meta.textContent = operations === 1 ? "1 operation" : `${operations} operations`
                summary.append(play, name, meta)
                block.replaceWith(details)
                details.append(summary, block)
                play.addEventListener("click", (event) => {
                        // The button sits in the summary; running must not also unfold the block.
                        event.preventDefault()
                        event.stopPropagation()
                        if (typeof window.runInlineFieldMacro === "function") void window.runInlineFieldMacro(yaml, label, play)
                        else window.notify?.("The macro runner is not available here", "markdown")
                })
        })
}

/** The shared reader for box notes, Markdown proxies and the document guide panel. */
export function renderFieldMarkdown(root, markdown, options = {}) {
    root.innerHTML = options.sourcePositions ? textFrameMarkdownToHtml(markdown) : aiChatMarkdownToHtml(markdown);
    sanitizeNotesMarkdown(root, options);
    if (options.resolveImage) root.querySelectorAll('img[src]').forEach(img => {
        const resolved = options.resolveImage(img.getAttribute('src'));
        if (resolved) img.setAttribute('src', resolved);
        else img.remove();
    });
    root.querySelectorAll("pre code").forEach(block => highlightCodeBlock(block, noteAliases));
    mountMacroBlocks(root);
    typesetAiChatMath(root);
    const used = new Map();
    const headings = [...root.querySelectorAll('h1,h2,h3,h4,h5,h6')].map(node => {
        const base = headingSlug(node.textContent), count = used.get(base) || 0;
        used.set(base, count + 1);
        const id = count ? `${base}-${count}` : base;
        // Scoped data anchors avoid duplicate DOM ids when several readers show the same file.
        node.dataset.guideHeading = id;
        return {id, title: node.textContent, level: Number(node.tagName.slice(1)), node};
    });
    root.querySelectorAll('a[href]').forEach(anchor => {
        const link = classifyGuideLink(anchor.getAttribute('href'), options.path);
        if (link.kind === 'external') return;
        if (link.kind === 'invalid') { anchor.removeAttribute('href'); return; }
        anchor.removeAttribute('target');
        // Page-level Field links work in every Markdown surface, including readers without callbacks.
        if (anchor.getAttribute('href').startsWith('field:')) return;
        anchor.addEventListener('click', e => {
            e.preventDefault(); e.stopPropagation();
            if (options.onLink) options.onLink(link);
            else if (link.kind === 'box') options.onBox?.(link);
            else if (link.kind === 'docs') window.switchToDocsIframe?.(docsPageUrl(link.page));
            else if (link.kind === 'guide') {
                if (anchor.getAttribute('href').startsWith('#')) headings.find(h => h.id === link.hash)?.node.scrollIntoView({block: 'start'});
                else options.onGuide?.(link);
            }
        });
    });
    if (options.documentKey && options.path) root.querySelectorAll('img[src]').forEach(img => {
        const src = img.getAttribute('src');
        if (/^(https?:|data:)/i.test(src)) return;
        const link = classifyGuideLink(src, options.path);
        if (link.kind === 'asset') img.src = guideAssetUrl(options.documentKey, link.path);
        else img.remove();
    });
    root.querySelectorAll('.ai-chat-copy').forEach(button => {
        if (options.copyIcon) {
            button.innerHTML = `<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">
                <rect x="9" y="9" width="13" height="13" rx="2"/>
                <path d="M5 15V5a2 2 0 0 1 2-2h10"/>
                <path class="copy-check" d="m5 12 4 4L19 6"/>
            </svg>`;
        }
        let resetCopyLabel;
        const showCopyState = (label, state) => {
            if (options.copyIcon) {
                button.dataset.copyState = state;
                button.title = label;
                button.setAttribute('aria-label', label);
            } else button.textContent = label;
        };
        showCopyState('Copy', 'ready');
        button.addEventListener('click', async e => {
            e.preventDefault(); e.stopPropagation();
            clearTimeout(resetCopyLabel);
            try {
                await navigator.clipboard.writeText(button.closest('.ai-chat-code-block').querySelector('code').textContent);
                showCopyState('Copied', 'copied');
                resetCopyLabel = setTimeout(() => showCopyState('Copy', 'ready'), 1200);
            } catch (_) { showCopyState('Copy unavailable', 'unavailable'); }
        });
    });
    return headings;
}
