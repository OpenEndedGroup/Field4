import { mountConversationGarden } from "./conversationGarden.js";
import { mountStateTreeBrowser } from "./stateTreeBrowser.js";
import { aiChatMarkdownToHtml, aiChatHistoryToHtml, aiChatHistoryToUnits, aiChatLiveView, aiChatLiveUnits, aiChatSetToolFamilies, send, sendWithReply } from "./afield.mjs";
import { renderAiChatFences } from "./aiChatFenceRenderers.js";
import { typesetAiChatMath } from "./aiChatMath.js";
import { installAiChatFenceCatalog } from "./aiChatFenceCatalog.js";
import { mountLocalAiFeedback } from "./localAiFeedback.js";
import { mountChatAutocomplete, setChatAutocomplete, chatAutocompleteState } from "./aiChatAutocomplete.js";

// Rebuild every open chat once, for a catalog that arrived after it first rendered.
function rerenderOpenChats() {
        document.querySelectorAll(".ai-chat-messages").forEach(messages => {
                const markdown = messages.__chatMarkdown;
                if (markdown == null) return;
                messages.__chatMarkdown = null;
                // A catalog changes how unchanged turns render too: rebuild every unit, not just the changed ones.
                messages.__chatUnits = null;
                renderChatMessages(messages, markdown);
        });
}

// This local catalog also supplies AI4's JVM instructions. If it arrives after a chat first
// opens, rebuild that chat once so its existing fenced blocks gain their previews.
installAiChatFenceCatalog().then(rerenderOpenChats)
        .catch(error => console.warn("AI4 fence catalog unavailable:", error));

// The tool families a round's summary line counts ("2 notes · 1 edit"); the chat archive reads the
// same file (afield.ai.conversation.chatlog). Without it a round still shows its calls, time and failures.
fetch(new URL("./ai4-chat-tool-families.json", import.meta.url))
        .then(response => {
                if (!response.ok) throw new Error(`HTTP ${response.status}`);
                return response.text();
        })
        .then(text => { aiChatSetToolFamilies(text); rerenderOpenChats(); })
        .catch(error => console.warn("AI4 chat tool families unavailable:", error));

const DEFAULT_W = 480;
const DEFAULT_H = 150;
const CLOSED_W = 200;
const INLINE_CHANNEL_PREFIX = "*";
const NESTED_MAX_W_PX = 1400;
const NESTED_MAX_H_PX = 900;
const NESTED_MAX_VIEWPORT_W_RATIO = 0.9;
const NESTED_MAX_VIEWPORT_H_RATIO = 0.82;
const NESTED_MIN_W = 220;
const NESTED_MIN_H = 120;
const AI_CHAT_MAX_W_PX = 960;
const AI_CHAT_MAX_H_PX = 560;
const AI_CHAT_MIN_W = 320;
const AI_CHAT_MIN_H = 180;
const AUTO_SIZE_PASSES = [0, 1, 2, 4, 8, 14, 22];
// Content auto-size grows a panel at once but shrinks it only after the content has measured
// smaller for this long, and then to the largest size it needed meanwhile: a panel re-rendered on
// every progress tick holds still instead of following each frame down and back up.
const AUTO_SIZE_SHRINK_SETTLE_MS = 500;
// Whether a panel could be narrower takes a second layout (see `naturalWidthAtBase`), so it is
// asked at most this often while content keeps changing, and always on a sequence's last pass.
const AUTO_SIZE_WIDTH_CHECK_MS = 200;
// Auto-size never makes a panel taller than this share of the window, so its resize corner can
// always be brought on screen. Content past it scrolls inside the panel; a drag can still go taller.
const AUTO_MAX_VIEWPORT_H_RATIO = 0.8;

// --- Disclosure handling (new behavior) ---
function disclosureInterface(container) {
        if (container.__disclosureAPI) return container.__disclosureAPI;

        const PRESERVE_CONTENT = "__AFIELD_PRESERVE_DISCLOSURE_CONTENT__";

        const disclosures = new Map(); // id -> { wrap, hdr, cw, arr }
        const states = new Map(); // id -> { open, width, height, scrollTop, scrollLeft }

        // Only chat presentation is persistent: executable output remains owned by its running box.
        function rememberChatPanel(id, present = true) {
                if (id !== "ai-chat" || container.__restoringAiChatPanel) return;
                const d = disclosures.get(id);
                const chat = d?.cw.__aiChat;
                if (!chat) return;
                const box = findBoxByUid(chat.uid);
                if (!box || box.uid === "root") return;
                const st = ensureState(id);
                const value = JSON.stringify({present, open: !!st.open, property: chat.property || "code",
                        ...(st.userSized ? {width: st.width, height: st.height} : {})});
                if (box.ai4_chat_panel === value) return;
                box.ai4_chat_panel = value;
                send("set-string", {uid: chat.uid, property: "ai4_chat_panel", value});
        }

        function clamp(value, min, max) {
                const lo = Math.min(min, max);
                const hi = Math.max(min, max);
                return Math.max(lo, Math.min(hi, value));
        }

        function parsePixels(value) {
                if (typeof value !== "string") return 0;
                const parsed = parseFloat(value);
                return Number.isFinite(parsed) ? parsed : 0;
        }

        function isElementVisible(element) {
                if (!(element instanceof Element)) return false;
                const style = getComputedStyle(element);
                if (style.display === "none" || style.visibility === "hidden") return false;
                const rect = element.getBoundingClientRect();
                return rect.width > 0 || rect.height > 0;
        }

        // Canvas zoom is a CSS `scale()` on the main canvas, so client rects are screen pixels while
        // a panel's size, padding and scroll extents are layout pixels. Rect-derived measurements are
        // divided by this before they become a size. Grow-only sizing hid the mismatch when zoomed
        // out; a panel that can shrink would have crept smaller on every pass.
        function layoutScale(element) {
                if (!(element instanceof HTMLElement) || !(element.offsetWidth > 0)) return 1;
                const rectWidth = element.getBoundingClientRect().width;
                if (!(rectWidth > 0) || Math.abs(rectWidth - element.offsetWidth) <= 1) return 1;
                return rectWidth / element.offsetWidth;
        }

        function headerWidth(d) {
                if (!d || !d.hdr) return CLOSED_W;
                const rect = d.hdr.getBoundingClientRect();
                return Math.max(Math.ceil(rect.width / layoutScale(d.hdr)), Math.ceil(d.hdr.scrollWidth), CLOSED_W);
        }

        const NO_CLIP = Object.freeze({ right: Number.POSITIVE_INFINITY, bottom: Number.POSITIVE_INFINITY });

        function isPixelLength(value) {
                return /^\d*\.?\d+px$/.test(normalizedCssValue(value));
        }

        // A scroller that sets its own bound shows the reader that bound, and what lies past it is
        // reached by scrolling it rather than by a taller panel. The StudyBuild failure details are a
        // `<pre>` with `max-height:320px; overflow:auto`, but its text still has client rects all the
        // way down, so measuring it unclipped sized the panel for the whole diagnostic. Only a bound
        // the scroller sets itself counts. One that takes its height from the panel (`height:100%`, a
        // `flex:1` transcript like the AI chat's) is left unclipped, since its content is the only
        // evidence of how tall the panel should be.
        function clipsAxis(element, style, axis) {
                const overflow = normalizedCssValue(axis === "width" ? style.overflowX : style.overflowY);
                if (!overflow || overflow === "visible" || normalizedCssValue(style.display) === "contents") return false;
                if (isPixelLength(axis === "width" ? style.maxWidth : style.maxHeight)) return true;
                const inline = axis === "width" ? element.style.width : element.style.height;
                return hasConcreteCssSize(inline) && !inline.includes("%");
        }

        // Returns `clipFor(element)`: the right and bottom edges (client coordinates) that content
        // inside `element` is visible within, from every self-bounded scroller between it and `root`,
        // `element` included.
        function contentClipper(root) {
                const cache = new Map();
                const clipFor = (element) => {
                        if (!(element instanceof Element) || element === root) return NO_CLIP;
                        if (cache.has(element)) return cache.get(element);
                        const outer = clipFor(element.parentElement);
                        let clip = outer;
                        if (element instanceof HTMLElement) {
                                const style = getComputedStyle(element);
                                const clipsX = clipsAxis(element, style, "width");
                                const clipsY = clipsAxis(element, style, "height");
                                if (clipsX || clipsY) {
                                        const rect = element.getBoundingClientRect();
                                        clip = {
                                                right: clipsX ? Math.min(outer.right, rect.right) : outer.right,
                                                bottom: clipsY ? Math.min(outer.bottom, rect.bottom) : outer.bottom
                                        };
                                }
                        }
                        cache.set(element, clip);
                        return clip;
                };
                return clipFor;
        }

        function isTransientContent(node) {
                const element = node instanceof Element ? node : node.parentElement;
                return !!element?.closest(".field-transient");
        }

        function rangeContentSize(root, clipFor = () => NO_CLIP, scale = 1) {
                if (!(root instanceof Element)) return { width: 0, height: 0 };
                const ownerDocument = root.ownerDocument || document;
                const range = ownerDocument.createRange();
                try {
                        const box = root.getBoundingClientRect();
                        let width = 0;
                        let height = 0;
                        const nodeFilter = ownerDocument.defaultView?.NodeFilter || NodeFilter;
                        const walker = ownerDocument.createTreeWalker(
                                root,
                                nodeFilter.SHOW_TEXT,
                                {
                                        acceptNode(node) {
                                                return node.textContent.trim() && !isTransientContent(node)
                                                        ? nodeFilter.FILTER_ACCEPT
                                                        : nodeFilter.FILTER_REJECT;
                                        }
                                }
                        );
                        let textNode = walker.nextNode();
                        while (textNode) {
                                range.selectNodeContents(textNode);
                                const rects = Array.from(range.getClientRects ? range.getClientRects() : []);
                                const clip = clipFor(textNode.parentElement);
                                rects.forEach((rect) => {
                                        width = Math.max(width, Math.ceil((Math.min(rect.right, clip.right) - box.left) / scale));
                                        height = Math.max(height, Math.ceil((Math.min(rect.bottom, clip.bottom) - box.top) / scale));
                                });
                                textNode = walker.nextNode();
                        }
                        return { width, height };
                } catch (_error) {
                        return { width: 0, height: 0 };
                } finally {
                        range.detach?.();
                }
        }

        function normalizedCssValue(value) {
                return typeof value === "string" ? value.trim().toLowerCase() : "";
        }

        function hasConcreteCssSize(value) {
                const normalized = normalizedCssValue(value);
                if (
                        !normalized ||
                        normalized === "auto" ||
                        normalized === "none" ||
                        normalized === "normal" ||
                        normalized === "stretch" ||
                        normalized === "initial" ||
                        normalized === "inherit" ||
                        normalized === "unset" ||
                        normalized === "revert" ||
                        normalized === "revert-layer" ||
                        normalized === "fit-content" ||
                        normalized === "min-content" ||
                        normalized === "max-content" ||
                        normalized === "content" ||
                        normalized === "available"
                ) {
                        return false;
                }
                if (normalized.endsWith("%")) return false;
                const parsed = parseFloat(normalized);
                if (Number.isFinite(parsed) && Math.abs(parsed) <= 0.0001) return false;
                return true;
        }

        function hasExplicitAxisSize(node, axis) {
                if (!(node instanceof Element)) return false;
                const attrName = axis === "width" ? "width" : "height";
                const styleValue = axis === "width" ? node.style.width : node.style.height;
                const minStyleValue = axis === "width" ? node.style.minWidth : node.style.minHeight;
                const maxStyleValue = axis === "width" ? node.style.maxWidth : node.style.maxHeight;
                return hasConcreteCssSize(styleValue) ||
                        hasConcreteCssSize(minStyleValue) ||
                        hasConcreteCssSize(maxStyleValue) ||
                        hasConcreteCssSize(node.getAttribute(attrName) || "");
        }

        // These compare client rects (screen pixels under canvas zoom) with CSS padding (layout
        // pixels), so the padding and the 2px tolerance are scaled by `scale` to match.
        function parentContentExtent(node, axis, scale = 1) {
                const parent = node?.parentElement;
                if (!(parent instanceof Element)) return 0;
                const rect = parent.getBoundingClientRect();
                const style = getComputedStyle(parent);
                if (axis === "width") {
                        return Math.max(
                                0,
                                rect.width - (parsePixels(style.paddingLeft) + parsePixels(style.paddingRight)) * scale
                        );
                }
                return Math.max(
                        0,
                        rect.height - (parsePixels(style.paddingTop) + parsePixels(style.paddingBottom)) * scale
                );
        }

        function fillsParentExtent(node, rect, axis, scale = 1) {
                const parentExtent = parentContentExtent(node, axis, scale);
                if (parentExtent <= 0) return false;
                const size = axis === "width" ? rect.width : rect.height;
                return Math.abs(size - parentExtent) <= 2 * scale;
        }

        function alignsWithParentEdge(node, rect, axis, scale = 1) {
                const parent = node?.parentElement;
                if (!(parent instanceof Element)) return false;
                const parentRect = parent.getBoundingClientRect();
                const style = getComputedStyle(parent);
                if (axis === "width") {
                        const parentRight = parentRect.right - parsePixels(style.paddingRight) * scale;
                        return Math.abs(rect.right - parentRight) <= 2 * scale;
                }
                const parentBottom = parentRect.bottom - parsePixels(style.paddingBottom) * scale;
                return Math.abs(rect.bottom - parentBottom) <= 2 * scale;
        }

        function axisOverflows(node, axis) {
                if (!(node instanceof HTMLElement)) return false;
                if (axis === "width") {
                        return node.scrollWidth > node.clientWidth + 1;
                }
                return node.scrollHeight > node.clientHeight + 1;
        }

        function isStretchDisplay(display) {
                return display === "block" ||
                        display === "grid" ||
                        display === "flex" ||
                        display === "table" ||
                        display === "flow-root" ||
                        display === "list-item";
        }

        function shouldUseRectExtent(node, rect, axis, scale = 1) {
                if (!(node instanceof Element)) return false;

                const size = axis === "width" ? rect.width : rect.height;
                if (size <= 0.5) return false;

                const style = getComputedStyle(node);
                const display = normalizedCssValue(style.display);
                const position = normalizedCssValue(style.position);
                const overflow = axisOverflows(node, axis);
                const explicitSize = hasExplicitAxisSize(node, axis);

                // A responsive child that currently fills the disclosure is not evidence that
                // the disclosure itself should grow. Measuring it and then adding the parent's
                // padding on every pass creates a slow 480 -> 504 -> ... feedback loop. Canvas
                // backing-store dimensions are especially misleading here: they are resolution,
                // not requested CSS layout size.
                if (!overflow && fillsParentExtent(node, rect, axis, scale)) return false;

                if (
                        node instanceof SVGElement ||
                        node instanceof HTMLImageElement ||
                        node instanceof HTMLCanvasElement ||
                        node instanceof HTMLVideoElement ||
                        node instanceof HTMLIFrameElement
                ) {
                        return true;
                }

                if (overflow || explicitSize) return true;
                if (position === "absolute" || position === "fixed" || position === "sticky") return true;
                if (
                        display === "inline" ||
                        display === "inline-block" ||
                        display === "inline-flex" ||
                        display === "inline-grid" ||
                        display === "table-cell" ||
                        display === "table-caption"
                ) {
                        return true;
                }

                if (isStretchDisplay(display) && (fillsParentExtent(node, rect, axis, scale) || alignsWithParentEdge(node, rect, axis, scale))) {
                        return false;
                }

                const parentExtent = parentContentExtent(node, axis, scale);
                if (parentExtent > 0 && size < parentExtent - 2 * scale) {
                        return true;
                }

                return node.children.length === 0;
        }

        function svgIntrinsicSize(svg, scale = 1) {
                if (!(svg instanceof SVGElement)) return { width: 0, height: 0 };

                let width = 0;
                let height = 0;

                const widthAttr = parsePixels(svg.getAttribute("width") || "");
                const heightAttr = parsePixels(svg.getAttribute("height") || "");
                width = Math.max(width, widthAttr);
                height = Math.max(height, heightAttr);

                const viewBox = (svg.getAttribute("viewBox") || "").trim().split(/\s+/);
                if (viewBox.length === 4) {
                        width = Math.max(width, parsePixels(viewBox[2]));
                        height = Math.max(height, parsePixels(viewBox[3]));
                }

                try {
                        if (typeof svg.getBBox === "function") {
                                const box = svg.getBBox();
                                width = Math.max(width, Math.ceil(box.x + box.width));
                                height = Math.max(height, Math.ceil(box.y + box.height));
                        }
                } catch (_error) {
                        // getBBox can fail while SVG content is still settling.
                }

                const rect = svg.getBoundingClientRect();
                width = Math.max(width, Math.ceil(rect.width / scale));
                height = Math.max(height, Math.ceil(rect.height / scale));
                return { width, height };
        }

        // `data-afield-autosize="off"` says two things: do not wait for this frame to report a
        // size, and -- when it also declares no width of its own -- it has none to report.
        // `iframe_autosize.js` returns early for such a frame, so `afieldIntrinsicWidth` never
        // arrives and the width fallback below measures the frame's own box, which for a
        // `width:100%` frame *is* the panel we are trying to size. The measurement can only ever
        // confirm the width the panel already had; a `.h2` value explorer opened at the 200px
        // header width and stayed there forever.
        function isFillWidthIframe(iframe) {
                if (!(iframe instanceof HTMLIFrameElement)) return false;
                if (normalizedCssValue(iframe.getAttribute("data-afield-autosize")) !== "off") return false;
                if (parsePixels(iframe.dataset.afieldIntrinsicWidth || "") > 0) return false;
                return !hasConcreteCssSize(iframe.style.width) &&
                        !hasConcreteCssSize(iframe.getAttribute("width") || "");
        }
        // The one fill-frame test: the screenshot preparation in Main.kt asks this rather than
        // keeping a copy of its own.
        window.fieldIsFillWidthIframe = isFillWidthIframe;

        // The honest natural width for a fill frame is the room the owning box gives the panel:
        // from the panel's own left edge to the box's right edge. Measuring outwards like this is
        // the whole point -- anything inside the panel is downstream of the width we are choosing.
        // It seeds the width and never caps it: a non-nested panel is deliberately left
        // `maxW: POSITIVE_INFINITY` by `boundsForId`, and content with a real intrinsic width still
        // wins the `Math.max` below. With no owning box (a standalone page) it contributes nothing
        // and the old behaviour stands.
        function fillWidthForDisclosure(d) {
                if (!d || d.inline || !d.cw || !d.wrap) return 0;
                if (!Array.from(d.cw.querySelectorAll("iframe")).some(isFillWidthIframe)) return 0;
                const box = typeof d.wrap.closest === "function" ? d.wrap.closest(".box") : null;
                if (!box) return 0;
                return Math.max(0, Math.floor(
                        (box.getBoundingClientRect().right - d.wrap.getBoundingClientRect().left) / layoutScale(d.cw)
                ));
        }

        function iframeIntrinsicSize(iframe, scale = 1) {
                if (!(iframe instanceof HTMLIFrameElement)) return { width: 0, height: 0 };

                let width = Math.max(
                        parsePixels(iframe.getAttribute("width") || ""),
                        parsePixels(iframe.style.width || "")
                );
                let height = Math.max(
                        parsePixels(iframe.getAttribute("height") || ""),
                        parsePixels(iframe.style.height || "")
                );
                width = Math.max(width, parsePixels(iframe.dataset.afieldIntrinsicWidth || ""));
                height = Math.max(height, parsePixels(iframe.dataset.afieldIntrinsicHeight || ""));

                if (width <= 0) {
                        const rect = iframe.getBoundingClientRect();
                        width = Math.ceil(Math.max(iframe.clientWidth || 0, (rect.width || 0) / scale));
                }
                if (height <= 0) {
                        const rect = iframe.getBoundingClientRect();
                        height = Math.ceil(Math.max(iframe.clientHeight || 0, (rect.height || 0) / scale));
                }

                return { width, height };
        }

        function plotlyRootFor(node) {
                if (!(node instanceof Element) || typeof node.closest !== "function") return null;
                return node.closest(".js-plotly-plot, .plotly-graph-div");
        }

        function plotlyIntrinsicSize(root, scale = 1) {
                if (!(root instanceof Element)) return { width: 0, height: 0 };

                const fullLayout = root._fullLayout || {};
                let width = Number(fullLayout.width) || 0;
                let height = Number(fullLayout.height) || 0;

                const mainSvg = root.querySelector("svg.main-svg");
                if (mainSvg instanceof SVGElement) {
                        width = Math.max(width, parsePixels(mainSvg.getAttribute("width") || ""));
                        height = Math.max(height, parsePixels(mainSvg.getAttribute("height") || ""));
                }

                if (width <= 0 || height <= 0) {
                        const rect = root.getBoundingClientRect();
                        width = Math.max(width, Math.ceil((rect.width || 0) / scale));
                        height = Math.max(height, Math.ceil((rect.height || 0) / scale));
                }

                return { width, height };
        }

        function contentSizeForDisclosure(d) {
                if (!d || d.inline) {
                        return { width: 0, height: 0, reachesBottom: false };
                }

                const style = getComputedStyle(d.cw);
                const paddingLeft = parsePixels(style.paddingLeft);
                const paddingRight = parsePixels(style.paddingRight);
                const paddingTop = parsePixels(style.paddingTop);
                const paddingBottom = parsePixels(style.paddingBottom);
                const paddingX = paddingLeft + paddingRight;
                const paddingY = paddingTop + paddingBottom;
                const box = d.cw.getBoundingClientRect();
                const scale = layoutScale(d.cw);
                const clipFor = contentClipper(d.cw);
                const clientWidth = Math.ceil(d.cw.clientWidth || 0);
                const clientHeight = Math.ceil(d.cw.clientHeight || 0);
                const scrollWidth = Math.ceil(d.cw.scrollWidth || 0);
                const scrollHeight = Math.ceil(d.cw.scrollHeight || 0);
                const availableHeight = clientHeight - paddingY;
                const hasIframeContent = !!d.cw.querySelector("iframe");
                let width = 0;
                let height = 0;
                // Whether anything reaches the panel's bottom edge -- a `height:100%` wrapper, a
                // `flex:1` column, every iframe (`.disclosure-content iframe` is `height:100%`).
                // Such content takes the panel's height rather than stating one, and none of it is
                // counted below, so a panel holding it must not shrink to what *was* counted.
                let reachesBottom = false;

                if (scrollWidth > clientWidth + 1) {
                        width = Math.max(width, scrollWidth);
                }
                if (scrollHeight > clientHeight + 1) {
                        // scrollHeight already includes the vertical padding added back below.
                        height = Math.max(height, scrollHeight - paddingY);
                }

                if (!hasIframeContent) {
                        const rangeSize = rangeContentSize(d.cw, clipFor, scale);
                        // rangeContentSize is measured from the disclosure border edge, so it
                        // already includes the leading padding. Remove that here; both sides are
                        // added exactly once below.
                        width = Math.max(width, Math.max(0, rangeSize.width - paddingLeft));
                        height = Math.max(height, Math.max(0, rangeSize.height - paddingTop));
                }

                Array.from(d.cw.querySelectorAll("*")).forEach((node) => {
                        if (isTransientContent(node) || !isElementVisible(node)) return;

                        // Nothing inside a self-bounded scroller can make the panel larger than
                        // the scroller itself (see `clipsAxis`).
                        const clip = clipFor(node.parentElement);
                        const limitWidth = (clip.right - box.left) / scale - paddingLeft;
                        const limitHeight = (clip.bottom - box.top) / scale - paddingTop;
                        const rect = node.getBoundingClientRect();
                        if (rect.height > 0 &&
                                (Math.min(rect.bottom, clip.bottom) - box.top) / scale - paddingTop >= availableHeight - 2) {
                                reachesBottom = true;
                        }

                        // Rich visualizers can state their preferred outer layout size while
                        // remaining responsive with max-width:100%. This lets the disclosure jump
                        // directly to the intended size instead of trying to infer it from a child
                        // that is temporarily constrained to the current disclosure width.
                        const intrinsicWidth = parsePixels(node.dataset?.afieldIntrinsicWidth || "");
                        const intrinsicHeight = parsePixels(node.dataset?.afieldIntrinsicHeight || "");
                        if (intrinsicWidth > 0) width = Math.max(width, Math.min(intrinsicWidth, limitWidth));
                        if (intrinsicHeight > 0) height = Math.max(height, Math.min(intrinsicHeight, limitHeight));

                        const plotlyRoot = plotlyRootFor(node);
                        if (plotlyRoot) {
                                if (plotlyRoot !== node) return;
                                const plotlySize = plotlyIntrinsicSize(plotlyRoot, scale);
                                width = Math.max(width, Math.min(plotlySize.width, limitWidth));
                                height = Math.max(height, Math.min(plotlySize.height, limitHeight));
                                return;
                        }

                        if (node instanceof HTMLIFrameElement) {
                                const iframeSize = iframeIntrinsicSize(node, scale);
                                // An iframe stacked under a sibling -- the `.h2` explorer sits below its
                                // own summary row of `outliner` / `columns` links, in one flex column --
                                // starts partway down the content box, so its own height is not the whole
                                // content height. Every non-iframe node below already measures from the
                                // content edge; the iframe branch skipping that left the panel short by
                                // exactly the height of whatever sat above the frame.
                                const offsetLeft = Math.max(0, (rect.left - box.left) / scale - paddingLeft);
                                const offsetTop = Math.max(0, (rect.top - box.top) / scale - paddingTop);
                                if (iframeSize.width > 0) {
                                        width = Math.max(width, Math.min(Math.ceil(offsetLeft + iframeSize.width), limitWidth));
                                }
                                if (iframeSize.height > 0) {
                                        height = Math.max(height, Math.min(Math.ceil(offsetTop + iframeSize.height), limitHeight));
                                }
                                return;
                        }

                        if (shouldUseRectExtent(node, rect, "width", scale)) {
                                width = Math.max(width, Math.ceil((Math.min(rect.right, clip.right) - box.left) / scale - paddingLeft));
                        }
                        if (shouldUseRectExtent(node, rect, "height", scale)) {
                                height = Math.max(height, Math.ceil((Math.min(rect.bottom, clip.bottom) - box.top) / scale - paddingTop));
                        }

                        if (node instanceof SVGElement) {
                                const svgSize = svgIntrinsicSize(node, scale);
                                width = Math.max(width, Math.min(svgSize.width, limitWidth));
                                height = Math.max(height, Math.min(svgSize.height, limitHeight));
                        }
                });

                width = Math.max(width + paddingX, headerWidth(d), fillWidthForDisclosure(d));
                height = Math.max(height + paddingY, 20);
                return { width, height, reachesBottom };
        }

        function scheduleAutoSize(id, reason = "content") {
                const d = disclosures.get(id);
                if (!usesContentAutoSize(d)) return;

                const st = ensureState(id);
                st.pendingAutoSize = true;
                st.autoSizeReason = reason;
                st.autoSizeToken = (st.autoSizeToken || 0) + 1;
                states.set(id, st);

                if (!st.open) return;

                const token = st.autoSizeToken;
                const lastPass = AUTO_SIZE_PASSES.length - 1;
                const runPass = (index) => {
                        requestAnimationFrame(() => {
                                const current = disclosures.get(id);
                                const state = ensureState(id);
                                if (!current || !usesContentAutoSize(current) || !state.open || state.userSized || state.autoSizeToken !== token) return;
                                // Hidden content measures as nothing; showing it again resizes it, which asks anew.
                                if (!hasLayout(current)) return;

                                const natural = contentSizeForDisclosure(current);
                                const currentWidth = Number(state.width) || DEFAULT_W;
                                const currentHeight = Number(state.height) || DEFAULT_H;
                                const now = Date.now();
                                const grown = clampAutoSizeForId(id, natural.width, Math.max(natural.height, 20));

                                // Width grows at once when content overflows the panel. Otherwise it is
                                // the width a fresh panel would give this content, which takes a
                                // measurement at that panel's width (`naturalWidthAtBase`).
                                let width = currentWidth;
                                if (grown.width > currentWidth) {
                                        width = settleShrink(state, "width", grown.width, currentWidth, false, now);
                                } else if (Math.abs(currentWidth - baseWidthForId(id)) <= 2 && natural.width >= currentWidth - 2) {
                                        // Content reaching the edge of a panel already at a fresh panel's
                                        // width: that measurement is this one.
                                        width = settleShrink(state, "width", currentWidth, currentWidth, false, now);
                                } else if (index === lastPass || now - (state.widthCheckedAt || 0) >= AUTO_SIZE_WIDTH_CHECK_MS) {
                                        state.widthCheckedAt = now;
                                        const target = clampAutoSizeForId(id, naturalWidthAtBase(id, current, natural), 20).width;
                                        width = settleShrink(state, "width", target, currentWidth, false, now);
                                }
                                // The height was measured at the old width, so when the width moves it
                                // holds, and the next pass measures again at the new one.
                                const height = settleShrink(state, "height", grown.height, currentHeight,
                                        width !== currentWidth || (natural.reachesBottom && natural.height < currentHeight - 2), now);

                                state.width = width;
                                state.height = height;
                                state.pendingAutoSize = true;
                                states.set(id, state);
                                applyOpen(id, current);
                                if (width < currentWidth || height < currentHeight) {
                                        verifyShrink(id, current, state, natural, { width: currentWidth, height: currentHeight });
                                }
                                refreshConnectionLayoutForNested(id);

                                if (index >= lastPass) {
                                        const settling = [state.pendingShrink?.width, state.pendingShrink?.height].filter(Boolean);
                                        if (settling.length) {
                                                // A shrink is still settling and no later pass is coming, so
                                                // come back for it once it has settled.
                                                const since = Math.min(...settling.map((shrink) => shrink.since));
                                                const wait = AUTO_SIZE_SHRINK_SETTLE_MS - (Date.now() - since);
                                                window.setTimeout(() => {
                                                        const latest = ensureState(id);
                                                        if (!latest.open || latest.autoSizeToken !== token) return;
                                                        runPass(lastPass);
                                                }, Math.max(16, wait));
                                                return;
                                        }
                                        state.pendingAutoSize = false;
                                        state.lastAutoSizedContentVersion = state.contentVersion || 0;
                                        states.set(id, state);
                                        return;
                                }

                                window.setTimeout(() => {
                                        const latest = ensureState(id);
                                        if (!latest.open || latest.autoSizeToken !== token) return;
                                        runPass(index + 1);
                                }, AUTO_SIZE_PASSES[index + 1] * 16);
                        });
                };

                runPass(0);
        }

        // The size content auto-size gives a panel on one axis this pass. Growth is immediate. A
        // shrink waits until the content has measured smaller for AUTO_SIZE_SHRINK_SETTLE_MS, then
        // goes to the largest size it needed in that time. The pending shrink lives on the panel
        // state, not the pass sequence, so a panel re-rendered faster than the settle time still
        // shrinks once its content stays small. `holds` is content that says nothing about how
        // small the panel could be. Auto-size used to be grow-only, and a panel that once held a
        // long diagnostic stayed that tall, its resize corner thousands of pixels down.
        function settleShrink(state, axis, target, current, holds, now) {
                const pending = state.pendingShrink || (state.pendingShrink = { width: null, height: null });
                if (target >= current - 2 || holds) {
                        pending[axis] = null;
                        return holds ? current : Math.max(target, current);
                }
                const shrink = pending[axis] || (pending[axis] = { since: now, to: target });
                shrink.to = Math.max(shrink.to, target);
                if (now - shrink.since < AUTO_SIZE_SHRINK_SETTLE_MS) return current;
                pending[axis] = null;
                return shrink.to;
        }

        function baseWidthForId(id) {
                return clampSizeForId(id, DEFAULT_W, DEFAULT_H).width;
        }

        // The width this content takes in a panel opened fresh, which `primeAutoSizeForOpen` lays
        // out at DEFAULT_W too. A panel measured at its own width cannot say how wide it should be:
        // text wraps to whatever width it is given, so its lines reach about as far as the panel
        // does. Following them in would creep the panel narrower a word at a time, and a panel that
        // had shrunk to its header for narrow content would squeeze the next paragraph into that
        // column. Measured at one fixed width, the answer does not depend on how wide the panel is
        // now. The panel keeps its height meanwhile, and every scroll position is put back.
        function naturalWidthAtBase(id, d, natural) {
                const base = baseWidthForId(id);
                if (Math.abs((Number(ensureState(id).width) || DEFAULT_W) - base) <= 1) return natural.width;
                const scrolled = [d.cw, ...d.cw.querySelectorAll("*")]
                        .filter((element) => element.scrollTop || element.scrollLeft)
                        .map((element) => [element, element.scrollTop, element.scrollLeft]);
                const previous = { width: d.cw.style.width, wrapWidth: d.wrap.style.width };
                d.selfResizeUntil = Date.now() + 250;
                d.cw.style.width = `${base}px`;
                d.wrap.style.width = `${base}px`;
                const atBase = contentSizeForDisclosure(d);
                d.cw.style.width = previous.width;
                d.wrap.style.width = previous.wrapWidth;
                scrolled.forEach(([element, top, left]) => {
                        element.scrollTop = top;
                        element.scrollLeft = left;
                });
                return atBase.width;
        }

        // Re-measure straight after a shrink, in the same frame, so a wrong guess is never painted.
        // Content that now overflows (a trailing margin the rect extents missed, text rewrapped
        // taller in a narrower panel) gets the room it needs. Content that measures shorter than it
        // did before the panel shrank (a `height:50%` child) was tracking the panel, not stating a
        // height, and following it down would halve the panel each time, so the panel gets its old
        // height back.
        function verifyShrink(id, d, state, before, previous) {
                const after = contentSizeForDisclosure(d);
                const width = after.width > state.width + 1 ? after.width : state.width;
                let height = state.height;
                if (after.height > state.height + 1) {
                        height = after.height;
                } else if (state.height < previous.height && after.height < before.height - 2 && !after.reachesBottom) {
                        height = previous.height;
                }
                if (width === state.width && height === state.height) return;
                const clamped = clampAutoSizeForId(id, width, height);
                state.width = clamped.width;
                state.height = clamped.height;
                states.set(id, state);
                applyOpen(id, d);
        }

        /**
         * A `fixed` panel whose iframe states a size should be given that size, once.
         *
         * `autoSizeMode = "fixed"` turns auto-size off, which is right: a viewer keeps the size its
         * author chose rather than being measured. But the iframe output view
         * (`outputareas.kt:186-193`) sets that mode and applies the requested height to the IFRAME
         * without ever sizing the PANEL, so the panel keeps the constants it was born with --
         * `DEFAULT_W` x `DEFAULT_H` plus the header, i.e. 480 x 174 -- and no later pass corrects it
         * because correcting it is exactly what `fixed` disabled. Dragging it was the only way out.
         *
         * So adopt the declared size here, under four deliberate limits:
         *
         *  - only for a `fixed` panel (a `content` panel already auto-sizes, and better);
         *  - only from an IFRAME's own declared size, so the div-based Monaco editor disclosure at
         *    `outputareas.kt:1039` -- also `fixed` -- is untouched;
         *  - never against the user: `userSized` still wins;
         *  - grow only, so this can never crop a panel that is already bigger.
         *
         * See `dev_docs/OUTPUT_PANEL_SIZING.md` for the trace, and
         * `run_ui_regressions.py --id viewer-panel-sizing` for the pin.
         */
        function adoptDeclaredSizeForFixedPanel(id, d) {
                if (!d || d.inline || !d.cw) return false;
                const st = ensureState(id);
                if (st.userSized) return false;

                let best = { width: 0, height: 0 };
                Array.from(d.cw.querySelectorAll("iframe")).forEach((iframe) => {
                        if (!isElementVisible(iframe)) return;
                        const size = iframeIntrinsicSize(iframe);
                        if (size.width > best.width) best.width = size.width;
                        if (size.height > best.height) best.height = size.height;
                });
                if (best.width <= 0 && best.height <= 0) return false;

                const style = getComputedStyle(d.cw);
                const paddingX = parsePixels(style.paddingLeft) + parsePixels(style.paddingRight);
                const paddingY = parsePixels(style.paddingTop) + parsePixels(style.paddingBottom);
                const clamped = clampSizeForId(
                        id,
                        Math.max(best.width + paddingX, headerWidth(d), Number(st.width) || DEFAULT_W),
                        Math.max(best.height + paddingY, 20, Number(st.height) || DEFAULT_H)
                );
                if (Math.abs(clamped.width - (Number(st.width) || 0)) <= 1 &&
                        Math.abs(clamped.height - (Number(st.height) || 0)) <= 1) {
                        return false;
                }

                st.width = clamped.width;
                st.height = clamped.height;
                states.set(id, st);
                applyOpen(id, d);
                refreshConnectionLayoutForNested(id);
                return true;
        }

        function fixedSizeRoot(d) {
                const root = d?.cw?.firstElementChild;
                return root?.matches('[data-afield-auto-size-mode="fixed"][data-afield-intrinsic-width][data-afield-intrinsic-height]') ? root : null;
        }

        // A web panel supplies its outer size up front. Reading it never probes the live page's
        // viewport, and the same declaration stays in effect across visits and redirects.
        function rememberDeclaredPanelSize(id, d, root) {
                const st = ensureState(id);
                if (st.userSized || d.sizedFrom === root) return false;
                d.sizedFrom = root;
                const { width, height } = clampAutoSizeForId(id,
                        parsePixels(root.dataset.afieldIntrinsicWidth), parsePixels(root.dataset.afieldIntrinsicHeight));
                const changed = st.width !== width || st.height !== height;
                Object.assign(st, { width, height });
                return changed;
        }

        function markContentChanged(id, reason = "content-change") {
                const st = ensureState(id);
                st.contentVersion = (st.contentVersion || 0) + 1;
                states.set(id, st);
                const d = disclosures.get(id);
                if (!d || d.borrowed) return;
                const root = fixedSizeRoot(d);
                if (root) {
                        if (rememberDeclaredPanelSize(id, d, root) && st.open) applyOpen(id, d);
                        return;
                }
                d.sizedFrom = null;
                if (!st.userSized && usesContentAutoSize(d)) {
                        scheduleAutoSize(id, reason);
                } else if (!st.userSized) {
                        adoptDeclaredSizeForFixedPanel(id, d);
                }
        }

        function observeContentTargets(id, d) {
                if (!d || d.inline || !d.contentResizeObserver) return;
                if (d.observedContentTargets) {
                        d.observedContentTargets.forEach((target) => {
                                try {
                                        d.contentResizeObserver.unobserve(target);
                                } catch (_error) {
                                }
                        });
                }

                const targets = new Set();
                Array.from(d.cw.children).forEach((child) => {
                        if (child instanceof Element) targets.add(child);
                });
                d.cw.querySelectorAll("iframe, svg, img, .plotly, .value-viz-h2").forEach((node) => {
                        if (node instanceof Element) targets.add(node);
                });

                d.observedContentTargets = Array.from(targets);
                d.observedContentTargets.forEach((target) => {
                        try {
                                d.contentResizeObserver.observe(target);
                        } catch (_error) {
                        }
                });
        }

        function bindContentLoadEvents(id, d) {
                if (!d || d.inline) return;
                d.cw.querySelectorAll("iframe, img").forEach((node) => {
                        if (!(node instanceof Element)) return;
                        if (!node.__afieldAutoSizeBound) {
                                node.__afieldAutoSizeBound = true;
                                node.addEventListener("load", () => markContentChanged(id, "load"));
                                node.addEventListener("error", () => markContentChanged(id, "error"));
                        }
                        if (node instanceof HTMLIFrameElement && !node.__afieldIframeSizeBound) {
                                node.__afieldIframeSizeBound = true;
                                node.addEventListener("afield-iframe-size", (event) => {
                                        const detail = event?.detail || {};
                                        const width = Math.max(0, Math.ceil(Number(detail.width) || 0));
                                        const height = Math.max(0, Math.ceil(Number(detail.height) || 0));
                                        const changed =
                                                Math.abs(parsePixels(node.dataset.afieldIntrinsicWidth || "") - width) > 1 ||
                                                Math.abs(parsePixels(node.dataset.afieldIntrinsicHeight || "") - height) > 1;
                                        if (width > 0) node.dataset.afieldIntrinsicWidth = String(width);
                                        if (height > 0) node.dataset.afieldIntrinsicHeight = String(height);
                                        if (changed || detail.changed) {
                                                markContentChanged(id, "iframe-report");
                                        }
                                });
                        }
                });
        }

        function boundsForId(id) {
                if (id === "ai-chat") {
                        const viewportW = Math.max(window.innerWidth || 0, DEFAULT_W);
                        const viewportH = Math.max(window.innerHeight || 0, DEFAULT_H);
                        return {
                                minW: AI_CHAT_MIN_W,
                                minH: AI_CHAT_MIN_H,
                                maxW: Math.max(AI_CHAT_MIN_W, Math.min(AI_CHAT_MAX_W_PX, Math.floor(viewportW * 0.9))),
                                maxH: Math.max(AI_CHAT_MIN_H, Math.min(AI_CHAT_MAX_H_PX, Math.floor(viewportH * 0.65)))
                        };
                }
                if (id !== "nested") {
                        return {
                                minW: 50,
                                minH: 20,
                                maxW: Number.POSITIVE_INFINITY,
                                maxH: Number.POSITIVE_INFINITY
                        };
                }

                const viewportW = Math.max(window.innerWidth || 0, DEFAULT_W);
                const viewportH = Math.max(window.innerHeight || 0, DEFAULT_H);
                return {
                        minW: NESTED_MIN_W,
                        minH: NESTED_MIN_H,
                        maxW: Math.max(NESTED_MIN_W, Math.min(NESTED_MAX_W_PX, Math.floor(viewportW * NESTED_MAX_VIEWPORT_W_RATIO))),
                        maxH: Math.max(NESTED_MIN_H, Math.min(NESTED_MAX_H_PX, Math.floor(viewportH * NESTED_MAX_VIEWPORT_H_RATIO)))
                };
        }

        function clampSizeForId(id, width, height, userSized = false) {
                const bounds = boundsForId(id);
                // Chat's cap chooses an initial size; it must not undo the reader's resize.
                if (id === "ai-chat" && userSized) {
                        bounds.maxW = bounds.maxH = Number.POSITIVE_INFINITY;
                }
                return {
                        width: clamp(width, bounds.minW, bounds.maxW),
                        height: clamp(height, bounds.minH, bounds.maxH)
                };
        }

        // `clampSizeForId` for a size content auto-size chose, which also may not make a panel taller
        // than AUTO_MAX_VIEWPORT_H_RATIO of the window. Ids with their own height cap keep it; sizes a
        // person drags go through `clampSizeForId` alone.
        function clampAutoSizeForId(id, width, height) {
                const clamped = clampSizeForId(id, width, height);
                const bounds = boundsForId(id);
                if (!Number.isFinite(bounds.maxH)) {
                        const viewportH = Math.max(window.innerHeight || 0, DEFAULT_H);
                        clamped.height = clamp(clamped.height, bounds.minH, Math.floor(viewportH * AUTO_MAX_VIEWPORT_H_RATIO));
                }
                return clamped;
        }

        function applySizeBoundsForId(id, d) {
                if (!d || d.inline) return;
                if (id !== "nested") {
                        d.cw.style.maxWidth = "none";
                        d.cw.style.maxHeight = "none";
                        d.cw.style.minWidth = "0px";
                        d.cw.style.minHeight = "0px";
                        d.wrap.style.maxWidth = "none";
                        return;
                }
                const bounds = boundsForId(id);
                d.cw.style.maxWidth = Number.isFinite(bounds.maxW) ? `${bounds.maxW}px` : "none";
                d.cw.style.maxHeight = Number.isFinite(bounds.maxH) ? `${bounds.maxH}px` : "none";
                d.cw.style.minWidth = `${bounds.minW}px`;
                d.cw.style.minHeight = `${bounds.minH}px`;
                d.wrap.style.maxWidth = Number.isFinite(bounds.maxW) ? `${bounds.maxW}px` : "none";
        }

        function refreshConnectionLayoutForNested(id) {
                if (id !== "nested") return;
                const gestures = window.canvasGestures;
                const rebuild = (gestures && typeof gestures.rebuildConnectionGroup === "function")
                        ? () => gestures.rebuildConnectionGroup(false)
                        : (typeof window.rebuildConnectionGroup === "function")
                                ? () => window.rebuildConnectionGroup(false)
                                : null;
                if (!rebuild) return;
                requestAnimationFrame(() => {
                        rebuild();
                });
                requestAnimationFrame(() => {
                        requestAnimationFrame(() => {
                                rebuild();
                        });
                });
        }

        function isInlineId(id) {
                return typeof id === "string" && id.startsWith(INLINE_CHANNEL_PREFIX);
        }

        function autoSizeModeForDisclosure(d) {
                if (!d || d.inline) return "content";
                if (fixedSizeRoot(d)) return "fixed";
                const mode = d.cw?.dataset?.afieldAutoSizeMode;
                return typeof mode === "string" && mode.trim()
                        ? mode.trim().toLowerCase()
                        : "content";
        }

        function usesContentAutoSize(d) {
                return !d?.borrowed && !d?.inline && autoSizeModeForDisclosure(d) !== "fixed";
        }

        function inlineTitle(title) {
                if (typeof title !== "string") return "";
                const cleaned = title.replace(/^\*+/, "").trim();
                return cleaned || title;
        }

        function ensureState(id) {
            if (!states.has(id)) {
                states.set(id, {
                        open: false,
                        width: DEFAULT_W,
                        height: DEFAULT_H,
                        scrollTop: 0,
                        scrollLeft: 0,
                        contentVersion: 0,
                        lastAutoSizedContentVersion: -1,
                        autoSizeToken: 0,
                        pendingAutoSize: false,
                        userSized: false
                });
            }
            return states.get(id);
        }

        function saveScroll(id, d) {
                if (d.inline || d.borrowed) return;
                const st = ensureState(id);
                st.scrollTop = d.cw.scrollTop;
                st.scrollLeft = d.cw.scrollLeft;
                states.set(id, st);
        }

        // Whether the panel is laid out at all. Something around it can be hidden for a moment (its box's
        // layer, or the panel itself while a screenshot leaves it out), and it then measures 0 by 0.
        function hasLayout(d) {
                return d.cw.getClientRects().length > 0;
        }

        function rememberSize(id, d) {
                if (d.inline || d.borrowed) return;
                // A hidden panel's size is nobody's choice. Taken for a drag, it was clamped to the smallest
                // size and kept: a chat came back 320 by 180 after the AI looked at its box's output.
                if (d.cw.style.display === "none" || !hasLayout(d)) return;
                const st = ensureState(id);
                // Persist layout pixels, not the canvas-zoomed screen rectangle.
                const clamped = clampSizeForId(id, d.cw.offsetWidth, d.cw.offsetHeight, true);
                const changed = Math.abs((st.width || DEFAULT_W) - clamped.width) > 2 ||
                        Math.abs((st.height || DEFAULT_H) - clamped.height) > 2;
                st.width = clamped.width;
                st.height = clamped.height;
                if (changed) {
                        st.userSized = true;
                        st.autoSizeToken++;
                        st.pendingAutoSize = false;
                }
                states.set(id, st);
                d.wrap.style.width = `${st.width}px`;
                if (changed) rememberChatPanel(id);
                refreshConnectionLayoutForNested(id);
        }

        function applyClosed(d) {
                if (d.inline || d.borrowed) return;
                d.selfResizeUntil = Date.now() + 250;
                d.wrap.classList.remove("open");
                d.cw.style.display = "none";
                d.cw.style.height = "0px";
                d.cw.style.padding = "0px";
                d.wrap.style.width = `${CLOSED_W}px`;
        }

        function applyOpen(id, d) {
                if (d.inline || d.borrowed) return;
                const st = ensureState(id);
                applySizeBoundsForId(id, d);
                const clamped = clampSizeForId(id, st.width || DEFAULT_W, st.height || DEFAULT_H, st.userSized);
                const w = clamped.width;
                const h = clamped.height;
                st.width = w;
                st.height = h;
                d.wrap.classList.add("open");
                d.cw.style.display = "block";
                d.cw.style.padding = d.cw.dataset.origPadding || "0px";
                d.cw.style.width = `${w}px`;
                d.cw.style.height = `${h}px`;
                d.cw.scrollTop = st.scrollTop || 0;
                d.cw.scrollLeft = st.scrollLeft || 0;
                d.wrap.style.width = `${w}px`;
                // We just resized d.cw. Content sized relative to the container will
                // resize too and fire d.contentResizeObserver; mark a short window so
                // that self-caused resize is NOT treated as a real content change and
                // does not reschedule auto-size. Without this, content whose natural
                // size tracks the container (e.g. forth-visualization-helpers) drove an
                // applyOpen->resize->markContentChanged->auto-size feedback loop of
                // ~11k layout passes per capture -> visible flicker and an apparent hang.
                d.selfResizeUntil = Date.now() + 250;
        }

        function primeAutoSizeForOpen(id, d) {
                if (!d || d.borrowed || d.inline) return;
                const root = fixedSizeRoot(d);
                if (root) {
                        rememberDeclaredPanelSize(id, d, root);
                        return;
                }
                if (!usesContentAutoSize(d)) return;
                const st = ensureState(id);
                if (st.userSized || st.lastAutoSizedContentVersion === (st.contentVersion || 0)) return;

                const previous = {
                        display: d.cw.style.display,
                        visibility: d.cw.style.visibility,
                        padding: d.cw.style.padding,
                        width: d.cw.style.width,
                        height: d.cw.style.height,
                        overflow: d.cw.style.overflow,
                        wrapWidth: d.wrap.style.width
                };

                // Same guard applyOpen uses: this function resizes d.cw to measure it, and the
                // user-resize observer must not read that as a person dragging the grip.
                d.selfResizeUntil = Date.now() + 250;
                applySizeBoundsForId(id, d);
                d.wrap.classList.add("open");
                d.cw.style.display = "block";
                d.cw.style.visibility = "hidden";
                d.cw.style.padding = d.cw.dataset.origPadding || "0px";
                // The same width the auto-size passes measure at (`naturalWidthAtBase`), so a panel
                // opens at the width those passes keep.
                d.cw.style.width = `${baseWidthForId(id)}px`;
                d.cw.style.height = "auto";
                d.cw.style.overflow = "visible";
                d.wrap.style.width = `${baseWidthForId(id)}px`;

                const natural = contentSizeForDisclosure(d);
                const clamped = clampAutoSizeForId(
                        id,
                        Math.max(natural.width, headerWidth(d)),
                        Math.max(natural.height, 20)
                );
                st.width = clamped.width;
                st.height = clamped.height;
                st.pendingShrink = null;
                states.set(id, st);

                d.cw.style.display = previous.display;
                d.cw.style.visibility = previous.visibility;
                d.cw.style.padding = previous.padding;
                d.cw.style.width = previous.width;
                d.cw.style.height = previous.height;
                d.cw.style.overflow = previous.overflow;
                d.wrap.style.width = previous.wrapWidth;
                d.wrap.classList.remove("open");
        }

        function ensureBehaviors(id, d) {
                if (d.inline) return;
                d.cw.style.overflow = "auto";
                d.cw.style.resize = "both";
                d.cw.style.boxSizing = "border-box";
                d.cw.style.maxWidth = "none";
                d.cw.style.minHeight = "0px";
                applySizeBoundsForId(id, d);

                if (!d.cw.dataset.origPadding) {
                        const cs = getComputedStyle(d.cw);
                        d.cw.dataset.origPadding = cs.padding;
                }

                d.cw.addEventListener("scroll", () => saveScroll(id, d));
                d.cw.addEventListener("mouseup", () => rememberSize(id, d));
                d.cw.addEventListener("mouseleave", () => rememberSize(id, d));

                // A drag of the native `resize: both` grip is only recorded if `rememberSize` runs,
                // and the two listeners above are both mouse events on `d.cw` — which is exactly the
                // element a panel full of iframe does not reliably get them on. Mouse events raised
                // inside an iframe belong to that iframe's document and never reach this one
                // (measured), so a release over the frame is simply lost; then the next auto-size
                // pass reads the stale `st.width`/`st.height` and the panel snaps back to the size
                // it had before the drag.
                //
                // Observing the box removes the question of where the pointer went. The native
                // resizer's whole effect is inline width/height on `d.cw`, so the box changing size
                // outside a self-caused window *is* the user having resized it.
                if (!d.userResizeObserver && typeof ResizeObserver !== "undefined") {
                        d.userResizeObserver = new ResizeObserver(() => {
                                // applyOpen and primeAutoSizeForOpen both resize d.cw themselves;
                                // recording those would set `userSized` and permanently disable
                                // auto-size for a panel nobody touched.
                                if (d.selfResizeUntil && Date.now() < d.selfResizeUntil) return;
                                if (d.cw.style.display === "none") return;
                                rememberSize(id, d);
                        });
                        d.userResizeObserver.observe(d.cw);
                }

                if (!d.contentMutationObserver && typeof MutationObserver !== "undefined") {
                        // Editing controls such as the URL suggestions can redraw without remeasuring the panel.
                        d.contentMutationObserver = new MutationObserver((records) => {
                                if (records.every((r) => isTransientContent(r.target) ||
                                        (r.type === "childList" &&
                                                [...r.addedNodes, ...r.removedNodes].every(isTransientContent)))) return;
                                bindContentLoadEvents(id, d);
                                observeContentTargets(id, d);
                                markContentChanged(id, "mutation");
                        });
                        d.contentMutationObserver.observe(d.cw, {
                                childList: true,
                                subtree: true,
                                characterData: true
                        });
                        // Opening a <details> changes an attribute, which the observer above does not
                        // watch, so the panel would keep its closed size and clip what just opened.
                        // `toggle` does not bubble; listen in the capture phase.
                        d.cw.addEventListener("toggle", () => markContentChanged(id, "toggle"), true);
                }

                if (!d.contentResizeObserver && typeof ResizeObserver !== "undefined") {
                        d.contentResizeObserver = new ResizeObserver(() => {
                                // Ignore resizes we caused ourselves in applyOpen (see
                                // d.selfResizeUntil) -- reacting to them reschedules auto-size
                                // and forms a non-converging feedback loop. Real content
                                // growth still arrives via the MutationObserver path.
                                if (d.selfResizeUntil && Date.now() < d.selfResizeUntil) return;
                                markContentChanged(id, "resize");
                        });
                }
                bindContentLoadEvents(id, d);
                observeContentTargets(id, d);

                if (id === "nested" && typeof ResizeObserver !== "undefined" && !d.resizeObserver) {
                        let prevW = -1;
                        let prevH = -1;
                        d.resizeObserver = new ResizeObserver((entries) => {
                                const entry = entries && entries[0];
                                if (!entry) return;
                                const w = Math.round(entry.contentRect.width);
                                const h = Math.round(entry.contentRect.height);
                                if (w === prevW && h === prevH) return;
                                prevW = w;
                                prevH = h;
                                refreshConnectionLayoutForNested(id);
                        });
                        d.resizeObserver.observe(d.cw);
                }
        }

        function open(id) {
                const d = disclosures.get(id);
                if (!d) return;
                if (d.inline) {
                        const st = ensureState(id);
                        st.open = true;
                        states.set(id, st);
                        return;
                }
                const st = ensureState(id);
                // Already open: nothing to lay out again. Every streamed AI chat update calls open(), and
                // re-running the open layout re-measured the panel, which collapsed the chat's own scroller
                // for an instant and dropped the reader to the top on every update of a turn.
                if (st.open && d.wrap.classList.contains("open") && d.cw.style.display !== "none") {
                        bindContentLoadEvents(id, d);
                        observeContentTargets(id, d);
                        rememberChatPanel(id);
                        return;
                }
                if (!st.width) st.width = DEFAULT_W;
                if (!st.height) st.height = DEFAULT_H;
                if (!st.open) {
                        primeAutoSizeForOpen(id, d);
                        applyOpen(id, d);
                }
                st.open = true;
                states.set(id, st);
                bindContentLoadEvents(id, d);
                observeContentTargets(id, d);
                if (usesContentAutoSize(d) && !st.userSized && st.lastAutoSizedContentVersion !== (st.contentVersion || 0)) {
                        scheduleAutoSize(id, "open");
                }
                refreshConnectionLayoutForNested(id);
                rememberChatPanel(id);
        }

        function close(id) {
                const d = disclosures.get(id);
                if (!d) return;
                if (d.inline) {
                        const st = ensureState(id);
                        st.open = false;
                        states.set(id, st);
                        return;
                }
                rememberSize(id, d);
                saveScroll(id, d);
                const st = ensureState(id);
                st.open = false;
                states.set(id, st);
                applyClosed(d);
                refreshConnectionLayoutForNested(id);
                rememberChatPanel(id);
        }

        function toggle(id) {
                const st = ensureState(id);
                st.open ? close(id) : open(id);
        }

        function remove(id) {
                const d = disclosures.get(id);
                if (!d) return;
                d.borrowRelease?.();
                if (d.resizeObserver && typeof d.resizeObserver.disconnect === "function") {
                        d.resizeObserver.disconnect();
                        d.resizeObserver = null;
                }
                if (d.contentMutationObserver && typeof d.contentMutationObserver.disconnect === "function") {
                        d.contentMutationObserver.disconnect();
                        d.contentMutationObserver = null;
                }
                if (d.userResizeObserver && typeof d.userResizeObserver.disconnect === "function") {
                        d.userResizeObserver.disconnect();
                        d.userResizeObserver = null;
                }
                if (d.contentResizeObserver && typeof d.contentResizeObserver.disconnect === "function") {
                        d.contentResizeObserver.disconnect();
                        d.contentResizeObserver = null;
                }
                d.observedContentTargets = null;
                // Dispose any embedded Monaco editor inside this disclosure
                const embEditorId = d.cw && d.cw.dataset && d.cw.dataset.embeddedEditorId;
                if (embEditorId && window.embeddedEditors && typeof window.embeddedEditors.dispose === "function") {
                        window.embeddedEditors.dispose(embEditorId);
                }
                rememberChatPanel(id, false);
                d.wrap.remove();
                disclosures.delete(id);
                states.delete(id);
        }

        function closeAll() {
                for (const id of disclosures.keys()) {
                        close(id);
                }
        }

        function solo(id) {
                const st = ensureState(id);
                const wasOpen = st.open;
                closeAll();
                if (!wasOpen) {
                        open(id);
                }
        }

        function removeAllExcept(id) {
                const ids = Array.from(disclosures.keys());
                for (const otherId of ids) {
                        if (otherId !== id) {
                                remove(otherId);
                        }
                }
        }

        function clearRemoveIndicators() {
                for (const d of disclosures.values()) {
                        if (d.inline) continue;
                        d.arr.classList.remove("remove-mode");
                }
        }

        function updateRemoveIndicators(id, event) {
                const current = disclosures.get(id);
                if (!current || current.inline) return;
                if (event.altKey && event.shiftKey) {
                        for (const [otherId, d] of disclosures.entries()) {
                                if (d.inline) continue;
                                d.arr.classList.toggle("remove-mode", otherId !== id);
                        }
                        return;
                }
                clearRemoveIndicators();
        }

        function openAll() {
                for (const [id, d] of disclosures.entries()) {
                        if (!d.inline) open(id);
                }
        }

        // Fill the window (all of it but the editor, when that is open) with one panel's live content; Escape, the close button or a click on
        // the backdrop's margin hands it back to its output area.
        function fullscreen(id) {
                document.querySelector(".output-fullscreen")?.__close?.();
                const d = disclosures.get(id);
                if (!d || d.inline) return;
                const overlay = document.createElement("div");
                overlay.className = "output-fullscreen markingWidgetPanel";
                const header = document.createElement("header");
                const title = document.createElement("span");
                title.textContent = d.hdr.querySelector(".title")?.textContent || id;
                const done = document.createElement("button");
                done.className = "field-panel-icon";
                done.type = "button";
                done.textContent = "\u00d7";
                done.title = "Close (Esc)";
                done.setAttribute("aria-label", "Close");
                header.append(title, done);
                const body = document.createElement("div");
                body.className = "markingWidgetBody output-fullscreen-body";
                overlay.append(header, body);
                document.body.appendChild(overlay);
                for (const name of ["pointerdown", "mousedown", "wheel", "keydown", "keyup", "contextmenu", "dblclick"]) {
                        overlay.addEventListener(name, (e) => e.stopPropagation());
                }
                // Leave the editor its space when it is showing; track it as it opens, closes or resizes.
                const editor = document.querySelector(".monaco-editor-container");
                const fit = () => {
                        const r = editor?.getBoundingClientRect();
                        const css = editor && getComputedStyle(editor);
                        const shown = r && r.width > 0 && r.height > 0 && css.display !== "none"
                                && css.visibility !== "hidden" && Number(css.opacity) > 0.05 && r.left > 0;
                        overlay.style.right = shown ? `${Math.max(12, window.innerWidth - r.left + 12)}px` : "12px";
                };
                const editorObserver = new ResizeObserver(fit);
                if (editor) editorObserver.observe(editor);
                window.addEventListener("resize", fit);
                fit();
                let borrowed;
                const onKey = (e) => { if (e.key === "Escape") { e.preventDefault(); e.stopPropagation(); close(); } };
                const close = () => {
                        window.removeEventListener("keydown", onKey, true);
                        window.removeEventListener("resize", fit);
                        editorObserver.disconnect();
                        overlay.__close = null;
                        try { borrowed?.release(); } finally { overlay.remove(); }
                };
                overlay.__close = close;
                done.addEventListener("click", close);
                window.addEventListener("keydown", onKey, true);
                if (!ensureState(id).open) open(id);
                try { borrowed = borrowContent(id, body); }
                catch (error) {
                        body.textContent = error.message;
                }
        }

        function showHeaderMenu(id, e) {
                if (typeof goMarkingMenu !== "function") return;
                const entry = (text, angle, callback) => ({ text, angle, radius: 1.0, callback });
                goMarkingMenu(e.clientX, e.clientY, [
                        entry("Delete", 270, () => remove(id)),
                        entry("Solo", 90, () => solo(id)),
                        entry("Open all", 0, () => openAll()),
                        entry("Fullscreen", 180, () => setTimeout(() => fullscreen(id), 0)),
                ], e, () => {});
        }

        function upsertDisclosure(id, title, content) {
                let d = disclosures.get(id);
                if (!d) {
                        const inline = isInlineId(id);
                        const wrap = document.createElement("div");
                        wrap.className = inline ? "disclosure disclosure-inline" : "disclosure";
                        wrap.__disclosureId = id;
                        const hdr = document.createElement("div");
                        hdr.className = inline ? "disclosure-header disclosure-header-inline no-hover" : "disclosure-header";
                        const arr = document.createElement("div");
                        arr.className = inline ? "inline-channel" : "arrow";
                        const ttl = document.createElement("div");
                        ttl.className = inline ? "inline-value" : "title";
                        if (inline) {
                                arr.textContent = inlineTitle(title);
                                ttl.innerHTML = content || "";
                                decorateAfieldLinks(ttl);
                        } else {
                                ttl.textContent = title;
                        }
                        hdr.append(arr, ttl);
                        const cw = document.createElement("div");
                        cw.className = "disclosure-content";
                        cw.innerHTML = content || "";
                        decorateAfieldLinks(cw);

                        if (!inline) {
                                const updateIndicators = (e) => {
                                        updateRemoveIndicators(id, e);
                                };

                                arr.addEventListener("mouseenter", updateIndicators);
                                arr.addEventListener("mousemove", updateIndicators);
                                arr.addEventListener("mousedown", updateIndicators);
                                arr.addEventListener("mouseleave", () => clearRemoveIndicators());
                        }

                        if (!inline) {
                                hdr.addEventListener("mousedown", (e) => {
                                        if (e.button !== 0 || !e.altKey || e.shiftKey || e.target.closest("input, label")) return;
                                        e.preventDefault();
                                        e.stopPropagation();
                                        showHeaderMenu(id, e);
                                });
                        }

                        hdr.addEventListener("click", (e) => {
                                if (!e.target.closest("input, label")) {
                                        if (inline) {
                                                if (e.altKey && e.shiftKey) {
                                                        removeAllExcept(id);
                                                        e.stopPropagation();
                                                } else if (e.altKey) {
                                                        remove(id);
                                                        e.stopPropagation();
                                                }
                                                return;
                                        }
                                        if (e.altKey && e.shiftKey) {
                                                // Alt+Shift+click removes all other disclosures
                                                removeAllExcept(id);
                                                clearRemoveIndicators();
                                                e.stopPropagation();
                                        } else if (e.altKey) {
                                                // Alt+press opened the header marking menu
                                                e.stopPropagation();
                                        } else if (e.shiftKey) {
                                                // Shift+click solos this disclosure
                                                solo(id);
                                        } else {
                                                // Normal click toggles
                                                toggle(id);
                                        }
                                }
                        });

                        wrap.append(hdr, cw);
                        container.appendChild(wrap);
                        d = { wrap, hdr, cw, arr, inline, inlineValue: ttl };
                        disclosures.set(id, d);
                        ensureBehaviors(id, d);
                        if (!inline) {
                                applyClosed(d);
                        }
                } else {
                        const { hdr, cw, inline, arr, inlineValue } = d;
                        if (inline) {
                                arr.textContent = inlineTitle(title);
                                if (content !== PRESERVE_CONTENT) {
                                        inlineValue.innerHTML = content || "";
                                        decorateAfieldLinks(inlineValue);
                                }
                        } else {
                                hdr.querySelector(".title").textContent = title;
                                if (content !== PRESERVE_CONTENT) {
                                        cw.innerHTML = content || "";
                                        decorateAfieldLinks(cw);
                                }
                        }
                }

                if (!d.inline) {
                        bindContentLoadEvents(id, d);
                        observeContentTargets(id, d);
                        markContentChanged(id, "upsert");
                }

                const current = disclosures.get(id);
                return current.inline ? current.inlineValue : current.cw;
        }

        function setContent(id, content) {
                const d = disclosures.get(id);
                if (!d) return;
                if (d.inline) {
                        d.inlineValue.innerHTML = content || "";
                        decorateAfieldLinks(d.inlineValue);
                        return;
                }
                d.cw.innerHTML = content || "";
                decorateAfieldLinks(d.cw);
                bindContentLoadEvents(id, d);
                observeContentTargets(id, d);
                markContentChanged(id, "set-content");
        }

        if (!container.__boxLinkSelectionInstalled) {
                container.__boxLinkSelectionInstalled = true;
                container.addEventListener("click", (event) => {
                        const target = event.target;
                        if (!(target instanceof Element)) return;

                        const link = target.closest("a[data-box-uid], a[href^='#box:']");
                        if (!link || !container.contains(link)) return;

                        const navigation = decodeBoxNavigationTarget(link);
                        if (!navigation.uid) return;

                        event.preventDefault();
                        event.stopPropagation();
                        const reviewView = link.getAttribute("data-review-view");
                        const reviewNote = link.getAttribute("data-review-note");
                        const showError = error => {
                                let feedback = link.nextElementSibling;
                                if (!feedback?.classList.contains("review-link-error")) {
                                        feedback = document.createElement("p"); feedback.className = "review-link-error";
                                        feedback.style.cssText = "color:#ff7070;user-select:text";
                                        feedback.setAttribute("aria-live", "polite"); link.after(feedback);
                                }
                                feedback.textContent = error.message;
                        };
                        if (reviewView && reviewNote) {
                                revealGeometryReview(navigation.uid, reviewView, reviewNote).catch(showError);
                                return;
                        }
                        // A build's "Show where it fails": open that box's output, not its code, and leave the selection alone.
                        if (link.getAttribute("data-box-reveal") === "output") {
                                try { revealOutputOf(navigation.uid, reviewView); } catch (error) { showError(error); }
                                return;
                        }
                        selectBoxByUidFromOutput(
                                navigation.uid,
                                navigation.property,
                                navigation.scrollToLine,
                                navigation.highlightLine
                        );
                });
        }

        function isOpen(id) {
                return disclosures.has(id) && !!(states.get(id) && states.get(id).open);
        }

        function ids() {
                return Array.from(disclosures.keys());
        }

        /** The panel's content size in layout pixels (unaffected by canvas zoom), or null. */
        function getSize(id) {
                const d = disclosures.get(id);
                if (!d || d.inline) return null;
                const st = ensureState(id);
                if (!d.borrowed && st.open && d.cw.style.display !== "none") {
                        return { width: d.cw.offsetWidth, height: d.cw.offsetHeight };
                }
                return { width: st.width || DEFAULT_W, height: st.height || DEFAULT_H };
        }

        /**
         * Whether content auto-size owns this panel's height: an open panel nobody has dragged and
         * whose mode is not `fixed`. Any height written onto such a panel from outside lasts only
         * until the next auto-size pass, which puts `st.height` back.
         */
        function sizesToContent(id) {
                const d = disclosures.get(id);
                if (!usesContentAutoSize(d)) return false;
                const st = states.get(id);
                return !!st && !!st.open && !st.userSized;
        }

        /** Sizes the panel as if the user had dragged it there (so auto-size leaves it alone). */
        function setSize(id, width, height) {
                const d = disclosures.get(id);
                if (!d || d.inline) return;
                const st = ensureState(id);
                const clamped = clampSizeForId(id, width, height, true);
                st.width = clamped.width;
                st.height = clamped.height;
                st.userSized = true;
                states.set(id, st);
                if (st.open) applyOpen(id, d);
                refreshConnectionLayoutForNested(id);
                rememberChatPanel(id);
        }

        // Move the live content, keeping the disclosure's references so streamed output still updates it.
        function borrowContent(id, host) {
                const d = disclosures.get(id);
                if (!d || d.inline || id === "nested") throw new Error(`Output '${id}' is not available. Run its box first.`);
                if ([...d.cw.querySelectorAll('.box')].some(box => box.uid)) throw new Error('Nested canvases stay on the canvas.');
                if (d.cw.querySelector('iframe') && typeof host.moveBefore !== 'function') {
                        throw new Error('This browser cannot move an iframe without reloading it. Use its output area.');
                }
                d.borrowRelease?.();
                const parent = d.cw.parentNode, next = d.cw.nextSibling;
                const st = ensureState(id);
                st.autoSizeToken++; st.pendingAutoSize = false;
                d.borrowed = true;
                d.cw.classList.add('marking-output-content');
                const move = (target, node, before) => typeof target.moveBefore === 'function'
                        ? target.moveBefore(node, before) : target.insertBefore(node, before);
                let released = false;
                const release = () => {
                        if (released) return;
                        released = true;
                        const focus = d.cw.contains(document.activeElement) ? document.activeElement : null;
                        d.borrowRelease = null; d.borrowed = false;
                        if (parent.isConnected && disclosures.get(id) === d) {
                                move(parent, d.cw, next?.parentNode === parent ? next : null);
                                d.cw.classList.remove('marking-output-content');
                                if (ensureState(id).open) {
                                        primeAutoSizeForOpen(id, d); applyOpen(id, d); scheduleAutoSize(id, 'marking-return');
                                } else applyClosed(d);
                        } else d.cw.remove();
                        if (focus?.isConnected) focus.blur();
                };
                d.borrowRelease = release;
                try { move(host, d.cw, null); }
                catch (error) { release(); throw error; }
                return {release, valid: () => parent.isConnected && disclosures.get(id) === d && d.cw.parentNode === host};
        }

        const api = { borrowContent, upsertDisclosure, setContent, toggle, open, openAll, close, remove, closeAll, solo, fullscreen, isOpen, ids, getSize, setSize, sizesToContent };
        container.__disclosureAPI = api;
        return api;
}

window.disclosureInterface = disclosureInterface;

// The screenshot preparation in Main.kt asks this before it gives a panel a height of its own. A
// panel auto-size owns is already its content's height, and any other height is undone by the next
// pass, so a clip measured over it ends in a band of empty canvas under every panel below it.
window.fieldSizerOwnsPanelHeight = (content) => {
        const wrap = content?.parentElement;
        const id = wrap?.__disclosureId;
        if (typeof id !== "string") return false;
        const api = wrap.parentElement?.__disclosureAPI;
        return !!api && api.sizesToContent(id);
};
window.aiChatMarkdownToHtml = aiChatMarkdownToHtml;
window.aiChatHistoryToHtml = aiChatHistoryToHtml;

function findBoxByUid(uid) {
        const boxes = document.getElementsByClassName("box");
        for (let i = 0; i < boxes.length; i++) {
                const box = boxes[i];
                if (box.uid === uid) return box;
        }
        return null;
}

// Open the existing review thread in its output, without opening Monaco or restoring a camera.
/** The viewer iframe in [box]'s output whose `uid` parameter is [viewId], or null. */
function reviewViewerIn(box, viewId) {
        if (!viewId) return null;
        return [...(box?.querySelectorAll('.outputArea iframe') || [])].find(frame => {
                try { return new URL(frame.src, location.href).searchParams.get('uid') === viewId; }
                catch (_) { return false; }
        }) || null;
}

/** Open every output panel of box [uid] and bring it into view, at the viewer named [viewId] when there is one. */
function revealOutputOf(uid, viewId) {
        const box = findBoxByUid(uid);
        if (!box) throw Error(`Box “${uid}” is not in this document.`);
        if (!window.revealBoxOutputs?.(uid, reviewViewerIn(box, viewId))) throw Error('That box has no output yet. Run it first.');
}

async function revealGeometryReview(uid, viewId, noteId) {
        const box = findBoxByUid(uid);
        const frames = [...(box?.querySelectorAll('.outputArea iframe') || [])];
        const viewer = reviewViewerIn(box, viewId);
        if (!window.revealBoxOutputs?.(uid, viewer)) throw Error('The review output is unavailable. Run its source box first.');
        const targets = new Set([window, ...frames.map(frame => frame.contentWindow).filter(Boolean)]);
        const requestId = crypto.randomUUID();
        return new Promise((resolve, reject) => {
                const send = () => targets.forEach(target => target.postMessage({type:'field-review-open', requestId, viewId, noteId}, location.origin));
                const finish = error => {
                        clearTimeout(timer); window.removeEventListener('message', receive);
                        frames.forEach(frame => frame.removeEventListener('load', send));
                        if (error) reject(error); else resolve();
                };
                const receive = event => {
                        if (event.origin !== location.origin || !targets.has(event.source) || event.data?.type !== 'field-review-opened' || event.data.requestId !== requestId) return;
                        finish(event.data.ok ? null : Error(event.data.error || 'Could not open this review.'));
                };
                const timer = setTimeout(() => finish(Error('The review view did not respond. Run its source box, then try again.')), 8000);
                window.addEventListener('message', receive);
                frames.forEach(frame => frame.addEventListener('load', send));
                send();
        });
}

function parseAfieldRef(raw) {
        if (typeof raw !== "string") return null;
        const trimmed = raw.trim();
        const match = trimmed.match(/^afield:\/\/([^/\s]+)\/([^/\s]+)\/([A-Za-z0-9_-]+)(?:[?#][^\s)\]}<>"']*)?$/);
        if (!match) return null;
        return {
                document: match[1],
                uid: match[2],
                property: match[3]
        };
}

function afieldRefHref(uid, property) {
        const params = new URLSearchParams();
        if (property) params.set("property", property);
        const query = params.toString();
        return `#box:${encodeURIComponent(uid)}${query ? "?" + query : ""}`;
}

function shortUid(uid) {
        if (typeof uid !== "string") return "";
        return uid.length > 8 ? uid.slice(0, 8) : uid;
}

function boxDisplayNameForAfieldRef(uid, documentName) {
        const box = findBoxByUid(uid);
        const dynamicName = box && typeof box.name === "string" ? box.name.trim() : "";
        if (dynamicName) return dynamicName;
        const attrName = box && typeof box.getAttribute === "function"
                ? (box.getAttribute("data-name") || box.getAttribute("name") || "").trim()
                : "";
        if (attrName) return attrName;
        return shortUid(uid) || documentName || "box";
}

function afieldRefLabel(ref) {
        return `${boxDisplayNameForAfieldRef(ref.uid, ref.document)} / ${ref.property || "code"}`;
}

function configureAfieldRefLink(link, ref) {
        if (!link || !ref || !ref.uid) return;
        link.href = afieldRefHref(ref.uid, ref.property || "code");
        link.dataset.boxUid = ref.uid;
        link.dataset.boxProperty = ref.property || "code";
        link.dataset.afieldDocument = ref.document || "";
        link.dataset.afieldRef = `afield://${ref.document}/${ref.uid}/${ref.property}`;
        link.classList.add("afield-ref-link");
        link.title = link.dataset.afieldRef;
        link.textContent = afieldRefLabel(ref);
}

function linkifyAfieldRefsInTextNode(textNode) {
        const text = textNode.nodeValue || "";
        const pattern = /afield:\/\/([^/\s]+)\/([^/\s]+)\/([A-Za-z0-9_-]+)(?:[?#][^\s)\]}<>"']*)?/g;
        let match;
        let cursor = 0;
        const fragment = document.createDocumentFragment();
        let changed = false;

        while ((match = pattern.exec(text)) !== null) {
                const raw = match[0];
                const ref = parseAfieldRef(raw);
                if (!ref) continue;
                if (match.index > cursor) {
                        fragment.appendChild(document.createTextNode(text.slice(cursor, match.index)));
                }
                const link = document.createElement("a");
                configureAfieldRefLink(link, ref);
                fragment.appendChild(link);
                cursor = match.index + raw.length;
                changed = true;
        }

        if (!changed) return;
        if (cursor < text.length) {
                fragment.appendChild(document.createTextNode(text.slice(cursor)));
        }
        textNode.parentNode?.replaceChild(fragment, textNode);
}

function decorateAfieldLinks(root) {
        if (!root) return;
        const anchors = root.querySelectorAll("a[href^='afield://']");
        anchors.forEach((link) => {
                const ref = parseAfieldRef(link.getAttribute("href") || "");
                if (ref) configureAfieldRefLink(link, ref);
        });

        const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
                acceptNode(node) {
                        const parent = node.parentElement;
                        if (!parent) return NodeFilter.FILTER_REJECT;
                        if (parent.closest("a, pre, code, textarea, input, script, style")) {
                                return NodeFilter.FILTER_REJECT;
                        }
                        return (node.nodeValue || "").includes("afield://")
                                ? NodeFilter.FILTER_ACCEPT
                                : NodeFilter.FILTER_REJECT;
                }
        });
        const nodes = [];
        while (walker.nextNode()) nodes.push(walker.currentNode);
        nodes.forEach(linkifyAfieldRefsInTextNode);
}

function decodeBoxNavigationTarget(link) {
        const href = (link && link.getAttribute && link.getAttribute("href")) || "";
        const fromHref = decodeBoxTargetFromHref(href);
        const uid = ((link.getAttribute("data-box-uid") || "").trim()) || fromHref.uid || "";
        const property = ((link.getAttribute("data-box-property") || "").trim()) || fromHref.property || "";
        const scrollToLine = parseOptionalInt(link.getAttribute("data-box-scroll-to-line")) ?? fromHref.scrollToLine;
        const highlightLine = parseOptionalInt(link.getAttribute("data-box-highlight-line")) ?? fromHref.highlightLine;
        return { uid, property, scrollToLine, highlightLine };
}

function decodeBoxTargetFromHref(href) {
        if (typeof href !== "string") return { uid: "", property: "", scrollToLine: null, highlightLine: null };
        if (!href.startsWith("#box:")) return { uid: "", property: "", scrollToLine: null, highlightLine: null };

        const raw = href.slice(5).trim();
        if (!raw) return { uid: "", property: "", scrollToLine: null, highlightLine: null };

        const queryStart = raw.indexOf("?");
        const encodedUid = queryStart >= 0 ? raw.slice(0, queryStart) : raw;
        const query = queryStart >= 0 ? raw.slice(queryStart + 1) : "";
        let uid = encodedUid;
        try {
                uid = decodeURIComponent(encodedUid);
        } catch (_error) {}

        const params = new URLSearchParams(query);
        return {
                uid,
                property: params.get("property") || "",
                scrollToLine: parseOptionalInt(params.get("scrollToLine") || params.get("line")),
                highlightLine: parseOptionalInt(params.get("highlightLine") || params.get("line"))
        };
}

function parseOptionalInt(value) {
        if (value === null || value === undefined || value === "") return null;
        const parsed = Number.parseInt(String(value), 10);
        return Number.isFinite(parsed) ? parsed : null;
}

function selectBoxByUidFromOutput(uid, property = "", scrollToLine = null, highlightLine = null) {
        if (!uid) return false;
        const navigate = window.navigateToBoxProperty;
        if (typeof navigate === "function") {
                try {
                        return navigate(uid, property || "code", scrollToLine, highlightLine) !== false;
                } catch (error) {
                        console.info("[output] navigateToBoxProperty failed", error);
                }
        }

        const box = findBoxByUid(uid);
        if (!box) {
                if (typeof window.notify === "function") {
                        window.notify(`Box not found: ${uid}`, "output");
                }
                return false;
        }

        const currentlySelected = Array.isArray(window.selectedList)
                ? Array.from(window.selectedList)
                : Array.from(window.selected || []);
        currentlySelected.forEach((selectedBox) => {
                if (typeof window.deselectBox === "function") {
                        window.deselectBox(selectedBox);
                }
        });

        if (typeof window.selectBox === "function") {
                window.selectBox(box);
        }
        if (property && typeof window.switchToProperty === "function") {
                try {
                        window.switchToProperty(uid, property);
                } catch (error) {
                        console.info("[output] switchToProperty fallback failed", error);
                }
        }
        if (typeof box.scrollIntoView === "function") {
                box.scrollIntoView({ behavior: "smooth", block: "center", inline: "nearest" });
        }
        return true;
}

function readBoxProperty(box, property) {
        if (!box) return "";
        if (property && typeof box[property] === "string") return box[property];
        if (typeof box.code === "string") return box.code;
        return "";
}

function buildAiChatPayload(uid, property, prompt, images = []) {
        let code = "";
        if (window.globalEditor && window.currentSelectedCode && window.currentSelectedCode.length === 1) {
                const currentUid = window.currentSelectedCode[0].uid;
                if (currentUid === uid && window.currentSelectedProperty === property) {
                        const model = window.globalEditor.getModel && window.globalEditor.getModel();
                        if (model) code = model.getValue();
                }
        }
        if (!code) {
                const box = findBoxByUid(uid);
                code = readBoxProperty(box, property);
        }
        return {
                uid: uid,
                prompt: code || "",
                startLine: 0,
                extraPrompt: prompt,
                property: property || "code",
                kind: "general",
                images: images || []
        };
}

// ---- chat scroll ----------------------------------------------------------
//
// The chat re-renders from scratch on every streamed `set-output`, and assigning `innerHTML` resets
// `scrollTop` to 0. The old code set `scrollTop = scrollHeight` on the next line, which looks like a
// recovery and is not: inline chat images are `data:` URLs emitted without width/height, so at that
// instant they contribute no height at all, `scrollHeight` is barely more than one viewport, and the
// clamp leaves the reader near the *top*. Once a screenshot is anywhere in the history that happens
// on every update of the turn, which is what "the panel keeps scrolling itself to the top" is.
//
// Two rules. Stick to the bottom only if the reader was already there, so scrolling up to re-read
// something earlier is not yanked away mid-turn. And re-apply the stick when late content actually
// changes the height, instead of measuring once against a layout that has not happened yet.

const CHAT_BOTTOM_SLACK_PX = 48;

function chatPinnedToBottom(messages) {
        const slack = messages.scrollHeight - messages.scrollTop - messages.clientHeight;
        return slack <= CHAT_BOTTOM_SLACK_PX;
}

/**
 * Re-render the chat transcript, keeping the reader where they were.
 *
 * `options.forceBottom` is for the moments where jumping to the newest turn is the point rather than
 * an interruption: the local echo of a message you just sent, and switching the panel to another box.
 *
 * `options.units` are the transcript's units when the caller has them already (a streaming reply, whose earlier
 * turns are not read again), `options.replyFrom` the first unit of a reply still under way, and `options.continues` says this render follows another of the same reply. A
 * continuing render never looks at the transcript's text: comparing it would cost its whole length.
 */
function renderChatMessages(messages, markdown, options) {
        if (!messages) return;
        const forceBottom = !!(options && options.forceBottom);
        const text = markdown || "";
        const continues = !!options?.continues;
        if (!continues && !forceBottom && messages.__chatMarkdown === text) return;

        // A new streamed chunk can arrive before the previous chunk's images have loaded.
        // Carry the intended position forward instead of recording a temporarily clamped offset.
        const pending = messages.__chatScrollRestore;
        const restore = {
                stick: forceBottom || (pending ? pending.stick : chatPinnedToBottom(messages)),
                top: pending ? pending.top : messages.scrollTop
        };
        messages.__chatScrollRestore = restore;
        if (!messages.__chatRoundStates) {
                // A round (a folded run of tool activity) stays as the reader left it: the whole thread is
                // re-rendered on every streamed update, which would otherwise close it again.
                messages.__chatRoundStates = new Map();
                messages.addEventListener("click", event => {
                        const summary = event.target.closest?.(".ai-chat-round > summary");
                        if (!summary || !messages.contains(summary)) return;
                        const round = summary.parentElement;
                        messages.__chatRoundStates.set(round.dataset.aiRound, !round.open);
                }, true);
        }
        if (!messages.__chatScrollInputBound) {
                const cancelRestore = () => { messages.__chatScrollRestore = null; };
                for (const event of ["wheel", "touchstart", "pointerdown", "keydown"]) {
                        messages.addEventListener(event, cancelRestore, {passive: true});
                }
                messages.__chatScrollInputBound = true;
        }

        // Round numbers belong to one transcript: another box's chat, or a cleared one, starts afresh.
        const previous = messages.__chatMarkdown;
        if (!continues && previous != null && previous.slice(0, 256) !== text.slice(0, 256)) {
                messages.__chatRoundStates?.clear();
                // Nor do its units: a matching round in another chat must not carry over this one's fold.
                messages.__chatUnits = null;
        }
        const fresh = renderChatUnits(messages, options?.units || aiChatHistoryToUnits(text), !!options?.units);
        messages.__chatMarkdown = text;
        const replyFrom = options?.replyFrom ?? Infinity;
        messages.__chatUnits.forEach((unit, index) => unit.node.classList.toggle("ai-chat-replying", index >= replyFrom));
        // Only the units that changed are new DOM; everything older keeps its highlighting, fence previews,
        // typeset math, loaded images and fold state, so a streamed chunk costs the size of the tail.
        const images = [];
        let pendingFenceRenders = 0;
        const onRenderLayout = (event) => {
                if (event === "settled") pendingFenceRenders--;
                finish();
        };
        for (const {node, dimensions, unwrap} of fresh) {
                restoreRoundStates(messages, node);
                // Phase-lock the live-status shimmer to the document clock; a burst of tool updates would
                // otherwise restart the sweep on every render and it would never get across the text.
                node.querySelectorAll(".ai-chat-shimmer").forEach(el => {
                        el.getAnimations().forEach(animation => { animation.startTime = 0; });
                });
                decorateAfieldLinks(node);
                applyCodeHighlight(node);
                pendingFenceRenders += renderAiChatFences(node, onRenderLayout);
                pendingFenceRenders += typesetAiChatMath(node, onRenderLayout);
                node.querySelectorAll("img").forEach(img => {
                        // Keep known image aspect ratios through replacement, avoiding collapsed screenshots.
                        const size = dimensions.get(img.getAttribute("src"));
                        if (size && !img.hasAttribute("width") && !img.hasAttribute("height")) {
                                img.width = size.width;
                                img.height = size.height;
                        }
                        images.push(img);
                });
                if (unwrap) node.replaceWith(...node.childNodes);
        }
        const settle = () => {
                // Old image callbacks cannot override a newer render or the reader's own gesture.
                if (messages.__chatScrollRestore !== restore) return;
                messages.scrollTop = restore.stick ? messages.scrollHeight : restore.top;
        };
        const finish = () => {
                settle();
                if (images.every(img => img.complete) && pendingFenceRenders === 0 && messages.__chatScrollRestore === restore) {
                        messages.__chatScrollRestore = null;
                }
        };
        settle();
        images.forEach(img => {
                if (img.complete) return;
                img.addEventListener("load", finish, {once: true});
                img.addEventListener("error", finish, {once: true});
        });
        requestAnimationFrame(finish);
        if (restore.stick) keepChatAtBottom(messages, forceBottom);
}

/**
 * Units off screen have estimated heights (content-visibility), which become real as they render near the
 * viewport, so one `scrollTop = scrollHeight` lands short of the bottom and a message you just sent stays
 * out of sight. For a moment after a render that sticks, re-pin whenever the thread's height changes,
 * until the reader scrolls themself.
 */
function keepChatAtBottom(messages, force) {
        const thread = messages.__chatThread;
        if (!thread || typeof ResizeObserver === "undefined") return;
        clearTimeout(messages.__chatStickTimer);
        messages.__chatStickForce = force || messages.__chatStickForce;
        if (!messages.__chatStickObserver) {
                const stop = () => {
                        messages.__chatStickObserver?.disconnect();
                        messages.__chatStickObserver = null;
                        messages.__chatStickForce = false;
                };
                messages.__chatStickStop = stop;
                messages.__chatStickObserver = new ResizeObserver(() => {
                        messages.scrollTop = messages.scrollHeight;
                        messages.__chatStickTop = messages.scrollTop;
                });
                messages.__chatStickObserver.observe(thread);
                // Any scroll that is not our own pin (wheel, keys, scrollbar, script) hands control back.
                const onScroll = () => {
                        if (!messages.__chatStickObserver) return messages.removeEventListener("scroll", onScroll);
                        if (Math.abs(messages.scrollTop - messages.__chatStickTop) > 4 && !chatPinnedToBottom(messages)) stop();
                };
                messages.addEventListener("scroll", onScroll, {passive: true});
        }
        messages.scrollTop = messages.scrollHeight;
        messages.__chatStickTop = messages.scrollTop;
        messages.__chatStickTimer = setTimeout(() => messages.__chatStickStop?.(), messages.__chatStickForce ? 1500 : 600);
}

// Past this a turn is rebuilt whole: comparing its blocks would copy the images inlined in them.
const CHAT_PATCH_LIMIT = 500_000;

/**
 * An ordinary turn's Markdown body as separate blocks (paragraphs, fences, tables), each with the HTML it was
 * built from, and the HTML of the turn around them; null for a unit of any other shape. Read before the turn is
 * decorated: highlighting and previews change a block's HTML, not what it was built from.
 */
function chatTurnBlocks(root) {
        const turn = root.childNodes.length === 1 ? root.firstElementChild : null;
        const body = turn?.classList.contains("ai-chat-turn") ? turn.querySelector(":scope > .ai-chat-markdown") : null;
        if (!body) return null;
        const nodes = [...body.childNodes];
        const parts = nodes.map(node => node.outerHTML ?? `#${node.nodeValue}`);
        const around = turn.cloneNode(false).outerHTML
                + [...turn.childNodes].map(node => node === body ? "" : node.outerHTML ?? node.nodeValue).join("");
        return {body, nodes, parts, around};
}

/**
 * Show [html] in [unit]'s element by replacing its blocks from the first that differs, so a growing reply costs
 * its last paragraph and everything above keeps its highlighting, previews and selection. Returns the new unit,
 * or null when it must be rebuilt. The new blocks come back in a wrapper, for the caller to decorate and unwrap.
 */
function patchChatUnit(unit, html) {
        if (!unit?.blocks || html.length > CHAT_PATCH_LIMIT) return null;
        const old = unit.blocks;
        const template = document.createElement("template");
        template.innerHTML = html;
        const next = chatTurnBlocks(template.content);
        if (!next || next.around !== old.around) return null;
        let kept = 0;
        while (kept < old.parts.length && kept < next.parts.length && old.parts[kept] === next.parts[kept]
                && old.nodes[kept].parentNode === old.body) kept++;
        const wrapper = document.createElement("div");
        const removed = document.createElement("div");
        const last = kept ? old.nodes[kept - 1] : null;
        while (last ? last.nextSibling : old.body.firstChild) removed.append(last ? last.nextSibling : old.body.firstChild);
        wrapper.append(...next.nodes.slice(kept));
        old.body.append(wrapper);
        const blocks = {body: old.body, nodes: [...old.nodes.slice(0, kept), ...next.nodes.slice(kept)], parts: next.parts, around: old.around};
        return {unit: {html, node: unit.node, blocks}, wrapper, removed};
}

/**
 * Bring the thread's units in line with [units] (aiChatHistoryToUnits), reusing every unit whose HTML is
 * unchanged and building only the rest. Returns the new units, each with the image sizes of the unit it
 * replaced, for the caller to decorate. `messages.__chatUnits = null` forces a full rebuild. While a reply
 * streams ([live]) a turn that grew is patched in place (patchChatUnit).
 */
function renderChatUnits(messages, units, live = false) {
        let thread = messages.__chatThread;
        if (units.length === 0) {
                messages.innerHTML = "";
                messages.__chatThread = null;
                messages.__chatUnits = [];
                return [];
        }
        if (!thread || thread.parentNode !== messages || !messages.__chatUnits) {
                messages.innerHTML = "";
                thread = document.createElement("div");
                thread.className = "ai-chat-thread";
                messages.appendChild(thread);
                messages.__chatThread = thread;
                messages.__chatUnits = [];
        }
        // Old units by HTML, so a unit that only moved (a queued message dropped above it) is kept too.
        const byHtml = new Map();
        for (const unit of messages.__chatUnits) {
                const list = byHtml.get(unit.html);
                if (list) list.push(unit); else byHtml.set(unit.html, [unit]);
        }
        const next = units.map(html => {
                const kept = byHtml.get(html)?.shift();
                return kept || {html, node: null};
        });
        const leftover = new Set([...byHtml.values()].flat());
        const leftoverDimensions = new Map();
        const noteDimensions = root => root.querySelectorAll("img").forEach(img => {
                        const width = img.naturalWidth || Number(img.getAttribute("width"));
                        const height = img.naturalHeight || Number(img.getAttribute("height"));
                        if (width > 0 && height > 0) leftoverDimensions.set(img.getAttribute("src"), {width, height});
                });
        const fresh = [];
        if (live) next.forEach((unit, index) => {
                const old = messages.__chatUnits[index];
                const patch = !unit.node && leftover.has(old) ? patchChatUnit(old, unit.html) : null;
                if (!patch) return;
                leftover.delete(old);
                noteDimensions(patch.removed);
                next[index] = patch.unit;
                fresh.push({node: patch.wrapper, dimensions: leftoverDimensions, unwrap: true});
        });
        for (const unit of leftover) {
                noteDimensions(unit.node);
                unit.node.remove();
        }
        let cursor = thread.firstChild;
        for (const unit of next) {
                if (!unit.node) {
                        unit.node = document.createElement("div");
                        unit.node.className = "ai-chat-unit";
                        unit.node.innerHTML = unit.html;
                        if (live && unit.html.length <= CHAT_PATCH_LIMIT) unit.blocks = chatTurnBlocks(unit.node);
                        fresh.push({node: unit.node, dimensions: leftoverDimensions});
                }
                if (unit.node === cursor) cursor = cursor.nextSibling;
                else thread.insertBefore(unit.node, cursor);
        }
        messages.__chatUnits = next;
        return fresh;
}

function restoreRoundStates(messages, root = messages) {
        const states = messages.__chatRoundStates;
        if (!states || states.size === 0) return;
        root.querySelectorAll(".ai-chat-round[data-ai-round]").forEach(round => {
                const open = states.get(round.dataset.aiRound);
                if (open !== undefined) round.open = open;
        });
}

// Fetch on panel creation, without replacing a newer streamed/local turn or another box's chat.
function restoreAiChat(container, uid) {
        const before = container.__aiChatHistory || "";
        const epoch = container.__aiChatEpoch = (container.__aiChatEpoch || 0) + 1;
        sendWithReply("ai-chat-history", {uid}, `ai-chat-load-${uid}-${Date.now()}-${Math.random()}`, (_message, response) => {
                if (container.__aiChatEpoch !== epoch || container.__aiChat?.uid !== uid) return "remove";
                if ((container.__aiChatHistory || "") !== before || response?.uid !== uid) return "remove";
                if (typeof response.history === "string") aiChatUpdate(container, uid, response.history, response.live);
                return "remove";
        });
}

function ensureAiChat(container, uid, property) {
        if (container.__aiChat) {
                const existing = container.__aiChat;
                if (existing.root && container.contains(existing.root)) {
                        const changedBox = existing.uid !== uid;
                        existing.uid = uid;
                        existing.property = property || existing.property;
                        existing.root.dataset.uid = uid || existing.root.dataset.uid || "";
                        existing.root.dataset.property = existing.property || "code";
                        if (changedBox) {
                                existing.stateBrowser?.reset();
                                existing.garden?.reset();
                                container.__aiChatHistory = controllerChatHistory.get(uid) || "";
                                renderChatMessages(existing.messages, container.__aiChatHistory);
                                restoreAiChat(container, uid);
                        }
                        if (!changedBox) existing.stateBrowser?.refreshAvailability();
                        return existing;
                }
        }

        const root = document.createElement("div");
        root.className = "ai-chat-window";
        root.dataset.uid = uid;
        root.dataset.property = property || "code";

        const messages = document.createElement("div");
        messages.className = "ai-chat-messages";
        messages.addEventListener("click", (event) => {
                const target = event.target;
                if (!(target instanceof HTMLElement)) return;
                const turnAction = target.closest(".ai-chat-turn-action");
                if (turnAction) {
                        const turn = turnAction.closest("[data-ai-turn]");
                        if (!turn) return;
                        event.preventDefault();
                        event.stopPropagation();
                        rewindConversation(Number(turn.dataset.aiTurn), turn.dataset.aiText || "", turnAction.dataset.aiAction === "edit");
                        return;
                }
                const answer = target.closest(".ai-chat-question-choice");
                if (answer) {
                        event.preventDefault();
                        event.stopPropagation();
                        if (answer.disabled) return;
                        // The agent's question is answered by the person's next message: send the choice as one.
                        textarea.value = answer.dataset.aiAnswer || answer.textContent || "";
                        submitPrompt();
                        return;
                }
                const button = target.closest(".ai-chat-copy");
                if (!button) return;
                const block = button.closest(".ai-chat-code-block");
                if (!block) return;
                const code = block.querySelector("code");
                if (!code) return;
                const text = code.textContent || "";
                if (navigator.clipboard && navigator.clipboard.writeText) {
                        navigator.clipboard.writeText(text).then(() => {
                                if (typeof window.notify === "function") {
                                        window.notify("Copied to clipboard", "clipboard");
                                }
                        });
                } else {
                        const textarea = document.createElement("textarea");
                        textarea.value = text;
                        document.body.appendChild(textarea);
                        textarea.select();
                        document.execCommand("copy");
                        textarea.remove();
                        if (typeof window.notify === "function") {
                                window.notify("Copied to clipboard", "clipboard");
                        }
                }
        });

        const inputWrap = document.createElement("div");
        inputWrap.className = "ai-chat-input";

        const preview = document.createElement("div");
        preview.className = "ai-chat-preview";
        preview.style.display = "none";
        preview.style.gap = "8px";
        preview.style.flexWrap = "wrap";
        preview.style.marginBottom = "6px";
        preview.style.alignItems = "center";

        const textarea = document.createElement("textarea");
        textarea.rows = 4;
        textarea.placeholder = "Ask about this box...";
        textarea.spellcheck = true;

        const sendButton = document.createElement("button");
        sendButton.textContent = "Send";
        sendButton.style.display = "none";

        function sendAiChat(payload) {
                send("ai-assist", payload);
        }

        const runControls = document.createElement("div");
        runControls.className = "ai-chat-run-controls";
        const actionsButton = document.createElement("button");
        actionsButton.type = "button";
        actionsButton.className = "ai-chat-actions-toggle";
        actionsButton.setAttribute("aria-label", "Chat actions");
        actionsButton.setAttribute("aria-haspopup", "menu");
        actionsButton.setAttribute("aria-expanded", "false");
        actionsButton.title = "Chat actions";
        actionsButton.innerHTML = '<svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.2" aria-hidden="true"><path d="M3 4h10M3 8h10M3 12h10"/></svg>';
        const actionsMenu = document.createElement("div");
        actionsMenu.className = "ai-chat-actions-menu field-control-popup";
        actionsMenu.setAttribute("popover", "auto");
        actionsMenu.setAttribute("role", "menu");
        actionsMenu.setAttribute("aria-label", "Chat actions");
        runControls.append(actionsButton, actionsMenu);
        function closeActions() { actionsMenu.hidePopover(); }
        function positionActions() {
                if (!actionsMenu.matches(":popover-open")) return;
                if (!actionsButton.isConnected) { closeActions(); return; }
                const anchor = actionsButton.getBoundingClientRect();
                const width = actionsMenu.getBoundingClientRect().width;
                actionsMenu.style.left = Math.max(8, Math.min(anchor.right - width, innerWidth - width - 8)) + "px";
                actionsMenu.style.bottom = Math.max(8, innerHeight - anchor.top + 6) + "px";
                actionsMenu.style.maxHeight = Math.max(40, anchor.top - 16) + "px";
                requestAnimationFrame(positionActions);
        }
        actionsMenu.addEventListener("toggle", event => {
                actionsButton.setAttribute("aria-expanded", String(event.newState === "open"));
        });
        actionsButton.addEventListener("click", () => {
                if (actionsMenu.matches(":popover-open")) { closeActions(); return; }
                actionsMenu.querySelectorAll('[data-send]').forEach(item => {
                        item.disabled = !textarea.value.trim() && attachments.length === 0;
                });
                actionsMenu.showPopover();
                positionActions();
                actionsMenu.querySelector('button:not(:disabled)')?.focus();
        });
        actionsMenu.addEventListener("keydown", event => {
                const items = [...actionsMenu.querySelectorAll('button:not(:disabled)')];
                const index = items.indexOf(document.activeElement);
                if (["ArrowDown", "ArrowUp", "Home", "End", "Escape"].includes(event.key)) {
                        event.preventDefault(); event.stopPropagation();
                        if (event.key === "Escape") { closeActions(); actionsButton.focus(); return; }
                        const next = event.key === "Home" ? 0 : event.key === "End" ? items.length - 1
                                : (index + (event.key === "ArrowDown" ? 1 : -1) + items.length) % items.length;
                        items[next]?.focus();
                }
        });
        function chatAction(label, action, sendDraft = false) {
                const button = document.createElement("button");
                button.type = "button";
                button.setAttribute("role", "menuitem");
                button.textContent = label;
                if (sendDraft) button.dataset.send = "true";
                button.addEventListener("click", () => { closeActions(); action(); });
                actionsMenu.appendChild(button);
        }
        chatAction("Correct this run", () => submitPrompt(), true);
        chatAction("Do next", () => submitPrompt({followUp: true}), true);
        function control(action) {
                const targetUid = chatUid();
                sendWithReply("ai-chat-context", {uid: targetUid, action},
                        `ai-chat-control-${targetUid}-${Date.now()}`, (_message, response) => {
                                if (chatUid() !== targetUid) return "remove";
                                if (response?.markdown) appendLocalChatTurn("ai", response.markdown);
                                const drafts = response?.drafts || [];
                                if (drafts.length) {
                                        textarea.value = [textarea.value, ...drafts.map(d => d.extraPrompt)].filter(Boolean).join("\n\n");
                                        for (const draft of drafts) for (const src of draft.images || []) attachments.push({src});
                                        renderPreview();
                                        textarea.focus();
                                }
                                return "remove";
                        });
        }
        for (const [label, action] of [["Stop", "stop"], ["Recall queued", "recall"], ["Context", "inspect"]]) {
                chatAction(label, () => control(action));
        }
        chatAction("Branches", () => stateBrowser.openConversation());
        chatAction("Open Garden", () => garden.open());

        const attachments = [];
        // Geometry picks quoted from a three.js viewer's Ask AI (`geometry-reference-ask`); each goes out as a
        // GeometryReference header at the top of the next user turn.
        const geometryRefs = [];

        function currentSelectedUid() {
                const selected = window.currentSelectedCode;
                if (selected && selected.length === 1 && selected[0] && typeof selected[0].uid === "string") {
                        return selected[0].uid;
                }
                return "";
        }

        function chatUid() {
                return root.dataset.uid || container.__aiChat?.uid || uid || currentSelectedUid();
        }

        function chatProperty() {
                return root.dataset.property || container.__aiChat?.property || property || window.currentSelectedProperty || "code";
        }

        function attachmentSrc(attachment) {
                if (typeof attachment === "string") return attachment;
                return attachment && typeof attachment.src === "string" ? attachment.src : "";
        }

        function renderMessages(options) {
                renderChatMessages(messages, container.__aiChatHistory || "", options);
        }

        function appendLocalChatTurn(role, markdown) {
                const history = container.__aiChatHistory || "";
                const prefix = history ? history + "\n" : "";
                container.__aiChatHistory = prefix + (role === "you" ? "<<you>>" : "<<ai>>") + "\n" + markdown;
                renderMessages({ forceBottom: true });
        }

        function renderPreview() {
                preview.innerHTML = "";
                if (attachments.length === 0 && geometryRefs.length === 0) {
                        preview.style.display = "none";
                        return;
                }
                preview.style.display = "flex";
                geometryRefs.forEach((ref, idx) => {
                        const chip = geometryReferenceChip(ref);
                        const remove = document.createElement("button");
                        remove.type = "button";
                        remove.className = "ai-chat-geometry-remove";
                        remove.textContent = "×";
                        remove.title = "Do not quote this feature";
                        remove.addEventListener("click", (e) => {
                                e.preventDefault();
                                geometryRefs.splice(idx, 1);
                                renderPreview();
                        });
                        chip.appendChild(remove);
                        preview.appendChild(chip);
                });
                attachments.forEach((attachment, idx) => {
                        const src = attachmentSrc(attachment);
                        if (!src) return;
                        const wrap = document.createElement("div");
                        wrap.className = "ai-chat-thumb";
                        wrap.style.position = "relative";

                        const img = document.createElement("img");
                        img.src = src;
                        img.alt = `attachment ${idx + 1}`;
                        img.style.maxWidth = "72px";
                        img.style.maxHeight = "72px";
                        img.style.borderRadius = "4px";
                        img.style.border = "1px solid rgba(255,255,255,0.25)";
                        img.style.display = "block";

                        const remove = document.createElement("button");
                        remove.textContent = "x";
                        remove.title = "Remove image";
                        remove.style.position = "absolute";
                        remove.style.top = "-6px";
                        remove.style.right = "-6px";
                        remove.style.width = "20px";
                        remove.style.height = "20px";
                        remove.style.borderRadius = "50%";
                        remove.style.border = "none";
                        remove.style.background = "#333";
                        remove.style.color = "#fff";
                        remove.style.cursor = "pointer";
                        remove.addEventListener("click", (e) => {
                                e.preventDefault();
                                attachments.splice(idx, 1);
                                renderPreview();
                        });

                        wrap.appendChild(img);
                        wrap.appendChild(remove);
                        preview.appendChild(wrap);
                });
        }

        function addDataUrlAttachment(src, options = {}) {
                if (typeof src !== "string" || src.length === 0) return;
                attachments.push({
                        src,
                        shownInHistory: !!options.shownInHistory
                });
                renderPreview();
        }

        function addImageAttachment(file) {
                const reader = new FileReader();
                reader.onload = (e) => {
                        const result = e.target?.result;
                        if (typeof result === "string") {
                                addDataUrlAttachment(result);
                        }
                };
                reader.readAsDataURL(file);
        }

        function setCommandBusy(isBusy) {
                textarea.disabled = isBusy;
                textarea.classList.toggle("ai-chat-command-busy", isBusy);
                if (isBusy) {
                        textarea.dataset.previousPlaceholder = textarea.placeholder;
                        textarea.placeholder = "Running command...";
                } else {
                        textarea.placeholder = textarea.dataset.previousPlaceholder || "Ask about this box...";
                        delete textarea.dataset.previousPlaceholder;
                }
        }

        function commandHelpMarkdown() {
                return [
                        "**Commands**",
                        "- `/help` show available commands",
                        "- `/clear` delete this box’s saved conversation and start fresh",
                        "- `/screenshot [window]` capture a Field 4 window and attach it as an image",
                        "- `/context` show what the last AI turn was told besides the conversation, and its size",
                        "- `/branches` list this conversation's branches (made by rewinding or editing a message); `/branch <#>` switch to one. **Branches** in the ☰ menu draws them",
                        "- `/stop-waiting` stop waiting for the builds the agent's last turn awaited (the builds keep running)",
                        "- `/box \"box name\"/property` reference a box property in the conversation",
                        "- `/autocomplete [on|off]` grey suggestions as you type (Tab takes one, → its next word, Esc drops it)",
                        "",
                        "`[window]` can be a 1-based window number or part of a window title. Quotes around box names are optional when the name/property split is unambiguous."
                ].join("\n");
        }

        // Rewind (or edit and resend) to before user turn `ordinal`. The server keeps everything after it as a
        // branch (AiSessionTree), rebuilds the provider thread and agent memory from the new head, and says what
        // of the document the abandoned turns changed; undoing that is a second, explicit question.
        function rewindConversation(ordinal, expectedText, edit) {
                if (!Number.isInteger(ordinal) || ordinal < 0) return;
                const question = edit
                        ? "Edit this message and send it again? The conversation from here on is kept as a branch: see Branches in the ☰ menu."
                        : "Rewind to before this message? The conversation from here on is kept as a branch: see Branches in the ☰ menu.";
                if (!window.confirm(question)) return;
                const targetUid = chatUid();
                setCommandBusy(true);
                sendWithReply("ai-chat-history", {uid: targetUid, rewindTo: ordinal, expectedText},
                        `ai-chat-rewind-${targetUid}-${Date.now()}`, (_message, response) => {
                                setCommandBusy(false);
                                if (response?.error) {
                                        window.notify?.(response.error, "AI4");
                                        return "remove";
                                }
                                if (chatUid() !== targetUid) return "remove";
                                aiChatUpdate(container, targetUid, response?.history || "");
                                // A branch state that changed outside the conversation, and what was done about it.
                                if (response?.message) appendLocalChatTurn("ai", response.message);
                                if (edit && response?.userText) {
                                        textarea.value = response.userText;
                                        textarea.focus();
                                }
                                const edits = response?.undoableEdits || 0;
                                const boxes = response?.undoableBoxes || 0;
                                const turns = Array.isArray(response?.abandonedTurns) ? response.abandonedTurns : [];
                                if ((edits > 0 || boxes > 0) && turns.length > 0) {
                                        const parts = [];
                                        if (edits > 0) parts.push(`${edits} document edit${edits === 1 ? "" : "s"}`);
                                        if (boxes > 0) parts.push(`${boxes} new box${boxes === 1 ? "" : "es"}`);
                                        const undo = window.confirm(`The rewound turns made ${parts.join(" and ")}. Undo those too? ` +
                                                "Anything changed since is left alone.");
                                        if (undo) {
                                                sendWithReply("ai-chat-rewind-world", {uid: targetUid, turns},
                                                        `ai-chat-rewind-world-${targetUid}-${Date.now()}`, (_m, result) => {
                                                                appendLocalChatTurn("ai", result?.message || "Undo finished.");
                                                                return "remove";
                                                        });
                                        }
                                }
                                return "remove";
                        });
        }

        function captureScreenshotCommand(target) {
                const request = {
                        uid: chatUid(),
                        target: target || ""
                };
                const callbackName = `ai-chat-screenshot-${Date.now()}-${Math.floor(Math.random() * 1000000)}`;
                setCommandBusy(true);
                appendLocalChatTurn("you", target ? `/screenshot ${target}` : "/screenshot");
                appendLocalChatTurn("ai", "_Capturing screenshot..._");
                let completed = false;
                const timeout = window.setTimeout(() => {
                        if (completed) return;
                        completed = true;
                        setCommandBusy(false);
                        const historyBeforeCaptureStatus = container.__aiChatHistory || "";
                        container.__aiChatHistory = historyBeforeCaptureStatus
                                .replace(/\n?<<ai>>\n_Capturing screenshot\.\.\._\s*$/m, "");
                        appendLocalChatTurn("ai", "_Screenshot capture timed out._");
                        textarea.focus();
                }, 20000);
                sendWithReply("ai-chat-screenshot", request, callbackName, (_message, response) => {
                        if (completed) return;
                        completed = true;
                        window.clearTimeout(timeout);
                        setCommandBusy(false);
                        const historyBeforeCaptureStatus = container.__aiChatHistory || "";
                        container.__aiChatHistory = historyBeforeCaptureStatus
                                .replace(/\n?<<ai>>\n_Capturing screenshot\.\.\._\s*$/m, "");
                        if (response && response.success && typeof response.dataUrl === "string" && response.dataUrl.length > 0) {
                                const title = response.title ? ` from ${response.title}` : "";
                                const caption = response.message || `Captured screenshot${title}`;
                                appendLocalChatTurn(
                                        "ai",
                                        `_${caption}_\n\n![screenshot${title}](${response.dataUrl})`
                                );
                                addDataUrlAttachment(response.dataUrl, {shownInHistory: true});
                                if (typeof window.notify === "function") {
                                        window.notify(response.message || "Attached screenshot", "AI4");
                                }
                                textarea.focus();
                                return;
                        }
                        const message = response?.message || "Screenshot failed";
                        appendLocalChatTurn("ai", `_${message}_`);
                        textarea.focus();
                });
        }

        function handleSlashCommand(rawText) {
                const match = rawText.match(/^\/([?]|[A-Za-z][\w-]*)(?:\s+([\s\S]*))?$/);
                if (!match) return false;
                const command = match[1].toLowerCase();
                const rest = (match[2] || "").trim();

                if (command === "help" || command === "?") {
                        textarea.value = "";
                        appendLocalChatTurn("ai", commandHelpMarkdown());
                        const helpUid = chatUid();
                        sendWithReply("ai-chat-command", {uid: helpUid, name: "__help"}, `ai-chat-help-${helpUid}-${Date.now()}`, (_m, response) => {
                                if (response?.known && response.markdown && chatUid() === helpUid) appendLocalChatTurn("ai", response.markdown);
                                return "remove";
                        });
                        return true;
                }

                if (command === "clear") {
                        textarea.value = "";
                        const targetUid = chatUid();
                        setCommandBusy(true);
                        sendWithReply("ai-chat-history", {uid: targetUid, clear: true},
                                `ai-chat-clear-${targetUid}-${Date.now()}`, (_message, response) => {
                                        setCommandBusy(false);
                                        if (response?.error) {
                                                window.notify?.(response.error, "AI4");
                                                return "remove";
                                        }
                                        if (chatUid() !== targetUid) return "remove";
                                        aiChatUpdate(container, targetUid, response?.history || "");
                                        attachments.length = 0;
                                        renderPreview();
                                        return "remove";
                                });
                        return true;
                }

                if (command === "screenshot" || command === "shot") {
                        textarea.value = "";
                        captureScreenshotCommand(rest);
                        return true;
                }

                if (command === "branches" || command === "branch") {
                        textarea.value = "";
                        const targetUid = chatUid();
                        const index = command === "branch" ? Number.parseInt(rest, 10) : NaN;
                        if (command === "branch" && !Number.isInteger(index)) {
                                appendLocalChatTurn("ai", "_Usage: `/branch <#>`, with a number from `/branches`._");
                                return true;
                        }
                        const payload = command === "branches" ? {uid: targetUid, listBranches: true} : {uid: targetUid, switchTo: index};
                        sendWithReply("ai-chat-history", payload, `ai-chat-branches-${targetUid}-${Date.now()}`, (_message, response) => {
                                if (chatUid() !== targetUid) return "remove";
                                if (response?.error) {
                                        appendLocalChatTurn("ai", `_${response.error}_`);
                                        return "remove";
                                }
                                if (command === "branch") aiChatUpdate(container, targetUid, response?.history || "");
                                if (response?.message) appendLocalChatTurn("ai", response.message);
                                return "remove";
                        });
                        return true;
                }

                if (command === "context") {
                        textarea.value = "";
                        const targetUid = chatUid();
                        // Shown locally like /help: never saved, so never fed back to the model.
                        sendWithReply("ai-chat-context", {uid: targetUid, action: rest ? `snapshot:${rest.trim()}` : "inspect"},
                                `ai-chat-context-${targetUid}-${Date.now()}`, (_message, response) => {
                                        if (chatUid() === targetUid) appendLocalChatTurn("ai", response?.markdown || "_No context report._");
                                        return "remove";
                                });
                        return true;
                }

                if (command === "stop-waiting") {
                        textarea.value = "";
                        const targetUid = chatUid();
                        // The server ends the wait (StudyBuildAwaits) and returns the transcript with its waiting row closed.
                        sendWithReply("ai-chat-history", {uid: targetUid, stopWaiting: true},
                                `ai-chat-stop-waiting-${targetUid}-${Date.now()}`, (_message, response) => {
                                        if (chatUid() !== targetUid) return "remove";
                                        if (typeof response?.history === "string") aiChatUpdate(container, targetUid, response.history);
                                        if (response?.message) appendLocalChatTurn("ai", response.message);
                                        return "remove";
                                });
                        return true;
                }

                if (command === "autocomplete") {
                        textarea.value = "";
                        const choice = rest.toLowerCase();
                        if (choice === "on" || choice === "off") setChatAutocomplete(choice === "on");
                        else if (choice) {
                                appendLocalChatTurn("ai", "_Usage: `/autocomplete on` or `/autocomplete off`._");
                                return true;
                        }
                        appendLocalChatTurn("ai", `_Autocomplete is ${chatAutocompleteState()}. Suggestions come from the fast model after a pause in typing; Tab takes one, → its next word, Esc drops it._`);
                        return true;
                }

                if (command === "box") {
                        return false;
                }

                textarea.value = "";
                // Not built in: this document's agent extensions may define it (agentExtension { command(...) }).
                const commandUid = chatUid();
                sendWithReply("ai-chat-command", {uid: commandUid, name: command, args: rest},
                        `ai-chat-command-${commandUid}-${Date.now()}`, (_m, response) => {
                                if (chatUid() !== commandUid) return "remove";
                                appendLocalChatTurn("ai", response?.known
                                        ? (response.markdown || "_(no output)_")
                                        : `_Unknown command: /${command}. Type \`/help\` for available commands._`);
                                return "remove";
                        });
                return true;
        }

        function submitPrompt(options = {}) {
                const typed = textarea.value.trim();
                if (!typed && attachments.length === 0 && geometryRefs.length === 0) return;
                autocomplete.clear();
                if (typed.startsWith("/")) {
                        if (handleSlashCommand(typed)) return;
                }
                textarea.value = "";
                const text = [...geometryRefs.map((ref) => ref.header), typed].filter((part) => part).join("\n");
                geometryRefs.length = 0;
                const history = container.__aiChatHistory || "";
                const nextHistory = history ? history + "\n" : "";
                const imageMarkdown = attachments
                        .filter((attachment) => !attachment?.shownInHistory)
                        .map((attachment, idx) => `![image ${idx + 1}](${attachmentSrc(attachment)})`)
                        .filter((line) => !line.endsWith("]()"))
                        .join("\n");
                const withImages = imageMarkdown
                        ? [text, imageMarkdown].filter((part) => part && part.length > 0).join("\n")
                        : text;
                if (withImages.length > 0) {
                        container.__aiChatHistory = nextHistory + "<<you>>\n" + withImages;
                        renderMessages({ forceBottom: true });
                }
                const images = attachments.map(attachmentSrc).filter((src) => src.length > 0);
                const payload = buildAiChatPayload(chatUid(), chatProperty(), text, images);
                if (options.dictated) payload.dictated = true;
                // While this box's turn runs, the server gives the message to that turn instead of refusing it.
                payload.queueIfBusy = true;
                payload.delivery = options.followUp ? "follow-up" : "steer";
                noteAiChatUsed(container);
                sendAiChat(payload);
                attachments.length = 0;
                renderPreview();
        }

        textarea.addEventListener("keydown", (event) => {
            if (event.key === "Enter" && !event.shiftKey) {
                    event.preventDefault();
                    submitPrompt({followUp: event.altKey});
            }
        });
        sendButton.addEventListener("click", () => submitPrompt());
        textarea.addEventListener("focus", () => noteAiChatUsed(container));

        // Push-to-talk: hold to record, release to transcribe into this chat (`voiceInput.js`).
        const micButton = document.createElement("button");
        micButton.className = "ai-chat-mic";
        micButton.type = "button";
        micButton.title = `Hold to talk (or hold ${window.fieldVoice?.hotkeyLabel || "the push-to-talk key"} anywhere)`;
        micButton.setAttribute("aria-label", "Push to talk");
        // Line-drawn like the layers panel's eye: capsule, cradle, stem, 1.3 stroke in currentColor.
        micButton.innerHTML = '<svg width="12" height="18" viewBox="0 0 12 18" xmlns="http://www.w3.org/2000/svg" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linecap="round"><rect class="ai-chat-mic-capsule" x="3.5" y="1" width="5" height="9.5" rx="2.5"/><path d="M1 8.5a5 5 0 0 0 10 0"/><path d="M6 13.5V17M3.5 17h5"/></svg>';
        micButton.addEventListener("pointerdown", (event) => {
                event.preventDefault();
                micButton.setPointerCapture?.(event.pointerId);
                window.fieldVoice?.start(container);
        });
        const micUp = () => window.fieldVoice?.stop();
        micButton.addEventListener("pointerup", micUp);
        micButton.addEventListener("pointercancel", () => window.fieldVoice?.cancel());

        textarea.addEventListener("paste", (event) => {
                const items = event.clipboardData?.items;
                if (!items || items.length === 0) return;
                let handled = false;
                for (let i = 0; i < items.length; i++) {
                        const item = items[i];
                        if (item && item.type && item.type.startsWith("image/")) {
                                const file = item.getAsFile();
                                if (file) {
                                        addImageAttachment(file);
                                        handled = true;
                                }
                        }
                }
                if (handled) {
                        event.preventDefault();
                        return;
                }
                // A pasted Copy reference record becomes the same chip Ask AI makes.
                const ref = geometryReferenceFromRecord(event.clipboardData?.getData("text/plain"));
                if (ref) {
                        event.preventDefault();
                        container.__aiChat?.addGeometryReference(ref);
                }
        });

        inputWrap.appendChild(preview);
        const entry = document.createElement("div");
        entry.className = "ai-chat-entry";
        entry.append(textarea, runControls);
        inputWrap.appendChild(entry);
        inputWrap.appendChild(micButton);
        inputWrap.appendChild(sendButton);
        const autocomplete = mountChatAutocomplete(entry, textarea, {chatUid, chatProperty});

        const stateBrowser = mountStateTreeBrowser(root, {
                chatUid,
                request: payload => new Promise((resolve, reject) => {
                        const timeout = setTimeout(() => reject(new Error("State history request timed out. Refresh to retry.")), 15000);
                        sendWithReply("ai-state-tree", payload, `ai-state-tree-${Date.now()}-${Math.random()}`, (_m, reply) => {
                                clearTimeout(timeout); resolve(reply); return "remove";
                        });
                }),
                // The same move `/branch` makes, by state id. Resolves once the panel shows the chosen conversation.
                continueFrom: state => new Promise((resolve, reject) => {
                        const targetUid = chatUid();
                        const timeout = setTimeout(() => reject(new Error("Switching timed out. Refresh to see which state is current.")), 15000);
                        sendWithReply("ai-chat-history", {uid: targetUid, switchToState: state}, `ai-chat-continue-${targetUid}-${Date.now()}`, (_m, reply) => {
                                clearTimeout(timeout);
                                if (reply?.error) { reject(new Error(reply.error)); return "remove"; }
                                if (chatUid() === targetUid) {
                                        aiChatUpdate(container, targetUid, reply?.history || "");
                                        if (reply?.message) appendLocalChatTurn("ai", reply.message);
                                }
                                resolve(); return "remove";
                        });
                }),
                insertReference: text => {
                        textarea.value += (textarea.value ? "\n\n" : "") + text;
                        textarea.dispatchEvent(new Event("input", {bubbles: true}));
                        textarea.focus();
                }
        });
        const garden = mountConversationGarden(root, {
                chatUid, chatProperty, externalToggle: true,
                markdown: aiChatMarkdownToHtml,
                decorate: node => { decorateAfieldLinks(node); applyCodeHighlight(node); renderAiChatFences(node); typesetAiChatMath(node); },
                openBox: (uid, property) => {
                        selectBoxByUidFromOutput(uid, property);
                },
                request: payload => new Promise((resolve, reject) => {
                        const timeout = setTimeout(() => reject(new Error("Garden request timed out. Refresh before retrying.")), 30000);
                        sendWithReply("ai-garden", payload, `ai-garden-${Date.now()}-${Math.random()}`, (_m, reply) => {
                                clearTimeout(timeout); resolve(reply); return "remove";
                        });
                })
        });
        mountLocalAiFeedback(root);
        root.appendChild(messages);
        root.appendChild(inputWrap);
        container.innerHTML = "";
        container.appendChild(root);

        container.__aiChat = {root, messages, textarea, preview, attachments, uid, property: property || "code", micButton, stateBrowser, garden, submit: submitPrompt,
                addGeometryReference(ref) {
                        if (!ref?.header || geometryRefs.some((r) => r.header === ref.header)) return;
                        geometryRefs.push(ref);
                        renderPreview();
                        textarea.focus();
                }};
        for (const ref of takePendingGeometryReferences(uid)) container.__aiChat.addGeometryReference(ref);
        restoreAiChat(container, uid);
        return container.__aiChat;
}

function applyCodeHighlight(container) {
        if (!container) return;
        const blocks = container.querySelectorAll("pre code");
        blocks.forEach((block) => highlightCodeBlock(block));
        // Inline `code` carries no fence language, so it is read as the language of the property the
        // chat is about. Only plain-text spans: anything already holding markup (a link) is left alone.
        const inlineLanguage = aiChatInlineCodeLanguage(container);
        container.querySelectorAll(".ai-chat-markdown code").forEach((code) => {
                if (code.closest("pre") || code.childElementCount > 0) return;
                highlightInlineCode(code, inlineLanguage);
        });
}

function aiChatInlineCodeLanguage(element) {
        for (let node = element; node; node = node.parentElement) {
                const property = node.__aiChat?.property;
                if (property) return SHADER_CHAT_PROPERTIES.has(property) ? "glsl" : "kotlin";
        }
        return "kotlin";
}

const SHADER_CHAT_PROPERTIES = new Set(["fragment", "vertex", "compute", "task", "mesh", "geometry"]);

function highlightInlineCode(code, language) {
        const text = code.textContent || "";
        if (!text.trim()) return;
        code.classList.add("ai-chat-inline-code");
        if (language === "glsl") {
                code.innerHTML = highlightGlslCode(text);
                return;
        }
        if (!window.hljs || typeof window.hljs.highlight !== "function") return;
        if (window.hljs.getLanguage && !window.hljs.getLanguage(language)) return;
        try {
                code.innerHTML = window.hljs.highlight(text, { language, ignoreIllegals: true }).value;
        } catch (_) {
        }
}

function normalizeCodeFenceLanguage(language) {
        const raw = String(language || "").trim().toLowerCase().replace(/^language-/, "");
        if (!raw) return "";
        const aliases = {
                kt: "kotlin",
                kts: "kotlin",
                glsl: "glsl",
                frag: "glsl",
                fragment: "glsl",
                vert: "glsl",
                vertex: "glsl",
                comp: "glsl",
                compute: "glsl",
                shader: "glsl",
                js: "javascript",
                ts: "typescript",
                sh: "bash",
                shell: "bash"
        };
        return aliases[raw] || raw;
}

function escapeCodeHtml(value) {
        return String(value ?? "")
                .replace(/&/g, "&amp;")
                .replace(/</g, "&lt;")
                .replace(/>/g, "&gt;")
                .replace(/"/g, "&quot;")
                .replace(/'/g, "&#39;");
}

const GLSL_KEYWORDS = new Set([
        "attribute", "break", "buffer", "case", "centroid", "coherent", "const", "continue", "default",
        "discard", "do", "else", "flat", "for", "highp", "if", "in", "inout", "invariant", "layout",
        "lowp", "mediump", "noperspective", "out", "patch", "precision", "readonly", "restrict",
        "return", "sample", "shared", "smooth", "struct", "subroutine", "switch", "uniform", "varying",
        "volatile", "while", "writeonly"
]);

const GLSL_TYPES = new Set([
        "void", "bool", "int", "uint", "float", "double",
        "vec2", "vec3", "vec4", "ivec2", "ivec3", "ivec4", "uvec2", "uvec3", "uvec4", "bvec2", "bvec3", "bvec4",
        "dvec2", "dvec3", "dvec4", "mat2", "mat3", "mat4", "mat2x2", "mat2x3", "mat2x4", "mat3x2", "mat3x3",
        "mat3x4", "mat4x2", "mat4x3", "mat4x4", "dmat2", "dmat3", "dmat4", "sampler1D", "sampler2D",
        "sampler3D", "samplerCube", "sampler2DArray", "samplerCubeArray", "isampler2D", "usampler2D",
        "image1D", "image2D", "image3D", "imageCube", "atomic_uint"
]);

const GLSL_LITERALS = new Set(["true", "false"]);

const GLSL_BUILTINS = new Set([
        "abs", "acos", "all", "any", "asin", "atan", "ceil", "clamp", "cos", "cross", "degrees", "determinant",
        "distance", "dot", "dFdx", "dFdy", "equal", "exp", "exp2", "faceforward", "floor", "fract", "fwidth",
        "greaterThan", "greaterThanEqual", "inversesqrt", "length", "lessThan", "lessThanEqual", "log", "log2",
        "max", "min", "mix", "mod", "normalize", "not", "notEqual", "pow", "radians", "reflect", "refract",
        "round", "sign", "sin", "smoothstep", "sqrt", "step", "tan", "texture", "textureGrad", "textureLod",
        "transpose", "gl_FragCoord", "gl_FragDepth", "gl_GlobalInvocationID", "gl_InstanceIndex",
        "gl_LocalInvocationID", "gl_Position", "gl_VertexIndex"
]);

function highlightGlslCode(source) {
        let out = "";
        let i = 0;
        let lineStart = true;
        const text = String(source || "");
        const push = (className, value) => {
                out += `<span class="${className}">${escapeCodeHtml(value)}</span>`;
        };

        while (i < text.length) {
                const ch = text[i];
                const next = text[i + 1];
                if (lineStart && ch === "#") {
                        const end = text.indexOf("\n", i);
                        const stop = end === -1 ? text.length : end;
                        push("hljs-meta", text.slice(i, stop));
                        i = stop;
                        lineStart = false;
                        continue;
                }
                if (ch === "/" && next === "/") {
                        const end = text.indexOf("\n", i);
                        const stop = end === -1 ? text.length : end;
                        push("hljs-comment", text.slice(i, stop));
                        i = stop;
                        lineStart = false;
                        continue;
                }
                if (ch === "/" && next === "*") {
                        const end = text.indexOf("*/", i + 2);
                        const stop = end === -1 ? text.length : end + 2;
                        push("hljs-comment", text.slice(i, stop));
                        lineStart = text.slice(i, stop).endsWith("\n");
                        i = stop;
                        continue;
                }
                if (ch === "\"" || ch === "'") {
                        const quote = ch;
                        let j = i + 1;
                        while (j < text.length) {
                                if (text[j] === "\\" && j + 1 < text.length) {
                                        j += 2;
                                        continue;
                                }
                                if (text[j] === quote) {
                                        j++;
                                        break;
                                }
                                j++;
                        }
                        push("hljs-string", text.slice(i, j));
                        i = j;
                        lineStart = false;
                        continue;
                }
                const number = text.slice(i).match(/^(?:0x[0-9a-fA-F]+|(?:\d+\.\d*|\.\d+|\d+)(?:[eE][+-]?\d+)?)[uUlLfF]?/);
                if (number) {
                        push("hljs-number", number[0]);
                        i += number[0].length;
                        lineStart = false;
                        continue;
                }
                const ident = text.slice(i).match(/^[A-Za-z_][A-Za-z0-9_]*/);
                if (ident) {
                        const word = ident[0];
                        if (GLSL_KEYWORDS.has(word)) push("hljs-keyword", word);
                        else if (GLSL_TYPES.has(word)) push("hljs-type", word);
                        else if (GLSL_LITERALS.has(word)) push("hljs-literal", word);
                        else if (GLSL_BUILTINS.has(word)) push("hljs-built_in", word);
                        else out += escapeCodeHtml(word);
                        i += word.length;
                        lineStart = false;
                        continue;
                }
                out += escapeCodeHtml(ch);
                lineStart = ch === "\n" || (lineStart && /\s/.test(ch));
                i++;
        }
        return out;
}

function highlightCodeBlock(block) {
        const rawLanguage = block.className.match(/(?:^|\s)language-([A-Za-z0-9_+-]+)/)?.[1] || block.closest(".ai-chat-code-block")?.dataset?.lang || "";
        const language = normalizeCodeFenceLanguage(rawLanguage);
        block.className = language ? `language-${language}` : "";
        if (language === "glsl") {
                block.innerHTML = highlightGlslCode(block.textContent || "");
                block.classList.add("hljs", "language-glsl");
                return;
        }
        if (!window.hljs || typeof window.hljs.highlightElement !== "function") return;
        try {
                if (language && window.hljs.getLanguage && !window.hljs.getLanguage(language)) {
                        block.className = "language-plaintext";
                }
                window.hljs.highlightElement(block);
        } catch (_) {
        }
}

// ---- a streaming reply -----------------------------------------------------
//
// While a turn runs the server sends the whole chat once, marked with where the reply starts, and then only
// numbered changes to the reply (`ai-chat-append`, AiChatPanelStream on the server). `liveChats` holds what those
// changes apply to, by box. A change that does not follow the last one (this page joined late, or something else
// replaced the chat) asks for the whole chat again; changes that arrive meanwhile wait in `liveChatResyncs`.

const liveChats = new Map();
const liveChatResyncs = new Map();
const LIVE_RESYNC_TIMEOUT_MS = 10_000;

/** Show [markdown], the whole chat of box [uid]. [live] ({turn, seq, prefixLength}) marks one with a reply under way. */
function aiChatUpdate(container, uid, markdown, live) {
        const text = markdown || "";
        const waiting = liveChatResyncs.get(uid)?.changes || [];
        liveChatResyncs.delete(uid);
        const state = live ? {
                turn: live.turn, seq: live.seq, prefix: text.slice(0, live.prefixLength), tail: text.slice(live.prefixLength)
        } : null;
        if (state) {
                state.view = aiChatLiveView(state.prefix);
                state.replyFrom = aiChatLiveUnits(state.view, "").length;
                liveChats.set(uid, state);
        } else liveChats.delete(uid);
        const chat = ensureAiChat(container, uid, container.__aiChat?.property || "code");
        showAiChat(container, chat, uid, text, state && {units: aiChatLiveUnits(state.view, state.tail), replyFrom: state.replyFrom});
        if (state) for (const change of waiting) {
                if (change.turn === state.turn && !applyLiveChange(uid, change)) { resyncLiveChat(uid, change); break; }
        }
}

function showAiChat(container, chat, uid, text, options) {
        container.__aiChatEpoch = (container.__aiChatEpoch || 0) + 1;
        container.__aiChatHistory = text;
        renderChatMessages(chat.messages, text, options);
        updateControllerChat(uid, text, options);
}

function aiChatContainer(uid) {
        const content = findBoxByUid(uid)?.querySelector(".outputArea .ai-chat-content");
        return content?.__aiChat?.uid === uid ? content : null;
}

/** One `ai-chat-append` from the server. */
function aiChatAppend(uid, turn, seq, keep, text, done) {
        const change = {turn, seq, keep, text, done};
        const resync = liveChatResyncs.get(uid);
        if (resync && performance.now() - resync.since < LIVE_RESYNC_TIMEOUT_MS) resync.changes.push(change);
        else if (!applyLiveChange(uid, change)) resyncLiveChat(uid, change);
}

/** Apply [change] if it follows what is shown; false when something before it is missing. */
function applyLiveChange(uid, {turn, seq, keep, text, done}) {
        const state = liveChats.get(uid);
        if (!state || state.turn !== turn) return false;
        if (seq <= state.seq) return true;
        if (seq !== state.seq + 1 || keep > state.tail.length) return false;
        state.seq = seq;
        state.tail = state.tail.slice(0, keep) + text;
        const options = {units: aiChatLiveUnits(state.view, state.tail), continues: true, replyFrom: done ? Infinity : state.replyFrom};
        // A string built by joining costs nothing until something reads it, and nothing does while a reply streams.
        const history = state.prefix + state.tail;
        const container = aiChatContainer(uid);
        if (container) showAiChat(container, container.__aiChat, uid, history, options);
        else updateControllerChat(uid, history, options);
        return true;
}

function resyncLiveChat(uid, change) {
        const container = aiChatContainer(uid);
        // No panel to show it in: one that opens later loads the chat itself (restoreAiChat).
        if (!container) return;
        const resync = {since: performance.now(), changes: [change]};
        liveChatResyncs.set(uid, resync);
        sendWithReply("ai-chat-history", {uid}, `ai-chat-resync-${uid}-${Date.now()}-${Math.random()}`, (_message, response) => {
                // A full update that arrived first has already settled it.
                if (liveChatResyncs.get(uid) !== resync || response?.uid !== uid) return "remove";
                if (container.isConnected && typeof response.history === "string") aiChatUpdate(container, uid, response.history, response.live);
                else liveChatResyncs.delete(uid);
                return "remove";
        });
}

const controllerChatHistory = new Map();

function controllerChatSelectedUid() {
        const selectedList = window.selectedList;
        const selected = selectedList && selectedList.length === 1 ? selectedList : window.currentSelectedCode;
        if (!selected || selected.length !== 1 || !selected[0]) return "";
        return selected[0].uid || selected[0].getAttribute?.("uid") || selected[0].getAttribute?.("data-uid") || "";
}

function updateControllerChat(uid, markdown, options) {
        if (uid) controllerChatHistory.set(uid, markdown || "");
        const root = document.querySelector("#controller-chat-root");
        if (!root || controllerChatSelectedUid() !== uid) return;
        const container = root.querySelector(".controller-chat-container");
        if (!container || container.__controllerChatUpdating) return;
        container.__controllerChatUpdating = true;
        try {
                const chat = ensureAiChat(container, uid, window.selectedProperty || window.currentSelectedProperty || "code");
                container.__aiChatHistory = markdown || "";
                renderChatMessages(chat.messages, container.__aiChatHistory, options);
        } finally {
                container.__controllerChatUpdating = false;
        }
}

function syncControllerChatSelection() {
        const root = document.querySelector("#controller-chat-root");
        if (!root) return;
        const container = root.querySelector(".controller-chat-container");
        const heading = root.querySelector(".controller-chat-heading");
        const uid = controllerChatSelectedUid();
        if (!uid) {
                heading.textContent = "Select a box to begin an AI4 conversation";
                container.innerHTML = '<div class="controller-chat-empty">Use the Select tab to choose a box.</div>';
                container.__aiChat = null;
                return;
        }
        const box = findBoxByUid(uid);
        const name = box?.name || box?.getAttribute?.("data-name") || uid;
        const property = window.selectedProperty || window.currentSelectedProperty || "code";
        heading.textContent = `AI4 · ${String(name).trim() || uid} · ${property}`;
        const history = controllerChatHistory.get(uid) || "";
        const chat = ensureAiChat(container, uid, property);
        container.__aiChatHistory = history;
        renderChatMessages(chat.messages, history, { forceBottom: true });
}

function installControllerChatProjection() {
        const params = new URLSearchParams(window.location.search);
        if (!params.has("controllerChat")) return;
        document.body.classList.add("mode-controller-chat", "mode-controller-mobile");
        const root = document.createElement("main");
        root.id = "controller-chat-root";
        root.innerHTML = '<div class="controller-chat-heading">Select a box to begin an AI4 conversation</div><div class="controller-chat-container"><div class="controller-chat-empty">Use the Select tab to choose a box.</div></div>';
        document.body.appendChild(root);
        window.addEventListener("field-selection-changed", () => window.setTimeout(syncControllerChatSelection, 0));
        const ready = () => {
                if (!window.fieldBackdoorUiReady) {
                        window.setTimeout(ready, 100);
                        return;
                }
                syncControllerChatSelection();
        };
        ready();
}

// Restoration is idempotent, never steals keyboard focus, and never writes its own state back.
function restoreAiChatPanel(uid) {
        const box = findBoxByUid(uid);
        if (!box || uid === "root") return;
        let state;
        try { state = box.ai4_chat_panel ? JSON.parse(box.ai4_chat_panel) : null; }
        catch { return; }
        if (!state) return;
        const group = box.querySelector(".outputArea .disclosure-group");
        if (!group) return;
        const inter = disclosureInterface(group);
        group.__restoringAiChatPanel = true;
        try {
                if (state?.present === false) {
                        inter.remove("ai-chat");
                        return;
                }
                box.querySelector(".outputArea").style.visibility = "visible";
                const content = inter.upsertDisclosure("ai-chat", "AI Chat", "__AFIELD_PRESERVE_DISCLOSURE_CONTENT__");
                content.classList.add("ai-chat-content");
                // The normal history request recovers interrupted turns and shows the current server
                // transcript, rather than reviving a stale running indicator from disk.
                ensureAiChat(content, uid, state?.property || "code");
                // Exactly the smallest size is what a panel hidden for a moment used to save (rememberSize), so it
                // is not taken for the reader's choice.
                const collapsed = state?.width === AI_CHAT_MIN_W && state?.height === AI_CHAT_MIN_H;
                if (!collapsed && Number.isFinite(state?.width) && state.width > 0 && Number.isFinite(state?.height) && state.height > 0) {
                        inter.setSize("ai-chat", state.width, state.height);
                }
                if (state?.open === false) inter.close("ai-chat");
                else inter.open("ai-chat");
        } finally {
                group.__restoringAiChatPanel = false;
        }
}

window.restoreAiChatPanel = restoreAiChatPanel;

function openAiChatForBox(uid, property) {
        const box = findBoxByUid(uid);
        if (!box) return;
        const outputArea = box.querySelector(".outputArea");
        if (!outputArea) return;
        outputArea.style.visibility = "visible";
        const contain = outputArea.querySelector(".disclosure-group");
        if (!contain) return;
        const inter = disclosureInterface(contain);
        const content = inter.upsertDisclosure("ai-chat", "AI Chat", "__AFIELD_PRESERVE_DISCLOSURE_CONTENT__");
        const chat = ensureAiChat(content, uid, property || "code");
        noteAiChatUsed(content);
        inter.open("ai-chat");
        setTimeout(() => {
                chat.textarea.focus();
        }, 0);
        return chat;
}

window.openAiStateBrowser = async (uid, source, node, offset) => {
        const chat = openAiChatForBox(uid, "code");
        if (!chat) return false;
        return !!await chat.stateBrowser.reveal(source, node, offset);
};

// ---- voice target ----------------------------------------------------------
//
// Push-to-talk needs a chat to talk into without a click. The target is sticky: the last box you
// selected that has a chat open, or the last chat you typed into, whichever happened later. Selecting
// a box without a chat leaves the target where it was; with no live target at all, the selected box
// gets a chat opened for it.

let stickyAiChat = null;

// --- Geometry references (a three.js viewer's Ask AI) ---------------------------------------------------
// The chip a quoted pick shows as in the composer, and in a sent turn (aiChatHtml.kt renders the same markup).
function geometryReferenceChip(ref) {
        const chip = document.createElement("span");
        chip.className = "ai-chat-geometry-chip";
        chip.title = `${ref.view} · ${ref.revision}`;
        const what = [ref.label || ref.partId, ref.kind, ref.element].filter(Boolean).join(" · ");
        chip.append(document.createTextNode(what || "geometry"));
        if (ref.note) {
                const note = document.createElement("em");
                note.textContent = " “" + ref.note + "”";
                chip.append(note);
        }
        const at = ref.sourceLine;
        if (at && at.box && at.line > 0) {
                const open = document.createElement("button");
                open.type = "button";
                open.className = "ai-chat-geometry-open";
                open.dataset.uid = at.box;
                open.dataset.property = at.property || "code";
                open.dataset.line = String(at.line);
                open.textContent = `line ${at.line}${at.variable ? " · " + at.variable : ""}`;
                open.title = "Open the code at the line that drew this part";
                chip.append(open);
        }
        return chip;
}

// Any "open at line" button in a chat, in the composer or in a sent turn.
document.addEventListener("click", (event) => {
        const open = event.target?.closest?.(".ai-chat-geometry-open");
        if (!open) return;
        event.preventDefault();
        window.fieldOpenBoxLine?.(open.dataset.uid, open.dataset.property || "code", Number(open.dataset.line));
});

// The reference a Copy reference record (pasted text) stands for, or null. Mirrors threeGeometryReferenceAsk
// in ThreeReview.kt, and writes the header in GeometryReferenceAsk's field order (rpc.kt).
function geometryReferenceFromRecord(text) {
        if (!text || !/^\s*\{/.test(text) || !text.includes("artifactDigest")) return null;
        let record;
        try { record = JSON.parse(text); } catch (_) { return null; }
        const sel = record?.selection;
        if (!sel?.kind || !record.artifactDigest || !record.viewId) return null;
        const has = (v) => v !== undefined && v !== null;
        let element = null;
        if (sel.kind === "edge" && Array.isArray(sel.edge) && sel.edge.length === 2) element = `edge v${sel.edge[0]}–v${sel.edge[1]}`;
        else if (sel.kind === "vertex" && has(sel.vertex)) element = `vertex ${sel.vertex}`;
        else if (sel.kind === "face") element = [has(sel.face) ? `face ${sel.face}` : null, has(sel.triangle) ? `triangle ${sel.triangle}` : null].filter(Boolean).join(" · ") || null;
        else if (sel.kind === "region") element = sel.region ? `${sel.region.surfaces?.length ?? 0} visible part(s)` : null;
        else if (has(sel.triangle)) element = `triangle ${sel.triangle}`;
        const at = record.sourceLine;
        const sourceLine = at?.box && at.line > 0 ? {box: at.box, property: at.property || "code", line: at.line, ...(at.variable ? {variable: at.variable} : {})} : null;
        const ref = {view: record.viewId, revision: record.artifactDigest, kind: sel.kind};
        if (sel.partId) ref.partId = sel.partId;
        if (record.partLabel) ref.label = record.partLabel;
        if (element) ref.element = element;
        const note = String(record.text || "").slice(0, 2000);
        if (note) ref.note = note;
        if (record.sourceBox) ref.sourceBox = record.sourceBox;
        if (sourceLine) ref.sourceLine = sourceLine;
        ref.header = "GeometryReference: " + JSON.stringify(ref) + "\n" +
                "(Full record: the live `selection` of ReadGeometryReviewsRequest for this view, or look with InspectGeometryViewRequest at this revision.)";
        return ref;
}

var pendingGeometryReferences = [];
window.fieldPendingGeometryReferences = pendingGeometryReferences;
function takePendingGeometryReferences(uid) {
        const taken = pendingGeometryReferences.filter((ref) => !ref.sourceBox || ref.sourceBox === uid);
        for (const ref of taken) pendingGeometryReferences.splice(pendingGeometryReferences.indexOf(ref), 1);
        return taken;
}

/**
 * Put a quoted pick into a chat composer: the owning box's chat when it is open, else the chat used last.
 * Returns false when no chat is open; the reference then waits for the owning box's chat to mount.
 */
window.fieldDeliverGeometryReference = (ref) => {
        const own = ref?.sourceBox ? aiChatContainerForBox({uid: ref.sourceBox}) : null;
        const target = (liveAiChat(own) && own) || (liveAiChat(stickyAiChat) && stickyAiChat) ||
                [...document.querySelectorAll(".ai-chat-window")].map((root) => root.parentElement).find(liveAiChat);
        if (!target) {
                pendingGeometryReferences.push(ref);
                return false;
        }
        target.__aiChat.addGeometryReference(ref);
        return true;
};

function noteAiChatUsed(container) {
        if (container && container.__aiChat) stickyAiChat = container;
}

// Output panels are not DOM children of their box, so a box's chat is found by the uid it carries.
function aiChatContainerForBox(box) {
        const uid = box?.uid;
        if (!uid) return null;
        for (const root of document.querySelectorAll(".ai-chat-window")) {
                if (root.dataset.uid !== uid) continue;
                const container = root.parentElement;
                if (container && container.__aiChat && !container.closest("#controller-chat-root")) return container;
        }
        return null;
}

function liveAiChat(container) {
        return !!(container && container.isConnected && container.__aiChat && container.contains(container.__aiChat.root));
}

window.addEventListener("field-selection-changed", () => {
        const uid = controllerChatSelectedUid();
        const container = uid ? aiChatContainerForBox(findBoxByUid(uid)) : null;
        if (container) stickyAiChat = container;
});

function aiChatVoiceTarget() {
        if (liveAiChat(stickyAiChat)) return stickyAiChat;
        const uid = controllerChatSelectedUid();
        if (!uid) return null;
        const existing = aiChatContainerForBox(findBoxByUid(uid));
        if (existing) return (stickyAiChat = existing);
        openAiChatForBox(uid, window.currentSelectedProperty || "code");
        return (stickyAiChat = aiChatContainerForBox(findBoxByUid(uid)));
}

// What the conversation is about, for Whisper's vocabulary prompt: the chat so far, the box's
// code, and the names of the boxes on the canvas.
function aiChatVoiceContext(container) {
        const chat = container?.__aiChat;
        const uid = chat?.root?.dataset.uid || chat?.uid || "";
        const box = uid ? findBoxByUid(uid) : null;
        const names = Array.from(document.querySelectorAll(".box"))
                .map((element) => element.name || element.getAttribute?.("data-name") || "")
                .filter((name) => typeof name === "string" && name.trim().length > 0);
        return {
                history: container?.__aiChatHistory || "",
                code: readBoxProperty(box, chat?.root?.dataset.property || chat?.property || "code"),
                boxNames: names
        };
}

window.aiChatVoiceTarget = aiChatVoiceTarget;
window.aiChatVoiceContext = aiChatVoiceContext;
window.aiChatUpdate = aiChatUpdate;
window.aiChatAppend = aiChatAppend;
window.openAiChatForBox = openAiChatForBox;
// Copied garden references retain the exact human/agent paragraph address.
async function revealGardenReference() {
        if (!location.hash.startsWith("#garden/")) return true;
        const parts = location.hash.slice(8).split("/").map(decodeURIComponent);
        if (parts.length !== 3) return true;
        const chat = openAiChatForBox(parts[0], "code");
        if (!chat) return false;
        await chat.garden.reveal(parts[1], parts[2]);
        return true;
}
window.addEventListener("hashchange", () => revealGardenReference());
if (location.hash.startsWith("#garden/")) {
        let attempts = 0;
        const retry = async () => {
                if (!await revealGardenReference() && ++attempts < 40) setTimeout(retry, 250);
        };
        setTimeout(retry, 0);
}

installControllerChatProjection();

/** Mount one box output as a live marking-menu panel, and return its cleanup callback. */
window.mountMarkingOutput = (uid, channel, host) => {
        const box = findBoxByUid(uid), group = box?.querySelector('.outputArea .disclosure-group');
        if (!group) throw new Error('The output is not available. Run its box first.');
        const borrowed = disclosureInterface(group).borrowContent(channel, host);
        const check = setInterval(() => {
                if (!borrowed.valid()) {
                        clearInterval(check); borrowed.release();
                        host.textContent = 'The output was removed.';
                }
        }, 200);
        return () => { clearInterval(check); borrowed.release(); };
};
