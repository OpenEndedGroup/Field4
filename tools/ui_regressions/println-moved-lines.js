// After a box is rewritten and run again, its output sits under the lines that print now, and none of
// the previous run's panels remain. Until 2026-12-05 a whole-box run (`execute-all`: Alt+0, AI4's run
// tool, the backdoor's `run`) did not clear them: `println` on line 4, called twice, put its first
// line into the old panel under line 3 and opened a second panel under line 4 for the other, and the
// old line 6 panel kept "old-tail". The check then types a line above the panel and resizes it:
// Monaco's layoutZone re-reads the zone's afterLineNumber, which used to stay at the old line, so the
// panel jumped back up one line.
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
const panels = () => [...document.querySelectorAll('.execution_output')]
    .filter(node => ed.getDomNode().contains(node));
const read = () => panels().map(node => ({
    text: String(node.querySelector('.inner_output')?.textContent || '').trim(),
    top: parseFloat(node.style.top),
    node,
}));
await waitFor(() => read().some(p => p.text.includes('new-two')));
await delay(300);
const lineHeight = ed.getOption(window.monaco.editor.EditorOption.lineHeight);
const summary = list => list.map(({text, top}) => ({text, top}));
const steps = {first: summary(read()), lineHeight, code: ed.getModel().getValue()};
const fail = reason => ({ok: false, reason, steps});
const under = (panel, line) => Number.isFinite(panel.top) && Math.abs(panel.top - (ed.getTopForLineNumber(line) + lineHeight)) <= 2;

let found = read();
if (found.some(p => p.text.includes('old-'))) return fail(`a panel from the previous run remains: ${JSON.stringify(summary(found))}`);
if (found.length !== 1) return fail(`expected one panel, under line 4, got ${found.length}: ${JSON.stringify(summary(found))}`);
const [panel] = found;
if (!panel.text.includes('new-one') || !panel.text.includes('new-two')) return fail(`line 4's panel should hold both calls' output: "${panel.text}"`);
if (!under(panel, 4)) return fail(`the panel is at ${panel.top}px, not under line 4 (${ed.getTopForLineNumber(4) + lineHeight}px)`);

// Type a line above it, then resize it, which lays its zone out again.
ed.executeEdits('println-moved-lines', [{range: new window.monaco.Range(1, 1, 1, 1), text: '\n', forceMoveMarkers: true}]);
await delay(200);
const zoneId = (() => {
    const match = [...ed.getDomNode().querySelectorAll('.closeBox')]
        .map(button => /removeArea\("([^"]+)"\)/.exec(button.getAttribute('onclick') || ''))
        .find(Boolean);
    return match ? match[1] : null;
})();
if (!zoneId) return fail('the panel has no close control to find its zone id by');
window.toggleArea(zoneId);
await delay(400);
found = read();
steps.afterEdit = summary(found);
if (found.length !== 1) return fail(`expected one panel after the edit, got ${found.length}`);
const movedOk = under(found[0], 5);
const movedTop = found[0].top;
const expectedTop = ed.getTopForLineNumber(5) + lineHeight;
// Take the typed line back out, so the editor matches the box again for the screenshot that follows.
ed.executeEdits('println-moved-lines', [{range: new window.monaco.Range(1, 1, 2, 1), text: '', forceMoveMarkers: true}]);
await delay(300);
if (!movedOk) return fail(`after a line was typed above it and it resized, the panel is at ${movedTop}px, not under line 5 (${expectedTop}px)`);
return {ok: true, steps};
