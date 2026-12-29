// What the editor says to a chat and how it reads the answer. No picture reading is asked of the chat beyond meaning:
// strokes are measured beforehand and go by their numbers.
'use strict';
const Task = (() => {
  const S = typeof Sight !== 'undefined' ? Sight : require('./core.js'), M = typeof Measure !== 'undefined' ? Measure : require('./measure.js');

  function language(recipes) {
    const list = o => Object.entries(o).filter(([, v]) => v[1]).map(([k, v]) => `- ${v[1].startsWith(k + '(') ? v[1] : `${k}: ${v[1]}`}`).join('\n');
    const plain = o => Object.entries(o).filter(([, v]) => !v[1]).map(([k]) => k).join(', ');
    return `## The format

One JSON object:
{
  "name": {"en": "1G42 day sight", "ru": "1Г42, дневной"},
  "crew": "gunner",            // or "commander", "station" (a remote weapon station)
  "zoom": [3.6, 12],            // every magnification, small to large. Wide view is step 1
  "smooth_zoom": false,         // true: the wheel zooms smoothly between the first and the last
  "grows": false,               // true: the reticle gets bigger with the zoom (optical sights); false: it keeps its size (electronic)
  "picture": "round",           // "round" eyepiece, "rounded" screen, "full", or width/height with black sides, e.g. 1.333
  "color": "#000000",           // default colour of everything
  "elements": [ ... ],
  "ignored": "L7 T3-T9"         // measured strokes that are not part of the sight
}

Coordinates: pixels of a 1080 px high screen, [0, 0] is the aim point, x to the right, y DOWN (above the centre is negative).
Any number may be a formula in quotes: "10+drop(r)", "round=='HE' ? 5 : 0". Operators: + - * / % < > <= >= == != and or not ? :

Figures ("type"):
- use: {"ids": "L1-L12 C1 A1 T3"} takes measured strokes, letters and symbols exactly as they are. Use it for EVERYTHING that never moves or changes.
- scale: a measured range scale made live: the mod puts every mark where this round really falls. {"ids": "R1", "flight": "HEAT", "last": 3000}
  ids: the row. flight: whose scale it is, by its caption: "AP", "HEAT", "HE", "mg" for the machine gun, or "gun" for whatever is loaded.
  last: metres at the mark furthest from the zero line. Digits on scales are hundreds of metres: 30 at the furthest mark means 3000; the furthest mark may stand past the last digit, then count on.
  The rest is worked out: the step, the digits beside it, the short marks that run together. Give "minor": metres between short marks if they run together and are not a tenth of the long ones.
  Works with when, color, turn (found by itself when several pictures were compared). Even gaps mean it is no range scale.
- line: from [x, y], to [x, y]
- path: points [[x, y], ...], closed true/false, fill true/false (a chevron is a path of 3 points)
- box: box [x0, y0, x1, y1], filled; "fill": false for the outline
- circle: at [x, y], r, fill true/false, arc [from, to] in degrees clockwise from the top. With ry it is an ellipse: r across, ry up
- text: at [x, y] is the middle, size is the height, text. Where a text was measured do not give at and size but "fit": "T4": place and size are then taken from T4 exactly.
  Live values stand in braces, with an optional number format: "{range:0000}" -> 0850, "{zoom:0.0}x" -> 3.6x, "{ready ? 'READY' : ''}"

Fields every figure may have:
- color "#RRGGBB", width (of strokes, px), opacity 0..1
- when: a condition, the figure is drawn only while it is true: "ready", "round=='AP' and range>500"
- steps: [1] draws it only at the first zoom step, [2] only at the second. Without it: at every step, and what stands for strokes measured at one step only (a.., b..) at that step
- place: "reticle" (default: on the aim point, grows with the zoom if "grows"), "screen" (fixed on the screen: displays, lamps, tapes), "target" (on the locked target), "lead" (where to aim at it), "gaze"
- repeat: {"r": [200, 4000, 100]} draws a copy for r = 200, 300 ... 4000; or {"s": {"in": ["N", "E", "S", "W"]}}; or, for the marks of a range scale, {"r": {"ranges": "HEAT", "every": [500, 100], "last": 3000, "show": 0}}: long marks every 500 m ("show": 0) and short ones every 100 m ("show": 1), while the scale itself picks finer or coarser ranges when another gun, zoom or place of the sight needs them
- let: {"x": "lead(v, 1000)"} a value to use in this figure's formulas
- mirror: "x" adds a copy left-right, "y" up-down, "xy" all four corners
- turn: {"by": "-turret", "about": [0, 0]} turns the figure clockwise by degrees. On a measured figure use {"with": "-turret", "about": [x, y]} instead: it stands as measured at what the instrument showed in the picture and turns on from there; without "about" it turns about its own middle. Turret against the hull: {"type": "use", "ids": "T5", "turn": {"with": "-turret"}}
- move: ["0", "-drop(range)"] shifts the figure by these px. Works on "use" as well: measured strokes can slide with a value
- clip: {"box": [x0, y0, x1, y1]} or {"circle": [x, y, r]} or {"ellipse": [x, y, rx, ry]} or a list of them: only what is inside shows. The window itself does not turn or move
- replaces: "L4-L9 T1-T3" the measured strokes this moving figure stands for

Values:
${list(S.DATA)}
- also ${plain(S.DATA)}
A figure whose number is missing (no range set, no target) is not drawn: use or(range, 0) when it must stay.

Functions. The mod works them out from the real flight of the round in the gun, the zoom and the scene, so scales are always right:
${list(S.FUNCS)}
- also ${plain(S.FUNCS)}

## Recipes for everything that moves. Copy one and change its numbers

${recipes.map(r => `${r.title}:\n${r.elements.map(e => JSON.stringify(e)).join('\n')}`).join('\n\n')}
`;
  }

  const seenIn = (p, l) => l.map(s => `  ${s.id} ${s.kind === 'box' ? 'filled box' : s.kind === 'mark' ? 'letter or symbol' : s.kind} ${s.x0 !== undefined ? `${s.x0},${s.y0} .. ${s.x1},${s.y1}` : `at ${s.x},${s.y}`} ${s.color}: only in picture ${s.only.join(' and ')}`).join('\n');
  /** What else is known of the pictures: what the instruments showed and what the strokes did from one to the next. */
  function story(p) {
    const words = s => s ? Object.entries(s).map(([k, v]) => `${k} ${v}`).join(', ') : 'not given', f = p.measured.fates;
    let t = p.states ? `\n### What the instruments showed\n\nPicture 1, the measured one: ${words(p.states[0])}\n` : '';
    if (f) f.forEach((q, i) => {
      t += `\nPicture ${i + 2}, the same sight at another moment${p.states ? `: ${words(p.states[i + 1])}` : ''}\n`;
      if (q.turned.length) t += `  TURNED by ${q.angle.toFixed(1)} degrees about [0, 0] (minus: counterclockwise)${p.why && p.why[i] ? `, so each of them needs ${p.why[i]}` : ''}: ${M.brief(q.turned)}\n`;
      t += `  stayed: ${M.brief(q.same)}\n`;
      if (q.gone.length) t += `  not found there: ${M.brief(q.gone)}\n`;
      if (q.fresh.length) t += `  new there: ${M.brief(q.fresh)}\n`;
    });
    if ((p.measured.news || []).length) t += `\nNot in picture 1, so they show only at times. Give each a "use" with its "when", make it live, or ignore it. A sign that stands at another angle in every picture (N.. here, W.. or T.. there) is one figure that turns: draw it once as a path with "turn" and put all its numbers into "replaces":\n${seenIn(p, p.measured.news)}\n`;
    return t;
  }

  /** pictures: [{measured, zoom, step}]; note: the user's words. */
  function task(recipes, pictures, note = '') {
    const zooms = pictures.map(p => p.zoom).filter(Boolean);
    return `You turn a screenshot of a gun sight into a JSON file for a Minecraft mod that draws it live. You do NOT measure anything: a program has already measured every stroke and numbered it (list at the end). Your job is to decide what each stroke IS: a fixed line, a mark of a range scale, a lead mark, a number on a display.

How to work:
1. Go through the measured list and the picture (if you can see it) and sort the strokes into groups.
2. Strokes that never move: one or a few "use" figures with their numbers.
3. Everything that depends on the round, the range, the target, the zoom or the turret must be LIVE: copy the nearest recipe, set its position from the measured numbers, and put the numbers of the strokes it stands for into "replaces". Never copy the positions of range marks as fixed lines: drop(r) places them.
   Signs of a range scale: a row of short level strokes one above another with growing gaps and numbers like 2 4 6 8 or 10 20 30 (hundreds of metres) beside them. Signs of a lead scale: like marks left and right of the centre with numbers. Signs of a rangefinder scale: a long line with a row of small steps above it and numbers falling 30 28 26 ...
4. Every number or word on a display that can change is a "text" with a value in braces.
5. Strokes of the scene behind the sight, of the game's own interface, and noise go into "ignored".
6. ${pictures.every(p => p.measured.fates || p.clean) ? 'All measured strokes belong to the sight. What you do NOT name is drawn exactly as measured, with the turn that was found. So do not list fixed strokes at all: name only what is live, what shows at times, and what is not part of the sight.' : 'Every measured number, small spots aside, must end up in exactly one place: "ids", "fit", "replaces" or "ignored".'}

Answer with ONE JSON object in a code block, complete, no comments inside, no "..." shortcuts.

${language(recipes)}
${pictures.map((p, i) => `## Measured strokes${pictures.length > 1 ? ` of picture ${i + 1}` : ''}${p.zoom ? ` (magnification ${p.zoom}, zoom step ${p.step || i + 1}${p.zooms ? `; the same strokes are seen at every magnification: "zoom": [${p.zooms.join(', ')}], "grows": false` : ''})` : ''}

${M.describe(p.measured)}
${story(p)}
`).join('\n')}${zooms.length ? '' : '\nThe magnification is not known: choose what the real sight has, or [4, 12].\n'}${note ? `\n## What the user says\n\n${note}\n` : ''}
Now write the JSON.`;
  }

  /** The JSON out of whatever a chat wrote around it, small slips mended. */
  function extract(answer) {
    let text = (/```(?:json5?|javascript|js)?\s*([\s\S]*?)```/.exec(answer) || [])[1] || answer;
    const blocks = [...answer.matchAll(/```(?:json5?|javascript|js)?\s*([\s\S]*?)```/g)].map(m => m[1]).filter(t => t.includes('{'));
    if (blocks.length > 1) text = blocks.sort((a, b) => b.length - a.length)[0];
    const a = text.indexOf('{'), b = text.lastIndexOf('}');
    if (a < 0) throw new Error('there is no JSON in the answer');
    text = text.slice(a, b > a ? b + 1 : undefined);
    try { return JSON.parse(text); } catch (first) {
      const mended = outside(text.replace(/[\u201c\u201d]/g, '"').replace(/\u00a0/g, ' '), t => t.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '').replace(/,(\s*[}\]])/g, '$1').replace(/([{,]\s*)([A-Za-z_]\w*)(\s*:)/g, '$1"$2"$3').replace(/([\[,:]\s*)\+(\d)/g, '$1$2'));
      try { return JSON.parse(mended); } catch (_) { /* perhaps a bracket */ }
      try { return JSON.parse(balance(mended)); } catch (e) {
        const at = +(/position (\d+)/.exec(e.message) || [])[1];
        throw new Error(`the JSON is broken${Number.isNaN(at) ? '' : ` near: ${mended.slice(Math.max(0, at - 60), at)} >>> ${mended.slice(at, at + 40)}`} (${e.message}). Was the answer cut off?`);
      }
    }
  }
  /** Brackets forgotten or doubled: closed where the next one shows it, dropped where nothing is open. */
  function balance(text) {
    const open = [], close = { '{': '}', '[': ']' };
    let out = '', quoted = false;
    for (let i = 0; i < text.length; i++) {
      const c = text[i];
      if (quoted) { out += c; if (c === '\\') out += text[++i] ?? ''; else if (c === '"') quoted = false; continue; }
      if (c === '"') quoted = true;
      if (close[c]) open.push(close[c]);
      if (c === '}' || c === ']') { if (!open.includes(c)) continue; while (open.at(-1) !== c) out += open.pop(); open.pop(); }
      out += c;
    }
    return (out + open.reverse().join('')).replace(/,(\s*[}\]])/g, '$1');
  }
  function outside(text, f) { // quoted strings stay as they are
    const kept = [];
    const t = f(text.replace(/"(?:[^"\\\n]|\\.)*"/g, s => { kept.push(s); return `"\u0001${kept.length - 1}\u0001"`; }));
    return t.replace(/"\u0001(\d+)\u0001"/g, (_, i) => kept[i]);
  }

  /** "L1-L4, bT2" as single numbers. */
  function ids(list) {
    const out = [];
    for (const m of String(Array.isArray(list) ? list.join(' ') : list || '').matchAll(/([a-z]?)([A-Z])(\d+)(?:\s*(?:-|\.\.|\u2013)\s*[a-z]?[A-Z]?(\d+))?/g))
      for (let i = +m[3]; i <= +(m[4] || m[3]) && out.length < 5000; i++) out.push(m[1] + m[2] + i);
    return out;
  }

  /**
   * A chat's answer made into a sight for the mod: "use" and "fit" become figures with measured numbers, the
   * bookkeeping fields go. {spec, problems: [{path, text}], loose: numbers nobody accounted for}.
   */
  /** zooms: every magnification the same strokes are seen at; they are true at the last. */
  function build(answer, shapes, facts, states = [], zooms) {
    if (Array.isArray(answer.elements)) answer = settle(answer, shapes);
    const problems = [], say = (path, text) => problems.push({ path, text }), by = new Map(shapes.map(s => [s.id, s])), seen = new Map(), where = new Map();
    let turnOf; const by_id = id => by.get(id);
    const take = (list, path, how) => ids(list).map(id => {
      if (!by.has(id)) { if (how !== 'ignored') say(path, `there is no measured stroke ${id}`); return null; }
      seen.set(id, how); where.set(id, { how, path: path.replace(/\..*/, ''), turn: turnOf }); return by.get(id);
    }).filter(Boolean);
    const spec = { ...answer, elements: [] };
    if (typeof spec.zoom === 'number') spec.zoom = [spec.zoom];
    if (zooms) { spec.zoom = Object.assign([...zooms], { true: zooms.length }); spec.grows = false; }
    // what the pictures agree on is the sight's, whatever the answer says
    if (typeof spec.ignored === 'string' || Array.isArray(spec.ignored)) take(ids(spec.ignored).filter(id => !facts || !facts.has(id) || facts.get(id).only), 'ignored', 'ignored');
    delete spec.ignored;
    const main = spec.color;
    if (!Array.isArray(answer.elements)) { say('elements', 'must be a list of figures [...]'); return { spec, problems, loose: [], from: [], where }; }
    const from = [], flights = {}, whose = new Map(), fitted = new Set(), back = []; // back: plates, under everything
    const add = (e, i) => { spec.elements.push(e); from.push(i); };
    // scales first: they know which digits and short marks are theirs, whatever else names them
    const scale = e => e && e.type === 'scale', turns = answer.elements.map((e, i) => [e, i]);
    [...turns.filter(q => scale(q[0])), ...turns.filter(q => !scale(q[0]))].forEach(([given, i]) => {
      if (!given || typeof given !== 'object') return add(given, i);
      if (given.type === 'none') return;
      const e = { ...given }, p = `elements[${i}]`;
      turnOf = e.turn && JSON.stringify(e.turn);
      if (e.type === 'scale') delete e.replaces; // it finds its own; captions under it stay
      if (e.replaces !== undefined) { take(e.replaces, `${p}.replaces`, 'replaces'); delete e.replaces; }
      delete e.note;
      if (e.type === 'text' && typeof e.text === 'string') e.text = e.text.replace(/:(0\d)d\}/g, ':$1}').replace(/:(0\d{2,})\}/g, (_, d) => `:${'0'.repeat(d.length)}}`);
      if (e.type === 'text' && e.fit !== undefined) { delete e.at; delete e.size; }
      if (facts && typeof e.when === 'string') { // a condition must hold in the pictures that show the strokes, and in no other
        const l = [...new Set([...ids(e.ids), ...ids(given.fit), ...ids(given.replaces)])].filter(id => facts.has(id) && by.has(id)), all = states[Math.max(0, (l[0] || 'A').charCodeAt(0) - 97)] || [];
        const holds = all.map(state => { try { return S.scene({ zoom: [1], elements: [{ type: 'box', box: [0, 0, 9, 9], place: 'screen', when: e.when }] }, { ...S.sample(state, state.round || 'AP'), step: 1, zoom: 1 }).length > 0; } catch (_) { return null; } });
        const wrong = new Map(); for (const id of l) holds.forEach((h, k) => { const shown = !facts.get(id).only || facts.get(id).only.includes(k + 1); if (h !== null && h !== shown) { const t = `picture ${k + 1} ${shown ? 'shows' : 'does not show'}`; wrong.set(t, [...(wrong.get(t) || []), by.get(id)]); } });
        let unknown = []; try { unknown = [...new Set(S.compile(e.when).names)].filter(n => S.DATA[n] && !(n in (all[0] || {}))); } catch (_) { /* named elsewhere */ }
        if (all.length > 1) for (const [t, q] of wrong) say(`${p}.when`, `${t} ${M.brief(q)}, but there "${e.when}" is ${t.includes('not') ? 'true' : 'false'}${t.includes('not') ? '' : q.every(s => !facts.get(s.id).only) ? '. These strokes are in every picture: take "when" away' : ''}${unknown.length ? `. The pictures do not tell ${unknown.join(', ')}: do not use it here` : ''}`);
      }
      const steps = new Set([...ids(e.ids), ...ids(given.fit), ...ids(given.replaces)].map(id => id[0] >= 'a' ? id.charCodeAt(0) - 96 : 0));
      if (e.steps === undefined && steps.size === 1 && !steps.has(0)) e.steps = [...steps]; // strokes of one zoom step show at that step
      if (e.turn && e.turn.with !== undefined) { // counted from what the instrument showed in the picture
        const { with: by, ...turn } = e.turn, l = ids(e.ids || given.replaces).map(id => by_id(id)).filter(Boolean), state = (states[Math.max(0, (l[0] ? l[0].id.charCodeAt(0) : 0) - 97)] || [])[0] || {};
        let zero = NaN; try { zero = S.scene({ zoom: [1], elements: [{ type: 'box', box: [0, 0, `(${by})+1000`, 1], place: 'screen' }] }, { ...S.sample(state, state.round || 'AP'), step: 1, zoom: 1 })[0].x1 - 1000; } catch (_) { say(`${p}.turn.with`, 'must be a formula with one value, like "-turret"'); }
        if (Number.isFinite(zero)) turn.by = zero ? `(${by})${zero > 0 ? '-' : '+'}${Math.abs(+zero.toFixed(2))}` : by;
        if (!turn.about && l.length) turn.about = [(Math.min(...l.map(left)) + Math.max(...l.map(right))) / 2, (Math.min(...l.map(top)) + Math.max(...l.map(bottom))) / 2];
        e.turn = turn; turnOf = JSON.stringify(turn);
      }
      if (e.type === 'text' && /\n/.test(e.text || '')) say(`${p}.text`, 'a text is one line: make a figure for every line');
      if (e.type === 'text' && e.fit !== undefined) {
        const g = take(e.fit, `${p}.fit`, 'fit'); delete e.fit; if (g.length) fitted.add(e);
        if (g.length) {
          const x0 = Math.min(...g.map(left)), x1 = Math.max(...g.map(right)), y0 = Math.min(...g.map(top)), y1 = Math.max(...g.map(bottom));
          // capitals of the game's font are 7 of its 9 px line
          e.at = e.align === 'left' ? [x0, (y0 + y1) / 2] : e.align === 'right' ? [x1, (y0 + y1) / 2] : [(x0 + x1) / 2, (y0 + y1) / 2]; e.size = Math.round((y1 - y0) * 9 / 7 * 10) / 10;
          if (!e.color && !main) e.color = g[0].color; else if (!e.color && g[0].color !== main) e.color = g[0].color;
        }
      }
      if (e.type === 'scale') { ladder(e, (() => { const g = take(e.ids, `${p}.ids`, 'replaces'), f = facts && g.filter(s => facts.get(s.id) && facts.get(s.id).turn); if (f && f.length * 2 > g.length) { e.turn = facts.get(f[0].id).turn; turnOf = JSON.stringify(e.turn); for (const s of g) where.get(s.id).turn = turnOf; } return g; })(), p, f => add(f, i), say, by, flights, whose, spec.zoom, l => { take(l.map(s => s.id), p, 'replaces'); for (const s of l) where.get(s.id).scale = true; }, shapes.filter(s => !seen.has(s.id)), shapes); return; }
      if (e.type !== 'use') return add(e, i);
      const named = ids(e.ids), own = named.filter(id => !((where.get(id) || {}).scale)); if (named.length && !own.length) return;
      e.ids = own.join(' ');
      const by_turn = new Map();
      for (const id of facts && !e.move ? ids(e.ids) : []) { const f = facts.get(id); if (f && !f.only) { const t = JSON.stringify(f.free ? e.turn : f.turn) || ''; by_turn.set(t, [...(by_turn.get(t) || []), id]); } }
      if (by_turn.size && !(by_turn.size === 1 && by_turn.has(JSON.stringify(e.turn) || ''))) {
        const told = [...by_turn.values()].flat(), rest = ids(e.ids).filter(id => !told.includes(id));
        for (const [t, l] of by_turn) { const { turn, ...plain } = e; turnOf = t || undefined; trace({ ...plain, ids: l, ...(t ? { turn: JSON.parse(t) } : {}) }, i, p); }
        turnOf = e.turn && JSON.stringify(e.turn); if (rest.length) trace({ ...e, ids: rest }, i, p);
        return;
      }
      trace(e, i, p);
    });
    // what the pictures agree on and the answer leaves out is drawn as measured
    if (facts) {
      const own = spec.elements.splice(0), at = from.splice(0);
      // measured letters under a live text are what it stands for
      const texts = own.filter(e => e.type === 'text' && !fitted.has(e) && e.at && e.at.every(v => typeof v === 'number') && typeof e.size === 'number' && !e.repeat);
      const under = s => { const [x, y] = [(left(s) + right(s)) / 2, (top(s) + bottom(s)) / 2]; return s.kind !== 'box' && right(s) - left(s) < 60 && texts.some(e => (e.color || main) === s.color && Math.abs(y - e.at[1]) < e.size * 0.6 && Math.abs(x - e.at[0]) < e.size * 1.7); };
      shapes.filter(s => !seen.has(s.id) && under(s)).forEach(s => { seen.set(s.id, 'replaces'); where.set(s.id, { how: 'replaces', path: 'text' }); });
      const rest = shapes.filter(s => !seen.has(s.id) && facts.has(s.id) && !facts.get(s.id).only && !(s.note && s.kind === 'circle' && !s.fill)).sort((a, b) => (b.kind === 'box') - (a.kind === 'box')), groups = new Map();
      const many = shapes.some(s => s.id[0] >= 'a'); // numbers of several zoom steps begin with a, b..
      for (const s of rest) { const t = JSON.stringify([facts.get(s.id).turn, many ? s.id.charCodeAt(0) - 96 : 0]); groups.set(t, [...(groups.get(t) || []), s.id]); }
      for (const [t, l] of groups) { const [turn, step] = JSON.parse(t); turnOf = turn ? JSON.stringify(turn) : undefined; trace({ type: 'use', ids: l, ...(turn ? { turn } : {}), ...(step ? { steps: [step] } : {}) }, -1, 'the rest'); }
      if (Array.isArray(spec.zoom)) funnel(spec);
      spec.elements.push(...own); from.push(...at); // live figures lie over the fixed ones
    }
    function behind(s) { back.push({ e: spec.elements.pop(), i: from.pop(), at: shapes.indexOf(s) }); }
    function trace(e, i, p) {
      const g = take(e.ids, `${p}.ids`, 'use'); if (!g.length) say(`${p}.ids`, 'names no measured stroke');
      const rest = { ...e }; delete rest.ids; delete rest.type;
      for (const k of Object.keys(rest)) if (!['color', 'width', 'opacity', 'when', 'steps', 'drawn_at', 'place', 'mirror', 'turn', 'move', 'clip', 'let', 'scale'].includes(k)) { say(`${p}.${k}`, `"use" has no such field${S.near(k, ['ids', 'color', 'when', 'steps', 'place'])}`); delete rest[k]; }
      for (const c of new Set(g.map(s => s.color))) {
        const color = e.color || (c === main ? undefined : c), own = g.filter(s => s.color === c), put = f => add({ ...f, ...rest, ...(color ? { color } : {}) }, i);
        const lines = own.filter(s => s.kind === 'line').map(s => [s.x0, s.y0, s.x1, s.y1, e.width || s.w]);
        const boxes = own.filter(s => s.kind === 'mark').flatMap(s => s.rects);
        if (boxes.length) put({ type: 'boxes', boxes });
        if (lines.length) put({ type: 'lines', lines });
        for (const s of own) {
          if (s.kind === 'box') { put({ type: 'box', box: [s.x0, s.y0, s.x1, s.y1] }); if (!rest.when && Math.min(s.x1 - s.x0, s.y1 - s.y0) > 26) behind(s); }
          if (s.kind === 'curve') put({ type: 'path', points: s.points, width: e.width || s.w });
          if (s.kind === 'circle') put({ type: 'circle', at: [s.x, s.y], r: s.r, ...(s.ry ? { ry: s.ry } : {}), ...(s.fill ? { fill: true } : { width: s.w }), ...(s.clip && !rest.clip ? { clip: s.clip } : {}) }), s.fill && !rest.when && behind(s);
          if (s.kind === 'angle') put({ type: 'path', points: [[s.x - s.half, s.y + (s.up ? s.h : -s.h)], [s.x, s.y], [s.x + s.half, s.y + (s.up ? s.h : -s.h)]], width: e.width || s.w || 2 });
        }
      }
    }

    back.sort((a, b) => a.at - b.at); spec.elements.unshift(...back.map(q => q.e)); from.unshift(...back.map(q => q.i));
    for (const b of S.check(spec)) { const m = /^elements\[(\d+)\](.*)$/.exec(b.path); say(m ? `elements[${from[+m[1]]}]${m[2]}` : b.path, b.text); }
    const inRow = new Set(); // strokes of scales and long strokes matter, crumbs of the scene do not
    for (const s of shapes) if (!s.small && (s.row || s.kind !== 'line' || Math.hypot(s.x1 - s.x0, s.y1 - s.y0) > 25)) inRow.add(s.id);
    return { spec, problems: once(problems), loose: shapes.filter(s => !seen.has(s.id) && inRow.has(s.id)).map(s => s.id), from, flights, whose, where };
  }
  /** A sight as text, a figure per line. */
  function file(spec) {
    const { elements, ...head } = spec;
    return `{\n${Object.entries(head).map(([k, v]) => `  ${JSON.stringify(k)}: ${JSON.stringify(v)},\n`).join('')}  "elements": [\n${elements.map(e => '    ' + JSON.stringify(e)).join(',\n')}\n  ]\n}\n`;
  }
  /** Falls of the scales against each other: a sabot falls least, a machine gun bullet most. */
  function order(flights, whose = new Map()) {
    const at = k => flights[k] && flights[k].drops[9], names = { AP: 'the AP round', HEAT: 'the HEAT round', HE: 'the HE round', mg: 'the machine gun' }, out = [];
    for (const [a, b] of [['AP', 'HEAT'], ['AP', 'HE'], ['HEAT', 'mg'], ['AP', 'mg']]) if (at(a) > at(b) * 1.05) out.push({ path: '', text: `the scale given to ${names[a]} falls more by 1000 m than the one of ${names[b]}; really it is the other way round. Look at the captions under the scales: which is whose?` });
    const kinds = ['AP', 'HEAT', 'HE', 'mg'].filter(k => flights[k] && whose.has(k)), by_fall = [...kinds].sort((a, b) => at(a) - at(b));
    if (out.length) return [{ path: '', text: `the scales are mixed up: at the same range the AP round falls least, HEAT and HE more, the machine gun most. By how they fall ${kinds.map((k, i) => `${whose.get(by_fall[i]).row || whose.get(by_fall[i]).path} is the scale of ${names[k]}`).join(', ')}, if every "last" is right` }];
    return out;
  }
  const once = list => { const seen = new Set(); return list.filter(p => { const k = p.path + p.text; return !seen.has(k) && seen.add(k); }); };
  const left = s => s.x0 !== undefined ? Math.min(s.x0, s.x1) : s.x, right = s => s.x0 !== undefined ? Math.max(s.x0, s.x1) : s.x;
  const top = s => s.y0 !== undefined ? Math.min(s.y0, s.y1) : s.y, bottom = s => s.y0 !== undefined ? Math.max(s.y0, s.y1) : s.y;

  /** A measured range scale as live marks: each keeps its strokes and goes where the round falls at its range. */
  function ladder(e, marks, p, add, say, by, measured, whose, zoom, cover, free, all) {
    const flights = { AP: 1, HEAT: 1, HE: 1, mg: 1, gun: 1 }, first = 0, y = s => s.kind === 'angle' ? s.y : (s.y0 + s.y1) / 2;
    if (!flights[e.flight]) return say(`${p}.flight`, 'must be "AP", "HEAT", "HE", "mg" or "gun"');
    if (!(+e.last >= 200)) return say(`${p}.last`, 'must be the range in metres at the mark furthest from the zero line, for example 3000 when 30 stands there');
    for (const k of Object.keys(e)) if (!['type', 'ids', 'flight', 'last', 'digits', 'minor', 'turn', 'when', 'color', 'steps', 'place', 'opacity', 'drawn_at', 'clip'].includes(k)) say(`${p}.${k}`, `a scale has no such field${S.near(k, ['flight', 'last', 'digits', 'minor', 'turn', 'when'])}`);
    let list = marks.filter(s => s.kind !== 'mark').sort((a, b) => y(a) - y(b));
    if (list.length < 3) return say(`${p}.ids`, 'a scale needs at least 3 measured marks: name its row R..');
    const n = v => +v.toFixed(2), gapsOf = l => l.slice(1).map((s, i) => Math.abs(y(s) - y(l[i]))), smooth = g => g.every((v, i) => !i || !g[i + 1] || (v <= 1.5 * Math.max(g[i - 1], g[i + 1]) && v >= 0.6 * Math.min(g[i - 1], g[i + 1])));
    let minor = null;
    if (!smooth(gapsOf(list))) {
      const long = longOnes(list), short = list.find(s => !long.includes(s));
      if (long.length < 3 || !smooth(gapsOf(long))) return say(`${p}.ids`, 'its marks do not stand one after another as those of a range scale do: a mark is missing or one does not belong');
      cover(list); list = long; minor = short;
    }
    const gaps = gapsOf(list), up = gaps[0] >= gaps.at(-1) * 0.98;
    if (gaps.length > 3 && Math.max(gaps[0], gaps.at(-1)) < 1.12 * Math.min(gaps[0], gaps.at(-1))) return say(`${p}.ids`, 'its marks stand at even gaps, so it is no range scale (those of a range scale grow): leave it out of the answer, it will be drawn as measured');
    if (up) list.reverse();
    // the range given may stand at the furthest mark or at the furthest long one, or be a digit's worth off
    const far = longOnes(list).map(s => list.indexOf(s)).at(-1), even = [10, 20, 25, 50, 100, 200, 250, 500, 1000], fits = d => even.find(v => Math.abs(d - v) < v * 0.005);
    const step = fits(+e.last / (list.length - 1)) || far > 2 && fits(+e.last / far) || even.find(v => Math.abs(+e.last / (list.length - 1) - v) < v * 0.08);
    if (!step) return say(`${p}.last`, `${e.last} m over ${list.length - 1} gaps gives a step of ${(+e.last / (list.length - 1)).toFixed(1)} m; read the digits again: which range stands at the furthest mark, ${list.at(-1).id}?`);
    const known = step * (list.length - 1), last = +e.last > known && +e.last <= known + 2 * step && +e.last % step === 0 ? +e.last : known, fine = minor && (+e.minor > 0 ? +e.minor : step / 10);
    const fall = r => e.flight === 'mg' ? `mg_drop(${r})` : e.flight === 'gun' ? `drop(${r})` : `drop_of('${e.flight}',${r})`, sign = up ? '-' : '+';
    const common = {}; for (const k of ['turn', 'when', 'steps', 'place', 'opacity', 'drawn_at', 'clip']) if (e[k] !== undefined) common[k] = e[k];
    const color = e.color || list[0].color, zero = y(list[0]), put = f => add({ ...f, ...common, color });
    // the flights the pictures were taken with, to compare in the same state
    const at = (zoom && zoom[(e.steps ? e.steps[0] : zoom.true || 1) - 1]) || 1, drops = [];
    for (let r = 100; r <= 4000; r += 100) { const i = Math.min((r - first) / step, list.length - 1), a = Math.floor(i), b = Math.min(a + 1, list.length - 1); let d = Math.abs(y(list[a]) + (y(list[b]) - y(list[a])) * (i - a) - zero); const past = (r - first) / step - (list.length - 1); if (past > 0) d += past * Math.abs(y(list.at(-1)) - y(list.at(-2))) * (1 + 0.045 * past); drops.push(Math.atan(d * Math.tan(S.APPARENT) / 540 / at)); }
    measured[e.flight === 'gun' ? 'AP' : e.flight] = { drops, sides: drops.map(() => 0), ticks: drops.map((_, i) => (i + 1) * 5) };
    whose.set(e.flight === 'gun' ? 'AP' : e.flight, { path: p, row: list[0].row || '', x0: Math.min(...list.map(left)), x1: Math.max(...list.map(right)), end: y(list.at(-1)), gap: y(list.at(-1)) - y(list.at(-2)), last, step });
    // digits beside the marks and merged short marks go with the scale
    const x0 = Math.min(...list.map(s => left(s))), x1 = Math.max(...list.map(s => right(s))), yy = list.map(y), lo = Math.min(...yy), hi = Math.max(...yy);
    const digits = free.filter(s => s.kind === 'mark' && s.y1 - s.y0 < 20 && s.x1 - s.x0 < 30 && (Math.abs((s.x0 + s.x1) / 2 - x0) < 32 && s.x1 <= x0 + 2 || Math.abs((s.x0 + s.x1) / 2 - x1) < 32 && s.x0 >= x1 - 2) && yy.some(v => Math.abs(v - (s.y0 + s.y1) / 2) < 3));
    const wide = digits.length > 1 ? digits.filter(s => (s.x0 < x0) === (digits.filter(q => q.x0 < x0).length * 2 >= digits.length)) : [];
    const numbered = wide.length > 1; cover(wide);
    if (numbered) { const a = Math.min(...wide.map(left)) - 5, b = Math.max(...wide.map(right)) + 5; cover(free.filter(s => (s.kind === 'mark' || s.kind === 'line' && right(s) - left(s) < 12) && left(s) >= a && right(s) <= b && yy.some(v => Math.abs(v - (top(s) + bottom(s)) / 2) < 8))); } // crumbs of digits
    if (minor) cover(free.filter(s => s.kind !== 'mark' && top(s) >= lo - 2 && bottom(s) <= hi + 2 && left(s) >= x0 - 2 && right(s) <= x1 + 2));
    // like marks at an even step share one figure
    const groups = new Map();
    const lay = (r, s) => { const key = s.kind === 'angle' ? `angle ${s.half} ${s.h} ${s.up} ${n(s.x)}` : `${n(s.x0)} ${n(s.x1)}`; if (!groups.has(key)) groups.set(key, { s, at: [] }); groups.get(key).at.push(r); };
    list.forEach((s, i) => lay(Math.round(i * step), s));
    for (let r = known + step; r <= last; r += step) lay(r, list.find(s => !longOnes(list).includes(s)) || list[1]);
    if (minor) for (let r = fine; r < last - 1; r += fine) if (Math.abs(r / step - Math.round(r / step)) > 0.001) lay(Math.round(r), minor);
    const width = q => { const w = q.map(s => s.w).sort((a, b) => a - b); return w[w.length >> 1]; }, usual = Math.min(2.5, width(list));
    const mid = wide.map(s => (s.x0 + s.x1) / 2).sort((a, b) => a - b), longs = longOnes(list).map(s => list.indexOf(s)), many = longs.length > 1 ? Math.min(...longs.slice(1).map((v, i) => v - longs[i])) : 1;
    // what each length of mark repeats at: these ranges follow the flight, whatever gun and place the sight gets
    const part = l => l.reduce((a, b) => { while (b) [a, b] = [b, a % b]; return a; }, 0), kinds = [...groups.values()].map(g => ({ ...g, every: part(g.at) })).sort((a, b) => b.every - a.every || a.at.length - b.at.length);
    const every = [...new Set([...(numbered ? [many * step] : []), ...kinds.map(g => g.every)])].sort((a, b) => b - a), level = r => every.findIndex(v => r % v === 0);
    const live = every.every(v => every[0] % v === 0) && kinds.every(g => g.at.every(r => r === 0 || r > known || level(r) === every.indexOf(g.every)));
    const height = r => { const i = Math.min(r / step, list.length - 1), a = Math.floor(i), b = Math.min(a + 1, list.length - 1); return Math.abs(y(list[a]) + (y(list[b]) - y(list[a])) * (i - a) - zero); };
    const least = d => { let v = Infinity; for (let r = d; r <= known + 0.5; r += d) v = Math.min(v, height(r) - height(r - d)); return v; }, down = v => Math.floor(v * 9) / 10;
    const wideOf = [numbered ? Math.min(x0, ...wide.map(left)) : x0, numbered ? Math.max(x1, ...wide.map(right)) : x1];
    // through the aim point the marks are laid on the target: they go as far aside as the round does
    const side = x0 - 12 < 0 && x1 + 12 > 0 ? null : aside(list, all, wideOf, [...digits, ...list]);
    const scale = { ranges: e.flight, every, last, ...(side ? { side } : {}), room: room(list, all, up, zero, Math.tan(drops[Math.min(drops.length, Math.ceil(last / 100)) - 1]) * 540 * at / Math.tan(S.APPARENT), ...wideOf), gap: [down(least(every.at(-1))), down(least(every[0]))] };
    const beside = e.flight === 'mg' ? 'mg_side(r)' : e.flight === 'gun' ? 'side(r)' : `side_of('${e.flight}',r)`, h = `${n(zero)}${sign}${fall('r')}`, x = v => `${n(v)}+${side ? `max(-${side[0]}, min(${side[1]}, ${beside}))` : beside}`;
    for (const { s, at, every: d } of kinds) {
      const repeat = { r: live ? { ...scale, show: every.indexOf(d) } : { in: at.sort((a, b) => a - b) } };
      if (s.kind === 'angle') put({ type: 'path', repeat, points: [[x(s.x - s.half), `${h}${s.up ? '+' : '-'}${n(s.h)}`], [x(s.x), h], [x(s.x + s.half), `${h}${s.up ? '+' : '-'}${n(s.h)}`]], width: s.w });
      else put({ type: 'line', repeat, from: [x(s.x0), h], to: [x(s.x1), h], width: usual });
    }
    if (numbered) put({ type: 'text', repeat: { r: live ? { ...scale, show: 0 } : [0, last, Math.round(many * step)] }, at: [x(mid[mid.length >> 1]), h], size: Math.round(Math.max(...wide.map(s => s.y1 - s.y0)) * 9 / 7), text: '{r/100}' });
  }

  /** How far a scale may grow behind and ahead of its zero line before it meets another figure or the edge of the glass. */
  function room(list, all, up, zero, length, x0, x1) {
    const own = new Set(list), lo = Math.min(...list.map(top)), hi = Math.max(...list.map(bottom));
    let above = -500, below = 500;
    for (const s of all) {
      if (own.has(s) || right(s) < x0 || left(s) > x1) continue;
      if (bottom(s) < lo) above = Math.max(above, bottom(s) + 6); else if (top(s) > hi) below = Math.min(below, top(s) - 6);
    }
    const over = Math.max(0, Math.round(zero - Math.min(above, lo - 1))), under = Math.max(0, Math.round(Math.max(below, hi + 1) - zero));
    return up ? [under, Math.max(over, Math.ceil(length) + 1)] : [over, Math.max(under, Math.ceil(length) + 1)];
  }

  /** How far a scale may lean to the left and right: half of the way to what stands beside it. */
  function aside(list, all, [x0, x1], own) {
    const lo = Math.min(...list.map(top)), hi = Math.max(...list.map(bottom)), mine = new Set(own), hole = [60, 60];
    for (const s of all) {
      if (mine.has(s) || bottom(s) < lo || top(s) > hi) continue;
      if (right(s) < x0) hole[0] = Math.min(hole[0], x0 - right(s)); else if (left(s) > x1) hole[1] = Math.min(hole[1], left(s) - x1);
    }
    return hole.map(v => Math.floor(v / 2));
  }

  /** Two mirrored curves whose gap is the width of a target at the range written beside: that gap follows the zoom. */
  function funnel(spec) {
    const f = 540 * spec.zoom[(spec.zoom.true || 1) - 1] / Math.tan(S.APPARENT), curves = spec.elements.filter(e => e.type === 'path' && !e.steps && e.points.length > 7 && e.points.every(q => q.every(v => typeof v === 'number')));
    const marks = spec.elements.filter(e => e.type === 'lines').flatMap(e => e.lines).filter(l => l[1] === l[3]);
    for (const a of curves) for (const b of curves) {
      const mid = (a.points[0][0] + b.points[0][0]) / 2, end = c => c.points.at(-1);
      if (!(a.points[0][0] > mid) || Math.abs(end(a)[0] + end(b)[0] - 2 * mid) > 3 || Math.abs(end(a)[1] - end(b)[1]) > 3 || JSON.stringify(a.turn) !== JSON.stringify(b.turn)) continue;
      const lo = Math.min(...a.points.map(q => q[1])) - 6, hi = Math.max(...a.points.map(q => q[1])) + 6;
      const at = [...new Set(marks.filter(l => Math.abs(l[0] + l[2] - 2 * mid) < 3 && l[1] > lo && l[1] < hi).map(l => l[1]))].sort((p, q) => q - p); // its thousands, nearest first
      if (at.length < 2) continue;
      const unit = (at[0] - at.at(-1)) / (at.length - 1), range = y => 1000 + (at[0] - y) * 1000 / unit;
      const widths = a.points.map(q => 2 * (q[0] - mid) / f * range(q[1])).sort((p, q) => p - q), wide = widths[widths.length >> 1];
      if (!(wide > 1 && wide < 15) || widths[0] < wide * 0.9 || widths.at(-1) > wide * 1.1) continue;
      for (const [c, sign] of [[a, '+'], [b, '-']]) c.points = c.points.map(q => [`${+mid.toFixed(2)}${sign}tall(${wide.toFixed(2)},${Math.round(range(q[1]))})/2`, q[1]]);
    }
  }

  function longOnes(list) {
    const l = s => Math.abs((s.x1 || 0) - (s.x0 || 0)), most = Math.max(...list.map(l));
    return list.filter(s => l(s) > most * 0.8);
  }

  /** What weak models slip on and the meaning is plain: rows named as strokes, strokes both fixed and live. */
  function settle(answer, shapes) {
    const known = new Set(shapes.map(s => s.id)), plain = v => v === undefined || typeof v === 'number' || typeof v === 'boolean' || Array.isArray(v) && v.every(plain);
    /** A figure copied by hand from measured strokes: the measured ones are better. */
    const own = e => {
      if (e.repeat || e.let) return e;
      if (e.type !== 'text' && e.fit) { const { fit, ...rest } = e; e = { ...rest, replaces: [e.replaces, fit].filter(Boolean).join(' ') }; for (const k of ['at', 'r', 'box', 'points', 'from', 'to']) delete e[k]; }
      const close = (a, b) => Array.isArray(a) && a.length === b.length && a.every((v, i) => Math.abs(v - b[i]) < 3), same = e.replaces ? null : e.type === 'text' && e.fit && typeof e.text === 'string' && !e.text.includes('{') && ids(e.fit).every(id => known.has(id)) ? { id: e.fit } : e.type === 'box' && e.fill !== false ? shapes.find(s => s.kind === 'box' && close(e.box, [s.x0, s.y0, s.x1, s.y1])) : e.type === 'circle' ? shapes.find(s => s.kind === 'circle' && close(e.at, [s.x, s.y]) && Math.abs(e.r - s.r) < 3) : null;
      if (same) e = { ...e, replaces: same.id }; if (!e.replaces) return e;
      const l = ids(e.replaces); if (!l.length || !l.every(id => known.has(id))) return e;
      const drawn = { line: ['from', 'to'], path: ['points'], box: ['box'], circle: ['at', 'r', 'ry', 'arc'] }[e.type];
      if (drawn ? !drawn.every(k => plain(e[k])) : !(e.type === 'text' && typeof e.text === 'string' && !e.text.includes('{'))) return e;
      const out = { type: 'use', ids: l.join(' ') }; for (const k of ['when', 'steps', 'place', 'turn', 'move', 'opacity']) if (e[k] !== undefined) out[k] = e[k];
      return out;
    };
    const rows = text => String(Array.isArray(text) ? text.join(' ') : text).replace(/\bR(\d+)\b/g, m => shapes.filter(s => s.row === m).map(s => s.id).join(' '));
    const elements = answer.elements.map(e => { if (e && e.type === 'scale') return { ...e, ids: rows(e.ids), ...(e.replaces === undefined ? {} : { replaces: rows(e.replaces) }) }; if (!e || typeof e !== 'object') return e; e = { ...e }; for (const k of ['ids', 'fit', 'replaces']) if (e[k] !== undefined) e[k] = rows(e[k]); e = own(e); if (e.ids && !e.points && !e.from && !e.at && !e.box && !e.fit) e.type = 'use'; return e; });
    const live = new Set(elements.filter(e => e && e.type !== 'use').flatMap(e => [...ids(e.replaces), ...ids(e.fit), ...(e.type === 'scale' ? ids(e.ids) : [])]));
    const used = new Set();
    return { ...answer, ...(answer.ignored === undefined ? {} : { ignored: rows(answer.ignored) }), elements: elements.map(e => {
      if (!e || e.type !== 'use') return e;
      const left = ids(e.ids).filter(id => !live.has(id) && (e.steps || e.when || e.place || e.mirror || !used.has(id)));
      left.forEach(id => used.add(id));
      return left.length ? { ...e, ids: left.join(' ') } : null;
    }).map((e, i) => e || { type: 'none', of: i }) };
  }

  /** Tries the sight in every state and tells what never shows or runs off. */
  function trial(spec, from) {
    const out = [];
    const states = [];
    for (const round of ['AP', 'HEAT', 'HE']) for (const range of [400, 850, 2500]) for (let step = 1; step <= spec.zoom.length; step++)
      states.push({ ...S.sample({ range, roll: range === 850 ? 0 : 20, hull_roll: range === 850 ? 0 : 20, turret: range / 10 - 100, laser: step === 1, missile: step === 1, reload: range === 850 ? 1 : 0.4 }, round), step, zoom: spec.zoom[step - 1] });
    // a flat gun, and an empty one with nothing set: what shows with either is sound
    const flat = { AP: S.flight(1500, 0.0002, 0.0245), HEAT: S.flight(1000, 0.0004, 0.0245), HE: S.flight(800, 0.0004, 0.0245) }, mg = S.flight(850, 0.002, 0.0245);
    for (const env of [...states]) states.push({ ...env, kinds: flat, gun: flat[env.data.round], mg });
    spec.zoom.forEach((zoom, i) => states.push({ ...S.sample({ range: undefined, target_range: undefined, ready: false, loaded: false, locked: false, thermal: true, round: '' }), step: i + 1, zoom }));
    /** The same with the values of a condition set about the numbers and words it names. */
    const wanted = e => {
      const all = JSON.stringify([e.when, e.let, spec.vars]), names = Object.keys(S.DATA).filter(n => new RegExp(`\\b${n}\\b`).test(all)), sensors = [...all.matchAll(/sensor\('([^']+)'\)/g)].map(m => m[1]), out = [];
      const tries = [true, false, undefined, ...[...all.matchAll(/'([^']*)'/g)].map(m => m[1]), ...[...all.matchAll(/\d+(?:\.\d+)?/g)].slice(0, 12).flatMap(m => [+m[0] - 0.5, +m[0], +m[0] + 0.5])];
      for (let step = 1; step <= spec.zoom.length; step++) for (const v of tries) for (const calm of [{}, { laser: false, missile: false }]) {
        const base = { ...states[0], data: { ...states[0].data, ...calm } }, more = { step, zoom: spec.zoom[step - 1] }, dial = Object.fromEntries(sensors.map(n => [n, v]));
        for (const n of names) out.push({ ...base, ...more, data: { ...base.data, [n]: v }, sensors: dial });
        if (sensors.length) out.push({ ...base, ...more, sensors: dial });
      }
      return out;
    };
    spec.elements.forEach((e, i) => {
      let shown = 0, inside = 0;
      for (const env of e.when === undefined ? states : [...states, ...wanted(e)]) for (const seconds of [0, 0.6]) { const p = S.scene({ ...spec, elements: [e] }, { ...env, data: { ...env.data, seconds } }); shown += p.length; inside += p.filter(on).length; }
      if (!shown) out.push({ path: `elements[${from ? from[i] : i}]`, text: 'never shows, whatever the round, the range and the zoom: check "when", "steps" and values that may be missing' });
      else if (!inside) out.push({ path: `elements[${from ? from[i] : i}]`, text: 'is always off the screen (the screen is 1080 px high: y from -540 to 540)' });
    });
    return once(out);
  }
  /** Columns of numbers typed by hand, each further than the last: a scale that will not follow the gun. */
  function dead(spec) {
    const fixed = v => typeof v === 'number', all = [];
    spec.elements.forEach((e, i) => { if (e.type !== 'text' || !e.at || !e.at.every(fixed)) return; const t = /^\s*(\d+(?:\.\d+)?)\s*$/.exec(e.text || ''); if (t) all.push({ i, x: e.at[0], y: e.at[1], v: +t[1] }); });
    const out = [], used = new Set();
    for (const a of all) {
      if (used.has(a.i)) continue;
      const l = all.filter(b => Math.abs(b.x - a.x) < 8).sort((p, q) => p.y - q.y), grows = s => l.every((b, k) => !k || s * (b.v - l[k - 1].v) > 0);
      if (l.length < 3 || !(grows(1) || grows(-1))) continue;
      l.forEach(b => used.add(b.i));
      out.push({ path: l.map(b => `elements[${b.i}]`).join(', '), text: `the numbers ${l.map(b => b.v).join(' ')} at x ${a.x} are typed by hand, so this scale is dead. A range scale takes its marks and digits from a "ranges" loop, an even one of angles from mil() or deg()` });
    }
    return out;
  }
  const on = p => { if (p.k === 'box' || p.k === 'image') return Math.max(p.x0, p.x1) > -960 && Math.min(p.x0, p.x1) < 960 && Math.max(p.y0, p.y1) > -540 && Math.min(p.y0, p.y1) < 540; const x = p.points ? p.points[0][0] : p.x0 ?? p.x, y = p.points ? p.points[0][1] : p.y0 ?? p.y; return Math.abs(x) < 970 && Math.abs(y) < 545 || p.k === 'line' && Math.abs(p.x1) < 970 && Math.abs(p.y1) < 545; };

  /** The reply to send back to the chat, or '' when all is well. */
  function remarks(problems, loose) {
    if (!problems.length && !loose.length) return '';
    let t = 'The program checked your JSON.\n';
    if (problems.length) t += `\nFix these:\n${problems.slice(0, 40).map(p => `- ${p.path ? p.path + ': ' : ''}${p.text}`).join('\n')}\n`;
    if (loose.length) t += `\nThese measured strokes are nowhere yet. For each decide: fixed ("use"), live (a recipe with "replaces") or not part of the sight ("ignored"):\n${loose.slice(0, 120).join(' ')}\n`;
    return t + '\nAnswer with the whole corrected JSON in one code block.';
  }
  return { task, file, order, language, extract, build, trial, dead, remarks, ids };
})();
if (typeof module !== 'undefined') module.exports = Task;
