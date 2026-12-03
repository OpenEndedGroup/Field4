// `println` on adjacent lines gives each line its own output panel, directly under that line, and
// running the box again reuses those panels instead of stacking more. Until 2026-11-30 the second
// line's output was appended to the first line's panel: an output panel was reused for any line
// within one of its own, so line 2 showed nothing and line 1's panel read "first second".
// The box is run twice before this check, with the code below; `print` lines stay inline chips.
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const waitFor = async (predicate, timeoutMs = 10000) => {
    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
        const value = predicate();
        if (value) return value;
        await delay(100);
    }
    return predicate();
};
const ed = window.globalEditor;
if (!ed || !ed.getModel()) return {ok: false, reason: 'globalEditor has no model'};
const expected = [['first', 1], ['second', 2], ['fourth', 4]];
const panels = () => [...document.querySelectorAll('.execution_output')]
    .filter(node => ed.getDomNode().contains(node));
const texts = () => panels().map(node => String(node.querySelector('.inner_output')?.textContent || '').trim());
await waitFor(() => texts().join(' ').includes('fourth'));
await delay(300);
const lineHeight = ed.getOption(window.monaco.editor.EditorOption.lineHeight);
const found = panels().map(node => {
    const text = String(node.querySelector('.inner_output')?.textContent || '').trim();
    const top = parseFloat(node.style.top);
    return {text, top};
});
const steps = {found, lineHeight, code: ed.getModel().getValue()};
const fail = reason => ({ok: false, reason, steps});
if (found.length !== expected.length) {
    return fail(`expected ${expected.length} panels, one per println line, got ${found.length}: ${JSON.stringify(found.map(f => f.text))}`);
}
for (const [word, line] of expected) {
    // A repeat badge follows the text with no space between ("first×2"), so match whole words.
    const wordsIn = text => text.match(/\b(first|second|fourth)\b/g) || [];
    const panel = found.find(f => wordsIn(f.text).includes(word));
    if (!panel) return fail(`no panel shows "${word}"`);
    const words = wordsIn(panel.text);
    if (words.some(w => w !== word)) return fail(`line ${line}'s panel also holds other lines' output: "${panel.text}"`);
    const below = ed.getTopForLineNumber(line) + lineHeight;
    if (!Number.isFinite(panel.top) || Math.abs(panel.top - below) > 2) {
        return fail(`"${word}" is at ${panel.top}px, not under line ${line} (${below}px)`);
    }
}
const chips = [...ed.getDomNode().querySelectorAll('*')]
    .filter(node => node.children.length === 0 && /^\s*p-(one|two)\s*$/.test(node.textContent || ''))
    .map(node => node.textContent.trim());
steps.chips = chips;
if (!chips.includes('p-one') || !chips.includes('p-two')) return fail(`print lines lost their inline chips: ${JSON.stringify(chips)}`);
return {ok: true, steps};
