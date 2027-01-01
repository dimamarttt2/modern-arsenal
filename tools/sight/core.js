// The sight language: figures whose numbers may be formulas of live data. The mod draws the same JSON
// (dev.modernarsenal.optics.sight); scripts/sight.py parity compares the two.
'use strict';
const Sight = (() => {
  const APPARENT = 25 * Math.PI / 180, HALF = 540, MAX_COPIES = 2000;

  /** name: [sample, what it is]. The sample draws the preview. */
  const DATA = {
    range: [850, 'range set or lased, metres; missing until there is one'],
    zoom: [0, 'magnification now'], step: [1, 'number of the zoom step now, from 1'], fov: [0, 'vertical field of view, degrees'],
    drawn_zoom: [0, 'magnification the element was drawn for'],
    heading: [47, 'compass heading of the sight, 0..360'], elevation: [1.5, 'sight above the horizon, degrees'], roll: [0, 'tilt of the sight with the turret, degrees, right side down is plus; "-roll" keeps a figure level with the horizon'], hull_roll: [0, 'the same of the hull'], hull_pitch: [0, 'the hull nose above the horizon, degrees'],
    turret: [30, 'turret from the hull, degrees clockwise, -180..180'], turret_min: [-120, 'how far the turret turns to the left, degrees as in turret; missing when it turns all round'], turret_max: [120, 'the same to the right; past 180 when the arc goes through the rear'],
    gun_elevation: [2, 'barrel above the horizon, degrees'], gun_pitch: [2, 'barrel above the deck of the hull, degrees; the angle that gun_min and gun_max limit'],
    gun_min: [-6, 'lowest gun_pitch the drive of the gun allows, degrees; missing when it has no limits'], gun_max: [14, 'the highest one; missing like gun_min'],
    hull_speed: [24, 'vehicle speed, km/h'],
    guns_ready: [4, 'guns of the battery laid and able to fire'], guns_total: [9, 'guns taking part in the battery, 0 when it is off'],
    round_short: ['APFSDS', 'short name of the loaded round, empty when none'],
    shell1_name: ['APFSDS', 'short name of the round under digit 1 of the game list'], shell1_ammo: [55, 'how many of it there are'], shell1_loaded: [true, 'it is the one in the gun or going there'],
    shell2_name: ['AP', 'short name of the round under digit 2 of the game list'], shell2_ammo: [60, 'how many of it there are'], shell2_loaded: [false, 'it is the one in the gun or going there'],
    shell3_name: ['HE', 'short name of the round under digit 3 of the game list'], shell3_ammo: [63, 'how many of it there are'], shell3_loaded: [false, 'it is the one in the gun or going there'],
    shell4_name: ['HEAT', 'short name of the round under digit 4 of the game list'], shell4_ammo: [8, 'how many of it there are'], shell4_loaded: [false, 'it is the one in the gun or going there'],
    sight_view: ['fixed', "sight type the player chose: 'impact' (screen centre is the impact point, nothing to lower), 'fixed' (nothing moves unless the sight moves it), 'rising' (the game slides the reticle down to the impact point)"],
    target_range: [820, 'range to the locked target, metres; missing without a lock'], target_speed: [18, 'its speed, km/h; missing without a lock'],
    pierce: [180, 'armour the loaded round goes through'], blast: [0, 'its explosion power'], speed: [420, 'its muzzle speed, m/s'],
    ammo: [22, 'rounds of the loaded kind left in reach; missing when unknown'], reload: [0.6, 'loading done, 0..1; 1 when loaded'],
    queue: [0, 'rounds asked for and not loaded yet'], weapon: [1, 'number of the chosen weapon'], weapons: [2, 'how many weapons the channel has'],
    channel: [1, 'number of the channel looked through'], channels: [2, 'how many channels the sight has'],
    laser_bearing: [70, 'where a laser on the vehicle comes from, degrees right of the sight; missing without one'],
    seconds: [0, 'a clock running in seconds, for blinking: seconds % 1 < 0.5'],
    hour: [14, ''], minute: [5, ''], second: [9, ''], day: [28, ''], month: [12, ''], year: [2026, ''],
    round: ['AP', "kind of the loaded round: 'AP', 'HEAT', 'HE' or '' when none"], round_local: ['AP', "the same, short, in the player's language"],
    round_name: ['APFSDS Shot', 'full name of the loaded round'],
    ap_name: ['APFSDS', "short name of the piercing round there is, to label its scale; '' when none"], heat_name: ['HEAT', 'the same, shaped charge'], he_name: ['HE', 'the same, high explosive'], mg_name: ['7.62', "calibre of the coaxial machine gun; '' when none"],
    ap_ammo: [22, 'piercing rounds within reach of the loading arms; missing without arms'], heat_ammo: [8, 'the same, shaped charge'], he_ammo: [12, 'the same, high explosive'], mg_ammo: [750, 'rounds in the machine gun belt; missing without a gun'],
    mg_heat: [0.3, 'how hot the machine gun is, 0..1; missing without a gun'], mg_overheated: [false, 'the machine gun is too hot to fire'], mg_rpm: [800, 'its rounds a minute'],
    missiles: [2, 'missiles ready in the chosen launcher; missing when the weapon is not one'], missile_tubes: [2, 'its tubes'],
    altitude: [74, 'height of the sight in the world, blocks'], hull_heading: [90, 'compass bearing of the hull front, degrees'],
    drive: [true, 'the channel turns its bearings itself'], autoalign: [true, 'the turret turns to a laser on the vehicle'],
    weapon_name: ['Gun 1', ''], channel_name: ['Gunner', ''],
    ready: [true, 'the gun is laid on the aim point'], loaded: [true, 'a round is in the breech'], locked: [true, 'the sight follows a target'],
    laser: [false, 'a laser shines on the vehicle'], missile: [false, 'that laser guides a missile'], thermal: [false, 'the thermal picture is on']
  };
  /** name: [arguments, what it gives]. px are pixels of the element's own coordinates. */
  const FUNCS = {
    drop: [1, 'drop(r): px the loaded round falls below the line of sight at r metres'], side: [1, 'side(r): px its flight passes right of the line of sight at r'],
    drop_of: [2, "drop_of('HEAT', r): like drop, for the round of this kind ('AP', 'HEAT', 'HE') whatever is loaded; for sights with a scale per round"], side_of: [2, ''],
    time: [1, 'time(r): seconds it flies to r metres'], lead: [2, 'lead(kmh, r): px to aim ahead of a target crossing at kmh at r metres'],
    mg_drop: [1, 'mg_drop(r): like drop, for the coaxial machine gun'], mg_side: [1, 'mg_side(r): like side, for the machine gun'],
    tall: [2, 'tall(h, r): px an object h metres high takes at r metres'], mil: [1, 'mil(x): px of x mils (1/6000 of a turn)'], deg: [1, 'deg(x): px of x degrees'],
    sensor: [1, "sensor('fuel'): a number a Luacuit or computer script of the vehicle writes to the channel under this name; missing until it does"],
    or: [2, 'or(a, b): a, or b when a is missing'], has: [1, 'has(a): whether a is there'], if: [3, 'if(cond, a, b)'],
    min: [2, ''], max: [2, ''], abs: [1, ''], floor: [1, ''], ceil: [1, ''], round_to: [2, 'round_to(x, step)'], mod: [2, 'mod(a, b): never negative'],
    wrap: [1, 'wrap(a): an angle as -180..180'], sqrt: [1, ''], sin: [1, 'sin(degrees)'], cos: [1, 'cos(degrees)'], tan: [1, 'tan(degrees)'], atan2: [2, 'atan2(y, x): degrees']
  };

  // ---------- formulas ----------
  const cache = new Map();
  const truth = v => typeof v === 'number' ? !Number.isNaN(v) && v !== 0 : !!v;
  const num = v => typeof v === 'number' ? v : typeof v === 'boolean' ? +v : NaN;
  const CALC = {
    or: (e, a, b) => typeof a === 'number' && Number.isNaN(a) || a === '' ? b : a, has: (e, a) => !(typeof a === 'number' && Number.isNaN(a) || a === ''),
    if: (e, c, a, b) => truth(c) ? a : b, min: (e, a, b) => Math.min(num(a), num(b)), max: (e, a, b) => Math.max(num(a), num(b)),
    abs: (e, a) => Math.abs(num(a)), floor: (e, a) => Math.floor(num(a)), ceil: (e, a) => Math.ceil(num(a)),
    round_to: (e, a, b) => Math.floor(num(a) / num(b) + 0.5) * num(b), mod: (e, a, b) => mod(num(a), num(b)), wrap: (e, a) => mod(num(a) + 180, 360) - 180,
    sqrt: (e, a) => Math.sqrt(num(a)), sin: (e, a) => Math.sin(num(a) * Math.PI / 180), cos: (e, a) => Math.cos(num(a) * Math.PI / 180),
    tan: (e, a) => Math.tan(num(a) * Math.PI / 180), atan2: (e, a, b) => Math.atan2(num(a), num(b)) * 180 / Math.PI,
    sensor: (e, n) => { const v = (e.env.sensors || {})[n]; return v === undefined ? NaN : v; },
    drop: (e, r) => e.px(along(e.env.gun, 'drops', num(r))), side: (e, r) => aside(e, e.env.gun, num(r)),
    drop_of: (e, k, r) => e.px(along(flightOf(e.env, k), 'drops', num(r))), side_of: (e, k, r) => aside(e, flightOf(e.env, k), num(r)),
    mg_drop: (e, r) => e.px(along(e.env.mg, 'drops', num(r))), mg_side: (e, r) => aside(e, e.env.mg, num(r)),
    time: (e, r) => along(e.env.gun, 'ticks', num(r)) / 20,
    lead: (e, v, r) => e.px(Math.atan(num(v) / 3.6 * along(e.env.gun, 'ticks', num(r)) / 20 / num(r))),
    tall: (e, h, r) => e.px(Math.atan(num(h) / num(r))), mil: (e, a) => e.px(num(a) * Math.PI / 3000), deg: (e, a) => e.px(num(a) * Math.PI / 180)
  };
  function mod(a, b) { return a - Math.floor(a / b) * b; }
  /** A flight is given every {step} metres (100): between them, 0 at the muzzle, the last value past its end. */
  function along(flight, key, r) {
    const values = flight && flight[key];
    if (!values || !values.length || Number.isNaN(r)) return NaN;
    if (r <= 0) return 0;
    const at = Math.min(r / (flight.step || 100), values.length), i = Math.floor(at), a = i === 0 ? 0 : values[i - 1];
    return at === i ? a : a + (values[i] - a) * (at - i);
  }
  /** The mount brings the barrel onto the cross at the set range: marks stand aside from there. */
  function converged(env, gun) { if (gun === env.mg && env.gun && env.gun.sides.length) gun = env.gun; const r = env.data.range, s = gun && r > 0 ? along(gun, 'sides', r) : 0; return Number.isNaN(s) ? 0 : s; }

  // ---------- range scales ----------
  const SCALES = ['ranges', 'every', 'last', 'room', 'gap', 'side', 'show', 'zero'], FINER = [1, 0.5, 0.2, 0.1, 0.05, 0.02], COARSER = [2, 5, 10];
  const nice = v => { while (v >= 100) v /= 10; return [10, 20, 25, 50].some(q => Math.abs(v - q) < 1e-6); };
  /**
   * The ranges a scale marks with this flight: [{r, level}], level 0 the long marks. m.every: metres between the marks
   * of each level, long first, as on the real sight; a round that falls or stops sooner gets the same marks at finer
   * ranges, a flat one coarser. Left out: what the round does not reach, what leaves m.room [behind, ahead] of the zero
   * line, and what stands closer than m.gap [ticks, long marks]. A sight far from the barrel sees near ranges fold back
   * over the far ones: of those only long marks stay, where there is room. set: the side angle taken off at the range
   * set; m.side: how far marks may go [left, right], as their figure is held.
   */
  function ranges(flight, px, m, set = 0) {
    const unit = flight.step || 100, end = flight.drops.length * unit, [left, right] = m.side || [Infinity, Infinity], [behind, ahead] = m.room || [540, 540], [tick, long] = m.gap || [3, 12], last = m.last || end;
    const seen = r => {
      if (r < unit || r > end) return null;
      const y = px(along(flight, 'drops', r)), x = px(along(flight, 'sides', r) - set);
      return y >= -behind && y <= ahead && !Number.isNaN(x) ? [Math.max(-left, Math.min(right, x)), y] : null;
    };
    let reach = 0, turn = 0, least = Infinity;
    for (let i = 4; i <= flight.drops.length * 4; i++) {
      const r = i * unit / 4, p = seen(r);
      if (!p) continue;
      reach = r;
      if (p[1] < least) { least = p[1]; turn = r; }
    }
    const zero = m.zero !== false && !m.show ? [{ r: 0, level: 0 }] : [];
    if (!reach) return zero;
    if (turn <= unit) turn = 0;
    reach = Math.min(reach, last);
    const fits = f => f === 1 || m.every.every(v => nice(v * f)), want = Math.min(3, last / m.every[0]);
    let k = 1;
    for (const f of FINER) if (fits(f)) { k = f; if (reach / (m.every[0] * f) >= want - 1e-6) break; }
    const steps = f => m.every.map(v => Math.round(v * f * 1000) / 1000);
    /** How far apart marks this many metres apart stand on the whole. */
    const space = s => {
      const a = Math.ceil(Math.max(turn, unit) / s - 1e-6), b = Math.floor(reach / s + 1e-6), p = seen(a * s), q = seen(b * s);
      return b > a && p && q ? (q[1] - p[1]) / (b - a) : Infinity;
    };
    const tight = f => space(steps(f).at(-1)) < tick * 0.75 || space(steps(f)[0]) < long * 0.75;
    if (k === 1 && tight(1)) for (const f of COARSER) if (fits(f) && reach / (m.every[0] * f) >= 1) { k = f; if (!tight(f)) break; }
    const [L, ...finer] = steps(k), marks = new Map([[0, 0]]), at = [[0, 0]];
    for (let i = Math.floor(reach / L + 1e-6); i >= 1; i--) {
      const p = seen(i * L);
      if (!p || !at.every((q, j) => Math.abs(p[1] - q[1]) >= long || j > 0 && Math.abs(p[0] - q[0]) >= 3 * long)) continue;
      at.push(p); marks.set(i * L, 0);
    }
    for (let i = 0; i * L < reach; i++) {
      if (!marks.has(i * L) || i * L < turn || (i + 1) * L <= reach && !marks.has((i + 1) * L)) continue;
      for (let level = 1; level <= finer.length; level++) {
        const s = finer[level - 1], n = Math.round(L / s), found = [], ys = [i ? seen(i * L)[1] : 0];
        for (let j = i * n + 1; j < (i + 1) * n; j++) {
          const p = j * s <= reach && seen(j * s);
          if (p) { found.push(j * s); ys.push(p[1]); }
        }
        if (marks.has((i + 1) * L)) ys.push(seen((i + 1) * L)[1]);
        if (!ys.every((y, j) => !j || y - ys[j - 1] >= tick)) break;
        for (const r of found) if (!marks.has(r)) marks.set(r, level);
      }
    }
    marks.delete(0);
    return zero.concat([...marks].map(([r, level]) => ({ r, level })).filter(q => m.show === undefined || q.level === m.show).sort((a, b) => a.r - b.r));
  }

  function flightOf(env, kind) { return (env.kinds || {})[kind] || (env.data.round === kind ? env.gun : { drops: [], sides: [], ticks: [] }); }
  function aside(e, gun, r) { return r <= 0 ? 0 : e.px(along(gun, 'sides', r) - converged(e.env, gun)); }

  function lex(src) {
    const out = [], re = /\s*(?:(\d+\.?\d*(?:[eE][-+]?\d+)?|\.\d+)|([\p{L}_][\p{L}\p{N}_]*)|'([^']*)'|"([^"]*)"|(&&|\|\||==|!=|<>|<=|>=|[-+*\/%<>=!?:(),]))/uy;
    let at = 0;
    while (at < src.length) {
      if (/^\s*$/.test(src.slice(at))) break;
      re.lastIndex = at;
      const m = re.exec(src);
      if (!m) throw new Error(`cannot read "${src.slice(at).trim().slice(0, 12)}"`);
      at = re.lastIndex;
      out.push(m[1] !== undefined ? ['n', +m[1]] : m[2] !== undefined ? ['id', m[2]] : m[3] !== undefined ? ['s', m[3]] : m[4] !== undefined ? ['s', m[4]] : ['op', m[5]]);
    }
    return out;
  }
  /** Compiles a formula; {run(ctx), names, calls}. */
  function compile(src) {
    if (cache.has(src)) return cache.get(src);
    const t = lex(src), names = new Set();
    let i = 0;
    const op = (...o) => t[i] && (t[i][0] === 'op' || t[i][0] === 'id') && o.includes(t[i][1]) ? t[i++][1] : null;
    const need = o => { if (!op(o)) throw new Error(`"${o}" expected in "${src}"`); };
    const bin = (next, table) => () => {
      let a = next();
      for (let o; (o = op(...Object.keys(table)));) { const l = a, r = next(), f = table[o]; a = c => f(l(c), r(c)); }
      return a;
    };
    const eq = (a, b) => typeof a === 'string' || typeof b === 'string' ? String(a) === String(b) : num(a) === num(b);
    const primary = () => {
      const k = t[i++];
      if (!k) throw new Error(`"${src}" ends too early`);
      if (k[0] === 'n' || k[0] === 's') return () => k[1];
      if (k[0] === 'op' && k[1] === '(') { const e = ternary(); need(')'); return e; }
      if (k[0] !== 'id') throw new Error(`"${k[1]}" is out of place in "${src}"`);
      if (k[1] === 'true' || k[1] === 'false') return () => k[1] === 'true';
      if (op('(')) {
        const args = [];
        if (!op(')')) { do args.push(ternary()); while (op(',')); need(')'); }
        const f = CALC[k[1]];
        if (!f) throw new Error(`no function "${k[1]}"${near(k[1], Object.keys(FUNCS))}`);
        if (args.length !== FUNCS[k[1]][0]) throw new Error(`${k[1]}() takes ${FUNCS[k[1]][0]} value(s), not ${args.length}`);
        return c => f(c, ...args.map(a => a(c)));
      }
      names.add(k[1]);
      return c => c.get(k[1]);
    };
    const unary = () => op('-') ? (a => c => -num(a(c)))(unary()) : op('+') ? unary() : op('!', 'not') ? (a => c => !truth(a(c)))(unary()) : primary();
    const mul = bin(unary, { '*': (a, b) => num(a) * num(b), '/': (a, b) => num(a) / num(b), '%': (a, b) => mod(num(a), num(b)) });
    const add = bin(mul, { '+': (a, b) => typeof a === 'string' || typeof b === 'string' ? print(a) + print(b) : num(a) + num(b), '-': (a, b) => num(a) - num(b) });
    const cmp = bin(add, { '<': (a, b) => num(a) < num(b), '>': (a, b) => num(a) > num(b), '<=': (a, b) => num(a) <= num(b), '>=': (a, b) => num(a) >= num(b),
      '==': eq, '=': eq, '!=': (a, b) => !eq(a, b), '<>': (a, b) => !eq(a, b) });
    const and = bin(cmp, { '&&': (a, b) => truth(a) && truth(b), and: (a, b) => truth(a) && truth(b) });
    const or = bin(and, { '||': (a, b) => truth(a) || truth(b), or: (a, b) => truth(a) || truth(b) });
    const ternary = () => {
      const c = or();
      if (!op('?')) return c;
      const a = ternary(); need(':'); const b = ternary();
      return x => truth(c(x)) ? a(x) : b(x);
    };
    const run = ternary();
    if (i < t.length) throw new Error(`"${t[i][1]}" is out of place in "${src}"`);
    const made = { run, names };
    cache.set(src, made);
    return made;
  }
  function print(v, format) {
    if (typeof v === 'string') return v;
    if (typeof v === 'boolean') return v ? 'yes' : 'no';
    format = (format || '').replace(/^(\+?)0([1-9])$/, (_, plus, n) => plus + '0'.repeat(+n)); // 04 as other languages write 0000
    const [whole, part = ''] = format.replace('+', '').split('.');
    if (Number.isNaN(v) || !Number.isFinite(v)) return '-'.repeat(Math.max(1, whole.length)) ;
    if (!format) return String(Math.round(v * 100) / 100);
    const p = Math.pow(10, part.length), n = Math.floor(Math.abs(v) * p + 0.5) / p;
    const text = n.toFixed(part.length).padStart(whole.length + (part ? part.length + 1 : 0), '0');
    return (v < 0 && n > 0 ? '-' : (format || '').startsWith('+') ? '+' : '') + text;
  }
  const HOLE = /\{([^{}]*)\}/g, FORMAT = /^([^]*):\s*(\+?0\d*(?:\.0+)?)$/;
  /** A hole's formula and number format; "a ? 1 : 0" has no format though it ends like one. */
  function hole(h) { const f = FORMAT.exec(h); if (f) try { compile(f[1]); return [f[1], f[2]]; } catch (e) { /* the whole is the formula */ } return [h, '']; }
  function holes(text) { return [...text.matchAll(HOLE)].map(m => hole(m[1])[0]); }
  function fill(text, c) {
    return text.replace(HOLE, (_, h) => { const [f, format] = hole(h); return print(compile(f).run(c), format); });
  }
  function near(word, list) {
    let best = null, d = 4;
    for (const w of list) { const x = distance(word.toLowerCase(), w.toLowerCase()); if (x < d) { d = x; best = w; } }
    return best ? `; did you mean "${best}"?` : '';
  }
  function distance(a, b) {
    let row = [...Array(b.length + 1).keys()];
    for (let i = 1; i <= a.length; i++) { const next = [i]; for (let j = 1; j <= b.length; j++) next[j] = Math.min(row[j] + 1, next[j - 1] + 1, row[j - 1] + (a[i - 1] !== b[j - 1])); row = next; }
    return row[b.length];
  }

  // ---------- the file ----------
  const COMMON = ['type', 'note', 'color', 'opacity', 'width', 'steps', 'drawn_at', 'when', 'place', 'repeat', 'let', 'move', 'turn', 'mirror', 'scale', 'clip'];
  /** type: [needed fields, other fields]. */
  const TYPES = {
    line: [['from', 'to'], []], lines: [['lines'], []], path: [['points'], ['closed', 'fill']], box: [['box'], ['fill']], boxes: [['boxes'], []],
    circle: [['at', 'r'], ['fill', 'arc', 'ry']], text: [['at', 'text'], ['size', 'align', 'max_width']], image: [['texture', 'box'], []]
  };
  const TOP = { name: 0, note: 0, crew: ['gunner', 'commander', 'station'], zoom: 0, smooth_zoom: 0, grows: 0, fixed_width: 0, picture: 0, tv: 0, look: 0, color: 0, manual_elevation: 0, vars: 0, elements: 0 };
  const PLACES = ['reticle', 'screen', 'target', 'lead', 'gaze'];
  const PICTURES = ['full', 'round', 'rounded'];
  const TEXTURE = /^([a-z0-9_.-]+:[a-z0-9_.\/-]+|textures\/[a-z0-9_]+\.png)$/;
  const COLOR = /^(#[0-9a-fA-F]{6}|palette)$/;

  /** {field: [smallest, largest]} of `look.day`; `tint` is a colour besides. */
  const DAY_LOOK = { saturation: [0, 2], lift: [-1, 1], gain: [0, 4], grain: [0, 1], vignette: [0, 1] };

  function checkLook(look, say) {
    const object = v => v && typeof v === 'object' && !Array.isArray(v), hex = v => typeof v === 'string' && /^#[0-9a-fA-F]{6}$/.test(v);
    const fields = (v, path, known) => {
      if (!object(v)) { say(path, 'must be an object {...}'); return false; }
      for (const k of Object.keys(v)) if (!known.includes(k)) say(`${path}.${k}`, `unknown field${near(k, known)}`);
      return true;
    };
    if (!fields(look, 'look', ['day', 'thermal'])) return;
    if (look.day !== undefined && fields(look.day, 'look.day', [...Object.keys(DAY_LOOK), 'tint'])) {
      for (const [k, [min, max]] of Object.entries(DAY_LOOK)) {
        const v = look.day[k];
        if (v !== undefined && !(typeof v === 'number' && v >= min && v <= max)) say(`look.day.${k}`, `must be a number from ${min} to ${max}`);
      }
      if (look.day.tint !== undefined && !hex(look.day.tint)) say('look.day.tint', 'must look like "#RRGGBB"');
    }
    if (look.thermal !== undefined && fields(look.thermal, 'look.thermal', ['colors'])) {
      const c = look.thermal.colors;
      if (!Array.isArray(c) || c.length < 2 || c.length > 8 || !c.every(hex)) say('look.thermal.colors', 'must be 2 to 8 colours "#RRGGBB", from cold to hot');
    }
  }

  /** Problems of a sight as [{path, text}], for the one who wrote it. */
  function check(spec) {
    const bad = [], say = (path, text) => bad.push({ path, text });
    if (!spec || typeof spec !== 'object' || Array.isArray(spec)) { say('', 'the answer must be one JSON object {...}'); return bad; }
    for (const k of Object.keys(spec)) if (!(k in TOP)) say(k, `unknown field${near(k, Object.keys(TOP))}`);
    if (!Array.isArray(spec.zoom) || !spec.zoom.length || spec.zoom.some(z => typeof z !== 'number' || z <= 0)) say('zoom', 'must be a list of magnifications, for example [4, 12]');
    else if (spec.zoom.some((z, i) => i && z <= spec.zoom[i - 1])) say('zoom', 'must grow: [4, 12], not [12, 4]');
    if (spec.crew !== undefined && !TOP.crew.includes(spec.crew)) say('crew', `must be one of ${TOP.crew.join(', ')}`);
    if (spec.picture !== undefined && typeof spec.picture !== 'number' && !PICTURES.includes(spec.picture) && !TEXTURE.test(spec.picture)) say('picture', `must be ${PICTURES.map(p => `"${p}"`).join(', ')} or width/height such as 1.333`);
    if (spec.color !== undefined && !COLOR.test(spec.color)) say('color', 'must look like "#RRGGBB" or "palette"');
    if (spec.look !== undefined) checkLook(spec.look, say);
    const known = new Set(Object.keys(DATA));
    const formula = (path, v, extra, wanted) => {
      if (typeof v === 'number') { if (!Number.isFinite(v)) say(path, 'is not a number'); return; }
      if (typeof v === 'boolean' && wanted === 'cond') return;
      if (typeof v !== 'string') return say(path, `must be a number or a formula in quotes, not ${JSON.stringify(v)}`);
      try { for (const n of compile(v).names) if (!known.has(n) && !extra.has(n)) say(path, `no value "${n}"${near(n, [...known, ...extra])}`); }
      catch (e) { say(path, e.message); }
    };
    const vars = new Set();
    for (const [k, v] of Object.entries(spec.vars || {})) { formula(`vars.${k}`, v, vars); vars.add(k); }
    if (!Array.isArray(spec.elements)) { say('elements', 'must be a list of figures [...]'); return bad; }
    const point = (path, v, extra, n = 2) => {
      if (!Array.isArray(v) || v.length !== n) return say(path, `must be ${n} numbers, for example [${n === 2 ? '0, 40' : n === 3 ? '0, 40, 10' : '-10, -5, 10, 5'}]`);
      v.forEach((x, i) => formula(`${path}[${i}]`, x, extra));
    };
    spec.elements.forEach((e, at) => {
      const p = `elements[${at}]`;
      if (!e || typeof e !== 'object') return say(p, 'must be an object {...}');
      const type = TYPES[e.type];
      if (!type) return say(`${p}.type`, `no figure "${e.type}"; there are ${Object.keys(TYPES).join(', ')}${near(String(e.type), Object.keys(TYPES))}`);
      for (const k of type[0]) if (e[k] === undefined) say(p, `a ${e.type} needs "${k}"`);
      for (const k of Object.keys(e)) if (![...COMMON, ...type[0], ...type[1]].includes(k)) say(`${p}.${k}`, `a ${e.type} has no such field${near(k, [...COMMON, ...type[0], ...type[1]])}`);
      const extra = new Set(vars);
      for (const [k, r] of Object.entries(e.repeat || {})) {
        if (Array.isArray(r) && r.length === 3) { r.forEach((x, i) => formula(`${p}.repeat.${k}[${i}]`, x, extra)); if (r[2] === 0) say(`${p}.repeat.${k}`, 'the step must not be 0'); }
        else if (r && r.ranges !== undefined) {
          const q = `${p}.repeat.${k}`, pair = v => v === undefined || Array.isArray(v) && v.length === 2 && v.every(x => x >= 0);
          if (!['gun', 'mg', 'AP', 'HEAT', 'HE'].includes(r.ranges)) say(`${q}.ranges`, 'must be "gun", "mg", "AP", "HEAT" or "HE"');
          if (!Array.isArray(r.every) || !r.every.length || !r.every.every((v, i) => v >= 1 && (!i || v < r.every[i - 1] && r.every[0] % v === 0))) say(`${q}.every`, 'must be metres between the marks, long marks first, each a part of the first: [500, 100]');
          if (!pair(r.room)) say(`${q}.room`, 'must be [px behind the zero line, px ahead]'); if (!pair(r.side)) say(`${q}.side`, 'must be [px to the left, px to the right]'); if (!pair(r.gap)) say(`${q}.gap`, 'must be [px between ticks, px between long marks]');
          for (const x of Object.keys(r)) if (!SCALES.includes(x)) say(`${q}.${x}`, `no such field${near(x, SCALES)}`);
        } else if (!(r && Array.isArray(r.in))) say(`${p}.repeat.${k}`, 'must be [from, to, step], {"in": [values]} or {"ranges": "gun", "every": [500, 100]}');
        extra.add(k);
      }
      for (const [k, v] of Object.entries(e.let || {})) { formula(`${p}.let.${k}`, v, extra); extra.add(k); }
      if (e.when !== undefined) formula(`${p}.when`, e.when, extra, 'cond');
      if (e.place !== undefined && !PLACES.includes(e.place)) say(`${p}.place`, `must be one of ${PLACES.join(', ')}`);
      if (e.color !== undefined && !COLOR.test(e.color)) say(`${p}.color`, 'must look like "#RRGGBB" or "palette"');
      if (e.mirror !== undefined && !['x', 'y', 'xy'].includes(e.mirror)) say(`${p}.mirror`, 'must be "x" (copy left-right), "y" (copy up-down) or "xy"');
      if (e.steps !== undefined && (!Array.isArray(e.steps) || e.steps.some(s => !(s >= 1 && s <= (spec.zoom || []).length)))) say(`${p}.steps`, `must be a list of zoom step numbers from 1 to ${(spec.zoom || []).length}`);
      for (const k of ['width', 'opacity', 'scale', 'drawn_at', 'r', 'size', 'max_width']) if (e[k] !== undefined && [...COMMON, ...type[0], ...type[1]].includes(k)) formula(`${p}.${k}`, e[k], extra);
      if (e.turn !== undefined) { if (typeof e.turn !== 'object') say(`${p}.turn`, 'must be {"by": degrees, "about": [x, y]}'); else { formula(`${p}.turn.by`, e.turn.by, extra); if (e.turn.about) point(`${p}.turn.about`, e.turn.about, extra); } }
      if (e.move !== undefined) point(`${p}.move`, e.move, extra);
      if (e.clip !== undefined) for (const [i, c] of (Array.isArray(e.clip) ? e.clip : [e.clip]).entries()) { if (c && c.box) point(`${p}.clip[${i}].box`, c.box, extra, 4); else if (c && c.circle) point(`${p}.clip[${i}].circle`, c.circle, extra, 3); else if (c && c.ellipse) point(`${p}.clip[${i}].ellipse`, c.ellipse, extra, 4); else say(`${p}.clip`, 'must be {"box": [x0, y0, x1, y1]} or {"circle": [x, y, r]} or {"ellipse": [x, y, rx, ry]}, or a list of them'); }
      for (const k of ['from', 'to', 'at', 'arc']) if (e[k] !== undefined) point(`${p}.${k}`, e[k], extra);
      if (e.type === 'image' && !TEXTURE.test(e.texture)) say(`${p}.texture`, 'must be "textures/name.png", small latin letters, digits and _');
      if (e.box !== undefined) point(`${p}.box`, e.box, extra, 4);
      if (e.type === 'path' && e.points) { if (!Array.isArray(e.points) || e.points.length < 2) say(`${p}.points`, 'must be a list of points [[x, y], [x, y], ...]'); else e.points.forEach((q, i) => point(`${p}.points[${i}]`, q, extra)); }
      if (e.type === 'lines' && e.lines) { if (!Array.isArray(e.lines)) say(`${p}.lines`, 'must be a list [[x0, y0, x1, y1, width], ...]'); else e.lines.forEach((q, i) => { if (!Array.isArray(q) || q.length < 4 || q.length > 5) say(`${p}.lines[${i}]`, 'must be [x0, y0, x1, y1] or [x0, y0, x1, y1, width]'); else q.forEach((x, j) => formula(`${p}.lines[${i}][${j}]`, x, extra)); }); }
      if (e.type === 'boxes' && e.boxes) { if (!Array.isArray(e.boxes)) say(`${p}.boxes`, 'must be a list [[x0, y0, x1, y1], ...]'); else e.boxes.forEach((q, i) => point(`${p}.boxes[${i}]`, q, extra, 4)); }
      if (e.type === 'text' && typeof e.text === 'string') { for (const h of holes(e.text)) formula(`${p}.text`, h, extra); if (e.align && !['left', 'center', 'right'].includes(e.align)) say(`${p}.align`, 'must be left, center or right'); }
      else if (e.type === 'text') say(`${p}.text`, 'must be a string');
    });
    return bad;
  }

  // ---------- drawing ----------
  /**
   * The figures of a sight now, in pixels of a 1080 px high screen from its centre, y down:
   * line {x0 y0 x1 y1 w}, box {x0 y0 x1 y1}, ring {x y r w a0 a1}, poly {points}, text {x y s h align}, image {x0 y0 x1 y1}.
   * env: {data, zoom, step, gun: {drops, sides, ticks}, mg, shift: y of the reticle, points: {target, lead, gaze}, palette}.
   */
  function scene(spec, env) {
    const out = [], steps = spec.zoom;
    const step = env.step || 1, zoom = env.zoom || steps[step - 1];
    const base = { ...env.data, zoom, step, fov: 2 * Math.atan(Math.tan(APPARENT) / zoom) * 180 / Math.PI };
    const context = (vars, scale) => ({
      env: { ...env, data: base }, px: a => Math.tan(a) * HALF * zoom / Math.tan(APPARENT) / scale,
      get: n => n in vars ? vars[n] : n in base ? base[n] === null || base[n] === undefined ? NaN : base[n] : NaN
    });
    const val = (v, c, d) => v === undefined ? d : typeof v === 'string' ? compile(v).run(c) : v;
    for (const e of spec.elements) {
      if (e.steps && !e.steps.includes(step)) continue;
      const place = e.place || 'reticle', inReticle = place === 'reticle';
      const drawn = val(e.drawn_at, context({}, 1), steps[(e.steps ? e.steps[0] : 1) - 1]);
      const origin = inReticle ? [0, env.shift || 0] : place === 'screen' ? [0, 0] : env.points && env.points[place];
      if (!origin) continue;
      let left = MAX_COPIES;
      const loops = Object.entries(e.repeat || {});
      const run = (i, vars) => {
        if (i < loops.length) {
          const [name, r] = loops[i];
          if (Array.isArray(r)) {
            const c = context(vars, 1), a = num(val(r[0], c)), b = num(val(r[1], c)), d = num(val(r[2], c));
            const n = Math.floor((b - a) / d + 1e-6);
            for (let k = 0; k <= n && left > 0; k++) run(i + 1, { ...vars, [name]: a + k * d });
          } else if (r.ranges) {
            const c = context(vars, (spec.grows && inReticle ? zoom / drawn : 1) * num(val(e.scale, context(vars, 1), 1)));
            const flight = r.ranges === 'gun' ? env.gun : r.ranges === 'mg' ? env.mg : flightOf(env, r.ranges);
            for (const q of ranges(flight, c.px, r, converged({ ...env, data: base }, flight))) run(i + 1, { ...vars, [name]: q.r });
          } else for (const v of r.in) run(i + 1, { ...vars, [name]: v });
          return;
        }
        if (left-- <= 0) return;
        const vs = { ...vars, drawn_zoom: drawn };
        const scale = (spec.grows && inReticle ? zoom / drawn : 1) * num(val(e.scale, context(vs, 1), 1));
        const c = context(vs, scale);
        for (const [k, v] of Object.entries(spec.vars || {})) vs[k] = val(v, c);
        for (const [k, v] of Object.entries(e.let || {})) vs[k] = val(v, c);
        if (e.when !== undefined && !truth(val(e.when, c))) return;
        copies(e, c, scale, origin);
      };
      const copies = (e, c, s, o) => {
        const N = (v, d) => num(val(v, c, d));
        const color = e.color || spec.color || '#000000', alpha = N(e.opacity, 1);
        const w = N(e.width, 2), ws = spec.fixed_width && inReticle ? num(val(e.scale, c, 1)) : s;
        const turn = e.turn ? N(e.turn.by) : 0, about = e.turn && e.turn.about ? e.turn.about.map(v => N(v)) : [0, 0];
        const move = e.move ? e.move.map(v => N(v)) : [0, 0];
        const windows = e.clip ? (Array.isArray(e.clip) ? e.clip : [e.clip]).map(q => (q.box ? corners(...q.box.map(v => N(v))) : q.ellipse ? oval(...q.ellipse.map(v => N(v))) : disc(...q.circle.map(v => N(v)))).map(([x, y]) => [o[0] + x * s, o[1] + y * s])) : null;
        const cs = Math.cos(turn * Math.PI / 180), sn = Math.sin(turn * Math.PI / 180);
        for (const [mx, my] of ({ x: [[1, 1], [-1, 1]], y: [[1, 1], [1, -1]], xy: [[1, 1], [-1, 1], [1, -1], [-1, -1]] })[e.mirror] || [[1, 1]]) {
          const P = (x, y) => {
            x *= mx; y *= my;
            if (turn) { const dx = x - about[0], dy = y - about[1]; x = about[0] + dx * cs - dy * sn; y = about[1] + dx * sn + dy * cs; }
            x += move[0]; y += move[1];
            return [o[0] + x * s, o[1] + y * s];
          };
          const push = p => { if (windows) return cut(p); put(p); };
          /** What of a figure is seen through the windows, as filled shapes; a text goes when its middle is outside. */
          const cut = p => {
            if (p.k === 'text' || p.k === 'image') { const at = p.k === 'text' ? [p.x, p.y] : [(p.x0 + p.x1) / 2, (p.y0 + p.y1) / 2]; if (windows.every(w => inside(at, w))) put(p); return; }
            for (const shape of outline(p)) { let q = shape; for (const w of windows) q = through(q, w); if (q.length > 2) put({ k: 'poly', points: q }); }
          };
          const put = p => { if (Object.values(p).flat(2).every(v => typeof v !== 'number' || Number.isFinite(v)) && alpha > 0) out.push({ ...p, color, alpha }); };
          const line = (a, b, d, f, lw) => { const p = P(a, b), q = P(d, f); push({ k: 'line', x0: p[0], y0: p[1], x1: q[0], y1: q[1], w: lw * ws }); };
          const XY = v => v.map(x => N(x));
          if (e.type === 'line') line(...XY(e.from), ...XY(e.to), w);
          else if (e.type === 'lines') for (const l of e.lines) { const v = XY(l); line(v[0], v[1], v[2], v[3], v.length > 4 ? v[4] : w); }
          else if (e.type === 'path') {
            const pts = e.points.map(q => XY(q));
            if (e.fill) push({ k: 'poly', points: pts.map(q => P(q[0], q[1])) });
            else for (let i = 0; i < pts.length - (e.closed ? 0 : 1); i++) line(...pts[i], ...pts[(i + 1) % pts.length], w);
          } else if (e.type === 'box' || e.type === 'boxes') for (const q of e.type === 'box' ? [e.box] : e.boxes) {
            const b = XY(q);
            if (e.fill === false) { line(b[0], b[1], b[2], b[1], w); line(b[2], b[1], b[2], b[3], w); line(b[2], b[3], b[0], b[3], w); line(b[0], b[3], b[0], b[1], w); }
            else if (turn) push({ k: 'poly', points: [P(b[0], b[1]), P(b[2], b[1]), P(b[2], b[3]), P(b[0], b[3])] });
            else { const p = P(b[0], b[1]), q = P(b[2], b[3]); push({ k: 'box', x0: Math.min(p[0], q[0]), y0: Math.min(p[1], q[1]), x1: Math.max(p[0], q[0]), y1: Math.max(p[1], q[1]) }); }
          }
          else if (e.type === 'circle' && e.ry !== undefined) {
            const q = oval(N(e.at[0]), N(e.at[1]), N(e.r), N(e.ry)).map(([x, y]) => P(x, y));
            if (e.fill) push({ k: 'poly', points: q }); else q.forEach((a, i) => { const b = q[(i + 1) % q.length]; push({ k: 'line', x0: a[0], y0: a[1], x1: b[0], y1: b[1], w: w * ws }); });
          } else if (e.type === 'circle') {
            const at = XY(e.at), r = N(e.r), p = P(at[0], at[1]);
            let [a0, a1] = e.arc ? XY(e.arc) : [0, 360];
            if (mx < 0) [a0, a1] = [-a1, -a0];
            if (my < 0) [a0, a1] = [180 - a1, 180 - a0];
            push(e.fill ? { k: 'ring', x: p[0], y: p[1], r: r * s / 2, w: r * s, a0: a0 + turn, a1: a1 + turn } : { k: 'ring', x: p[0], y: p[1], r: r * s, w: w * ws, a0: a0 + turn, a1: a1 + turn });
          } else if (e.type === 'text') {
            const at = XY(e.at), p = P(at[0], at[1]), text = fill(e.text, c);
            if (text.trim()) push({ k: 'text', x: p[0], y: p[1], s: text, h: N(e.size, 20) * s, align: e.align || 'center', turn: turn || 0, room: e.max_width === undefined ? 0 : N(e.max_width) * s });
          } else if (e.type === 'image') { const b = XY(e.box), p = P(b[0], b[1]), q = P(b[2], b[3]); push({ k: 'image', x0: p[0], y0: p[1], x1: q[0], y1: q[1], texture: e.texture }); }
        }
      };
      run(0, {});
    }
    return out;
  }

  const corners = (x0, y0, x1, y1) => [[Math.min(x0, x1), Math.min(y0, y1)], [Math.max(x0, x1), Math.min(y0, y1)], [Math.max(x0, x1), Math.max(y0, y1)], [Math.min(x0, x1), Math.max(y0, y1)]];
  const ARC = 72;
  const spot = (x, y, r, a) => [x + r * Math.sin(a * Math.PI / 180), y - r * Math.cos(a * Math.PI / 180)];
  const oval = (x, y, a, b) => Array.from({ length: ARC }, (_, i) => { const t = 2 * Math.PI * i / ARC; return [x + a * Math.sin(t), y - b * Math.cos(t)]; });
  const disc = (x, y, r) => Array.from({ length: ARC }, (_, i) => spot(x, y, r, 360 * i / ARC));
  /** A figure as convex filled shapes, corners clockwise on the screen. */
  function outline(p) {
    if (p.k === 'box') return [corners(p.x0, p.y0, p.x1, p.y1)];
    if (p.k === 'poly') return [clockwise(p.points)];
    if (p.k === 'line') { const l = Math.hypot(p.x1 - p.x0, p.y1 - p.y0); if (!(l > 1e-6)) return []; const nx = -(p.y1 - p.y0) / l * p.w / 2, ny = (p.x1 - p.x0) / l * p.w / 2; return [clockwise([[p.x0 + nx, p.y0 + ny], [p.x1 + nx, p.y1 + ny], [p.x1 - nx, p.y1 - ny], [p.x0 - nx, p.y0 - ny]])]; }
    if (p.w >= p.r * 2 - 1e-6 && p.a1 - p.a0 >= 360 - 1e-6) return [disc(p.x, p.y, p.r * 2)];
    const n = Math.max(1, Math.ceil((p.a1 - p.a0) / (360 / ARC))), at = (r, i) => spot(p.x, p.y, r, p.a0 + (p.a1 - p.a0) * i / n), inn = Math.max(0, p.r - p.w / 2), out = p.r + p.w / 2;
    return Array.from({ length: n }, (_, i) => clockwise([at(out, i), at(out, i + 1), at(inn, i + 1), at(inn, i)]));
  }
  function clockwise(q) { let a = 0; for (let i = 0; i < q.length; i++) { const [x0, y0] = q[i], [x1, y1] = q[(i + 1) % q.length]; a += x0 * y1 - x1 * y0; } return a < 0 ? [...q].reverse() : q; }
  const side = (p, a, b) => (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]);
  const inside = (p, w) => w.every((a, i) => side(p, a, w[(i + 1) % w.length]) >= 0);
  /** A shape cut to a convex window. */
  function through(shape, window) {
    let q = shape;
    for (let i = 0; i < window.length && q.length; i++) {
      const a = window[i], b = window[(i + 1) % window.length], next = [];
      for (let j = 0; j < q.length; j++) {
        const p = q[j], n = q[(j + 1) % q.length], u = side(p, a, b), v = side(n, a, b);
        if (u > -1e-6) next.push(p);
        if (u > 1e-6 && v < -1e-6 || u < -1e-6 && v > 1e-6) next.push([p[0] + (n[0] - p[0]) * u / (u - v), p[1] + (n[1] - p[1]) * u / (u - v)]);
      }
      q = next;
    }
    return q;
  }

  /** A flight for the preview, stepped as CBC does: m/s, drag, gravity a tick; the sight's place from the muzzle, blocks up and to the right of it. */
  function flight(speed, drag = 0.01, gravity = 0.05, above = 1.5, beside = 0.5, count = 40, step = 100) {
    const drops = [], sides = [], ticks = [];
    let x = 0, y = 0, vx = speed / 20, vy = 0, t = 0;
    for (let i = 1; i <= count; i++) {
      let was = [x, y], end = false;
      while (x < i * step && !(end = t >= 1200 || vy < -0.866 * Math.hypot(vx, vy))) { was = [x, y]; const ax = -drag * vx, ay = -drag * vy - gravity; x += vx + ax / 2; y += vy + ay / 2; vx += ax; vy += ay; t++; }
      if (end) { drops.push(NaN); sides.push(NaN); ticks.push(NaN); continue; }
      const back = x === was[0] ? 0 : (x - i * step) / (x - was[0]);
      drops.push(Math.atan2(above - (y - (y - was[1]) * back), i * step)); sides.push(Math.atan2(-beside, i * step)); ticks.push(t - back);
    }
    return { drops, sides, ticks, step };
  }
  function sample(over = {}, round = 'AP') {
    const data = {}; for (const k in DATA) data[k] = DATA[k][0];
    data.round = round; data.round_local = round;
    data.round_name = { AP: 'APFSDS Shot', HEAT: 'HEAT Shell', HE: 'HE Shell' }[round] || '';
    return { data: { ...data, ...over }, gun: flight({ AP: 420, HEAT: 320, HE: 260 }[round] || 320, 0.0005), mg: flight(300, 0.002, 0.05, 1.2, -0.3, 20), shift: 0,
      kinds: { AP: flight(420, 0.0005), HEAT: flight(320, 0.0005), HE: flight(260, 0.0005) },
      sensors: {}, points: { target: [120, -30], lead: [150, -32], gaze: [60, 20] }, palette: '#101010' };
  }

  return { DATA, FUNCS, TYPES, COMMON, TOP, PLACES, PICTURES, compile, check, scene, sample, flight, ranges, near, holes, APPARENT };
})();
if (typeof module !== 'undefined') module.exports = Sight;
