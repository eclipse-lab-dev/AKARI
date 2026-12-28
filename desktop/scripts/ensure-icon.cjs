'use strict';

const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const outPath = path.resolve(__dirname, '..', 'build', 'icon.png');
if (fs.existsSync(outPath) && fs.statSync(outPath).size > 1000) {
  console.log(`Icon already present: ${outPath}`);
  process.exit(0);
}

fs.mkdirSync(path.dirname(outPath), { recursive: true });
const w = 256;
const h = 256;
const raw = Buffer.alloc(h * (1 + w * 4));
const cx = 128;
const cy = 128;

let offset = 0;
for (let y = 0; y < h; y += 1) {
  raw[offset++] = 0;
  for (let x = 0; x < w; x += 1) {
    const dx = (x - cx) / 128;
    const dy = (y - cy) / 128;
    const ax = Math.abs(dx);
    const ay = Math.abs(dy);
    const rCorner = 0.24;
    const qx = Math.max(ax - (0.94 - rCorner), 0);
    const qy = Math.max(ay - (0.94 - rCorner), 0);
    const sdf = Math.hypot(qx, qy) - rCorner;
    if (sdf > 0.015) {
      offset += 4;
      continue;
    }
    const alpha = sdf < -0.015 ? 255 : Math.round((255 * (0.015 - sdf)) / 0.03);
    const bgT = (x + y) / (w + h);
    let r = Math.round(14 + 28 * bgT);
    let g = Math.round(8 + 10 * bgT);
    let b = Math.round(24 + 34 * bgT);

    const distGlow = Math.hypot(dx, dy - 0.35);
    const glow = Math.exp(-distGlow * distGlow * 3.8);
    r = Math.min(255, Math.round(r + 175 * glow * 0.55));
    g = Math.min(255, Math.round(g + 42 * glow * 0.55));
    b = Math.min(255, Math.round(b + 115 * glow * 0.55));

    const rad = Math.hypot(dx, dy);
    const ring = Math.exp(-(((rad - 0.56) / 0.045) ** 2));
    r = Math.min(255, Math.round(r + 245 * ring * 0.9));
    g = Math.min(255, Math.round(g + 88 * ring * 0.9));
    b = Math.min(255, Math.round(b + 162 * ring * 0.9));

    const bars = [
      [-0.24, 0.2, 0.068],
      [0, 0.34, 0.072],
      [0.24, 0.24, 0.068],
    ];
    for (const [bx, bh, bw] of bars) {
      if (Math.abs(dx - bx) < bw && Math.abs(dy) < bh) {
        const corner = Math.hypot(
          Math.max(Math.abs(dx - bx) - (bw - 0.035), 0),
          Math.max(Math.abs(dy) - (bh - 0.035), 0),
        );
        if (corner <= 0.035) {
          r = 255;
          g = Math.round(225 - 65 * (dy + 0.34));
          b = Math.round(240 - 30 * (dy + 0.34));
        }
      }
    }
    raw[offset++] = r;
    raw[offset++] = g;
    raw[offset++] = b;
    raw[offset++] = alpha;
  }
}

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i += 1) {
    c ^= buf[i];
    for (let k = 0; k < 8; k += 1) {
      c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    }
  }
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const tag = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([tag, data])), 0);
  return Buffer.concat([len, tag, data, crcBuf]);
}

const ihdr = Buffer.alloc(13);
ihdr.writeUInt32BE(w, 0);
ihdr.writeUInt32BE(h, 4);
ihdr[8] = 8; // bit depth
ihdr[9] = 6; // RGBA
ihdr[10] = 0;
ihdr[11] = 0;
ihdr[12] = 0;

const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
const png = Buffer.concat([
  sig,
  chunk('IHDR', ihdr),
  chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
  chunk('IEND', Buffer.alloc(0)),
]);
fs.writeFileSync(outPath, png);
console.log(`Generated icon: ${outPath} (${png.length} bytes)`);
