const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const input = document.querySelector('.field-web-url');
const panel = input?.closest('.disclosure-content');
const frame = panel?.querySelector('.field-web-page');
if (!frame) return {ok: false, reason: 'web panel missing'};

await delay(1500); // Let the panel finish its initial auto-size passes.
const size = () => {
    const page = panel.querySelector('.field-web-page');
    return [panel.offsetWidth, panel.offsetHeight, page?.clientWidth, page?.clientHeight].join('x');
};
const before = size();
if (frame.clientWidth !== 220 || frame.clientHeight !== 300) {
    return {ok: false, reason: 'page viewport did not open at 220x300', before};
}

const sizes = new Set();
const observer = new ResizeObserver(() => sizes.add(size()));
observer.observe(panel);
observer.observe(frame);
const inlineSizes = new Set();
const css = document.createElement('div').style;
const styles = new MutationObserver(records => {
    for (const record of records) {
        css.cssText = record.oldValue;
        inlineSizes.add(`${css.width}x${css.height}`);
    }
});
styles.observe(panel, {attributes: true, attributeFilter: ['style'], attributeOldValue: true});
const inlineBefore = `${panel.style.width}x${panel.style.height}`;
const markup = panel.innerHTML;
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
    // Load a page while the dropdown is still open.
    frame.srcdoc = '<p>The page is loaded.</p>';
    await delay(1500);
    input.dispatchEvent(new KeyboardEvent('keydown', {key: 'Escape', bubbles: true}));
    await delay(750);
    const closed = panel.querySelector('.field-web-suggestions')?.hidden;
    frame.removeAttribute('srcdoc');
    const navigate = async action => {
        const loaded = new Promise(resolve => frame.addEventListener('load', () => resolve(true), {once: true}));
        action();
        const result = await Promise.race([loaded, delay(2500).then(() => false)]);
        await delay(1000);
        return result;
    };
    input.focus({preventScroll: true});
    input.value = 'data:text/html,%3Cp%3ENew%20page%3C/p%3E';
    const entered = await navigate(() => input.dispatchEvent(new KeyboardEvent('keydown', {key: 'Enter', bubbles: true})));
    const back = await navigate(() => panel.querySelector('[data-field-web="back"]').click());
    const forward = await navigate(() => panel.querySelector('[data-field-web="forward"]').click());
    // Running the box again clears the disclosure before inserting the new page.
    observer.disconnect();
    const disclosure = panel.closest('.disclosure');
    const api = window.disclosureInterface(disclosure.closest('.disclosure-group'));
    api.upsertDisclosure(disclosure.__disclosureId, 'web', '');
    api.setContent(disclosure.__disclosureId, markup);
    await delay(1000);
    const after = size();
    return {ok: initial === 2 && filtered === 1 && closed && entered && back && forward && before === after &&
        [...sizes].every(sample => sample === before) && [...inlineSizes].every(sample => sample === inlineBefore),
        before, after, sizes: [...sizes], inlineSizes: [...inlineSizes], initial, filtered, closed, entered, back, forward};
} finally {
    observer.disconnect();
    styles.disconnect();
    if (previous === null) localStorage.removeItem(historyKey);
    else localStorage.setItem(historyKey, previous);
}
