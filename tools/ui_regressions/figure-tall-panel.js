// On the canvas an automatic panel stops at 80% of the window's height. In a presentation figure's host
// (what index.html?figure= makes) there is no corner to drag, and the figure is scaled to its slide, so the
// same panel opens as tall as its picture: capped, the bottom of the picture was cut off in talks.
const delay = ms => new Promise(r => setTimeout(r, ms));
const panel = () => [...document.querySelectorAll('.disclosure')].find(d => d.__disclosureId === 'tall')?.querySelector('.disclosure-content');
async function until(test, what) { for (let i = 0; i < 80; i++) { if (test()) return; await delay(100); } throw new Error(what); }
const size = () => { const p = panel(); return {shown: p?.clientHeight, picture: p?.scrollHeight, window: window.innerHeight}; };
let canvas, figure;
try {
  await until(() => panel()?.clientHeight > 200, 'Missing the tall panel');
  await delay(500);
  canvas = size();
  if (canvas.picture < window.innerHeight) throw new Error('The picture must be taller than the window for this to test anything');
  if (canvas.shown > 0.82 * window.innerHeight) throw new Error('On the canvas the panel stops at 80% of the window');
  const host = document.createElement('div'); host.id = 'field-figure-host'; document.body.appendChild(host);
  const group = panel().closest('.disclosure-group');
  try {
    const api = window.disclosureInterface(group);
    api.close('tall'); await delay(400); api.open('tall');
    await until(() => panel()?.clientHeight >= 3990, 'In a figure the panel is as tall as its picture');
  } finally { figure = size(); host.remove(); }
  return {ok: true, canvas, figure};
} catch (e) { return {ok: false, reason: String(e.message || e), canvas, figure}; }
