// Compares a sight with every picture it was measured on and tells a chat what is wrong, figure by figure.
(function (root, make) {
  if (typeof module === 'object' && module.exports) module.exports = make(require('./core.js'), require('./measure.js')); else root.Judge = make(root.Sight, root.Measure);
})(typeof self !== 'undefined' ? self : this, function (S, M) {
  'use strict';

  function away(x, y, p) { // px from a point to the ink of a drawn figure, 0 inside
    if (p.k === 'line') { const dx = p.x1 - p.x0, dy = p.y1 - p.y0, l = dx * dx + dy * dy || 1, t = Math.max(0, Math.min(1, ((x - p.x0) * dx + (y - p.y0) * dy) / l)); return Math.max(0, Math.hypot(x - p.x0 - t * dx, y - p.y0 - t * dy) - p.w / 2); }
    if (p.k === 'box' || p.k === 'image') return Math.hypot(Math.max(p.x0 - x, 0, x - p.x1), Math.max(p.y0 - y, 0, y - p.y1));
    if (p.k === 'ring') { const r = Math.hypot(x - p.x, y - p.y), a = ((Math.atan2(x - p.x, p.y - y) * 180 / Math.PI - p.a0) % 360 + 360) % 360; return a <= p.a1 - p.a0 + 1 ? Math.max(0, Math.abs(r - p.r) - p.w / 2) : 99; }
    if (p.k === 'text') { const w = (p.room || p.s.length * p.h * 0.55) / 2, m = p.align === 'left' ? p.x + w : p.align === 'right' ? p.x - w : p.x; return Math.hypot(Math.max(Math.abs(x - m) - w, 0), Math.max(Math.abs(y - p.y) - p.h / 2, 0)); }
    let odd = false, best = 99; const q = p.points;
    for (let i = 0; i < q.length; i++) { const [x0, y0] = q[i], [x1, y1] = q[(i + 1) % q.length]; if (y0 > y !== y1 > y && x < x0 + (x1 - x0) * (y - y0) / (y1 - y0)) odd = !odd; best = Math.min(best, away(x, y, { k: 'line', x0, y0, x1, y1, w: 0 })); }
    return odd ? 0 : best;
  }
  function spots(p) { // points of the ink of a figure
    const out = [], many = (a, b, f) => { const n = Math.max(2, Math.min(40, Math.ceil(Math.hypot(a, b) / 3))); for (let i = 0; i < n; i++) out.push(f((i + 0.5) / n)); };
    if (p.k === 'line') many(p.x1 - p.x0, p.y1 - p.y0, t => [p.x0 + (p.x1 - p.x0) * t, p.y0 + (p.y1 - p.y0) * t]);
    else if (p.k === 'ring') many((p.a1 - p.a0) / 60 * p.r, 0, t => { const a = (p.a0 + (p.a1 - p.a0) * t) * Math.PI / 180; return [p.x + p.r * Math.sin(a), p.y - p.r * Math.cos(a)]; });
    else if (p.k === 'box') for (let i = 0; i < 25; i++) out.push([p.x0 + (p.x1 - p.x0) * (i % 5 + 0.5) / 5, p.y0 + (p.y1 - p.y0) * ((i / 5 | 0) + 0.5) / 5]);
    else if (p.k === 'poly') { const n = p.points.length; out.push([p.points.reduce((a, q) => a + q[0], 0) / n, p.points.reduce((a, q) => a + q[1], 0) / n]); }
    return out.filter(q => Math.abs(q[0]) < 950 && Math.abs(q[1]) < 536);
  }
  function strokeSpots(s) {
    if (s.kind === 'line') return spots({ k: 'line', ...s });
    if (s.kind === 'curve') return s.points;
    if (s.kind === 'circle') return spots({ k: 'ring', x: s.x, y: s.y, r: s.r, w: 1, a0: 0, a1: 360 });
    if (s.kind === 'box') return spots({ k: 'box', ...s });
    if (s.rects) return s.rects.filter(r => (r[2] - r[0]) * (r[3] - r[1]) > 1.5).map(r => [(r[0] + r[2]) / 2, (r[1] + r[3]) / 2]);
    return [M.middle(s)];
  }

  const spot = q => `x ${Math.round(q[0])}..${Math.round(q[2])}, y ${Math.round(q[1])}..${Math.round(q[3])}`;

  /** The figures of a sight at every picture of its job, to be compared by strict.py. */
  function request(pictures, built, groups) {
    return { groups: pictures.map((p, i) => { const f = (p.measured.fates || []).map(f => f.angle); return { hide: p.boxes, clean: !!p.clean, solo: true, inks: p.inks, pictures: p.envs.map((env, k) => ({ file: groups[i][k], turn: k ? f[k - 1] : 0, figures: built.spec.elements.flatMap((e, n) => S.scene({ ...built.spec, elements: [e] }, env).map(q => ({ ...q, e: n }))) })) }; }) };
  }

  /**
   * What is wrong with an answer. pictures: [{measured, states, clean}], built: result of Task.build, seen: what strict.py
   * found, by picture. Nothing is forgiven: every stroke too many and every stroke missing is named with its place.
   */
  function judge(pictures, built, seen) {
    const { where, from } = built, problems = [], scores = []; let at = 0;
    pictures.forEach((p, group) => {
      const m = p.measured, fates = m.fates || [], turned = new Map(), stayed = new Set(), count = fates.length + 1;
      for (const f of fates) if (f.turned.length) { for (const s of f.turned) turned.set(s.id, f); for (const s of f.same) if (!turned.has(s.id)) stayed.add(s.id); }
      const gone = [], still = new Map(), spun = new Map(), put = (map, k, s) => map.set(k, [...(map.get(k) || []), s]);
      for (const s of m.shapes) {
        const w = where.get(s.id); if (!w) { if (s.note && s.kind === 'circle') gone.push(s.id); continue; }
        if (w.how === 'ignored') { if (s.note || p.clean || fates.some(f => f.same.includes(s) || f.turned.includes(s))) gone.push(s.id); continue; }
        if (w.how === 'use') continue; // turns by itself as measured
        if (turned.has(s.id) && !w.turn) put(still, w.path, s);
        if (stayed.has(s.id) && !s.small && /roll/.test(String(w.turn))) put(spun, w.path, s);
      }
      if (gone.length) problems.push({ path: 'ignored', text: `these strokes belong to the sight, draw them: ${list(gone)}` });
      for (const [path, l] of still) { const f = turned.get(l[0].id); problems.push({ path, text: `${M.brief(l)} turned by ${f.angle.toFixed(0)} degrees in another picture, so it needs ${cause(p, fates.indexOf(f)) || '"turn"'}` }); }
      for (const [path, l] of spun) problems.push({ path, text: `${M.brief(l)} did not turn when the others did, so it must not have this "turn"` });

      for (const r of m.rows || []) if (r.along === 'y' && r.row.length > 5 && /growing|shrinking/.test(r.trend) && r.row.filter(s => (where.get(s.id) || {}).how === 'replaces').length * 2 < r.row.length) problems.push({ path: '', text: `${r.id} is a range scale: its gaps grow. Drawn as measured it is dead: give it as {"type":"scale","ids":"${r.id}","flight":..,"last":..}` });

      const extra = new Map(), missing = new Map(), texts = new Map(), name = k => `picture ${count > 1 ? k + 1 : group + 1}`;
      const known = [...m.shapes, ...(m.news || [])], touch = q => known.filter(s => { const [x, y] = M.middle(s), g = 5; return s.x0 !== undefined ? Math.min(s.x0, s.x1) < q[2] + g && Math.max(s.x0, s.x1) > q[0] - g && Math.min(s.y0, s.y1) < q[3] + g && Math.max(s.y0, s.y1) > q[1] - g && !(s.kind === 'box' && s.note) : Math.hypot(x - (q[0] + q[2]) / 2, y - (q[1] + q[3]) / 2) < 12; });
      for (let k = 0; k < count; k++, at++) {
        const r = seen[at]; scores.push(r);
        for (const e of r.extra) { const own = from[e.e], ids = touch(e.at).filter(s => !(k && fates[k - 1].turned.length && (where.get(s.id) || {}).turn)).filter(s => own < 0 || (where.get(s.id) || {}).path === `elements[${own}]` && where.get(s.id).how === 'use'); put(extra, from[e.e], `${name(k)}: ${spot(e.at)}${ids.length ? ` (${M.brief(ids.slice(0, 6))}: live, or shown only at times?)` : ''}`); }
        for (const t of r.texts) put(texts, from[t.e], t.like !== undefined ? `${name(k)}: at ${spot(t.real)} other letters are written in this state, read them in the picture` : t.real ? `${name(k)}: it spans ${spot(t.drawn)}, the writing there ${spot(t.real)}${[...built.whose.values()].some(s => s.path === `elements[${from[t.e]}]`) ? ' (other digits stand there: its "last" is wrong)' : alike(t, known)}` : `${name(k)}: nothing is written at ${spot(t.drawn)}`);
        for (const q of r.missing) { const ids = k ? [] : touch(q.at), more = !k && beyond(q.at, built.whose); put(missing, k, `${spot(q.at)} ${q.color}${more || ids.length ? ` (${more || M.brief(ids.slice(0, 8))})` : ''}`); }
      }
      for (const [i, l] of extra) problems.push({ path: i < 0 ? 'fixed strokes' : `elements[${i}]`, text: `draws where the pictures have nothing. ${cut(l)}` });
      for (const [i, l] of texts) problems.push({ path: `elements[${i}]`, text: `the writing does not match the picture in place or size. ${cut(l)}` });
      for (const [k, l] of missing) problems.push({ path: '', text: `${name(k)}${p.states ? ` (${Object.entries(p.states[k] || {}).map(([a, b]) => `${a} ${b}`).join(', ')})` : ''} has strokes that the sight does not draw then: ${cut(l, 12)}` });
    });
    return { problems, scores };
  }
  /** Values the sight must show, that change nothing in it: digits copied from the picture look right and are dead. */
  /** Measured signs at a place, as " (there stands W3)". */
  function there(at, shapes) {
    const l = at ? shapes.filter(s => !s.small && !(s.kind === 'box' && s.note)).map(s => [Math.hypot(M.middle(s)[0] - at[0], M.middle(s)[1] - at[1]), s]).filter(q => q[0] < 14).sort((a, b) => a[0] - b[0]).slice(0, 3).map(q => q[1]) : [];
    return l.length ? ` (there stands ${M.brief(l)})` : '';
  }
  function dead(spec, envs, shows, shapes = []) {
    const places = Array.isArray(shows) ? {} : shows; shows = Array.isArray(shows) ? shows : Object.keys(shows);
    const other = { range: 1730, target_range: 1730, round: 'HEAT', turret: 97, roll: 17, hull_roll: -21, hull_pitch: 13, heading: 123, elevation: 9, gun_elevation: 11, ammo: 7, reload: 0.3, hull_speed: 41, laser_bearing: -80 };
    const elsewhere = [], still = shows.filter(n => !envs.filter(env => {
      const was = env.data[n], now = n in other ? other[n] : typeof was === 'boolean' ? !was : (+was || 0) + 1, data = { ...env.data, [n]: now };
      if (n === 'round') { data.round_local = 'HEAT'; data.round_name = 'HEAT Shell'; }
      const see = d => S.scene(spec, { ...env, data: d }).map(p => JSON.stringify(p)), a = see(env.data), b = see(data), moved = [...a.filter(p => !b.includes(p)), ...b.filter(p => !a.includes(p))].map(p => JSON.parse(p));
      if (places[n] && moved.length) { // it must change where the sight shows it, and nowhere else
        const at = moved.map(p => { const v = p.points || (p.x0 !== undefined ? [[p.x0, p.y0], [p.x1, p.y1]] : [[p.x, p.y]]), m = k => (Math.min(...v.map(q => q[k])) + Math.max(...v.map(q => q[k]))) / 2; return [m(0), m(1)]; }), wrong = at.find(q => Math.hypot(q[0] - places[n][0], q[1] - places[n][1]) > 45);
        if (wrong && !elsewhere.some(q => q.n === n)) elsewhere.push({ n, text: `"${n}" is shown at about ${places[n].join(',')}, but the sight changes with it at ${wrong.map(v => Math.round(v)).join(',')}: make live what stands at the first place${there(places[n], shapes)}, and not the other` });
      }
      return moved.length;
    }).length);
    return [...elsewhere.map(q => ({ path: '', text: q.text })), ...still.map(n => ({ path: '', text: `nothing in the sight changes with "${n}", yet the sight shows it. What shows it is copied from the picture and dead: make it live${places[n] ? `, it is at about ${places[n].join(',')}${there(places[n], shapes)}` : ''}` }))];
  }
  /** A stroke past the end of a scale: it goes on, and how far. */
  function beyond([x0, y0, x1, y1], scales) {
    for (const s of scales.values()) { const y = (y0 + y1) / 2, n = Math.round((y - s.end) / s.gap); if (x0 > s.x0 - 6 && x1 < s.x1 + 6 && n > 0 && n < 6) return `the scale ${s.row || s.path} goes on up to here: its "last" is ${s.last + n * s.step}`; }
    return '';
  }
  /** The measured text of the same proportions, when the one here is not. */
  function alike(t, shapes) {
    const form = q => Math.log((q[2] - q[0]) / (q[3] - q[1])), a = form(t.drawn); if (Math.abs(a - form(t.real)) < 0.35) return '';
    if (Math.abs(t.drawn[0] + t.drawn[2] - t.real[0] - t.real[2]) < 8 && Math.abs(t.drawn[1] - t.real[1]) + Math.abs(t.drawn[3] - t.real[3]) < 5 && t.real[2] - t.real[0] > 14) return ` (the word there is ${t.real[2] - t.real[0] < t.drawn[2] - t.drawn[0] ? 'shorter' : 'longer'}: it says something else in this state)`;
    const mid = [(t.real[0] + t.real[2]) / 2, (t.real[1] + t.real[3]) / 2], near = shapes.filter(s => s.kind === 'mark' && !s.small && Math.hypot(M.middle(s)[0] - mid[0], M.middle(s)[1] - mid[1]) < 150).map(s => [Math.abs(form([s.x0, s.y0, s.x1, s.y1]) - a), s]).sort((p, q) => p[0] - q[0])[0];
    return near && near[0] < 0.25 ? ` (is it not ${near[1].id}?)` : '';
  }
  const cut = (l, n = 6) => l.slice(0, n).join('; ') + (l.length > n ? `; and ${l.length - n} more` : '');

  /** What the pictures tell of every stroke: Map id -> {turn} for the sure ones, by its row or its neighbours for the rest. */
  function facts(pictures) {
    const out = new Map();
    for (const p of pictures) {
      const m = p.measured, k = (m.fates || []).findIndex(f => f.turned.length); if (!m.fates) { if (p.clean) for (const s of m.shapes) out.set(s.id, s.turns ? { turn: s.turns } : { free: true }); continue; }
      const text = k < 0 ? '' : cause(p, k), turn = text ? JSON.parse(`{${text}}`).turn : undefined, f = m.fates[k];
      const known = f && turn ? [...f.turned.map(s => [s, turn]), ...f.same.filter(s => !f.turned.includes(s)).map(s => [s, undefined])] : [];
      for (const s of m.shapes) {
        if (s.turns) { out.set(s.id, { turn: s.turns }); continue; }
        const own = known.find(q => q[0] === s), votes = own ? [own] : s.row && known.some(q => q[0].row === s.row) ? known.filter(q => q[0].row === s.row) : [...known].sort((a, b) => gap(a[0], s) - gap(b[0], s)).slice(0, 3);
        out.set(s.id, { ...(s.note ? { free: true } : {}), turn: !s.note && votes.filter(v => v[1]).length * 2 > votes.length ? turn : undefined });
      }
      const held = m.shapes.filter(s => m.fates.some(f => f.same.includes(s))).flatMap(s => s.kind === 'mark' ? s.rects.map(r => ({ k: 'box', x0: r[0], y0: r[1], x1: r[2], y1: r[3] })) : s.kind === 'line' ? [{ k: 'line', ...s }] : s.kind === 'box' && !s.note ? [{ k: 'box', ...s }] : []);
      m.news = (m.news || []).filter(s => { const q = strokeSpots(s); return q.filter(([x, y]) => held.some(h => away(x, y, h) < 2.5)).length < q.length * 0.7; }); // the same strokes, only joined differently
      for (const f of m.fates) f.fresh = f.fresh.filter(s => m.news.includes(s));
      for (const s of m.news) out.set(s.id, { only: s.only });
    }
    return out;
  }
  const gap = (a, b) => { const [x, y] = M.middle(a), [u, v] = M.middle(b); return Math.hypot(x - u, y - v); };
  const list = ids => M.brief(ids.map(id => ({ id })));
  /** The number whose change between the pictures is the turn, as a ready field. */
  function cause(p, k) {
    if (!p.states || k < 0) return '';
    const a = p.states[0] || {}, b = p.states[k + 1] || {}, g = p.measured.fates[k].angle;
    for (const n of ['roll', 'hull_roll', 'turret', 'gun_elevation', 'heading', 'elevation']) if (typeof a[n] === 'number' && typeof b[n] === 'number') { const d = b[n] - a[n]; if (Math.abs(d) > 1 && Math.abs(Math.abs(d) - Math.abs(g)) < 1.5) return `"turn": {"by": "${d * g < 0 ? '-' : ''}${n}"}`; }
    return '';
  }
  return { judge, request, dead, there, cause, facts };
});
