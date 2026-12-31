// ------------------------------------------------------------------ plot layers (map, xy)
// Bottom to top: Field's dot-grid background (a fragment shader), a back 2D canvas (grid lines,
// bands, boxes, walls), the sprite layer (WebGL2 instanced quads: points, and thumbnails sampled
// from atlas pages), and a front 2D canvas (contours over thumbnails, marks, lasso, labels) that
// also takes the mouse. Projection, tweening and hit-testing stay in JS; only drawing moves here.

const BG_VS = `#version 300 es
in vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }`;
// after Field's main-viewport grid (Main.kt installWebGLBackground)
const BG_FS = `#version 300 es
precision highp float;
uniform vec2 uRes; uniform vec2 uT; uniform float uZoom, uDpr, uSmall, uLarge;
out vec4 o;
float hash(vec2 p) { p = fract(p * vec2(0.1031, 0.11369)); p += dot(p, p.yx + 19.19); return fract((p.x + p.y) * p.x); }
float dots(vec2 w, float sp, float r0, float r1) {
  vec2 q = mod(w - vec2(0.5 * uDpr / uZoom), sp); q = min(q, sp - q);
  return 1.0 - smoothstep(r0, r1, length(q) * uZoom);
}
void main() {
  vec2 f = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
  vec2 e = 1.0 - clamp(min(f, uRes - f) / (450.0 * uDpr), 0.0, 1.0);
  vec3 c = mix(vec3(24.0 / 255.0), vec3(2.0 / 255.0), min(length(e), 1.0) * 0.28);
  c += vec3((hash(f) - 0.5) * (2.4 / 255.0));
  vec2 w = (f - uT) / uZoom;
  float a = dots(w, 25.0 * uDpr, 0.75 * uDpr, 1.25 * uDpr) * smoothstep(0.35, 0.7, uZoom) * uSmall
          + dots(w, 100.0 * uDpr, 1.25 * uDpr, 2.05 * uDpr) * smoothstep(0.1, 0.2, uZoom) * uLarge;
  o = vec4(mix(c, vec3(1.0), clamp(a, 0.0, 0.32)), 1.0);
}`;

const SP_VS = `#version 300 es
precision highp float; precision highp int;
in vec2 corner;                 // unit quad, -1..1 (y down)
in vec4 aPos;                   // x, y (css px), depth (-1 near .. 1 far), scale
in vec4 aColor;
in vec4 aInfo;                  // slot (= table row), aspect w/h, kind (1 point, 2 thumb, 3 dim point)
in vec2 aLayer;                 // resident layer of its page in the far / near tier, -1 = not loaded
uniform vec2 uRes; uniform float uThumb, uPt, uPtDim, uBar, uNear;
uniform int uPer32, uCols32, uPer128, uCols128;
out vec4 vColor; out vec3 vCell; out vec2 vFit, vQ; out float vKind, vTex, vBarH;
void main() {
  float kind = aInfo.z, asp = max(aInfo.y, 0.01);
  vec2 h; vec2 c = aPos.xy;
  vKind = kind; vColor = aColor; vTex = -1.0; vBarH = 0.0; vCell = vec3(0.0); vFit = vec2(0.0);
  if (abs(kind - 2.0) < 0.5) {
    float s = uThumb * aPos.w * 0.5;
    h = asp >= 1.0 ? vec2(s, s / asp) : vec2(s * asp, s);
    int slot = int(aInfo.x + 0.5);
    bool near = uNear > 0.5 && aLayer.y >= 0.0;
    int per = near ? uPer128 : uPer32, cols = near ? uCols128 : uCols32;
    float layer = near ? aLayer.y : aLayer.x;
    if (layer >= 0.0) {
      int k = slot % per;
      vCell = vec3(vec2(float(k % cols), float(k / cols)) / float(cols), layer);
      vFit = (asp >= 1.0 ? vec2(1.0, 1.0 / asp) : vec2(asp, 1.0)) / float(cols);
      vTex = near ? 1.0 : 0.0;
    }
    if (uBar > 0.5) { vBarH = 4.0 / (2.0 * h.y + 4.0); h.y += 2.0; c.y += 2.0; }  // a colour bar under it
  } else {
    h = vec2((kind > 2.5 ? uPtDim : uPt) * aPos.w);
  }
  vec2 xy = c + corner * h;
  vQ = (corner + 1.0) * 0.5;
  gl_Position = vec4(xy.x / uRes.x * 2.0 - 1.0, 1.0 - xy.y / uRes.y * 2.0, clamp(aPos.z, -1.0, 1.0) * 0.999, 1.0);
}`;

const SP_FS = `#version 300 es
precision highp float; precision highp sampler2DArray;
in vec4 vColor; in vec3 vCell; in vec2 vFit, vQ; in float vKind, vTex, vBarH;
uniform sampler2DArray uT32, uT128;
out vec4 o;
void main() {
  float imgH = 1.0 - vBarH;
  vec3 uv = vec3(vCell.xy + vec2(vQ.x, min(vQ.y / imgH, 1.0)) * vFit, vCell.z);
  vec4 a = texture(uT32, uv), b = texture(uT128, uv);   // outside any branch: mip selection needs it
  if (abs(vKind - 2.0) < 0.5) {
    if (vQ.y > imgH) {                                  // the colour bar strip, with a hairline gap
      if (vQ.y < imgH + vBarH * 0.25) discard;
      o = vec4(vColor.rgb, 1.0); return;
    }
    o = vTex < 0.0 ? vec4(vec3(0.07), 1.0) : vec4((vTex > 0.5 ? b : a).rgb, 1.0);
  } else {
    o = vec4(vColor.rgb * vColor.a, vColor.a);
  }
}`;

function glProgram(gl, vs, fs) {
  const mk = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error(gl.getShaderInfoLog(s)); return s; };
  const p = gl.createProgram(); gl.attachShader(p, mk(gl.VERTEX_SHADER, vs)); gl.attachShader(p, mk(gl.FRAGMENT_SHADER, fs)); gl.linkProgram(p);
  if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error(gl.getProgramInfoLog(p));
  return p;
}

// ---- atlas pages: a fixed pool of texture-array layers per tier, filled on demand (LRU)
class AtlasTier {
  constructor(gl, tile, layers, onLoad) {
    this.gl = gl; this.tile = tile; this.cap = layers; this.onLoad = onLoad;
    this.idx = null; this.loading = new Set(); this.version = 0;
    this.allocate();
  }
  allocate(gl = this.gl) {  // an empty texture: at the start, and again after a lost context. A page still loading lands in it
    const { tile, cap: layers } = this; this.gl = gl;
    this.page2layer = new Map(); this.lru = []; this.version++;
    this.tex = gl.createTexture();
    gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.tex);
    const levels = Math.max(1, Math.log2(tile) - 1);  // stop before mips bleed across tiles
    gl.texStorage3D(gl.TEXTURE_2D_ARRAY, levels, gl.RGBA8, 2048, 2048, layers);
    gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
    gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MAX_LEVEL, levels - 1);
    gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  }
  async load(n) {  // the index for a corpus of n rows
    if (this.idx && this.idx.n === n) return;
    const r = await fetch(`/api/atlas?tile=${this.tile}`); this.idx = await r.json();
    // pages whose url changed are no longer valid in their layer
    const keep = new Map();
    for (const [url, layer] of this.page2layer) if (this.idx.pages.includes(url)) keep.set(url, layer);
    this.page2layer = keep; this.lru = this.lru.filter(u => keep.has(u)); this.version++;
  }
  pageOf(slot) { return this.idx ? Math.floor(slot / this.idx.per_page) : -1; }
  layerOf(slot) { const u = this.idx?.pages[this.pageOf(slot)]; return u && this.page2layer.has(u) ? this.page2layer.get(u) : -1; }
  touch(url) { const k = this.lru.indexOf(url); if (k >= 0) this.lru.splice(k, 1); this.lru.push(url); }
  // ask for the pages these slots need, most-needed first; keep at most cap resident
  want(counts) {
    if (!this.idx) return;
    const pages = [...counts.entries()].sort((a, b) => b[1] - a[1]).slice(0, this.cap).map(([p]) => this.idx.pages[p]);
    for (const url of pages) {
      if (this.page2layer.has(url)) { this.touch(url); continue; }
      if (this.loading.has(url) || this.loading.size >= 3) continue;
      this.fetch(url, new Set(pages));
    }
  }
  async fetch(url, protect) {
    this.loading.add(url);
    try {
      const bmp = await createImageBitmap(await (await fetch(url)).blob());
      let layer;
      if (this.page2layer.size < this.cap) { const used = new Set(this.page2layer.values()); layer = 0; while (used.has(layer)) layer++; }
      else {  // evict the least recently used page that isn't wanted right now
        const victim = this.lru.find(u => !protect.has(u)) ?? this.lru[0];
        layer = this.page2layer.get(victim); this.page2layer.delete(victim); this.lru = this.lru.filter(u => u !== victim);
      }
      const gl = this.gl;
      gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.tex);
      gl.texSubImage3D(gl.TEXTURE_2D_ARRAY, 0, 0, 0, layer, 2048, 2048, 1, gl.RGBA, gl.UNSIGNED_BYTE, bmp);
      gl.generateMipmap(gl.TEXTURE_2D_ARRAY);
      bmp.close?.();
      this.page2layer.set(url, layer); this.touch(url); this.version++;
      this.onLoad();
    } catch (e) { console.warn('atlas page', url, e); }
    finally { this.loading.delete(url); }
  }
}

// the two WebGL layers: the fields holding canvas and context, what sets them up, and the context's options
const GL_LAYERS = [
  ['bgCv', 'bgl', 'initBg', { antialias: false, alpha: false, preserveDrawingBuffer: true }],
  ['glCv', 'gl', 'initSprites', { antialias: true, premultipliedAlpha: true, alpha: true, preserveDrawingBuffer: true }]];

class Plot {
  constructor(front, schedule) {
    this.front = front; this.schedule = schedule;
    const host = front.parentElement;
    const mk = cls => { const c = document.createElement('canvas'); c.className = cls; host.insertBefore(c, front); return c; };
    this.bgCv = mk('bg'); this.backCv = mk('back'); this.glCv = mk('sprites');
    this.active = 0;  // dots brighten while the view moves, then settle
    this.lostAt = {};
    this.failed = !GL_LAYERS.every(l => this.open(l, this[l[0]]));
  }
  // The browser drops contexts when the GPU resets or too many are open, and everything made with one goes with it.
  // It gives one back when it can: at once after a reset, but only when others close if there were too many.
  open([cvKey, glKey, init, options], cv) {
    const gl = cv.getContext('webgl2', options); if (!gl) return false;
    this[cvKey] = cv; this[glKey] = gl; this.lostAt[cvKey] = 0; this[init]();
    cv.addEventListener('webglcontextlost', e => { e.preventDefault(); if (this[cvKey] === cv) this.lostAt[cvKey] = performance.now(); });  // not prevented, it never comes back
    cv.addEventListener('webglcontextrestored', () => { if (this[cvKey] !== cv) return; this.lostAt[cvKey] = 0; this[init](); this.schedule(); });
    return true;
  }
  // A view in use doesn't wait for other pages to close: drawn again a second after a loss, it opens a new context.
  // Only drawing does this, so two pages short of contexts can't keep taking them from each other.
  reopen() {
    for (const l of GL_LAYERS) {
      const old = this[l[0]], t = this.lostAt[l[0]]; if (!t || performance.now() - t < 1000) continue;
      const cv = document.createElement('canvas'); cv.className = old.className;
      if (this.open(l, cv)) old.replaceWith(cv); else this.lostAt[l[0]] = performance.now();
    }
  }
  initBg() {
    const gl = this.bgl; this.bgP = glProgram(gl, BG_VS, BG_FS);
    const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
    this.bgVao = gl.createVertexArray(); gl.bindVertexArray(this.bgVao);
    const loc = gl.getAttribLocation(this.bgP, 'p'); gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);
    this.bgU = Object.fromEntries(['uRes', 'uT', 'uZoom', 'uDpr', 'uSmall', 'uLarge'].map(k => [k, gl.getUniformLocation(this.bgP, k)]));
  }
  initSprites() {
    const gl = this.gl; this.spP = glProgram(gl, SP_VS, SP_FS);
    this.vao = gl.createVertexArray(); gl.bindVertexArray(this.vao);
    const quad = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, quad); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
    const attr = (name, buf, size, type = gl.FLOAT, norm = false, div = 1) => {
      const loc = gl.getAttribLocation(this.spP, name); if (loc < 0) return;
      gl.bindBuffer(gl.ARRAY_BUFFER, buf); gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, size, type, norm, 0, 0); gl.vertexAttribDivisor(loc, div);
    };
    attr('corner', quad, 2, gl.FLOAT, false, 0);
    this.bPos = gl.createBuffer(); attr('aPos', this.bPos, 4);
    this.bColor = gl.createBuffer(); attr('aColor', this.bColor, 4, gl.UNSIGNED_BYTE, true);
    this.bInfo = gl.createBuffer(); attr('aInfo', this.bInfo, 4);
    this.bLayer = gl.createBuffer(); attr('aLayer', this.bLayer, 2);
    this.spU = Object.fromEntries(['uRes', 'uThumb', 'uPt', 'uPtDim', 'uBar', 'uNear', 'uPer32', 'uCols32', 'uPer128', 'uCols128', 'uT32', 'uT128'].map(k => [k, gl.getUniformLocation(this.spP, k)]));
    if (this.t32) { this.t32.allocate(gl); this.t128.allocate(gl); }
    else { const redraw = () => this.schedule(); this.t32 = new AtlasTier(gl, 32, 6, redraw); this.t128 = new AtlasTier(gl, 128, 10, redraw); }
    this.cap = 0; this.n = 0; this.staticKey = null; this.layerKey = null;
  }
  // size every layer to the front canvas; returns the css size and clears the 2D layers
  begin() {
    this.reopen();
    const dpr = devicePixelRatio || 1, W = this.front.clientWidth, H = this.front.clientHeight;
    for (const c of [this.front, this.bgCv, this.backCv, this.glCv]) if (c.width !== Math.round(W * dpr) || c.height !== Math.round(H * dpr)) { c.width = Math.round(W * dpr); c.height = Math.round(H * dpr); }
    const back = this.backCv.getContext('2d'), front = this.front.getContext('2d');
    for (const g of [back, front]) { g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, g.canvas.width, g.canvas.height); g.setTransform(dpr, 0, 0, dpr, 0, 0); }
    this.W = W; this.H = H; this.dpr = dpr;
    return { W, H, dpr, back, front };
  }
  bump() { this.active = performance.now(); }
  background(tx, ty, zoom, dots = true) {
    if (this.failed || this.bgl.isContextLost()) return;
    const gl = this.bgl, dpr = this.dpr, t = (performance.now() - this.active) / 700;
    const f = t < 1 ? 1 - t * t : 0;  // settle after movement stops
    gl.viewport(0, 0, this.bgCv.width, this.bgCv.height); gl.useProgram(this.bgP); gl.bindVertexArray(this.bgVao);
    gl.uniform2f(this.bgU.uRes, this.bgCv.width, this.bgCv.height); gl.uniform2f(this.bgU.uT, tx * dpr, ty * dpr);
    gl.uniform1f(this.bgU.uZoom, zoom); gl.uniform1f(this.bgU.uDpr, dpr);
    const d = dots ? 1 : 0;  // the vignette alone when there is no plane to anchor dots to (3D)
    gl.uniform1f(this.bgU.uSmall, d * (0.02 + (0.16 - 0.02) * f)); gl.uniform1f(this.bgU.uLarge, d * (0.04 + (0.24 - 0.04) * f));
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    if (f > 0 && dots) this.schedule();
  }
  async atlas(n) { if (this.failed) return; await Promise.all([this.t32.load(n), this.t128.load(n)]); }
  // order: rows in draw order. kinds/colors/aspect built by the caller when its key changes.
  sprites(o) {
    if (this.failed || this.gl.isContextLost()) return;
    const gl = this.gl, { order, kind, rgba, aspect } = o, n = order.length;
    if (n > this.cap) {  // grow the instance buffers
      this.cap = Math.max(n, this.cap * 2, 1024);
      this.pos = new Float32Array(this.cap * 4); this.layer = new Float32Array(this.cap * 2);
      for (const [b, bytes] of [[this.bPos, 16], [this.bColor, 4], [this.bInfo, 16], [this.bLayer, 8]]) { gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, this.cap * bytes, gl.DYNAMIC_DRAW); }
      this.staticKey = null;
    }
    if (this.staticKey !== o.key || this.aspect !== aspect) {  // the aspects arrive with the atlas index, after the first draw
      const info = new Float32Array(n * 4), col = new Uint8Array(n * 4);
      for (let k = 0; k < n; k++) {
        const i = order[k]; info[k * 4] = i; info[k * 4 + 1] = aspect ? aspect[i] : 1; info[k * 4 + 2] = kind[i];
        col[k * 4] = rgba[i * 4]; col[k * 4 + 1] = rgba[i * 4 + 1]; col[k * 4 + 2] = rgba[i * 4 + 2]; col[k * 4 + 3] = rgba[i * 4 + 3];
      }
      gl.bindBuffer(gl.ARRAY_BUFFER, this.bInfo); gl.bufferSubData(gl.ARRAY_BUFFER, 0, info);
      gl.bindBuffer(gl.ARRAY_BUFFER, this.bColor); gl.bufferSubData(gl.ARRAY_BUFFER, 0, col);
      this.staticKey = o.key; this.aspect = aspect; this.layerKey = null;
    }
    // positions: every frame
    const P = this.pos, { px, py, pz, ps } = o;
    for (let k = 0; k < n; k++) { const i = order[k]; P[k * 4] = px[i]; P[k * 4 + 1] = py[i]; P[k * 4 + 2] = pz ? pz[i] : 0; P[k * 4 + 3] = ps ? ps[i] : 1; }
    gl.bindBuffer(gl.ARRAY_BUFFER, this.bPos); gl.bufferSubData(gl.ARRAY_BUFFER, 0, P, 0, n * 4);
    // atlas: which pages the on-screen thumbnails need, and where they are resident
    const thumbs = o.thumb > 0;
    let near = false;
    if (thumbs && this.t32.idx) {
      const c32 = new Map(), c128 = new Map(), W = this.W, H = this.H, m = o.thumb;
      let onScreen = 0;
      for (let k = 0; k < n; k++) {
        const i = order[k]; if (kind[i] !== 2) continue;
        const x = px[i], y = py[i]; if (!(x > -m && y > -m && x < W + m && y < H + m)) continue;
        onScreen++; const p = this.t32.pageOf(i); c32.set(p, (c32.get(p) || 0) + 1);
        const q = this.t128.pageOf(i); c128.set(q, (c128.get(q) || 0) + 1);
      }
      near = o.thumb * this.dpr > 44 && onScreen <= this.t128.cap * this.t128.idx?.per_page;
      this.t32.want(c32); if (near) this.t128.want(c128);
    }
    const lk = `${o.key}|${this.t32.version}|${this.t128.version}`;
    if (this.layerKey !== lk) {
      const L = this.layer;
      for (let k = 0; k < n; k++) { const i = order[k]; L[k * 2] = this.t32.layerOf(i); L[k * 2 + 1] = this.t128.layerOf(i); }
      gl.bindBuffer(gl.ARRAY_BUFFER, this.bLayer); gl.bufferSubData(gl.ARRAY_BUFFER, 0, L, 0, n * 2);
      this.layerKey = lk;
    }
    gl.viewport(0, 0, this.glCv.width, this.glCv.height);
    gl.clearColor(0, 0, 0, 0); gl.clearDepth(1); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    if (o.clip) { const d = this.dpr, [x, y, w, h] = o.clip; gl.enable(gl.SCISSOR_TEST); gl.scissor(Math.round(x * d), Math.round(this.glCv.height - (y + h) * d), Math.round(w * d), Math.round(h * d)); }
    else gl.disable(gl.SCISSOR_TEST);
    if (o.depth) { gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LEQUAL); } else gl.disable(gl.DEPTH_TEST);
    gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    gl.useProgram(this.spP); gl.bindVertexArray(this.vao);
    const U = this.spU;
    gl.uniform2f(U.uRes, this.W, this.H); gl.uniform1f(U.uThumb, o.thumb || 0); gl.uniform1f(U.uPt, o.pt || 2.6); gl.uniform1f(U.uPtDim, o.ptDim || 1.6);
    gl.uniform1f(U.uBar, o.bar ? 1 : 0); gl.uniform1f(U.uNear, near ? 1 : 0);
    const i32 = this.t32.idx, i128 = this.t128.idx;
    gl.uniform1i(U.uPer32, i32 ? i32.per_page : 1); gl.uniform1i(U.uCols32, i32 ? i32.cols : 1);
    gl.uniform1i(U.uPer128, i128 ? i128.per_page : 1); gl.uniform1i(U.uCols128, i128 ? i128.cols : 1);
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.t32.tex); gl.uniform1i(U.uT32, 0);
    gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.t128.tex); gl.uniform1i(U.uT128, 1);
    gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, n);
    gl.disable(gl.SCISSOR_TEST);
  }
  clearSprites() { if (this.failed) return; const gl = this.gl; gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT); }
}

// rgb triples for the colour ramp, as bytes
function rampBytes(t, out, o) {
  t = Math.max(0, Math.min(1, t));
  const stops = [[104, 62, 114], [138, 69, 147], [173, 79, 169], [209, 115, 194], [241, 182, 221]];
  const x = t * (stops.length - 1), i = Math.min(stops.length - 2, Math.floor(x)), f = x - i, a = stops[i], b = stops[i + 1];
  out[o] = a[0] + (b[0] - a[0]) * f; out[o + 1] = a[1] + (b[1] - a[1]) * f; out[o + 2] = a[2] + (b[2] - a[2]) * f;
}
