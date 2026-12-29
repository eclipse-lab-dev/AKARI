'use strict';

const {
  app,
  BrowserWindow,
  globalShortcut,
  ipcMain,
  protocol,
  dialog,
  powerSaveBlocker,
  shell,
  session,
} = require('electron');
const path = require('node:path');
const fs = require('node:fs');
const fsp = fs.promises;
const crypto = require('node:crypto');
const http = require('node:http');
const https = require('node:https');
const { Readable } = require('node:stream');

const AUDIO_EXTENSIONS = new Set([
  '.mp3', '.flac', '.m4a', '.aac', '.ogg', '.opus', '.wav', '.webm', '.wma', '.alac',
]);
const MAX_AUDIO_CACHE_BYTES = 500 * 1024 * 1024; // 500 MB LRU cap
const PREFETCH_TIMEOUT_MS = 25_000;
const SEARCH_TIMEOUT_MS = 8_000;
const MAX_REDIRECTS = 6;
const USER_AGENT =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

protocol.registerSchemesAsPrivileged([
  {
    scheme: 'alya-cache',
    privileges: {
      standard: true,
      secure: true,
      supportFetchAPI: true,
      corsEnabled: true,
      stream: true,
    },
  },
  {
    scheme: 'alya-local',
    privileges: {
      standard: true,
      secure: true,
      supportFetchAPI: true,
      corsEnabled: true,
      stream: true,
    },
  },
]);

let mainWindow = null;
let powerBlockerId = null;
let musicMetadataMod = null;

// Paths initialized after app ready
let USER_DATA_DIR = '';
let AUDIO_CACHE_DIR = '';
let CACHE_INDEX_PATH = '';
let ARTWORK_CACHE_DIR = '';
let LIBRARY_CACHE_PATH = '';
let STATE_PATH = '';

/** @type {Record<string, { fileName: string, size: number, lastAccess: number, mimeType: string, sourceUrl: string, cachedAt: number }>} */
let cacheIndex = {};
let cacheIndexLoaded = false;
const activePrefetches = new Map(); // safeKey -> { abort: () => void, promise: Promise }

/** @type {{ version: number, updatedAt: number, tracks: Array<any> }} */
let libraryCache = { version: 1, updatedAt: 0, tracks: [] };
let allowedLocalRoots = new Set(); // normalized folder roots + explicitly added files
let allowedLocalFiles = new Set(); // exact normalized file paths
let scanInProgress = false;

let persistedState = {
  folders: [],
  likedIds: [],
  playlists: [],
  history: [],
  settings: {
    crossfadeSeconds: 3,
    crossfadeManualSkip: false,
    smartPreloading: true,
    autoSkipOnError: true,
    gaplessPlayback: true,
    volume: 0.9,
    playbackRate: 1,
    theme: 'midnight-rose',
    preferredBitrate: '160',
    audioCacheEnabled: true,
  },
};

function sanitizeCacheKey(rawKey) {
  const str = String(rawKey || '').trim();
  if (!str) return '';
  return crypto.createHash('sha256').update(str).digest('hex').slice(0, 32);
}

function normalizeFsPath(filePath) {
  const resolved = path.resolve(String(filePath || ''));
  return process.platform === 'win32' ? resolved.toLowerCase() : resolved;
}

function isSafeHttpUrl(rawUrl) {
  try {
    const parsed = new URL(String(rawUrl || ''));
    return parsed.protocol === 'http:' || parsed.protocol === 'https:';
  } catch {
    return false;
  }
}

function guessMimeFromExt(ext, fallback = 'audio/mpeg') {
  switch (String(ext || '').toLowerCase()) {
    case '.mp3': return 'audio/mpeg';
    case '.m4a':
    case '.mp4':
    case '.alac': return 'audio/mp4';
    case '.aac': return 'audio/aac';
    case '.ogg': return 'audio/ogg';
    case '.opus': return 'audio/opus';
    case '.webm': return 'audio/webm';
    case '.flac': return 'audio/flac';
    case '.wav': return 'audio/wav';
    case '.wma': return 'audio/x-ms-wma';
    case '.png': return 'image/png';
    case '.jpg':
    case '.jpeg': return 'image/jpeg';
    case '.webp': return 'image/webp';
    default: return fallback;
  }
}

function extFromMime(mime) {
  const m = String(mime || '').toLowerCase().split(';')[0].trim();
  if (m === 'audio/webm') return '.webm';
  if (m === 'audio/ogg' || m === 'audio/opus') return '.ogg';
  if (m === 'audio/mp4' || m === 'audio/x-m4a' || m === 'audio/m4a') return '.m4a';
  if (m === 'audio/aac') return '.aac';
  if (m === 'audio/flac') return '.flac';
  if (m === 'audio/wav' || m === 'audio/x-wav') return '.wav';
  return '.mp3';
}

function extFromUrl(rawUrl) {
  try {
    const ext = path.extname(new URL(rawUrl).pathname).toLowerCase();
    return AUDIO_EXTENSIONS.has(ext) ? ext : '';
  } catch {
    return '';
  }
}

async function ensureDirs() {
  USER_DATA_DIR = app.getPath('userData');
  AUDIO_CACHE_DIR = path.join(USER_DATA_DIR, 'audio-cache');
  CACHE_INDEX_PATH = path.join(AUDIO_CACHE_DIR, 'cache-index.json');
  ARTWORK_CACHE_DIR = path.join(USER_DATA_DIR, 'artwork-cache');
  LIBRARY_CACHE_PATH = path.join(USER_DATA_DIR, 'local-library-cache.json');
  STATE_PATH = path.join(USER_DATA_DIR, 'alya-state.json');

  await fsp.mkdir(AUDIO_CACHE_DIR, { recursive: true });
  await fsp.mkdir(ARTWORK_CACHE_DIR, { recursive: true });
}

async function loadJsonSafe(filePath, fallback) {
  try {
    const raw = await fsp.readFile(filePath, 'utf8');
    return JSON.parse(raw);
  } catch {
    return fallback;
  }
}

async function writeJsonAtomic(filePath, data) {
  const tmp = `${filePath}.${process.pid}.${Date.now()}.tmp`;
  await fsp.writeFile(tmp, JSON.stringify(data), 'utf8');
  await fsp.rename(tmp, filePath);
}

async function loadState() {
  const loaded = await loadJsonSafe(STATE_PATH, null);
  if (loaded && typeof loaded === 'object') {
    persistedState = {
      folders: Array.isArray(loaded.folders) ? loaded.folders.filter((f) => typeof f === 'string') : [],
      likedIds: Array.isArray(loaded.likedIds) ? loaded.likedIds : [],
      playlists: Array.isArray(loaded.playlists) ? loaded.playlists : [],
      history: Array.isArray(loaded.history) ? loaded.history.slice(0, 200) : [],
      settings: {
        ...persistedState.settings,
        ...(loaded.settings && typeof loaded.settings === 'object' ? loaded.settings : {}),
      },
    };
  }
  rebuildAllowedRoots();
}

function rebuildAllowedRoots() {
  allowedLocalRoots = new Set();
  for (const folder of persistedState.folders) {
    allowedLocalRoots.add(normalizeFsPath(folder));
  }
}

async function saveState(patch) {
  if (patch && typeof patch === 'object') {
    if (Array.isArray(patch.folders)) persistedState.folders = patch.folders.filter((f) => typeof f === 'string');
    if (Array.isArray(patch.likedIds)) persistedState.likedIds = patch.likedIds;
    if (Array.isArray(patch.playlists)) persistedState.playlists = patch.playlists;
    if (Array.isArray(patch.history)) persistedState.history = patch.history.slice(0, 200);
    if (patch.settings && typeof patch.settings === 'object') {
      persistedState.settings = { ...persistedState.settings, ...patch.settings };
    }
    rebuildAllowedRoots();
  }
  await writeJsonAtomic(STATE_PATH, persistedState);
  return persistedState;
}

async function cleanupPartFiles() {
  try {
    const entries = await fsp.readdir(AUDIO_CACHE_DIR);
    await Promise.all(
      entries
        .filter((name) => name.endsWith('.part') || name.endsWith('.tmp'))
        .map((name) => fsp.unlink(path.join(AUDIO_CACHE_DIR, name)).catch(() => {})),
    );
  } catch {
    // ignore
  }
}

async function loadCacheIndex() {
  if (cacheIndexLoaded) return cacheIndex;
  const loaded = await loadJsonSafe(CACHE_INDEX_PATH, {});
  cacheIndex = loaded && typeof loaded === 'object' ? loaded : {};
  cacheIndexLoaded = true;

  // Prune index entries whose files disappeared on disk
  let dirty = false;
  for (const [key, entry] of Object.entries(cacheIndex)) {
    if (!entry || !entry.fileName) {
      delete cacheIndex[key];
      dirty = true;
      continue;
    }
    const fp = path.join(AUDIO_CACHE_DIR, path.basename(entry.fileName));
    try {
      const st = await fsp.stat(fp);
      if (st.size <= 0) {
        await fsp.unlink(fp).catch(() => {});
        delete cacheIndex[key];
        dirty = true;
      } else if (entry.size !== st.size) {
        entry.size = st.size;
        dirty = true;
      }
    } catch {
      delete cacheIndex[key];
      dirty = true;
    }
  }
  if (dirty) await saveCacheIndex();
  return cacheIndex;
}

let saveCacheTimer = null;
function scheduleSaveCacheIndex() {
  if (saveCacheTimer) return;
  saveCacheTimer = setTimeout(() => {
    saveCacheTimer = null;
    saveCacheIndex().catch(() => {});
  }, 500);
}

async function saveCacheIndex() {
  await writeJsonAtomic(CACHE_INDEX_PATH, cacheIndex);
}

async function enforceLruCap(extraBytes = 0) {
  await loadCacheIndex();
  let total = 0;
  const entries = Object.entries(cacheIndex).map(([key, val]) => {
    total += val.size || 0;
    return [key, val];
  });
  if (total + extraBytes <= MAX_AUDIO_CACHE_BYTES) return;

  entries.sort((a, b) => (a[1].lastAccess || 0) - (b[1].lastAccess || 0));
  for (const [key, val] of entries) {
    if (total + extraBytes <= MAX_AUDIO_CACHE_BYTES) break;
    const fp = path.join(AUDIO_CACHE_DIR, path.basename(val.fileName));
    await fsp.unlink(fp).catch(() => {});
    total -= val.size || 0;
    delete cacheIndex[key];
  }
  await saveCacheIndex();
}

function getCacheStatsSync() {
  let totalBytes = 0;
  let count = 0;
  for (const entry of Object.values(cacheIndex)) {
    if (entry && entry.size > 0) {
      totalBytes += entry.size;
      count += 1;
    }
  }
  return {
    count,
    totalBytes,
    capBytes: MAX_AUDIO_CACHE_BYTES,
    dir: AUDIO_CACHE_DIR,
  };
}

function buildTrackCacheUrl(safeKey) {
  return `alya-cache://track/${encodeURIComponent(safeKey)}`;
}

function buildLocalTrackUrl(filePath) {
  const b64 = Buffer.from(filePath, 'utf8').toString('base64url');
  return `alya-local://file/${b64}`;
}

function buildArtworkUrl(hash) {
  return `alya-local://art/${encodeURIComponent(hash)}`;
}

function isPathAllowedForLocal(filePath) {
  let resolvedPath = filePath;
  try {
    resolvedPath = fs.realpathSync(filePath);
  } catch {
    // Keep original path if file does not exist yet
  }
  const norm = normalizeFsPath(resolvedPath);
  if (allowedLocalFiles.has(norm)) return true;
  for (const root of allowedLocalRoots) {
    let resolvedRoot = root;
    try {
      resolvedRoot = normalizeFsPath(fs.realpathSync(root));
    } catch {
      // ignore missing root
    }
    if (norm === resolvedRoot) return true;
    const sep = resolvedRoot.endsWith(path.sep) ? '' : path.sep;
    if (norm.startsWith(resolvedRoot + sep)) return true;
  }
  return false;
}

/**
 * Serves a local file as a Web Fetch Response with full HTTP Range (206 Partial Content) support.
 * Crucial for 0ms seeking & zero stall playback in Chromium's HTMLAudioElement.
 */
async function serveFileWithRange(request, filePath, mimeType) {
  let stat;
  try {
    stat = await fsp.stat(filePath);
    if (!stat.isFile()) return new Response('Not found', { status: 404 });
  } catch {
    return new Response('Not found', { status: 404 });
  }

  const total = stat.size;
  const rangeHeader = request.headers.get('range') || request.headers.get('Range');
  const baseHeaders = {
    'Content-Type': mimeType || guessMimeFromExt(path.extname(filePath)),
    'Accept-Ranges': 'bytes',
    'Cache-Control': 'no-store',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Expose-Headers': 'Content-Range, Content-Length, Accept-Ranges',
  };

  if (rangeHeader) {
    const match = /bytes=(\d*)-(\d*)/.exec(rangeHeader);
    if (match) {
      let start = match[1] ? Number.parseInt(match[1], 10) : 0;
      let end = match[2] ? Number.parseInt(match[2], 10) : total - 1;
      if (Number.isNaN(start)) start = 0;
      if (Number.isNaN(end) || end >= total) end = total - 1;
      if (start < 0 || start > end || start >= total) {
        return new Response(null, {
          status: 416,
          headers: { 'Content-Range': `bytes */${total}` },
        });
      }
      const chunkSize = end - start + 1;
      const nodeStream = fs.createReadStream(filePath, { start, end });
      return new Response(Readable.toWeb(nodeStream), {
        status: 206,
        headers: {
          ...baseHeaders,
          'Content-Range': `bytes ${start}-${end}/${total}`,
          'Content-Length': String(chunkSize),
        },
      });
    }
  }

  const nodeStream = fs.createReadStream(filePath);
  return new Response(Readable.toWeb(nodeStream), {
    status: 200,
    headers: {
      ...baseHeaders,
      'Content-Length': String(total),
    },
  });
}

function registerCustomProtocols() {
  protocol.handle('alya-cache', async (request) => {
    try {
      await loadCacheIndex();
      const parsed = new URL(request.url);
      const rawKey = decodeURIComponent(parsed.pathname.replace(/^\/+/, ''));
      const entry = cacheIndex[rawKey];
      if (!entry || !entry.fileName) {
        return new Response('Cache miss', { status: 404 });
      }
      const fp = path.join(AUDIO_CACHE_DIR, path.basename(entry.fileName));
      entry.lastAccess = Date.now();
      scheduleSaveCacheIndex();
      return serveFileWithRange(request, fp, entry.mimeType);
    } catch {
      return new Response('Cache error', { status: 500 });
    }
  });

  protocol.handle('alya-local', async (request) => {
    try {
      const parsed = new URL(request.url);
      if (parsed.hostname === 'art') {
        const hash = path.basename(decodeURIComponent(parsed.pathname.replace(/^\/+/, '')));
        if (!/^[a-f0-9]{16,64}\.(png|jpg|jpeg|webp)$/i.test(hash)) {
          return new Response('Bad artwork key', { status: 400 });
        }
        const artPath = path.join(ARTWORK_CACHE_DIR, hash);
        return serveFileWithRange(request, artPath, guessMimeFromExt(path.extname(artPath), 'image/jpeg'));
      }

      const b64 = parsed.pathname.replace(/^\/+/, '');
      if (!b64) return new Response('Bad request', { status: 400 });
      const filePath = Buffer.from(b64, 'base64url').toString('utf8');
      if (!filePath || !isPathAllowedForLocal(filePath)) {
        return new Response('Forbidden', { status: 403 });
      }
      return serveFileWithRange(request, filePath, guessMimeFromExt(path.extname(filePath)));
    } catch {
      return new Response('Local file error', { status: 500 });
    }
  });
}

function httpGetStream(url, headers = {}, redirectsLeft = MAX_REDIRECTS) {
  return new Promise((resolve, reject) => {
    if (!isSafeHttpUrl(url)) {
      reject(new Error('Unsupported stream URL protocol'));
      return;
    }
    const parsed = new URL(url);
    const mod = parsed.protocol === 'https:' ? https : http;
    const req = mod.request(
      {
        protocol: parsed.protocol,
        hostname: parsed.hostname,
        port: parsed.port || undefined,
        path: parsed.pathname + parsed.search,
        method: 'GET',
        timeout: PREFETCH_TIMEOUT_MS,
        headers: {
          'User-Agent': USER_AGENT,
          Accept: '*/*',
          Connection: 'keep-alive',
          ...headers,
        },
      },
      (res) => {
        const code = res.statusCode || 0;
        if ([301, 302, 303, 307, 308].includes(code) && res.headers.location) {
          res.resume();
          if (redirectsLeft <= 0) {
            reject(new Error('Too many redirects'));
            return;
          }
          const nextUrl = new URL(res.headers.location, url).toString();
          httpGetStream(nextUrl, headers, redirectsLeft - 1).then(resolve, reject);
          return;
        }
        if (code < 200 || code >= 300) {
          res.resume();
          reject(new Error(`HTTP ${code}`));
          return;
        }
        resolve({ res, req, finalUrl: url });
      },
    );
    req.on('timeout', () => {
      req.destroy(new Error('Request timeout'));
    });
    req.on('error', reject);
    req.end();
  });
}

async function httpGetJson(url, timeoutMs = SEARCH_TIMEOUT_MS) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      method: 'GET',
      signal: controller.signal,
      headers: {
        'User-Agent': USER_AGENT,
        Accept: 'application/json',
      },
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timer);
  }
}

async function prefetchTrackToDisk({ trackId, url, headers = {} }) {
  if (!persistedState.settings.audioCacheEnabled) {
    return { ok: false, skipped: true, reason: 'cache-disabled' };
  }
  const safeKey = sanitizeCacheKey(trackId);
  if (!safeKey || !isSafeHttpUrl(url)) {
    return { ok: false, skipped: true, reason: 'invalid-input' };
  }

  await loadCacheIndex();
  const existing = cacheIndex[safeKey];
  if (existing && existing.fileName) {
    const existingPath = path.join(AUDIO_CACHE_DIR, path.basename(existing.fileName));
    try {
      const st = await fsp.stat(existingPath);
      if (st.size > 0) {
        existing.lastAccess = Date.now();
        scheduleSaveCacheIndex();
        return { ok: true, cached: true, url: buildTrackCacheUrl(safeKey), size: st.size };
      }
    } catch {
      delete cacheIndex[safeKey];
    }
  }

  if (activePrefetches.has(safeKey)) {
    return activePrefetches.get(safeKey).promise;
  }

  let aborted = false;
  let activeReq = null;
  let activeWrite = null;
  let partPath = '';

  const promise = (async () => {
    try {
      const { res, req, finalUrl } = await httpGetStream(url, headers);
      activeReq = req;

      const contentType = String(res.headers['content-type'] || '').split(';')[0].trim().toLowerCase();
      if (contentType.startsWith('text/') || contentType.includes('application/json') || contentType.includes('mpegurl')) {
        res.resume();
        return { ok: false, skipped: true, reason: `non-cacheable:${contentType}` };
      }

      const contentLength = Number.parseInt(res.headers['content-length'] || '0', 10) || 0;
      if (contentLength > 60 * 1024 * 1024) {
        // Don't let a single huge file evict dozens of songs
        res.resume();
        return { ok: false, skipped: true, reason: 'too-large' };
      }

      await enforceLruCap(contentLength || 8 * 1024 * 1024);

      const ext = extFromUrl(finalUrl) || extFromMime(contentType);
      const mimeType = contentType || guessMimeFromExt(ext);
      const fileName = `${safeKey}${ext}`;
      const finalPath = path.join(AUDIO_CACHE_DIR, fileName);
      partPath = `${finalPath}.${Date.now()}.part`;

      activeWrite = fs.createWriteStream(partPath);
      let written = 0;

      await new Promise((resolve, reject) => {
        res.on('data', (chunk) => {
          if (aborted) {
            res.destroy(new Error('aborted'));
            return;
          }
          written += chunk.length;
        });
        res.on('error', reject);
        activeWrite.on('error', reject);
        activeWrite.on('finish', resolve);
        res.pipe(activeWrite);
      });

      if (aborted || written < 4096) {
        await fsp.unlink(partPath).catch(() => {});
        return { ok: false, skipped: true, reason: 'too-small-or-aborted' };
      }

      // If Content-Length was provided, ensure complete download so playback never hits EOF mid-song!
      if (contentLength > 0 && written < contentLength) {
        await fsp.unlink(partPath).catch(() => {});
        return { ok: false, reason: 'truncated-download' };
      }

      await fsp.rename(partPath, finalPath);
      partPath = '';

      cacheIndex[safeKey] = {
        fileName,
        size: written,
        lastAccess: Date.now(),
        mimeType,
        sourceUrl: url,
        cachedAt: Date.now(),
      };
      await enforceLruCap(0);
      await saveCacheIndex();
      return { ok: true, cached: true, url: buildTrackCacheUrl(safeKey), size: written };
    } catch (err) {
      if (partPath) await fsp.unlink(partPath).catch(() => {});
      return { ok: false, error: err?.message || 'prefetch-failed' };
    } finally {
      activePrefetches.delete(safeKey);
    }
  })();

  activePrefetches.set(safeKey, {
    abort: () => {
      aborted = true;
      try { activeReq?.destroy(); } catch {}
      try { activeWrite?.destroy(); } catch {}
    },
    promise,
  });

  return promise;
}

async function getMusicMetadata() {
  if (!musicMetadataMod) {
    try {
      musicMetadataMod = require('music-metadata');
    } catch {
      musicMetadataMod = null;
    }
  }
  return musicMetadataMod;
}

function cleanFileNameTitle(filePath) {
  return path
    .basename(filePath, path.extname(filePath))
    .replace(/[_]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

async function walkAudioFiles(dirPath, out = []) {
  let entries;
  try {
    entries = await fsp.readdir(dirPath, { withFileTypes: true });
  } catch {
    return out;
  }
  for (const entry of entries) {
    const full = path.join(dirPath, entry.name);
    if (entry.isDirectory()) {
      await walkAudioFiles(full, out);
    } else if (entry.isFile()) {
      const ext = path.extname(entry.name).toLowerCase();
      if (AUDIO_EXTENSIONS.has(ext)) out.push(full);
    }
  }
  return out;
}

async function parseTrackMetadata(filePath, stat) {
  const id = `local:${crypto.createHash('sha1').update(normalizeFsPath(filePath)).digest('hex').slice(0, 20)}`;
  const track = {
    id,
    source: 'local',
    path: filePath,
    streamUrl: buildLocalTrackUrl(filePath),
    title: cleanFileNameTitle(filePath),
    artist: 'Unknown Artist',
    album: path.basename(path.dirname(filePath)) || 'Local Music',
    duration: 0,
    mtimeMs: Math.round(stat.mtimeMs),
    size: stat.size,
    artworkHash: null,
    artworkUrl: null,
    addedAt: Math.round(stat.birthtimeMs || stat.mtimeMs),
  };

  const mm = await getMusicMetadata();
  if (!mm) return track;

  try {
    const meta = await mm.parseFile(filePath, {
      duration: true,
      skipCovers: false,
      skipPostHeaders: true,
    });
    if (meta.common?.title) track.title = String(meta.common.title).trim();
    if (meta.common?.artist) track.artist = String(meta.common.artist).trim();
    if (meta.common?.album) track.album = String(meta.common.album).trim();
    if (meta.format?.duration && Number.isFinite(meta.format.duration)) {
      track.duration = meta.format.duration;
    }
    const pic = meta.common?.picture?.[0];
    if (pic && pic.data && pic.data.length > 0) {
      const hash = crypto.createHash('sha1').update(pic.data).digest('hex').slice(0, 24);
      const ext = pic.format === 'image/png' ? '.png' : pic.format === 'image/webp' ? '.webp' : '.jpg';
      const fileName = `${hash}${ext}`;
      const artPath = path.join(ARTWORK_CACHE_DIR, fileName);
      track.artworkHash = fileName;
      track.artworkUrl = buildArtworkUrl(fileName);
      // Write artwork lazily without blocking library scan
      fsp.access(artPath).catch(() => fsp.writeFile(artPath, pic.data).catch(() => {}));
    }
  } catch {
    // Fallback to filename metadata
  }
  return track;
}

async function loadLibraryCache() {
  const loaded = await loadJsonSafe(LIBRARY_CACHE_PATH, null);
  if (loaded && Array.isArray(loaded.tracks)) {
    libraryCache = loaded;
    // Register cached track paths as allowed local files (only if inside configured folders)
    for (const t of libraryCache.tracks) {
      if (t && t.path) {
        t.streamUrl = buildLocalTrackUrl(t.path);
        if (t.artworkHash) t.artworkUrl = buildArtworkUrl(t.artworkHash);
      }
    }
  }
  return libraryCache;
}

async function scanLocalFoldersIncremental(extraPaths = []) {
  if (scanInProgress) return { busy: true, tracks: libraryCache.tracks, changed: false };
  scanInProgress = true;
  try {
    const existingByPath = new Map();
    for (const t of libraryCache.tracks) {
      if (t && t.path) existingByPath.set(normalizeFsPath(t.path), t);
    }

    const discovered = [];
    for (const folder of persistedState.folders) {
      await walkAudioFiles(folder, discovered);
    }
    for (const ep of extraPaths) {
      if (!ep) continue;
      try {
        const st = await fsp.stat(ep);
        if (st.isDirectory()) {
          await walkAudioFiles(ep, discovered);
        } else if (st.isFile() && AUDIO_EXTENSIONS.has(path.extname(ep).toLowerCase())) {
          discovered.push(ep);
          allowedLocalFiles.add(normalizeFsPath(ep));
        }
      } catch {
        // ignore missing
      }
    }

    // Deduplicate paths preserving original casing
    const uniquePaths = new Map();
    for (const p of discovered) {
      const norm = normalizeFsPath(p);
      if (!uniquePaths.has(norm)) uniquePaths.set(norm, p);
    }

    const nextTracks = [];
    let added = 0;
    let modified = 0;
    const seen = new Set();

    // Also preserve drag-and-dropped individual files that still exist
    for (const [norm, existing] of existingByPath.entries()) {
      if (allowedLocalFiles.has(norm) && !uniquePaths.has(norm)) {
        uniquePaths.set(norm, existing.path);
      }
    }

    for (const [norm, fullPath] of uniquePaths.entries()) {
      seen.add(norm);
      let stat;
      try {
        stat = await fsp.stat(fullPath);
      } catch {
        continue;
      }
      const prev = existingByPath.get(norm);
      if (prev && Math.round(prev.mtimeMs) === Math.round(stat.mtimeMs) && prev.size === stat.size) {
        prev.streamUrl = buildLocalTrackUrl(fullPath);
        if (prev.artworkHash) prev.artworkUrl = buildArtworkUrl(prev.artworkHash);
        nextTracks.push(prev);
      } else {
        const parsed = await parseTrackMetadata(fullPath, stat);
        nextTracks.push(parsed);
        if (prev) modified += 1;
        else added += 1;
      }
    }

    let removed = 0;
    for (const norm of existingByPath.keys()) {
      if (!seen.has(norm)) removed += 1;
    }

    const changed = added > 0 || modified > 0 || removed > 0 || nextTracks.length !== libraryCache.tracks.length;
    if (changed) {
      nextTracks.sort((a, b) => a.title.localeCompare(b.title, undefined, { sensitivity: 'base' }));
      libraryCache = {
        version: 1,
        updatedAt: Date.now(),
        tracks: nextTracks,
      };
      await writeJsonAtomic(LIBRARY_CACHE_PATH, libraryCache);
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send('library:updated', {
          tracks: libraryCache.tracks,
          updatedAt: libraryCache.updatedAt,
          diff: { added, modified, removed },
        });
      }
    }

    return {
      tracks: libraryCache.tracks,
      changed,
      diff: { added, modified, removed },
      updatedAt: libraryCache.updatedAt,
    };
  } finally {
    scanInProgress = false;
  }
}

/**
 * Remote track search (Saavn-compatible endpoints) preferring fast 96-160kbps AAC/M4A streams
 * so playback starts fast and never stalls on flaky networks.
 */
async function searchRemoteTracks(query, preferredBitrate = '160') {
  const q = String(query || '').trim();
  if (!q) return [];
  const encoded = encodeURIComponent(q);
  const endpoints = [
    `https://saavn.dev/api/search/songs?query=${encoded}&limit=24`,
    `https://jiosavan-api-with-playlist.vercel.app/api/search/songs?query=${encoded}&limit=24`,
    `https://jiosaavn-api-privatecvc2.vercel.app/search/songs?query=${encoded}&limit=24`,
  ];

  const targetKbps = Number.parseInt(preferredBitrate, 10) || 160;
  for (const endpoint of endpoints) {
    try {
      const json = await httpGetJson(endpoint, SEARCH_TIMEOUT_MS);
      const results = json?.data?.results || json?.results || [];
      if (!Array.isArray(results) || results.length === 0) continue;

      const mapped = [];
      for (const item of results) {
        const downloads = Array.isArray(item.downloadUrl) ? item.downloadUrl : [];
        if (downloads.length === 0) continue;

        // Pick best matching stream quality (prefer 96-160kbps for instant zero-stall start)
        const ranked = downloads
          .map((d) => {
            const url = d.url || d.link || '';
            const kbps = Number.parseInt(String(d.quality || '').replace(/[^\d]/g, ''), 10) || 160;
            const dist = Math.abs(kbps - targetKbps) + (kbps > 256 ? 80 : 0);
            return { url, kbps, dist };
          })
          .filter((d) => isSafeHttpUrl(d.url))
          .sort((a, b) => a.dist - b.dist);

        if (ranked.length === 0) continue;
        const best = ranked[0];
        const fallback = ranked[ranked.length - 1]?.url || best.url;

        const images = Array.isArray(item.image) ? item.image : [];
        const art = images[images.length - 1]?.url || images[images.length - 1]?.link || images[0]?.url || null;
        const artistName =
          item.artists?.primary?.map((a) => a.name).filter(Boolean).join(', ') ||
          item.primaryArtists ||
          item.singers ||
          'Unknown Artist';

        mapped.push({
          id: `remote:saavn:${item.id}`,
          source: 'remote',
          title: decodeHtmlEntities(item.name || item.title || 'Untitled'),
          artist: decodeHtmlEntities(artistName),
          album: decodeHtmlEntities(item.album?.name || item.album || ''),
          duration: Number(item.duration || 0),
          streamUrl: best.url,
          fallbackUrl: fallback !== best.url ? fallback : null,
          bitrate: best.kbps,
          artworkUrl: art,
        });
      }
      if (mapped.length > 0) return mapped;
    } catch {
      // try next mirror
    }
  }
  return [];
}

function decodeHtmlEntities(str) {
  return String(str || '')
    .replaceAll('&quot;', '"')
    .replaceAll('&#039;', "'")
    .replaceAll('&amp;', '&')
    .replaceAll('&lt;', '<')
    .replaceAll('&gt;', '>');
}

function setPowerPlaybackActive(playing) {
  if (playing) {
    if (powerBlockerId === null || !powerSaveBlocker.isStarted(powerBlockerId)) {
      powerBlockerId = powerSaveBlocker.start('prevent-app-suspension');
    }
  } else if (powerBlockerId !== null) {
    try {
      if (powerSaveBlocker.isStarted(powerBlockerId)) powerSaveBlocker.stop(powerBlockerId);
    } catch {
      // ignore
    }
    powerBlockerId = null;
  }
}

function createWindow() {
  const iconPath = path.join(__dirname, '..', '..', 'build', 'icon.png');
  mainWindow = new BrowserWindow({
    width: 1260,
    height: 820,
    minWidth: 940,
    minHeight: 620,
    backgroundColor: '#0b0710',
    titleBarStyle: 'hidden',
    titleBarOverlay: false,
    frame: false,
    icon: fs.existsSync(iconPath) ? iconPath : undefined,
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      backgroundThrottling: false, // Prevents Windows from pausing/stalling audio when minimized
      spellcheck: false,
    },
  });

  mainWindow.once('ready-to-show', () => {
    mainWindow?.show();
  });

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (isSafeHttpUrl(url)) shell.openExternal(url).catch(() => {});
    return { action: 'deny' };
  });

  mainWindow.loadFile(path.join(__dirname, '..', 'renderer', 'index.html'));

  mainWindow.on('closed', () => {
    mainWindow = null;
    setPowerPlaybackActive(false);
  });
}

function registerIpcHandlers() {
  // Audio Cache IPC
  ipcMain.handle('cache:prefetchTrack', async (_evt, payload) => {
    if (!payload || typeof payload !== 'object') return { ok: false, reason: 'bad-payload' };
    return prefetchTrackToDisk({
      trackId: payload.trackId,
      url: payload.url,
      headers: payload.headers && typeof payload.headers === 'object' ? payload.headers : {},
    });
  });

  ipcMain.handle('cache:getCachedFileUrl', async (_evt, trackId) => {
    if (!persistedState.settings.audioCacheEnabled) return null;
    const safeKey = sanitizeCacheKey(trackId);
    if (!safeKey) return null;
    await loadCacheIndex();
    const entry = cacheIndex[safeKey];
    if (!entry || !entry.fileName) return null;
    const fp = path.join(AUDIO_CACHE_DIR, path.basename(entry.fileName));
    try {
      const st = await fsp.stat(fp);
      if (st.size <= 4096) {
        await fsp.unlink(fp).catch(() => {});
        delete cacheIndex[safeKey];
        await saveCacheIndex();
        return null;
      }
      entry.lastAccess = Date.now();
      scheduleSaveCacheIndex();
      return buildTrackCacheUrl(safeKey);
    } catch {
      delete cacheIndex[safeKey];
      scheduleSaveCacheIndex();
      return null;
    }
  });

  ipcMain.handle('cache:invalidateTrack', async (_evt, trackId) => {
    const safeKey = sanitizeCacheKey(trackId);
    if (!safeKey) return false;
    const inflight = activePrefetches.get(safeKey);
    if (inflight) inflight.abort();
    await loadCacheIndex();
    const entry = cacheIndex[safeKey];
    if (entry && entry.fileName) {
      await fsp.unlink(path.join(AUDIO_CACHE_DIR, path.basename(entry.fileName))).catch(() => {});
      delete cacheIndex[safeKey];
      await saveCacheIndex();
      return true;
    }
    return false;
  });

  ipcMain.handle('cache:clear', async () => {
    for (const item of activePrefetches.values()) item.abort();
    activePrefetches.clear();
    await loadCacheIndex();
    for (const entry of Object.values(cacheIndex)) {
      if (entry && entry.fileName) {
        await fsp.unlink(path.join(AUDIO_CACHE_DIR, path.basename(entry.fileName))).catch(() => {});
      }
    }
    cacheIndex = {};
    await saveCacheIndex();
    await cleanupPartFiles();
    return getCacheStatsSync();
  });

  ipcMain.handle('cache:stats', async () => {
    await loadCacheIndex();
    return getCacheStatsSync();
  });

  // Local Library IPC
  ipcMain.handle('library:getCached', async () => {
    return {
      tracks: libraryCache.tracks,
      folders: persistedState.folders,
      updatedAt: libraryCache.updatedAt,
    };
  });

  ipcMain.handle('library:scanFolders', async (_evt, extraPaths) => {
    const paths = Array.isArray(extraPaths) ? extraPaths.filter((p) => typeof p === 'string') : [];
    return scanLocalFoldersIncremental(paths);
  });

  ipcMain.handle('library:addFolder', async () => {
    const result = await dialog.showOpenDialog(mainWindow, {
      title: 'Add Music Folder',
      properties: ['openDirectory', 'multiSelections'],
    });
    if (result.canceled || result.filePaths.length === 0) {
      return { canceled: true, folders: persistedState.folders };
    }
    const merged = [...persistedState.folders];
    for (const fp of result.filePaths) {
      if (!merged.some((existing) => normalizeFsPath(existing) === normalizeFsPath(fp))) {
        merged.push(fp);
      }
    }
    await saveState({ folders: merged });
    const scanResult = await scanLocalFoldersIncremental();
    return { canceled: false, folders: persistedState.folders, ...scanResult };
  });

  ipcMain.handle('library:addFiles', async (_evt, filePaths) => {
    const incoming = Array.isArray(filePaths) ? filePaths.filter((p) => typeof p === 'string') : [];
    if (incoming.length === 0) {
      const result = await dialog.showOpenDialog(mainWindow, {
        title: 'Add Audio Files',
        properties: ['openFile', 'multiSelections'],
        filters: [
          {
            name: 'Audio Files',
            extensions: ['mp3', 'flac', 'm4a', 'aac', 'ogg', 'opus', 'wav', 'webm', 'wma'],
          },
        ],
      });
      if (result.canceled) return { canceled: true, tracks: libraryCache.tracks };
      return scanLocalFoldersIncremental(result.filePaths);
    }
    return scanLocalFoldersIncremental(incoming);
  });

  ipcMain.handle('library:removeFolder', async (_evt, folderPath) => {
    const targetNorm = normalizeFsPath(folderPath);
    const nextFolders = persistedState.folders.filter((f) => normalizeFsPath(f) !== targetNorm);
    await saveState({ folders: nextFolders });
    const scanResult = await scanLocalFoldersIncremental();
    return { folders: persistedState.folders, ...scanResult };
  });

  ipcMain.handle('library:getFolders', async () => persistedState.folders);

  // Remote Search IPC
  ipcMain.handle('search:remote', async (_evt, query) => {
    return searchRemoteTracks(query, persistedState.settings.preferredBitrate);
  });

  // App State & Settings IPC
  ipcMain.handle('app:getState', async () => persistedState);
  ipcMain.handle('app:saveState', async (_evt, patch) => saveState(patch));
  ipcMain.handle('app:getVersion', async () => app.getVersion());

  // Power save blocker (prevents Windows from throttling audio while playing in background)
  ipcMain.on('power:setPlaying', (_evt, playing) => {
    setPowerPlaybackActive(Boolean(playing));
  });

  // Window Controls
  ipcMain.on('window:minimize', () => mainWindow?.minimize());
  ipcMain.on('window:maximize', () => {
    if (!mainWindow) return;
    if (mainWindow.isMaximized()) mainWindow.unmaximize();
    else mainWindow.maximize();
  });
  ipcMain.on('window:close', () => mainWindow?.close());
}

// Single-instance lock
const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.focus();
    }
  });

  app.commandLine.appendSwitch('disable-renderer-backgrounding');
  app.commandLine.appendSwitch('disable-background-timer-throttling');
  app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

  app.whenReady().then(async () => {
    await ensureDirs();
    await cleanupPartFiles();
    await loadState();
    await loadCacheIndex();
    await loadLibraryCache();
    registerCustomProtocols();
    registerIpcHandlers();

    // Ensure proper Referer/User-Agent headers on remote audio/image requests
    session.defaultSession.webRequest.onBeforeSendHeaders(
      { urls: ['https://*/*', 'http://*/*'] },
      (details, callback) => {
        if (!details.requestHeaders['User-Agent']) {
          details.requestHeaders['User-Agent'] = USER_AGENT;
        }
        callback({ requestHeaders: details.requestHeaders });
      },
    );

    createWindow();

    // Global OS media keys so playback works even when minimized or unfocused
    const sendMediaCmd = (cmd) => {
      if (mainWindow && !mainWindow.isDestroyed()) {
        mainWindow.webContents.send('media:command', cmd);
      }
    };
    try {
      globalShortcut.register('MediaPlayPause', () => sendMediaCmd('play-pause'));
      globalShortcut.register('MediaNextTrack', () => sendMediaCmd('next'));
      globalShortcut.register('MediaPreviousTrack', () => sendMediaCmd('prev'));
    } catch {
      // Ignore if OS denies global shortcut registration
    }

    // Trigger non-blocking background diff scan shortly after window appears
    setTimeout(() => {
      if (persistedState.folders.length > 0) {
        scanLocalFoldersIncremental().catch(() => {});
      }
    }, 1200);
  });

  app.on('window-all-closed', () => {
    setPowerPlaybackActive(false);
    if (process.platform !== 'darwin') app.quit();
  });

  app.on('before-quit', () => {
    if (saveCacheTimer) {
      clearTimeout(saveCacheTimer);
      saveCacheTimer = null;
      try {
        if (CACHE_INDEX_PATH) {
          fs.writeFileSync(CACHE_INDEX_PATH, JSON.stringify(cacheIndex), 'utf8');
        }
      } catch {
        // ignore write failure on shutdown
      }
    }
    for (const item of activePrefetches.values()) item.abort();
    activePrefetches.clear();
    setPowerPlaybackActive(false);
  });

  app.on('will-quit', () => {
    try {
      globalShortcut.unregisterAll();
    } catch {
      // ignore
    }
  });

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
}
