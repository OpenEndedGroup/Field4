/*
 * The byte picture shown by Kotlin's showBytes (afield/ui/visualization/ByteViewer.kt).
 *
 * The first half turns bytes into colours and touches no page. byte_picture.kt computes the same colours, and
 * BytePictureTest runs this file in node to compare them, so change the two together.
 * The second half is the panel: a 2-D canvas that colours only the rows on screen, so a drag costs the same on any
 * size of file. Measurements, including against WebGL, are in dev_docs/BYTE_PICTURES.md.
 */
(() => {
  const ramp = (...stops) => Uint32Array.from({length: 256}, (_, i) => {
    const p = i / 255 * (stops.length - 1), k = Math.min(stops.length - 2, Math.trunc(p));
    let rgb = 0;
    for (const shift of [16, 8, 0]) {
      const a = stops[k] >> shift & 255, b = stops[k + 1] >> shift & 255;
      rgb |= Math.floor(a + (b - a) * (p - k) + .5) << shift;
    }
    return rgb;
  });
  const ABOVE = ramp(0x000000, 0xb04a10, 0xff9a3c, 0xfff0c4), BELOW = ramp(0x000000, 0x1f4fb0, 0x4aa8ff, 0xc8ecff);
  const ENTROPY = ramp(0x000004, 0x420a68, 0x932667, 0xdd513a, 0xfca50a, 0xfcffa4);
  const PARTIAL = 0x2a2a33, NOT_FINITE = 0xff00ff, NONE = 0xffffffff;
  const table = f => Uint32Array.from({length: 256}, (_, b) => f(b));
  const GREY = table(b => b * 0x010101);
  const KIND = table(b => b === 0 ? 0x101018 : b === 255 ? 0xffffff : b >= 0x20 && b <= 0x7e ? 0x4da3ff : b < 0x20 || b === 0x7f ? 0x53c28b : 0xf2803c);
  const CHANGE = table(d => { const s = (d + 128 & 255) - 128; return (s < 0 ? BELOW : ABOVE)[Math.min(255, Math.abs(s) * 2)]; });
  const half = v => {
    const s = v & 0x8000 ? -1 : 1, e = v >> 10 & 31, f = v & 1023;
    return e === 0 ? s * f * 2 ** -24 : e === 31 ? (f ? NaN : s * Infinity) : s * (1 + f / 1024) * 2 ** (e - 15);
  };
  // Name, bytes in a pixel, and for the number looks how to read one and whether it can be below zero.
  const LOOKS = {
    Grey: [1], RGB: [3], BGR: [3], RGBA: [4], Kind: [1], Entropy: [1], Previous: [1], Above: [1],
    Bit0: [1], Bit1: [1], Bit2: [1], Bit3: [1], Bit4: [1], Bit5: [1], Bit6: [1], Bit7: [1],
    I8: [1, (d, i) => d.getInt8(i), true],
    U16: [2, (d, i, le) => d.getUint16(i, le), false], I16: [2, (d, i, le) => d.getInt16(i, le), true],
    U32: [4, (d, i, le) => d.getUint32(i, le), false], I32: [4, (d, i, le) => d.getInt32(i, le), true],
    F16: [2, (d, i, le) => half(d.getUint16(i, le)), true], F32: [4, (d, i, le) => d.getFloat32(i, le), true],
    F64: [8, (d, i, le) => d.getFloat64(i, le), true],
  };

  class Picture {
    constructor(bytes) {
      this.bytes = bytes; this.data = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
      this.blocks = new Uint8Array((bytes.length >> 4) + 1); this.known = new Uint8Array(this.blocks.length);
      this.original = null; this.scaleKey = ''; this.scaleValue = 1;
      this.set(256, 0, 'Grey', true);
    }
    set(width, offset, look, little) {
      this.width = width; this.offset = offset; this.look = look; this.little = little;
      this.cell = LOOKS[look][0];
      this.columns = Math.ceil(width / this.cell); this.rows = Math.ceil((this.bytes.length - offset) / width);
    }
    // First byte and byte after the last of pixel (x, y); null when there is none.
    span(x, y) {
      if (x < 0 || x >= this.columns || y < 0 || y >= this.rows) return null;
      const at = this.offset + y * this.width + x * this.cell;
      return at < this.bytes.length ? [at, Math.min(at + this.cell, this.offset + (y + 1) * this.width, this.bytes.length)] : null;
    }
    pixelOf(at) {
      if (at < this.offset || at >= this.bytes.length) return null;
      const r = at - this.offset;
      return [Math.floor(r % this.width / this.cell), Math.floor(r / this.width)];
    }
    entropy(block) {
      if (this.known[block]) return this.blocks[block];
      const b = this.bytes, from = Math.max(0, block * 16 - 120), to = Math.min(b.length, block * 16 + 136), n = to - from;
      const count = new Uint16Array(256);
      for (let i = from; i < to; i++) count[b[i]]++;
      let sum = 0;
      for (let v = 0; v < 256; v++) if (count[v]) sum += count[v] * Math.log2(count[v]);
      this.known[block] = 1;
      return this.blocks[block] = Math.trunc(Math.max(0, Math.log2(n) - sum / n) / 8 * 255 + .5);
    }
    scale() {
      const [size, read, signed] = LOOKS[this.look];
      if (!read) return 1;
      if (size === 1) return signed ? 128 : 255;
      const key = [this.look, this.width, this.offset, this.little].join();
      if (key === this.scaleKey) return this.scaleValue;
      const cells = this.columns * this.rows, n = Math.min(4096, cells), seen = [];
      for (let j = 0; j < n; j++) {
        const c = Math.floor(j * cells / n), s = this.span(c % this.columns, Math.floor(c / this.columns));
        if (!s || s[1] - s[0] !== size) continue;
        const v = Math.abs(read(this.data, s[0], this.little));
        if (Number.isFinite(v)) seen.push(v);
      }
      const sorted = Float64Array.from(seen).sort(), high = sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * 98 / 100))];
      this.scaleKey = key;
      return this.scaleValue = high > 0 ? high : sorted.length && sorted[sorted.length - 1] > 0 ? sorted[sorted.length - 1] : 1;
    }
    // 0xRRGGBB for pixels x0 to x0 + n of row y, every `step`th, into out from o; NONE where there is no byte.
    row(y, x0, n, step, out, o) {
      const b = this.bytes, size = b.length, cell = this.cell, look = this.look, first = this.offset + y * this.width;
      const end = Math.min(size, first + this.width), read = LOOKS[look][1];
      let at = first + x0 * cell, jump = cell * step, k = 0;
      if (read) {
        const scale = this.scale(), signed = LOOKS[look][2], d = this.data, le = this.little;
        for (; k < n && at + cell <= end; k++, at += jump) {
          const v = read(d, at, le);
          if (!Number.isFinite(v)) { out[o + k] = NOT_FINITE; continue; }
          const t = Math.min(255, Math.floor(Math.abs(v) / scale * 255 + .5));
          out[o + k] = signed ? (v < 0 ? BELOW : ABOVE)[t] : t * 0x010101;
        }
      } else if (cell === 1) {
        if (look === 'Entropy') for (; k < n && at < end; k++, at += jump) out[o + k] = ENTROPY[this.entropy(at >> 4)];
        else if (look === 'Previous') for (; k < n && at < end; k++, at += jump) out[o + k] = at === 0 ? 0 : CHANGE[b[at] - b[at - 1] & 255];
        else if (look === 'Above') {
          const w = this.width;
          for (; k < n && at < end; k++, at += jump) out[o + k] = y === 0 ? 0 : CHANGE[b[at] - b[at - w] & 255];
        } else if (look.startsWith('Bit')) {
          const bit = Number(look[3]);
          for (; k < n && at < end; k++, at += jump) out[o + k] = b[at] >> bit & 1 ? 0xffffff : 0;
        } else {
          const lut = look === 'Kind' ? KIND : GREY;
          for (; k < n && at < end; k++, at += jump) out[o + k] = lut[b[at]];
        }
      } else {
        const r = look === 'BGR' ? 2 : 0, l = 2 - r;
        for (; k < n && at + cell <= end; k++, at += jump) out[o + k] = b[at + r] << 16 | b[at + 1] << 8 | b[at + l];
      }
      for (; k < n; k++, at += jump) out[o + k] = at < end ? PARTIAL : NONE;
      const was = this.original;
      if (was) for (k = 0, at = first + x0 * cell; k < n && at < end; k++, at += jump) {
        let changed = false;
        for (let i = at; i < at + cell && i < end; i++) if (i >= was.length || was[i] !== b[i]) { changed = true; break; }
        const v = out[o + k], mix = (s, to) => (changed ? (v >> s & 255) * 77 + to * 179 >> 8 : (v >> s & 255) * 90 >> 8) << s;
        out[o + k] = mix(16, 0xff) | mix(8, 0x4f) | mix(0, 0xa0);
      }
    }
  }
  const inside = (p, at) => at >= p.start && (p.count === 1 ? at < p.start + p.length : at < p.start + p.stride * p.count && (at - p.start) % p.stride < p.length);
  if (typeof document === 'undefined') { globalThis.fieldBytes = {Picture, LOOKS, NONE, inside}; return; }

  // ---- the panel ------------------------------------------------------------------------------
  const root = document.currentScript.closest('.field-byte-view');
  if (!root || root.dataset.ready) return;
  root.dataset.ready = 'true';
  const config = JSON.parse(root.querySelector('.fbv-config').textContent), H = config.height, STRIP = 40, GUTTER = 62;
  if (!document.getElementById('field-byte-view-style')) {
    const style = document.createElement('style'); style.id = 'field-byte-view-style';
    style.textContent = `
.field-byte-view{box-sizing:border-box;background:#000;color:rgba(255,255,255,.8);font:11px/1.4 "Iosevka Web","IBM Plex Mono",ui-monospace,monospace;padding:10px 12px;border-radius:4px}
.field-byte-view .fbv-bar{display:flex;flex-wrap:wrap;gap:6px 12px;align-items:center;margin-bottom:8px}
.field-byte-view .fbv-title{flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;color:#fff}
.field-byte-view label{display:flex;gap:5px;align-items:center;color:rgba(255,255,255,.55)}
.field-byte-view button,.field-byte-view select,.field-byte-view input{box-sizing:border-box;height:24px;margin:0;border-radius:6px;border:1px solid rgba(255,255,255,.18);background:#0c0c0c;color:rgba(255,255,255,.88);font:inherit;padding:0 7px}
.field-byte-view button{min-width:24px;cursor:pointer}
.field-byte-view button:hover{border-color:#63c7dc}
.field-byte-view button[aria-pressed=true]{background:#17414a;border-color:#63c7dc}
.field-byte-view input{width:58px;text-align:right;-moz-appearance:textfield}
.field-byte-view input::-webkit-inner-spin-button{display:none}
.field-byte-view :focus-visible{outline:1px solid #63c7dc;outline-offset:1px}
.field-byte-view canvas{display:block;touch-action:none}
.field-byte-view .fbv-curve{width:100%;height:66px;cursor:ew-resize;margin-bottom:6px}
.field-byte-view .fbv-main{display:flex;gap:6px;outline:none;user-select:none}
.field-byte-view .fbv-stage{position:relative;flex:1;min-width:0;overflow:hidden}
.field-byte-view .fbv-main>canvas{flex:none}
.field-byte-view .fbv-picture{cursor:crosshair}
.field-byte-view .fbv-edge{position:absolute;top:0;width:15px;margin-left:-2px;cursor:ew-resize;touch-action:none}
.field-byte-view .fbv-edge::before{content:"";position:absolute;left:2px;top:0;bottom:0;border-left:2px solid #63c7dc}
.field-byte-view .fbv-edge::after{content:"";position:absolute;left:-1px;top:calc(50% - 20px);width:8px;height:40px;border-radius:4px;background:#63c7dc}
.field-byte-view .fbv-map{cursor:pointer}
.field-byte-view .fbv-foot{margin-top:7px;min-height:32px;white-space:pre;overflow:hidden;color:rgba(255,255,255,.72)}
.field-byte-view .fbv-foot b{color:#ffdf73;font-weight:400}`;
    document.head.append(style);
  }
  const el = (tag, cls, parent, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text) e.textContent = text; parent?.append(e); return e; };
  const bar = el('div', 'fbv-bar', root), title = el('span', 'fbv-title', bar, config.title);
  const field = (name, hint) => {
    const label = el('label', '', bar, name); label.title = hint;
    const less = el('button', '', label, '−'), box = el('input', '', label), more = el('button', '', label, '+');
    box.type = 'number'; less.setAttribute('aria-label', name + ' down'); more.setAttribute('aria-label', name + ' up'); box.setAttribute('aria-label', name);
    return {less, box, more};
  };
  const widthField = field('width', 'Bytes in a row. Arrow keys left and right change it by one'), offsetField = field('offset', 'Bytes left out at the start');
  const lookLabel = el('label', '', bar, 'look'), lookSelect = el('select', '', lookLabel);
  for (const name of Object.keys(LOOKS)) { const o = el('option', '', lookSelect, name); o.value = name; }
  const orderButton = el('button', '', bar), columnButton = el('button', '', bar, 'column');
  orderButton.title = 'Which end of a number comes first'; columnButton.title = 'Drag to pick the same bytes in every row (or hold Alt)';
  const zoomOut = el('button', '', bar, '−'), zoomIn = el('button', '', bar, '+'), fitButton = el('button', '', bar, 'fit');
  zoomOut.title = 'Smaller'; zoomIn.title = 'Bigger'; fitButton.title = 'Fit a row to the panel';
  const curve = el('canvas', 'fbv-curve', root), main = el('div', 'fbv-main', root); main.tabIndex = 0;
  main.setAttribute('aria-label', 'Byte picture. Drag to pick bytes, drag the right edge to change the width, wheel to scroll.');
  const gutter = el('canvas', '', main), stage = el('div', 'fbv-stage', main), canvas = el('canvas', 'fbv-picture', stage), edge = el('div', 'fbv-edge', stage), map = el('canvas', 'fbv-map', main);
  edge.title = 'Drag to change how many bytes are in a row';
  const foot = el('div', 'fbv-foot', root), dpr = Math.min(2, window.devicePixelRatio || 1);
  stage.style.height = H + 'px'; gutter.style.width = GUTTER + 'px'; map.style.width = STRIP + 'px';

  let state = config.state, picture = null, widths = null, view = {row: config.page.row || 0, column: config.page.column || 0, zoom: config.page.zoom || 0};
  let column = false, hover = null, asked = 0, dirty = true, mapDirty = true, loaded = -1, loading = false, held = false, fitted = !config.page.zoom;
  const small = document.createElement('canvas'), smallContext = small.getContext('2d', {willReadFrequently: true});
  // For measuring a drag: how long each redraw took, and when it happened.
  const frames = root.fieldByteFrames = [];
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  const viewWidth = () => stage.clientWidth || 700;
  const step = () => view.zoom < 1 ? Math.round(1 / view.zoom) : 1;
  const rowsShown = () => Math.max(1, Math.floor(H / view.zoom)), columnsShown = () => Math.max(1, Math.floor(viewWidth() / view.zoom));

  const fit = () => {
    const c = picture.columns, w = viewWidth() - 16;
    view.zoom = c <= w ? clamp(Math.floor(w / c), 1, 8) : 1 / Math.ceil(c / w);
    view.column = 0; fitted = true;
  };
  const settle = () => {
    view.row = clamp(view.row, 0, Math.max(0, picture.rows - Math.max(1, Math.floor(H / view.zoom))));
    view.column = clamp(view.column, 0, Math.max(0, picture.columns - Math.min(8, columnsShown())));
  };
  // Scroll so that the picked bytes show, when none of them do.
  const reveal = () => {
    const p = state.pick; if (!p) return;
    const a = picture.pixelOf(Math.max(p.start, state.offset)), b = picture.pixelOf(p.start + p.stride * (p.count - 1) + p.length - 1);
    if (a && b && (a[1] >= view.row + rowsShown() || b[1] < view.row)) { view.row = a[1] - Math.min(4, rowsShown() >> 2); settle(); }
  };
  const draw = () => { if (!asked) asked = requestAnimationFrame(() => { asked = 0; paint(); }); };
  const change = (next, {tell = true, refit = false} = {}) => {
    if (!picture) { Object.assign(state, next); return; }
    // Keep a byte still while the rows change under it: the picked one if it shows, else the top left.
    const p = state.pick && picture.pixelOf(state.pick.start), showing = p && p[1] >= view.row && p[1] < view.row + rowsShown();
    const still = showing ? state.pick.start : state.offset + view.row * state.width, down = showing ? p[1] - view.row : 0;
    const moved = next.width !== undefined || next.offset !== undefined || next.look !== undefined || next.little !== undefined;
    Object.assign(state, next);
    state.width = clamp(Math.round(state.width) || 1, 1, picture.bytes.length); state.offset = clamp(Math.round(state.offset) || 0, 0, picture.bytes.length - 1);
    if (!LOOKS[state.look]) state.look = 'Grey';
    const cells = picture.columns;
    picture.set(state.width, state.offset, state.look, state.little);
    if (refit || (!view.zoom)) fit();
    if (moved) { const q = picture.pixelOf(still); view.row = q ? q[1] - down : 0; }
    if (picture.cell !== undefined && cells !== picture.columns && view.column >= picture.columns) view.column = 0;
    settle(); dirty = true; draw();
    if (tell) report(moved);
  };

  // At most one message each 40 ms while something is dragged, and always the last.
  let waiting = null, again = false;
  const report = moved => {
    again ||= !!moved;
    if (waiting) return;
    waiting = setTimeout(() => {
      waiting = null;
      const send = window.sendViaAfield || (() => { try { return window.parent.sendViaAfield; } catch (_) { return null; } })();
      send?.('string-update', {controlId: 'byte-view-' + config.id, value: JSON.stringify({width: state.width, offset: state.offset, look: state.look, little: state.little, pick: state.pick, again, page: {...view, zoom: fitted ? 0 : view.zoom}})});
      again = false;
    }, 40);
  };

  const sized = (c, w, h) => { const pw = Math.round(w * dpr), ph = Math.round(h * dpr); if (c.width !== pw || c.height !== ph) { c.width = pw; c.height = ph; c.style.width = w + 'px'; c.style.height = h + 'px'; } const g = c.getContext('2d'); g.setTransform(dpr, 0, 0, dpr, 0, 0); g.clearRect(0, 0, w, h); return g; };
  const FONT = '"Iosevka Web", ui-monospace, monospace', hex = (v, n) => v.toString(16).padStart(n, '0');

  // Pixels for w by h points of the picture from the current corner. When several share a point it is their average,
  // or the average of a few spread through it: two each way while a hand is moving, four once it stops.
  const shade = (w, h) => {
    const k = step(), image = smallContext.createImageData(w, h), out = new Uint32Array(image.data.buffer), pick = state.pick, cell = picture.cell;
    const per = Math.min(k, held ? 2 : 4), line = new Uint32Array(w), red = new Uint32Array(w), green = new Uint32Array(w), blue = new Uint32Array(w), many = new Uint32Array(w);
    for (let y = 0; y < h; y++) {
      if (k > 1) for (const sum of [red, green, blue, many]) sum.fill(0);
      for (let j = 0; j < per; j++) for (let i = 0; i < per; i++) {
        const row = view.row + y * k + Math.floor(j * k / per), column = view.column + Math.floor(i * k / per);
        if (row >= picture.rows || column >= picture.columns) continue;
        picture.row(row, column, w, k, line, 0);
        if (pick) {
          let at = state.offset + row * state.width + column * cell;
          for (let x = 0; x < w; x++, at += cell * k) if (line[x] !== NONE && !inside(pick, at)) line[x] = (line[x] >> 1 & 0x7f7f7f) - (line[x] >> 3 & 0x1f1f1f);
        }
        if (k === 1) for (let x = 0; x < w; x++) { const v = line[x]; out[y * w + x] = v === NONE ? 0 : 0xff000000 | (v & 255) << 16 | v & 0xff00 | v >> 16; }
        else for (let x = 0; x < w; x++) { const v = line[x]; if (v === NONE) continue; red[x] += v >> 16; green[x] += v >> 8 & 255; blue[x] += v & 255; many[x]++; }
      }
      if (k > 1) for (let x = 0; x < w; x++) { const c = many[x]; out[y * w + x] = c ? 0xff000000 | blue[x] / c << 16 | (green[x] / c & 255) << 8 | red[x] / c & 255 : 0; }
    }
    return image;
  };

  const paint = () => {
    if (!picture || !root.isConnected || !stage.clientWidth) return;
    const began = performance.now(), W = viewWidth(), z = view.zoom, k = step(), scale = z < 1 ? 1 : z;
    const across = Math.min(Math.ceil(W / scale), Math.ceil((picture.columns - view.column) / k)), down = Math.min(Math.ceil(H / scale), Math.ceil((picture.rows - view.row) / k));
    const g = sized(canvas, W, H);
    if (small.width !== across || small.height !== down) { small.width = across; small.height = down; }
    smallContext.putImageData(shade(across, down), 0, 0);
    g.imageSmoothingEnabled = false;
    g.drawImage(small, 0, 0, across * scale, down * scale);
    if (z >= 18 && picture.cell === 1) letters(g, across, down, z);
    if (state.pick) outline(g, z, W);
    // The edge to drag, and the addresses of the rows.
    const right = (picture.columns - view.column) * z;
    edge.style.left = clamp(right, 0, W - 10) + 'px'; edge.style.height = Math.min(H, down * scale) + 'px';
    const a = sized(gutter, GUTTER, H), every = Math.max(1, Math.ceil(16 / z));
    a.font = '10px ' + FONT; a.textAlign = 'right'; a.textBaseline = 'middle'; a.fillStyle = 'rgba(255,255,255,.42)';
    for (let y = Math.ceil(view.row / every) * every; y < picture.rows && (y - view.row) * z < H - 4; y += every) a.fillText(hex(state.offset + y * state.width, 6), GUTTER - 4, (y - view.row) * z + Math.max(z / 2, 5));
    if (dirty) { fields(); drawCurve(); dirty = false; }
    drawMap(); say();
    root.setAttribute('aria-busy', String(!widths));
    root.dataset.width = state.width; root.dataset.row = view.row; root.dataset.zoom = z;
    frames.push([began, performance.now() - began]); if (frames.length > 2000) frames.splice(0, 1000);
  };

  const letters = (g, across, down, z) => {
    g.font = Math.min(14, Math.floor(z * .55)) + 'px ' + FONT; g.textAlign = 'center'; g.textBaseline = 'middle';
    const line = new Uint32Array(across);
    for (let y = 0; y < down; y++) {
      picture.row(view.row + y, view.column, across, 1, line, 0);
      for (let x = 0; x < across; x++) {
        const s = picture.span(view.column + x, view.row + y); if (!s) continue;
        const v = line[x], light = (v >> 16) * .3 + (v >> 8 & 255) * .59 + (v & 255) * .11;
        const chosen = !state.pick || inside(state.pick, s[0]);
        g.fillStyle = light > 130 && chosen ? 'rgba(0,0,0,.8)' : 'rgba(255,255,255,.75)';
        g.fillText(hex(picture.bytes[s[0]], 2), (x + .5) * z, (y + .5) * z);
      }
    }
  };

  // A line round the picked bytes when they make one shape at this width.
  const outline = (g, z, W) => {
    const p = state.pick, a = picture.pixelOf(p.start), b = picture.pixelOf(p.start + p.stride * (p.count - 1) + p.length - 1);
    if (!b) return;
    const from = a || [0, 0], X = c => (c - view.column) * z, Y = r => (r - view.row) * z, all = picture.columns;
    g.strokeStyle = '#ffdf73'; g.lineWidth = 1.5; g.beginPath();
    if (p.count > 1) {
      if (p.stride !== state.width || from[0] > b[0]) return;
      g.rect(X(from[0]), Y(from[1]), X(b[0] + 1) - X(from[0]), Y(b[1] + 1) - Y(from[1]));
    } else if (from[1] === b[1]) g.rect(X(from[0]), Y(from[1]), X(b[0] + 1) - X(from[0]), z);
    else {
      g.moveTo(X(from[0]), Y(from[1])); g.lineTo(X(all), Y(from[1])); g.lineTo(X(all), Y(b[1])); g.lineTo(X(b[0] + 1), Y(b[1])); g.lineTo(X(b[0] + 1), Y(b[1] + 1));
      g.lineTo(X(0), Y(b[1] + 1)); g.lineTo(X(0), Y(from[1] + 1)); g.lineTo(X(from[0]), Y(from[1] + 1)); g.closePath();
    }
    g.stroke();
  };

  // ---- likely widths ---------------------------------------------------------------------------
  const curveX = (w, W) => 4 + (W - 8) * Math.log(w) / Math.log(Math.max(2, widths.likeness.length - 1));
  const drawCurve = () => {
    const W = curve.clientWidth || 700, h = 66, g = sized(curve, W, h), base = h - 15, top = 15;
    g.font = '10px ' + FONT; g.textBaseline = 'alphabetic';
    if (!widths) { g.fillStyle = 'rgba(255,255,255,.4)'; g.fillText('measuring the likely widths…', 4, 30); return; }
    const like = widths.likeness, most = like.length - 1;
    if (most < 2) return;
    g.fillStyle = 'rgba(255,255,255,.34)';
    let last = -1, high = 0;
    for (let w = 1; w <= most; w++) {
      const x = Math.floor(curveX(w, W));
      if (x !== last) { last = x; high = 0; }
      const tall = clamp(like[w], 0, 1) * (base - top);
      if (tall > high) { g.fillRect(x, base - tall, w < 12 ? 2 : 1, tall - high); high = tall; }
    }
    g.fillStyle = 'rgba(255,255,255,.2)'; g.fillRect(4, base, W - 8, 1);
    g.textAlign = 'center'; const taken = [];
    const free = (x, n) => { const r = n * 3.2 + 3; if (taken.some(([a, b]) => x + r > a && x - r < b)) return false; taken.push([x - r, x + r]); return true; };
    // The current width, its multiples underneath, and the best guesses along the top.
    const now = curveX(clamp(state.width, 1, most), W);
    free(now, String(state.width).length + 1);
    g.fillStyle = '#63c7dc'; g.fillRect(now - 1, top - 2, 2, base - top + 4); g.fillText(state.width, clamp(now, 14, W - 14), 10);
    for (const guess of widths.guesses) {
      const x = curveX(guess.width, W), y = base - clamp(guess.likeness, 0, 1) * (base - top);
      g.fillStyle = '#ffb45e'; g.beginPath(); g.arc(x, y, 2.5, 0, 7); g.fill();
      if (free(x, String(guess.width).length)) g.fillText(guess.width, clamp(x, 10, W - 14), 10);
    }
    taken.length = 0; g.fillStyle = 'rgba(99,199,220,.8)';
    for (let m = 2; m * state.width <= most && m < 9; m++) { const x = curveX(m * state.width, W); g.fillRect(x, base + 1, 1, 3); if (free(x, 2)) g.fillText('×' + m, Math.min(x, W - 10), h - 2); }
  };

  // ---- the whole file, by entropy, with a frame round what shows ---------------------------------
  let mapImage = null;
  const drawMap = () => {
    const g = sized(map, STRIP, H), n = picture.bytes.length;
    if (mapDirty) {
      mapDirty = false; mapImage = document.createElement('canvas');
      const tall = Math.min(H, Math.max(1, Math.ceil(n / STRIP))); mapImage.width = STRIP; mapImage.height = tall;
      const c = mapImage.getContext('2d'), image = c.createImageData(STRIP, tall), out = new Uint32Array(image.data.buffer);
      for (let i = 0; i < out.length; i++) { const at = Math.floor(i * n / out.length); const v = ENTROPY[picture.entropy(at >> 4)]; out[i] = 0xff000000 | (v & 255) << 16 | v & 0xff00 | v >> 16; }
      c.putImageData(image, 0, 0);
    }
    g.imageSmoothingEnabled = false; g.drawImage(mapImage, 0, 0, STRIP, H);
    const y0 = (state.offset + view.row * state.width) / n * H, y1 = Math.min(n, state.offset + (view.row + rowsShown()) * state.width) / n * H;
    g.strokeStyle = '#fff'; g.lineWidth = 1.5; g.strokeRect(1, clamp(y0, 1, H - 4), STRIP - 2, Math.max(3, Math.min(y1 - y0, H - 2)));
    if (state.pick) { const p = state.pick; g.fillStyle = '#ffdf73'; g.fillRect(0, p.start / n * H, 4, Math.max(2, (p.stride * (p.count - 1) + p.length) / n * H)); }
  };

  // ---- words -----------------------------------------------------------------------------------
  const fields = () => {
    if (document.activeElement !== widthField.box) widthField.box.value = state.width;
    if (document.activeElement !== offsetField.box) offsetField.box.value = state.offset;
    lookSelect.value = state.look; columnButton.setAttribute('aria-pressed', String(column));
    const long = LOOKS[state.look][1] && picture.cell > 1;
    orderButton.style.display = long ? '' : 'none'; orderButton.textContent = state.little ? 'little end first' : 'big end first';
  };
  const short = v => !Number.isFinite(v) ? String(v) : v !== 0 && (Math.abs(v) >= 1e6 || Math.abs(v) < 1e-3) ? v.toExponential(3) : String(Number(v.toPrecision(6)));
  const say = () => {
    foot.replaceChildren();
    const p = state.pick, n = picture.bytes.length;
    if (hover) {
      const s = picture.span(hover[0], hover[1]);
      if (s) {
        const at = s[0], d = picture.data, le = state.little, b = picture.bytes[at], parts = [`byte ${at} (0x${hex(at, 1)})`, `row ${hover[1]}, ${(at - state.offset) % state.width} in`, `${hex(b, 2)} = ${b}${b >= 32 && b < 127 ? ` “${String.fromCharCode(b)}”` : ''}`];
        if (at + 2 <= n) parts.push('i16 ' + d.getInt16(at, le)); if (at + 4 <= n) parts.push('i32 ' + d.getInt32(at, le), 'f32 ' + short(d.getFloat32(at, le)));
        foot.append(parts.join('   '));
      }
    } else foot.append(`${n.toLocaleString('en')} bytes in ${picture.rows.toLocaleString('en')} rows of ${state.width}` + (LOOKS[state.look][1] && picture.cell > 1 ? `   brightest at ±${short(picture.scale())}` : ''));
    foot.append('\n');
    if (p) el('b', '', foot, p.count === 1 ? `picked ${p.length} byte${p.length === 1 ? '' : 's'}, ${p.start} to ${p.start + p.length - 1}` : `picked ${p.length} byte${p.length === 1 ? '' : 's'} from ${p.start}, again every ${p.stride}, ${p.count} times`);
    if (p) {
      const none = el('button', '', foot, 'pick nothing');
      none.type = 'button'; none.title = 'Or click the picture, or press Escape'; none.style.cssText = 'height:18px;margin-left:10px;padding:0 6px;font-size:inherit;vertical-align:middle';
      none.onpointerdown = event => { event.preventDefault(); event.stopPropagation(); change({pick: null}); };
      none.onclick = () => state.pick && change({pick: null});
    }
  };

  // ---- hands ----------------------------------------------------------------------------------
  const point = (event, target) => { const r = target.getBoundingClientRect(), s = target.offsetWidth ? r.width / target.offsetWidth : 1; return [(event.clientX - r.left) / s, (event.clientY - r.top) / s, s]; };
  const pixel = event => { const [x, y] = point(event, canvas); return [clamp(view.column + Math.floor(x / view.zoom), 0, picture.columns - 1), clamp(view.row + Math.floor(clamp(y, 0, H - 1) / view.zoom), 0, picture.rows - 1)]; };
  const drag = (target, start, move, end) => target.addEventListener('pointerdown', event => {
    if (event.button !== 0 || !picture) return;
    event.preventDefault(); event.stopPropagation(); main.focus({preventScroll: true});
    try { target.setPointerCapture(event.pointerId); } catch (_) { /* a scripted pointer may not be a live one */ }
    const from = start(event); if (from === null) return;
    held = true;
    const moving = e => { e.stopPropagation(); move(e, from); };
    const done = e => { e.stopPropagation(); target.removeEventListener('pointermove', moving); target.removeEventListener('pointerup', done); target.removeEventListener('pointercancel', done); held = false; end?.(from, e); draw(); };
    target.addEventListener('pointermove', moving); target.addEventListener('pointerup', done); target.addEventListener('pointercancel', done);
  });
  for (const type of ['mousedown', 'click', 'dblclick', 'touchstart', 'keydown', 'keyup', 'pointerdown']) root.addEventListener(type, event => event.stopPropagation());

  drag(edge, event => ({x: event.clientX, width: state.width}), (event, held) => {
    // One pixel of the picture for one on the screen; with Shift held, an eighth of that.
    const s = point(event, canvas)[2], by = (event.clientX - held.x) / s / view.zoom * (event.shiftKey ? .125 : 1);
    change({width: Math.max(1, held.width + Math.round(by) * (event.shiftKey ? 1 : picture.cell))});
  });
  const chooseWidth = event => {
    if (!widths || widths.likeness.length < 3) return;
    const [x] = point(event, curve), W = curve.clientWidth, most = widths.likeness.length - 1;
    let w = clamp(Math.round(Math.exp((x - 4) / (W - 8) * Math.log(most))), 1, most), near = 5;
    for (const g of widths.guesses) { const d = Math.abs(curveX(g.width, W) - x); if (d < near) { near = d; w = g.width; } }
    if (w !== state.width) change({width: w}, {refit: true});
  };
  drag(curve, event => { chooseWidth(event); return {}; }, chooseWidth);
  drag(canvas, event => {
    const at = pixel(event), s = picture.span(...at); if (!s) return null;
    const was = state.pick, from = {at, first: s, column: column || event.altKey, last: event};
    // With Shift, stretch what is picked already.
    if (event.shiftKey && was && was.count === 1) { from.first = [was.start, was.start + was.length]; from.at = picture.pixelOf(was.start) || at; }
    // With something picked, a press is a new pick only once it moves to another byte: a plain click lets go of the old one.
    else if (was && !from.column) from.still = true;
    if (!from.still) pickTo(from, at);
    requestAnimationFrame(() => follow(from)); return from;
  }, (event, from) => {
    from.last = event; hover = pixel(event);
    if (from.still && hover[0] === from.at[0] && hover[1] === from.at[1]) return;
    from.still = false; pickTo(from, hover);
  }, (from, event) => { if (from.still && event.type === 'pointerup') change({pick: null}); });
  // Held above or below the picture, a drag scrolls it: faster the further away.
  const follow = from => {
    if (!held || !root.isConnected) return;
    const y = point(from.last, canvas)[1], past = y < 0 ? y : y > H ? y - H : 0;
    if (past) {
      const row = view.row; view.row += Math.sign(past) * Math.ceil(Math.pow(Math.abs(past) / 4, 1.6) / Math.min(1, view.zoom)); settle();
      if (view.row !== row) { hover = pixel(from.last); pickTo(from, hover); }
    }
    requestAnimationFrame(() => follow(from));
  };
  const pickTo = (from, at) => {
    const s = picture.span(...at) || [picture.bytes.length - 1, picture.bytes.length], n = picture.bytes.length;
    let pick;
    if (from.column) {
      const left = Math.min(from.at[0], at[0]), right = Math.max(from.at[0], at[0]), top = Math.min(from.at[1], at[1]), bottom = Math.max(from.at[1], at[1]);
      const start = state.offset + top * state.width + left * picture.cell, length = Math.min((right + 1) * picture.cell, state.width) - left * picture.cell;
      let count = bottom - top + 1; while (count > 1 && start + (count - 1) * state.width + length > n) count--;
      pick = {start, length: Math.min(length, n - start), stride: count === 1 ? length : state.width, count};
      if (count === 1) pick.stride = pick.length;
    } else {
      const start = Math.min(from.first[0], s[0]), end = Math.max(from.first[1], s[1]);
      pick = {start, length: end - start, stride: end - start, count: 1};
    }
    change({pick});
  };
  const goTo = event => { const y = point(event, map)[1], at = clamp(y / H, 0, 1) * picture.bytes.length; view.row = Math.round((at - state.offset) / state.width - rowsShown() / 2); settle(); draw(); report(false); };
  drag(map, event => { goTo(event); return {}; }, goTo);
  canvas.addEventListener('pointermove', event => { if (picture) { hover = pixel(event); draw(); } });
  canvas.addEventListener('pointerleave', () => { hover = null; draw(); });
  const SIZES = [1 / 32, 1 / 24, 1 / 16, 1 / 12, 1 / 8, 1 / 6, 1 / 4, 1 / 3, 1 / 2, 1, 2, 3, 4, 5, 6, 8, 10, 12, 16, 20, 24, 32];
  const zoomTo = (up, x = viewWidth() / 2, y = H / 2) => {
    const z = view.zoom, next = up ? SIZES.find(s => s > z * 1.001) ?? 32 : [...SIZES].reverse().find(s => s < z * .999) ?? 1 / 32;
    view.column = Math.round(view.column + x / z - x / next); view.row = Math.round(view.row + y / z - y / next); view.zoom = next; fitted = false;
    settle(); draw(); report(false);
  };
  let left = 0;
  main.addEventListener('wheel', event => {
    if (!picture) return;
    event.preventDefault(); event.stopPropagation();
    if (event.ctrlKey || event.metaKey) { left += event.deltaY; if (Math.abs(left) > 20) { const [x, y] = point(event, canvas); zoomTo(left < 0, x, y); left = 0; } return; }
    const dx = event.shiftKey ? event.deltaY : event.deltaX, dy = event.shiftKey ? 0 : event.deltaY;
    view.row += Math.trunc(dy / Math.max(1, view.zoom)) || Math.sign(dy); view.column += Math.trunc(dx / Math.max(1, view.zoom));
    if (view.zoom < 1) view.row += Math.round(dy * (step() - 1));
    settle(); draw(); report(false);
  }, {passive: false});
  main.addEventListener('keydown', event => {
    if (!picture) return;
    const by = {ArrowLeft: -1, ArrowRight: 1}[event.key], rows = {ArrowUp: -1, ArrowDown: 1, PageUp: -rowsShown(), PageDown: rowsShown(), Home: -1e9, End: 1e9}[event.key];
    if (by) change({width: Math.max(1, state.width + by * (event.shiftKey ? 16 : 1))});
    else if (rows) { view.row += rows; settle(); draw(); report(false); }
    else if (event.key === 'Escape' && state.pick) change({pick: null});
    else if (event.key === 'a' && (event.metaKey || event.ctrlKey)) { const length = picture.bytes.length - state.offset; change({pick: {start: state.offset, length, stride: length, count: 1}}); }
    else return;
    event.preventDefault();
  });
  const number = (f, name) => {
    f.less.onclick = () => change({[name]: state[name] - 1}); f.more.onclick = () => change({[name]: state[name] + 1});
    f.box.onchange = () => { change({[name]: Number(f.box.value)}, {refit: name === 'width'}); f.box.blur(); };
  };
  number(widthField, 'width'); number(offsetField, 'offset');
  lookSelect.onchange = () => change({look: lookSelect.value}, {refit: true}); orderButton.onclick = () => change({little: !state.little});
  columnButton.onclick = () => { column = !column; dirty = true; draw(); };
  zoomIn.onclick = () => zoomTo(true); zoomOut.onclick = () => zoomTo(false); fitButton.onclick = () => { fit(); settle(); draw(); report(false); };

  // ---- the bytes --------------------------------------------------------------------------------
  const get = async part => { const r = await fetch(`/byte-viewer/${config.id}/${part}?v=${state.version}`); if (!r.ok) throw new Error(await r.text()); return r; };
  let comparing = config.compare, told = false;
  const load = async () => {
    if (loading) return;
    loading = true;
    try {
      while (loaded !== state.version) {
        const version = state.version, bytes = new Uint8Array(await (await get('bytes')).arrayBuffer());
        const original = comparing ? new Uint8Array(await (await get('original')).arrayBuffer()) : null;
        picture = new Picture(bytes); picture.original = original; mapDirty = true; loaded = version;
        const first = !view.zoom;
        change({}, {tell: false});
        if (first) reveal();
        measure(first);
      }
    } catch (error) { if (root.isConnected) { foot.textContent = String(error.message || error); root.setAttribute('aria-busy', 'false'); } }
    loading = false;
  };
  // Bytes that keep changing are measured again every second or two.
  let measuring = 0;
  const measure = now => {
    if (measuring) return;
    measuring = setTimeout(async () => {
      try { const found = await (await get('widths')).json(); widths = found; dirty = true; draw(); } catch (_) { /* the box has gone */ }
      measuring = 0;
    }, now ? 0 : 1500);
  };
  const heard = event => {
    if (!root.isConnected) { window.removeEventListener('field-byte-view', heard); return; }
    if (event.detail.id !== config.id) return;
    told = true;
    const next = event.detail.state, fresh = next.version !== state.version;
    if (next.compare !== undefined) comparing = next.compare;
    const refit = next.width !== state.width && Math.max(next.width, state.width) > 2 * Math.min(next.width, state.width);
    const picked = JSON.stringify(next.pick) !== JSON.stringify(state.pick);
    change(next, {tell: false, refit}); if (picked && picture) reveal(); if (fresh) load();
  };
  window.addEventListener('field-byte-view', heard);
  new ResizeObserver(() => { if (picture && stage.clientWidth) { if (fitted) { fit(); settle(); } dirty = true; draw(); } }).observe(stage);
  // A page that is loaded again gets this panel as it was first shown, so ask how it stands now.
  (async () => {
    try {
      const now = await (await get('state')).json();
      if (!told) { state = now.state; comparing = state.compare; }
      if (now.page.zoom !== undefined) { view = {row: now.page.row || 0, column: now.page.column || 0, zoom: now.page.zoom || 0}; fitted = !now.page.zoom; }
    } catch (_) { /* load says what is wrong */ }
    load();
  })();
})();
