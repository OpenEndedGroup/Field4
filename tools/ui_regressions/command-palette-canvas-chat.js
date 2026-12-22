// The palette opened by its real shortcut with the canvas focused, before anything has focused the editor.
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const wait = async (fn, label, timeout = 8000) => {
    const until = Date.now() + timeout;
    while (Date.now() < until) { const value = fn(); if (value) return value; await delay(50); }
    throw new Error(label);
};
const input = () => document.querySelector(".afield-palette-input");
const labels = () => [...document.querySelectorAll(".afield-palette-row .afield-palette-label")].map(e => e.textContent);
const filter = async query => {
    document.activeElement?.blur?.();
    document.body.dispatchEvent(new KeyboardEvent("keydown", {
        key: "P", code: "KeyP", keyCode: 80, metaKey: true, shiftKey: true, bubbles: true, cancelable: true,
    }));
    await wait(() => document.activeElement === input(), "palette did not open");
    input().value = query;
    input().dispatchEvent(new Event("input", {bubbles: true}));
    await delay(300);
    return {title: document.querySelector(".afield-palette-title").textContent, labels: labels()};
};
const key = name => input().dispatchEvent(new KeyboardEvent("keydown", {key: name, bubbles: true, cancelable: true}));
try {
    const box = window.currentSelectedCode[0];
    window.selectBox(box);
    await delay(300);
    const first = await filter("ai chat");
    if (first.title !== "Document Commands") throw new Error(`not the canvas palette: ${first.title}`);
    for (const label of ["AI Chat in editor", "AI Chat (panel)"]) {
        if (first.labels.filter(l => l === label).length !== 1) throw new Error(`first open should list ${label} once: ${first.labels}`);
    }
    key("Escape");
    await delay(300);
    await filter("ai chat (panel)");
    if (labels()[0] !== "AI Chat (panel)") throw new Error(`panel is not the first match: ${labels()}`);
    key("Enter");
    await wait(() => box.querySelector(".ai-chat-window"), "AI Chat (panel) did not open the chat");
    return {ok: true, first};
} catch (error) {
    return {ok: false, reason: String(error), labels: labels()};
}
