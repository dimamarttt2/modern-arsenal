// node tools/sight/store_test.js: packs, the folder and sharing, against a server of its own instead of catbox.
'use strict';
const fs = require('fs'), os = require('os'), path = require('path'), http = require('http'), zlib = require('zlib'), assert = require('assert');
const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'sight-store-')); process.env.SIGHT_LIBRARY = path.join(dir, 'library'); delete process.env.CATBOX_USERHASH;
const Store = require('./store.js'), jobs = path.join(__dirname, 'jobs', 'leclerc'), PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
const small = b => zlib.deflateRawSync(b), refuses = (f, why) => assert.rejects(f, e => why.test(e.message) || assert.fail(`${e.message} is not ${why}`));
(async () => {
  const sights = { day: path.join(jobs, 'day.sight.json'), thermal: path.join(jobs, 'thermal.sight.json') }, make = () => Store.pack('leclerc', sights, { name: { en: 'Leclerc' } }, () => PNG);
  const { file } = await make(), bytes = fs.readFileSync(file); await make(); assert(bytes.equals(fs.readFileSync(file)), 'the same sights give the same zip');
  const { files, sights: read } = await Store.open(bytes); assert.deepStrictEqual(read.day, JSON.parse(fs.readFileSync(sights.day, 'utf8')));
  assert(!Object.values(files).some(b => b.includes('C:\\') || b.includes('Users')), 'nothing of this computer in the pack');
  // what others may send
  const with_ = (more, drop) => { const f = { ...files, ...more }; delete f[drop]; return Buffer.from(Store.zip(f, small)); }, text = o => Buffer.from(JSON.stringify(o));
  await refuses(Store.open(with_({ '../evil.json': PNG })), /does not belong/); await refuses(Store.open(with_({ 'sights/a/../../b.json': PNG })), /does not belong/); await refuses(Store.open(with_({ 'run.exe': PNG })), /does not belong/);
  await refuses(Store.open(with_({ 'textures/big.png': Buffer.alloc(9 << 20) })), /too large/); await refuses(Store.open(with_({ 'preview/day.png': Buffer.from('<html>') })), /not a PNG/);
  await refuses(Store.open(with_({}, 'sights/day.json')), /missing/); await refuses(Store.open(with_({}, 'pack.json')), /no pack.json/);
  await refuses(Store.open(with_({ 'pack.json': text({ format: 2, id: 'x', sights: ['day'] }) })), /newer/); await refuses(Store.open(with_({ 'pack.json': text({ format: 1, id: '../x', sights: ['day'] }) })), /"id" must/);
  await refuses(Store.open(with_({ 'sights/day.json': text({ zoom: [4], elements: [{ type: 'line', from: [0, 'pow(2)'], to: [0, 0] }] }) })), /no function/);
  await refuses(Store.open(with_({ 'sights/day.json': text({ zoom: [4], elements: [{ type: 'image', texture: 'textures/none.png', box: [0, 0, 1, 1] }] }) })), /no textures\/none.png/);
  await refuses(Store.open(bytes.subarray(0, 900)), /whole zip/); await refuses(Store.open(Buffer.from('no')), /whole zip/);
  const lying = Buffer.from(bytes), at = lying.indexOf(Buffer.from([0x50, 0x4b, 1, 2])); lying.writeUInt32LE(10, at + 24); await assert.rejects(Store.open(lying));
  const hurt = Buffer.from(bytes); hurt[200] ^= 0xff; await assert.rejects(Store.open(hurt));
  let bad = 0; for (let i = 0; i < 300; i++) { const b = Buffer.from(bytes); for (let k = 0; k < 4; k++) b[(i * 7919 + k * 104729) % b.length] ^= 1 + (i % 255); try { await Store.open(b); } catch (e) { assert(e instanceof Error); bad++; } } assert(bad > 250);
  // sharing
  const kept = {}; let answer;
  const server = http.createServer((q, r) => { const parts = []; q.on('data', b => parts.push(b)).on('end', () => { const body = Buffer.concat(parts), a = body.indexOf('PK\x03\x04'); kept.form = body.toString('latin1'); kept.zip = body.subarray(a, body.lastIndexOf('\r\n--')); r.end(answer); }); });
  await new Promise(done => server.listen(0, '127.0.0.1', done)); const api = `http://127.0.0.1:${server.address().port}/`;
  answer = 'https://files.catbox.moe/abc123.zip'; const link = await Store.share('leclerc', api);
  assert(kept.zip.equals(bytes)); assert(/name="reqtype"\r\n\r\nfileupload/.test(kept.form)); assert(!/userhash/.test(kept.form)); assert(Store.LINK.exec(link)[2]);
  answer = 'No files uploaded.'; await refuses(Store.share('leclerc', api), /did not take it/); server.close();
  const load = b => async () => new Response(b); fs.rmSync(file);
  const got = await Store.get(link, { load: load(bytes) }); assert(got.checked && fs.readFileSync(file).equals(bytes));
  const other = with_({ 'pack.json': text({ format: 1, id: 'leclerc', sights: ['day'] }) });
  await refuses(Store.get(link, { load: load(other) }), /SHA-256 differs/); await refuses(Store.get(answer = link.split('#')[0], { load: load(other) }), /already/); assert(fs.readFileSync(file).equals(bytes));
  await Store.get(answer, { load: load(other), replace: true }); assert(fs.readFileSync(file).equals(other));
  for (const l of ['http://files.catbox.moe/abc123.zip', 'https://files.catbox.moe.evil.com/abc123.zip', 'https://files.catbox.moe/../abc123.zip', 'https://files.catbox.moe/abc123.exe', 'file:///c/a.zip']) await refuses(Store.get(l, { load: load(bytes) }), /a link looks like/);
  await refuses(Store.get(link, { load: load(Buffer.alloc(9 << 20)) }), /larger than 8/);
  assert.strictEqual((await Store.list())[0].id, 'leclerc'); console.log('store: all right');
})().catch(e => { console.error(e); process.exitCode = 1; }).finally(() => fs.rmSync(dir, { recursive: true }));
