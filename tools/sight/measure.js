// Finds the strokes of a reticle on a screenshot, so that nobody has to read coordinates off a picture.
'use strict';
const Measure = (() => {
  /**
   * img: {data: RGBA, width, height}, scaled so that the picture is 1080 px high. centre: [x, y] in it.
   * inks: [[r, g, b], ...] of the reticle, found when empty. Coordinates given are from the centre, y down.
   */
  function measure(img, centre, inks, ignore = [], loose = false) {
    if (ignore.length) img = blank(img, ignore);
    const { width: W, height: H, data: D } = img, cx = centre ? centre[0] : W / 2, cy = centre ? centre[1] : H / 2;
    const found = inks && inks.length ? inks : findInks(img);
    let shapes = [];
    for (const ink of [...found].sort((a, b) => Math.max(...b) - Math.min(...b) - Math.max(...a) + Math.min(...a))) shapes.push(...inkShapes(D, W, H, ink, loose));
    shapes = unique([...shapes, ...plates(D, W, H, found).filter(s => !ignore.length || s.color !== '#808080')]);
    // a coloured text throws a dark shadow
    const plain = c => { const v = [1, 3, 5].map(i => parseInt(c.slice(i, i + 2), 16)); return Math.max(...v) - Math.min(...v) < 100; };
    const vivid = shapes.filter(s => s.kind === 'mark' && !plain(s.color));
    const edge = (v, a, b) => v >= a - 8 && v <= b + 8; // the rim of a blanked region is no stroke
    shapes = shapes.filter(s => { const [x, y] = middle(s); return !ignore.some(([a, b, c, d]) => edge(x, a, c) && edge(y, b, d)); });
    shapes = shapes.filter(s => !plain(s.color) || !vivid.some(t => within(s, t, 6)));
    for (const s of shapes) for (const k of ['x', 'x0', 'x1']) if (k in s) s[k] = round(s[k] - cx);
    for (const s of shapes) for (const k of ['y', 'y0', 'y1']) if (k in s) s[k] = round(s[k] - cy);
    for (const s of shapes) if (s.points) s.points = s.points.map(q => [round(q[0] - cx), round(q[1] - cy)]);
    for (const s of shapes) if (s.rects) s.rects = s.rects.map(q => [round(q[0] - cx), round(q[1] - cy), round(q[2] - cx), round(q[3] - cy)]);
    shapes.sort((a, b) => order(a) - order(b) || top(a) - top(b) || left(a) - left(b));
    const n = {};
    for (const s of shapes) { const c = { line: 'L', box: 'B', circle: 'C', angle: 'A', curve: 'W', mark: 'T' }[s.kind]; n[c] = (n[c] || 0) + 1; s.id = c + n[c]; }
    const list = rows(shapes);
    for (const row of list) for (const s of row.row) s.row = row.id;
    for (const s of shapes) if (!s.row && (s.kind === 'mark' && !(s.n > 1) && s.y1 - s.y0 < 14 || s.kind === 'line' && Math.hypot(s.x1 - s.x0, s.y1 - s.y0) < 14)) s.small = true;
    return { shapes, inks: found, rows: list, look: (s, g) => look(img, cx, cy, s, g), lit: (x, y, c) => lit(img, x + cx, y + cy, c) };
  }
  /** Interfaces of games drawn over the sight, {x0, y0, x1, y1} of a 1920x1080 screen. */
  const INTERFACES = { mtc: [[0, 0, 640, 66], [640, 0, 1290, 53], [1290, 0, 1920, 66], [350, 205, 416, 229], [1645, 68, 1920, 332], [0, 690, 105, 1080], [90, 826, 512, 1080], [1200, 950, 1270, 1080], [1275, 885, 1920, 1080], [1424, 690, 1764, 896], [848, 735, 1074, 758]] };
  /** Paints regions over with the colour beside them, so that nothing in them counts. */
  function blank(img, boxes) {
    const { width: W, height: H } = img, D = new Uint8ClampedArray(img.data);
    for (const [a, b, c, d] of boxes) for (let y = Math.max(0, b); y < Math.min(H, d); y++) for (let x = Math.max(0, a); x < Math.min(W, c); x++) { const i = (y * W + x) * 4; D[i] = D[i + 1] = D[i + 2] = 128; }
    return { data: D, width: W, height: H };
  }
  const round = v => Math.round(v * 10) / 10;
  const order = s => ['line', 'box', 'circle', 'angle', 'curve', 'mark'].indexOf(s.kind);
  const top = s => s.y0 !== undefined ? Math.min(s.y0, s.y1) : s.y, left = s => s.x0 !== undefined ? Math.min(s.x0, s.x1) : s.x;
  const within = (s, t, d) => left(s) > t.x0 - d && right(s) < t.x1 + d && top(s) > t.y0 - d && low(s) < t.y1 + d;
  const right = s => s.x0 !== undefined ? Math.max(s.x0, s.x1) : s.x + (s.half || s.r || 0), low = s => s.y0 !== undefined ? Math.max(s.y0, s.y1) : s.y + (s.r || s.h || 0);
  const hex = c => '#' + c.map(v => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0')).join('').toUpperCase();

  /** Colours of thin strokes that repeat exactly: a drawn reticle is flat, the scene behind it is not. */
  function findInks({ data: D, width: W, height: H }) {
    const votes = new Map(), at = (x, y, c) => D[(y * W + x) * 4 + c];
    const same = (x, y, u, v) => Math.abs(at(x, y, 0) - at(u, v, 0)) + Math.abs(at(x, y, 1) - at(u, v, 1)) + Math.abs(at(x, y, 2) - at(u, v, 2)) < 24;
    const vote = (x, y, len) => { const k = [0, 1, 2].map(c => Math.min(7, Math.round(at(x, y, c) / 36))).join(); const v = votes.get(k) || { n: 0, exact: new Map() }; v.n += len; const e = [0, 1, 2].map(c => at(x, y, c)).join(); v.exact.set(e, (v.exact.get(e) || 0) + len); votes.set(k, v); };
    for (let dir = 0; dir < 2; dir++) {
      const [A, B] = dir ? [H, W] : [W, H], X = (a, b) => dir ? [b, a] : [a, b];
      for (let b = 8; b < B - 8; b++) for (let a = 8; a < A - 20;) {
        const [x, y] = X(a, b); let n = 0;
        while (a + n < A - 8 && n < 400) {
          const [u, v] = X(a + n, b), [p, q] = X(a + n, b - 6), [r, s] = X(a + n, b + 6);
          if (!same(x, y, u, v) || far(D, W, u, v, p, q) < 60 || far(D, W, u, v, r, s) < 60) break;
          n++;
        }
        if (n >= 14) { vote(x, y, n); a += n; } else a += Math.max(1, n);
      }
    }
    // the exact colour that comes up most inside its group; a second one only when it is vivid: the rest is the scene
    const best = [...votes.values()].sort((a, b) => b.n - a.n).map(v => ({ n: v.n, c: [...v.exact].sort((a, b) => b[1] - a[1])[0][0].split(',').map(Number) }));
    const vivid = c => Math.max(...c) - Math.min(...c) > 140, out = [];
    for (const v of best) if (out.length < 4 && v.n > 60 && (v === best[0] || vivid(v.c)) && !out.some(o => o.reduce((a, x, i) => a + Math.abs(x - v.c[i]), 0) < 150)) out.push(v.c);
    return out;
  }
  function far(D, W, x, y, u, v) { const i = (y * W + x) * 4, j = (v * W + u) * 4; return Math.abs(D[i] - D[j]) + Math.abs(D[i + 1] - D[j + 1]) + Math.abs(D[i + 2] - D[j + 2]); }

  function inkShapes(D, W, H, ink, loose) {
    const N = W * H, near = new Uint8Array(N), pure = new Uint8Array(N);
    if (Math.max(...ink) - Math.min(...ink) > 140) { // a vivid ink is told by its hue: thin glowing strokes are dimmed by the picture's packing
      const m = (ink[0] + ink[1] + ink[2]) / 3, d = ink.map(v => v - m), full = d[0] ** 2 + d[1] ** 2 + d[2] ** 2;
      for (let i = 0; i < N; i++) { const a = D[i * 4], b = D[i * 4 + 1], c = D[i * 4 + 2], k = (a * d[0] + b * d[1] + c * d[2]) / full; near[i] = k > (loose ? 0.27 : 0.4) ? 1 : 0; pure[i] = k > 0.55 ? 1 : 0; }
    } else for (let i = 0; i < N; i++) { const d = Math.abs(D[i * 4] - ink[0]) + Math.abs(D[i * 4 + 1] - ink[1]) + Math.abs(D[i * 4 + 2] - ink[2]); near[i] = d < 105 ? 1 : 0; pure[i] = d < 36 ? 1 : 0; }
    // big areas of the same colour are the scene or the edge of the eyepiece
    const big = areas(near, W, H, 13), sure = near.slice();
    if (loose && ink[0] + ink[1] + ink[2] > 250) for (const c of components(near, W, H)) { // the head of an arrow is big, but the arrow is small
      let x0 = 1e9, y0 = 1e9, x1 = 0, y1 = 0; for (const [x, y] of c) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
      if (x1 - x0 < 64 && y1 - y0 < 64 && c.length < (x1 - x0 + 1) * (y1 - y0 + 1) * 0.8) for (const [x, y] of c) big[(y - 0.5) * W + x - 0.5] = 0;
    }
    if (loose && Math.max(...ink) - Math.min(...ink) < 60) faint(D, W, H, ink, near, pure, big);
    const mask = new Uint8Array(N);
    for (let i = 0; i < N; i++) mask[i] = near[i] && !big[i] ? 1 : 0;
    const color = hex(ink), out = [], used = new Uint8Array(N), rest = new Uint8Array(N), glyphs = [];
    for (const c of components(mask, W, H)) {
      // the flat colour of the reticle runs through its strokes; the scene only comes close to it here and there
      let clean = 0; for (const [x, y] of c) clean += pure[(y - 0.5) * W + x - 0.5];
      if (clean < c.length * (loose ? 0.04 : 0.3)) { for (const [x, y] of c) mask[(y - 0.5) * W + x - 0.5] = 0; continue; }
      let bx0 = 1e9, by0 = 1e9, bx1 = -1e9, by1 = -1e9; for (const [x, y] of c) { if (x < bx0) bx0 = x; if (x > bx1) bx1 = x; if (y < by0) by0 = y; if (y > by1) by1 = y; }
      if (loose && sign(c, bx0, by0, bx1, by1)) { glyphs.push({ kind: 'mark', whole: true, x0: bx0 - 0.5, y0: by0 - 0.5, x1: bx1 + 0.5, y1: by1 + 0.5 }); for (const [x, y] of c) mask[(y - 0.5) * W + x - 0.5] = 0; continue; }
      const bent = bx1 - bx0 > 25 && by1 - by0 > 25 ? trail(c) : null;
      if (bent && (bent.points.length > 7 || bent.points.length === 3) && bow(bent.points) > 4) { out.push(bent); for (const [x, y] of c) mask[(y - 0.5) * W + x - 0.5] = 0; continue; }
      const g = glyph(c);
      if (g) { glyphs.push(g); for (const [x, y] of c) mask[(y - 0.5) * W + x - 0.5] = 0; }
    }
    for (let dir = 0; dir < 2; dir++) out.push(...strokes(mask, used, W, H, dir));
    for (let i = 0; i < N; i++) rest[i] = mask[i] && !used[i] ? 1 : 0;
    for (const c of components(rest, W, H)) { const s = shapeOf(c); if (s && s.kind !== 'mark') out.push(s); else if (s) glyphs.push(s); }
    for (const t of words(glyphs)) {
      const h = t.y1 - t.y0;
      for (let i = out.length - 1; i >= 0; i--) if (out[i].kind === 'line' && within(out[i], t, 1.5) && Math.hypot(out[i].x1 - out[i].x0, out[i].y1 - out[i].y0) < h * 1.1) out.splice(i, 1);
      out.push({ ...t, rects: trace(near, W, t) });
    }
    for (const c of solids(sure, big, W, H)) out.push(c);
    for (const s of out) if (s.kind === 'line' && (s.x0 === s.x1 || s.y0 === s.y1)) { refine(D, W, H, s, ink); if (loose) stretch(D, W, H, s, ink); }
    return out.map(s => ({ ...s, color }));
  }
  /** Draws a long level or upright stroke out to where it fades. */
  function stretch(D, W, H, s, ink) {
    const up = s.x0 === s.x1, at = Math.floor(up ? s.x0 : s.y0), dark = ink[0] + ink[1] + ink[2] < 380, a = up ? 'y0' : 'x0', b = up ? 'y1' : 'x1', far = up ? H : W; if (Math.abs(s[b] - s[a]) < 60) return;
    const lum = (u, v) => { const i = (up ? u * W + v : v * W + u) * 4; return D[i] + D[i + 1] + D[i + 2]; };
    const seen = u => { const back = (lum(u, at - 4) + lum(u, at + 4)) / 2, own = Math[dark ? 'min' : 'max'](lum(u, at - 1), lum(u, at), lum(u, at + 1)); return dark ? back > 24 && own < back * 0.7 : own > back + (765 - back) * 0.3; };
    for (const [k, q] of s[a] < s[b] ? [[a, -1], [b, 1]] : [[b, -1], [a, 1]]) { let u = Math.floor(s[k]), miss = 0, last = null; while (miss < 5 && u > 5 && u < far - 6) { u += q; if (seen(u)) { last = u; miss = 0; } else miss++; } if (last !== null) s[k] = last + (q > 0 ? 1 : 0); }
  }
  /** A small figure that level and upright strokes do not make up: a letter, an arrow, a house. It is taken whole. */
  function sign(pts, x0, y0, x1, y1) {
    const w = x1 - x0 + 1, h = y1 - y0 + 1; if (w > 64 || h > 64 || w < 5 || h < 6 || pts.length < 12) return false;
    const s = shapeOf(pts); if (s && s.kind === 'line') { const l = Math.hypot(s.x1 - s.x0, s.y1 - s.y0) || 1; if (Math.max(...pts.map(p => Math.abs((s.x1 - s.x0) * (p[1] - s.y0) - (s.y1 - s.y0) * (p[0] - s.x0)) / l)) < s.w * 0.75 + 1.2) return false; } else if (s && s.kind === 'angle') { if (pts.every(([x, y]) => Math.abs(Math.abs(x - s.x) - Math.abs(y - s.y) / s.h * s.half) < 3)) return false; } else if (s && s.kind !== 'mark' && s.kind !== 'curve') return false;
    const on = new Set(pts.map(p => p[0] + p[1] * 1e5)), run = (x, y, dx, dy) => { let n = 1; for (const q of [-1, 1]) for (let i = 1; on.has(x + dx * i * q + (y + dy * i * q) * 1e5); i++) n++; return n; };
    if (s && s.kind === 'angle') return true;
    let plain = 0; for (const [x, y] of pts) { const a = run(x, y, 1, 0), b = run(x, y, 0, 1); if (a >= 8 && b <= 5 || b >= 8 && a <= 5 || a >= 8 && b >= 8 && Math.min(a, b) > 0.8 * Math.min(w, h)) plain++; }
    return plain < pts.length * 0.82;
  }
  /** Adds pixels that only lean to the ink against what is round them: small smoothed writing. */
  function faint(D, W, H, ink, near, pure, big) {
    const own = ink[0] + ink[1] + ink[2], dark = own < 380, R = 9, sum = new Float64Array((W + 1) * (H + 1)), L = new Float32Array(W * H);
    for (let y = 0; y < H; y++) { let row = 0; for (let x = 0; x < W; x++) { const i = y * W + x; row += L[i] = D[i * 4] + D[i * 4 + 1] + D[i * 4 + 2]; sum[(y + 1) * (W + 1) + x + 1] = sum[y * (W + 1) + x + 1] + row; } }
    for (let y = R; y < H - R - 1; y++) for (let x = R; x < W - R - 1; x++) {
      const i = y * W + x; if (big[i]) continue;
      const m = (sum[(y + R + 1) * (W + 1) + x + R + 1] - sum[(y - R) * (W + 1) + x + R + 1] - sum[(y + R + 1) * (W + 1) + x - R] + sum[(y - R) * (W + 1) + x - R]) / ((2 * R + 1) ** 2);
      if (dark && m > 45 && L[i] < m * 0.5) pure[i] = 1;
      if (near[i]) { if (dark && m > 45 && L[i] > m * 0.62) near[i] = 0; continue; } // a dark scene comes close to black ink
      if (dark ? m > 75 && L[i] < m * 0.74 : m < 690 && L[i] > m + (own - m) * 0.45) near[i] = 1;
    }
  }
  /** The middle and width of a level or upright stroke to a part of a pixel, by how much of each pixel it covers. */
  function refine(D, W, H, s, ink) {
    const up = s.x0 === s.x1, mid = up ? s.x0 : s.y0, a = Math.min(up ? s.y0 : s.x0, up ? s.y1 : s.x1) + 2, b = Math.max(up ? s.y0 : s.x0, up ? s.y1 : s.x1) - 2, half = Math.ceil(s.w / 2) + 1;
    const lum = (u, v) => { const x = up ? v : u, y = up ? u : v; if (x < 0 || y < 0 || x >= W || y >= H) return NaN; const i = (y * W + x) * 4; return D[i] + D[i + 1] + D[i + 2]; }, own = ink[0] + ink[1] + ink[2];
    const widths = [], mids = [];
    for (let k = 0; k < 40; k++) {
      const u = Math.floor(a + (b - a) * k / 39), at = Math.floor(mid - half), end = Math.ceil(mid + half), back = [lum(u, at - 1), lum(u, end)];
      if (back.some(v => !(Math.abs(v - own) > 60)) || Math.abs(back[0] - back[1]) > 60) continue;
      let sum = 0, m = 0; for (let v = at; v < end; v++) { const bg = back[0] + (back[1] - back[0]) * (v - at + 1) / (end - at + 1), c = Math.max(0, Math.min(1, (bg - lum(u, v)) / (bg - own))); sum += c; m += c * (v + 0.5); }
      if (sum > 0.3) { widths.push(sum); mids.push(m / sum); }
    }
    if (widths.length < 12) return;
    const med = q => q.sort((x, y) => x - y)[q.length >> 1], w = med(widths), m = med(mids);
    if (Math.abs(m - mid) > 1.2 || w > s.w + 1.5) return;
    s.w = Math.round(w * 10) / 10; if (up) s.x0 = s.x1 = m; else s.y0 = s.y1 = m;
  }
  /** A letter or a digit: a small figure that is neither a stroke, a chevron, a circle nor a plain cross or tick. */
  function glyph(pts) {
    const s = shapeOf(pts);
    if (!s || s.kind !== 'mark') return null;
    const w = s.x1 - s.x0, h = s.y1 - s.y0, col = new Map(), row = new Map();
    if (h < 6 || h > 64 || w > 64 || w > h * 1.6) return null;
    for (const [x, y] of pts) { col.set(x, (col.get(x) || 0) + 1); row.set(y, (row.get(y) || 0) + 1); }
    // a cross or a tick with a foot: one full column and one full row cover all of it
    const full = (m, len) => { const at = [...m].filter(q => q[1] > len * 0.85).map(q => q[0]); return at.length && Math.max(...at) - Math.min(...at) < at.length ? at.length : 0; }, a = full(col, h), b = full(row, w);
    if (a && a <= 4 && b && b <= 4 && pts.length <= (a * h + b * w - a * b) * 1.1) return null;
    if (pts.length > w * h * 0.95 || w < 3) return null;
    return s;
  }
  /** The filled pixels of a figure as boxes: any letter or symbol goes over as it is. */
  function trace(m, W, { x0, y0, x1, y1 }) {
    const open = new Map(), out = [];
    for (let y = y0; y <= y1; y++) {
      const now = new Map();
      if (y < y1) for (let x = x0; x < x1; x++) { if (!m[y * W + x]) continue; const a = x; while (x < x1 && m[y * W + x]) x++; now.set(a + ',' + x, [a, y, x, y + 1]); }
      for (const [k, q] of open) if (now.has(k)) now.set(k, [q[0], q[1], q[2], y + 1]); else out.push(q);
      open.clear(); for (const [k, q] of now) open.set(k, q);
    }
    return out;
  }
  /** Flat boxes of any colour that stand out all round: lamps and plates. */
  function plates(D, W, H, inks) {
    const seen = new Uint8Array(W * H), out = [];
    const off = (i, c) => Math.abs(D[i * 4] - c[0]) + Math.abs(D[i * 4 + 1] - c[1]) + Math.abs(D[i * 4 + 2] - c[2]);
    for (let y = 6; y < H - 6; y += 6) for (let x = 6; x < W - 6; x += 6) {
      const i = y * W + x, c = [D[i * 4], D[i * 4 + 1], D[i * 4 + 2]];
      if (seen[i] || off(i - 4, c) > 20 || off(i + 4, c) > 20 || off(i - 4 * W, c) > 20 || off(i + 4 * W, c) > 20) continue;
      const stack = [i]; seen[i] = 1; let n = 0, x0 = x, x1 = x, y0 = y, y1 = y;
      while (stack.length) {
        const p = stack.pop(), px = p % W, py = (p - px) / W; n++; if (px < x0) x0 = px; if (px > x1) x1 = px; if (py < y0) y0 = py; if (py > y1) y1 = py;
        if (px && !seen[p - 1] && off(p - 1, c) < 24) { seen[p - 1] = 1; stack.push(p - 1); }
        if (px < W - 1 && !seen[p + 1] && off(p + 1, c) < 24) { seen[p + 1] = 1; stack.push(p + 1); }
        if (py && !seen[p - W] && off(p - W, c) < 24) { seen[p - W] = 1; stack.push(p - W); }
        if (py < H - 1 && !seen[p + W] && off(p + W, c) < 24) { seen[p + W] = 1; stack.push(p + W); }
      }
      const w = x1 - x0 + 1, h = y1 - y0 + 1;
      if (w < 12 || h < 12 || w > W * 0.6 || h > H * 0.3 || n < w * h * 0.95 || inks.some(k => Math.abs(k[0] - c[0]) + Math.abs(k[1] - c[1]) + Math.abs(k[2] - c[2]) < 60)) continue;
      let ring = 0, far = 0; const see = (u, v) => { if (u >= 0 && v >= 0 && u < W && v < H) { ring++; if (off(v * W + u, c) > 80) far++; } };
      for (let u = x0; u <= x1; u++) { see(u, y0 - 4); see(u, y1 + 4); } for (let v = y0; v <= y1; v++) { see(x0 - 4, v); see(x1 + 4, v); }
      if (ring && far > ring * 0.9) out.push({ kind: 'box', x0, y0, x1: x1 + 1, y1: y1 + 1, color: hex(c) });
    }
    return out;
  }
  /** Letters standing in a line make a text. */
  function words(glyphs) {
    const left = [...glyphs].sort((a, b) => a.x0 - b.x0), out = [];
    while (left.length) {
      const g = { ...left.shift(), n: 1 };
      for (let i = 0; i < left.length; i++) {
        const b = left[i], h = Math.max(g.y1 - g.y0, b.y1 - b.y0), over = Math.min(g.y1, b.y1) - Math.max(g.y0, b.y0);
        if (Math.min(g.y1 - g.y0, b.y1 - b.y0) > h * 0.6 && b.x0 - g.x1 < h * 0.55 && over > 0.5 * Math.min(g.y1 - g.y0, b.y1 - b.y0)) { g.x1 = Math.max(g.x1, b.x1); g.y0 = Math.min(g.y0, b.y0); g.y1 = Math.max(g.y1, b.y1); g.n++; left.splice(i, 1); i = -1; }
      }
      out.push(g);
    }
    return out;
  }
  /** Pixels of squares of side n that are filled, grown back: opening. */
  function areas(m, W, H, n) {
    const sum = new Int32Array((W + 1) * (H + 1)), out = new Uint8Array(W * H), r = n >> 1;
    const build = src => { for (let y = 0; y < H; y++) { let row = 0; for (let x = 0; x < W; x++) { row += src[y * W + x]; sum[(y + 1) * (W + 1) + x + 1] = sum[y * (W + 1) + x + 1] + row; } } };
    const get = (x0, y0, x1, y1) => { x0 = Math.max(0, x0); y0 = Math.max(0, y0); x1 = Math.min(W, x1); y1 = Math.min(H, y1); return [sum[y1 * (W + 1) + x1] - sum[y0 * (W + 1) + x1] - sum[y1 * (W + 1) + x0] + sum[y0 * (W + 1) + x0], (x1 - x0) * (y1 - y0)]; };
    build(m);
    const core = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) if (m[y * W + x]) { const [s, a] = get(x - r, y - r, x + r + 1, y + r + 1); core[y * W + x] = s === a ? 1 : 0; }
    build(core);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) if (m[y * W + x] && get(x - r - 2, y - r - 2, x + r + 3, y + r + 3)[0]) out[y * W + x] = 1;
    return out;
  }
  /** Straight strokes along an axis: runs longer than they are thick. */
  function strokes(mask, used, W, H, dir) {
    const [A, B] = dir ? [H, W] : [W, H], idx = dir ? (a, b) => a * W + b : (a, b) => b * W + a;
    const runs = [], byRow = [];
    for (let b = 0; b < B; b++) {
      byRow[b] = [];
      for (let a = 0; a < A; a++) {
        if (!mask[idx(a, b)]) continue;
        let e = a, gap = 0;
        for (let k = a; k < A && gap < 2; k++) if (mask[idx(k, b)]) { e = k; gap = 0; } else gap++;
        if (e - a >= 6) { const r = { a, e: e + 1, b }; runs.push(r); byRow[b].push(r); }
        a = e + 1;
      }
    }
    const out = [], done = new Set();
    for (const r of runs) {
      if (done.has(r)) continue;
      const group = [r]; done.add(r);
      for (let b = r.b + 1, last = r; b < B; b++) {
        const next = byRow[b].find(q => !done.has(q) && Math.min(q.e, last.e) - Math.max(q.a, last.a) > 0.7 * Math.max(q.e - q.a, last.e - last.a));
        if (!next) break;
        group.push(next); done.add(next); last = next;
      }
      const a = Math.min(...group.map(q => q.a)), e = Math.max(...group.map(q => q.e)), t = group.length, len = e - a;
      if (t > 9 || len < Math.max(7, t * 2.2)) continue;
      const mid = (group[0].b + group[t - 1].b + 1) / 2;
      // letters are made of short strokes too: ink standing over most of its length on both sides means a letter or texture
      if (len < 26 && crowded(mask, idx, A, B, a, e, group[0].b, group[t - 1].b)) continue;
      for (const q of group) for (let k = q.a; k < q.e; k++) used[idx(k, q.b)] = 1;
      out.push(dir ? { kind: 'line', x0: mid, y0: a, x1: mid, y1: e, w: t } : { kind: 'line', x0: a, y0: mid, x1: e, y1: mid, w: t });
    }
    return out;
  }
  function crowded(mask, idx, A, B, a, e, b0, b1) {
    const share = rows => { let near = 0, all = 0; for (const b of rows) if (b >= 0 && b < B) for (let k = Math.max(0, a - 1); k < Math.min(A, e + 1); k++) { all++; near += mask[idx(k, b)]; } return all ? near / all : 0; };
    return Math.min(share([b0 - 3, b0 - 5]), share([b1 + 3, b1 + 5])) > 0.15;
  }
  function components(m, W, H) {
    const seen = new Uint8Array(W * H), out = [], stack = [];
    for (let i = 0; i < W * H; i++) {
      if (!m[i] || seen[i]) continue;
      const pts = []; stack.push(i); seen[i] = 1;
      while (stack.length) {
        const p = stack.pop(), x = p % W, y = (p - x) / W; pts.push([x + 0.5, y + 0.5]);
        for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) { const u = x + dx, v = y + dy; if (u < 0 || v < 0 || u >= W || v >= H) continue; const q = v * W + u; if (m[q] && !seen[q]) { seen[q] = 1; stack.push(q); } }
      }
      if (pts.length >= 4 && pts.length < 20000) out.push(pts);
    }
    return out;
  }
  function shapeOf(pts) {
    let x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9, sx = 0, sy = 0;
    for (const [x, y] of pts) { x0 = Math.min(x0, x - 0.5); y0 = Math.min(y0, y - 0.5); x1 = Math.max(x1, x + 0.5); y1 = Math.max(y1, y + 0.5); sx += x; sy += y; }
    const n = pts.length, w = x1 - x0, h = y1 - y0, mx = sx / n, my = sy / n;
    if (w < 4 && h < 4) return n >= 4 && w > 1 && h > 1 ? { kind: 'mark', dot: true, x0, y0, x1, y1 } : null;
    if (w > 8 && h > 8 || w + h > 18) {
      const f = fitLine(pts, mx, my);
      if (f && f.len > 9 && f.off < 1.6 && f.len > f.t * 3) return { kind: 'line', x0: f.p[0], y0: f.p[1], x1: f.q[0], y1: f.q[1], w: round(f.t) };
      const c = fitCircle(pts);
      if (c && c.r > 4 && c.off < Math.max(Math.min(1.3, c.r * 0.13), c.r * 0.04) && c.turn > 0.8) return { kind: 'circle', x: c.x, y: c.y, r: round(c.r), w: round(n / (2 * Math.PI * c.r) / Math.min(1, c.turn)) };
      const v = fitAngle(pts, x0, y0, x1, y1);
      if (v) return v;
    }
    const thread = w > 40 || h > 40 ? trail(pts) : null;
    if (thread) return thread;
    if (w > 60 || h > 60) return null;
    return { kind: 'mark', x0, y0, x1, y1 };
  }
  /** How far a trail stands off the straight between its ends. */
  function bow(q) { const [a, b] = [q[0], q.at(-1)], l = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1; return Math.max(...q.map(p => Math.abs((b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])) / l)); }
  /** A long bent stroke as points along it. */
  function trail(pts) {
    const key = (x, y) => Math.floor(x) + ',' + Math.floor(y), at = new Map(pts.map(p => [key(...p), p]));
    const walk = from => { const d = new Map([[key(...from), 0]]), q = [from]; let last = from; for (let i = 0; i < q.length; i++) { const [x, y] = last = q[i]; for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) { const k = key(x + dx, y + dy); if (at.has(k) && !d.has(k)) { d.set(k, d.get(key(x, y)) + 1); q.push(at.get(k)); } } } return [last, d]; };
    const [, d] = walk(walk(pts[0])[0]), bins = [];
    for (const p of pts) { const i = Math.floor(d.get(key(...p)) / 7); (bins[i] = bins[i] || []).push(p); }
    const out = [];
    for (const b of bins) { if (!b) return null; const xs = b.map(p => p[0]), ys = b.map(p => p[1]); if (Math.hypot(Math.max(...xs) - Math.min(...xs), Math.max(...ys) - Math.min(...ys)) > 13) return null; out.push([xs.reduce((a, c) => a + c, 0) / b.length, ys.reduce((a, c) => a + c, 0) / b.length]); }
    if (out.length < 5) return null;
    const len = out.slice(1).reduce((a, p, i) => a + Math.hypot(p[0] - out[i][0], p[1] - out[i][1]), 0), first = out[0], last = out.at(-1), ends = pts.filter(p => d.get(key(...p)) === 0 || d.get(key(...p)) === Math.max(...d.values()));
    out[0] = ends.sort((a, b) => Math.hypot(a[0] - first[0], a[1] - first[1]) - Math.hypot(b[0] - first[0], b[1] - first[1]))[0]; out[out.length - 1] = ends.sort((a, b) => Math.hypot(a[0] - last[0], a[1] - last[1]) - Math.hypot(b[0] - last[0], b[1] - last[1]))[0];
    const bend = corner(out, pts); if (bend) out.splice(0, out.length, ...bend);
    return { kind: 'curve', points: out, w: round(pts.length / len), x0: Math.min(...out.map(p => p[0])), y0: Math.min(...out.map(p => p[1])), x1: Math.max(...out.map(p => p[0])), y1: Math.max(...out.map(p => p[1])) };
  }
  /** Two straight strokes meeting at a corner, as three points, when a trail is that. */
  function corner(q, pts) {
    const off = (p, a, b) => { const l = Math.hypot(b[0] - a[0], b[1] - a[1]); return l < 8 ? 99 : Math.abs((b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])) / l; };
    let best = null;
    for (const c of pts) { let far = 0; for (const p of q) { far = Math.max(far, Math.min(off(p, q[0], c), off(p, c, q.at(-1)))); if (best && far >= best.far) break; } if (!best || far < best.far) best = { far, c }; }
    if (!best || best.far > 1.2) return null;
    const [a, c, b] = [q[0], best.c, q.at(-1)]; // level and upright arms meet exactly
    const flat = (u, v, k) => Math.abs(u[k] - v[k]) < 1.6 && Math.abs(u[1 - k] - v[1 - k]) > 8;
    const arm = (u, k) => { const near = q.filter(p => p !== c && Math.abs(p[k] - u[k]) < 1.6).map(p => p[k]).sort((x, y) => x - y); return near.length ? near[near.length >> 1] : u[k]; };
    for (const k of [0, 1]) if (flat(a, c, k) && flat(b, c, 1 - k)) { const m = arm(a, k), n = arm(b, 1 - k), pt = (x, y) => k ? [y, x] : [x, y]; return [pt(m, a[1 - k]), pt(m, n), pt(b[k], n)]; }
    return [a, c, b];
  }
  function fitLine(pts, mx, my) {
    let a = 0, b = 0, c = 0;
    for (const [x, y] of pts) { a += (x - mx) ** 2; b += (x - mx) * (y - my); c += (y - my) ** 2; }
    const ang = Math.atan2(2 * b, a - c) / 2, ux = Math.cos(ang), uy = Math.sin(ang);
    let lo = 1e9, hi = -1e9, off = 0;
    for (const [x, y] of pts) { const t = (x - mx) * ux + (y - my) * uy, d = Math.abs((y - my) * ux - (x - mx) * uy); lo = Math.min(lo, t); hi = Math.max(hi, t); off += d; }
    const len = hi - lo + 1;
    return { len, off: off / pts.length, t: pts.length / len, p: [mx + ux * lo, my + uy * lo], q: [mx + ux * hi, my + uy * hi] };
  }
  function fitCircle(pts) {
    let sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0, sxz = 0, syz = 0, sz = 0; const n = pts.length, ox = pts[0][0], oy = pts[0][1];
    for (const [px, py] of pts) { const x = px - ox, y = py - oy, z = x * x + y * y; sx += x; sy += y; sxx += x * x; syy += y * y; sxy += x * y; sxz += x * z; syz += y * z; sz += z; }
    const a = sxx - sx * sx / n, b = sxy - sx * sy / n, c = syy - sy * sy / n, d = (sxz - sx * sz / n) / 2, e = (syz - sy * sz / n) / 2, k = a * c - b * b;
    if (Math.abs(k) < 1e-6) return null;
    const x = (d * c - b * e) / k, y = (a * e - b * d) / k, r = Math.sqrt((sz - 2 * x * sx - 2 * y * sy) / n + x * x + y * y);
    let off = 0; const seen = new Set();
    for (const [px, py] of pts) { off += Math.abs(Math.hypot(px - ox - x, py - oy - y) - r); seen.add(Math.floor(Math.atan2(py - oy - y, px - ox - x) / Math.PI * 18)); }
    return { x: x + ox, y: y + oy, r, off: off / n, turn: seen.size / 36 };
  }
  /** A chevron: two straight sides meeting in a tip up or down. */
  function fitAngle(pts, x0, y0, x1, y1) {
    const w = x1 - x0, h = y1 - y0, mid = (x0 + x1) / 2;
    if (w < 7 || h < 6 || w > 120 || h > 120) return null;
    for (const up of [true, false]) {
      const tip = up ? y0 : y1, base = up ? y1 : y0; let off = 0, l = 0, r = 0, t = 0;
      for (const [x, y] of pts) { const k = (y - tip) / (base - tip), d = Math.min(Math.abs(x - (mid - k * (w / 2 - 1))), Math.abs(x - (mid + k * (w / 2 - 1)))); off += d; if (k > 0.5) x < mid ? l++ : r++; if (k < 0.25) t++; }
      if (off / pts.length < 1.35 && l > 2 && r > 2 && t > 1 && Math.min(l, r) / Math.max(l, r) > 0.6) return { kind: 'angle', x: mid, y: tip, half: round(w / 2 - 1), h: round(Math.abs(base - tip)), up, w: round(pts.length / (2 * Math.hypot(w / 2 - 1, base - tip))) };
    }
    return null;
  }
  /** Filled boxes: lamps and plates. */
  function solids(near, big, W, H) {
    const out = [];
    for (const pts of components(big, W, H)) {
      let x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
      for (const [x, y] of pts) { x0 = Math.min(x0, x - 0.5); y0 = Math.min(y0, y - 0.5); x1 = Math.max(x1, x + 0.5); y1 = Math.max(y1, y + 0.5); }
      if (x1 - x0 < 9 || y1 - y0 < 9 || x1 - x0 > W * 0.6 || y1 - y0 > 200) continue;
      let rim = 0; for (const [x, y] of pts) if (x - x0 < 2 || x1 - x < 2 || y - y0 < 2 || y1 - y < 2) rim++;
      if (rim > 0.95 * (4 * (x1 - x0 + y1 - y0) - 16)) out.push({ kind: 'box', x0, y0, x1, y1 });
    }
    return out;
  }
  function unique(shapes) {
    return shapes.filter((s, i) => !shapes.some((t, j) => j < i && t.kind === s.kind && ['x', 'y', 'x0', 'y0', 'x1', 'y1', 'r'].every(k => Math.abs((t[k] || 0) - (s[k] || 0)) < 3)));
  }

  /** Rows of like strokes, with how their spacing goes: what a scale is made of. */
  function rows(shapes) {
    const out = [], left = new Set(shapes.filter(s => s.kind === 'angle' || s.kind === 'line' && Math.hypot(s.x1 - s.x0, s.y1 - s.y0) < 70 && (s.x0 === s.x1 || s.y0 === s.y1)));
    const mid = s => s.kind === 'angle' ? [s.x, s.y] : [(s.x0 + s.x1) / 2, (s.y0 + s.y1) / 2], kind = s => s.kind === 'angle' ? 'angle' : s.x0 === s.x1 ? 'v' : 'h';
    const ends = s => s.kind === 'line' && s.y0 === s.y1 ? [Math.min(s.x0, s.x1), Math.max(s.x0, s.x1), s.x0 / 2 + s.x1 / 2] : [mid(s)[0], mid(s)[0], mid(s)[0]].map((v, k) => s.kind === 'angle' ? v : [s.y0, s.y1, mid(s)[1]][k] * 0 + v);
    // columns of level strokes and rows of upright ones; the slanted column of an armour-piercing scale as well
    for (const want of ['h', 'v']) {
      const pool = [...left].filter(s => want === 'h' ? kind(s) === 'h' : kind(s) !== 'h'), u = want === 'h' ? 1 : 0;
      pool.sort((a, b) => mid(a)[u] - mid(b)[u]);
      const taken = new Set();
      let again = true;
      while (again) {
        again = false; let best = null;
        for (let i = 0; i < pool.length; i++) if (!taken.has(pool[i])) for (let j = i + 1; j < pool.length; j++) {
          if (taken.has(pool[j])) continue;
          const a = mid(pool[i]), b = mid(pool[j]), du = b[u] - a[u]; if (du < 5 || du > 160) continue;
          const slope = [0, 1, 2].map(k => (ends(pool[j])[k] - ends(pool[i])[k]) / du).sort((x, y) => Math.abs(x) - Math.abs(y))[0]; if (Math.abs(slope) > 0.35) continue;
          const row = pool.filter(s => { const m = mid(s), edge = want === 'v' && s.kind === 'line' ? Math.min(Math.abs(s.y0 - a[1]), Math.abs(m[1] - a[1])) : Math.min(...ends(s).map((e, k) => Math.abs(e - ends(pool[i])[k] - slope * (m[u] - a[u])))); return !taken.has(s) && edge < 1.7; });
          if (row.length >= 4 && (!best || row.length > best.length)) best = row;
        }
        if (best) { best.forEach(s => taken.add(s)); out.push(best); again = true; }
      }
    }
    return out.map((row, i) => {
      const u = kind(row[0]) === 'h' ? 1 : 0, at = row.map(s => mid(s)[u]), gaps = at.slice(1).map((v, k) => round(v - at[k]));
      const third = Math.max(1, Math.floor(gaps.length / 3)), avg = g => g.reduce((a, b) => a + b, 0) / g.length, first = avg(gaps.slice(0, third)), last = avg(gaps.slice(-third)), spread = Math.max(...gaps) - Math.min(...gaps);
      const side = mid(row[0])[1 - u], lean = (mid(row.at(-1))[1 - u] - side) / (at.at(-1) - at[0]);
      return { id: 'R' + (i + 1), row, side, lean, along: u ? 'y' : 'x', from: at[0], to: at.at(-1), gaps, trend: spread < 3 ? 'even' : last > first * 1.12 ? 'growing' : last < first * 0.89 ? 'shrinking' : 'uneven' };
    });
  }

  function lengths(r) {
    const long = s => Math.hypot(s.x1 - s.x0, s.y1 - s.y0), l = r.row.filter(s => s.kind === 'line'), most = Math.max(...l.map(long)), big = l.filter(s => long(s) > most * 0.8);
    return big.length && big.length < l.length * 0.7 ? `; the long marks are ${big.map(s => s.id).join(' ')}` : '';
  }
  /** Where a row leans to and the figures written along it. */
  function beside(r, shapes) {
    const u = r.along === 'y' ? 1 : 0, across = r.along === 'y' ? 'x' : 'y', lo = Math.min(r.from, r.to) - 20, hi = Math.max(r.from, r.to) + 20;
    const text = shapes.filter(s => s.kind === 'mark' && s.y1 - s.y0 < 30).filter(s => { const c = [(s.x0 + s.x1) / 2, (s.y0 + s.y1) / 2]; return c[u] > lo && c[u] < hi && Math.abs(c[1 - u] - r.side - r.lean * (c[u] - r.from)) < 34; });
    const end = r.side + r.lean * (r.to - r.from);
    return `; ${across} ${Math.abs(r.lean) > 0.04 ? `LEANS from ${Math.round(r.side)} to ${Math.round(end)}` : `stays ${Math.round(r.side)}`}${text.length ? `; writing beside it: ${text.slice(0, 20).map(s => s.id).join(' ')}` : ''}`;
  }
  /** Numbers in short: L1-L4 T2. */
  function brief(list) {
    const out = [];
    for (const s of list) { const [, c, n] = /^(\D+)(\d+)$/.exec(s.id), last = out.at(-1); if (last && last.c === c && last.b === +n - 1) last.b++; else out.push({ c, a: +n, b: +n }); }
    return out.map(q => q.a === q.b ? q.c + q.a : `${q.c}${q.a}-${q.c}${q.b}`).join(' ');
  }
  /** The measurements as text for a chat. */
  function describe(m, limit = 260) {
    const f = v => String(+v.toFixed(1)), out = [], main = m.shapes.filter(s => !s.small), shapes = main.slice(0, limit);
    const line = s => mark(s) + (s.note ? ` - ${s.note}` : '') + (s.turns ? ` - the pictures show that it turns: "turn": ${JSON.stringify(s.turns)}. Leave it out of your answer and it is drawn so` : ''), mark = s => s.kind === 'line' ? `${s.id} line ${f(s.x0)},${f(s.y0)} -> ${f(s.x1)},${f(s.y1)} width ${s.w}` : s.kind === 'box' ? `${s.id} filled box ${f(s.x0)},${f(s.y0)} .. ${f(s.x1)},${f(s.y1)}`
      : s.kind === 'circle' ? `${s.id} circle centre ${f(s.x)},${f(s.y)} radius ${f(s.r)} width ${s.w}` : s.kind === 'curve' ? `${s.id} ${s.outline ? 'outline' : s.points.length === 3 ? 'corner' : 'curve'} through ${s.points.filter((_, i) => s.outline || s.points.length < 5 || i % 4 === 0 || i === s.points.length - 1).map(q => q.map(f).join(',')).join(' ')} width ${s.w}` : s.kind === 'angle' ? `${s.id} chevron tip ${f(s.x)},${f(s.y)} pointing ${s.up ? 'up' : 'down'}, half width ${f(s.half)}, height ${f(s.h)}`
      : `${s.id} ${s.n > 1 ? `text of about ${s.n} characters` : 'letter or symbol'} ${f(s.x0)},${f(s.y0)} .. ${f(s.x1)},${f(s.y1)}, middle ${f((s.x0 + s.x1) / 2)},${f((s.y0 + s.y1) / 2)}`;
    for (const c of [...new Set(shapes.map(s => s.color))]) { out.push(`Colour ${c}:`); for (const s of shapes) if (s.color === c) out.push('  ' + line(s)); }
    if (main.length > limit) out.push(`... and ${main.length - limit} more, probably the scene`);
    if (m.rows.length) {
      out.push('', 'Rows of like strokes (possible scales):');
      for (const r of m.rows) out.push(`  ${r.id}: ${r.row.map(s => s.id).join(' ')} along ${r.along}, from ${f(r.from)} to ${f(r.to)}, gaps ${r.gaps.map(f).join(' ')} (${r.trend}${r.trend === 'even' ? ', so no range scale: leave it out' : ''})${lengths(r)}${beside(r, m.shapes)}`);
    }
    const small = m.shapes.filter(s => s.small);
    if (small.length) out.push('', 'Small spots, id and place. Digits of a scale, or crumbs of the scene; name only those you need:', '  ' + small.slice(0, 120).map(s => `${s.id} ${f(s.x0 !== undefined ? (s.x0 + s.x1) / 2 : s.x)},${f(s.y0 !== undefined ? (s.y0 + s.y1) / 2 : s.y)}`).join('; '));
    return out.join('\n');
  }
  /** How much of a stroke, turned by g radians about the aim point, stands out in this picture, 0..1. */
  function look(img, cx, cy, s, g) {
    const { data: D, width: W, height: H } = img, ink = [1, 3, 5].map(i => parseInt(s.color.slice(i, i + 2), 16)), lum = (x, y) => { const i = (y * W + x) * 4; return D[i] + D[i + 1] + D[i + 2]; }, dark = ink[0] + ink[1] + ink[2] < 380;
    const on = s.kind === 'line' ? Array.from({ length: 12 }, (_, i) => [s.x0 + (s.x1 - s.x0) * (i + 0.5) / 12, s.y0 + (s.y1 - s.y0) * (i + 0.5) / 12]) : s.points ? s.points : s.rects ? s.rects.filter(r => (r[2] - r[0]) * (r[3] - r[1]) > 1.5).map(r => [(r[0] + r[2]) / 2, (r[1] + r[3]) / 2])
      : s.kind === 'angle' ? [0.25, 0.5, 0.75].flatMap(t => [-1, 1].map(q => [s.x + q * s.half * t, s.y + (s.up ? 1 : -1) * s.h * t])) : s.kind === 'circle' ? Array.from({ length: 12 }, (_, i) => [s.x + s.r * Math.cos(i * Math.PI / 6), s.y + s.r * Math.sin(i * Math.PI / 6)]) : [];
    let hit = 0, all = 0;
    for (const [a, b] of on) {
      const x = Math.floor(a * Math.cos(g) - b * Math.sin(g) + cx), y = Math.floor(a * Math.sin(g) + b * Math.cos(g) + cy); if (x < 9 || y < 9 || x > W - 10 || y > H - 10) continue;
      const v = []; for (let dy = -7; dy <= 7; dy += 2) for (let dx = -7; dx <= 7; dx += 2) v.push(lum(x + dx, y + dy)); v.sort((p, q) => p - q);
      const back = v[dark ? Math.floor(v.length * 0.7) : Math.floor(v.length * 0.3)]; let best = dark ? 999 : 0;
      for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) best = dark ? Math.min(best, lum(x + dx, y + dy)) : Math.max(best, lum(x + dx, y + dy));
      if (dark ? back < 70 : back > 700) continue; // nothing could stand out here
      all++; if (dark ? best < back * 0.62 : best > back + (765 - back) * 0.35) hit++;
    }
    return all >= Math.max(2, on.length * 0.4) ? hit / all : -1;
  }
  function lit({ data: D, width: W, height: H }, x, y, ink) {
    for (let v = Math.floor(y) - 1; v <= Math.floor(y) + 1; v++) for (let u = Math.floor(x) - 1; u <= Math.floor(x) + 1; u++) { const i = (v * W + u) * 4; if (u >= 0 && v >= 0 && u < W && v < H && Math.abs(D[i] - ink[0]) + Math.abs(D[i + 1] - ink[1]) + Math.abs(D[i + 2] - ink[2]) < 170) return true; }
    return false;
  }
  /** Pixels as straight strokes that meet at corners: {points}, or null when they are no such figure. */
  function outline(all, whole = all) {
    const lines = []; let pts = all.slice();
    while (pts.length > 6 && lines.length < 9) {
      let best = null;
      for (let i = 0; i < pts.length; i++) for (let j = i + 1; j < pts.length; j++) {
        const [a, b] = [pts[i], pts[j]], l = Math.hypot(b[0] - a[0], b[1] - a[1]); if (l < 8 || best && l + 1 <= best.score) continue;
        const u = [(b[0] - a[0]) / l, (b[1] - a[1]) / l], bins = new Set();
        for (const p of pts) { const t = (p[0] - a[0]) * u[0] + (p[1] - a[1]) * u[1]; if (t > -0.6 && t < l + 0.6 && Math.abs((p[1] - a[1]) * u[0] - (p[0] - a[0]) * u[1]) < 1) bins.add(Math.round(t)); }
        if (bins.size > l * 0.6 && (!best || bins.size > best.score)) best = { score: bins.size, a, u, l };
      }
      if (!best) break;
      const { a, u, l } = best, on = (p, d, e) => { const t = (p[0] - a[0]) * u[0] + (p[1] - a[1]) * u[1]; return t > -e && t < l + e && Math.abs((p[1] - a[1]) * u[0] - (p[0] - a[0]) * u[1]) < d; };
      const own = pts.filter(p => on(p, 1.6, 0.6)), f = fitLine(own, own.reduce((s, p) => s + p[0], 0) / own.length, own.reduce((s, p) => s + p[1], 0) / own.length);
      lines.push([f.p, f.q]); pts = pts.filter(p => !on(p, 2, 2));
    }
    if (lines.length < 3 || pts.length > all.length * 0.12) return null;
    const d = (p, q) => Math.hypot(p[0] - q[0], p[1] - q[1]), chain = [lines.shift()];
    while (lines.length) { // the next line begins nearest to an end of the chain
      let best = null;
      lines.forEach((l, i) => { for (const [end, at] of [[chain.at(-1)[1], 1], [chain[0][0], 0]]) for (const turn of [0, 1]) { const v = d(end, l[turn]); if (!best || v < best.v) best = { v, i, at, turn }; } });
      if (best.v > 11) return null;
      const l = lines.splice(best.i, 1)[0], first = best.turn ? [l[1], l[0]] : l; if (best.at) chain.push(first); else chain.unshift([first[1], first[0]]);
    }
    const meet = (m, n) => { const [a, b] = m, [c, e] = n, k = (b[0] - a[0]) * (e[1] - c[1]) - (b[1] - a[1]) * (e[0] - c[0]), t = ((c[0] - a[0]) * (e[1] - c[1]) - (c[1] - a[1]) * (e[0] - c[0])) / k, q = [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t], mid = [(b[0] + c[0]) / 2, (b[1] + c[1]) / 2]; return Number.isFinite(t) && d(q, mid) < 12 ? q : mid; };
    const points = chain.slice(1).map((l, i) => meet(chain[i], l)), closed = d(chain[0][0], chain.at(-1)[1]) < 9, tail = chain.at(-1)[1], head = chain[0][0];
    // the last side may lie under another sign: it is there when the ink runs from end to end
    const under = !closed && chain.length > 2 && d(head, tail) < 40 && Array.from({ length: 20 }, (_, i) => [tail[0] + (head[0] - tail[0]) * (i + 0.5) / 20, tail[1] + (head[1] - tail[1]) * (i + 0.5) / 20]).filter(q => whole.some(p => d(p, q) < 1.6)).length > 16;
    if (closed) { const q = meet(chain.at(-1), chain[0]); points.unshift(q); points.push(q); } else { points.unshift(chain[0][0]); points.push(tail); if (under) points.push(head); }
    // it must lie on its pixels all along, and bend like a drawing, not like a letter
    const legs = points.slice(1).map((b, i) => [points[i], b]), len = legs.reduce((s, l) => s + d(...l), 0), off = (p, [a, b]) => { const l = d(a, b) || 1, t = Math.max(0, Math.min(1, ((p[0] - a[0]) * (b[0] - a[0]) + (p[1] - a[1]) * (b[1] - a[1])) / l / l)); return d(p, [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]); };
    if (all.filter(p => legs.every(l => off(p, l) > 1.8)).length > all.length * 0.06) return null;
    const sharp = legs.some((l, i) => { const n = legs[i + 1] || closed && legs[0]; if (!n) return false; const c = ((l[0][0] - l[1][0]) * (n[1][0] - n[0][0]) + (l[0][1] - l[1][1]) * (n[1][1] - n[0][1])) / (d(...l) * d(...n) || 1); return c > 0.7; });
    if (sharp) return null;
    return { points: points.map(q => q.map(round)), closed: closed || under, w: Math.max(1, round(all.length / len)) };
  }
  const NAMES = ['turret', 'gun_elevation', 'hull_roll', 'roll', 'heading', 'hull_pitch', 'elevation'];
  /** The value that turns a figure from picture to picture and the point it turns about: {by, about, sure}. */
  function spin(points, color, all, states) {
    const on = [], tried = [], dist = (a, b) => Math.hypot(b[0] - a[0], b[1] - a[1]); let best = null;
    points.slice(1).forEach((b, i) => { const a = points[i], n = Math.max(2, Math.round(dist(a, b) / 2)); for (let k = 0; k < n; k++) on.push([a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n]); });
    const mid = k => (Math.min(...points.map(p => p[k])) + Math.max(...points.map(p => p[k]))) / 2;
    const score = (n, sign, x, y) => { let hit = 0, sum = 0; all.slice(1).forEach((o, k) => { const g = sign * (states[k + 1][n] - states[0][n]) * Math.PI / 180, c = Math.cos(g), s = Math.sin(g); for (const [u, v] of on) { sum++; if (o.lit(x + (u - x) * c - (v - y) * s, y + (u - x) * s + (v - y) * c, color)) hit++; } }); return hit / sum; };
    for (const n of NAMES) if (states.every(s => typeof s[n] === 'number') && states.some(s => Math.abs(s[n] - states[0][n]) > 3)) for (const sign of [1, -1]) {
      let at = [round(mid(0)), round(mid(1))], top = 0;
      for (const [reach, step] of [[12, 2], [2, 0.5]]) { const c = at; let sum = [0, 0], many = 0; top = 0; for (let dx = -reach; dx <= reach; dx += step) for (let dy = -reach; dy <= reach; dy += step) { const v = score(n, sign, c[0] + dx, c[1] + dy); if (v > top + 1e-9) { top = v; sum = [0, 0]; many = 0; } if (v > top - 1e-9) { sum[0] += c[0] + dx; sum[1] += c[1] + dy; many++; } } at = sum.map(v => v / many); }
      tried.push({ n, top });
      if (!best || top > best.sure) best = { n, sure: top, by: `${sign < 0 ? '-' : ''}${n}${states[0][n] ? (sign * states[0][n] > 0 ? '-' : '+') + Math.abs(states[0][n]) : ''}`, about: at.map(v => Math.round(v * 2) / 2) };
    }
    return best && best.sure > 0.75 && tried.every(t => t.n === best.n || t.top < best.sure - 0.1) && best.sure > score(NAMES.find(n => typeof states[0][n] === 'number'), 0, 0, 0) + 0.2 ? best : null;
  }
  /** Signs of a display taken apart: what stands still, and an outline by its corners with what turns it. m.shapes change. */
  function apart(m, all, states) {
    const count = () => Math.max(0, ...m.shapes.filter(s => /^W/.test(s.id)).map(s => +s.id.slice(1)));
    for (const s of m.shapes.filter(s => s.kind === 'mark' && s.rects && !(s.n > 1) && s.x1 - s.x0 > 22 && s.y1 - s.y0 > 22 && s.x1 - s.x0 < 90 && s.y1 - s.y0 < 90)) {
      const ink = [1, 3, 5].map(i => parseInt(s.color.slice(i, i + 2), 16)), pts = [];
      for (const [a, b, c, d] of s.rects) for (let y = Math.floor(b) + 0.5; y < d; y++) for (let x = Math.floor(a) + 0.5; x < c; x++) pts.push([x, y]);
      const still = all.length > 1 ? pts.filter(([x, y]) => all.slice(1).every(o => o.lit(x, y, ink))) : [], split = still.length > 10 && pts.length - still.length > 40;
      const f = outline(split ? pts.filter(p => !still.includes(p)) : pts, pts); if (!f) continue;
      const turns = states && all.length > 1 ? spin(f.points, ink, all, states) : null; if (split && !turns) continue;
      const xs = f.points.map(p => p[0]), ys = f.points.map(p => p[1]), w = { kind: 'curve', id: `W${count() + 1}`, points: f.points, w: f.w, color: s.color, x0: Math.min(...xs), y0: Math.min(...ys), x1: Math.max(...xs), y1: Math.max(...ys), outline: true, ...(turns ? { turns: { by: turns.by, about: turns.about } } : {}) };
      const beyond = (x, y) => f.points.slice(1).every((b, i) => { const a = f.points[i], l = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1, t = Math.max(0, Math.min(1, ((x - a[0]) * (b[0] - a[0]) + (y - a[1]) * (b[1] - a[1])) / l / l)); return Math.hypot(x - a[0] - (b[0] - a[0]) * t, y - a[1] - (b[1] - a[1]) * t) > 1.8; });
      const crowd = split ? components(...raster(still)).filter(c => c.length > 11 && c.filter(([x, y]) => beyond(x + still.x0, y + still.y0)).length > c.length * 0.2).flat() : [];
      if (split && crowd.length) { const px = crowd.map(([x, y]) => [x + still.x0, y + still.y0]); Object.assign(s, { rects: px.map(([x, y]) => [x - 0.5, y - 0.5, x + 0.5, y + 0.5]), x0: Math.min(...px.map(p => p[0])) - 0.5, y0: Math.min(...px.map(p => p[1])) - 0.5, x1: Math.max(...px.map(p => p[0])) + 0.5, y1: Math.max(...px.map(p => p[1])) + 0.5 }); } else m.shapes.splice(m.shapes.indexOf(s), 1);
      m.shapes.push(w);
      if (turns) { // the same figure at other angles is nothing new
        const [ax, ay] = turns.about, r = Math.max(...f.points.map(p => Math.hypot(p[0] - ax, p[1] - ay))) + 3, old = (m.news || []).filter(t => t.color === s.color && t.x0 > ax - r && t.x1 < ax + r && t.y0 > ay - r && t.y1 < ay + r);
        m.news = (m.news || []).filter(t => !old.includes(t)); for (const q of m.fates || []) q.fresh = q.fresh.filter(t => !old.includes(t));
        m.news.forEach((t, i) => { t.id = `N${i + 1}`; });
      }
      for (const q of m.fates || []) for (const k of ['same', 'turned', 'gone']) q[k] = q[k].filter(t => t !== s);
    }
    return m;
  }
  function raster(pts) {
    const x0 = pts.x0 = Math.floor(Math.min(...pts.map(p => p[0]))) - 1, y0 = pts.y0 = Math.floor(Math.min(...pts.map(p => p[1]))) - 1, W = Math.ceil(Math.max(...pts.map(p => p[0]))) - x0 + 2, H = Math.ceil(Math.max(...pts.map(p => p[1]))) - y0 + 2, m = new Uint8Array(W * H);
    for (const [x, y] of pts) m[(Math.floor(y) - y0) * W + Math.floor(x) - x0] = 1;
    return [m, W, H];
  }
  const KEYS = ['x', 'y', 'x0', 'y0', 'x1', 'y1', 'r'];
  const near = (a, b, d) => a.kind === b.kind && a.color === b.color && KEYS.every(k => Math.abs((a[k] || 0) - (b[k] || 0)) <= d);
  const middle = s => [s.x0 !== undefined ? (s.x0 + s.x1) / 2 : s.x, s.y0 !== undefined ? (s.y0 + s.y1) / 2 : s.y], long = s => s.x0 !== undefined ? Math.hypot(s.x1 - s.x0, s.y1 - s.y0) : (s.r || s.h) * 2;
  /**
   * What became of the strokes of one picture in another of the same sight: the same, turned about the aim point, or
   * neither. {same, turned, angle, gone, fresh: strokes of the other that are new}.
   */
  function follow(a, b) {
    const taken = new Set(), same = [], left = [];
    for (const s of a.shapes) { const t = b.shapes.find(t => !taken.has(t) && near(s, t, 1.6)); if (t) { taken.add(t); same.push(s); } else left.push(s); }
    const other = b.shapes.filter(t => !taken.has(t)), strokes = left.filter(s => s.kind === 'line' && long(s) > 9), targets = other.filter(t => t.kind === 'line');
    const turn = (p, g) => [p[0] * Math.cos(g) - p[1] * Math.sin(g), p[0] * Math.sin(g) + p[1] * Math.cos(g)];
    const hit = (s, g, d) => { const m = turn(middle(s), g); return targets.some(t => { const n = middle(t); return Math.abs(m[0] - n[0]) < d && Math.abs(m[1] - n[1]) < d && Math.abs(long(s) - long(t)) < 5; }); };
    let best = 0, angle = 0;
    for (const [from, to, step, d] of [[-60, 60, 0.4, 3], [null, 0.5, 0.05, 1.6]]) { const c = from === null ? angle : 0, lo = from === null ? -0.5 : from; best = 0; let sum = 0, n = 0; for (let g = c + lo; g <= c + to; g += step) { const k = strokes.filter(s => hit(s, g * Math.PI / 180, d)).length; if (k > best) { best = k; sum = 0; n = 0; } if (k === best && k) { sum += g; n++; } } if (n) angle = sum / n; }
    const turned = best >= 5 && Math.abs(angle) > 0.5 ? left.filter(s => { const m = turn(middle(s), angle * Math.PI / 180); return other.some(t => { const n = middle(t); return Math.hypot(m[0] - n[0], m[1] - n[1]) < 4; }); }) : [];
    if (b.look) for (const s of left) if (!turned.includes(s)) { // joined or cut differently there: ask the picture itself
      const still = b.look(s, 0), round = turned.length ? b.look(s, angle * Math.PI / 180) : -1;
      if (round >= 0.75 && round > still + 0.1) turned.push(s); else if (still >= 0.75 && still > round + 0.1) same.push(s);
    }
    return { same, turned, angle: turned.length ? angle : 0, gone: left.filter(s => !turned.includes(s) && !same.includes(s)), fresh: other };
  }
  /**
   * Pictures of one sight at one zoom, the first the main one. Drops from it what no other picture has, but for the
   * coloured and the big, and says what the strokes do: m.fates = [{turned, angle, gone, fresh}] by picture.
   */
  function flip(s) { const t = { ...s }; if ('x0' in s) { t.x0 = -s.x1; t.x1 = -s.x0; if (s.kind === 'line' && s.y0 !== s.y1) { t.x0 = -s.x0; t.x1 = -s.x1; } } if ('x' in s) t.x = -s.x; return t; }
  function confirm(all) {
    const [m, ...others] = all; if (!others.length) return m;
    const seen = new Set(), fates = others.map(o => { const f = follow(m, o); f.same.concat(f.turned).forEach(s => seen.add(s)); return f; });
    const vivid = c => { const v = [1, 3, 5].map(i => parseInt(c.slice(i, i + 2), 16)); return Math.max(...v) - Math.min(...v) > 140; };
    const twin = s => m.shapes.some(t => seen.has(t) && t.kind === s.kind && near(s, flip(t), 1.6));
    const kept = m.shapes.filter(s => seen.has(s) || vivid(s.color) || twin(s)), n = {};
    for (const s of kept) { const c = s.id.replace(/\d+/, ''); n[c] = (n[c] || 0) + 1; s.id = c + n[c]; delete s.row; }
    const list = rows(kept); for (const row of list) for (const s of row.row) { s.row = row.id; delete s.small; }
    for (const f of fates) { for (const k of ['same', 'turned', 'gone']) f[k] = f[k].filter(s => kept.includes(s)); f.fresh = f.fresh.filter(s => vivid(s.color)); }
    const news = [];
    fates.forEach((f, k) => { f.fresh = f.fresh.map(s => { let t = news.find(t => near(s, t, 2)); if (!t) { t = { ...s, id: `N${news.length + 1}`, only: [] }; delete t.row; news.push(t); } t.only.push(k + 2); return t; }); });
    return { ...m, shapes: kept, rows: list, fates, news };
  }
  return { measure, apart, describe, follow, confirm, brief, middle, blank, INTERFACES };
})();
if (typeof module !== 'undefined') module.exports = Measure;
