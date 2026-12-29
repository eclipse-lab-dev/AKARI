import { DualDeckAudioEngine } from './audioEngine.js';
import { VirtualTrackList } from './virtualList.js';

const THEME_DEFAULT_GLOW = {
  'midnight-rose': '255, 94, 156',
  'obsidian-cyan': '34, 211, 238',
  'violet-velvet': '192, 132, 252',
};

const state = {
  view: 'all-music',
  sort: 'title',
  searchQuery: '',
  localTracks: [],
  onlineTracks: [],
  likedIds: new Set(),
  history: [],
  folders: [],
  queue: [],
  queueIndex: -1,
  shuffle: false,
  repeat: 'all', // 'off' | 'all' | 'one'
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
  durationSec: 0,
  currentTimeSec: 0,
  currentTrack: null,
  isPlaying: false,
  sleepTimerEndAt: 0,
};

const $ = (id) => document.getElementById(id);

let toastTimer = null;
function showToast(msg, ms = 2600) {
  const el = $('toast');
  if (!el) return;
  el.textContent = String(msg || '');
  el.classList.add('is-visible');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove('is-visible'), ms);
}

function formatTime(sec) {
  if (!Number.isFinite(sec) || sec <= 0) return '0:00';
  const total = Math.floor(sec);
  const m = Math.floor(total / 60);
  const s = total % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 MB';
  const mb = bytes / (1024 * 1024);
  return mb < 1 ? `${Math.round(bytes / 1024)} KB` : `${mb.toFixed(1)} MB`;
}

function initials(title) {
  const clean = String(title || 'AB').trim();
  const words = clean.split(/\s+/).filter(Boolean);
  if (words.length >= 2) return (words[0][0] + words[1][0]).toUpperCase();
  return clean.slice(0, 2).toUpperCase() || 'AB';
}

function findTrackById(id) {
  return (
    state.localTracks.find((t) => t.id === id) ||
    state.onlineTracks.find((t) => t.id === id) ||
    state.history.find((t) => t.id === id) ||
    state.queue.find((t) => t.id === id) ||
    null
  );
}

function applyTheme(themeName) {
  const valid = THEME_DEFAULT_GLOW[themeName] ? themeName : 'midnight-rose';
  state.settings.theme = valid;
  document.documentElement.dataset.theme = valid;
  document.documentElement.style.setProperty('--glow-rgb', THEME_DEFAULT_GLOW[valid]);
  document.querySelectorAll('[data-theme-choice]').forEach((btn) => {
    btn.classList.toggle('is-active', btn.dataset.themeChoice === valid);
  });
}

function extractGlowColorAsync(url) {
  if (!url) {
    document.documentElement.style.setProperty('--glow-rgb', THEME_DEFAULT_GLOW[state.settings.theme] || '255, 94, 156');
    return;
  }
  const img = new Image();
  img.crossOrigin = 'anonymous';
  img.decoding = 'async';
  img.onload = () => {
    try {
      const c = document.createElement('canvas');
      c.width = 24;
      c.height = 24;
      const ctx = c.getContext('2d', { willReadFrequently: true });
      ctx.drawImage(img, 0, 0, 24, 24);
      const data = ctx.getImageData(0, 0, 24, 24).data;
      let rSum = 0;
      let gSum = 0;
      let bSum = 0;
      let weight = 0;
      for (let i = 0; i < data.length; i += 4) {
        const r = data[i];
        const g = data[i + 1];
        const b = data[i + 2];
        const max = Math.max(r, g, b);
        const min = Math.min(r, g, b);
        const sat = max === 0 ? 0 : (max - min) / max;
        const lum = max / 255;
        if (lum < 0.16 || lum > 0.94) continue;
        const w = 0.25 + sat * 2.5;
        rSum += r * w;
        gSum += g * w;
        bSum += b * w;
        weight += w;
      }
      if (weight > 0.5) {
        const r = Math.min(255, Math.round(rSum / weight + 18));
        const g = Math.min(255, Math.round(gSum / weight + 10));
        const b = Math.min(255, Math.round(bSum / weight + 18));
        document.documentElement.style.setProperty('--glow-rgb', `${r}, ${g}, ${b}`);
      }
    } catch {
      document.documentElement.style.setProperty('--glow-rgb', THEME_DEFAULT_GLOW[state.settings.theme] || '255, 94, 156');
    }
  };
  img.src = url;
}

function getFilteredTracksForView() {
  let list = [];
  if (state.view === 'all-music') list = [...state.localTracks];
  else if (state.view === 'online') list = [...state.onlineTracks];
  else if (state.view === 'liked') {
    list = Array.from(state.likedIds).map(findTrackById).filter(Boolean);
  } else if (state.view === 'history') {
    list = [...state.history];
  } else if (state.view === 'queue') {
    list = [...state.queue];
  }

  const q = state.searchQuery.trim().toLowerCase();
  if (q && state.view !== 'online') {
    list = list.filter(
      (t) =>
        (t.title || '').toLowerCase().includes(q) ||
        (t.artist || '').toLowerCase().includes(q) ||
        (t.album || '').toLowerCase().includes(q),
    );
  }

  if (state.view === 'all-music' || state.view === 'liked') {
    if (state.sort === 'title') {
      list.sort((a, b) => (a.title || '').localeCompare(b.title || '', undefined, { sensitivity: 'base' }));
    } else if (state.sort === 'artist') {
      list.sort((a, b) => (a.artist || '').localeCompare(b.artist || '', undefined, { sensitivity: 'base' }));
    } else if (state.sort === 'recent') {
      list.sort((a, b) => (b.addedAt || b.mtimeMs || 0) - (a.addedAt || a.mtimeMs || 0));
    } else if (state.sort === 'duration') {
      list.sort((a, b) => (b.duration || 0) - (a.duration || 0));
    }
  }
  return list;
}

function updateNavCounts() {
  $('count-all').textContent = String(state.localTracks.length);
  $('count-online').textContent = state.onlineTracks.length ? String(state.onlineTracks.length) : '';
  $('count-liked').textContent = String(state.likedIds.size);
  $('count-history').textContent = String(state.history.length);
  $('count-queue').textContent = String(state.queue.length);
}

function renderFolders() {
  const wrap = $('folder-list');
  wrap.textContent = '';
  if (state.folders.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'muted';
    empty.style.padding = '6px';
    empty.textContent = 'No folders added yet';
    wrap.appendChild(empty);
    return;
  }
  for (const folder of state.folders) {
    const row = document.createElement('div');
    row.className = 'folder-item';
    const name = document.createElement('span');
    name.className = 'folder-name';
    const parts = folder.split(/[\\/]/).filter(Boolean);
    name.textContent = parts[parts.length - 1] || folder;
    name.title = folder;
    const rm = document.createElement('button');
    rm.className = 'folder-rm';
    rm.type = 'button';
    rm.textContent = '×';
    rm.title = 'Remove folder';
    rm.addEventListener('click', async () => {
      const res = await window.alya.library.removeFolder(folder);
      state.folders = res.folders || [];
      if (Array.isArray(res.tracks)) state.localTracks = res.tracks;
      renderFolders();
      refreshView();
      showToast('Folder removed');
    });
    row.append(name, rm);
    wrap.appendChild(row);
  }
}

function buildTrackRow(track, idx, { isActive, isPlaying, isLiked }) {
  const row = document.createElement('div');
  row.className = 'track-row';
  if (isActive) row.classList.add('is-active');
  if (isPlaying) row.classList.add('is-playing');
  row.dataset.id = track.id;

  const idxCell = document.createElement('span');
  idxCell.className = 'row-idx';
  idxCell.textContent = String(idx + 1);

  const main = document.createElement('div');
  main.className = 'row-main';

  if (track.artworkUrl) {
    const img = document.createElement('img');
    img.className = 'row-art';
    img.src = track.artworkUrl;
    img.alt = '';
    img.loading = 'lazy';
    img.decoding = 'async';
    img.onerror = () => {
      const fb = document.createElement('div');
      fb.className = 'row-art-fallback';
      fb.textContent = initials(track.title);
      img.replaceWith(fb);
    };
    main.appendChild(img);
  } else {
    const fb = document.createElement('div');
    fb.className = 'row-art-fallback';
    fb.textContent = initials(track.title);
    main.appendChild(fb);
  }

  const text = document.createElement('div');
  text.className = 'row-text';
  const title = document.createElement('div');
  title.className = 'row-title';
  title.textContent = track.title || 'Untitled';
  const artist = document.createElement('div');
  artist.className = 'row-artist';
  artist.textContent = track.artist || 'Unknown Artist';
  text.append(title, artist);
  main.appendChild(text);

  const album = document.createElement('div');
  album.className = 'row-album';
  album.textContent = track.album || (track.source === 'remote' ? 'Online Stream' : '');

  const dur = document.createElement('div');
  dur.className = 'row-dur';
  dur.textContent = track.duration > 0 ? formatTime(track.duration) : '—';

  const actions = document.createElement('div');
  actions.className = 'row-actions';

  const likeBtn = document.createElement('button');
  likeBtn.className = 'icon-btn';
  likeBtn.type = 'button';
  likeBtn.dataset.action = 'like';
  likeBtn.title = 'Like';
  likeBtn.textContent = '♥';
  if (isLiked) likeBtn.classList.add('is-liked');
  likeBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    toggleLike(track);
  });

  const qBtn = document.createElement('button');
  qBtn.className = 'icon-btn';
  qBtn.type = 'button';
  qBtn.title = 'Play next';
  qBtn.textContent = '+';
  qBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    addNextToQueue(track);
  });

  actions.append(likeBtn, qBtn);
  row.append(idxCell, main, album, dur, actions);

  row.addEventListener('click', () => {
    const visible = getFilteredTracksForView();
    playFromList(track, visible, true);
  });

  return row;
}

const vlist = new VirtualTrackList($('virtual-list'), {
  rowHeight: 56,
  overscan: 10,
  renderRow: buildTrackRow,
  emptyElement: $('empty-state'),
});

const engine = new DualDeckAudioEngine({
  settings: state.settings,
  onState: (s) => {
    state.isPlaying = s.isPlaying;
    $('btn-play').textContent = s.isPlaying ? '❚❚' : '▶';
    $('deck-indicator').textContent = s.activeDeck || 'A';
    $('dock-eq').classList.toggle('is-active', s.isPlaying);
    vlist.setPlaybackState(state.currentTrack?.id || null, s.isPlaying, state.likedIds);
    updateDockLike();
    if (s.usingCache) $('dock-status').textContent = '0ms disk cache';
  },
  onTime: ({ currentTime, duration, buffered }) => {
    state.currentTimeSec = currentTime;
    state.durationSec = duration;
    $('time-current').textContent = formatTime(currentTime);
    $('time-total').textContent = formatTime(duration);
    const pct = duration > 0 ? Math.max(0, Math.min(100, (currentTime / duration) * 100)) : 0;
    const bufPct = duration > 0 ? Math.max(0, Math.min(100, (buffered / duration) * 100)) : 0;
    $('seek-progress').style.width = `${pct}%`;
    $('seek-buffered').style.width = `${bufPct}%`;
  },
  onTrackChange: (track) => {
    state.currentTrack = track;
    $('dock-title').textContent = track.title || 'Untitled';
    $('dock-artist').textContent = track.artist || 'Unknown Artist';
    $('dock-art-fallback').textContent = initials(track.title);
    const artEl = $('dock-art');
    if (track.artworkUrl) {
      artEl.src = track.artworkUrl;
      artEl.classList.add('has-src');
      $('dock-art-fallback').style.display = 'none';
      extractGlowColorAsync(track.artworkUrl);
    } else {
      artEl.removeAttribute('src');
      artEl.classList.remove('has-src');
      $('dock-art-fallback').style.display = 'flex';
      extractGlowColorAsync(null);
    }
    recordHistory(track);
    updateDockLike();
    vlist.setPlaybackState(track.id, state.isPlaying, state.likedIds);
  },
  onStatus: (msg) => {
    $('dock-status').textContent = msg || '';
  },
  onError: (msg) => {
    showToast(msg, 3200);
  },
  getUpcomingTracks: (count) => getUpcoming(count),
  onRequestAdvance: (fromCrossfade) => advanceQueueIndex(fromCrossfade),
});

function getUpcoming(count = 2) {
  if (state.queue.length === 0 || state.queueIndex < 0) return [];
  const out = [];
  for (let i = 1; i <= count; i += 1) {
    let idx = state.queueIndex + i;
    if (idx >= state.queue.length) {
      if (state.repeat === 'all') idx %= state.queue.length;
      else break;
    }
    const t = state.queue[idx];
    if (t && t.id !== state.currentTrack?.id) out.push(t);
  }
  return out;
}

function advanceQueueIndex(isCrossfade = false) {
  if (state.queue.length === 0) return null;
  if (state.repeat === 'one' && !isCrossfade) {
    return state.queue[state.queueIndex] || null;
  }
  let nextIdx = state.queueIndex + 1;
  if (nextIdx >= state.queue.length) {
    if (state.repeat === 'all') nextIdx = 0;
    else return null;
  }
  state.queueIndex = nextIdx;
  return state.queue[nextIdx] || null;
}

function playFromList(track, list, isManualSkip = true) {
  if (!track) return;
  const sourceList = Array.isArray(list) && list.length > 0 ? [...list] : [track];
  state.queue = state.shuffle
    ? [track, ...sourceList.filter((t) => t.id !== track.id).sort(() => Math.random() - 0.5)]
    : sourceList;
  state.queueIndex = state.queue.findIndex((t) => t.id === track.id);
  updateNavCounts();
  engine.playTrack(track, { isManualSkip, startTime: 0 });
}

function addNextToQueue(track) {
  if (!track) return;
  if (state.queue.length === 0) {
    playFromList(track, [track], false);
    return;
  }
  const insertAt = Math.min(state.queue.length, Math.max(0, state.queueIndex + 1));
  state.queue.splice(insertAt, 0, track);
  updateNavCounts();
  showToast(`Queued next: ${track.title}`);
}

function playNext() {
  if (state.queue.length === 0) return;
  let nextIdx = state.queueIndex + 1;
  if (nextIdx >= state.queue.length) {
    if (state.repeat === 'all') nextIdx = 0;
    else return;
  }
  state.queueIndex = nextIdx;
  engine.playTrack(state.queue[nextIdx], { isManualSkip: true, startTime: 0 });
}

function playPrev() {
  if (state.queue.length === 0) return;
  if (state.currentTimeSec > 3.5) {
    engine.seek(0);
    return;
  }
  let prevIdx = state.queueIndex - 1;
  if (prevIdx < 0) prevIdx = state.repeat === 'all' ? state.queue.length - 1 : 0;
  state.queueIndex = prevIdx;
  engine.playTrack(state.queue[prevIdx], { isManualSkip: true, startTime: 0 });
}

function toggleLike(track) {
  if (!track) return;
  if (state.likedIds.has(track.id)) state.likedIds.delete(track.id);
  else state.likedIds.add(track.id);
  updateDockLike();
  updateNavCounts();
  vlist.setPlaybackState(state.currentTrack?.id || null, state.isPlaying, state.likedIds);
  if (state.view === 'liked') refreshView();
  window.alya.saveState({ likedIds: Array.from(state.likedIds) }).catch(() => {});
}

function updateDockLike() {
  const liked = state.currentTrack ? state.likedIds.has(state.currentTrack.id) : false;
  $('dock-like').classList.toggle('is-liked', liked);
}

function recordHistory(track) {
  if (!track) return;
  state.history = [track, ...state.history.filter((t) => t.id !== track.id)].slice(0, 120);
  updateNavCounts();
  window.alya.saveState({ history: state.history }).catch(() => {});
}

function refreshView() {
  const isSettings = state.view === 'settings';
  $('view-tracks').classList.toggle('is-active', !isSettings);
  $('view-settings').classList.toggle('is-active', isSettings);

  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.classList.toggle('is-active', btn.dataset.view === state.view);
  });

  if (isSettings) {
    refreshCacheStats();
    return;
  }

  const meta = {
    'all-music': ['All Music', `${state.localTracks.length} local tracks • Virtualized 120fps scrolling`],
    online: ['Discover Online', 'Fast 96–160 kbps streams with 500 MB LRU disk pre-caching'],
    liked: ['Liked Tracks', `${state.likedIds.size} saved favorites`],
    history: ['Recently Played', `${state.history.length} recent tracks`],
    queue: ['Up Next Queue', `${state.queue.length} queued tracks`],
  }[state.view] || ['All Music', ''];

  $('view-title').textContent = meta[0];
  $('view-subtitle').textContent = meta[1];

  const items = getFilteredTracksForView();
  if (items.length === 0) {
    if (state.view === 'online') {
      $('empty-title').textContent = 'Search online music';
      $('empty-desc').textContent = 'Type a song or artist in the search bar above and click Search Online.';
      $('empty-add-btn').style.display = 'none';
    } else if (state.view === 'all-music') {
      $('empty-title').textContent = state.searchQuery ? 'No matching songs' : 'Your library is empty';
      $('empty-desc').textContent = state.searchQuery
        ? 'Try a different filter or search online.'
        : 'Add a music folder or drag and drop MP3, FLAC, M4A, Opus, or WAV files here.';
      $('empty-add-btn').style.display = state.searchQuery ? 'none' : 'inline-flex';
    } else {
      $('empty-title').textContent = 'Nothing here yet';
      $('empty-desc').textContent = 'Tracks you like or play will show up here automatically.';
      $('empty-add-btn').style.display = 'none';
    }
  }

  vlist.setData(items, {
    activeTrackId: state.currentTrack?.id || null,
    isPlaying: state.isPlaying,
    likedSet: state.likedIds,
  });
  updateNavCounts();
}

async function refreshCacheStats() {
  try {
    const stats = await window.alya.cache.stats();
    const pct = stats.capBytes > 0 ? Math.min(100, (stats.totalBytes / stats.capBytes) * 100) : 0;
    $('cache-stats-text').textContent = `${stats.count} cached tracks • ${formatBytes(stats.totalBytes)} / ${formatBytes(stats.capBytes)}`;
    $('cache-bar-fill').style.width = `${pct}%`;
  } catch {
    $('cache-stats-text').textContent = 'Cache ready (500 MB LRU cap)';
  }
}

function saveSettingsPatch(patch) {
  state.settings = { ...state.settings, ...patch };
  engine.updateSettings(patch);
  window.alya.saveState({ settings: state.settings }).catch(() => {});
}

async function performOnlineSearch() {
  const q = $('global-search').value.trim();
  if (!q) {
    showToast('Type a song or artist name first');
    return;
  }
  state.view = 'online';
  $('view-subtitle').textContent = `Searching "${q}"...`;
  refreshView();
  try {
    const results = await window.alya.searchRemote(q);
    state.onlineTracks = Array.isArray(results) ? results : [];
    refreshView();
    if (state.onlineTracks.length === 0) {
      showToast('No online results found (check internet or try another query)');
    }
  } catch {
    showToast('Online search failed — try again');
  }
}

// Live audio-reactive Midnight Rose bottom glow & mini equalizer animation
function startGlowLoop() {
  const eqBars = Array.from(document.querySelectorAll('#dock-eq i'));
  let smoothEnergy = 0.2;
  const tick = () => {
    const e = engine.getEnergy();
    const target = state.isPlaying ? Math.max(0.18, e.bass * 0.85 + e.overall * 0.45) : 0.14;
    smoothEnergy += (target - smoothEnergy) * 0.18;
    document.documentElement.style.setProperty('--glow-energy', smoothEnergy.toFixed(3));
    if (state.isPlaying) {
      for (let i = 0; i < eqBars.length; i += 1) {
        const h = Math.round(22 + (e.bars[i] || 0.2) * 78);
        eqBars[i].style.height = `${h}%`;
      }
    }
    requestAnimationFrame(tick);
  };
  requestAnimationFrame(tick);
}

function bindEvents() {
  // Window controls
  $('win-min').addEventListener('click', () => window.alya.windowControls.minimize());
  $('win-max').addEventListener('click', () => window.alya.windowControls.maximize());
  $('win-close').addEventListener('click', () => window.alya.windowControls.close());

  // Navigation
  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.view = btn.dataset.view;
      refreshView();
    });
  });

  // Search
  let searchTimer = null;
  $('global-search').addEventListener('input', (e) => {
    state.searchQuery = e.target.value;
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => refreshView(), 80);
  });
  $('global-search').addEventListener('keydown', (e) => {
    if (e.key === 'Enter') performOnlineSearch();
  });
  $('online-search-btn').addEventListener('click', performOnlineSearch);

  // Sort & actions
  $('sort-select').addEventListener('change', (e) => {
    state.sort = e.target.value;
    refreshView();
  });
  $('btn-play-all').addEventListener('click', () => {
    const items = getFilteredTracksForView();
    if (items.length > 0) playFromList(items[0], items, true);
  });
  $('btn-shuffle-all').addEventListener('click', () => {
    const items = getFilteredTracksForView();
    if (items.length === 0) return;
    state.shuffle = true;
    $('btn-shuffle').classList.add('is-active');
    const pick = items[Math.floor(Math.random() * items.length)];
    playFromList(pick, items, true);
  });

  // Folder & file import
  const addFolder = async () => {
    const res = await window.alya.library.addFolder();
    if (!res?.canceled) {
      state.folders = res.folders || state.folders;
      if (Array.isArray(res.tracks)) state.localTracks = res.tracks;
      renderFolders();
      refreshView();
      showToast(`Indexed ${state.localTracks.length} local tracks`);
    }
  };
  $('btn-add-folder').addEventListener('click', addFolder);
  $('empty-add-btn').addEventListener('click', addFolder);
  $('btn-add-files').addEventListener('click', async () => {
    const res = await window.alya.library.addFiles();
    if (res && !res.canceled && Array.isArray(res.tracks)) {
      state.localTracks = res.tracks;
      refreshView();
      showToast(`Library updated (${state.localTracks.length} tracks)`);
    }
  });
  $('btn-rescan').addEventListener('click', async () => {
    showToast('Scanning library changes...');
    const res = await window.alya.library.scanFolders();
    if (Array.isArray(res.tracks)) state.localTracks = res.tracks;
    refreshView();
    showToast(
      res.changed
        ? `Updated: +${res.diff.added} / ~${res.diff.modified} / -${res.diff.removed}`
        : 'Library is already up to date',
    );
  });

  // Transport controls
  $('btn-play').addEventListener('click', () => engine.togglePlayPause());
  $('btn-next').addEventListener('click', playNext);
  $('btn-prev').addEventListener('click', playPrev);
  $('btn-shuffle').addEventListener('click', () => {
    state.shuffle = !state.shuffle;
    $('btn-shuffle').classList.toggle('is-active', state.shuffle);
  });
  $('btn-repeat').addEventListener('click', () => {
    state.repeat = state.repeat === 'all' ? 'one' : state.repeat === 'one' ? 'off' : 'all';
    const btn = $('btn-repeat');
    btn.classList.toggle('is-active', state.repeat !== 'off');
    btn.textContent = state.repeat === 'one' ? '1' : '↻';
    showToast(`Repeat: ${state.repeat}`);
  });
  $('dock-like').addEventListener('click', () => toggleLike(state.currentTrack));

  // Seek bar
  $('seek-bar').addEventListener('click', (e) => {
    if (state.durationSec <= 0) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    engine.seek(ratio * state.durationSec);
  });

  // Volume & Mute
  $('volume-slider').addEventListener('input', (e) => {
    const v = Number(e.target.value);
    engine.setVolume(v);
    saveSettingsPatch({ volume: v });
  });
  $('btn-mute').addEventListener('click', () => {
    const muted = engine.toggleMute();
    $('btn-mute').textContent = muted ? '🔇' : '🔊';
  });

  // Settings
  $('setting-crossfade').addEventListener('input', (e) => {
    const sec = Number(e.target.value);
    $('crossfade-val').textContent = `${sec}s`;
    saveSettingsPatch({ crossfadeSeconds: sec });
  });
  $('setting-crossfade-manual').addEventListener('change', (e) => {
    saveSettingsPatch({ crossfadeManualSkip: e.target.checked });
  });
  $('setting-preload').addEventListener('change', (e) => {
    saveSettingsPatch({ smartPreloading: e.target.checked });
  });
  $('setting-autoskip').addEventListener('change', (e) => {
    saveSettingsPatch({ autoSkipOnError: e.target.checked });
  });
  $('setting-cache-enabled').addEventListener('change', (e) => {
    saveSettingsPatch({ audioCacheEnabled: e.target.checked });
  });
  $('setting-bitrate').addEventListener('change', (e) => {
    saveSettingsPatch({ preferredBitrate: e.target.value });
  });
  $('btn-clear-cache').addEventListener('click', async () => {
    await window.alya.cache.clear();
    engine.prefetchedIds.clear();
    await refreshCacheStats();
    showToast('Audio cache cleared');
  });
  document.querySelectorAll('[data-theme-choice]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const choice = btn.dataset.themeChoice;
      applyTheme(choice);
      saveSettingsPatch({ theme: choice });
    });
  });

  // Drag-and-drop import
  let dragDepth = 0;
  window.addEventListener('dragenter', (e) => {
    e.preventDefault();
    dragDepth += 1;
    $('drop-overlay').classList.add('is-visible');
  });
  window.addEventListener('dragover', (e) => e.preventDefault());
  window.addEventListener('dragleave', () => {
    dragDepth = Math.max(0, dragDepth - 1);
    if (dragDepth === 0) $('drop-overlay').classList.remove('is-visible');
  });
  window.addEventListener('drop', async (e) => {
    e.preventDefault();
    dragDepth = 0;
    $('drop-overlay').classList.remove('is-visible');
    const paths = Array.from(e.dataTransfer?.files || [])
      .map((f) => window.alya.getPathForFile(f))
      .filter(Boolean);
    if (paths.length === 0) return;
    const res = await window.alya.library.addFiles(paths);
    if (Array.isArray(res?.tracks)) {
      state.localTracks = res.tracks;
      refreshView();
      showToast(`Imported ${paths.length} item(s)`);
    }
  });

  let sleepTimerInterval = null;
  function updateSleepTimerUi() {
    const label = $('sleep-timer-status');
    if (!label) return;
    if (!state.sleepTimerEndAt) {
      label.textContent = 'Sleep timer is off.';
      return;
    }
    const remMs = state.sleepTimerEndAt - Date.now();
    if (remMs <= 0) {
      state.sleepTimerEndAt = 0;
      clearInterval(sleepTimerInterval);
      sleepTimerInterval = null;
      $('setting-sleep-timer').value = '0';
      label.textContent = 'Sleep timer finished — paused playback.';
      engine.pause();
      showToast('Sleep timer paused playback');
      return;
    }
    const remSec = Math.ceil(remMs / 1000);
    const mins = Math.floor(remSec / 60);
    const secs = remSec % 60;
    label.textContent = `Pausing in ${mins}:${String(secs).padStart(2, '0')}`;
  }

  $('setting-speed').addEventListener('input', (e) => {
    const rate = engine.setPlaybackRate(Number(e.target.value));
    $('speed-val').textContent = `${rate.toFixed(2)}×`;
    saveSettingsPatch({ playbackRate: rate });
  });
  $('setting-sleep-timer').addEventListener('change', (e) => {
    const minutes = Number(e.target.value) || 0;
    clearInterval(sleepTimerInterval);
    sleepTimerInterval = null;
    if (minutes <= 0) {
      state.sleepTimerEndAt = 0;
      updateSleepTimerUi();
      showToast('Sleep timer turned off');
      return;
    }
    state.sleepTimerEndAt = Date.now() + minutes * 60_000;
    updateSleepTimerUi();
    sleepTimerInterval = setInterval(updateSleepTimerUi, 1000);
    showToast(`Sleep timer set for ${minutes} min`);
  });

  // Keyboard shortcuts
  window.addEventListener('keydown', (e) => {
    const tag = (e.target?.tagName || '').toLowerCase();
    const isInput = tag === 'input' || tag === 'textarea' || tag === 'select';
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      $('global-search').focus();
      $('global-search').select();
      return;
    }
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'l') {
      e.preventDefault();
      if (state.currentTrack) toggleLike(state.currentTrack);
      return;
    }
    if (isInput) return;
    if (e.code === 'Space') {
      e.preventDefault();
      engine.togglePlayPause();
    } else if (e.key === 'ArrowRight' && e.ctrlKey) {
      playNext();
    } else if (e.key === 'ArrowLeft' && e.ctrlKey) {
      playPrev();
    } else if (e.key === 'ArrowUp' && (e.ctrlKey || e.metaKey)) {
      e.preventDefault();
      const v = Math.min(1, Number((state.settings.volume + 0.05).toFixed(2)));
      engine.setVolume(v);
      $('volume-slider').value = String(v);
      saveSettingsPatch({ volume: v });
      showToast(`Volume: ${Math.round(v * 100)}%`);
    } else if (e.key === 'ArrowDown' && (e.ctrlKey || e.metaKey)) {
      e.preventDefault();
      const v = Math.max(0, Number((state.settings.volume - 0.05).toFixed(2)));
      engine.setVolume(v);
      $('volume-slider').value = String(v);
      saveSettingsPatch({ volume: v });
      showToast(`Volume: ${Math.round(v * 100)}%`);
    } else if (e.key === 'ArrowRight') {
      engine.seek(state.currentTimeSec + 5);
    } else if (e.key === 'ArrowLeft') {
      engine.seek(state.currentTimeSec - 5);
    } else if (e.key.toLowerCase() === 'm') {
      const muted = engine.toggleMute();
      $('btn-mute').textContent = muted ? '🔇' : '🔊';
    }
  });

  // Global OS media keys from Electron main process
  if (typeof window.alya.onMediaCommand === 'function') {
    window.alya.onMediaCommand((cmd) => {
      if (cmd === 'play-pause') engine.togglePlayPause();
      else if (cmd === 'next') playNext();
      else if (cmd === 'prev') playPrev();
    });
  }

  // Windows Media Session / keyboard media keys
  if ('mediaSession' in navigator) {
    try {
      navigator.mediaSession.setActionHandler('play', () => engine.resume());
      navigator.mediaSession.setActionHandler('pause', () => engine.pause());
      navigator.mediaSession.setActionHandler('previoustrack', playPrev);
      navigator.mediaSession.setActionHandler('nexttrack', playNext);
      navigator.mediaSession.setActionHandler('seekto', (details) => {
        if (details && Number.isFinite(details.seekTime)) engine.seek(details.seekTime);
      });
    } catch {}
  }

  // Background incremental library updates from main process
  window.alya.library.onUpdated((payload) => {
    if (Array.isArray(payload?.tracks)) {
      state.localTracks = payload.tracks;
      refreshView();
    }
  });
}

async function init() {
  bindEvents();
  startGlowLoop();

  // 0ms startup: load cached local library + persisted state in parallel
  const [version, savedState, cachedLib] = await Promise.all([
    window.alya.getVersion().catch(() => '1.1.0'),
    window.alya.getState().catch(() => ({})),
    window.alya.library.getCached().catch(() => ({ tracks: [], folders: [] })),
  ]);

  $('app-version').textContent = `v${version}`;
  if (savedState?.settings) state.settings = { ...state.settings, ...savedState.settings };
  if (Array.isArray(savedState?.likedIds)) state.likedIds = new Set(savedState.likedIds);
  if (Array.isArray(savedState?.history)) state.history = savedState.history;
  if (Array.isArray(savedState?.folders)) state.folders = savedState.folders;
  if (Array.isArray(cachedLib?.tracks)) state.localTracks = cachedLib.tracks;

  // Sync UI controls from persisted state
  applyTheme(state.settings.theme);
  engine.updateSettings(state.settings);
  $('setting-crossfade').value = String(state.settings.crossfadeSeconds);
  $('crossfade-val').textContent = `${state.settings.crossfadeSeconds}s`;
  $('setting-crossfade-manual').checked = Boolean(state.settings.crossfadeManualSkip);
  $('setting-preload').checked = Boolean(state.settings.smartPreloading);
  $('setting-autoskip').checked = Boolean(state.settings.autoSkipOnError);
  $('setting-cache-enabled').checked = Boolean(state.settings.audioCacheEnabled);
  $('setting-bitrate').value = String(state.settings.preferredBitrate || '160');
  $('volume-slider').value = String(state.settings.volume ?? 0.9);
  const initRate = Number(state.settings.playbackRate) || 1;
  $('setting-speed').value = String(initRate);
  $('speed-val').textContent = `${initRate.toFixed(2)}×`;
  $('btn-repeat').classList.toggle('is-active', state.repeat !== 'off');

  renderFolders();
  refreshView();
}

init();
