'use strict';
// ------------------------------------------------------------------ command layer: what the chat agent (and anything else) can do to the UI
const r4 = v => v == null || !isFinite(v) ? null : +(+v).toPrecision(4);
function brushList() {
  return Object.entries(S.brushes).map(([k, [lo, hi, inv]]) => ({ axis: k, lo: isFinite(lo) ? r4(lo) : null, hi: isFinite(hi) ? r4(hi) : null, inverse: !!inv }));
}
function treeSummary() {
  if (!T.h || !T.frontier) return null;
  const st = nodeStats(T.h);
  const cl = [...T.frontier].map(f => ({ node: f, size: st.cnt[f], mean: r4(st.mean(f)) })).filter(c => c.size).sort((a, b) => (b.mean ?? -1e9) - (a.mean ?? -1e9));
  return { metric: $('#tree-metric').value, method: $('#tree-method').value, k: T.frontier.size, clusters: cl.slice(0, 16), zoomed: T.focus !== T.h._root };
}
function viewState() {
  const c = col(S.sortAxis);
  const tf = Object.fromEntries(Object.entries(S.tf).filter(([, v]) => v !== 'lin'));
  return {
    view: S.view, space: S.space, images: S.n, visible: S.order.length,
    sort: S.sortAxis, desc: S.sortDesc, color: S.colorAxis, filters: brushList(),
    id_filters: S.sets.map(s => ({ label: s.label, size: s.rows.size, inverse: s.inv })),
    transforms: tf, pinned: [...S.pinned], selection: [...S.sel].slice(0, 60), focus: S.focus,
    first: S.order.slice(0, 16).map(i => ({ id: S.ids[i], v: c ? r4(c[i]) : null })),
    user_axes: Object.fromEntries(Object.entries(S.exprs)), query_axes: Object.keys(S.query),
    map: { method: M.method, dim: M.dim, img: $('#map-img').checked, points: $('#map-points').checked, contours: $('#map-contours').checked },
    xy: { x: XY.x, y: XY.y, z: XY.z, contours: $('#xy-contours').checked, img: $('#xy-img').checked },
    pcp_axes: pcAxes(), tree: treeSummary(),
    target: { name: S.target.name, space: S.target.space || S.space, landmarks: S.target.landmarks, ranges: S.target.ranges, text: S.target.text, mix: S.target.mix, saved_id: S.target.id, description: $('#t-desc').textContent },
  };
}
function digest() {
  return { view: S.view, space: S.space, visible: S.order.length, of: S.n, sort: S.sortAxis, desc: S.sortDesc, filters: brushList(),
    id_filters: S.sets.length, selection: [...S.sel].slice(0, 12), focus: S.focus, landmarks: S.target.landmarks.length };
}
const need = (cond, msg) => { if (!cond) throw new Error(msg); };
const axisOk = k => need(col(k), `unknown axis ${k}`);
const setCheck = (sel, v) => { if (v != null) $(sel).checked = !!v; };
function summary(name) {
  const v = [...col(name)].filter(isFinite).sort((a, b) => a - b);
  const q = p => v.length ? r4(v[Math.min(v.length - 1, Math.round(p * (v.length - 1)))]) : null;
  return { axis: name, n: v.length, min: q(0), p05: q(0.05), p50: q(0.5), p95: q(0.95), max: q(1) };
}
function topRows(n, axes = []) {
  const c = col(S.sortAxis);
  return S.order.slice(0, n).map(i => {
    const row = { id: S.ids[i], name: S.cat.name[i], [S.sortAxis]: c ? r4(c[i]) : null };
    for (const a of axes) if (col(a)) row[a] = r4(col(a)[i]);
    return row;
  });
}
function snapCanvas(cv, maxW = 1280) {
  need(cv.width && cv.height, 'the explorer page is hidden or has no size, so there is nothing to capture');
  const s = Math.min(1, maxW / cv.width), o = document.createElement('canvas');
  o.width = Math.round(cv.width * s); o.height = Math.round(cv.height * s);
  const g = o.getContext('2d'); g.fillStyle = '#141414'; g.fillRect(0, 0, o.width, o.height);
  // plot views stack several canvases (background, back, sprites, front): composite them in order
  const layers = cv.parentElement?.classList.contains('plot') ? [...cv.parentElement.querySelectorAll('canvas')] : [cv];
  for (const c of layers) g.drawImage(c, 0, 0, o.width, o.height);
  return o.toDataURL('image/jpeg', 0.85);
}
function histogramSheet(axes) {
  const W = 500, H = 44, lab = 18, o = document.createElement('canvas');
  o.width = W; o.height = axes.length * (H + lab);
  const g = o.getContext('2d'); g.fillStyle = '#1e1e1e'; g.fillRect(0, 0, o.width, o.height);
  g.font = '12px monospace';
  axes.forEach((k, j) => {
    const cv = document.createElement('canvas'); cv.width = W; cv.height = H; drawHist(cv, k);
    const [lo, hi] = tinfo(k).dom;
    g.fillStyle = '#ccc'; g.fillText(`${k}  [${fmt(tinfo(k).inv(lo))} … ${fmt(tinfo(k).inv(hi))}]${tfOf(k) !== 'lin' ? ' ' + tfOf(k) : ''}`, 4, j * (H + lab) + 13);
    g.drawImage(cv, 0, j * (H + lab) + lab);
  });
  return o.toDataURL('image/png');
}
const settle = (ms = 120) => new Promise(r => setTimeout(r, ms));

const CMD = {
  async state() { return viewState(); },
  async view(a) {
    if (a.space) { need(S.spaces.includes(a.space), `unknown space ${a.space}`); S.space = a.space; $('#space').value = a.space; localStorage.setItem('novelty.space', a.space); }
    if (a.map) {
      if (a.map.method) { need(['umap', 'tsne', 'pca'].includes(a.map.method), 'map.method: umap|tsne|pca'); M.method = a.map.method; $$('#map-method a').forEach(x => x.classList.toggle('on', x.dataset.m === M.method)); }
      if (a.map.dim) { M.dim = +a.map.dim; $$('#map-dim a').forEach(x => x.classList.toggle('on', +x.dataset.d === M.dim)); }
      setCheck('#map-img', a.map.img); setCheck('#map-points', a.map.points); setCheck('#map-contours', a.map.contours);
    }
    if (a.xy) {
      if (a.xy.x) { axisOk(a.xy.x); XY.x = a.xy.x; }
      if (a.xy.y) { axisOk(a.xy.y); XY.y = a.xy.y; }
      if ('z' in a.xy) { if (a.xy.z) axisOk(a.xy.z); XY.z = a.xy.z || null; }
      setCheck('#xy-contours', a.xy.contours); setCheck('#xy-points', a.xy.points); setCheck('#xy-img', a.xy.img);
    }
    if (a.tree) {
      if (a.tree.metric != null) $('#tree-metric').value = a.tree.metric;
      if (a.tree.method) $('#tree-method').value = a.tree.method;
      if (a.tree.k) $('#tree-k').value = a.tree.k;
      T.frontier = null;
    }
    if (a.pcp_axes) { a.pcp_axes.forEach(axisOk); S.pinned = new Set(a.pcp_axes); PC.order = [...a.pcp_axes]; }
    if (a.side != null || a.rail != null) {
      need(a.side == null || ['inspect', 'target', 'chat', 'none'].includes(a.side), 'side: inspect | target | chat | none');
      const [rail, side] = panes();
      setPanes(a.rail ?? rail, a.side == null ? side : a.side !== 'none');
      if (a.side && a.side !== 'none') setSide(a.side);
    }
    setView(a.view || S.view);
    if (S.view === 'map') await drawMap();
    if (a.frame) {
      need(['all', 'selection'].includes(a.frame), 'frame: all | selection');
      if (S.view === 'xy') drawXy();
      need(frame(a.frame), 'frame works in the map and xy views');
      await settle(650);
    }
    if (S.view === 'tree') { await renderTree(); need(T.h, $('#tree-metric').title || 'tree failed'); }
    await settle(700);
    const st = viewState();
    return { view: st.view, space: st.space, visible: st.visible, map: st.map, xy: st.xy, tree: st.tree, pcp_axes: st.pcp_axes, side: panes()[1] ? curSide : 'none' };
  },
  async axes_config(a) {
    if (a.sort) { axisOk(a.sort); S.sortAxis = a.sort; }
    if (a.desc != null) S.sortDesc = !!a.desc;
    if (a.color !== undefined) { if (a.color) axisOk(a.color); S.colorAxis = a.color || null; }
    for (const [k, v] of Object.entries(a.transforms || {})) { axisOk(k); need(TF_CYCLE.includes(v), `transform ${v}: lin|log|rank`); S.tf[k] = v; }
    for (const k of a.pin || []) { axisOk(k); S.pinned.add(k); }
    for (const k of a.unpin || []) S.pinned.delete(k);
    localStorage.setItem('novelty.tf', JSON.stringify(S.tf));
    refresh();
    return { sort: S.sortAxis, desc: S.sortDesc, color: S.colorAxis, pinned: [...S.pinned], first: topRows(8) };
  },
  async filter(a) {
    const cl = a.clear;
    if (cl === 'all' || cl === 'brushes') S.brushes = {};
    if (cl === 'all' || cl === 'sets') S.sets = [];
    if (Array.isArray(cl)) for (const k of cl) delete S.brushes[k];
    for (const b of a.brushes || []) { axisOk(b.axis); S.brushes[b.axis] = [b.lo ?? -Infinity, b.hi ?? Infinity, !!b.inverse]; }
    if (a.ids && a.ids.length) {
      const rows = new Set(a.ids.map(id => S.row.get(id)).filter(i => i != null));
      addSet(a.ids_label || `ids (${rows.size})`, rows, a.ids_inverse);
    }
    refresh();
    return { visible: S.order.length, of: S.n, filters: brushList(), id_filters: S.sets.map(s => ({ label: s.label, size: s.rows.size, inverse: s.inv })) };
  },
  async add_axis(a) {
    const [name, expr] = splitName(a.expr);
    const out = await evalExpr(expr);   // throws with a readable message
    S.exprs[name] = a.expr; S.num[name] = out; out._t = Date.now();
    localStorage.setItem('novelty.exprs', JSON.stringify(S.exprs));
    if (a.sort) { S.sortAxis = name; S.sortDesc = true; }
    refresh();
    return { ...summary(name), first: a.sort ? topRows(8) : undefined };
  },
  async search(a) {
    let name;
    if (a.kind === 'similar') {
      need(a.ids && a.ids.length, 'similar needs ids');
      const space = a.space || S.space;
      const r = await api('/api/query', { kind: 'similar', space, positives: a.ids, negatives: a.negatives || [] });
      name = `≈${space} ${a.ids.slice(0, 4).map(i => '#' + i).join(' ')}${a.ids.length > 4 ? '…' : ''}`;
      setQuery(name, r.column);
    } else if (a.kind === 'text') {
      need(a.prompt, 'text needs prompt');
      const r = await api('/api/query', { kind: 'text', prompts: [a.prompt] });
      name = `text: ${a.prompt.slice(0, 40)}`; setQuery(name, r.column);
    } else if (a.kind === 'patch') {
      need(a.id != null && a.box && a.box.length === 4, 'patch needs id and box [x0,y0,x1,y1]');
      const r = await api('/api/query', { kind: 'patch', id: a.id, box: a.box });
      name = `▢ #${a.id} ${a.box.map(v => (+v).toFixed(2)).join(',')}`; setQuery(name, r.column); S.patchBoxes[name] = r.boxes;
    } else throw new Error('kind: similar | text | patch');
    refresh();
    return { axis: name, first: topRows(12) };
  },
  async select(a) {
    if (a.history) { need(['back', 'forward'].includes(a.history), 'history: back | forward'); need(goSel(SH.pos + (a.history === 'back' ? -1 : 1)), `no ${a.history} selection`); return { selection: [...S.sel], focus: S.focus, label: SH.list[SH.pos]?.label }; }
    if (a.ids) { S.sel = new Set(a.ids.filter(id => S.row.has(id))); SH.label = a.label || `chat (${S.sel.size})`; }
    if (a.focus != null) { need(S.row.has(a.focus), `no image #${a.focus}`); S.sel.add(a.focus); pick(a.focus, true); S.sel.add(a.focus); }
    else refresh();
    return { selection: [...S.sel], focus: S.focus };
  },
  async top(a) { return { sort: S.sortAxis, desc: S.sortDesc, visible: S.order.length, rows: topRows(Math.min(60, a.n || 12), a.axes || []) }; },
  async capture(a) {
    if (a.what === 'histograms') {
      const axes = (a.axes && a.axes.length ? a.axes : [...S.pinned]).filter(k => col(k)).slice(0, 16);
      need(axes.length, 'no axes to draw');
      return { __image: histogramSheet(axes), result: { axes } };
    }
    const cv = { map: '#map', xy: '#xy', pcp: '#pcp', tree: '#dendro' }[S.view];
    need(cv, 'the grid has no plot: use top + look to see images');
    await settle(300);
    return { __image: snapCanvas($(cv)), result: { view: S.view, ...(S.view === 'xy' ? { x: XY.x, y: XY.y } : {}), ...(S.view === 'map' ? { method: M.method, dim: M.dim, space: S.space } : {}) } };
  },
  async target(a) {
    const t = S.target;
    if (a.clear) { S.target = Object.assign(newTarget(), { name: a.name || '' }); S.refused = []; }
    const tt = S.target;
    if (a.name != null) tt.name = a.name;
    if (a.notes != null) tt.notes = a.notes;
    if (a.space) { need(S.spaces.includes(a.space), `unknown space ${a.space}`); tt.space = a.space; }
    for (const l of a.add_landmarks || []) {
      need(S.row.has(l.id), `no image #${l.id}`);
      const w = (l.w ?? 1) < 0 ? -1 : 1, ex = tt.landmarks.find(x => x.id === l.id);
      if (ex) ex.w = w; else tt.landmarks.push({ id: l.id, w });
    }
    if (a.remove_landmarks) tt.landmarks = tt.landmarks.filter(l => !a.remove_landmarks.includes(l.id));
    for (const [k, v] of Object.entries(a.ranges || {})) { axisOk(k); need(scorable(k), `a target can't score a range on ${k}: it is an expression, a search or a target's score, not a column of the corpus`); tt.ranges[k] = [v[0] ?? -1e30, v[1] ?? 1e30]; }
    for (const k of a.remove_ranges || []) delete tt.ranges[k];
    if (a.ranges_from_filters) $('#t-from-brush').onclick();
    for (const x of a.add_text || []) tt.text.push({ t: x.t, w: (x.w ?? 1) < 0 ? -1 : 1 });
    if (a.mix) Object.assign(tt.mix, a.mix);
    if (a.learned) { need(S.learned.has(a.learned), `no learned.${a.learned}`); tt.learned = a.learned; }
    clearTimeout(previewTimer);
    renderTarget();
    await previewTarget();
    if (a.rank && S.query['target*']) { S.sortAxis = 'target*'; S.sortDesc = true; refresh(); }
    if (a.save) await $('#t-save').onclick();
    setSide(curSide);
    return { name: tt.name, landmarks: tt.landmarks, ranges: tt.ranges, unscored_ranges: S.unscored, not_copied: a.ranges_from_filters ? S.refused : undefined, text: tt.text, mix: tt.mix, saved_id: tt.id, description: $('#t-desc').textContent, first: a.rank ? topRows(8) : undefined };
  },
};

// ------------------------------------------------------------------ chat pane
const CH = { ws: null, busy: false, cur: null, think: null, session: localStorage.getItem('novelty.chat.session' + PAGE_KEY), resumed: false, log: JSON.parse(localStorage.getItem('novelty.chat.log' + PAGE_KEY) || '[]') };
function chatSave() { localStorage.setItem('novelty.chat.log' + PAGE_KEY, JSON.stringify(CH.log.slice(-300))); }
function esc(s) { return s.replace(/[&<>]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[c])); }
function md(text) {
  const parts = text.split(/```/);
  return parts.map((p, k) => {
    if (k % 2) return `<pre>${esc(p.replace(/^\w*\n/, ''))}</pre>`;
    let h = esc(p);
    h = h.replace(/`([^`]+)`/g, '<code>$1</code>').replace(/\*\*([^*]+)\*\*/g, '<b>$1</b>');
    h = h.replace(/(^|[\s(\[,])#(\d+)\b/g, (m, pre, id) => `${pre}<a class="ref" data-id="${id}">#${id}</a>`);
    h = h.replace(/^\s*[-*] (.*)$/gm, '<span class="li">$1</span>');
    return h.replace(/\n/g, '<br>');
  }).join('');
}
function chatEntry(kind, html, extra) {
  const e = el('div', { class: `m ${kind}` });
  e.innerHTML = html;
  if (extra) e.append(extra);
  $('#chat-log').append(e);
  $('#chat-log').scrollTop = 1e9;
  return e;
}
function record(kind, payload) { CH.log.push({ kind, ...payload }); chatSave(); }
function idStrip(ids) {
  const s = el('div', { class: 'ids' });
  for (const id of ids) s.append(el('img', { src: thumbUrl(id), 'data-id': id, title: `#${id}` }));
  return s;
}
function toolLine(name, args, agent) {
  const a = Object.entries(args || {}).map(([k, v]) => `${k}=${typeof v === 'string' ? v : JSON.stringify(v)}`).join(' ');
  return `${agent ? '<span class="ag">⇢</span>' : ''}<span class="tn">${esc(name)}</span> ${esc(a.length > 160 ? a.slice(0, 160) + '…' : a)}`;
}
function replayLog() {
  $('#chat-log').replaceChildren();
  for (const m of CH.log) {
    if (m.kind === 'user') chatEntry('user', esc(m.text).replace(/\n/g, '<br>'));
    else if (m.kind === 'assistant') chatEntry('assistant', md(m.text));
    else if (m.kind === 'tool') chatEntry('tool', toolLine(m.name, m.args, m.agent));
    else if (m.kind === 'show') chatEntry('show', '', idStrip(m.ids));
    else if (m.kind === 'link') chatEntry('tool', `<a href="${m.href}">${esc(m.text)}</a>`);
    else if (m.kind === 'err') chatEntry('err', esc(m.text));
  }
}
function setBusy(b) { CH.busy = b; $('#chat-stop').classList.toggle('on', b); $('#chat-busy').classList.toggle('on', b); }
function chatConnect() {
  const ws = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws/chat`);
  CH.ws = ws;
  ws.onmessage = async ev => {
    const m = JSON.parse(ev.data);
    switch (m.type) {
      case 'text_start': CH.cur = null; break;
      case 'delta': {
        if (CH.think) { CH.think.remove(); CH.think = null; }
        if (!CH.cur) { CH.cur = { text: '', el: chatEntry('assistant', '') }; }
        CH.cur.text += m.text; CH.cur.el.innerHTML = md(CH.cur.text); $('#chat-log').scrollTop = 1e9;
        break;
      }
      case 'thinking': {
        if (!CH.think) CH.think = chatEntry('thinking', '');
        CH.think.textContent = (CH.think.textContent + m.text).slice(-400);
        break;
      }
      case 'tool':
        if (CH.cur) { record('assistant', { text: CH.cur.text }); CH.cur = null; }
        if (CH.think) { CH.think.remove(); CH.think = null; }
        chatEntry('tool', toolLine(m.name, m.args, m.agent)); record('tool', { name: m.name, args: m.args, agent: !!m.agent });
        break;
      case 'tool_error': chatEntry('err', esc(`${m.name}: ${m.error}`)); record('err', { text: `${m.name}: ${m.error}` }); break;
      case 'show': chatEntry('show', '', idStrip(m.ids)); record('show', { ids: m.ids }); break;
      case 'link': chatEntry('tool', `<a href="${m.href}">${esc(m.text)}</a>`); record('link', m); break;
      case 'ui_call': {
        const reply = { type: 'ui_result', id: m.id };
        try {
          if (m.command === 'confirm') { reply.ok = await chatConfirm(m.args.text); }
          else {
            const f = CMD[m.command]; if (!f) throw new Error(`no command ${m.command}`);
            flashUi();
            const r = await f(m.args || {});
            if (r && r.__image) { reply.image = r.__image; reply.result = r.result; } else reply.result = r;
            reply.ok = true;
          }
        } catch (e) { reply.ok = false; reply.error = e.message; }
        ws.send(JSON.stringify(reply));
        break;
      }
      case 'session': CH.session = m.id; localStorage.setItem('novelty.chat.session' + PAGE_KEY, m.id); break;
      case 'done':
        if (CH.cur) { record('assistant', { text: CH.cur.text }); CH.cur = null; }
        if (CH.think) { CH.think.remove(); CH.think = null; }
        if (m.session) { CH.session = m.session; localStorage.setItem('novelty.chat.session' + PAGE_KEY, m.session); }
        if (m.error) { const t = m.message || m.subtype || 'error'; chatEntry('err', esc(t)); record('err', { text: t }); }
        if (m.cost != null) $('#chat-cost').textContent = `$${(+m.cost).toFixed(3)}`;
        setBusy(false);
        break;
      case 'busy': break;
      case 'reset': CH.log = []; chatSave(); replayLog(); setBusy(false); break;
    }
  };
  const hello = () => JSON.stringify({ type: 'focus', page: PAGE, embed: EMBED });
  ws.onopen = () => ws.send(hello());
  ws.onclose = () => { setBusy(false); CH.resumed = false; setTimeout(chatConnect, 1500); };
}
function chatConfirm(text) {
  return new Promise(res => {
    const row = chatEntry('confirm', esc(text));
    const done = ok => { row.querySelectorAll('a.btn').forEach(b => b.remove()); row.append(el('span', { class: ok ? 'hl' : 'warn' }, ok ? ' ✓' : ' ✗')); res(ok); };
    row.append(el('span', {}, ' '), el('a', { class: 'btn', onclick: () => done(true) }, '✓'), el('a', { class: 'btn', onclick: () => done(false) }, '✗'));
  });
}
let flashT = null;
function flashUi() { const v = $('#view'); v.classList.add('driven'); clearTimeout(flashT); flashT = setTimeout(() => v.classList.remove('driven'), 900); }
function chatSend() {
  const ta = $('#chat-input'), text = ta.value.trim();
  if (!text || CH.busy || !CH.ws || CH.ws.readyState !== 1) return;
  ta.value = '';
  chatEntry('user', esc(text).replace(/\n/g, '<br>')); record('user', { text });
  const msg = { type: 'user', text, digest: digest() };
  if (!CH.resumed && CH.session) msg.resume = CH.session;
  CH.resumed = true;
  CH.ws.send(JSON.stringify(msg));
  setBusy(true);
}
$('#chat-input').addEventListener('keydown', e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); chatSend(); } });
$('#chat-send').onclick = chatSend;
$('#chat-stop').onclick = () => { if (CH.busy) CH.ws.send(JSON.stringify({ type: 'interrupt' })); };
$('#chat-reset').onclick = () => { CH.session = null; localStorage.removeItem('novelty.chat.session' + PAGE_KEY); CH.resumed = true; CH.ws.send(JSON.stringify({ type: 'reset' })); };
$('#chat-log').addEventListener('click', e => { const t = e.target.closest('[data-id]'); if (t) pick(+t.dataset.id, e.shiftKey); });
$('#chat-log').addEventListener('mouseover', e => { const t = e.target.closest('a.ref'); if (t) showHover(e.clientX, e.clientY, [+t.dataset.id], `#${t.dataset.id}`); });
$('#chat-log').addEventListener('mouseout', e => { if (e.target.closest('a.ref')) hideHover(); });
replayLog();
chatConnect();
// the page in use is the one outside agents (MCP) drive
for (const ev of ['focus', 'pointerdown']) window.addEventListener(ev, () => { if (CH.ws && CH.ws.readyState === 1 && document.visibilityState === 'visible') CH.ws.send(JSON.stringify({ type: 'focus', page: PAGE, embed: EMBED })); }, { passive: true });
