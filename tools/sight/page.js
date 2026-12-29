// Writes tools/sight_view.html: one offline page to look at sights and turn their values.
'use strict';
const fs = require('fs'), path = require('path');
module.exports = function page(files) {
  const dir = path.join(__dirname, 'converted'), jobs = path.join(__dirname, 'jobs'), sights = {};
  const add = (key, f) => { const flights = f.replace(/\.json$/, '.flights.json'); sights[key] = { spec: JSON.parse(fs.readFileSync(f, 'utf8')), ...(fs.existsSync(flights) ? { flights: JSON.parse(fs.readFileSync(flights, 'utf8')) } : {}) }; };
  if (fs.existsSync(jobs)) for (const j of fs.readdirSync(jobs)) for (const f of fs.readdirSync(path.join(jobs, j))) if (f.endsWith('.sight.json')) add(`${j}_${f.slice(0, -11)}`, path.join(jobs, j, f));
  for (const f of fs.readdirSync(dir)) if (f.endsWith('.json')) add(f.slice(0, -5), path.join(dir, f));
  for (const f of files) add(path.basename(f, '.json'), f);
  const safe = s => s.replace(/<\/script/gi, '<\\/script'), out = path.join(__dirname, '..', 'sight_view.html');
  fs.writeFileSync(out, fs.readFileSync(path.join(__dirname, 'page.html'), 'utf8')
    .replace('/*CORE*/', () => safe(fs.readFileSync(path.join(__dirname, 'core.js'), 'utf8'))).replace('/*STORE*/', () => safe(fs.readFileSync(path.join(__dirname, 'store.js'), 'utf8'))).replace('/*SIGHTS*/{}', () => safe(JSON.stringify(sights))));
  console.log(`${out}: ${Object.keys(sights).length} sights`);
};
