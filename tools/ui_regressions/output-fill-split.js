const frame = () => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
const check = (ok, message) => { if (!ok) throw Error(message); };
const probe = document.getElementById('split-probe');
check(probe, 'Missing live output');
const disclosure = probe.closest('.disclosure');
const header = disclosure.querySelector('.disclosure-header');
const overlay = () => document.querySelector('.output-fullscreen');
const mouse = (target, type, clientX, clientY, extra = {}) =>
    target.dispatchEvent(new MouseEvent(type, {clientX, clientY, bubbles:true, cancelable:true, ...extra}));
async function choose(split) {
    mouse(header, 'mousedown', innerWidth / 2, innerHeight / 2, {altKey:true});
    await frame();
    const option = name => [...document.querySelectorAll('.markingButton')].find(b => b.textContent.trim() === name);
    const full = option('Fullscreen'), fill = option('Fill split');
    check(full && !!fill === split, 'Incorrect output menu for split=' + split);
    if (split) check(fill.getBoundingClientRect().bottom < full.getBoundingClientRect().top, 'Fill split must be above Fullscreen');
    const button = split ? fill : full;
    const r = button.getBoundingClientRect();
    mouse(button, 'mouseup', r.left + r.width / 2, r.top + r.height / 2);
    await frame();
    check(overlay()?.contains(probe), 'Menu did not expand the live output');
}
function checkFit() {
    const pane = header.closest('.field-pane').getBoundingClientRect();
    const panel = overlay().getBoundingClientRect();
    for (const edge of ['left','top','right','bottom']) {
        const inset = (panel[edge] - pane[edge]) * (['left','top'].includes(edge) ? 1 : -1);
        check(Math.abs(inset - 12) < 1, edge + ' inset was ' + inset);
    }
}
await choose(false);
overlay().querySelector('header button').click();
window.splitCanvasAt(innerWidth / 2, innerHeight / 2);
await frame();
await choose(true);
checkFit();
const divider = document.querySelector('.field-pane-divider-v');
const x = innerWidth / 2, y = innerHeight / 3;
mouse(divider, 'mousedown', x, y, {buttons:1});
mouse(window, 'mousemove', x + 50, y, {buttons:1});
mouse(window, 'mouseup', x + 50, y);
await frame();
checkFit();
window.dispatchEvent(new KeyboardEvent('keydown', {key:'Escape'}));
check(!overlay() && disclosure.contains(probe), 'Escape did not restore output');
await choose(true);
window.splitCanvasAt(null, null);
await frame();
check(!overlay() && disclosure.contains(probe), 'Removing split did not restore output');
return {ok:true};
