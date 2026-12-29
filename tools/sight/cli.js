#!/usr/bin/env node
// Sights made by a chat from screenshots. `node tools/sight/cli.js help`.
'use strict';
const fs = require('fs'), path = require('path'), os = require('os'), { spawnSync } = require('child_process');
const Sight = require('./core.js'), Measure = require('./measure.js'), Task = require('./task.js'), Judge = require('./judge.js'), Store = require('./store.js');
const RECIPES = JSON.parse(fs.readFileSync(path.join(__dirname, 'recipes.json'), 'utf8'));
const HELP = `node tools/sight/cli.js <command>

  task JOB [OUT]          measures the pictures of a job and writes the task for a chat (default: beside the job, .task.md)
  check JOB ANSWER [OUT]  reads a chat's answer, writes the sight file; prints what to send back, or "OK"
  compare JOB SIGHT       draws the sight over every picture of the job in the state its instruments showed: green fits, red is off
  shot SIGHT OUT.png [name=value ...] [on=PICTURE]   draws a sight; names are those of the task, also step=2, zoom=6
  page [SIGHT ...]        writes tools/sight_view.html: sliders for every value, to look at sights
  format                  prints the format alone
  guide [OUT]             writes GUIDE.md: all of the language in one file, for a chat that gets no task
  lint SIGHT              tells what is wrong with a finished sight, or "OK"

  pack ID NAME=SIGHT ... [author=WHO]   one zip of sights in the folder tools/sight/library (or $SIGHT_LIBRARY)
  packs                   what is in that folder
  unpack ID DIR           its files
  share ID yes            puts the zip on catbox.moe and prints a link. It is public; without $CATBOX_USERHASH it cannot be deleted
  get LINK [replace]      fetches a shared zip into the folder, after checking it

A job is JSON:
{"groups": [{"files": ["a.png", "b.png"], "zoom": 10, "states": [{"range": 418, "roll": 0}, {"range": 418, "roll": 26}],
             "interface": "mtc", "inks": ["#000000", "#00FF00"]}],
 "extra": [{"group": 0, "kind": "box", "x0": -10, "y0": 5, "x1": 10, "y1": 9, "color": "#000000", "note": "what it is"}],
 "shows": {"range": [-53, 130], "round": [-53, 151], "roll": null},
 "note": "words for the chat"}
A group is one zoom step: the first file is the main picture, the others show the same sight at other moments.
A reticle that looks the same at every magnification is one group with "zoom": [3.3, 10]; its strokes are true at the last.
"clean": true says that the screenshot has no scenery left among the strokes, so all of them are drawn unless replaced.
"interface" leaves out a game's own interface; a list of [x0, y0, x1, y1] works as well.
A state may give any value named by "format". "shows" gives what the sight displays and the place of it, or null:
check demands that this very place changes with the value, and no other. check compares pixel by pixel, both ways: OK means no stroke too many and none missing.`;

const die = text => { console.error(text); process.exit(1); };
const read = file => JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, ''));
const python = (...a) => { const r = spawnSync('python', [path.join(__dirname, 'pixels.py'), ...a], { encoding: 'utf8' }); if (r.status) die(r.stderr || String(r.error)); return r.stdout.trim(); };
function strict(request) {
  const f = temp('strict.json'); fs.writeFileSync(f, JSON.stringify(request));
  const r = spawnSync('python', [path.join(__dirname, 'strict.py'), f], { encoding: 'utf8', maxBuffer: 1 << 26 }); fs.unlinkSync(f);
  if (r.status) die(r.stderr || String(r.error)); return JSON.parse(r.stdout);
}
const temp = name => path.join(os.tmpdir(), `sight-${process.pid}-${name}`);
const rgb = c => [1, 3, 5].map(i => parseInt(c.slice(i, i + 2), 16));

function pixels(file) {
  const raw = temp('raw'), width = +python('read', file, raw), data = fs.readFileSync(raw);
  fs.unlinkSync(raw);
  return { data, width, height: 1080 };
}
function measured(job, base) {
  return job.groups.map((g, i) => {
    const all = g.files.map(f => Measure.measure(pixels(path.resolve(base, f)), null, (g.inks || []).map(rgb), boxes(g), g.files.length > 1 || !!g.clean));
    const m = Measure.apart(Measure.confirm(all), all, g.states);
    for (const e of (job.extra || []).filter(e => (e.group || 0) === i)) {
      const c = { line: 'L', box: 'B', circle: 'C', curve: 'W' }[e.kind];
      m.shapes = m.shapes.filter(s => !(e.kind === 'box' && s.kind !== 'line' && s.x0 >= e.x0 - 2 && s.x1 <= e.x1 + 2 && s.y0 >= e.y0 - 2 && s.y1 <= e.y1 + 2 && s.color === e.color));
      const n = Math.max(0, ...m.shapes.filter(s => s.id.replace(/\d+/, '') === c).map(s => +s.id.replace(/\D+/, ''))) + 1;
      m.shapes.push({ ...e, id: c + n, w: e.w || 2 });
    }
    if (job.groups.length > 1) { const p = 'abcdefgh'[i]; for (const s of m.shapes) s.id = p + s.id; }
    return { measured: m, zoom: [g.zoom].flat().at(-1), step: stepOf(g, i), states: g.states, ...(Array.isArray(g.zoom) ? { zooms: g.zoom } : {}) };
  });
}
function cached(file) {
  const job = read(file), base = path.dirname(path.resolve(file)), at = file.replace(/\.json$/, '') + '.measured.json', stamp = JSON.stringify([job.groups, job.extra, fs.statSync(path.join(__dirname, 'measure.js')).mtimeMs]);
  if (fs.existsSync(at)) { const c = read(at); if (c.stamp === stamp) return { job, base, pictures: c.pictures.map(revive).map((p, i) => ({ ...p, clean: job.groups[i].clean })) }; }
  const pictures = measured(job, base);
  fs.writeFileSync(at, JSON.stringify({ stamp, pictures }));
  return { job, base, pictures: read(at).pictures.map(revive).map((p, i) => ({ ...p, clean: job.groups[i].clean })) };
}
/** Rows and fates point at the shapes themselves again. */
function revive(p) {
  const by = new Map([...p.measured.shapes, ...(p.measured.news || [])].map(s => [s.id, s])), link = l => l.map(s => by.get(s.id)).filter(Boolean);
  for (const r of p.measured.rows) r.row = link(r.row);
  for (const f of p.measured.fates || []) for (const k of ['same', 'turned', 'gone', 'fresh']) f[k] = link(f[k]);
  return p;
}
const boxes = g => typeof g.interface === 'string' ? Measure.INTERFACES[g.interface] || die(`no interface "${g.interface}"`) : g.interface || [];
/** Enlarged pieces with a grid of sight coordinates: the displays at every moment, and the scales with their row numbers. */
function close(p, g, base, name) {
  const m = p.measured, all = [...m.shapes, ...(m.news || [])], vivid = all.filter(s => { const c = rgb(s.color); return Math.max(...c) - Math.min(...c) > 140; }), scales = m.rows.flatMap(r => r.row), out = [];
  const frame = l => { const v = l.map(s => [s.x0 ?? s.x, s.y0 ?? s.y, s.x1 ?? s.x, s.y1 ?? s.y]); return [Math.min(...v.map(q => Math.min(q[0], q[2]))) - 30, Math.min(...v.map(q => Math.min(q[1], q[3]))) - 20, Math.max(...v.map(q => Math.max(q[0], q[2]))) + 30, Math.max(...v.map(q => Math.max(q[1], q[3]))) + 20]; };
  const put = (list, files, tags, suffix) => { if (!list.length) return; const f = `${name}${suffix}.jpg`; python('zoom', JSON.stringify(files.map(n => path.resolve(base, n))), f, JSON.stringify(frame(list)), JSON.stringify(tags)); out.push(f); };
  put(vivid, g.files, [], 'x');
  put(scales, [g.files[0]], m.rows.map(r => { const v = r.row.map(Measure.middle), top = v.reduce((a, b) => b[1] < a[1] ? b : a); return [r.id, top[0], top[1]]; }), 'y');
  return out;
}
const kinds = v => v === 'true' ? true : v === 'false' ? false : v !== '' && !Number.isNaN(+v) ? +v : v;
/** The zoom step a group is true at. A list of magnifications: a reticle that looks the same at all of them, true at the last. */
function stepOf(g, i) { return Array.isArray(g.zoom) ? g.zoom.length : i + 1; }
function moment(spec, state, flights) {
  const { step = 1, ...data } = state, env = Sight.sample(data, data.round || 'AP');
  if (flights) { env.kinds = { ...env.kinds, ...flights }; if (flights.mg) env.mg = flights.mg; if (flights[env.data.round]) env.gun = flights[env.data.round]; }
  return { ...env, sensors: data.sensors || {}, step, zoom: data.zoom || spec.zoom[step - 1] };
}
function render(spec, env, out, back) {
  const f = temp('scene.json'); fs.writeFileSync(f, JSON.stringify(Sight.scene(spec, env)));
  python('draw', f, out, ...(back ? [back] : [])); fs.unlinkSync(f);
}

const [, , command = 'help', ...args] = process.argv;
const commands = {
  help() { console.log(HELP); },
  format() { console.log(Task.language(RECIPES)); },
  task(file, out) {
    const { job, base, pictures } = cached(file || die(HELP)), all = pictures.flatMap(p => [...p.measured.shapes, ...(p.measured.news || [])]); Judge.facts(pictures); for (const p of pictures) p.why = (p.measured.fates || []).map((_, k) => Judge.cause(p, k)); const text = Task.task(RECIPES, pictures, (job.note || '') + (job.shows ? `\n\nThe sight shows these values, so something in it must change with each of them: ${(Array.isArray(job.shows) ? job.shows : Object.entries(job.shows).map(([k, v]) => v ? `${k} (at about ${v.join(',')}${Judge.there(v, all)})` : k)).join(', ')}.` : ''));
    out = out || file.replace(/\.json$/, '') + '.task.md'; fs.writeFileSync(out, text);
    console.log(`${out}: ${text.length} characters, ${pictures.map(p => p.measured.shapes.length).join(' + ')} strokes`);
    job.groups.forEach((g, i) => { g.files.forEach((n, k) => { const f = out.replace(/\.task\.md$|\.md$/, '') + `.${i + 1}${'abcdefgh'[k]}.jpg`; python('clean', path.resolve(base, n), f, JSON.stringify(boxes(g))); console.log(`${f}: send it along`); });
      close(pictures[i], g, base, out.replace(/\.task\.md$|\.md$/, '') + `.${i + 1}`).forEach(f => console.log(`${f}: send it along`)); });
  },
  check(file, answer, out) {
    const { job, base, pictures } = cached(file || die(HELP)), shapes = pictures.flatMap(p => [...p.measured.shapes, ...(p.measured.news || [])]), facts = Judge.facts(pictures);
    let b;
    try { b = Task.build(Task.extract(fs.readFileSync(answer, 'utf8')), shapes, facts.size ? facts : null, pictures.map(p => p.states || []), pictures[0].zooms); } catch (e) { console.log(`${e.message}\nAnswer with the whole JSON in one code block.`); process.exit(2); }
    const problems = b.problems.length ? b.problems : Task.trial(b.spec, b.from);
    if (!b.problems.length) {
      pictures.forEach((p, i) => { const g = job.groups[i]; p.boxes = boxes(g); p.inks = [...new Set([...(g.inks && g.inks.length ? g.inks : p.measured.shapes.map(s => s.color)), ...(job.extra || []).filter(e => (e.group || 0) === i && Math.max(...rgb(e.color)) - Math.min(...rgb(e.color)) >= 40).map(e => e.color)])]; p.envs = g.files.map((_, k) => moment(b.spec, { ...(g.states || [])[k], step: stepOf(g, i) }, b.flights)); });
      const j = Judge.judge(pictures, b, strict(Judge.request(pictures, b, job.groups.map(g => g.files.map(f => path.resolve(base, f))))));
      problems.push(...Task.order(b.flights, b.whose), ...Judge.dead(b.spec, pictures.flatMap(p => p.envs), job.shows || [], shapes), ...j.problems);
      console.error(j.scores.map((s, i) => `picture ${i + 1}: ${(100 * s.drawn).toFixed(1)}% of what is drawn is in it, ${(100 * s.found).toFixed(1)}% of its strokes are drawn; ${s.extra.length} spots too many, ${s.missing.length} missing, ${s.texts.length} writings off`).join('\n'));
    }
    const text = Task.remarks(problems, b.loose.filter(id => !facts.has(id) || facts.get(id).only));
    if (!b.problems.length) { out = out || file.replace(/\.json$/, '') + '.sight.json'; fs.writeFileSync(out, Task.file(b.spec)); fs.writeFileSync(out.replace(/\.json$/, '') + '.flights.json', JSON.stringify(b.flights)); }
    console.log(text || `OK ${out}`); process.exit(text ? 2 : 0);
  },
  compare(file, sight) {
    const { job, base } = cached(file || die(HELP)), spec = read(sight), known = sight.replace(/\.json$/, '') + '.flights.json', flights = fs.existsSync(known) ? read(known) : null;
    job.groups.forEach((g, i) => g.files.forEach((f, k) => {
      const out = path.join(base, `${path.basename(sight, '.json')}-${i + 1}${'abcdefgh'[k]}.png`), scene = temp('scene.json');
      fs.writeFileSync(scene, JSON.stringify(Sight.scene(spec, moment(spec, { ...(g.states || [])[k], step: stepOf(g, i) }, flights))));
      python('score', scene, out, path.resolve(base, f), JSON.stringify(boxes(g))); console.log(out);
    }));
  },
  shot(sight, out, ...more) {
    const spec = read(sight || die(HELP)), state = {}; let back;
    for (const m of more) { const i = m.indexOf('='), k = m.slice(0, i), v = m.slice(i + 1); if (k === 'on') back = v; else state[k] = kinds(v); }
    const known = sight.replace(/\.json$/, '') + '.flights.json';
    render(spec, moment(spec, state, fs.existsSync(known) ? read(known) : null), out || 'sight.png', back);
  },
  page(...sights) { require('./page.js')(sights); },
  guide(out = path.join(__dirname, 'GUIDE.md')) { const text = require('./guide.js')(RECIPES, Task.language(RECIPES)); fs.writeFileSync(out, text); console.log(`${out}: ${text.length} characters`); },
  lint(file) {
    let spec; try { spec = Task.extract(fs.readFileSync(file || die(HELP), 'utf8')); } catch (e) { console.log(e.message); process.exit(2); }
    const bad = Sight.check(spec), all = bad.length ? bad : [...Task.dead(spec), ...Task.trial(spec, spec.elements.map((_, i) => i))];
    // ranges typed as [from, to, step] stay where one shell put them
    spec.elements.forEach((e, i) => {
      for (const [name, r] of Object.entries(e.repeat || {})) {
        if (Array.isArray(r) && r[1] >= 500 && new RegExp(`(drop|side)(_of)?\\((?:'\\w+', ?)?${name}\\)`).test(JSON.stringify(e))) {
          all.push({ path: `elements[${i}]`, text: `the ranges ${JSON.stringify(r)} are typed by hand, so the scale does not follow the shell: use {"ranges": ..., "every": ..., "last": ...}, section 8` });
        }
      }
    });
    // range marks drawn along an angular axis read as one dead ruler
    const centred = v => Math.abs(parseFloat(v) || 0) < 40;
    const axis = spec.elements.some(e => e.type === 'line' && !String(e.when || '').includes('sight_view') && e.from && e.from[0] === 0 && e.to[0] === 0 && /mil\(|deg\(/.test(String(e.to[1])));
    spec.elements.forEach((e, i) => {
      const scale = Object.values(e.repeat || {}).some(r => r && r.ranges);
      if (scale && centred(e.from ? e.from[0] : e.at && e.at[0]) && /(min|max)\([^"]*side/.test(JSON.stringify([e.from, e.to, e.at]))) {
        all.push({ path: `elements[${i}]`, text: 'a range scale at the cross must go aside as far as the shell does: write side(r) without min / max, and no "side" field, section 8' });
      }
      if (axis && e.from && scale && centred(e.from[0])) {
        all.push({ path: `elements[${i}]`, text: 'the range scale lies on the vertical angular axis: move it to its own column, or do not draw that half of the axis, section 8' });
      }
    });
    // moving by the set range on its own is wrong in the sight type that already centres the impact point
    spec.elements.forEach((e, i) => {
      const places = JSON.stringify([e.from, e.to, e.at, e.move, e.points, e.lines, e.boxes, e.box, e.let]) + JSON.stringify(spec.vars || {});
      if (/drop(_of\('\w+', ?|\()(or\()?range/.test(places) && !JSON.stringify(e).includes('sight_view')) {
        all.push({ path: `elements[${i}]`, text: 'it moves by drop(range) in every sight type: leave the cross to the game; only a range mark subtracts it, when sight_view is impact, section 8' });
      }
    });
    console.log(all.length ? all.slice(0, 30).map(p => `- ${p.path}: ${p.text}`).join('\n') : 'OK'); process.exit(all.length ? 2 : 0);
  },
  async pack(id, ...parts) {
    const about = {}, sights = {}; for (const p of parts) { const i = p.indexOf('='); if (i < 1) die(`${p}: write NAME=FILE`); if (p.startsWith('author=')) about.author = p.slice(7); else sights[p.slice(0, i)] = p.slice(i + 1); }
    if (!Object.keys(sights).length) die('name the sights: day=day.json');
    const first = read(Object.values(sights)[0]).name; if (first) about.name = first;
    const r = await Store.pack(id, sights, about, spec => { const f = temp('preview.png'); render(spec, moment(spec, { range: 850, step: spec.zoom.length }, null), f); const b = fs.readFileSync(f); fs.unlinkSync(f); return b; });
    console.log(`${r.file}: ${(r.size / 1024).toFixed(0)} KB, ${Object.keys(sights).join(', ')}`);
  },
  async packs() {
    const l = await Store.list(); console.log(l.length ? l.map(p => p.bad ? `${p.id}: BROKEN: ${p.bad}` : `${p.id}: ${p.sights.join(', ')}, ${(p.size / 1024).toFixed(0)} KB${p.link ? `, ${p.link}${p.changed ? ' (changed since)' : ''}` : ''}`).join('\n') : `nothing in ${Store.folder()}`);
  },
  async unpack(id, dir) {
    const { files } = await Store.open(Store.known(id)); if (!dir) die(HELP);
    for (const [n, b] of Object.entries(files)) { const f = path.join(dir, n); if (fs.existsSync(f)) die(`${f} is there already`); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, b); }
    console.log(`${dir}: ${Object.keys(files).length} files`);
  },
  async share(id, sure) {
    const size = Store.known(id).length;
    if (sure !== 'yes') return console.log(`${id} (${(size / 1024).toFixed(0)} KB) would go to catbox.moe, open to anyone with the link${process.env.CATBOX_USERHASH ? '' : ', and could not be deleted later'}. To do it: share ${id} yes`);
    console.log(await Store.share(id));
  },
  async get(link, how) { const r = await Store.get(link || die(HELP), { replace: how === 'replace' }); console.log(`${r.file}: ${r.pack.sights.join(', ')}${r.checked ? '' : '. The link had no SHA-256, so only the sights themselves were checked'}`); }
};
Promise.resolve().then(() => (commands[command] || commands.help)(...args)).catch(e => die(e.message));
