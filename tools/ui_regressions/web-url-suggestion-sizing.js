const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const input = document.querySelector('.field-web-url');
const panel = input?.closest('.disclosure-content');
const frame = panel?.querySelector('.field-web-page');
if (!frame) return {ok: false, reason: 'web panel missing'};

await delay(1500); // Let the panel finish its initial auto-size passes.
const size = () => [panel.offsetWidth, panel.offsetHeight, frame.clientWidth, frame.clientHeight].join('x');
const before = size();
if (frame.clientWidth !== 220) return {ok: false, reason: 'panel did not open at 220px', before};

const sizes = new Set();
const observer = new ResizeObserver(() => sizes.add(size()));
observer.observe(panel);
observer.observe(frame);
const historyKey = 'field.web.history.v1';
const previous = localStorage.getItem(historyKey);
try {
    localStorage.setItem(historyKey, JSON.stringify([
        `https://example.test/first/${'long'.repeat(200)}`,
        'https://example.test/second',
    ]));
    input.focus({preventScroll: true});
    const type = value => {
        input.value = value;
        input.dispatchEvent(new InputEvent('input', {bubbles: true}));
        return panel.querySelectorAll('.field-web-suggestions:not([hidden]) [role="option"]').length;
    };
    const initial = type('https:/');
    await delay(750);
    const filtered = type('first');
    // A page load triggers genuine content measurement while the dropdown is still open.
    frame.srcdoc = '<p>The page is loaded.</p>';
    await delay(1500);
    input.dispatchEvent(new KeyboardEvent('keydown', {key: 'Escape', bubbles: true}));
    await delay(750);
    const closed = panel.querySelector('.field-web-suggestions')?.hidden;
    const after = size();
    return {ok: initial === 2 && filtered === 1 && closed && before === after &&
        [...sizes].every(sample => sample === before), before, after, sizes: [...sizes], initial, filtered, closed};
} finally {
    observer.disconnect();
    if (previous === null) localStorage.removeItem(historyKey);
    else localStorage.setItem(historyKey, previous);
}
