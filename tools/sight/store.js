// Sights as one zip: on this computer (a folder of such zips) and on catbox.moe. A pack:
//   pack.json              {"format": 1, "id": "leclerc", "name": {"en": .., "ru": ..}, "author": .., "sights": ["day", "thermal"]}
//   sights/<name>.json     the sights
//   preview/<name>.png     what each looks like
//   textures/<name>.png    pictures the sights use as "textures/<name>.png"
// A link carries the zip's SHA-256 after #, so what is fetched is what was shared.
'use strict';
const Store = (() => {
  const FORMAT = 1, NAME = /^[a-z0-9_]{1,40}$/, ENTRY = /^(pack\.json|sights\/[a-z0-9_]{1,40}\.json|(preview|textures)\/[a-z0-9_]{1,40}\.png)$/;
  const MAX_ZIP = 8 << 20, MAX_FILE = 8 << 20, MAX_ALL = 32 << 20, MAX_FILES = 100, PNG = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a];
  const API = 'https://catbox.moe/user/api.php', LINK = /^https:\/\/files\.catbox\.moe\/([a-z0-9]{4,12}\.zip)(?:#([0-9a-f]{64}))?$/;

  const TABLE = Array.from({ length: 256 }, (_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1; return n >>> 0; });
  const crc = b => { let c = ~0; for (const x of b) c = TABLE[(c ^ x) & 255] ^ (c >>> 8); return ~c >>> 0; };
  const text = b => new TextDecoder('utf-8', { fatal: true }).decode(b);

  /** files: {path: bytes}. The same files give the same zip, whenever it is made. */
  function zip(files, deflate) {
    const body = [], list = []; let at = 0;
    for (const name of Object.keys(files).sort()) {
      const data = files[name], small = deflate(data), label = new TextEncoder().encode(name), head = new DataView(new ArrayBuffer(30)), entry = new DataView(new ArrayBuffer(46));
      const common = (v, i) => { v.setUint16(i, 20, true); v.setUint16(i + 2, 0x800, true); v.setUint16(i + 4, 8, true); v.setUint16(i + 6, 0, true); v.setUint16(i + 8, 0x21, true); v.setUint32(i + 10, crc(data), true); v.setUint32(i + 14, small.length, true); v.setUint32(i + 18, data.length, true); v.setUint16(i + 22, label.length, true); };
      head.setUint32(0, 0x04034b50, true); common(head, 4);
      entry.setUint32(0, 0x02014b50, true); entry.setUint16(4, 20, true); common(entry, 6); entry.setUint32(42, at, true);
      body.push(new Uint8Array(head.buffer), label, small); list.push(new Uint8Array(entry.buffer), label); at += 30 + label.length + small.length;
    }
    const end = new DataView(new ArrayBuffer(22)), n = Object.keys(files).length;
    end.setUint32(0, 0x06054b50, true); end.setUint16(8, n, true); end.setUint16(10, n, true); end.setUint32(12, list.reduce((s, b) => s + b.length, 0), true); end.setUint32(16, at, true);
    const all = [...body, ...list, new Uint8Array(end.buffer)], out = new Uint8Array(all.reduce((s, b) => s + b.length, 0));
    let i = 0; for (const b of all) { out.set(b, i); i += b.length; }
    return out;
  }

  /** The files of a pack somebody else may have made: nothing but the paths above, no bombs. inflate(bytes, most) may be async. */
  async function unzip(bytes, inflate) {
    if (bytes.length > MAX_ZIP) throw new Error('the zip is larger than 8 MB');
    const v = new DataView(bytes.buffer, bytes.byteOffset, bytes.length), broken = () => new Error('not a whole zip'); let end = bytes.length - 22;
    while (end >= 0 && v.getUint32(end, true) !== 0x06054b50) end--;
    if (end < 0) throw broken();
    const n = v.getUint16(end + 10, true), files = {}; let at = v.getUint32(end + 16, true), all = 0;
    if (n > MAX_FILES) throw new Error(`more than ${MAX_FILES} files in the zip`);
    try {
      for (let i = 0; i < n; i++) {
        if (v.getUint32(at, true) !== 0x02014b50) throw broken();
        const way = v.getUint16(at + 10, true), sum = v.getUint32(at + 16, true), packed = v.getUint32(at + 20, true), size = v.getUint32(at + 24, true), long = v.getUint16(at + 28, true), from = v.getUint32(at + 42, true);
        const name = text(bytes.subarray(at + 46, at + 46 + long)); at += 46 + long + v.getUint16(at + 30, true) + v.getUint16(at + 32, true);
        if (name.endsWith('/')) continue;
        if (!ENTRY.test(name)) throw new Error(`"${name.slice(0, 60)}" does not belong in a sight pack`);
        if (Object.hasOwn(files, name)) throw new Error(`"${name}" is in the zip twice`);
        if (size > MAX_FILE || (all += size) > MAX_ALL) throw new Error('the pack is too large when unpacked');
        if (v.getUint32(from, true) !== 0x04034b50) throw broken();
        const start = from + 30 + v.getUint16(from + 26, true) + v.getUint16(from + 28, true), raw = bytes.subarray(start, start + packed);
        if (way !== 0 && way !== 8) throw new Error(`"${name}" is packed in an unknown way`);
        const data = way ? await inflate(raw, size) : raw.slice();
        if (data.length !== size || crc(data) !== sum) throw new Error(`"${name}" is damaged`);
        files[name] = data;
      }
    } catch (e) { throw e instanceof RangeError ? broken() : e; }
    return files;
  }

  const json = (files, name) => { try { return JSON.parse(text(files[name]).replace(/^\uFEFF/, '')); } catch (e) { throw new Error(`${name}: ${e.message}`); } };
  /** Pictures a sight takes from its own pack. */
  const textures = spec => [spec.picture, ...(spec.elements || []).map(e => e && e.texture)].filter(t => typeof t === 'string' && t.startsWith('textures/'));

  /** {pack, sights: {name: spec}} of a pack's files; throws with everything that is wrong. */
  function look(files, check) {
    if (!files['pack.json']) throw new Error('no pack.json in the zip');
    const pack = json(files, 'pack.json'), sights = {}, bad = [];
    if (!pack || !(pack.format >= 1)) throw new Error('pack.json has no "format"');
    if (pack.format > FORMAT) throw new Error(`made by a newer version (format ${pack.format}, known ${FORMAT})`);
    if (!NAME.test(pack.id)) bad.push('pack.json: "id" must be small latin letters, digits and _');
    if (!Array.isArray(pack.sights) || !pack.sights.length || !pack.sights.every(n => NAME.test(n))) throw new Error('pack.json: "sights" must list the names of the sights');
    for (const n of pack.sights) {
      if (!files[`sights/${n}.json`]) { bad.push(`sights/${n}.json is missing`); continue; }
      sights[n] = json(files, `sights/${n}.json`);
      for (const p of check(sights[n])) bad.push(`sights/${n}.json: ${p.path}: ${p.text}`);
      for (const t of textures(sights[n])) if (!files[t]) bad.push(`sights/${n}.json: no ${t} in the pack`);
    }
    for (const n of Object.keys(files)) if (n.endsWith('.png') && !PNG.every((b, i) => files[n][i] === b)) bad.push(`${n} is not a PNG`);
    if (bad.length) throw new Error(bad.slice(0, 20).join('\n'));
    return { pack, sights };
  }
  return { FORMAT, NAME, API, LINK, MAX_ZIP, zip, unzip, look, textures };
})();

if (typeof module !== 'undefined') {
  const fs = require('fs'), path = require('path'), zlib = require('zlib'), { createHash } = require('crypto'), Sight = require('./core.js');
  const inflate = (b, most) => zlib.inflateRawSync(b, { maxOutputLength: Math.max(1, most) }), hash = b => createHash('sha256').update(b).digest('hex');
  const folder = () => process.env.SIGHT_LIBRARY || path.join(__dirname, 'library'), place = id => path.join(folder(), `${id}.sight.zip`), notes = () => path.join(folder(), 'links.json');
  const links = () => fs.existsSync(notes()) ? JSON.parse(fs.readFileSync(notes(), 'utf8')) : {};
  const open = async bytes => { const files = await Store.unzip(bytes, inflate); return { files, ...Store.look(files, Sight.check) }; };
  const save = (file, bytes) => { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file + '.new', bytes); fs.renameSync(file + '.new', file); };
  const known = id => { if (!Store.NAME.test(id || '')) throw new Error('a pack is named by small latin letters, digits and _'); if (!fs.existsSync(place(id))) throw new Error(`no pack "${id}" in ${folder()}`); return fs.readFileSync(place(id)); };
  const remember = (id, link) => save(notes(), JSON.stringify({ ...links(), [id]: link }, null, 2) + '\n');

  module.exports = {
    ...Store, folder, place, open, known,
    /** sights: {name: file}; preview(spec, name): a PNG. */
    async pack(id, sights, about, preview) {
      if (!Store.NAME.test(id)) throw new Error('a pack is named by small latin letters, digits and _');
      const files = {};
      for (const [n, file] of Object.entries(sights)) {
        const spec = JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, '')); delete spec.note;
        files[`sights/${n}.json`] = Buffer.from(JSON.stringify(spec));
        for (const t of Store.textures(spec)) { const from = path.join(path.dirname(file), t); if (!fs.existsSync(from)) throw new Error(`${file}: no picture ${from}`); files[t] = fs.readFileSync(from); }
        files[`preview/${n}.png`] = preview(spec, n);
      }
      files['pack.json'] = Buffer.from(JSON.stringify({ format: Store.FORMAT, id, ...about, sights: Object.keys(sights) }));
      const bytes = Store.zip(files, b => zlib.deflateRawSync(b, { level: 9 })); await open(bytes); save(place(id), bytes);
      return { file: place(id), size: bytes.length };
    },
    async list() {
      const l = links(), out = [];
      for (const f of fs.existsSync(folder()) ? fs.readdirSync(folder()).filter(f => f.endsWith('.sight.zip')) : []) {
        const id = f.slice(0, -10), bytes = fs.readFileSync(path.join(folder(), f));
        try { const { pack } = await open(bytes); out.push({ id, name: pack.name, sights: pack.sights, size: bytes.length, link: l[id], changed: !!l[id] && !l[id].endsWith(hash(bytes)) }); } catch (e) { out.push({ id, bad: e.message }); }
      }
      return out;
    },
    /** Puts a pack on catbox for anyone with the link; without an account it cannot be taken back. */
    async share(id, api = Store.API) {
      const bytes = known(id); await open(bytes);
      const form = new FormData(); form.set('reqtype', 'fileupload'); if (process.env.CATBOX_USERHASH) form.set('userhash', process.env.CATBOX_USERHASH);
      form.set('fileToUpload', new Blob([bytes], { type: 'application/zip' }), `${id}.zip`);
      const r = await fetch(api, { method: 'POST', body: form, signal: AbortSignal.timeout(60000) }), answer = (await r.text()).trim();
      if (!r.ok || !Store.LINK.test(answer)) throw new Error(`catbox did not take it (${r.status}): ${answer.slice(0, 200)}`);
      const link = `${answer}#${hash(bytes)}`; remember(id, link); return link;
    },
    /** Fetches a shared pack into the folder. load: how a link is read, for tests. */
    async get(link, { replace = false, load = async url => { const r = await fetch(url, { redirect: 'error', signal: AbortSignal.timeout(60000) }); if (!r.ok) throw new Error(`catbox answers ${r.status}`); return r; } } = {}) {
      const m = Store.LINK.exec(link.trim()); if (!m) throw new Error('a link looks like https://files.catbox.moe/abc123.zip#...');
      const r = await load(link.trim().split('#')[0]), parts = []; let size = 0;
      for await (const b of r.body) { if ((size += b.length) > Store.MAX_ZIP) throw new Error('the zip is larger than 8 MB'); parts.push(b); }
      const bytes = Buffer.concat(parts), sum = hash(bytes);
      if (m[2] && m[2] !== sum) throw new Error('the file is not the one that was shared: its SHA-256 differs from the link');
      const { pack } = await open(bytes);
      if (fs.existsSync(place(pack.id)) && hash(fs.readFileSync(place(pack.id))) !== sum && !replace) throw new Error(`another pack "${pack.id}" is in the folder already; add "replace" to put this one in its place`);
      save(place(pack.id), bytes); remember(pack.id, `${link.trim().split('#')[0]}#${sum}`);
      return { pack, file: place(pack.id), checked: !!m[2] };
    }
  };
}
