// Rehearse cue navigation and source reset in a disposable native starter.
// Captures come from its actual Electron windows.
// See dev_docs/testing/PRESENTATION_CAPTURES.md for the disposable-document setup.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {execFileSync} from 'node:child_process';
import {createHash} from 'node:crypto';
import {fileURLToPath} from 'node:url';
import {pause, until, connect, sockets} from './cdp.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const [endpoint, documentPath] = process.argv.slice(2);
assert.ok(endpoint && documentPath, 'Usage: node tools/presentation/rehearse-lessons.mjs http://127.0.0.1:29482 /tmp/workspace/docs-talk');
assert.ok(['localhost', '127.0.0.1'].includes(new URL(endpoint).hostname), 'CDP must be loopback');
const document = fs.realpathSync(documentPath);
const source = fs.readFileSync(path.join(document, 'present_talk_code_.kt'), 'utf8');
assert.equal(source, fs.readFileSync(path.join(root, 'templates/presentation/present_talk_code_.kt'), 'utf8'), 'Capture an unchanged disposable copy of this checkout’s starter');
const output = path.resolve(process.argv[4] || '/tmp/field-lesson-rehearsal');
fs.mkdirSync(output, {recursive: true});
const targets = async () => (await fetch(`${endpoint}/json/list`)).json();

try {
  const list = await until(targets, xs => xs.some(x => x.url.endsWith('/presentation-control.html')), 'presenter');
  const sourceIds = new Set(list.filter(x => x.url.includes('/index.html?file=')).map(x => x.id));
  const control = await connect(list.find(x => x.url.endsWith('/presentation-control.html')));
  const audience = await connect(list.find(x => x.url.endsWith('/presentation-audience.html')));
  const click = id => control.evaluate(`document.getElementById(${JSON.stringify(id)}).click()`);
  const status = () => control.evaluate('document.getElementById("status").textContent');
  const body = () => audience.evaluate('document.querySelector("iframe")?.contentDocument?.body.innerText');
  const settle = async () => {
    await until(targets, xs => !xs.some(x => x.url.startsWith('data:text/html,<html><style>html,body')), 'transition finished');
    assert.equal(await control.evaluate('document.getElementById("error").textContent'), '');
  };
  await control.evaluate(`[...document.querySelectorAll('#slides button.slide')].find(b=>b.dataset.slideTitle==='Predict a wave').click()`);
  await until(status, x => x.includes('Predict a wave') && x.includes('cue 0 / 2'), 'initial wave cue');
  await settle();
  await click('next');
  await until(status, x => x.includes('cue 1 / 2'), 'explanation');
  await settle();
  assert.ok((await body()).includes('Half the wavelength.'));
  const png = await audience.call('Page.captureScreenshot', {format: 'png'});
  fs.writeFileSync(path.join(output, 'wave-reveal.png'), Buffer.from(png.data, 'base64'));
  await click('previous');
  await until(status, x => x.includes('cue 0 / 2'), 'back to prediction');
  await settle();
  assert.ok((await body()).includes('Twice the frequency?'));
  await click('next');
  await until(status, x => x.includes('cue 1 / 2'), 'reveal again');
  await settle();
  await click('next');
  await until(status, x => x.includes('cue 2 / 2'), 'live experiment');
  await settle();
  const guests = await until(targets, xs => xs.filter(x => x.url.includes('/index.html?file=')).length >= 2, 'audience document');
  const guestTarget = guests.filter(x => x.url.includes('/index.html?file=') && !sourceIds.has(x.id));
  assert.equal(guestTarget.length, 1, 'one newly opened native audience document');
  let guest = await connect(guestTarget[0]);
  await until(() => guest.evaluate('typeof window.switchToProperty'), x => x === 'function', 'Field editor ready');
  await guest.evaluate('window.switchToProperty("present_wave_experiment", "code")');
  await until(() => guest.evaluate('window.globalEditor?.getModel()?.getValue()'), x => x?.includes('val frequency = 1.0'), 'baseline source');
  const original = fs.readFileSync(path.join(document, 'present_live_field_code_.kt'), 'utf8');
  await guest.evaluate(`(()=>{const e=window.globalEditor;const m=e.getModel();e.executeEdits('lesson-rehearsal',[{range:m.getFullModelRange(),text:m.getValue().replace('val frequency = 1.0','val frequency = 2.0')}]);return true})()`);
  await pause(700);
  const port = new URL(guests.find(x => x.url.includes('/index.html?file=')).url).port;
  execFileSync('uv', ['run', '--project', '.', '--group', 'backdoor', 'python', 'tools/field_session.py', 'call', '--port', port, '--no-reset', '--command', `open ${JSON.stringify(path.basename(document))}`, '--command', 'run present_wave_experiment'], {cwd:root, stdio:'pipe'});
  await until(() => guest.evaluate('document.querySelector("polyline")?.getAttribute("points")'), Boolean, 'wave output');
  const changedPoints = await guest.evaluate('document.querySelector("polyline").getAttribute("points")');
  await click('reset-checkpoint');
  await until(status, x => x.includes('cue 0 / 2'), 'explicit reset');
  await settle();
  await click('next'); await until(status, x => x.includes('cue 1 / 2'), 'repeat reveal'); await settle();
  await click('next'); await until(status, x => x.includes('cue 2 / 2'), 'repeat experiment'); await settle();
  const nextTargets = await targets();
  guest = await connect(nextTargets.find(x => x.url.includes('/index.html?file=') && !sourceIds.has(x.id)));
  await until(() => guest.evaluate('typeof window.switchToProperty'), x => x === 'function', 'reopened editor');
  await guest.evaluate('window.switchToProperty("present_wave_experiment", "code")');
  await until(() => guest.evaluate('window.globalEditor?.getModel()?.getValue()'), x => x?.includes('val frequency = 1.0'), 'restored source');
  await until(() => guest.evaluate('document.querySelector("polyline")?.getAttribute("points")'), Boolean, 'restored wave output');
  assert.notEqual(await guest.evaluate('document.querySelector("polyline").getAttribute("points")'), changedPoints);
  assert.equal(fs.readFileSync(path.join(document, 'present_live_field_code_.kt'), 'utf8'), original);
  await control.call('Emulation.setDeviceMetricsOverride', {width:1000,height:760,deviceScaleFactor:1,mobile:false});
  const controls = await control.call('Page.captureScreenshot', {format:'png'});
  fs.writeFileSync(path.join(output, 'wave-controls.png'), Buffer.from(controls.data, 'base64'));
  await control.call('Emulation.clearDeviceMetricsOverride');
  fs.writeFileSync(path.join(output, 'rehearsal.json'), JSON.stringify({passed:true, checks:['forward/back reveals','live editor source change','explicit source reset','setup rerun','unrelated source preserved'], sourceSha256:createHash('sha256').update(source).digest('hex'), slidesSha256:createHash('sha256').update(fs.readFileSync(path.join(document,'files/talk.slides.json'))).digest('hex'), pictures:['wave-reveal.png','wave-controls.png'].map(file=>({file,sha256:createHash('sha256').update(fs.readFileSync(path.join(output,file))).digest('hex')}))}, null, 2)+'\n');
  console.log('PASS: real Electron reveals, live editing, source reset, setup rerun and repeat lesson');
} finally { for (const socket of sockets) socket.close(); }
