
var lastDiv = null;
// Stamped on each bubble when it is posted or updated: the strip reads newest first, from the left.
var notifySequence = 0;

function notifyBubblesNewestFirst(nodes) {
        return nodes.slice().sort((a, b) => (b.notifySequence || 0) - (a.notifySequence || 0));
}

function notifyCategoryKey(cat) {
        if (!cat) return "";
        return cat.startsWith("*") ? cat.substring(1) : cat;
}

function sameNotifyCategory(a, b) {
        const aKey = notifyCategoryKey(a);
        const bKey = notifyCategoryKey(b);
        return aKey.length > 0 && aKey === bKey;
}

function formatNotifyAgo(ms) {
        const secs = Math.max(0, Math.floor(ms / 1000));
        if (secs < 60) return `${secs}s`;
        const mins = Math.floor(secs / 60);
        const rems = secs % 60;
        if (mins < 60) return `${mins}m ${rems}s`;
        const hours = Math.floor(mins / 60);
        const remm = mins % 60;
        if (hours < 24) return `${hours}h ${remm}m`;
        const days = Math.floor(hours / 24);
        const remh = hours % 24;
        return `${days}d ${remh}h`;
}

function updateNotifyTimeAgo(root = document) {
        const nodes = root.querySelectorAll(".notify-timeago");
        if (!nodes || nodes.length === 0) return false;
        let changed = false;
        const now = Date.now();
        nodes.forEach((node) => {
                const raw = node.getAttribute("data-time");
                if (!raw) return;
                const ts = parseInt(raw, 10);
                if (Number.isNaN(ts)) return;
                const date = new Date(ts);
                const time = date.toLocaleTimeString([], { hour12: false });
                const ago = formatNotifyAgo(now - ts);
                const text = `${time} (${ago} ago)`;
                if (node.textContent !== text) {
                        node.textContent = text;
                        changed = true;
                }
        });
        return changed;
}

function ensureNotifyTimeAgoTimer() {
        if (window.notifyTimeAgoTimer) return;
        window.notifyTimeAgoTimer = setInterval(() => {
                if (updateNotifyTimeAgo(document)) restackNotifyBubbles();
        }, 1000);
}

function stopNotifySpinnersForCategory(cat, exceptNode) {
        if (!cat) return;
        const bubbles = Array.from(document.getElementsByClassName("bubble"));
        for (const bubble of bubbles) {
                if (bubble === exceptNode) continue;
                if (!sameNotifyCategory(bubble.cat, cat)) continue;
                const spinners = bubble.querySelectorAll(".notify-spinner");
                spinners.forEach((spinner) => {
                        spinner.style.animation = "none";
                });
        }
}

function restackNotifyBubbles() {
        const live = notifyBubblesNewestFirst(Array.from(document.getElementsByClassName("bubble"))
                .filter((node) => document.body.contains(node)));
        if (live.length === 0) return;
        const gap = 4;
        let bottom = 10;
        const startup = document.querySelector(".field-startup-progress:not(.field-startup-progress-done)");
        if (startup) bottom += startup.getBoundingClientRect().height + gap;

        // Fixed-position margins include the native shell's rounded-corner inset.
        const style = getComputedStyle(live[0]);
        const marginLeft = parseFloat(style.marginLeft) || 0;
        const marginBottom = parseFloat(style.marginBottom) || 0;
        const right = window.innerWidth - 10 - marginLeft;
        const launcher = document.getElementById("document-guide-launcher");
        const launcherRect = launcher && launcher.getClientRects().length > 0
                ? launcher.getBoundingClientRect() : null;
        const sizes = live.map((node) => node.getBoundingClientRect());
        let left = 10 + marginLeft;
        let rowHeight = 0;
        live.forEach((node, i) => {
                const size = sizes[i];
                // Reserve the launcher only on rows that actually intersect it.
                const rowTop = window.innerHeight - bottom - marginBottom - size.height;
                const rowBottom = window.innerHeight - bottom - marginBottom;
                const overlapsLauncher = launcherRect && rowBottom > launcherRect.top && rowTop < launcherRect.bottom;
                if (overlapsLauncher) left = Math.max(left, launcherRect.right + gap);
                if (left + size.width > right && left > 10 + marginLeft) {
                        bottom += Math.max(rowHeight, overlapsLauncher ? rowBottom - launcherRect.top : 0) + gap;
                        left = 10 + marginLeft;
                        rowHeight = 0;
                }
                node.style.left = `${left - marginLeft}px`;
                node.style.bottom = `${bottom}px`;
                left += size.width + gap;
                rowHeight = Math.max(rowHeight, size.height);
        });
}

window.addEventListener("resize", restackNotifyBubbles);

var notify = (text, cat = "") => {
        const htmlText = text
                .replace(/<<spinner>>/g, '<span class="notify-spinner"></span>')
                .replace(/<<timeago:(\d+)>>/g, '<span class="notify-timeago" data-time="$1"></span>');

        const bubblesForCategory = cat
                ? Array.from(document.getElementsByClassName("bubble")).filter((bubble) => sameNotifyCategory(bubble.cat, cat))
                : [];
        let categoryDiv = null;
        if (lastDiv && sameNotifyCategory(lastDiv.cat, cat) && document.body.contains(lastDiv)) {
                categoryDiv = lastDiv;
        } else if (bubblesForCategory.length > 0) {
                categoryDiv = bubblesForCategory[bubblesForCategory.length - 1];
        }
        // Every named category has one slot, including legacy *category names.
        for (const bubble of bubblesForCategory) {
                if (bubble !== categoryDiv) {
                        clearTimeout(bubble.notifyEnterTimer);
                        clearTimeout(bubble.notifyStaleTimer);
                        clearTimeout(bubble.notifyExitTimer);
                        bubble.remove();
                }
        }
        if (lastDiv && sameNotifyCategory(lastDiv.cat, cat) && !document.body.contains(lastDiv)) {
                lastDiv = null;
        }

        let newDiv;
        let updatingExisting = false;
        if (categoryDiv) {
                newDiv = categoryDiv;
                lastDiv = newDiv;
                newDiv.cat = cat;
                updatingExisting = true;
        } else {
                newDiv = document.createElement("div");
                lastDiv = newDiv;
                lastDiv.cat = cat;
        }

        clearTimeout(newDiv.notifyEnterTimer);
        clearTimeout(newDiv.notifyStaleTimer);
        clearTimeout(newDiv.notifyExitTimer);
        // Preserve visibility during replacement; resetting className replays the entrance fade.
        newDiv.classList.add("bubble", "field-toast");
        if (newDiv.notifyHtml !== htmlText) {
                newDiv.innerHTML = htmlText;
                newDiv.notifyHtml = htmlText;
        }
        updateNotifyTimeAgo(newDiv);
        ensureNotifyTimeAgoTimer();
        if (!document.body.contains(newDiv)) {
                document.body.appendChild(newDiv);
        }
        stopNotifySpinnersForCategory(cat, newDiv);

        newDiv.notifySequence = ++notifySequence;
        newDiv.classList.remove("field-toast-stale", "field-toast-exit");
        // Oldest first, so the least recently posted bubbles are the ones that leave. One that tells of something still
        // going on (`<b class="notify-ongoing">`) stays until its category is updated or the socket closes.
        const liveBubbles = notifyBubblesNewestFirst(Array.from(document.getElementsByClassName("bubble"))
                .filter((node) => !node.classList.contains("field-toast-exit") &&
                        (node === newDiv || !node.querySelector(".notify-ongoing")))).reverse();
        let excess = liveBubbles.length - 4;
        for (const a of liveBubbles) {
                if (a !== newDiv) {
                        a.classList.add("field-toast-stale");
                        if (excess > 0) {
                                a.classList.add("field-toast-exit");
                                clearTimeout(a.notifyEnterTimer);
                                clearTimeout(a.notifyStaleTimer);
                                a.notifyExitTimer = setTimeout(function () {
                                        a.remove();
                                        restackNotifyBubbles();
                                }, 220);
                                excess--;
                        }
                }
        }

        restackNotifyBubbles();
        if (updatingExisting) {
                newDiv.classList.add("field-toast-visible");
        } else {
                newDiv.notifyEnterTimer = setTimeout(function () {
                        newDiv.classList.add("field-toast-visible");
                }, 20);
        }
        newDiv.notifyStaleTimer = setTimeout(function () {
                newDiv.classList.add("field-toast-stale");
        }, 1000);
};
