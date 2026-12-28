'use strict';

const fs = require('node:fs');
const path = require('node:path');
const cp = require('node:child_process');

const root = path.resolve(__dirname, '..');
const cjsFiles = ['src/main/main.js', 'src/main/preload.js'];
const esmFiles = [
  'src/renderer/audioEngine.js',
  'src/renderer/virtualList.js',
  'src/renderer/app.js',
];

for (const rel of cjsFiles) {
  const full = path.join(root, rel);
  const res = cp.spawnSync(process.execPath, ['--check', full], { stdio: 'inherit' });
  if (res.status !== 0) process.exit(res.status || 1);
  console.log(`OK (CJS): ${rel}`);
}

for (const rel of esmFiles) {
  const full = path.join(root, rel);
  const src = fs.readFileSync(full);
  const res = cp.spawnSync(process.execPath, ['--check', '--input-type=module'], {
    input: src,
    stdio: ['pipe', 'inherit', 'inherit'],
  });
  if (res.status !== 0) process.exit(res.status || 1);
  console.log(`OK (ESM): ${rel}`);
}

console.log('All Alya Beat Desktop checks passed.');
