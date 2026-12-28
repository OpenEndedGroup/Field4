// Exercise the actual Electron windows. Run against a disposable starter workspace.
import assert from 'node:assert/strict';
import {pause, until, connect, sockets} from './cdp.mjs';

const native = process.argv.includes('--native');
const endpoint = process.argv[2]?.startsWith('http') ? process.argv[2] : 'http://127.0.0.1:29482';
const targets = async () => (await fetch(`${endpoint}/json/list`)).json();

try {
  const initial = await until(targets, list => list.some(target => target.url.endsWith(native ? '/presentation-control.html' : '/field-control.html')), 'presenter controls');
  const controlTarget = initial.find(target => target.url.endsWith(native ? '/presentation-control.html' : '/field-control.html'));
  assert.ok(controlTarget, 'Open the starter presentation in Electron first');
  const control = (await connect(controlTarget)).evaluate;
  const click = id => control(`document.getElementById(${JSON.stringify(id)}).click()`);
  const goto = cue => control(`[...document.querySelectorAll('#slides button')].find(button=>(button.dataset.slideTitle || button.textContent)===${JSON.stringify(cue)}).click()`);
  await until(() => control(`document.getElementById('status').textContent`), value => native ? /^\d+ \/ \d+ · \S/.test(value) : /· \S+:\S+/.test(value), 'presenter startup');

  await goto(native ? 'Field / present' : 'intro:intro');
  await until(() => control(`document.getElementById('status').textContent`), value => value.includes(native ? 'Field / present' : 'intro:intro'), 'intro cue');
  await until(targets, list => !list.some(target => target.url.startsWith('data:text/html,<html><style>html,body')), 'intro transition settles', 15000);
  await goto(native ? 'Field / present' : 'intro:intro');
  await pause(150);
  assert.equal((await targets()).filter(target => target.url.startsWith('data:text/html,<html><style>html,body')).length, 0,
    'Selecting the current cue must not leave a transition overlay');

  let observedFrames = 0;
  await goto(native ? 'A real webpage' : 'browser:web');
  const transition = await until(targets, list => list.find(target => target.url.startsWith('data:text/html,<html><style>html,body')), 'cross-fade overlay');
  const overlay = transition.find(target => target.url.startsWith('data:text/html,<html><style>html,body'));
  const inspectOverlay = (await connect(overlay)).evaluate;
  // The destination can spend several seconds loading before the fade starts.
  for (let frame = 0; frame < 500; frame++) {
    if (!(await targets()).some(target => target.id === overlay.id)) break;
    try {
      const state = await inspectOverlay(`document.body ? ({background:getComputedStyle(document.body).backgroundColor,opacity:Number(getComputedStyle(document.body).opacity),images:[...document.querySelectorAll('img,canvas')].map(image=>({hidden:image.hidden||getComputedStyle(image).display==='none'||getComputedStyle(image).visibility==='hidden',width:image.naturalWidth ?? image.width}))}) : null`);
      if (!state) { await pause(30); continue; }
      assert.ok(state.images.every(image => image.hidden || image.width > 0), 'Every visible transition image must be decoded');
      assert.ok(state.background !== 'rgb(0, 0, 0)' || state.images.some(image => !image.hidden && image.width > 0),
        'The overlay must stay transparent until its captured pixels are visible');
      assert.ok(Number.isFinite(state.opacity) && state.opacity >= 0 && state.opacity <= 1);
      observedFrames++;
    } catch (error) {
      if ((await targets()).some(target => target.id === overlay.id)) throw error;
    }
    await pause(30);
  }
  assert.ok(observedFrames > 0, 'The prepared transition frame must be inspectable');
  await until(targets, list => !list.some(target => target.id === overlay.id), 'overlay removal', 5000);
  assert.ok((await targets()).some(target => target.url === 'https://example.org/'), 'The website cue must open a native guest');

  const beforeField = new Set((await targets()).map(target => target.id));
  await goto(native ? 'A live Field document' : 'field:field');
  const withField = await until(targets, list => list.some(target => !beforeField.has(target.id) && target.url.includes('/index.html?file=')), 'Field audience client');
  const field = (await connect(withField.find(target => !beforeField.has(target.id) && target.url.includes('/index.html?file=')))).evaluate;
  await until(() => field(`typeof window.macroPaletteRun`), value => value === 'function', 'Field startup');
  await click('start-guide');
  await until(() => field(`window.currentSelectedCode?.map(box=>box.name)`), value => value?.includes('Live Field'), 'guide selection');
  await click('guide-next');
  await until(() => field(`document.body.innerText.includes('Make the next part live')`), Boolean, 'guide next step');
  await click('run-macro');
  await until(() => field(`!!document.querySelector('polyline') && document.querySelector('polyline').getBoundingClientRect().height>0`), Boolean, 'visible macro output');
  await click('show-guide');
  await until(() => field(`document.querySelector('#document-guide')?.hidden === false`), Boolean, 'Markdown notes');
  if (native) {
    await click('stop-guide');
    await goto('Keep teaching');
    await until(() => control(`document.getElementById('status').textContent`), value => value.includes('Keep teaching'), 'return to HTML');
    await goto('Field / present');
    await until(() => control(`document.getElementById('status').textContent`), value => value.includes('Field / present'), 'reverse navigation to HTML');
    await until(targets, list => !list.some(target => target.url.startsWith('data:text/html,<html><style>html,body')), 'reverse transition cleanup', 15000);
  }
  assert.equal(await control(`document.getElementById('error').textContent`), '');
  console.log(`PASS (${native ? 'Kotlin guide' : 'Motion Canvas'}): cue navigation, decoded cross-fade, native webpage, live Field document, interactive guide, macro output and Markdown notes`);
} catch (error) {
  console.error(error.stack || error);
  process.exitCode = 1;
} finally {
  for (const socket of sockets) socket.close();
}
