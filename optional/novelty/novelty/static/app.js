'use strict';
// ------------------------------------------------------------------ page: ?embed=1 inside a Field box, ?page=<id> names it
const QS = new URLSearchParams(location.search);
const EMBED = QS.has('embed') && QS.get('embed') !== '0';
// outside agents address a page by this id: a Field box passes field-<box uid>, a browser tab gets its own
const PAGE = QS.get('page') || sessionStorage.getItem('novelty.page') || `tab-${Math.random().toString(36).slice(2, 8)}`;
sessionStorage.setItem('novelty.page', PAGE);
const PAGE_KEY = QS.get('page') ? `.${QS.get('page')}` : '';   // a named page keeps its own conversation
if (EMBED) document.documentElement.classList.add('embed');

// ------------------------------------------------------------------ state
const S = {
  version: -1, n: 0, ids: [], row: new Map(), num: {}, cat: {}, axes: {},
  query: {},          // name -> Float64Array (results of server queries)
  exprs: {},          // name -> expression text
  brushes: {},        // axis -> [lo, hi]
  unscored: [],       // the target's ranges that its score leaves out
  refused: [],        // brushes that can't become ranges
  sets: [],           // [{label, rows:Set, inv}] lasso / cluster filters
  tf: Object.fromEntries(Object.entries(JSON.parse(localStorage.getItem('novelty.tf') || '{}')).filter(([, v]) => v === 'log' || v === 'rank')),
  distCache: {},
  pinned: new Set(),
  sortAxis: null, sortDesc: true, colorAxis: null,
  space: 'dino_norm', spaces: [], view: 'grid',
  sel: new Set(), focus: null,
  mask: null, order: [],
  patchBoxes: {},     // query column name -> boxes per row
  layouts: {}, hier: {},
  target: newTarget(), targets: [],
  learned: new Map(), learnedRev: '', failedPacks: {},   // learned score name -> its report
  like: localStorage.getItem('novelty.like') || 'like',  // the one ♥ and ✕ write to
  thumbs: new Map(),
};
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const el = (tag, attrs = {}, ...kids) => {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === 'class') e.className = v; else if (k.startsWith('on')) e.addEventListener(k.slice(2), v); else if (v != null) e.setAttribute(k, v);
  }
  for (const k of kids) if (k != null) e.append(k instanceof Node ? k : document.createTextNode(k));
  return e;
};
const api = async (path, body, method) => {
  if (path !== '/api/status' && typeof fastPoll === 'function') fastPoll();
  const r = await fetch(path, body === undefined ? { method: method || 'GET' } : { method: method || 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body) });
  if (!r.ok) throw new Error((await r.text()).slice(0, 200));
  return r.json();
};
const fmt = v => v == null || !isFinite(v) ? '—' : Math.abs(v) >= 1000 ? v.toFixed(0) : Math.abs(v) >= 10 ? v.toFixed(1) : Math.abs(v) >= 0.01 || v === 0 ? v.toFixed(3) : v.toExponential(1);
const thumbUrl = id => `/thumb/${id}`;
function newTarget() { return { id: null, name: '', notes: '', space: null, landmarks: [], ranges: {}, text: [], learned: null, mix: { sim: 1, ranges: 1, text: 0.5, learned: 0 } }; }

// ------------------------------------------------------------------ columns
function col(name) {
  return S.query[name] || S.num[name] || null;
}
function allAxes() {
  return [...Object.keys(S.query), ...Object.keys(S.num)];
}
function groupOf(k) {
  if (S.query[k]) return k.startsWith('target') ? 'target' : 'query';
  if (k in S.exprs) return 'ƒ';
  if (k.startsWith('target.')) return 'target';
  if (k.startsWith('front.') || k.startsWith('nov.')) return 'novelty';
  if (k.startsWith('learned.')) return 'learned';
  if (k.startsWith('score.')) return 'score';
  if (k.startsWith('boring')) return 'boring';
  if (k.startsWith('raw.')) return 'levels · contrast · colour';
  if (k.startsWith('norm.')) return 'structure (levels-normalised)';
  if (/^(edge|cover|lum|sat)\./.test(k)) return 'regions';
  if (/^(lane|parent|sweep|meta|upload)\./.test(k)) return 'recipe';
  return 'file';
}
const GROUP_ORDER = ['query', 'target', 'ƒ', 'learned', 'novelty', 'score', 'boring', 'structure (levels-normalised)', 'levels · contrast · colour', 'regions', 'recipe', 'file'];

function rankCol(c) {
  const idx = [...c.keys()].filter(i => isFinite(c[i])).sort((a, b) => c[a] - c[b]);
  const r = new Float64Array(c.length).fill(NaN);
  idx.forEach((i, k) => r[i] = idx.length > 1 ? k / (idx.length - 1) : 0.5);
  return r;
}
function zCol(c) {
  let s = 0, s2 = 0, n = 0;
  for (const v of c) if (isFinite(v)) { s += v; s2 += v * v; n++; }
  const m = s / n, sd = Math.sqrt(Math.max(1e-18, s2 / n - m * m));
  return c.map(v => (v - m) / sd);
}
// ------------------------------------------------------------------ expression language (whole columns)
//   interest = (1 - boring) * rank(front.dino_norm)
//   z(d(clip, #12)) - z(d(clip, #40))       d(space?, #id | sel | lm, ...) = mean distance; dmin = nearest
//   if(norm.coverage > 0.3, norm.edge, 0)    `any name with spaces` in backticks
const isCol = v => v instanceof Float64Array;
const at = (v, i) => isCol(v) ? v[i] : v;
const asCol = v => isCol(v) ? v : new Float64Array(S.n).fill(v);
const map1 = (x, f) => isCol(x) ? x.map(f) : f(x);
function map2(a, b, f) {
  if (!isCol(a) && !isCol(b)) return f(a, b);
  const out = new Float64Array(S.n);
  for (let i = 0; i < S.n; i++) out[i] = f(at(a, i), at(b, i));
  return out;
}
const finite = c => [...asCol(c)].filter(isFinite);
const quant = (c, p) => { const v = finite(c).sort((a, b) => a - b); return v.length ? v[Math.min(v.length - 1, Math.max(0, Math.round(p * (v.length - 1))))] : NaN; };
const EXPR_FNS = {
  rank: c => rankCol(asCol(c)), z: c => zCol(asCol(c)),
  norm: c => { const lo = quant(c, 0), hi = quant(c, 1); return map1(c, v => (v - lo) / ((hi - lo) || 1)); },
  abs: x => map1(x, Math.abs), log: x => map1(x, Math.log), log1p: x => map1(x, Math.log1p), exp: x => map1(x, Math.exp),
  sqrt: x => map1(x, Math.sqrt), sign: x => map1(x, Math.sign), floor: x => map1(x, Math.floor),
  pow: (a, b) => map2(a, b, Math.pow),
  min: (...a) => a.reduce((p, q) => map2(p, q, Math.min)), max: (...a) => a.reduce((p, q) => map2(p, q, Math.max)),
  clip: (x, lo, hi) => map2(map2(x, lo, Math.max), hi, Math.min),
  if: (c, a, b) => { const out = new Float64Array(S.n); for (let i = 0; i < S.n; i++) out[i] = at(c, i) ? at(a, i) : at(b, i); return out; },
  isnan: x => map1(x, v => isNaN(v) ? 1 : 0), fill: (x, v) => map2(x, v, (a, b) => isNaN(a) ? b : a),
  mean: x => { const v = finite(x); return v.reduce((a, b) => a + b, 0) / v.length; },
  std: x => { const v = finite(x), m = v.reduce((a, b) => a + b, 0) / v.length; return Math.sqrt(v.reduce((a, b) => a + (b - m) ** 2, 0) / v.length); },
  pct: (x, p) => quant(x, p / 100),
};
const DIST_FNS = { d: 'mean', dmin: 'min', sim: 'mean' };
const CONSTS = { pi: Math.PI, e: Math.E, nan: NaN, inf: Infinity };
const knownName = k => !!(col(k) || EXPR_FNS[k] || DIST_FNS[k] || CONSTS[k] != null || S.spaces.includes(k) || k === 'sel' || k === 'lm');
function exprTokens(s) {
  const re = /\s*(?:(\d+\.?\d*(?:[eE][-+]?\d+)?|\.\d+)|#(\d+)|`([^`]+)`|([A-Za-z_≈▢σ][\w.\-*≈▢σ]*)|(<=|>=|==|!=|&&|\|\||[-+*\/^%<>!(),]))/y;
  const out = [];
  let i = 0;
  while (i < s.length) {
    if (/^\s*$/.test(s.slice(i))) break;
    re.lastIndex = i;
    const m = re.exec(s);
    if (!m) throw new Error(`can't read “${s.slice(i, i + 8)}”`);
    if (m[1]) out.push({ t: 'num', v: parseFloat(m[1]) });
    else if (m[2]) out.push({ t: 'ref', v: +m[2] });
    else if (m[3]) out.push({ t: 'name', v: m[3] });
    else if (m[4]) {
      // names may contain - and * (parent.storm-warm, target*): take the longest known prefix
      let name = m[4];
      while (!knownName(name) && /[-*]/.test(name)) name = name.slice(0, Math.max(name.lastIndexOf('-'), name.lastIndexOf('*')));
      out.push({ t: 'name', v: name });
      re.lastIndex = m.index + m[0].length - (m[4].length - name.length);
    } else out.push({ t: 'op', v: m[5] });
    i = re.lastIndex;
  }
  out.push({ t: 'end' });
  return out;
}
const BIN = { '||': 1, '&&': 2, '==': 3, '!=': 3, '<': 4, '>': 4, '<=': 4, '>=': 4, '+': 5, '-': 5, '*': 6, '/': 6, '%': 6, '^': 7 };
function parseExpr(src) {
  const tk = exprTokens(src);
  let p = 0;
  const peek = () => tk[p], next = () => tk[p++];
  const expect = v => { const t = next(); if (t.v !== v) throw new Error(`expected ${v}`); };
  function expr(rbp) {
    let left = nud(next());
    while (peek().t === 'op' && BIN[peek().v] > rbp) {
      const op = next().v;
      left = { t: 'bin', op, l: left, r: expr(op === '^' ? BIN[op] - 1 : BIN[op]) };
    }
    return left;
  }
  function nud(t) {
    if (t.t === 'end') throw new Error('incomplete');
    if (t.t === 'num' || t.t === 'ref') return t;
    if (t.t === 'op' && (t.v === '-' || t.v === '!')) return { t: 'un', op: t.v, x: expr(6.5) };
    if (t.t === 'op' && t.v === '(') { const e = expr(0); expect(')'); return e; }
    if (t.t === 'name') {
      if (peek().v === '(') {
        next();
        const args = [];
        if (peek().v !== ')') for (;;) { args.push(expr(0)); if (peek().v === ',') { next(); continue; } break; }
        expect(')');
        return { t: 'call', f: t.v, args };
      }
      return t;
    }
    throw new Error(`unexpected ${t.v}`);
  }
  const e = expr(0);
  if (peek().t !== 'end') throw new Error(`unexpected ${peek().v}`);
  return e;
}
async function resolveDistances(ast) {
  const calls = [];
  (function walk(a) {
    if (!a || typeof a !== 'object') return;
    if (a.t === 'call' && DIST_FNS[a.f]) calls.push(a);
    for (const v of Object.values(a)) if (Array.isArray(v)) v.forEach(walk); else if (v && typeof v === 'object') walk(v);
  })(ast);
  for (const c of calls) {
    let space = S.space, ids = [];
    for (const a of c.args) {
      if (a.t === 'name' && S.spaces.includes(a.v)) space = a.v;
      else if (a.t === 'ref') ids.push(a.v);
      else if (a.t === 'name' && a.v === 'sel') ids.push(...S.sel);
      else if (a.t === 'name' && a.v === 'lm') ids.push(...S.target.landmarks.filter(l => l.w > 0).map(l => l.id));
      else throw new Error(`${c.f}() takes a space and #ids / sel / lm`);
    }
    if (!ids.length) throw new Error(`${c.f}() needs images`);
    const key = `${S.version}|${space}|${DIST_FNS[c.f]}|${ids.join(',')}`;
    if (!S.distCache[key]) {
      const r = await api('/api/distance', { space, ids, agg: DIST_FNS[c.f] });
      S.distCache[key] = Float64Array.from(r.column, x => x == null ? NaN : x);
    }
    c.value = c.f === 'sim' ? S.distCache[key].map(v => -v) : S.distCache[key];
  }
}
const BINF = {
  '+': (a, b) => a + b, '-': (a, b) => a - b, '*': (a, b) => a * b, '/': (a, b) => a / b, '%': (a, b) => a % b, '^': Math.pow,
  '<': (a, b) => +(a < b), '>': (a, b) => +(a > b), '<=': (a, b) => +(a <= b), '>=': (a, b) => +(a >= b),
  '==': (a, b) => +(a === b), '!=': (a, b) => +(a !== b), '&&': (a, b) => +(a && b), '||': (a, b) => +(a || b),
};
function evalAst(a) {
  switch (a.t) {
    case 'num': return a.v;
    case 'ref': throw new Error(`#${a.v} only inside d()`);
    case 'name': {
      if (CONSTS[a.v] != null) return CONSTS[a.v];
      const c = col(a.v); if (!c) throw new Error(`unknown ${a.v}`); return c;
    }
    case 'un': { const x = evalAst(a.x); return a.op === '-' ? map1(x, v => -v) : map1(x, v => +!v); }
    case 'bin': return map2(evalAst(a.l), evalAst(a.r), BINF[a.op]);
    case 'call': {
      if (DIST_FNS[a.f]) return a.value;
      const f = EXPR_FNS[a.f]; if (!f) throw new Error(`unknown ${a.f}()`);
      return f(...a.args.map(evalAst));
    }
  }
}
function splitName(text) {
  const m = text.match(/^\s*([^=<>!()]+?)\s*=(?!=)(.*)$/s);
  return m ? [m[1].trim(), m[2].trim()] : [text.trim(), text.trim()];
}
async function evalExpr(expr) {
  const ast = parseExpr(expr);
  await resolveDistances(ast);
  const v = evalAst(ast);
  return Float64Array.from(asCol(v));
}
function flash(input, msg) {
  input.classList.add('warn'); input.title = msg || '';
  setTimeout(() => input.classList.remove('warn'), 1200);
}
async function addExpr(text, quiet) {
  const [name, expr] = splitName(text);
  try {
    const out = await evalExpr(expr);
    S.exprs[name] = text;
    S.num[name] = out;
    out._t = Date.now();
    localStorage.setItem('novelty.exprs', JSON.stringify(S.exprs));
    if (!quiet) { S.sortAxis = name; refresh(); }
    $('#expr').title = '';
    return true;
  } catch (e) { if (!quiet) flash($('#expr'), e.message); return false; }
}


// ------------------------------------------------------------------ data
async function loadTable() {
  const t = await api('/api/table');
  S.version = t.version; S.ids = t.ids; S.n = t.ids.length; S.axes = t.axes; S.cat = t.cat;
  S.row = new Map(t.ids.map((id, i) => [id, i]));
  S.num = {};
  for (const [k, v] of Object.entries(t.num)) S.num[k] = Float64Array.from(v, x => x == null ? NaN : x);
  S.learned = new Map(t.learned.map(r => [r.name, r])); S.learnedRev = t.learned_rev; S.failedPacks = t.failed_packs;
  S.query = {}; S.patchBoxes = {}; S.distCache = {};
  S.layouts = {}; S.hier = {};
  const saved = JSON.parse(localStorage.getItem('novelty.exprs') || 'null') || { interest: 'interest = (1 - boring) * rank(nov.' + S.space + ')' };
  // the first default ranked by front.*, which is empty until a second batch arrives: move it to nov.*
  if (/^interest = \(1 - boring\) \* rank\(front\.\w+\)$/.test(saved.interest || '')) saved.interest = 'interest = (1 - boring) * rank(nov.' + S.space + ')';
  for (const e of Object.values(saved)) await addExpr(e, true);
  if (!S.sortAxis || !col(S.sortAxis)) S.sortAxis = S.num.interest ? 'interest' : 'added';
  for (const id of [...S.sel]) if (!S.row.has(id)) S.sel.delete(id);
  if (S.focus != null && !S.row.has(S.focus)) S.focus = null;
  $('#count').textContent = `${S.n}`;
  refresh();
  if (S.target.landmarks.length || Object.keys(S.target.ranges).length || S.target.mix.learned) previewTarget();
}

function computeMask() {
  S.maskV = (S.maskV || 0) + 1;  // sprite layers rebuild their per-row data when this moves
  const m = new Uint8Array(S.n).fill(1);
  for (const [k, [lo, hi, inv]] of Object.entries(S.brushes)) {
    const c = col(k); if (!c) continue;
    for (let i = 0; i < S.n; i++) if ((c[i] >= lo && c[i] <= hi) === !!inv) m[i] = 0;
  }
  for (const st of S.sets) for (let i = 0; i < S.n; i++) if (st.rows.has(i) === st.inv) m[i] = 0;
  S.mask = m;
  const c = col(S.sortAxis);
  const idx = [];
  for (let i = 0; i < S.n; i++) if (m[i]) idx.push(i);
  if (c) idx.sort((a, b) => {
    const va = c[a], vb = c[b];
    if (!isFinite(va)) return 1; if (!isFinite(vb)) return -1;
    return S.sortDesc ? vb - va : va - vb;
  });
  S.order = idx;
}

function refresh() {
  S.stale = false;
  computeMask();
  renderChips();
  renderAxes();
  renderSortLabel();
  if (S.view === 'grid') renderGrid(true);
  if (S.view === 'map') drawMap();
  if (S.view === 'tree') renderTree();
  if (S.view === 'xy') { fillXySelects(); drawXy(); }
  if (S.view === 'pcp') drawPc();
  fillColorSelect();
  recordSel();
}

// ------------------------------------------------------------------ axes rail
const H_BINS = 48;
function domain(c) {
  const v = [...c].filter(isFinite).sort((a, b) => a - b);
  if (!v.length) return [0, 1];
  const lo = v[Math.floor(v.length * 0.005)], hi = v[Math.min(v.length - 1, Math.ceil(v.length * 0.995) - 1)];
  return lo === hi ? [lo - 0.5, hi + 0.5] : [lo, hi];
}
const domains = new Map();
function axisDomain(k) {
  const key = k + ':' + S.version + ':' + (col(k)?._t || '');
  if (!domains.has(key)) domains.set(key, domain(col(k)));
  return domains.get(key);
}
// One canvas per axis for the life of the page, with a 2D context only once its row has been in view, and pixels
// only while it is: a browser drops the contexts of a page that holds hundreds.
const HIST = new Map();  // axis -> canvas
const histSeen = new IntersectionObserver(es => {
  for (const { target: cv, isIntersecting: on } of es) {
    if (on && col(cv._k)) { cv.width = 500; cv.height = 44; drawHist(cv, cv._k); }
    else if (cv.width) cv.width = cv.height = 0;
  }
}, { root: $('#axes'), rootMargin: '200px' });
function histCanvas(k) {
  let cv = HIST.get(k);
  if (!cv) { cv = el('canvas', { width: 0, height: 0 }); cv._k = k; brushable(cv, k); HIST.set(k, cv); }
  return cv;
}
let restoring = false;
document.addEventListener('contextrestored', () => {   // the browser gave dropped canvases back, blank
  if (!restoring) { restoring = true; requestAnimationFrame(() => { restoring = false; refresh(); }); }
}, true);
function renderAxes() {
  const box = $('#axes');
  histSeen.disconnect();
  for (const k of HIST.keys()) if (!col(k)) HIST.delete(k);
  const filt = $('#axis-filter').value.trim().toLowerCase();
  const keys = allAxes().filter(k => !filt || k.toLowerCase().includes(filt) || (S.axes[k]?.label || '').toLowerCase().includes(filt));
  const groups = {};
  for (const k of keys) (groups[groupOf(k)] = groups[groupOf(k)] || []).push(k);
  box.replaceChildren();
  for (const g of GROUP_ORDER) {
    if (!groups[g]) continue;
    box.append(el('div', { class: 'group' }, g));
    for (const k of groups[g]) box.append(axisRow(k));
    if (g === 'score') failed(box);
  }
  if (!groups.score) failed(box);
  for (const cv of $$('canvas', box)) histSeen.observe(cv);  // reports every row once, which draws those in view
}
// a pack that could not run: its name struck out, the reason on hover, a click to try again
function failed(box) {
  for (const [n, why] of Object.entries(S.failedPacks)) box.append(el('div', { class: 'axis' }, el('div', { class: 'nm warn', title: why },
    el('span', { class: 'k', onclick: () => api('/api/packs/run', {}).then(poll) }, `score.${n}`), el('span', { class: 'v' }, '×'))));
}
function axisRow(k) {
  const c = col(k);
  const focusVal = S.focus != null ? c[S.row.get(S.focus)] : null;
  const isQ = !!S.query[k] || k in S.exprs, auc = k.startsWith('learned.') ? heldOut(S.learned.get(k.slice(8))) : '';
  const r = el('div', { class: 'axis' + (S.sortAxis === k ? ' sort' : '') + (S.colorAxis === k ? ' color' : ''), title: S.axes[k] ? `${S.axes[k].label}  ·  ${S.axes[k].low} ↔ ${S.axes[k].high}` : k },
    el('div', { class: 'nm' },
      el('span', { class: 'pin' + (S.pinned.has(k) ? ' on' : ''), title: S.pinned.has(k) ? 'a pcp column: click to remove' : 'make it a pcp column', onclick: () => { togglePin(k); } }, '·'),
      el('span', { class: 'k', onclick: e => { if (e.altKey) S.colorAxis = k; else if (S.sortAxis === k) S.sortDesc = !S.sortDesc; else S.sortAxis = k; refresh(); } }, k),
      auc ? el('span', { class: 'ho' }, auc) : null,
      el('span', { class: 'v' }, focusVal != null ? fmt(focusVal) : ''),
      el('span', { class: 'tf' + (tfOf(k) !== 'lin' ? ' on' : ''), title: 'transform', onclick: () => cycleTf(k) }, tfOf(k)),
      isQ ? el('span', { class: 'x', onclick: () => removeAxis(k) }, '×') : null));
  r.append(histCanvas(k));
  return r;
}
// pinned axes are the pcp's columns. The first pin adds to the default columns on screen rather than
// replacing them all with one; unpinning the last returns to the defaults.
function togglePin(k) {
  if (S.pinned.has(k)) S.pinned.delete(k);
  else { if (!S.pinned.size) for (const d of PC_DEFAULT()) S.pinned.add(d); S.pinned.add(k); }
  renderAxes(); if (S.view === 'pcp') schedulePc();
}
function removeAxis(k) {
  delete S.query[k]; delete S.num[k]; delete S.brushes[k]; delete S.patchBoxes[k];
  if (k in S.exprs) { delete S.exprs[k]; localStorage.setItem('novelty.exprs', JSON.stringify(S.exprs)); }
  if (S.sortAxis === k) S.sortAxis = 'added';
  refresh();
}
function drawHist(cv, k) {
  const t = tinfo(k), c = t.c, [lo, hi] = t.dom;
  const g = cv.getContext('2d'), W = cv.width, H = cv.height;
  const all = new Float64Array(H_BINS), vis = new Float64Array(H_BINS);
  const bin = v => Math.max(0, Math.min(H_BINS - 1, Math.floor((v - lo) / (hi - lo) * H_BINS)));
  for (let i = 0; i < S.n; i++) { const v = c[i]; if (!isFinite(v)) continue; const b = bin(v); all[b]++; if (S.mask[i]) vis[b]++; }
  const mx = Math.max(1, ...all);
  g.clearRect(0, 0, W, H);
  const bw = W / H_BINS;
  const hgt = v => Math.sqrt(v / mx) * (H - 6);
  const sub = S.order.length < S.n;  // a filtered subset shows in cyan over the whole corpus
  for (let b = 0; b < H_BINS; b++) {
    g.fillStyle = '#333'; g.fillRect(b * bw + 1, H - hgt(all[b]), bw - 2, hgt(all[b]));
    g.fillStyle = sub ? '#1fa9bd' : '#8a8a8a'; g.fillRect(b * bw + 1, H - hgt(vis[b]), bw - 2, hgt(vis[b]));
  }
  const X = v => Math.max(0, Math.min(W, (t.fwd(v) - lo) / (hi - lo) * W));
  const Xr = v => isFinite(v) ? X(v) : (v > 0 ? W : 0);
  const br = S.brushes[k];
  if (br) {
    const a = Xr(br[0]), b = Xr(br[1]);
    if (br[2]) { g.fillStyle = yeA(0.07); g.fillRect(a, 0, b - a, H); g.strokeStyle = YE; g.lineWidth = 2; g.setLineDash([4, 3]); g.beginPath(); g.moveTo(a, H - 1); g.lineTo(b, H - 1); g.stroke(); g.setLineDash([]); }  // inverse: excluded, dashed
    else { g.fillStyle = yeA(0.16); g.fillRect(a, 0, b - a, H); g.fillStyle = YE; g.fillRect(a, H - 2, b - a, 2); }
  }
  const tr = S.target.ranges[k];
  if (tr && curSide === 'target') { g.fillStyle = YE; g.fillRect(Xr(tr[0]), 0, Xr(tr[1]) - Xr(tr[0]), 2); }  // a target's range: a line along the top
  const raw = col(k);
  g.fillStyle = CY;
  for (const l of S.target.landmarks) { const i = S.row.get(l.id); if (i != null && isFinite(raw[i])) g.fillRect(X(raw[i]) - 1, 0, 2, l.w > 0 ? 8 : 4); }
  if (S.focus != null) { const v = raw[S.row.get(S.focus)]; if (isFinite(v)) { g.fillStyle = CY; g.fillRect(X(v) - 1, 0, 2, H); } }
}
function brushable(cv, k) {
  let x0 = null, inv = false;
  // positions are in transformed units; brushes are stored raw
  const tval = e => { const r = cv.getBoundingClientRect(); const [lo, hi] = tinfo(k).dom; return lo + (hi - lo) * Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)); };
  const set = (a, b) => {
    const t = tinfo(k), [lo, hi] = t.dom;
    const ta = Math.min(a, b), tb = Math.max(a, b);
    S.brushes[k] = [ta <= lo ? -Infinity : t.inv(ta), tb >= hi ? Infinity : t.inv(tb), inv];
  };
  const move = e => { set(x0, tval(e)); computeMask(); drawHist(cv, k); };
  const up = e => {
    window.removeEventListener('mousemove', move); window.removeEventListener('mouseup', up);
    if (Math.abs(tval(e) - x0) < 1e-12) delete S.brushes[k];
    refresh();
  };
  cv.addEventListener('mousedown', e => {
    x0 = tval(e); inv = e.altKey; e.preventDefault();
    window.addEventListener('mousemove', move); window.addEventListener('mouseup', up);
  });
  cv.addEventListener('dblclick', () => { delete S.brushes[k]; refresh(); });
}
function renderChips() {
  const box = $('#chips'); box.replaceChildren();
  for (const [k, br] of Object.entries(S.brushes)) {
    const [lo, hi, inv] = br;
    box.append(el('span', { class: 'chip b' + (inv ? ' inv' : ''), title: k },
      el('span', { onclick: () => { br[2] = !inv; refresh(); } }, `${inv ? '¬' : ''}${k} ${isFinite(lo) ? fmt(lo) : '…'}–${isFinite(hi) ? fmt(hi) : '…'}`),
      el('span', { class: 'cx', onclick: () => { delete S.brushes[k]; refresh(); } }, '×')));
  }
  for (const st of S.sets) box.append(el('span', { class: 'chip s' + (st.inv ? ' inv' : '') },
    el('span', { onclick: () => { st.inv = !st.inv; refresh(); } }, `${st.inv ? '¬' : ''}${st.label.replace(/^¬/, '')}`),
    el('span', { class: 'cx', onclick: () => { S.sets = S.sets.filter(x => x !== st); refresh(); } }, '×')));
  if (S.sel.size > 1) box.append(el('span', { class: 'chip', onclick: () => { S.sel.clear(); refresh(); } }, `${S.sel.size} sel`));
}
function renderSortLabel() {
  $('#sort-label').textContent = (S.sortAxis || '') + (S.stale ? ' ⟲' : '');
  $('#sort-label').classList.toggle('go', !!S.stale);
  $('#sort-dir').textContent = S.sortDesc ? '↓' : '↑';
  $('#tree-sort').textContent = S.sortAxis || '';
}

// ------------------------------------------------------------------ grid (virtualised)
let gridGeom = null;
function renderGrid(reset, again = 0) {
  const sc = $('#grid-scroll'), cell = +$('#cell').value;
  const cs = getComputedStyle(sc), W = sc.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight) - 1, cols = Math.max(1, Math.floor(W / cell)), cw = W / cols, ch = cw * 0.78;
  const rows = Math.ceil(S.order.length / cols);
  $('#grid-spacer').style.height = rows * ch + 'px';
  if (sc.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight) - 1 !== W && again < 2) return renderGrid(reset, again + 1);  // a scrollbar came or went: measure again
  if (reset) sc.scrollTop = reset === 'keep' ? sc.scrollTop : sc.scrollTop;
  gridGeom = { cols, cw, ch };
  $('#grid-n').textContent = S.order.length === S.n ? '' : `${S.order.length}`;
  const top = sc.scrollTop, r0 = Math.max(0, Math.floor(top / ch) - 2), r1 = Math.min(rows, Math.ceil((top + sc.clientHeight) / ch) + 2);
  const g = $('#grid'); g.replaceChildren();
  const c = col(S.sortAxis), boxes = S.patchBoxes[S.sortAxis];
  const lm = new Map(S.target.landmarks.map(l => [l.id, l.w])), liked = likes();
  for (let r = r0; r < r1; r++) for (let q = 0; q < cols; q++) {
    const k = r * cols + q; if (k >= S.order.length) break;
    const i = S.order[k], id = S.ids[i];
    const d = el('div', { class: 'cell' + (S.sel.has(id) ? ' sel' : '') + (S.focus === id ? ' focus' : '') + (lm.has(id) ? (lm.get(id) > 0 ? ' lm-p' : ' lm-n') : ''), 'data-id': id });
    d.style.cssText = `left:${q * cw + 1}px;top:${r * ch + 1}px;width:${cw - 2}px;height:${ch - 2}px`;
    d.append(el('img', { src: thumbUrl(id), loading: 'lazy', draggable: 'false' }));
    if (c && cell >= 90) d.append(el('span', { class: 'lab' }, fmt(c[i])));
    if (cell >= 90 || liked[id]) d.append(el('span', { class: 'lk' }, ...LIKE.map(([g, w]) => el('a', { 'data-w': w, class: liked[id] === w ? 'on' : '' }, g))));
    if (boxes && boxes[i]) {
      const b = boxes[i], pb = el('div', { class: 'pbox' });
      pb.style.cssText = `left:${b[0] * 100}%;top:${b[1] * 100}%;width:${(b[2] - b[0]) * 100}%;height:${(b[3] - b[1]) * 100}%`;
      d.append(pb);
    }
    g.append(d);
  }
}
$('#grid-scroll').addEventListener('scroll', () => renderGrid(false));
$('#cell').addEventListener('input', () => renderGrid(false));
$('#grid').addEventListener('click', e => {
  const d = e.target.closest('.cell'); if (!d) return;
  if (e.target.dataset.w) { like([+d.dataset.id], +e.target.dataset.w); return; }
  pick(+d.dataset.id, e.shiftKey || e.metaKey);
});
$('#sort-label').onclick = () => { if (S.stale) refresh(); };
$('#sort-dir').onclick = () => { S.sortDesc = !S.sortDesc; refresh(); };

// ------------------------------------------------------------------ selection history: back, forward, and a list
// An entry is what you were looking at: the filters (brushes and set filters) and the selection
// within them. Going back restores both.
const SH = { list: [], pos: -1, label: null, applying: false };
try {
  const v = JSON.parse(localStorage.getItem('novelty.selHist') || 'null');
  if (v?.list) {
    SH.list = v.list.filter(e => e.brushes).map(e => ({ ...e, sets: (e.sets || []).map(x => ({ ...x, rows: new Set(x.rows) })) }));
    SH.pos = Math.min(v.pos, SH.list.length - 1);
  }
} catch (e) {}
const brushDesc = (k, [lo, hi, inv]) => inv ? `${k} ∉ ${fmt(lo)}…${fmt(hi)}`
  : isFinite(lo) && isFinite(hi) ? `${fmt(lo)} < ${k} < ${fmt(hi)}` : isFinite(lo) ? `${k} > ${fmt(lo)}` : `${k} < ${fmt(hi)}`;
function filterDesc(brushes, sets) {
  return [...Object.entries(brushes).map(([k, b]) => brushDesc(k, b)), ...sets.map(x => (x.inv ? '¬' : '') + x.label.replace(/^¬/, ''))].join(' · ');
}
const filterSig = (brushes, sets) => JSON.stringify([Object.entries(brushes).sort(), sets.map(x => [x.label, x.inv, x.rows.size])]);
function saveSelHist() {
  const list = SH.list.map(e => ({ ...e, sets: e.sets.filter(x => x.rows.size <= 20000).map(x => ({ ...x, rows: [...x.rows] })) }));
  try { localStorage.setItem('novelty.selHist', JSON.stringify({ list, pos: SH.pos })); } catch (e) {}
}
function recordSel(label) {
  if (SH.applying) return;
  const ids = [...S.sel].sort((a, b) => a - b), fsig = filterSig(S.brushes, S.sets);
  const sig = `${fsig}|${ids.join(',')}|${S.focus ?? ''}`, cur = SH.list[SH.pos], given = SH.label || (label === 'add' ? null : label);
  SH.label = null;
  if (cur ? cur.sig === sig : !ids.length && fsig === filterSig({}, [])) return;
  if (cur && !ids.length && cur.fsig === fsig) return;  // clearing the selection isn't worth an entry: ‹ undoes it
  const filters = filterDesc(S.brushes, S.sets);
  const selPart = given && ids.length > 1 ? given : !ids.length ? '∅' : ids.length === 1 ? `#${ids[0]}` : `(${ids.length})`;
  const e = { ids, focus: S.focus, sig, fsig, label: filters ? `${filters} → ${selPart}` : selPart, t: Date.now(),
    brushes: JSON.parse(JSON.stringify(S.brushes, (k, v) => v === Infinity ? 'inf' : v === -Infinity ? '-inf' : v)),
    sets: S.sets.map(x => ({ label: x.label, inv: x.inv, rows: x.rows })), add: label === 'add' };
  // a run of shift-clicks under the same filters is one entry, updated as it grows
  if (cur && e.add && cur.add && cur.fsig === fsig && SH.pos === SH.list.length - 1) { SH.list[SH.pos] = e; }
  else {
    SH.list = SH.list.slice(0, SH.pos + 1); SH.list.push(e);
    if (SH.list.length > 100) SH.list.shift();
    SH.pos = SH.list.length - 1;
  }
  renderSelHist(); saveSelHist();
}
function goSel(k) {
  if (k < 0 || k >= SH.list.length) return false;
  const e = SH.list[k]; SH.pos = k; SH.applying = true;
  try {
    S.brushes = JSON.parse(JSON.stringify(e.brushes), (kk, v) => v === 'inf' ? Infinity : v === '-inf' ? -Infinity : v);
    S.sets = e.sets.map(x => ({ label: x.label, inv: x.inv, rows: x.rows }));
    S.sel = new Set(e.ids.filter(id => S.row.has(id)));
    S.focus = e.focus != null && S.row.has(e.focus) ? e.focus : null;
    if (S.focus != null) renderInspect(S.focus);
    refresh();
  } finally { SH.applying = false; }
  saveSelHist(); renderSelHist();
  return true;
}
function renderSelHist() {
  const sl = $('#sel-list'); if (!sl) return;
  sl.replaceChildren(...SH.list.map((e, k) => el('option', { value: k }, e.label)).reverse());
  if (SH.pos >= 0) sl.value = SH.pos;
  sl.classList.toggle('none', !SH.list.length);
  $('#sel-back').classList.toggle('off', SH.pos <= 0);
  $('#sel-fwd').classList.toggle('off', SH.pos >= SH.list.length - 1);
}
$('#sel-back').onclick = () => goSel(SH.pos - 1);
$('#sel-fwd').onclick = () => goSel(SH.pos + 1);
$('#sel-list').onchange = e => goSel(+e.target.value);
renderSelHist();

function pick(id, add) {
  if (add) { S.sel.has(id) ? S.sel.delete(id) : S.sel.add(id); }
  else { S.sel = new Set([id]); }
  S.focus = id;
  recordSel(add ? 'add' : null);
  setSide('inspect');
  renderInspect(id);
  renderChips(); renderAxes();
  if (S.view === 'grid') renderGrid(false); else if (S.view === 'map') drawMap(); else if (S.view === 'xy') scheduleXy(); else if (S.view === 'pcp') schedulePc(); else renderTree();
}

// ------------------------------------------------------------------ map (2d / 3d)
const M = { method: 'umap', dim: 2, scale: 1, tx: 0, ty: 0, yaw: 0.6, pitch: 0.35, drag: null, proj: null, hover: null };
// one meaning per highlight: cyan = images (selection, subsets, landmarks, a selected image's values);
// yellow = axes (the sort and colour axes, brushes and range expressions); white = hover
const CY = '#00e5ff', YE = 'rgb(255,214,120)', cyA = a => `rgba(0,229,255,${a})`, yeA = a => `rgba(255,214,120,${a})`;
// the quantitative colour layer: one violet hue, dark to light (validated on #181818); no cyan, which
// marks selection and contours, and no yellow, which marks landmarks and inverse filters
const ramp = t => {
  t = Math.max(0, Math.min(1, t));
  const stops = [[104, 62, 114], [138, 69, 147], [173, 79, 169], [209, 115, 194], [241, 182, 221]];
  const x = t * (stops.length - 1), i = Math.min(stops.length - 2, Math.floor(x)), f = x - i;
  const a = stops[i], b = stops[i + 1];
  return `rgb(${a[0] + (b[0] - a[0]) * f | 0},${a[1] + (b[1] - a[1]) * f | 0},${a[2] + (b[2] - a[2]) * f | 0})`;
};
// The layout on show: { coords, shown }. Until coords arrive, every redraw shares one request and the one draw that ends `shown`.
function mapLayout() {
  const name = () => `${S.space}:${M.method}:${M.dim}`, key = name(), all = S.layouts;  // a new table brings a new S.layouts
  if (all[key]) return all[key];
  const l = all[key] = { coords: null };
  l.shown = api(`/api/layout?space=${S.space}&method=${M.method}&dim=${M.dim}`).then(r => {
    l.coords = r.coords;
    return drawMap();  // whatever is on show by now
  }, e => {
    delete all[key];  // the next redraw asks again
    if (S.layouts === all && name() === key) $('#map-busy').classList.remove('on');
    throw e;
  });
  return l;
}
function thumbImg(id) {
  let im = S.thumbs.get(id);
  if (!im) { im = new Image(); im.src = thumbUrl(id); im.onload = () => scheduleMap(); S.thumbs.set(id, im); }
  return im;
}
let mapPending = false;
function scheduleMap() { if (!mapPending) { mapPending = true; requestAnimationFrame(() => { mapPending = false; drawMap(); }); } }
let mapPlot = null;
// per-row colours, kinds and draw order: rebuilt only when what they depend on changes
function spriteStatics(V, key, build) { if (V.statKey !== key) { V.stat = build(); V.statKey = key; } return V.stat; }
function rowRGBA(cAxis, onRGB, offRGB, onAlpha = 255) {
  const t = cAxis && tinfo(cAxis), rgba = new Uint8Array(S.n * 4);
  const [lo, hi] = t ? t.dom : [0, 1];
  for (let i = 0; i < S.n; i++) {
    const o = i * 4;
    if (!S.mask[i]) { rgba[o] = offRGB[0]; rgba[o + 1] = offRGB[1]; rgba[o + 2] = offRGB[2]; rgba[o + 3] = 255; continue; }
    if (t && isFinite(t.c[i])) rampBytes((t.c[i] - lo) / (hi - lo), rgba, o); else { rgba[o] = onRGB[0]; rgba[o + 1] = onRGB[1]; rgba[o + 2] = onRGB[2]; }
    rgba[o + 3] = onAlpha;
  }
  return rgba;
}
// a landmark: corner brackets around it (dashed for a negative one), so it reads apart from the selection's box
function lmMark(g, x, y, s, w) {
  const k = Math.max(4, s * 0.45);
  g.strokeStyle = CY; g.lineWidth = 1.5; g.setLineDash(w < 0 ? [2, 2] : []);
  g.beginPath();
  for (const [sx, sy] of [[-1, -1], [1, -1], [1, 1], [-1, 1]]) { const cx = x + sx * s, cy = y + sy * s; g.moveTo(cx, cy - sy * k); g.lineTo(cx, cy); g.lineTo(cx - sx * k, cy); }
  g.stroke(); g.setLineDash([]); g.lineWidth = 1;
}
// a thin box around the whole dataset
function datasetBox(g, px, py, rows, pad) {
  let x0 = Infinity, x1 = -Infinity, y0 = Infinity, y1 = -Infinity;
  for (const i of rows) { const x = px[i], y = py[i]; if (!isFinite(x) || !isFinite(y)) continue; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; }
  if (!isFinite(x0)) return;
  g.strokeStyle = 'rgba(255,255,255,0.13)'; g.lineWidth = 1;
  g.strokeRect(Math.round(x0 - pad) + 0.5, Math.round(y0 - pad) + 0.5, Math.round(x1 - x0 + 2 * pad), Math.round(y1 - y0 + 2 * pad));
}
async function drawMap() {
  const l = mapLayout(), coords = l.coords;
  $('#map-busy').classList.toggle('on', !coords);
  if (!coords) return l.shown;
  if (S.view !== 'map') return;
  if (!mapPlot) mapPlot = new Plot($('#map'), scheduleMap);
  const PL = mapPlot, { W, H, back: gb, front: g } = PL.begin();
  if (!PL.failed && (!PL.t32.idx || PL.t32.idx.n !== S.n) && !PL.loadingIdx) { PL.loadingIdx = true; PL.atlas(S.n).finally(() => { PL.loadingIdx = false; scheduleMap(); }); }
  const R = Math.min(W, H) * 0.44 * M.scale, cx = W / 2 + M.tx, cy = H / 2 + M.ty;
  const cy_ = Math.cos(M.yaw), sy_ = Math.sin(M.yaw), cp = Math.cos(M.pitch), sp = Math.sin(M.pitch);
  const P = new Float64Array(S.n * 3);
  for (let i = 0; i < S.n; i++) {
    const p = coords[i] || [0, 0, 0];
    let x = p[0], y = p[1], z = p[2] || 0;
    if (M.dim === 3) { const x1 = x * cy_ + z * sy_, z1 = -x * sy_ + z * cy_; const y1 = y * cp - z1 * sp, z2 = y * sp + z1 * cp; x = x1; y = y1; z = z2; }
    P[i * 3] = cx + x * R; P[i * 3 + 1] = cy - y * R; P[i * 3 + 2] = z;
  }
  const px = new Float32Array(S.n), py = new Float32Array(S.n);
  {
    const qx = new Float64Array(S.n), qy = new Float64Array(S.n);
    for (let i = 0; i < S.n; i++) { qx[i] = P[i * 3]; qy[i] = P[i * 3 + 1]; }
    M.qx = qx; M.qy = qy;  // where points are headed: framing fits these, not a mid-tween position
    const [ax, ay] = tween(M.tw || (M.tw = {}), `${S.space}:${M.method}:${M.dim}:${S.version}`, qx, qy, scheduleMap, 800);
    for (let i = 0; i < S.n; i++) { P[i * 3] = ax[i]; P[i * 3 + 1] = ay[i]; px[i] = ax[i]; py[i] = ay[i]; }
  }
  M.proj = P;
  PL.background(cx, cy, M.scale, M.dim === 2);
  const showImg = $('#map-img').checked, showPts = $('#map-points').checked, showIso = $('#map-contours').checked, sz = +$('#map-size').value;
  const cAxis = S.colorAxis || S.sortAxis;
  const all = [...Array(S.n).keys()];
  const project = (x, y, z) => {
    const x1 = x * cy_ + z * sy_, z1 = -x * sy_ + z * cy_, y1 = y * cp - z1 * sp, z2 = y * sp + z1 * cp;
    return [cx + x1 * R, cy - y1 * R, z2];
  };
  const iso2d = gg => { if (S.order.length < S.n) drawContours(gg, px, py, all, W, H, contourGray); drawContours(gg, px, py, S.order, W, H, contourCyan); };
  // back: the box (3D, with density walls) or the dataset's box (2D), contours under points
  if (M.dim === 3) M.box = drawWalls(gb, coords, project, W, H, showIso);
  else { datasetBox(gb, px, py, all, showImg ? sz / 2 + 4 : 6); if (showIso && !showImg) iso2d(gb); }
  // sprites
  const st = spriteStatics(M, `${S.version}|${S.maskV}|${cAxis}|${M.dim}|${showImg}|${showPts}|${S.n}|${tfOf(cAxis)}`, () => {
    const kind = new Uint8Array(S.n);
    for (let i = 0; i < S.n; i++) kind[i] = S.mask[i] ? (showImg ? 2 : showPts ? 1 : 0) : (showPts ? 3 : 0);
    const c = col(cAxis);
    const order = all.filter(i => kind[i]);
    if (M.dim === 2) order.sort((a, b) => (S.mask[a] - S.mask[b]) || (c ? ((c[a] || 0) - (c[b] || 0)) : 0));
    return { kind, order, rgba: rowRGBA(c ? cAxis : null, [102, 102, 102], [38, 38, 38]) };
  });
  let pz = null, ps = null;
  if (M.dim === 3) { pz = new Float32Array(S.n); ps = new Float32Array(S.n); for (let i = 0; i < S.n; i++) { const z = P[i * 3 + 2]; pz[i] = -z * 0.45; ps[i] = 1 + 0.35 * z; } }
  PL.sprites({ key: M.statKey, order: st.order, kind: st.kind, rgba: st.rgba, aspect: PL.t32?.idx?.aspect, px, py, pz, ps,
    thumb: showImg ? sz : 0, pt: 2.6, ptDim: 1.6, bar: !!S.colorAxis, depth: M.dim === 3 });
  // front: contours over thumbnails, marks, lasso
  if (M.dim === 2 && showIso && showImg) iso2d(g);
  const lm = new Map(S.target.landmarks.map(l => [l.id, l.w]));
  for (const id of new Set([...S.sel, ...lm.keys()])) {
    const i = S.row.get(id); if (i == null) continue;
    const depthScale = M.dim === 3 ? 1 + 0.35 * P[i * 3 + 2] : 1, s = (showImg ? sz * depthScale : 8) / 2 + 3;
    if (lm.has(id)) lmMark(g, px[i], py[i], s + 3, lm.get(id));
    if (S.sel.has(id)) { g.strokeStyle = CY; g.lineWidth = S.focus === id ? 2 : 1; g.strokeRect(px[i] - s, py[i] - s, 2 * s, 2 * s); g.lineWidth = 1; }
  }
  if (M.hover != null && S.mask[M.hover]) { const i = M.hover, s = (showImg ? sz : 8) / 2 + 3; g.strokeStyle = '#fff'; g.lineWidth = 1; g.strokeRect(px[i] - s, py[i] - s, 2 * s, 2 * s); }
  if (M.drag && M.drag.mode === 'lasso') drawLasso(g, M.drag.poly, M.drag.inv);
  if (M.drag && M.drag.mode === 'select') {
    const d = M.drag; g.strokeStyle = '#00e5ff'; g.setLineDash([3, 3]);
    g.strokeRect(d.x0, d.y0, d.x - d.x0, d.y - d.y0); g.setLineDash([]);
  }
}
function nearest(mx, my, maxd = 30) {
  if (!M.proj) return null;
  let best = null, bd = maxd * maxd;
  for (let i = 0; i < S.n; i++) {
    if (!S.mask[i]) continue;
    const dx = M.proj[i * 3] - mx, dy = M.proj[i * 3 + 1] - my, d = dx * dx + dy * dy;
    if (d < bd) { bd = d; best = i; }
  }
  return best;
}
(() => {
  const cv = $('#map');
  cv.addEventListener('mousedown', e => {
    const r = cv.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
    M.drag = { mode: e.shiftKey ? 'lasso' : e.metaKey ? 'select' : (M.dim === 3 && !e.altKey ? 'rotate' : 'pan'), x0: x, y0: y, x, y, sx: e.clientX, sy: e.clientY, moved: false, poly: [[x, y]], inv: e.shiftKey && e.altKey };
  });
  window.addEventListener('mousemove', e => {
    const r = cv.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
    if (M.drag) {
      const d = M.drag, dx = e.clientX - d.sx, dy = e.clientY - d.sy;
      if (Math.abs(x - d.x0) + Math.abs(y - d.y0) > 3) d.moved = true;
      if (d.mode === 'pan') { M.tx += dx; M.ty += dy; mapPlot?.bump(); }
      if (d.mode === 'lasso') d.poly.push([x, y]);
      if (d.mode === 'rotate') { mapPlot?.bump(); M.yaw += dx * 0.008; M.pitch = Math.max(-1.5, Math.min(1.5, M.pitch + dy * 0.008)); }
      d.sx = e.clientX; d.sy = e.clientY; d.x = x; d.y = y;
      scheduleMap(); return;
    }
    if (S.view !== 'map' || e.target !== cv) { if (S.view === 'map') hideHover(); return; }
    const i = nearest(x, y);
    if (i == null) { hideHover(); return; }
    const c = col(S.colorAxis || S.sortAxis);
    showHover(e.clientX, e.clientY, [S.ids[i]], `${S.cat.name[i]}  ${c ? fmt(c[i]) : ''}`);
  });
  window.addEventListener('mouseup', e => {
    const d = M.drag; if (!d) return; M.drag = null;
    if (d.mode === 'lasso' && d.poly.length > 3) {
      const px = new Float64Array(S.n), py = new Float64Array(S.n);
      for (let i = 0; i < S.n; i++) { px[i] = M.proj[i * 3]; py[i] = M.proj[i * 3 + 1]; }
      const rows = lassoRows(px, py, d.poly);
      S.sel.clear(); S.focus = null;  // a lasso starts a new subset: the old selection goes
      addSet(`${d.inv ? '¬' : ''}◌ ${S.space} ${M.method}${M.dim}d (${rows.size})`, rows, d.inv); return;
    }
    if (d.mode === 'select' && d.moved) {
      const [x0, x1] = [Math.min(d.x0, d.x), Math.max(d.x0, d.x)], [y0, y1] = [Math.min(d.y0, d.y), Math.max(d.y0, d.y)];
      if (!e.metaKey) S.sel.clear();
      for (let i = 0; i < S.n; i++) if (S.mask[i] && M.proj[i * 3] >= x0 && M.proj[i * 3] <= x1 && M.proj[i * 3 + 1] >= y0 && M.proj[i * 3 + 1] <= y1) S.sel.add(S.ids[i]);
      recordSel(`▭ ${M.method} ${M.dim}d (${S.sel.size})`);
      renderChips(); scheduleMap(); return;
    }
    if (!d.moved) { const i = nearest(d.x0, d.y0); if (i != null) pick(S.ids[i], e.shiftKey || e.metaKey); }
    scheduleMap();
  });
  cv.addEventListener('wheel', e => {
    e.preventDefault();
    const r = cv.getBoundingClientRect(), x = e.clientX - r.left - cv.clientWidth / 2 - M.tx, y = e.clientY - r.top - cv.clientHeight / 2 - M.ty;
    const f = Math.exp(-e.deltaY * 0.0015);
    M.scale *= f; M.tx -= x * (f - 1); M.ty -= y * (f - 1); mapPlot?.bump();
    scheduleMap();
  }, { passive: false });
  cv.addEventListener('dblclick', () => frame('all'));
  for (const ev of ['pointerdown', 'wheel']) cv.addEventListener(ev, () => { M.viewAnim = null; }, { passive: true });
})();
tabs('#map-method', 'm', v => { M.method = v; drawMap(); });
tabs('#map-dim', 'd', v => { M.dim = +v; drawMap(); });
$('#map-img').onchange = scheduleMap;
$('#map-contours').onchange = scheduleMap;
$('#map-points').onchange = scheduleMap;
$('#map-size').oninput = scheduleMap;
function fillColorSelect() {
  const s = $('#color-axis'), cur = S.colorAxis || '';
  s.replaceChildren(el('option', { value: '' }, '· sort'), ...allAxes().map(k => el('option', { value: k }, k)));
  s.value = cur;
}
$('#color-axis').onchange = e => { S.colorAxis = e.target.value || null; renderAxes(); scheduleMap(); };

// ------------------------------------------------------------------ tree: explorable dendrogram
const T = { key: null, h: null, focus: null, frontier: null, cutH: null, drag: null, hoverNode: null, geom: null };
async function ensureTree() {
  const metric = $('#tree-metric').value.trim(), method = $('#tree-method').value;
  const key = `${S.version}|${S.space}|${metric}|${method}`;
  if (T.key === key) return T.h;
  $('#tree-busy').classList.add('on'); fastPoll();
  let r, j;
  try {
    r = await fetch(`/api/hierarchy?space=${encodeURIComponent(S.space)}&metric=${encodeURIComponent(metric)}&method=${method}`);
    j = await r.json();
  } finally { $('#tree-busy').classList.remove('on'); }
  if (!r.ok) { flash($('#tree-metric'), j.error); return T.h; }
  const h = j;
  h._node = new Map(h.nodes.map(n => [n.id, n]));
  h._parent = new Map();
  for (const n of h.nodes) { h._parent.set(n.left, n.id); h._parent.set(n.right, n.id); }
  h._root = h.nodes.length ? h.nodes[h.nodes.length - 1].id : 0;
  h._members = new Map();
  h.leaf_of.forEach((leaf, i) => { (h._members.get(leaf) || h._members.set(leaf, []).get(leaf)).push(i); });
  const nn = h.n_leaves + h.nodes.length;
  h._x = new Float64Array(nn); h._lo = new Float64Array(nn); h._hi = new Float64Array(nn); h._h = new Float64Array(nn);
  h.order.forEach((leaf, k) => { h._x[leaf] = k; h._lo[leaf] = k; h._hi[leaf] = k; });
  for (const n of h.nodes) {   // children have smaller ids than parents
    h._x[n.id] = (h._x[n.left] + h._x[n.right]) / 2;
    h._lo[n.id] = Math.min(h._lo[n.left], h._lo[n.right]); h._hi[n.id] = Math.max(h._hi[n.left], h._hi[n.right]);
    h._h[n.id] = n.height;
  }
  T.key = key; T.h = h; T.focus = h._root; T.frontier = null; T.cutH = null;
  return h;
}
function nodeStats(h) {
  // masked count, sum and finite-count of the sort axis, bottom-up
  const nn = h.n_leaves + h.nodes.length, c = col(S.sortAxis);
  const cnt = new Float64Array(nn), sum = new Float64Array(nn), fin = new Float64Array(nn);
  for (let i = 0; i < S.n; i++) {
    if (!S.mask[i]) continue;
    const l = h.leaf_of[i]; cnt[l]++;
    if (c && isFinite(c[i])) { sum[l] += c[i]; fin[l]++; }
  }
  for (const n of h.nodes) { cnt[n.id] = cnt[n.left] + cnt[n.right]; sum[n.id] = sum[n.left] + sum[n.right]; fin[n.id] = fin[n.left] + fin[n.right]; }
  return { cnt, mean: id => fin[id] ? sum[id] / fin[id] : NaN };
}
function cutK(h, root, k) {
  const fr = new Set([root]);
  while (fr.size < k) {
    let top = null;
    for (const f of fr) if (f >= h.n_leaves && (top == null || h._h[f] > h._h[top])) top = f;
    if (top == null) break;
    fr.delete(top); const n = h._node.get(top); fr.add(n.left); fr.add(n.right);
  }
  return fr;
}
function cutAt(h, root, height) {
  const fr = new Set(), st = [root];
  while (st.length) {
    const x = st.pop();
    if (x < h.n_leaves || h._h[x] <= height) fr.add(x);
    else { const n = h._node.get(x); st.push(n.left, n.right); }
  }
  return fr;
}
function membersOf(h, node) {
  const out = [], st = [node];
  while (st.length) { const x = st.pop(); if (x < h.n_leaves) out.push(...(h._members.get(x) || [])); else { const n = h._node.get(x); st.push(n.left, n.right); } }
  return out;
}
function depthOf(h, node) { let d = 0, x = node; while (h._parent.has(x)) { x = h._parent.get(x); d++; } return d; }
function isDesc(h, x, anc) { while (x != null) { if (x === anc) return true; x = h._parent.get(x); } return false; }

async function renderTree() {
  const h = await ensureTree();
  if (S.view !== 'tree' || !h) return;
  if (!T.frontier) {
    T.frontier = cutK(h, T.focus, +$('#tree-k').value);
    const split = [...T.frontier].map(f => h._parent.get(f)).filter(p => p != null && isDesc(h, p, T.focus));
    const below = Math.max(0, ...[...T.frontier].map(f => h._h[f]));
    T.cutH = split.length ? (below + Math.min(...split.map(p => h._h[p]))) / 2 : below;
  }
  $('#tree-k-n').textContent = T.frontier.size;
  const st = nodeStats(h);
  drawDendro(h, st);
  renderClusters(h, st);
}
function drawDendro(h, st) {
  const cv = $('#dendro'), dpr = devicePixelRatio || 1, W = cv.clientWidth, H = cv.clientHeight;
  if (cv.width !== W * dpr || cv.height !== H * dpr) { cv.width = W * dpr; cv.height = H * dpr; }
  const g = cv.getContext('2d'); g.setTransform(dpr, 0, 0, dpr, 0, 0);
  g.fillStyle = '#181818'; g.fillRect(0, 0, W, H);
  const f = T.focus, x0 = h._lo[f] - 0.5, x1 = h._hi[f] + 0.5, hmax = Math.max(1e-12, h._h[f]);
  const ml = 10, mr = 10, mt = 12, mb = 16;
  const X = x => ml + (x - x0) / (x1 - x0) * (W - ml - mr);
  const Y = v => mt + (1 - Math.sqrt(Math.max(0, v) / hmax)) * (H - mt - mb);
  T.geom = { X, Y, x0, x1, hmax, mt, mb, H, W };
  const c = col(S.sortAxis), [lo, hi] = c ? axisDomain(S.sortAxis) : [0, 1];
  const colr = id => { const m = st.mean(id); return st.cnt[id] ? (isFinite(m) ? ramp((m - lo) / (hi - lo)) : '#666') : '#2a2a2a'; };
  const stack = [f];
  while (stack.length) {
    const id = stack.pop();
    if (id < h.n_leaves) continue;
    const n = h._node.get(id), y = Y(h._h[id]);
    g.strokeStyle = colr(id); g.lineWidth = T.frontier.has(id) ? 2 : 1;
    g.beginPath();
    for (const ch of [n.left, n.right]) { g.moveTo(X(h._x[ch]), y); g.lineTo(X(h._x[ch]), Y(ch < h.n_leaves ? 0 : h._h[ch])); }
    g.moveTo(X(h._x[n.left]), y); g.lineTo(X(h._x[n.right]), y);
    g.stroke();
    stack.push(n.left, n.right);
  }
  // leaves: a tick per leaf coloured by value
  const lw = Math.max(1, (W - ml - mr) / (x1 - x0) - 0.5);
  for (let k = Math.ceil(x0); k <= x1; k++) {
    const leaf = h.order[k]; if (leaf == null) continue;
    g.fillStyle = colr(leaf); g.fillRect(X(k) - lw / 2, H - mb + 3, lw, 6);
  }
  for (const fr of T.frontier) { g.fillStyle = '#00e5ff'; g.fillRect(X(h._x[fr]) - 2, Y(fr < h.n_leaves ? 0 : h._h[fr]) - 2, 4, 4); }
  if (T.cutH != null) {
    g.strokeStyle = 'rgb(255,214,120)'; g.setLineDash([4, 3]); g.lineWidth = 1;
    g.beginPath(); g.moveTo(0, Y(T.cutH)); g.lineTo(W, Y(T.cutH)); g.stroke(); g.setLineDash([]);
  }
  if (T.hoverNode != null) {
    const id = T.hoverNode; g.strokeStyle = '#fff'; g.lineWidth = 1;
    g.strokeRect(X(h._lo[id] - 0.5), Y(id < h.n_leaves ? 0 : h._h[id]) - 3, X(h._hi[id] + 0.5) - X(h._lo[id] - 0.5), H - mb - Y(id < h.n_leaves ? 0 : h._h[id]) + 3);
  }
}
function nodeAt(h, mx, my) {
  const { X, Y } = T.geom;
  let best = null, bd = 8;
  const stack = [T.focus];
  while (stack.length) {
    const id = stack.pop(); if (id < h.n_leaves) continue;
    const n = h._node.get(id), y = Y(h._h[id]);
    const xa = Math.min(X(h._x[n.left]), X(h._x[n.right])), xb = Math.max(X(h._x[n.left]), X(h._x[n.right]));
    if (mx >= xa - 2 && mx <= xb + 2 && Math.abs(my - y) < bd) { bd = Math.abs(my - y); best = id; }
    if (my > y - 8) stack.push(n.left, n.right);
  }
  return best;
}
(() => {
  const cv = $('#dendro');
  const pos = e => { const r = cv.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top]; };
  const hInv = y => { const { Y, hmax, mt, mb, H } = T.geom; const t = 1 - (y - mt) / (H - mt - mb); return Math.max(0, Math.min(1, t)) ** 2 * hmax; };
  cv.addEventListener('mousedown', e => {
    if (!T.h || !T.geom) return;
    const [x, y] = pos(e);
    if (T.cutH != null && Math.abs(y - T.geom.Y(T.cutH)) < 5) T.drag = 'cut';
    else T.drag = { x, y };
  });
  window.addEventListener('mousemove', e => {
    if (!T.h || S.view !== 'tree' || !T.geom) return;
    const [x, y] = pos(e);
    if (T.drag === 'cut') {
      T.cutH = hInv(y); T.frontier = cutAt(T.h, T.focus, T.cutH);
      $('#tree-k').value = Math.min(64, T.frontier.size);
      renderTree(); return;
    }
    if (e.target !== cv) { if (T.hoverNode != null) { T.hoverNode = null; hideHover(); drawDendro(T.h, nodeStats(T.h)); } return; }
    cv.style.cursor = T.cutH != null && Math.abs(y - T.geom.Y(T.cutH)) < 5 ? 'ns-resize' : 'pointer';
    const id = nodeAt(T.h, x, y);
    if (id !== T.hoverNode) {
      T.hoverNode = id;
      const st = nodeStats(T.h);
      drawDendro(T.h, st);
      if (id == null) hideHover();
      else {
        const c = col(S.sortAxis), mem = membersOf(T.h, id).filter(i => S.mask[i]);
        mem.sort((a, b) => (c ? (c[b] || -1e9) - (c[a] || -1e9) : 0));
        showHover(e.clientX, e.clientY, mem.slice(0, 6).map(i => S.ids[i]), `${st.cnt[id]}  ${fmt(st.mean(id))}  h ${fmt(T.h._h[id])}`);
      }
    } else if (id != null) moveHover(e.clientX, e.clientY);
  });
  window.addEventListener('mouseup', e => {
    const d = T.drag; T.drag = null;
    if (!d || d === 'cut' || !T.h) return;
    const [x, y] = pos(e);
    if (Math.abs(x - d.x) + Math.abs(y - d.y) > 4) return;
    const id = nodeAt(T.h, x, y);
    if (id != null && id !== T.focus) { T.focus = id; T.frontier = null; hideHover(); renderTree(); }
  });
  cv.addEventListener('dblclick', () => { if (T.h && T.h._parent.has(T.focus)) { T.focus = T.h._parent.get(T.focus); T.frontier = null; renderTree(); } });
})();
function renderClusters(h, st) {
  const c = col(S.sortAxis);
  const rows = [];
  for (const node of T.frontier) {
    if (!st.cnt[node]) continue;
    const mem = membersOf(h, node).filter(i => S.mask[i]);
    mem.sort((a, b) => S.sortDesc ? (c ? (c[b] || -1e9) - (c[a] || -1e9) : 0) : (c ? (c[a] || 1e9) - (c[b] || 1e9) : 0));
    rows.push({ node, mem, mean: st.mean(node) });
  }
  rows.sort((a, b) => S.sortDesc ? (isFinite(b.mean) ? b.mean : -1e18) - (isFinite(a.mean) ? a.mean : -1e18) : a.mean - b.mean);
  const [lo, hi] = c ? axisDomain(S.sortAxis) : [0, 1];
  const box = $('#tree'); box.replaceChildren();
  for (const r of rows) {
    const strip = el('div', { class: 'strip' });
    for (const i of r.mem.slice(0, 40)) strip.append(el('img', { src: thumbUrl(S.ids[i]), loading: 'lazy', onclick: e => { e.stopPropagation(); pick(S.ids[i], e.shiftKey || e.metaKey); } }));
    const bar = el('div', { class: 'bar2' }, el('i'));
    bar.firstChild.style.width = `${Math.max(0, Math.min(1, (r.mean - lo) / (hi - lo))) * 100}%`;
    const isLeaf = r.node < h.n_leaves;
    const label = `cluster ${r.node}`;
    const ops = el('div', { class: 'ops' },
      !isLeaf ? el('a', { title: 'split', onclick: e => { e.stopPropagation(); const n = h._node.get(r.node); T.frontier.delete(r.node); T.frontier.add(n.left); T.frontier.add(n.right); renderTree(); } }, '⊕') : null,
      h._parent.has(r.node) && r.node !== T.focus ? el('a', { title: 'merge', onclick: e => { e.stopPropagation(); const p = h._parent.get(r.node); for (const f of [...T.frontier]) if (isDesc(h, f, p)) T.frontier.delete(f); T.frontier.add(p); renderTree(); } }, '⊖') : null,
      !isLeaf ? el('a', { title: 'zoom', onclick: e => { e.stopPropagation(); T.focus = r.node; T.frontier = null; renderTree(); } }, '⌕') : null,
      el('a', { title: 'filter', onclick: e => { e.stopPropagation(); addSet(label, new Set(membersOf(h, r.node)), e.altKey); setView('grid'); } }, '▦'),
      el('a', { title: 'landmarks', onclick: e => { e.stopPropagation(); for (const i of r.mem.slice(0, 3)) addLandmark(S.ids[i], 1); } }, '◎'));
    box.append(el('div', { class: 'cl' + (S.sets.some(s => s.label === label) ? ' on' : ''), onmouseenter: () => { T.hoverNode = r.node; drawDendro(h, st); }, onmouseleave: () => { T.hoverNode = null; drawDendro(h, st); } },
      el('div', { class: 'ctl' }, el('span', { class: 'm' }, fmt(r.mean)), el('span', { class: 's' }, `${r.mem.length}`, el('span', { class: 'depth' }, `  d${depthOf(h, r.node)}`)), bar, ops),
      strip));
  }
}
$('#tree-k').oninput = () => { T.frontier = null; renderTree(); };
$('#tree-metric').onkeydown = e => { if (e.key === 'Enter') { localStorage.setItem('novelty.metric', e.target.value); renderTree(); } };
$('#tree-method').onchange = () => { localStorage.setItem('novelty.method', $('#tree-method').value); renderTree(); };
$('#tree-up').onclick = () => { if (T.h && T.h._parent.has(T.focus)) { T.focus = T.h._parent.get(T.focus); T.frontier = null; renderTree(); } };
$('#tree-root').onclick = () => { if (T.h) { T.focus = T.h._root; T.frontier = null; renderTree(); } };

// ------------------------------------------------------------------ parallel coordinates
const PC = { order: [], drag: null, geom: null, hover: null, mouse: null };
const PC_DEFAULT = () => ['interest', `front.${S.space}`, 'boring', 'norm.edge', 'norm.coverage', 'norm.fractal', 'norm.aniso', 'raw.lum', 'raw.colorful'].filter(k => col(k) && !emptyAxes().has(k));  // front.* is empty until a second batch
function pcAxes() {
  if (!S.pinned.size) return PC_DEFAULT();
  const ax = PC.order.filter(k => S.pinned.has(k) && col(k));
  for (const k of S.pinned) if (!ax.includes(k) && col(k)) ax.push(k);
  PC.order = ax;
  return ax;
}
let pcPending = false;
function schedulePc() { if (!pcPending) { pcPending = true; requestAnimationFrame(() => { pcPending = false; drawPc(); }); } }
function drawPc() {
  if (S.view !== 'pcp') return;
  const cv = $('#pcp'), dpr = devicePixelRatio || 1, W = cv.clientWidth, H = cv.clientHeight;
  if (cv.width !== W * dpr || cv.height !== H * dpr) { cv.width = W * dpr; cv.height = H * dpr; }
  const g = cv.getContext('2d'); g.setTransform(dpr, 0, 0, dpr, 0, 0);
  g.fillStyle = '#181818'; g.fillRect(0, 0, W, H);
  const ax = pcAxes(); if (ax.length < 2) return;
  // top to bottom: name, max value, axis, min value, then the no-value row
  const ml = 46, mr = 46, mt = 40, mb = 36;
  const xs = ax.map((k, j) => ml + j * (W - ml - mr) / (ax.length - 1));
  const tis = ax.map(tinfo), doms = tis.map(t => t.dom), cols = tis.map(t => t.c);  // in each axis's transform
  const Y = (j, v) => isFinite(v) ? mt + (1 - Math.max(-0.02, Math.min(1.02, (v - doms[j][0]) / (doms[j][1] - doms[j][0])))) * (H - mt - mb) : H - mb + 26;
  const V = (j, y) => tis[j].inv(doms[j][0] + (doms[j][1] - doms[j][0]) * (1 - (y - mt) / (H - mt - mb)));  // screen y -> raw value
  PC.geom = { ax, xs, Y, V, tis, doms, cols, ml, mr, mt, mb, W, H };
  // animation: each column (matched by name) glides to its new place, each line's height to its new value
  const key = `${ax.join('|')}|${ax.map(tfOf).join('|')}|${S.version}`, size = `${W}x${H}`;
  const TY = ax.map((k, j) => { const a = new Float32Array(S.n), c = cols[j]; for (let i = 0; i < S.n; i++) a[i] = Y(j, c[i]); return a; });
  const tw = PC.tw || (PC.tw = {});
  if (tw.key != null && tw.key !== key && tw.size === size && tw.shown) tw.anim = { from: tw.shown, t0: performance.now() };
  tw.key = key; tw.size = size;
  let CX = xs, CY = TY;
  if (tw.anim) {
    const t = Math.min(1, (performance.now() - tw.anim.t0) / 650), e = ease(t);
    CX = []; CY = [];
    ax.forEach((k, j) => {
      const f = tw.anim.from.get(k);
      if (!f || f.y.length !== S.n) { CX.push(xs[j]); CY.push(TY[j]); return; }  // a new column appears in place
      CX.push(f.x + (xs[j] - f.x) * e);
      const a = new Float32Array(S.n), fy = f.y, ty = TY[j];
      for (let i = 0; i < S.n; i++) a[i] = isFinite(fy[i]) && isFinite(ty[i]) ? fy[i] + (ty[i] - fy[i]) * e : ty[i];
      CY.push(a);
    });
    if (t < 1) schedulePc(); else tw.anim = null;
  }
  tw.shown = new Map(ax.map((k, j) => [k, { x: CX[j], y: CY[j] }]));
  const cAxis = S.colorAxis || S.sortAxis, c = col(cAxis), [lo, hi] = c ? axisDomain(cAxis) : [0, 1];
  const line = i => { g.beginPath(); for (let j = 0; j < ax.length; j++) { const y = CY[j][i]; j ? g.lineTo(CX[j], y) : g.moveTo(CX[j], y); } g.stroke(); };
  // context: filtered-out rows, sampled
  g.lineWidth = 1; g.strokeStyle = 'rgba(60,60,60,0.25)';
  const out = []; for (let i = 0; i < S.n; i++) if (!S.mask[i]) out.push(i);
  const stride = Math.max(1, Math.floor(out.length / 1500));
  for (let k = 0; k < out.length; k += stride) line(out[k]);
  const vis = S.order.slice().reverse();
  g.globalAlpha = vis.length > 800 ? 0.22 : vis.length > 200 ? 0.4 : 0.7;
  for (const i of vis) { g.strokeStyle = c && isFinite(c[i]) ? ramp((c[i] - lo) / (hi - lo)) : '#777'; line(i); }
  g.globalAlpha = 1;
  g.lineWidth = 1.5;
  for (const l of S.target.landmarks) { const i = S.row.get(l.id); if (i != null) { g.strokeStyle = cyA(0.8); g.setLineDash(l.w < 0 ? [2, 3] : [6, 3]); line(i); g.setLineDash([]); } }
  for (const id of S.sel) { const i = S.row.get(id); if (i != null) { g.strokeStyle = '#00e5ff'; g.lineWidth = id === S.focus ? 2.5 : 1.5; line(i); } }
  if (PC.hover != null) { g.strokeStyle = '#fff'; g.lineWidth = 1.5; line(PC.hover); }
  // axes, brushes, labels
  const sp = ax.length > 1 ? (W - ml - mr) / (ax.length - 1) : W;
  ax.forEach((k, j) => {
    const x = CX[j], t = tis[j];
    g.strokeStyle = '#3a3a3a'; g.lineWidth = 1; g.beginPath(); g.moveTo(x, mt); g.lineTo(x, H - mb); g.stroke();
    const br = S.brushes[k];
    if (br) {
      const a = t.fwd(br[0]), b = t.fwd(br[1]);
      const ya = Y(j, Math.min(doms[j][1], Math.max(doms[j][0], b))), yb = Y(j, Math.max(doms[j][0], Math.min(doms[j][1], a)));
      g.fillStyle = yeA(br[2] ? 0.08 : 0.22); g.fillRect(x - 7, ya, 14, yb - ya);
      g.strokeStyle = YE; g.setLineDash(br[2] ? [3, 2] : []); g.strokeRect(x - 7, ya, 14, yb - ya); g.setLineDash([]);
    }
    if (PC.drag?.mode === 'brush' && PC.drag.j === j) {
      const ya = Math.min(PC.drag.y0, PC.drag.y), yb = Math.max(PC.drag.y0, PC.drag.y);
      g.strokeStyle = YE; g.setLineDash(PC.drag.inv ? [3, 2] : []); g.strokeRect(x - 7, ya, 14, yb - ya); g.setLineDash([]);
    }
    const dx = PC.drag?.mode === 'move' && PC.drag.j === j ? PC.drag.x - PC.drag.x0 : 0;
    g.font = '400 11px "Iosevka Field", monospace';
    const lab = fitLabel(g, k, sp - 10);
    const lw = g.measureText(lab).width, lx = Math.max(lw / 2 + 4, Math.min(W - lw / 2 - 4, x + dx));
    g.textAlign = 'center'; g.fillStyle = S.sortAxis === k ? YE : '#bbb';
    g.fillText(lab, lx, 15);
    // under the name: the top of the range, then the transform (click it to cycle lin → log → rank)
    g.font = '300 10px "Iosevka Field", monospace';
    const vt = fmt(t.inv(doms[j][1])), tt = t.tf || 'lin', vw = g.measureText(vt).width, tw = g.measureText(tt).width;
    const x0 = Math.max(30, Math.min(W - 30, x)) - (vw + 6 + tw) / 2;
    g.textAlign = 'left'; g.fillStyle = '#6a6a6a'; g.fillText(vt, x0, 30);
    g.fillStyle = tt !== 'lin' ? YE : '#4a4a4a'; g.fillText(tt, x0 + vw + 6, 30);
    g.textAlign = 'center';
    g.fillText(fmt(t.inv(doms[j][0])), Math.max(30, Math.min(W - 30, x)), H - mb + 13);
  });
  // readouts: the hovered line's value on every axis, or the value under the cursor on one axis
  const tag = (x, y, text, color, j) => {
    g.font = '400 10px "Iosevka Field", monospace';
    const w = g.measureText(text).width + 6, left = j === ax.length - 1, bx = left ? x - 9 - w : x + 9;
    g.fillStyle = 'rgba(16,16,16,0.85)'; g.fillRect(bx, y - 7, w, 13);
    g.fillStyle = color; g.textAlign = 'left'; g.fillText(text, bx + 3, y + 3);
  };
  if (PC.hover != null) {
    ax.forEach((k, j) => { const v = cols[j][PC.hover]; tag(xs[j], Y(j, v), fmt(isFinite(v) ? tis[j].inv(v) : NaN), '#fff', j); });
  } else if (PC.mouse && !PC.drag) {
    const { j, y } = PC.mouse;
    if (j >= 0 && y >= mt && y <= H - mb) {
      g.strokeStyle = yeA(0.7); g.lineWidth = 1; g.beginPath(); g.moveTo(xs[j] - 6, y); g.lineTo(xs[j] + 6, y); g.stroke();
      tag(xs[j], y, fmt(V(j, y)), YE, j);  // reading an axis: yellow
    }
  }
}
// xy selection guides: one image -> lines to both axes with its values on them; several -> their
// bounding box, with a pair of lines to each axis labelled at the box's edges
function xyGuides(g, px, py, tx, ty, G) {
  const rows = [...S.sel].map(id => S.row.get(id)).filter(i => i != null && isFinite(px[i]) && isFinite(py[i]) && isFinite(tx.c[i]) && isFinite(ty.c[i]));
  if (!rows.length) return;
  const { ml, mr, mt, mb, W, H } = G, x0s = ml, yAx = H - mb;
  let xa = Infinity, xb = -Infinity, ya = Infinity, yb = -Infinity, va = Infinity, vb = -Infinity, wa = Infinity, wb = -Infinity;
  for (const i of rows) {
    xa = Math.min(xa, px[i]); xb = Math.max(xb, px[i]); ya = Math.min(ya, py[i]); yb = Math.max(yb, py[i]);
    va = Math.min(va, tx.c[i]); vb = Math.max(vb, tx.c[i]); wa = Math.min(wa, ty.c[i]); wb = Math.max(wb, ty.c[i]);
  }
  const one = rows.length === 1, pad = one ? 0 : 6;
  if (!one) { xa -= pad; xb += pad; ya -= pad; yb += pad; }
  const inX = x => x >= ml && x <= W - mr, inY = y => y >= mt && y <= yAx;
  g.save(); g.beginPath(); g.rect(ml, mt, W - ml - mr, yAx - mt); g.clip();
  g.strokeStyle = 'rgba(0,229,255,0.55)'; g.lineWidth = 1; g.setLineDash([2, 3]);
  g.beginPath();
  for (const x of one ? [xa] : [xa, xb]) { g.moveTo(x, one ? ya : yb); g.lineTo(x, yAx); }
  for (const y of one ? [ya] : [ya, yb]) { g.moveTo(one ? xa : xa, y); g.lineTo(x0s, y); }
  g.stroke(); g.setLineDash([]);
  if (!one) { g.strokeStyle = 'rgba(0,229,255,0.8)'; g.strokeRect(xa, ya, xb - xa, yb - ya); }
  g.restore();
  // labels sit on the axes, over the tick labels, on a black chip
  g.font = '400 10px "Iosevka Field", monospace';
  const chip = (text, x, y, align) => {
    const w = g.measureText(text).width + 6, bx = align === 'right' ? x - w : x - w / 2;
    g.fillStyle = '#000'; g.fillRect(bx, y - 8, w, 12);
    g.fillStyle = '#00e5ff'; g.textAlign = 'left'; g.fillText(text, bx + 3, y + 1);
  };
  const xs = one ? [[xa, va]] : [[xa, va], [xb, vb]], ys = one ? [[ya, wb]] : [[yb, wa], [ya, wb]];
  for (const [x, v] of xs) if (inX(x)) chip(fmt(tx.inv(v)), x, yAx + 13, 'center');
  for (const [y, v] of ys) if (inY(y)) chip(fmt(ty.inv(v)), ml - 3, y + 3, 'right');
}
// a name that fits in w px: drop the group to its initial (norm.edge -> n.edge), then elide the middle
function fitLabel(g, k, w) {
  if (g.measureText(k).width <= w) return k;
  const dot = k.indexOf('.');
  let s = dot > 0 ? k[0] + k.slice(dot) : k;
  if (g.measureText(s).width <= w) return s;
  for (let n = s.length - 1; n > 3; n--) {
    const a = Math.ceil(n / 2), b = n - a, t = s.slice(0, a) + '…' + s.slice(s.length - b);
    if (g.measureText(t).width <= w) return t;
  }
  return s.slice(0, 3) + '…';
}
function pcLineAt(mx, my) {
  const G = PC.geom; if (!G) return null;
  const { ax, xs, Y } = G;
  let j = 0; while (j < xs.length - 2 && mx > xs[j + 1]) j++;
  const t = Math.max(0, Math.min(1, (mx - xs[j]) / (xs[j + 1] - xs[j])));
  const ca = G.cols[j], cb = G.cols[j + 1];
  let best = null, bd = 6;
  for (const i of S.order) {
    const y = Y(j, ca[i]) * (1 - t) + Y(j + 1, cb[i]) * t, d = Math.abs(y - my);
    if (d < bd) { bd = d; best = i; }
  }
  return best;
}
(() => {
  const cv = $('#pcp');
  const pos = e => { const r = cv.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top]; };
  // which column: near its line in the plot; anywhere within half the spacing in the header, where
  // the name and the transform tag are wider than the line
  const axisAt = (x, y) => {
    const G = PC.geom; if (!G) return -1;
    const reach = y != null && y < G.mt ? Math.max(10, (G.xs.length > 1 ? Math.abs(G.xs[1] - G.xs[0]) : G.W) / 2) : 10;
    let best = -1, bd = reach;
    G.xs.forEach((ax, j) => { const d = Math.abs(ax - x); if (d < bd) { bd = d; best = j; } });
    return best;
  };
  cv.addEventListener('mousedown', e => {
    const [x, y] = pos(e), G = PC.geom; if (!G) return;
    const j = axisAt(x, y);
    if (j >= 0 && y < G.mt - 2) PC.drag = { mode: 'move', j, x0: x, x, y0: y };
    else if (j >= 0) PC.drag = { mode: 'brush', j, y0: y, y, inv: e.altKey };
    else PC.drag = { mode: 'click', x0: x, y0: y };
    e.preventDefault();
  });
  window.addEventListener('mousemove', e => {
    if (S.view !== 'pcp') return;
    const [x, y] = pos(e), d = PC.drag;
    if (d?.mode === 'move') { d.x = x; schedulePc(); return; }
    if (d?.mode === 'brush') { d.y = y; schedulePc(); return; }
    if (e.target !== cv || d) { if (PC.mouse) { PC.mouse = null; schedulePc(); } return; }
    const G = PC.geom; if (!G) return;
    const j = axisAt(x, y);
    PC.mouse = { j, y }; schedulePc();
    if (j >= 0 && y < G.mt) {  // over a name: what the axis is
      const k = G.ax[j], t = G.tis[j], lab = S.axes[k]?.label;
      PC.hover = null; showHover(e.clientX, e.clientY, [], y >= 20 ? `${k}  ${t.tf || 'lin'}\nclick: lin → log → rank` : `${k}${lab ? '  ' + lab : ''}\n${t.tf || 'lin'}  ${fmt(t.inv(G.doms[j][0]))} … ${fmt(t.inv(G.doms[j][1]))}\nclick sort · alt colour · shift remove · drag move`);
      return;
    }
    const i = j >= 0 ? null : pcLineAt(x, y);
    if (i !== PC.hover) { PC.hover = i; schedulePc(); }
    if (i == null) hideHover(); else showHover(e.clientX, e.clientY, [S.ids[i]], `${S.cat.name[i]}`);
  });
  window.addEventListener('mouseup', e => {
    const d = PC.drag; PC.drag = null; if (!d || !PC.geom) return;
    const [x, y] = pos(e), G = PC.geom;
    if (d.mode === 'move') {
      if (Math.abs(x - d.x0) < 4) { const k = G.ax[d.j]; if (d.y0 >= 20 && !e.altKey && !e.shiftKey) { cycleTf(k); return; } if (e.altKey) S.colorAxis = k; else if (e.shiftKey) { S.pinned.delete(k); } else if (S.sortAxis === k) S.sortDesc = !S.sortDesc; else S.sortAxis = k; refresh(); return; }
      if (!S.pinned.size) for (const k of G.ax) S.pinned.add(k);
      const ax = pcAxes().slice(), k = ax.splice(d.j, 1)[0];
      let to = 0; while (to < G.xs.length && G.xs[to] < x) to++;
      ax.splice(Math.max(0, Math.min(ax.length, to > d.j ? to - 1 : to)), 0, k);
      PC.order = ax; refresh(); return;
    }
    if (d.mode === 'brush') {
      const k = G.ax[d.j];
      if (Math.abs(y - d.y0) < 3) { delete S.brushes[k]; refresh(); return; }
      let a = G.V(d.j, Math.max(d.y0, y)), b = G.V(d.j, Math.min(d.y0, y));  // raw units
      if (Math.max(d.y0, y) >= G.H - G.mb) a = -Infinity; if (Math.min(d.y0, y) <= G.mt) b = Infinity;
      S.brushes[k] = [a, b, d.inv]; refresh(); return;
    }
    if (d.mode === 'click' && Math.abs(x - d.x0) + Math.abs(y - d.y0) < 4) { const i = pcLineAt(x, y); if (i != null) pick(S.ids[i], e.shiftKey || e.metaKey); }
  });
})();

// ------------------------------------------------------------------ shared hover card
function showHover(cx, cy, ids, text) {
  const hv = $('#hover');
  const imgs = hv.querySelector('.imgs');
  imgs.replaceChildren(...ids.map(id => el('img', { src: thumbUrl(id) })));
  imgs.classList.toggle('many', ids.length > 1);
  hv.querySelector('.txt').textContent = text;
  hv.style.display = 'block';
  moveHover(cx, cy);
}
function moveHover(cx, cy) {
  const hv = $('#hover'), w = hv.offsetWidth, h = hv.offsetHeight;
  hv.style.left = Math.min(cx + 16, innerWidth - w - 4) + 'px';
  hv.style.top = Math.min(cy + 16, innerHeight - h - 4) + 'px';
}
function hideHover() { $('#hover').style.display = 'none'; }

// ------------------------------------------------------------------ axis transforms (display only; brushes stay in raw units)
// display transforms: only ones that change a distribution's shape (z and norm are linear: they
// only relabel the axis, so they stay functions in the expression language, not display options)
const TF_CYCLE = ['lin', 'log', 'rank'];
const tfOf = k => TF_CYCLE.includes(S.tf[k]) ? S.tf[k] : 'lin';
const tcache = new Map();
function tinfo(k) {
  const c = col(k); if (!c) return null;
  const tf = tfOf(k), key = `${k}|${tf}|${S.version}|${c._t || ''}|${c.length}`;
  if (tcache.has(key)) return tcache.get(key);
  const sorted = [...c].filter(isFinite).sort((a, b) => a - b), n = sorted.length;
  const q = p => n ? sorted[Math.min(n - 1, Math.max(0, Math.round(p * (n - 1))))] : 0;
  let fwd, inv;
  if (tf === 'log') {
    const nz = sorted.filter(v => v !== 0).map(Math.abs).sort((a, b) => a - b);
    const s = nz.length ? Math.max(nz[Math.floor(nz.length * 0.05)], 1e-12) : 1;
    fwd = v => Math.asinh(v / s); inv = t => Math.sinh(t) * s;
  } else if (tf === 'rank') {
    fwd = v => {
      if (!isFinite(v)) return v > 0 ? 1 : v < 0 ? 0 : NaN;
      let lo = 0, hi = n; while (lo < hi) { const m = (lo + hi) >> 1; if (sorted[m] < v) lo = m + 1; else hi = m; }
      return n > 1 ? lo / (n - 1) : 0.5;
    };
    inv = t => q(t);
  } else { fwd = v => v; inv = t => t; }
  const tc = tf === 'rank' ? rankCol(c) : c.map(fwd);
  const info = { c: tc, fwd, inv, dom: domain(tc), tf };
  if (tcache.size > 400) tcache.clear();
  tcache.set(key, info);
  return info;
}
function cycleTf(k) { const i = TF_CYCLE.indexOf(tfOf(k)); S.tf[k] = TF_CYCLE[(i + 1) % TF_CYCLE.length]; localStorage.setItem('novelty.tf', JSON.stringify(S.tf)); refresh(); }
function colorer(k) {
  const t = k && tinfo(k);
  if (!t) return () => '#777';
  const [lo, hi] = t.dom;
  return i => isFinite(t.c[i]) ? ramp((t.c[i] - lo) / (hi - lo)) : '#555';
}

// ------------------------------------------------------------------ density isocontours (screen space)
const CONTOUR_LEVELS = [0.9, 0.7, 0.5, 0.3, 0.1];   // fraction of points enclosed
function densityGrid(px, py, rows, W, H, cell) {
  const gw = Math.ceil(W / cell) + 2, gh = Math.ceil(H / cell) + 2, D = new Float64Array(gw * gh);
  for (const i of rows) {
    const x = px[i] / cell + 1, y = py[i] / cell + 1;
    if (!(x >= 0 && y >= 0 && x < gw - 1 && y < gh - 1)) continue;
    const x0 = Math.floor(x), y0 = Math.floor(y), fx = x - x0, fy = y - y0;
    D[y0 * gw + x0] += (1 - fx) * (1 - fy); D[y0 * gw + x0 + 1] += fx * (1 - fy);
    D[(y0 + 1) * gw + x0] += (1 - fx) * fy; D[(y0 + 1) * gw + x0 + 1] += fx * fy;
  }
  // separable gaussian
  const sig = 2.2, rad = Math.ceil(sig * 3), ker = [];
  for (let k = -rad; k <= rad; k++) ker.push(Math.exp(-k * k / (2 * sig * sig)));
  const ks = ker.reduce((a, b) => a + b, 0); for (let k = 0; k < ker.length; k++) ker[k] /= ks;
  const tmp = new Float64Array(gw * gh);
  for (let y = 0; y < gh; y++) for (let x = 0; x < gw; x++) { let s = 0; for (let k = -rad; k <= rad; k++) { const xx = x + k; if (xx >= 0 && xx < gw) s += D[y * gw + xx] * ker[k + rad]; } tmp[y * gw + x] = s; }
  for (let y = 0; y < gh; y++) for (let x = 0; x < gw; x++) { let s = 0; for (let k = -rad; k <= rad; k++) { const yy = y + k; if (yy >= 0 && yy < gh) s += tmp[yy * gw + x] * ker[k + rad]; } D[y * gw + x] = s; }
  const at = (x, y) => { // bilinear sample in screen coords
    const gx = x / cell + 1, gy = y / cell + 1, x0 = Math.floor(gx), y0 = Math.floor(gy);
    if (x0 < 0 || y0 < 0 || x0 >= gw - 1 || y0 >= gh - 1) return 0;
    const fx = gx - x0, fy = gy - y0;
    return D[y0 * gw + x0] * (1 - fx) * (1 - fy) + D[y0 * gw + x0 + 1] * fx * (1 - fy) + D[(y0 + 1) * gw + x0] * (1 - fx) * fy + D[(y0 + 1) * gw + x0 + 1] * fx * fy;
  };
  return { D, gw, gh, cell, at };
}
function drawContours(g, px, py, rows, W, H, style, map) {
  if (rows.length < 12) return;
  const cell = Math.max(3, Math.min(W, H) / 110);
  const G = densityGrid(px, py, rows, W, H, cell);
  const step = Math.max(1, Math.floor(rows.length / 20000));  // levels from a sample: the sort stays cheap at scale
  const dens = []; for (let k = 0; k < rows.length; k += step) { const i = rows[k], v = G.at(px[i], py[i]); if (v > 0) dens.push(v); }
  dens.sort((a, b) => a - b);
  if (!dens.length) return;
  CONTOUR_LEVELS.forEach((p, li) => {
    const lev = dens[Math.min(dens.length - 1, Math.floor((1 - p) * dens.length))];
    g.strokeStyle = style(li, CONTOUR_LEVELS.length);
    g.lineWidth = 1;
    g.beginPath();
    marching(G, lev, map
      ? (x1, y1, x2, y2) => { const a = map(x1, y1), b = map(x2, y2); g.moveTo(a[0], a[1]); g.lineTo(b[0], b[1]); }
      : (x1, y1, x2, y2) => { g.moveTo(x1, y1); g.lineTo(x2, y2); });
    g.stroke();
  });
}
function marching(G, lev, seg) {
  const { D, gw, gh, cell } = G;
  const sx = x => (x - 1) * cell, sy = y => (y - 1) * cell;
  const lerp = (a, b) => (lev - a) / ((b - a) || 1e-12);
  for (let y = 0; y < gh - 1; y++) for (let x = 0; x < gw - 1; x++) {
    const a = D[y * gw + x], b = D[y * gw + x + 1], c = D[(y + 1) * gw + x + 1], d = D[(y + 1) * gw + x];
    const idx = (a > lev ? 8 : 0) | (b > lev ? 4 : 0) | (c > lev ? 2 : 0) | (d > lev ? 1 : 0);
    if (idx === 0 || idx === 15) continue;
    const T = [sx(x + lerp(a, b)), sy(y)], R = [sx(x + 1), sy(y + lerp(b, c))], B = [sx(x + lerp(d, c)), sy(y + 1)], L = [sx(x), sy(y + lerp(a, d))];
    const s = (p, q) => seg(p[0], p[1], q[0], q[1]);
    switch (idx) {
      case 1: case 14: s(L, B); break;
      case 2: case 13: s(B, R); break;
      case 3: case 12: s(L, R); break;
      case 4: case 11: s(T, R); break;
      case 5: s(L, T); s(B, R); break;
      case 10: s(T, R); s(L, B); break;
      case 6: case 9: s(T, B); break;
      case 7: case 8: s(L, T); break;
    }
  }
}
// 3D map: the box around the layout, and on each of its three far walls the density of the two
// axes that span that wall (paired-axis projections), so depth doesn't hide where the mass is
function drawWalls(g, coords, pr, W, H, dens = true, bounds = null) {
  const n = S.n; if (n < 12) return [];
  const lo = bounds ? [...bounds[0]] : [0, 0, 0], hi = bounds ? [...bounds[1]] : [0, 0, 0];
  for (let a = 0; a < 3 && !bounds; a++) {
    const v = []; for (let i = 0; i < n; i++) { const c = coords[i]; if (c && isFinite(c[a])) v.push(c[a]); }
    v.sort((p, q) => p - q);
    const l = v[Math.floor(v.length * 0.01)] ?? -1, h = v[Math.ceil(v.length * 0.99) - 1] ?? 1, m = (h - l) * 0.06 || 0.1;
    lo[a] = l - m; hi[a] = h + m;
  }
  const P = (a, f, u, v) => { const q = [0, 0, 0], [ua, va] = [[1, 2], [0, 2], [0, 1]][a]; q[a] = f; q[ua] = u; q[va] = v; return pr(q[0], q[1], q[2]); };
  const box = [];  // the box's corners on screen: framing in 3D fits these too
  for (const x of [lo[0], hi[0]]) for (const y of [lo[1], hi[1]]) for (const z of [lo[2], hi[2]]) box.push(pr(x, y, z));
  const VW = 240;  // virtual face resolution for the density grid
  for (let a = 0; a < 3; a++) {
    const [ua, va] = [[1, 2], [0, 2], [0, 1]][a];
    const mid = (k, f) => { const q = [(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2]; q[k] = f; return pr(q[0], q[1], q[2])[2]; };
    const f = mid(a, lo[a]) < mid(a, hi[a]) ? lo[a] : hi[a];  // smaller depth = farther from the viewer
    const corners = [[lo[ua], lo[va]], [hi[ua], lo[va]], [hi[ua], hi[va]], [lo[ua], hi[va]]].map(([u, v]) => P(a, f, u, v));
    g.strokeStyle = '#2c2c2c'; g.lineWidth = 1; g.beginPath();
    corners.forEach((c, k) => k ? g.lineTo(c[0], c[1]) : g.moveTo(c[0], c[1])); g.closePath(); g.stroke();
    const px = new Float64Array(n), py = new Float64Array(n);
    for (let i = 0; i < n; i++) {
      const c = coords[i] || [NaN, NaN, NaN];
      px[i] = (c[ua] - lo[ua]) / (hi[ua] - lo[ua]) * VW; py[i] = (c[va] - lo[va]) / (hi[va] - lo[va]) * VW;
    }
    const map = (x, y) => P(a, f, lo[ua] + x / VW * (hi[ua] - lo[ua]), lo[va] + y / VW * (hi[va] - lo[va]));
    if (!dens) continue;
    if (S.order.length < n) drawContours(g, px, py, [...Array(n).keys()], VW, VW, contourGray, map);
    drawContours(g, px, py, S.order, VW, VW, contourCyan, map);
  }
  return box;
}
const contourCyan = (li, n) => `rgba(0,229,255,${0.25 + 0.6 * (li + 1) / n})`;
const contourGray = (li, n) => `rgba(150,150,150,${0.12 + 0.25 * (li + 1) / n})`;

// ------------------------------------------------------------------ lasso → set filters
function pointInPoly(x, y, poly) {
  let inside = false;
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const [xi, yi] = poly[i], [xj, yj] = poly[j];
    if ((yi > y) !== (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside;
  }
  return inside;
}
function addSet(label, rows, inv) {
  S.sets = S.sets.filter(s => s.label !== label);
  S.sets.push({ label, rows, inv: !!inv });
  refresh();
}
function lassoRows(px, py, poly) {
  const rows = new Set();
  for (let i = 0; i < S.n; i++) if (isFinite(px[i]) && isFinite(py[i]) && pointInPoly(px[i], py[i], poly)) rows.add(i);
  return rows;
}
function drawLasso(g, poly, inv) {
  if (!poly || poly.length < 2) return;
  g.strokeStyle = CY; g.setLineDash(inv ? [1, 3] : [3, 3]); g.lineWidth = 1;
  g.beginPath(); poly.forEach(([x, y], k) => k ? g.lineTo(x, y) : g.moveTo(x, y)); g.closePath(); g.stroke(); g.setLineDash([]);
}

// ------------------------------------------------------------------ tweening: points glide to new positions when what they show changes
const ease = t => t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
function tween(state, key, tx, ty, schedule, dur = 650) {
  // state keeps: key, shownX/shownY (last drawn), anim {fx, fy, t0}
  const n = tx.length;
  if (state.key != null && key !== state.key && state.shownX && state.shownX.length === n)
    state.anim = { fx: Float64Array.from(state.shownX), fy: Float64Array.from(state.shownY), t0: performance.now() };
  state.key = key;
  let x = tx, y = ty;
  if (state.anim) {
    const t = Math.min(1, (performance.now() - state.anim.t0) / dur), e = ease(t);
    x = new Float64Array(n); y = new Float64Array(n);
    const { fx, fy } = state.anim;
    for (let i = 0; i < n; i++) {
      const ok = isFinite(fx[i]) && isFinite(fy[i]) && isFinite(tx[i]) && isFinite(ty[i]);
      x[i] = ok ? fx[i] + (tx[i] - fx[i]) * e : tx[i];
      y[i] = ok ? fy[i] + (ty[i] - fy[i]) * e : ty[i];
    }
    if (t < 1) schedule(); else state.anim = null;
  }
  state.shownX = x; state.shownY = y;
  return [x, y];
}

// ------------------------------------------------------------------ framing (map, xy): fit rows into the view, animated
// Both views place a point at  centre + pan + scale·u,  so framing solves for scale and pan.
function frameView(V, rows, sx, sy, box, pad, schedule) {
  rows = rows.filter(i => isFinite(sx[i]) && isFinite(sy[i]));
  if (!rows.length) return false;
  const s = V.scale, cx = box.cx + V.tx, cy = box.cy + V.ty;
  let x0 = Infinity, x1 = -Infinity, y0 = Infinity, y1 = -Infinity;
  for (const i of rows) {
    const u = (sx[i] - cx) / s, v = (sy[i] - cy) / s;
    if (u < x0) x0 = u; if (u > x1) x1 = u; if (v < y0) y0 = v; if (v > y1) y1 = v;
  }
  const aw = Math.max(40, box.w - 2 * pad), ah = Math.max(40, box.h - 2 * pad);
  let ns = rows.length === 1 ? s : Math.min(aw / Math.max(x1 - x0, 1e-9), ah / Math.max(y1 - y0, 1e-9));
  ns = Math.max(0.05, Math.min(60, ns));
  animateView(V, ns, (x0 + x1) / 2, (y0 + y1) / 2, schedule);
  return true;
}
function animateView(V, ns, ux, uy, schedule, dur = 550) {
  // zoom geometrically while the view centre (in unscaled units) moves linearly: a steady glide in
  const s0 = V.scale, cx0 = -V.tx / s0, cy0 = -V.ty / s0, t0 = performance.now();
  V.viewAnim = t0;
  const step = () => {
    if (V.viewAnim !== t0) return;  // superseded by a new frame, a drag or the wheel
    const t = Math.min(1, (performance.now() - t0) / dur), e = ease(t);
    V.scale = s0 * Math.pow(ns / s0, e);
    V.tx = -V.scale * (cx0 + (ux - cx0) * e); V.ty = -V.scale * (cy0 + (uy - cy0) * e);
    (V === M ? mapPlot : xyPlot)?.bump();
    schedule();
    if (t < 1) requestAnimationFrame(step); else V.viewAnim = null;
  };
  requestAnimationFrame(step);
}
function frame(which) {
  const sel = [...S.sel].map(id => S.row.get(id)).filter(i => i != null);
  const rows = which === 'selection' && sel.length ? sel : S.order;
  if (S.view === 'map' && M.qx) {
    const cv = $('#map'), W = cv.clientWidth, H = cv.clientHeight;
    const pad = ($('#map-img').checked ? +$('#map-size').value / 2 : 0) + 18;
    let sx = M.qx, sy = M.qy, rs = rows;
    if (which !== 'selection' && M.dim === 3 && $('#map-contours').checked && M.box?.length) {  // the walls are part of "all"
      sx = Float64Array.from([...M.qx, ...M.box.map(p => p[0])]); sy = Float64Array.from([...M.qy, ...M.box.map(p => p[1])]);
      rs = [...rows, ...M.box.map((_, k) => S.n + k)];
    }
    return frameView(M, rs, sx, sy, { cx: W / 2, cy: H / 2, w: W, h: H }, pad, scheduleMap);
  }
  if (S.view === 'xy' && XY.qx && XY.geom) {
    const { ml, mr, mt, mb, W, H } = XY.geom, pw = W - ml - mr, ph = H - mt - mb;
    const pad = ($('#xy-img').checked ? +$('#xy-size').value / 2 : 0) + 10;
    let sx = XY.qx, sy = XY.qy, rs = rows;
    if (which !== 'selection' && XY.z && XY.box?.length) {  // in 3D "all" includes the box
      sx = Float64Array.from([...XY.qx, ...XY.box.map(p => p[0])]); sy = Float64Array.from([...XY.qy, ...XY.box.map(p => p[1])]);
      rs = [...rows, ...XY.box.map((_, k) => S.n + k)];
    }
    return frameView(XY, rs, sx, sy, { cx: ml + pw / 2, cy: mt + ph / 2, w: pw, h: ph }, pad + (XY.z ? 24 : 0), scheduleXy);
  }
  return false;
}
for (const v of ['map', 'xy']) { $(`#${v}-all`).onclick = () => frame('all'); $(`#${v}-sel`).onclick = () => frame('selection'); }

// ------------------------------------------------------------------ xy: two-axis explorer
// an explicit colour-by axis on a thumbnail: a thin bar under it, so the image's own colour stays visible
function colorBar(g, color, x, y, w, h) { g.fillStyle = color; g.fillRect(x - w / 2, y + h / 2 + 1, w, 2); }

const XY = { x: null, y: null, z: null, yaw: 0.6, pitch: 0.35, scale: 1, tx: 0, ty: 0, drag: null, px: null, py: null, hover: null };
let xyPending = false;
function scheduleXy() { if (!xyPending) { xyPending = true; requestAnimationFrame(() => { xyPending = false; drawXy(); }); } }
function xyDefaults() {
  if (!XY.x || !col(XY.x)) XY.x = col(`front.${S.space}`)?.some(isFinite) ? `front.${S.space}` : 'norm.edge';  // front.* is empty until a second batch
  if (!XY.y || !col(XY.y)) XY.y = col('norm.coverage') ? 'norm.coverage' : allAxes()[0];
}
function fillXySelects() {
  xyDefaults();
  if (XY.z && !col(XY.z)) XY.z = null;
  const empty = emptyAxes(), opt = k => el('option', { value: k }, empty.has(k) ? `${k}  ∅` : k);  // ∅: no image has a value
  for (const [id, v] of [['#xy-x', XY.x], ['#xy-y', XY.y]]) {
    const s = $(id); s.replaceChildren(...allAxes().map(opt)); s.value = v;
  }
  const z = $('#xy-z'); z.replaceChildren(el('option', { value: '' }, 'z'), ...allAxes().map(opt)); z.value = XY.z || '';
  z.classList.toggle('none', !XY.z);
  $('#xy-xtf').textContent = tfOf(XY.x); $('#xy-ytf').textContent = tfOf(XY.y); $('#xy-ztf').textContent = XY.z ? tfOf(XY.z) : '';
}
let emptyCache = { key: null, set: new Set() };
function emptyAxes() {  // axes no image has a value on (front.* before a second batch, say)
  const ks = allAxes(), key = `${S.version}|${ks.join(',')}`;
  if (emptyCache.key !== key) { const set = new Set(); for (const k of ks) { const c = col(k); if (c && !c.some(isFinite)) set.add(k); } emptyCache = { key, set }; }
  return emptyCache.set;
}
let xyPlot = null;
// how many filtered images can be placed, and if none, which axes are to blame (said once, quietly)
function plotNote(g, axes, cols, W, H, box) {
  let ok = 0; const vis = S.order.length;
  for (const i of S.order) { let f = true; for (const c of cols) if (!isFinite(c[i])) { f = false; break; } if (f) ok++; }
  if (ok === vis || !vis) return;
  g.font = '300 11px "Iosevka Field", monospace'; g.fillStyle = '#6a6a6a';
  if (ok) { g.textAlign = 'right'; g.fillText(`${ok.toLocaleString()} / ${vis.toLocaleString()}`, box[0] + box[2] - 6, box[1] + 14); return; }
  const empty = axes.filter((k, j) => !S.order.some(i => isFinite(cols[j][i])));
  const why = empty.some(k => k.startsWith('front.')) ? '  (front.* needs a second batch)' : '';
  g.textAlign = 'center';
  g.fillText(empty.length ? `no values: ${empty.join(', ')}${why}` : 'no image has all of these', box[0] + box[2] / 2, box[1] + box[3] / 2);
}
// xyz: three axes in a box, each normalised to its display range, with the map's 3D machinery
function drawXyz() {
  if (!xyPlot) xyPlot = new Plot($('#xy'), scheduleXy);
  const PL = xyPlot, { W, H, back: gb, front: g } = PL.begin();
  if (!PL.failed && (!PL.t32.idx || PL.t32.idx.n !== S.n) && !PL.loadingIdx) { PL.loadingIdx = true; PL.atlas(S.n).finally(() => { PL.loadingIdx = false; scheduleXy(); }); }
  const T = [tinfo(XY.x), tinfo(XY.y), tinfo(XY.z)]; if (T.some(t => !t)) { PL.clearSprites(); return; }
  const R = Math.min(W, H) * 0.32 * XY.scale, cx = W / 2 + XY.tx, cy = H / 2 + XY.ty;
  const cy_ = Math.cos(XY.yaw), sy_ = Math.sin(XY.yaw), cp = Math.cos(XY.pitch), sp = Math.sin(XY.pitch);
  const project = (x, y, z) => { const x1 = x * cy_ + z * sy_, z1 = -x * sy_ + z * cy_, y1 = y * cp - z1 * sp, z2 = y * sp + z1 * cp; return [cx + x1 * R, cy - y1 * R, z2]; };
  const U = T.map(t => { const [lo, hi] = t.dom; return v => ((v - lo) / (hi - lo) - 0.5) * 2; });  // display range -> -1..1
  const coords = new Array(S.n), qx = new Float64Array(S.n), qy = new Float64Array(S.n), qz = new Float64Array(S.n);
  for (let i = 0; i < S.n; i++) {
    const c = [U[0](T[0].c[i]), U[1](T[1].c[i]), U[2](T[2].c[i])]; coords[i] = c;
    const p = project(c[0], c[1], c[2]); qx[i] = p[0]; qy[i] = p[1]; qz[i] = p[2];
  }
  XY.qx = qx; XY.qy = qy;
  const [px, py] = tween(XY.tw || (XY.tw = {}), `${XY.x}|${XY.y}|${XY.z}|${tfOf(XY.x)}|${tfOf(XY.y)}|${tfOf(XY.z)}|${S.version}`, qx, qy, scheduleXy);
  XY.px = px; XY.py = py; XY.geom = { ml: 0, mr: 0, mt: 0, mb: 0, W, H };
  PL.background(cx, cy, XY.scale, false);
  const on = S.order, showC = $('#xy-contours').checked, showP = $('#xy-points').checked, showI = $('#xy-img').checked, sz = +$('#xy-size').value;
  const B = 1.06, lo = [-B, -B, -B], hi = [B, B, B];
  XY.box = drawWalls(gb, coords, project, W, H, showC, [lo, hi]);
  // sprites
  const cAxis = S.colorAxis || S.sortAxis, all = [...Array(S.n).keys()];
  const st = spriteStatics(XY, `3d|${S.version}|${S.maskV}|${cAxis}|${tfOf(cAxis)}|${showI}|${showP}|${S.n}|${S.sortAxis}|${S.sortDesc}`, () => {
    const kind = new Uint8Array(S.n);
    for (let i = 0; i < S.n; i++) kind[i] = S.mask[i] ? (showI ? 2 : showP ? 1 : 0) : (showP && !showI ? 3 : 0);
    return { kind, order: all.filter(i => kind[i]), rgba: rowRGBA(cAxis, [119, 119, 119], [38, 38, 38]) };
  });
  const pz = new Float32Array(S.n), ps = new Float32Array(S.n);
  for (let i = 0; i < S.n; i++) { const z = qz[i]; pz[i] = -z * 0.45; ps[i] = 1 + 0.3 * z; }
  PL.sprites({ key: XY.statKey, order: st.order, kind: st.kind, rgba: st.rgba, aspect: PL.t32?.idx?.aspect, px, py, pz, ps,
    thumb: showI ? sz : 0, pt: 2, ptDim: 1.2, bar: !!S.colorAxis, depth: true });
  // axes: the three edges meeting at the box's back corner, named at their far ends, values at both
  let back = null, bz = Infinity;
  for (const cx0 of [lo[0], hi[0]]) for (const cy0 of [lo[1], hi[1]]) for (const cz0 of [lo[2], hi[2]]) { const p = project(cx0, cy0, cz0); if (p[2] < bz) { bz = p[2]; back = [cx0, cy0, cz0]; } }
  const names = [XY.x, XY.y, XY.z];
  g.font = '300 10px "Iosevka Field", monospace';
  for (let a = 0; a < 3; a++) {
    const p0 = [...back], p1 = [...back]; p1[a] = -back[a];
    const s0 = project(...p0), s1 = project(...p1);
    const v0 = T[a].inv(T[a].dom[0] + (p0[a] / B / 2 + 0.5) * (T[a].dom[1] - T[a].dom[0]) * 1), v1 = T[a].inv(T[a].dom[0] + (p1[a] / B / 2 + 0.5) * (T[a].dom[1] - T[a].dom[0]));
    const off = (sA, sB) => { const dx = sB[0] - sA[0], dy = sB[1] - sA[1], L = Math.hypot(dx, dy) || 1; return [dx / L, dy / L]; };
    const [ux, uy] = off(s0, s1);
    g.fillStyle = '#555'; g.textAlign = 'center';
    g.fillText(fmt(v0), s0[0] - ux * 14, s0[1] - uy * 14 + 3);
    g.fillText(fmt(v1), s1[0] + ux * 14, s1[1] + uy * 14 + 3);
    g.fillStyle = '#aaa'; g.font = '300 11px "Iosevka Field", monospace';
    const tf = tfOf(names[a]) !== 'lin' ? ' · ' + tfOf(names[a]) : '';
    g.fillText(names[a] + tf, s1[0] + ux * 14, s1[1] + uy * 14 + 16);
    g.font = '300 10px "Iosevka Field", monospace';
  }
  plotNote(g, names, T.map(t => t.c), W, H, [0, 0, W, H]);
  // marks, lasso
  const lm = new Map(S.target.landmarks.map(l => [l.id, l.w]));
  for (const id of new Set([...S.sel, ...lm.keys()])) {
    const i = S.row.get(id); if (i == null || !isFinite(px[i])) continue;
    const s = (showI ? sz * ps[i] : 8) / 2 + 3;
    if (lm.has(id)) lmMark(g, px[i], py[i], s + 3, lm.get(id));
    if (S.sel.has(id)) { g.strokeStyle = CY; g.lineWidth = S.focus === id ? 2 : 1; g.strokeRect(px[i] - s, py[i] - s, 2 * s, 2 * s); }
  }
  g.lineWidth = 1;
  if (XY.hover != null && isFinite(px[XY.hover])) { const s = (showI ? sz : 8) / 2 + 3; g.strokeStyle = '#fff'; g.strokeRect(px[XY.hover] - s, py[XY.hover] - s, 2 * s, 2 * s); }
  if (XY.drag?.mode === 'lasso') drawLasso(g, XY.drag.poly, XY.drag.inv);
  if (XY.drag?.mode === 'rect') { const d = XY.drag; g.strokeStyle = '#00e5ff'; g.setLineDash([3, 3]); g.strokeRect(d.x0, d.y0, d.x - d.x0, d.y - d.y0); g.setLineDash([]); }
}
function drawXy() {
  if (S.view !== 'xy') return;
  xyDefaults();
  if (XY.z && col(XY.z)) return drawXyz();
  if (!xyPlot) xyPlot = new Plot($('#xy'), scheduleXy);
  const PL = xyPlot, { W, H, back: gb, front: g } = PL.begin();
  if (!PL.failed && (!PL.t32.idx || PL.t32.idx.n !== S.n) && !PL.loadingIdx) { PL.loadingIdx = true; PL.atlas(S.n).finally(() => { PL.loadingIdx = false; scheduleXy(); }); }
  const tx = tinfo(XY.x), ty = tinfo(XY.y); if (!tx || !ty) { PL.clearSprites(); return; }
  const ml = 54, mr = 16, mt = 36, mb = 34, pw = W - ml - mr, ph = H - mt - mb;
  const [xlo, xhi] = tx.dom, [ylo, yhi] = ty.dom;
  const cx = ml + pw / 2 + XY.tx, cy = mt + ph / 2 + XY.ty;
  const SX = t => cx + ((t - xlo) / (xhi - xlo) - 0.5) * pw * XY.scale;
  const SY = t => cy - ((t - ylo) / (yhi - ylo) - 0.5) * ph * XY.scale;
  const IX = s => xlo + ((s - cx) / (pw * XY.scale) + 0.5) * (xhi - xlo);
  const IY = s => ylo + (0.5 - (s - cy) / (ph * XY.scale)) * (yhi - ylo);
  const qx = new Float64Array(S.n), qy = new Float64Array(S.n);
  for (let i = 0; i < S.n; i++) { qx[i] = SX(tx.c[i]); qy[i] = SY(ty.c[i]); }
  XY.qx = qx; XY.qy = qy;
  const [px, py] = tween(XY.tw || (XY.tw = {}), `${XY.x}|${XY.y}|${tfOf(XY.x)}|${tfOf(XY.y)}|${S.version}`, qx, qy, scheduleXy);
  XY.px = px; XY.py = py; XY.geom = { ml, mr, mt, mb, W, H, IX, IY, SX, SY };
  PL.background(cx, cy, XY.scale);
  // back: grid, brush bands, the dataset's box, contours under points
  gb.font = '300 10px "Iosevka Field", monospace'; gb.strokeStyle = 'rgba(255,255,255,0.05)'; gb.lineWidth = 1;
  for (let k = 0; k <= 4; k++) {
    const sxv = ml + pw * k / 4, syv = mt + ph * k / 4;
    gb.beginPath(); gb.moveTo(sxv, mt); gb.lineTo(sxv, H - mb); gb.moveTo(ml, syv); gb.lineTo(W - mr, syv); gb.stroke();
  }
  for (const [k, isX] of [[XY.x, true], [XY.y, false]]) {
    const br = S.brushes[k]; if (!br) continue;
    const t = tinfo(k), a = t.fwd(br[0]), b = t.fwd(br[1]);
    gb.fillStyle = yeA(br[2] ? 0.035 : 0.07);
    if (isX) { const xa = isFinite(a) ? SX(a) : ml, xb = isFinite(b) ? SX(b) : W - mr; gb.fillRect(xa, mt, xb - xa, ph); }
    else { const ya = isFinite(b) ? SY(b) : mt, yb = isFinite(a) ? SY(a) : H - mb; gb.fillRect(ml, ya, pw, yb - ya); }
  }
  const on = S.order, showC = $('#xy-contours').checked, showP = $('#xy-points').checked, showI = $('#xy-img').checked, sz = +$('#xy-size').value;
  const all = [...Array(S.n).keys()];
  for (const gg of [gb, g]) { gg.save(); gg.beginPath(); gg.rect(ml, mt, pw, ph); gg.clip(); }
  datasetBox(gb, px, py, all, showI ? sz / 2 + 4 : 5);
  const xyIso = gg => { if (!showC) return; if (on.length < S.n) drawContours(gg, px, py, all, W, H, contourGray); drawContours(gg, px, py, on, W, H, contourCyan); };
  if (!showI) xyIso(gb);
  // sprites
  const cAxis = S.colorAxis || S.sortAxis;
  const st = spriteStatics(XY, `${S.version}|${S.maskV}|${cAxis}|${tfOf(cAxis)}|${showI}|${showP}|${S.n}|${S.sortAxis}|${S.sortDesc}`, () => {
    const kind = new Uint8Array(S.n);
    for (let i = 0; i < S.n; i++) kind[i] = S.mask[i] ? (showI ? 2 : showP ? 1 : 0) : (showP && !showI ? 3 : 0);
    const dim = all.filter(i => kind[i] === 3), top = on.filter(i => kind[i]).reverse();  // the sort's best on top
    return { kind, order: dim.concat(top), rgba: rowRGBA(cAxis, [119, 119, 119], [38, 38, 38], on.length > 2000 ? 128 : 217) };
  });
  PL.sprites({ key: XY.statKey, order: st.order, kind: st.kind, rgba: st.rgba, aspect: PL.t32?.idx?.aspect, px, py,
    thumb: showI ? sz : 0, pt: 1.6, ptDim: 1, bar: !!S.colorAxis, clip: [ml, mt, pw, ph] });
  // front: contours over thumbnails, marks, lasso
  if (showI) xyIso(g);
  const lm = new Map(S.target.landmarks.map(l => [l.id, l.w]));
  const hs = showI ? sz / 2 + 3 : 4;  // marks frame the thumbnail when thumbnails are shown
  for (const [id, w] of lm) { const i = S.row.get(id); if (i == null) continue; lmMark(g, px[i], py[i], hs + 3, w); }
  for (const id of S.sel) { const i = S.row.get(id); if (i == null) continue; g.strokeStyle = '#00e5ff'; g.lineWidth = id === S.focus ? 2 : 1; g.strokeRect(px[i] - hs, py[i] - hs, 2 * hs, 2 * hs); g.lineWidth = 1; }
  if (XY.hover != null) { g.strokeStyle = '#fff'; g.strokeRect(px[XY.hover] - hs, py[XY.hover] - hs, 2 * hs, 2 * hs); }
  if (XY.drag?.mode === 'lasso') drawLasso(g, XY.drag.poly, XY.drag.inv);
  if (XY.drag?.mode === 'rect') { const d = XY.drag; g.strokeStyle = '#00e5ff'; g.setLineDash([3, 3]); g.strokeRect(d.x0, d.y0, d.x - d.x0, d.y - d.y0); g.setLineDash([]); }
  gb.restore(); g.restore();
  // ticks, guides and names
  g.font = '300 10px "Iosevka Field", monospace'; g.fillStyle = '#555';
  for (let k = 0; k <= 4; k++) {
    const sxv = ml + pw * k / 4, syv = mt + ph * k / 4;
    g.textAlign = 'center'; g.fillText(fmt(tx.inv(IX(sxv))), sxv, H - mb + 13);
    g.textAlign = 'right'; g.fillText(fmt(ty.inv(IY(syv))), ml - 4, syv + 3);
  }
  xyGuides(g, px, py, tx, ty, { ml, mr, mt, mb, W, H });
  plotNote(g, [XY.x, XY.y], [tx.c, ty.c], W, H, [ml, mt, pw, ph]);
  g.fillStyle = '#aaa'; g.font = '300 11px "Iosevka Field", monospace';
  g.textAlign = 'right'; g.fillText(`${XY.x}${tfOf(XY.x) !== 'lin' ? ' · ' + tfOf(XY.x) : ''}`, W - mr, H - 6);
  g.save(); g.translate(12, mt); g.rotate(-Math.PI / 2); g.textAlign = 'right'; g.fillText(`${XY.y}${tfOf(XY.y) !== 'lin' ? ' · ' + tfOf(XY.y) : ''}`, 0, 0); g.restore();
}
function nearestXY(px, py, mx, my, maxd = 12) {
  let best = null, bd = maxd * maxd;
  for (const i of S.order) { const dx = px[i] - mx, dy = py[i] - my, d = dx * dx + dy * dy; if (d < bd) { bd = d; best = i; } }
  return best;
}
(() => {
  const cv = $('#xy');
  const pos = e => { const r = cv.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top]; };
  cv.addEventListener('mousedown', e => {
    const [x, y] = pos(e);
    XY.drag = e.shiftKey ? { mode: 'lasso', poly: [[x, y]], inv: e.altKey } : e.metaKey ? { mode: 'rect', x0: x, y0: y, x, y } : { mode: 'pan', x0: x, y0: y, lx: x, ly: y, moved: false };
    e.preventDefault();
  });
  window.addEventListener('mousemove', e => {
    if (S.view !== 'xy') return;
    const [x, y] = pos(e), d = XY.drag;
    if (d) {
      if (d.mode === 'lasso') d.poly.push([x, y]);
      if (d.mode === 'rect') { d.x = x; d.y = y; }
      if (d.mode === 'pan') {
        if (Math.abs(x - d.x0) + Math.abs(y - d.y0) > 3) d.moved = true;
        if (XY.z) { XY.yaw += (x - d.lx) * 0.008; XY.pitch = Math.max(-1.5, Math.min(1.5, XY.pitch + (y - d.ly) * 0.008)); }  // 3D: drag rotates
        else { XY.tx += x - d.lx; XY.ty += y - d.ly; xyPlot?.bump(); }
        d.lx = x; d.ly = y;
      }
      scheduleXy(); return;
    }
    if (e.target !== cv || !XY.px) return;
    const i = nearestXY(XY.px, XY.py, x, y);
    if (i !== XY.hover) { XY.hover = i; scheduleXy(); }
    if (i == null) hideHover(); else showHover(e.clientX, e.clientY, [S.ids[i]], `${S.cat.name[i]}  ${fmt(col(XY.x)[i])}, ${fmt(col(XY.y)[i])}${XY.z ? ', ' + fmt(col(XY.z)[i]) : ''}`);
  });
  window.addEventListener('mouseup', e => {
    const d = XY.drag; XY.drag = null; if (!d) return;
    if (d.mode === 'lasso' && d.poly.length > 3) {
      const rows = lassoRows(XY.px, XY.py, d.poly);
      S.sel.clear(); S.focus = null;
      addSet(`${d.inv ? '¬' : ''}◌ ${XY.x} × ${XY.y}${XY.z ? ' × ' + XY.z : ''} (${rows.size})`, rows, d.inv); return;
    }
    if (d.mode === 'rect') {
      const [x0, x1] = [Math.min(d.x0, d.x), Math.max(d.x0, d.x)], [y0, y1] = [Math.min(d.y0, d.y), Math.max(d.y0, d.y)];
      S.sel.clear();
      for (const i of S.order) if (XY.px[i] >= x0 && XY.px[i] <= x1 && XY.py[i] >= y0 && XY.py[i] <= y1) S.sel.add(S.ids[i]);
      recordSel(`▭ ${XY.x} × ${XY.y}${XY.z ? ' × ' + XY.z : ''} (${S.sel.size})`);
      renderChips(); scheduleXy(); return;
    }
    if (d.mode === 'pan' && !d.moved) { const i = nearestXY(XY.px, XY.py, d.x0, d.y0); if (i != null) pick(S.ids[i], e.shiftKey); }
  });
  cv.addEventListener('wheel', e => {
    e.preventDefault();
    const G = XY.geom; if (!G) return;
    const [x, y] = pos(e), f = Math.exp(-e.deltaY * 0.0015);
    const cx = G.ml + (G.W - G.ml - G.mr) / 2 + XY.tx, cy = G.mt + (G.H - G.mt - G.mb) / 2 + XY.ty;
    XY.tx += (x - cx) * (1 - f); XY.ty += (y - cy) * (1 - f); XY.scale *= f; xyPlot?.bump();
    scheduleXy();
  }, { passive: false });
  cv.addEventListener('dblclick', () => frame('all'));
  for (const ev of ['pointerdown', 'wheel']) cv.addEventListener(ev, () => { XY.viewAnim = null; }, { passive: true });
})();
$('#xy-x').onchange = e => { XY.x = e.target.value; fillXySelects(); scheduleXy(); };
$('#xy-y').onchange = e => { XY.y = e.target.value; fillXySelects(); scheduleXy(); };
$('#xy-xtf').onclick = () => cycleTf(XY.x);
$('#xy-ytf').onclick = () => cycleTf(XY.y);
$('#xy-swap').onclick = () => { [XY.x, XY.y] = [XY.y, XY.x]; fillXySelects(); scheduleXy(); };
$('#xy-z').onchange = e => { const was = !!XY.z; XY.z = e.target.value || null; if (was !== !!XY.z) { XY.scale = 1; XY.tx = 0; XY.ty = 0; } fillXySelects(); scheduleXy(); };
$('#xy-ztf').onclick = () => { if (XY.z) cycleTf(XY.z); };
for (const id of ['#xy-contours', '#xy-points', '#xy-img']) $(id).onchange = scheduleXy;
$('#xy-size').oninput = scheduleXy;

// ------------------------------------------------------------------ inspector
let inspectToken = 0;
async function renderInspect(id) {
  const tok = ++inspectToken;
  const box = $('#inspect');
  const info = await api(`/api/image/${id}`);
  if (tok !== inspectToken) return;
  const i = S.row.get(id);
  box.replaceChildren();
  const img = el('img', { src: thumbUrl(id), draggable: 'false' });
  const full = new Image(); full.onload = () => { if (tok === inspectToken) img.src = full.src; }; full.src = `/image/${id}`;
  const cv = el('canvas');
  const wrap = el('div', { class: 'im-wrap' }, img, cv);
  box.append(wrap);
  patchSelect(cv, id);
  const lmw = S.target.landmarks.find(l => l.id === id)?.w;
  const lk = likes()[id];
  box.append(el('div', { class: 'ops' },
    ...LIKE.map(([g, w, key]) => el('a', { class: 'btn' + (lk === w ? ' on' : ''), title: `learned.${S.like} (${key})`, onclick: () => like([id], w) }, g)),
    el('a', { class: 'btn', title: 'similar (selection)', onclick: () => similarQuery() }, '≈'),
    el('a', { class: 'btn', title: 'σ-near on pinned axes', onclick: () => statNear(id) }, 'σ≈'),
    el('a', { class: 'btn' + (lmw > 0 ? ' on' : ''), title: 'landmark', onclick: () => addLandmark(id, 1) }, '+'),
    el('a', { class: 'btn' + (lmw < 0 ? ' on' : ''), title: 'negative landmark', onclick: () => addLandmark(id, -1) }, '−'),
    el('a', { class: 'btn', title: 'open', href: `/image/${id}`, target: '_blank' }, '↗'),
  ));
  box.append(el('div', { class: 'title' }, info.name), el('div', { class: 'sub' }, `#${id} · ${info.width}×${info.height} · ${info.source} · b${info.batch}`), el('div', { class: 'sub' }, info.path));

  // neighbours, per space
  const nbSec = el('div', { class: 'sec' }, 'NEAR');
  const nbStrip = el('div', { class: 'strip-h' });
  let nbSpace = S.space, exact = false;
  const loadNb = async () => {
    nbStrip.replaceChildren(el('span', { class: 'dim' }, '…'));
    const q = exact && nbSpace === 'lpips' ? '&lpips=1' : '';
    const nb = await api(`/api/neighbours/${id}?space=${nbSpace}&k=20${q}`);
    nbStrip.replaceChildren(...nb.map(n => el('div', { class: 'n', onclick: e => pick(n.id, e.shiftKey) }, el('img', { src: thumbUrl(n.id), loading: 'lazy' }), el('span', {}, fmt(n.lpips ?? n.d)))));
    $$('a', nbSec).forEach(a => a.classList.toggle('on', a.dataset.s === nbSpace || (a.dataset.s === 'exact' && exact)));
  };
  for (const s of S.spaces) nbSec.append(el('a', { 'data-s': s, onclick: () => { nbSpace = s; loadNb(); } }, s));
  if (S.spaces.includes('lpips')) nbSec.append(el('a', { 'data-s': 'exact', title: 'exact LPIPS re-rank', onclick: () => { exact = !exact; nbSpace = 'lpips'; loadNb(); } }, '⁼'));
  box.append(nbSec, nbStrip);
  loadNb();

  // distinctive axes (z against corpus)
  const zs = [];
  for (const k of Object.keys(S.num)) {
    if (!S.axes[k] || k.startsWith('boring.') || k === 'aspect') continue;
    const c = S.num[k], v = c?.[i]; if (!isFinite(v)) continue;
    let s = 0, s2 = 0, n = 0; for (const x of c) if (isFinite(x)) { s += x; s2 += x * x; n++; }
    const m = s / n, sd = Math.sqrt(Math.max(1e-18, s2 / n - m * m));
    zs.push([k, v, (v - m) / sd]);
  }
  zs.sort((a, b) => Math.abs(b[2]) - Math.abs(a[2]));
  let showAll = false;
  const kv = el('div', { class: 'kv' });
  const fillKv = () => {
    kv.replaceChildren();
    for (const [k, v, z] of (showAll ? zs : zs.slice(0, 14))) {
      const zb = el('div', { class: 'z' }, el('i', { class: z >= 0 ? 'p' : 'n' }));
      zb.firstChild.style.width = Math.min(50, Math.abs(z) * 12) + '%';
      kv.append(el('span', { class: 'k', title: S.axes[k] ? `${S.axes[k].label} · ${z >= 0 ? S.axes[k].high : S.axes[k].low}` : k, onclick: () => { S.sortAxis = k; refresh(); } }, k), el('span', { class: 'v' }, fmt(v)), zb);
    }
  };
  fillKv();
  box.append(el('div', { class: 'sec' }, 'MEASURES', el('a', { onclick: e => { showAll = !showAll; e.target.classList.toggle('on', showAll); fillKv(); } }, 'all')), kv);

  // meta + recipe
  const meta = Object.entries(info.meta || {}).filter(([, v]) => v != null && v !== "");
  if (meta.length) {
    const mk = el('div', { class: 'kv' });
    for (const [k, v] of meta) mk.append(el('span', { class: 'k', title: k }, k), el('span', { class: 'v', style: 'grid-column: span 2; text-align:left' }, typeof v === 'number' ? fmt(v) : String(v)));
    box.append(el('div', { class: 'sec' }, 'META'), mk);
  }
  if (info.recipe) {
    const man = info.recipe.manifest;
    if (man?.parents) {
      box.append(el('div', { class: 'sec' }, 'RECIPE'),
        el('pre', {}, man.parents.map(p => `${p.weight >= 0 ? ' ' : ''}${p.weight.toFixed(3)}  ${p.key}`).join('\n')
          + (man.extrapolationGain ? `\n×${man.extrapolationGain.toFixed(2)} away from ${man.extrapolationPole}` : '') + `\nanchor ${man.anchor}`));
    }
    const raw = el('pre', { style: 'display:none' }, JSON.stringify(info.recipe.key || info.recipe, null, 1));
    box.append(el('div', { class: 'sec' }, el('a', { onclick: () => raw.style.display = raw.style.display ? '' : 'none' }, 'KEY')), raw);
  }
}
function patchSelect(cv, id) {
  let p0 = null;
  const pos = e => { const r = cv.getBoundingClientRect(); return [Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)), Math.max(0, Math.min(1, (e.clientY - r.top) / r.height))]; };
  const draw = (a, b) => {
    const r = cv.getBoundingClientRect(); cv.width = r.width; cv.height = r.height;
    const g = cv.getContext('2d'); g.clearRect(0, 0, cv.width, cv.height);
    if (!a) return;
    g.strokeStyle = CY; g.lineWidth = 1.5;
    g.strokeRect(Math.min(a[0], b[0]) * cv.width, Math.min(a[1], b[1]) * cv.height, Math.abs(b[0] - a[0]) * cv.width, Math.abs(b[1] - a[1]) * cv.height);
  };
  cv.addEventListener('mousedown', e => { p0 = pos(e); e.preventDefault(); });
  cv.addEventListener('mousemove', e => { if (p0) draw(p0, pos(e)); });
  cv.addEventListener('mouseup', async e => {
    if (!p0) return;
    const p1 = pos(e), a = p0; p0 = null;
    if (Math.abs(p1[0] - a[0]) < 0.02 && Math.abs(p1[1] - a[1]) < 0.02) { draw(null); return; }
    const box = [Math.min(a[0], p1[0]), Math.min(a[1], p1[1]), Math.max(a[0], p1[0]), Math.max(a[1], p1[1])];
    const r = await api('/api/query', { kind: 'patch', id, box });
    const name = `▢ #${id} ${box.map(v => v.toFixed(2)).join(',')}`;
    setQuery(name, r.column);
    S.patchBoxes[name] = r.boxes;
    refresh();
  });
}
function setQuery(name, column, sort = true) {
  const c = Float64Array.from(column, x => x == null ? NaN : x);
  c._t = Date.now();
  S.query[name] = c;
  const qs = Object.keys(S.query).filter(k => !k.startsWith('target'));
  while (qs.length > 8) { const k = qs.shift(); delete S.query[k]; delete S.patchBoxes[k]; }
  if (sort) { S.sortAxis = name; S.sortDesc = true; }
}
async function similarQuery() {
  const pos = [...S.sel];
  if (!pos.length) return;
  const neg = S.target.landmarks.filter(l => l.w < 0).map(l => l.id);
  const r = await api('/api/query', { kind: 'similar', space: S.space, positives: pos, negatives: [] });
  setQuery(`≈${S.space} ${pos.slice(0, 4).map(i => '#' + i).join(' ')}${pos.length > 4 ? '…' : ''}`, r.column);
  refresh();
}
function statNear(id) {
  const axes = S.pinned.size ? [...S.pinned] : Object.keys(S.num).filter(k => S.axes[k] && !k.startsWith('boring') && !k.startsWith('nov.') && !k.startsWith('front.'));
  const i0 = S.row.get(id), out = new Float64Array(S.n);
  for (const k of axes) {
    const z = zCol(col(k)), v0 = z[i0];
    if (!isFinite(v0)) continue;
    for (let i = 0; i < S.n; i++) out[i] += isFinite(z[i]) ? (z[i] - v0) ** 2 : 9;
  }
  setQuery(`σ≈ #${id} ${S.pinned.size ? [...S.pinned].join(',') : 'all'}`, Array.from(out, v => -Math.sqrt(v / axes.length)));
  refresh();
}

// ------------------------------------------------------------------ learned: ♥ and ✕ train learned.<name>
const LIKE = [['♥', 1, 'h'], ['✕', -1, 'x']];
const likes = () => S.learned.get(S.like)?.labels || {};
const heldOut = r => r?.auc != null ? r.auc.toFixed(2).replace(/^0/, '') : '';
// the same mark again takes it back
async function like(ids, w) {
  const now = likes();
  await learnedCall({ name: S.like, ids, w: ids.every(i => now[i] === w) ? 0 : w });
}
async function learnedCall(q) { applyLearned(await api('/api/learned', q)); }
// New values land under the images where they are: the order on screen waits for ⟲, so a run of marks doesn't shuffle the grid.
async function applyLearned(r, all) {
  if (all) { for (const k of Object.keys(S.num)) if (k.startsWith('learned.')) delete S.num[k]; S.learned = new Map(); }
  S.learnedRev = r.rev;
  for (const h of r.learned) {
    S.learned.set(h.name, h);
    if (h.column) { S.num[h.axis] = Float64Array.from(h.column, x => x == null ? NaN : x); S.num[h.axis]._t = Date.now(); S.axes[h.axis] = h.meaning; delete h.column; }
    else delete S.num[h.axis];
  }
  const uses = e => /\blearned\./.test(e);
  for (const e of Object.values(S.exprs)) if (uses(e)) await addExpr(e, true);
  const touched = k => k && (k.startsWith('learned.') || uses(S.exprs[k] || ''));
  if (!col(S.sortAxis)) { S.sortAxis = 'interest'; refresh(); }
  else if (touched(S.sortAxis) || Object.keys(S.brushes).some(touched)) S.stale = true;
  renderSortLabel(); renderAxes(); renderLearned();
  if (S.view === 'grid') renderGrid(false); else if (S.view === 'map') scheduleMap(); else if (S.view === 'xy') scheduleXy(); else if (S.view === 'pcp') schedulePc();
  if (S.focus != null) for (const [k, b] of LIKE.map(([, w], j) => [w, $$('#inspect .ops a')[j]])) b?.classList.toggle('on', likes()[S.focus] === k);
  if (S.target.mix.learned) targetChanged();
}
function renderLearned() {
  const r = S.learned.get(S.like), row = $('#l-inputs');
  $('#l-name').value = S.like;
  $('#l-names').replaceChildren(...[...S.learned.keys()].map(n => el('option', { value: n })));
  $('#l-n').textContent = r ? `${r.likes}♥ ${r.dislikes}✕` : '';
  $('#l-auc').textContent = heldOut(r);
  $('#l-auc').title = r?.auc != null ? `held-out AUC, against ${r.against === 'dislikes' ? '✕' : 'the corpus'} · interest ${heldOut({ auc: r.interest_auc })}` : r?.waiting || '';
  const spaces = r?.spaces || [], axes = r?.axes || ['stats'];
  const tog = (label, on, fn) => el('label', { class: 'tog' }, el('span', { class: on ? 'on' : '', onclick: fn }, label));
  const flip = (l, x) => l.includes(x) ? l.filter(y => y !== x) : [...l, x];
  const set = q => learnedCall({ name: S.like, ...q }).catch(e => flash($('#l-name'), e.message));
  row.replaceChildren(
    ...S.spaces.filter(s => s !== 'stats').map(s => tog(s, spaces.includes(s), () => set({ spaces: flip(spaces, s) }))),
    ...['stats', ...Object.keys(S.num).filter(k => k.startsWith('score.'))].map(a => tog(a, axes.includes(a), () => set({ axes: flip(axes, a) }))),
    tog('+−', r?.targets === 'all' || r?.targets?.length > 0, () => set({ targets: r?.targets === 'all' || r?.targets?.length ? [] : 'all' })));
  row.lastChild.title = "saved targets' landmarks are examples";
}

// ------------------------------------------------------------------ target
let curSide = 'inspect';
function setSide(s) {
  curSide = s;
  $$('#side-tabs a').forEach(a => a.classList.toggle('on', a.dataset.side === s));
  $$('.sidepane').forEach(p => p.classList.toggle('on', p.id === s));
  if (s === 'target') renderTarget();
  renderAxes();
}
$$('#side-tabs a').forEach(a => a.onclick = () => setSide(a.dataset.side));

function addLandmark(id, w) {
  const t = S.target, ex = t.landmarks.find(l => l.id === id);
  if (ex && ex.w === w) t.landmarks = t.landmarks.filter(l => l.id !== id);
  else if (ex) ex.w = w; else t.landmarks.push({ id, w });
  targetChanged();
  if (S.focus === id) renderInspect(id);
  if (S.view === 'grid') renderGrid(false); else if (S.view === 'map') scheduleMap();
}
function renderTarget() {
  const t = S.target;
  $('#t-name').value = t.name || '';
  $('#t-notes').value = t.notes || '';
  const sp = $('#t-space'); sp.replaceChildren(...S.spaces.map(s => el('option', { value: s }, s))); sp.value = t.space || S.space;
  const ld = $('#t-load'); ld.replaceChildren(el('option', { value: '' }, '—'), ...S.targets.map(x => el('option', { value: x.id }, x.name || `#${x.id}`))); ld.value = t.id || '';
  for (const k of ['sim', 'ranges', 'text', 'learned']) $(`#t-mix-${k}`).value = t.mix[k] ?? 0;
  renderLearned();
  const lms = $('#t-landmarks'); lms.replaceChildren();
  for (const l of t.landmarks) lms.append(el('div', { class: 'lm' + (l.w < 0 ? ' n' : '') },
    el('img', { src: thumbUrl(l.id), onclick: e => e.altKey ? (l.w = -l.w, targetChanged()) : pick(l.id) }),
    el('span', { class: 'x', onclick: () => { t.landmarks = t.landmarks.filter(x => x !== l); targetChanged(); } }, '×')));
  if (!t.landmarks.length) lms.append(el('div', { class: 'empty' }, '—'));
  renderRanges();
  const ts = $('#t-texts'); ts.replaceChildren();
  for (const x of t.text) ts.append(el('div', { class: 'r' },
    el('span', { class: 'w' + (x.w < 0 ? ' neg' : ''), onclick: () => { x.w = -x.w; targetChanged(); } }, x.w > 0 ? '+' : '−'),
    el('span', { class: 'k' }, x.t), el('span', { class: 'x', onclick: () => { t.text = t.text.filter(y => y !== x); targetChanged(); } }, '×')));
  $('#lm-n').textContent = t.landmarks.length || '';
  renderBest();
}
// a target can hold ranges on the corpus's own columns: not on expressions, searches or other targets' scores
const scorable = k => k in S.num && !S.query[k] && !(k in S.exprs) && !k.startsWith('target.');
// struck through: ranges the score leaves out, and brushes that ⇣ filters could not copy
function renderRanges() {
  const t = S.target, rs = $('#t-ranges'); rs.replaceChildren();
  if (!Object.keys(t.ranges).length && !S.refused.length) rs.append(el('div', { class: 'empty' }, '—'));
  for (const [k, [lo, hi]] of Object.entries(t.ranges)) {
    const a = S.axes[k];
    rs.append(el('div', { class: 'r' + (S.unscored.includes(k) ? ' off' : ''), title: S.unscored.includes(k) ? 'not scored' : a ? `${a.low} ↔ ${a.high}` : '' }, el('span', { class: 'k' }, k), el('span', {}, `${fmt(lo)} – ${fmt(hi)}`), el('span', { class: 'x', onclick: () => { delete t.ranges[k]; targetChanged(); } }, '×')));
  }
  for (const k of S.refused) if (!(k in t.ranges)) rs.append(el('div', { class: 'r off', title: 'not scored' }, el('span', { class: 'k' }, k), el('span', { class: 'x', onclick: () => { S.refused = S.refused.filter(x => x !== k); renderRanges(); } }, '×')));
}
// the target's current best matches, from its live score column
function renderBest() {
  const box = $('#t-best'); if (!box) return;
  const c = S.query['target*']; box.replaceChildren();
  if (!c) return;
  const lm = new Set(S.target.landmarks.map(l => l.id));
  const top = [...Array(S.n).keys()].filter(i => isFinite(c[i]) && S.mask[i]).sort((a, b) => c[b] - c[a]).slice(0, 8);
  for (const i of top) {
    const id = S.ids[i];
    box.append(el('img', { src: thumbUrl(id), class: lm.has(id) ? 'lm' : '', onclick: e => pick(id, e.shiftKey || e.metaKey),
      onmouseenter: e => showHover(e.clientX, e.clientY, [id], `#${id}  ${fmt(c[i])}`), onmouseleave: hideHover }));
  }
}
$('#t-add-sel').onclick = () => { for (const id of S.sel) if (!S.target.landmarks.some(l => l.id === id && l.w > 0)) addLandmark(id, 1); };
$('#t-sub-sel').onclick = () => { for (const id of S.sel) if (!S.target.landmarks.some(l => l.id === id && l.w < 0)) addLandmark(id, -1); };
let previewTimer = null;
function targetChanged() {
  $('#lm-n').textContent = S.target.landmarks.length || '';
  if (curSide === 'target') renderTarget();
  clearTimeout(previewTimer); previewTimer = setTimeout(previewTarget, 250);
}
const targetDef = () => ({ ...S.target, space: S.target.space || S.space, learned: S.target.learned || S.like });
async function previewTarget() {
  const t = targetDef();
  if (!t.mix.learned && !t.landmarks.length && !Object.keys(t.ranges).length && !t.text.length) { delete S.query['target*']; $('#t-desc').textContent = ''; S.unscored = []; renderRanges(); renderBest(); refresh(); return; }
  const r = await api('/api/targets/preview', t);
  $('#t-desc').textContent = r.description; S.unscored = r.facts.unscored; renderRanges();
  setQuery('target*', r.columns.total, false);
  for (const k of ['sim', 'ranges', 'text', 'learned']) if (r.columns[k]) setQuery(`target*.${k}`, r.columns[k], false); else delete S.query[`target*.${k}`];
  refresh(); renderBest();
}
$('#t-name').oninput = e => { S.target.name = e.target.value; };
$('#t-notes').oninput = e => { S.target.notes = e.target.value; };
$('#t-space').onchange = e => { S.target.space = e.target.value; targetChanged(); };
for (const k of ['sim', 'ranges', 'text', 'learned']) $(`#t-mix-${k}`).oninput = e => { S.target.mix[k] = +e.target.value; targetChanged(); };
$('#t-from-brush').onclick = () => {
  S.refused = [];
  for (const [k, [lo, hi, inv]] of Object.entries(S.brushes)) {
    if (inv || !scorable(k)) { S.refused.push((inv ? '¬' : '') + k); continue; }
    const [dlo, dhi] = axisDomain(k);
    S.target.ranges[k] = [isFinite(lo) ? lo : dlo - (dhi - dlo), isFinite(hi) ? hi : dhi + (dhi - dlo)];
  }
  targetChanged();
};
$('#l-name').onchange = e => {
  const n = e.target.value.trim();
  if (!/^[A-Za-z]\w{0,39}$/.test(n)) { flash(e.target); e.target.value = S.like; return; }
  S.like = n; localStorage.setItem('novelty.like', n);
  if (S.target.mix.learned) { S.target.learned = n; targetChanged(); }
  renderLearned(); if (S.view === 'grid') renderGrid(false); if (S.focus != null) renderInspect(S.focus);
};
$('#l-sort').onclick = () => { if (col(`learned.${S.like}`)) { S.sortAxis = `learned.${S.like}`; S.sortDesc = true; refresh(); } };
$('#t-clear-ranges').onclick = () => { S.target.ranges = {}; S.refused = []; targetChanged(); };
$('#t-text').onkeydown = e => { if (e.key === 'Enter' && e.target.value.trim()) { S.target.text.push({ t: e.target.value.trim(), w: 1 }); e.target.value = ''; targetChanged(); } };
$('#t-rank').onclick = () => { if (S.query['target*']) { S.sortAxis = 'target*'; S.sortDesc = true; refresh(); } };
$('#t-new').onclick = () => { S.target = newTarget(); S.refused = []; $('#t-out').replaceChildren(); targetChanged(); renderTarget(); };
$('#t-save').onclick = async () => {
  if (!S.target.name) S.target.name = `target ${S.targets.length + 1}`;
  const r = await api('/api/targets', targetDef());
  S.target.id = r.id; await loadTargets(); renderTarget();
};
$('#t-export').onclick = async () => {
  await $('#t-save').onclick();
  const r = await api(`/api/targets/${S.target.id}/export`, {});
  $('#t-out').replaceChildren(el('a', { href: r.zip }, r.zip.split('/').pop()), el('a', { href: r.readme, target: '_blank' }, 'README.md'), el('span', { class: 'sub' }, r.dir));
};
$('#t-load').onchange = e => {
  const x = S.targets.find(t => t.id === +e.target.value);
  if (!x) return;
  S.target = { ...newTarget(), ...JSON.parse(JSON.stringify(x)) }; S.refused = [];
  targetChanged(); renderTarget();
};
async function loadTargets() { S.targets = await api('/api/targets'); }

// ------------------------------------------------------------------ chrome
function tabs(sel, attr, fn) {
  $$(`${sel} a`).forEach(a => a.onclick = () => { $$(`${sel} a`).forEach(b => b.classList.toggle('on', b === a)); fn(a.dataset[attr]); });
}
function setView(v) {
  S.view = v;
  $$('#views a').forEach(a => a.classList.toggle('on', a.dataset.view === v));
  $$('.pane').forEach(p => p.classList.toggle('on', p.id === `${v}-view`));
  refresh();
}
$$('#views a').forEach(a => a.onclick = () => setView(a.dataset.view));
$('#space').onchange = e => { S.space = e.target.value; localStorage.setItem('novelty.space', S.space); refresh(); };
$('#axis-filter').oninput = renderAxes;
$('#expr').onkeydown = e => { if (e.key === 'Enter' && e.target.value.trim()) { if (addExpr(e.target.value.trim())) e.target.value = ''; } };
$('#ingest-go').onclick = async () => {
  const path = $('#ingest-path').value.trim(); if (!path) return;
  try { await api('/api/ingest', { path, watch: $('#ingest-watch').checked }); $('#ingest-path').value = ''; poll(); }
  catch (e) { $('#job').textContent = e.message; $('#job').className = 'err'; }
};
$('#ingest-path').onkeydown = e => { if (e.key === 'Enter') $('#ingest-go').onclick(); };
window.addEventListener('resize', () => refresh());
window.addEventListener('keydown', e => {
  if (e.target.matches('input, textarea, select')) return;
  if (e.metaKey || e.ctrlKey) return;   // ⌘/ctrl chords belong to the browser, or to Field around an embedded page
  if (e.key === 'Escape') {
    // embedded, a second escape (nothing left to clear) hands the keyboard back to Field
    if (EMBED && !S.sel.size && S.focus == null) { document.activeElement?.blur?.(); try { window.parent.focus(); } catch (_) { } return; }
    S.sel.clear(); S.focus = null; refresh();
  }
  if (e.key === '[') goSel(SH.pos - 1);
  if (e.key === ']') goSel(SH.pos + 1);
  if (e.key === 'a' || e.key === 'Home') frame('all');
  if (e.key === '.') frame('selection');
  if (e.key === 'f' || e.key === '=') similarQuery();
  for (const [, w, key] of LIKE) if (e.key === key && S.sel.size) like([...S.sel], w);
  if (S.focus != null && (e.key === '+' || e.key === 'l')) addLandmark(S.focus, 1);
  if (S.focus != null && (e.key === '-' || e.key === 'L')) addLandmark(S.focus, -1);
  const views = { 1: 'grid', 2: 'map', 3: 'xy', 4: 'pcp', 5: 'tree' }; if (views[e.key]) setView(views[e.key]);
  if (S.view === 'grid' && S.focus != null && ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(e.key)) {
    const k = S.order.indexOf(S.row.get(S.focus)), step = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -gridGeom.cols, ArrowDown: gridGeom.cols }[e.key];
    const nk = Math.max(0, Math.min(S.order.length - 1, k + step));
    e.preventDefault(); pick(S.ids[S.order[nk]]);
  }
});
// drag-drop upload
(() => {
  let depth = 0;
  window.addEventListener('dragenter', e => { depth++; $('#drop').classList.add('on'); e.preventDefault(); });
  window.addEventListener('dragleave', () => { if (--depth <= 0) $('#drop').classList.remove('on'); });
  window.addEventListener('dragover', e => e.preventDefault());
  window.addEventListener('drop', async e => {
    e.preventDefault(); depth = 0; $('#drop').classList.remove('on');
    const fd = new FormData();
    for (const f of e.dataTransfer.files) fd.append('files', f);
    fd.append('source', 'drop');
    await fetch('/api/upload', { method: 'POST', body: fd }); poll();
  });
})();

let lastJobErr = null, pollTimer = null, pollFast = 0;
function renderProgress(tasks) {
  const box = $('#progress');
  box.replaceChildren(...tasks.map(t => {
    const det = t.total > 0, frac = det ? Math.min(1, t.done / t.total) : 0;
    const bar = el('i', {}, el('b'));
    if (det) bar.firstChild.style.width = `${frac * 100}%`;
    const row = el('div', { class: 'pbar' + (det ? '' : ' ind') }, bar, el('span', { class: 'l' }, t.label),
      el('span', {}, det ? `${t.done}/${t.total}` : ''), el('span', {}, `${t.elapsed.toFixed(0)}s`));
    return row;
  }));
}
function fastPoll() { pollFast = Date.now() + 4000; clearTimeout(pollTimer); pollTimer = setTimeout(poll, 300); }
async function poll() {
  clearTimeout(pollTimer);
  let busyNow = false;
  try {
    const s = await api('/api/status');
    renderProgress(s.tasks || []);
    busyNow = (s.tasks || []).length > 0;
    const j = s.job;
    const busy = j.state === 'running' || s.pending;
    const err = s.history.find(h => !h.ok);
    if (busy) { $('#job').className = ''; $('#job').textContent = `${j.label || ''} ${j.total ? `${j.done}/${j.total}` : ''}${s.pending ? ` +${s.pending}` : ''}`; }
    else if (err && err.t !== lastJobErr && Date.now() / 1000 - err.t < 30) { $('#job').className = 'err'; $('#job').textContent = `${err.label}: ${err.error}`; lastJobErr = err.t; }
    else if (!err || err.t === lastJobErr) { if ($('#job').className !== 'err') $('#job').textContent = ''; }
    if (JSON.stringify(s.spaces) !== JSON.stringify(S.spaces)) {
      S.spaces = s.spaces;
      const sp = $('#space'); sp.replaceChildren(...s.spaces.map(x => el('option', { value: x }, x)));
      if (!s.spaces.includes(S.space)) S.space = s.spaces.includes('dino_norm') ? 'dino_norm' : s.spaces[0];
      sp.value = S.space;
    }
    if (s.version !== S.version && !busy) await loadTable();
    else if (s.learned !== S.learnedRev && !busy) await applyLearned(await api('/api/learned'), true);
    busyNow = busyNow || busy;
  } catch (e) { $('#job').className = 'err'; $('#job').textContent = '×'; }
  pollTimer = setTimeout(poll, busyNow || Date.now() < pollFast ? 400 : 1500);
}
(async () => {
  S.space = localStorage.getItem('novelty.space') || 'dino_norm';
  $('#tree-metric').value = localStorage.getItem('novelty.metric') || '';
  $('#tree-method').value = localStorage.getItem('novelty.method') || 'ward';
  await loadTargets();
  await poll();
  if (QS.get('view')) setView(QS.get('view'));
  if (['inspect', 'target', 'chat'].includes(QS.get('side'))) setSide(QS.get('side'));
})();

// ------------------------------------------------------------------ embedded: slim chrome, panes that fold away
function setPanes(rail, side) {
  document.documentElement.classList.toggle('no-rail', !rail);
  document.documentElement.classList.toggle('no-side', !side);
  $('#rail-tog').classList.toggle('on', rail); $('#side-tog').classList.toggle('on', side);
  refresh();
}
const panes = () => [!document.documentElement.classList.contains('no-rail'), !document.documentElement.classList.contains('no-side')];
$('#rail-tog').onclick = () => { const [r, s] = panes(); setPanes(!r, s); };
$('#side-tog').onclick = () => { const [r, s] = panes(); setPanes(r, !s); };
if (EMBED) {
  const flag = (k, dflt) => QS.has(k) ? QS.get(k) !== '0' : dflt;
  setPanes(flag('rail', innerWidth >= 640), flag('side', innerWidth >= 960));
}
