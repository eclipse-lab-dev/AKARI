/**
 * Alya Beat Desktop — 0-Second Dual-Deck Web Audio Engine
 *
 * Architecture:
 *   deckA (HTMLAudioElement) -> MediaElementAudioSourceNode -> GainNode (gainA) \
 *                                                                                 -> DynamicsCompressorNode -> AnalyserNode -> AudioContext.destination
 *   deckB (HTMLAudioElement) -> MediaElementAudioSourceNode -> GainNode (gainB) /
 *
 * Key Guarantees:
 * - True overlapping Equal-Power crossfade: cos(t * PI/2) / sin(t * PI/2), 0-12s (default 3s)
 * - Smooth 200ms fade-out on pause, 200ms fade-in on resume, click-free dip-and-rise on seek
 * - Smart Preloading: after 10s played or <= 45s left, stages next track in standby deck & disk-caches next 2 tracks
 * - Anti-Stall / Anti-Pause Watchdog: detects waiting/stalled/frozen playback > 3.5s, recovers cleanly from exact position,
 *   invalidates corrupt disk cache entries, tries fallback URL, and auto-skips if a stream stays dead.
 * - Audio-first loading: starts playback immediately without waiting for artwork or lyrics.
 */

const WATCHDOG_INTERVAL_MS = 600;
const STALL_THRESHOLD_MS = 3500;
const MAX_RECOVERY_ATTEMPTS = 4;
const PRELOAD_AFTER_SECONDS = 10;
const PRELOAD_REMAINING_SECONDS = 45;
const PAUSE_FADE_SEC = 0.2;
const SEEK_DIP_SEC = 0.06;

export class DualDeckAudioEngine {
  constructor(options = {}) {
    this.onState = options.onState || (() => {});
    this.onTime = options.onTime || (() => {});
    this.onTrackChange = options.onTrackChange || (() => {});
    this.onStatus = options.onStatus || (() => {});
    this.onError = options.onError || (() => {});
    this.getUpcomingTracks = options.getUpcomingTracks || (() => []);
    this.onRequestAdvance = options.onRequestAdvance || (() => null);

    this.settings = {
      crossfadeSeconds: 3,
      crossfadeManualSkip: false,
      smartPreloading: true,
      autoSkipOnError: true,
      gaplessPlayback: true,
      volume: 0.9,
      playbackRate: 1,
      ...(options.settings || {}),
    };

    this.ctx = null;
    this.masterGain = null;
    this.compressor = null;
    this.analyser = null;
    this.analyserData = null;

    this.decks = [
      this._createDeck('A'),
      this._createDeck('B'),
    ];
    this.activeIdx = 0;
    this.isCrossfading = false;
    this.crossfadeRaf = null;
    this.crossfadeTriggeredForId = null;

    this.currentTrack = null;
    this.stagedTrack = null;
    this.stagedUrl = null;
    this.stagedDeckIdx = -1;
    this.preloadedForId = null;
    this.prefetchedIds = new Set();

    this.intendedPlaying = false;
    this.isBuffering = false;
    this.muted = false;
    this.lastGoodTime = 0;
    this.lastProgressWallMs = 0;
    this.stallSinceWallMs = 0;
    this.recoveryAttempts = 0;
    this.recoveryTimer = null;
    this.consecutiveSkips = 0;
    this.interruptedByOffline = false;

    this._watchdogTimer = null;
    this._setupUnlockHandlers();
    this._setupNetworkHandlers();
    this._startWatchdog();
  }

  get activeDeck() {
    return this.decks[this.activeIdx];
  }

  get standbyIdx() {
    return this.activeIdx === 0 ? 1 : 0;
  }

  get standbyDeck() {
    return this.decks[this.standbyIdx];
  }

  _createDeck(label) {
    const el = new Audio();
    el.preload = 'auto';
    el.crossOrigin = 'anonymous';
    el.playsInline = true;
    el.dataset.deck = label;

    const deck = {
      label,
      el,
      source: null,
      gain: null,
      track: null,
      resolvedUrl: null,
      usingCache: false,
      triedFallback: false,
      bypassCache: false,
    };
    this._bindDeckEvents(deck);
    return deck;
  }

  _ensureAudioContext() {
    if (!this.ctx) {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      this.ctx = new AudioCtx({ latencyHint: 'playback' });

      this.masterGain = this.ctx.createGain();
      this.masterGain.gain.value = this.muted ? 0 : this._clampVolume(this.settings.volume);

      // Gentle safety limiter so equal-power crossfades & loud masters never clip
      this.compressor = this.ctx.createDynamicsCompressor();
      this.compressor.threshold.value = -2;
      this.compressor.knee.value = 12;
      this.compressor.ratio.value = 4;
      this.compressor.attack.value = 0.005;
      this.compressor.release.value = 0.12;

      this.analyser = this.ctx.createAnalyser();
      this.analyser.fftSize = 128;
      this.analyser.smoothingTimeConstant = 0.82;
      this.analyserData = new Uint8Array(this.analyser.frequencyBinCount);

      this.masterGain.connect(this.compressor);
      this.compressor.connect(this.analyser);
      this.analyser.connect(this.ctx.destination);
    }

    for (const deck of this.decks) {
      if (!deck.source) {
        try {
          deck.source = this.ctx.createMediaElementSource(deck.el);
          deck.gain = this.ctx.createGain();
          deck.gain.gain.value = deck === this.activeDeck ? 1 : 0;
          deck.source.connect(deck.gain);
          deck.gain.connect(this.masterGain);
        } catch {
          // Already created
        }
      }
    }

    if (this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
  }

  _setupUnlockHandlers() {
    const resume = () => {
      if (this.ctx && this.ctx.state === 'suspended') {
        this.ctx.resume().catch(() => {});
      }
    };
    window.addEventListener('pointerdown', resume, { passive: true });
    window.addEventListener('keydown', resume, { passive: true });
  }

  _setupNetworkHandlers() {
    window.addEventListener('offline', () => {
      if (this.intendedPlaying && this.currentTrack?.source === 'remote' && !this.activeDeck.usingCache) {
        this.interruptedByOffline = true;
        this.onStatus('Offline — waiting for connection...');
      }
    });
    window.addEventListener('online', () => {
      if (this.interruptedByOffline && this.intendedPlaying) {
        this.interruptedByOffline = false;
        this.onStatus('Back online — resuming playback');
        this._recoverActiveDeck('network-restored');
      }
    });
  }

  _bindDeckEvents(deck) {
    const el = deck.el;

    el.addEventListener('playing', () => {
      if (deck !== this.activeDeck) return;
      this.isBuffering = false;
      this.stallSinceWallMs = 0;
      this.lastProgressWallMs = performance.now();
      this.recoveryAttempts = 0;
      this.consecutiveSkips = 0;
      this.interruptedByOffline = false;
      window.alya?.setPowerPlaying(true);
      this._emitState();
    });

    el.addEventListener('waiting', () => {
      if (deck !== this.activeDeck || !this.intendedPlaying || this.isCrossfading) return;
      this.isBuffering = true;
      if (!this.stallSinceWallMs) this.stallSinceWallMs = performance.now();
      this.onStatus('Buffering smoothly...');
      this._emitState();
    });

    el.addEventListener('stalled', () => {
      if (deck !== this.activeDeck || !this.intendedPlaying || this.isCrossfading) return;
      if (!this.stallSinceWallMs) this.stallSinceWallMs = performance.now();
    });

    el.addEventListener('timeupdate', () => {
      if (deck !== this.activeDeck) return;
      const t = el.currentTime || 0;
      const dur = Number.isFinite(el.duration) && el.duration > 0 ? el.duration : (this.currentTrack?.duration || 0);
      if (t > this.lastGoodTime + 0.05 || (t < this.lastGoodTime && !el.paused)) {
        this.lastGoodTime = t;
        this.lastProgressWallMs = performance.now();
        this.stallSinceWallMs = 0;
      }
      this.onTime({ currentTime: t, duration: dur, buffered: this._getBufferedEnd(el) });
      this._updateMediaSessionPosition(t, dur);
      this._checkPreloadAndCrossfade(t, dur);
    });

    el.addEventListener('loadedmetadata', () => {
      if (deck !== this.activeDeck) return;
      const dur = Number.isFinite(el.duration) && el.duration > 0 ? el.duration : (this.currentTrack?.duration || 0);
      this.onTime({ currentTime: el.currentTime || 0, duration: dur, buffered: this._getBufferedEnd(el) });
    });

    el.addEventListener('ended', () => {
      if (deck !== this.activeDeck || this.isCrossfading) return;
      if (!this.intendedPlaying) return;
      this._handleNaturalTrackEnd();
    });

    el.addEventListener('error', () => {
      if (deck !== this.activeDeck) {
        if (deck === this.standbyDeck && this.stagedDeckIdx === this.standbyIdx) {
          this.stagedTrack = null;
          this.stagedUrl = null;
          this.stagedDeckIdx = -1;
        }
        return;
      }
      if (!this.intendedPlaying) return;
      this._recoverActiveDeck('media-error');
    });
  }

  _getBufferedEnd(el) {
    try {
      if (!el.buffered || el.buffered.length === 0) return 0;
      const ct = el.currentTime || 0;
      for (let i = 0; i < el.buffered.length; i += 1) {
        const start = el.buffered.start(i);
        const end = el.buffered.end(i);
        if (ct >= start - 0.5 && ct <= end + 0.5) return end;
      }
      return el.buffered.end(el.buffered.length - 1);
    } catch {
      return 0;
    }
  }

  _clampVolume(v) {
    return Math.max(0, Math.min(1, Number.isFinite(v) ? v : 0.9));
  }

  _clampPlaybackRate(r) {
    return Math.max(0.5, Math.min(2.0, Number.isFinite(r) ? r : 1.0));
  }

  updateSettings(patch) {
    this.settings = { ...this.settings, ...patch };
    const rate = this._clampPlaybackRate(this.settings.playbackRate);
    this.settings.playbackRate = rate;
    for (const d of this.decks) {
      try {
        d.el.preservesPitch = true;
        d.el.playbackRate = rate;
      } catch {}
    }
    if (this.masterGain && this.ctx) {
      const target = this.muted ? 0 : this._clampVolume(this.settings.volume);
      const now = this.ctx.currentTime;
      this.masterGain.gain.cancelScheduledValues(now);
      this.masterGain.gain.setTargetAtTime(target, now, 0.03);
    }
    if (!this.settings.smartPreloading) {
      this._clearStandby();
    }
    this._emitState();
  }

  setPlaybackRate(rate) {
    const clamped = this._clampPlaybackRate(Number(rate));
    this.updateSettings({ playbackRate: clamped });
    return clamped;
  }

  setVolume(val) {
    this.settings.volume = this._clampVolume(val);
    if (this.muted && this.settings.volume > 0) this.muted = false;
    this.updateSettings({ volume: this.settings.volume });
  }

  toggleMute() {
    this.muted = !this.muted;
    this.updateSettings({});
    return this.muted;
  }

  getEnergy() {
    if (!this.analyser || !this.analyserData || !this.intendedPlaying) {
      return { overall: 0, bass: 0, mid: 0, bars: [0.12, 0.16, 0.12, 0.14] };
    }
    this.analyser.getByteFrequencyData(this.analyserData);
    const n = this.analyserData.length;
    if (n === 0) return { overall: 0, bass: 0, mid: 0, bars: [0.12, 0.16, 0.12, 0.14] };
    let bassSum = 0;
    let midSum = 0;
    let allSum = 0;
    for (let i = 0; i < n; i += 1) {
      const v = this.analyserData[i] / 255;
      allSum += v;
      if (i < 6) bassSum += v;
      else if (i < 24) midSum += v;
    }
    const bass = Math.min(1, bassSum / 6);
    const mid = Math.min(1, midSum / 18);
    const overall = Math.min(1, allSum / n);
    const bars = [
      Math.max(0.14, (this.analyserData[1] || 0) / 255),
      Math.max(0.14, (this.analyserData[4] || 0) / 255),
      Math.max(0.14, (this.analyserData[9] || 0) / 255),
      Math.max(0.14, (this.analyserData[16] || 0) / 255),
    ];
    return { overall, bass, mid, bars };
  }

  async _resolvePlaybackUrl(track, bypassCache = false) {
    if (!track) return { url: '', usingCache: false };
    if (track.source === 'local') {
      return { url: track.streamUrl || track.url || '', usingCache: true };
    }
    if (!bypassCache && window.alya?.cache?.getCachedFileUrl) {
      try {
        const cachedUrl = await window.alya.cache.getCachedFileUrl(track.id);
        if (cachedUrl) return { url: cachedUrl, usingCache: true };
      } catch {
        // fall through to remote URL
      }
    }
    return { url: track.streamUrl || track.url || '', usingCache: false };
  }

  _rampGain(gainNode, fromVal, toVal, durationSec) {
    if (!this.ctx || !gainNode) return;
    const now = this.ctx.currentTime;
    const p = gainNode.gain;
    p.cancelScheduledValues(now);
    const start = fromVal !== null && fromVal !== undefined ? fromVal : p.value;
    p.setValueAtTime(Math.max(0, start), now);
    if (durationSec <= 0.005) {
      p.setValueAtTime(Math.max(0, toVal), now);
    } else {
      p.linearRampToValueAtTime(Math.max(0, toVal), now + durationSec);
    }
  }

  _stopCrossfadeAnimation() {
    if (this.crossfadeRaf) {
      cancelAnimationFrame(this.crossfadeRaf);
      this.crossfadeRaf = null;
    }
    this.isCrossfading = false;
  }

  _clearStandby() {
    const sb = this.standbyDeck;
    try {
      sb.el.pause();
      sb.el.removeAttribute('src');
      sb.el.load();
    } catch {}
    sb.track = null;
    sb.resolvedUrl = null;
    sb.usingCache = false;
    sb.triedFallback = false;
    this.stagedTrack = null;
    this.stagedUrl = null;
    this.stagedDeckIdx = -1;
    this.preloadedForId = null;
  }

  async playTrack(track, { isManualSkip = false, startTime = 0 } = {}) {
    if (!track) return;
    this._ensureAudioContext();
    clearTimeout(this.recoveryTimer);

    const prevDeck = this.activeDeck;
    const prevWasPlaying = this.intendedPlaying && !prevDeck.el.paused && Boolean(this.currentTrack);
    const canManualFade =
      isManualSkip && prevWasPlaying && this.settings.crossfadeManualSkip && this.settings.crossfadeSeconds > 0;

    // 0-second fast path: if this track is ALREADY staged in standby deck, swap decks instantly!
    if (
      this.stagedTrack?.id === track.id &&
      this.stagedDeckIdx === this.standbyIdx &&
      this.standbyDeck.el.readyState >= 1
    ) {
      const fadeSec = canManualFade ? Math.min(1.6, this.settings.crossfadeSeconds) : (prevWasPlaying ? 0.14 : 0);
      await this._swapToStandby(track, fadeSec, startTime);
      return;
    }

    this._stopCrossfadeAnimation();

    // Audio-first: update track metadata immediately without waiting for artwork
    this.currentTrack = track;
    this.crossfadeTriggeredForId = null;
    this.preloadedForId = null;
    this.lastGoodTime = startTime;
    this.lastProgressWallMs = performance.now();
    this.stallSinceWallMs = 0;
    this.recoveryAttempts = 0;
    this.interruptedByOffline = false;
    this.intendedPlaying = true;
    this.isBuffering = true;

    this.onTrackChange(track);
    this._updateMediaSessionMetadata(track);
    this._emitState();

    const { url, usingCache } = await this._resolvePlaybackUrl(track, false);
    if (this.currentTrack?.id !== track.id) return;

    if (!url) {
      this.onError(`No playable URL for "${track.title}"`);
      this._tryAutoSkip();
      return;
    }

    const targetIdx = prevWasPlaying ? this.standbyIdx : this.activeIdx;
    const targetDeck = this.decks[targetIdx];
    this._prepareDeckSource(targetDeck, track, url, usingCache);

    if (startTime > 0) {
      targetDeck.el.currentTime = startTime;
    }

    if (targetDeck !== prevDeck) {
      const fadeSec = canManualFade ? Math.min(1.8, this.settings.crossfadeSeconds) : 0.14;
      this.activeIdx = targetIdx;
      this.stagedTrack = null;
      this.stagedUrl = null;
      this.stagedDeckIdx = -1;
      try {
        await targetDeck.el.play();
      } catch {
        if (this.currentTrack?.id === track.id) {
          this._recoverActiveDeck('play-rejected');
        }
        return;
      }
      this._runEqualPowerCrossfade(prevDeck, targetDeck, fadeSec, () => {
        try {
          prevDeck.el.pause();
          prevDeck.el.currentTime = 0;
        } catch {}
        this._rampGain(prevDeck.gain, 0, 0, 0);
      });
    } else {
      this._rampGain(targetDeck.gain, 0, 1, 0.16);
      try {
        await targetDeck.el.play();
      } catch {
        this._recoverActiveDeck('play-rejected');
        return;
      }
    }

    window.alya?.setPowerPlaying(true);
    this.onStatus(usingCache && track.source === 'remote' ? 'Playing from 0ms disk cache' : '');
    this._emitState();
    this._schedulePrefetchSoon(track);
  }

  _prepareDeckSource(deck, track, url, usingCache) {
    deck.track = track;
    deck.resolvedUrl = url;
    deck.usingCache = usingCache;
    deck.triedFallback = false;
    deck.bypassCache = false;
    deck.el.crossOrigin = 'anonymous';
    deck.el.preload = 'auto';
    if (deck.el.src !== url) {
      deck.el.src = url;
      deck.el.load();
    }
  }

  async _swapToStandby(track, fadeSec, startTime = 0) {
    this._stopCrossfadeAnimation();
    const outDeck = this.activeDeck;
    const inDeck = this.standbyDeck;

    try { inDeck.el.currentTime = startTime > 0 ? startTime : 0; } catch {}

    this.activeIdx = this.standbyIdx;
    this.currentTrack = track;
    this.stagedTrack = null;
    this.stagedUrl = null;
    this.stagedDeckIdx = -1;
    this.preloadedForId = null;
    this.crossfadeTriggeredForId = null;
    this.lastGoodTime = startTime;
    this.lastProgressWallMs = performance.now();
    this.stallSinceWallMs = 0;
    this.recoveryAttempts = 0;
    this.intendedPlaying = true;
    this.isBuffering = false;

    this.onTrackChange(track);
    this._updateMediaSessionMetadata(track);
    this._emitState();

    this._rampGain(inDeck.gain, 0, fadeSec > 0 ? 0.01 : 1, 0);
    try {
      await inDeck.el.play();
    } catch {
      this._recoverActiveDeck('standby-play-rejected');
      return;
    }

    if (fadeSec > 0.02 && !outDeck.el.paused) {
      this._runEqualPowerCrossfade(outDeck, inDeck, fadeSec, () => {
        try {
          outDeck.el.pause();
          outDeck.el.currentTime = 0;
        } catch {}
        this._rampGain(outDeck.gain, 0, 0, 0);
      });
    } else {
      try {
        outDeck.el.pause();
        outDeck.el.currentTime = 0;
      } catch {}
      this._rampGain(outDeck.gain, 0, 0, 0);
      this._rampGain(inDeck.gain, 1, 1, 0);
    }

    window.alya?.setPowerPlaying(true);
    this.onStatus(inDeck.usingCache && track.source === 'remote' ? '0ms instant transition (cached)' : '');
    this._emitState();
    this._schedulePrefetchSoon(track);
  }

  /**
   * Equal-Power Overlapping Crossfade:
   *   outGain(t) = cos(t * PI / 2)
   *   inGain(t)  = sin(t * PI / 2)
   */
  _runEqualPowerCrossfade(outDeck, inDeck, durationSec, onComplete) {
    this._stopCrossfadeAnimation();
    if (durationSec <= 0.02 || !this.ctx) {
      if (outDeck.gain) this._rampGain(outDeck.gain, 0, 0, 0);
      if (inDeck.gain) this._rampGain(inDeck.gain, 1, 1, 0);
      onComplete?.();
      return;
    }

    this.isCrossfading = true;
    const durationMs = durationSec * 1000;
    const startMs = performance.now();

    const step = (now) => {
      const t = Math.max(0, Math.min(1, (now - startMs) / durationMs));
      const outGain = Math.cos(t * Math.PI * 0.5);
      const inGain = Math.sin(t * Math.PI * 0.5);
      const ctxNow = this.ctx.currentTime;
      if (outDeck.gain) outDeck.gain.gain.setValueAtTime(outGain, ctxNow);
      if (inDeck.gain) inDeck.gain.gain.setValueAtTime(inGain, ctxNow);

      if (t < 1 && this.isCrossfading) {
        this.crossfadeRaf = requestAnimationFrame(step);
      } else {
        this.crossfadeRaf = null;
        this.isCrossfading = false;
        onComplete?.();
      }
    };
    this.crossfadeRaf = requestAnimationFrame(step);
  }

  async togglePlayPause() {
    if (!this.currentTrack) return;
    if (this.intendedPlaying) {
      await this.pause();
    } else {
      await this.resume();
    }
  }

  async pause() {
    this.intendedPlaying = false;
    this.isBuffering = false;
    this.stallSinceWallMs = 0;
    clearTimeout(this.recoveryTimer);
    this._stopCrossfadeAnimation();

    const deck = this.activeDeck;
    if (this.ctx && deck.gain) {
      this._rampGain(deck.gain, deck.gain.gain.value, 0, PAUSE_FADE_SEC);
      await new Promise((r) => setTimeout(r, PAUSE_FADE_SEC * 1000));
    }
    if (!this.intendedPlaying) {
      try { deck.el.pause(); } catch {}
      window.alya?.setPowerPlaying(false);
    }
    this._emitState();
  }

  async resume() {
    if (!this.currentTrack) return;
    this._ensureAudioContext();
    this.intendedPlaying = true;
    this.stallSinceWallMs = 0;
    this.lastProgressWallMs = performance.now();

    const deck = this.activeDeck;
    if (deck.gain) this._rampGain(deck.gain, 0, 0, 0);
    try {
      await deck.el.play();
      this._rampGain(deck.gain, 0, 1, PAUSE_FADE_SEC);
      window.alya?.setPowerPlaying(true);
    } catch {
      this._recoverActiveDeck('resume-failed');
    }
    this._emitState();
  }

  seek(targetSeconds) {
    const deck = this.activeDeck;
    if (!this.currentTrack || !Number.isFinite(targetSeconds)) return;
    const dur = Number.isFinite(deck.el.duration) && deck.el.duration > 0
      ? deck.el.duration
      : (this.currentTrack.duration || 0);
    const clamped = Math.max(0, dur > 0 ? Math.min(dur - 0.1, targetSeconds) : targetSeconds);

    if (this.ctx && deck.gain && this.intendedPlaying) {
      const now = this.ctx.currentTime;
      deck.gain.gain.cancelScheduledValues(now);
      deck.gain.gain.setValueAtTime(deck.gain.gain.value, now);
      deck.gain.gain.linearRampToValueAtTime(0.08, now + SEEK_DIP_SEC);
      deck.el.currentTime = clamped;
      deck.gain.gain.linearRampToValueAtTime(1, now + SEEK_DIP_SEC + 0.09);
    } else {
      deck.el.currentTime = clamped;
    }

    this.lastGoodTime = clamped;
    this.lastProgressWallMs = performance.now();
    this.stallSinceWallMs = 0;
    this.onTime({ currentTime: clamped, duration: dur, buffered: this._getBufferedEnd(deck.el) });
  }

  _schedulePrefetchSoon(activeTrack) {
    if (!this.settings.smartPreloading) return;
    setTimeout(() => {
      if (this.currentTrack?.id !== activeTrack.id) return;
      this._prefetchUpcomingDisk(2);
    }, 1500);
  }

  _checkPreloadAndCrossfade(posSec, durSec) {
    if (!this.currentTrack || durSec <= 0) return;
    const remaining = durSec - posSec;

    if (
      this.settings.smartPreloading &&
      this.preloadedForId !== this.currentTrack.id &&
      (posSec >= PRELOAD_AFTER_SECONDS || remaining <= PRELOAD_REMAINING_SECONDS)
    ) {
      this.preloadedForId = this.currentTrack.id;
      this._stageNextTrack();
    }

    const fadeSec = Number(this.settings.crossfadeSeconds || 0);
    if (
      fadeSec > 0 &&
      !this.isCrossfading &&
      durSec > fadeSec + 6 &&
      remaining <= fadeSec &&
      remaining > 0.15 &&
      this.crossfadeTriggeredForId !== this.currentTrack.id
    ) {
      const nextTrack = this.onRequestAdvance(true);
      if (nextTrack) {
        this.crossfadeTriggeredForId = this.currentTrack.id;
        this._beginAutoCrossfade(nextTrack, Math.min(fadeSec, remaining));
      }
    }
  }

  async _stageNextTrack() {
    const upcoming = this.getUpcomingTracks(2);
    if (!upcoming || upcoming.length === 0) return;
    const nextTrack = upcoming[0];

    this._prefetchUpcomingDisk(2);

    if (this.stagedTrack?.id === nextTrack.id && this.stagedDeckIdx === this.standbyIdx) return;

    const { url, usingCache } = await this._resolvePlaybackUrl(nextTrack, false);
    if (!url || !this.currentTrack || this.isCrossfading) return;

    const sb = this.standbyDeck;
    this._prepareDeckSource(sb, nextTrack, url, usingCache);
    this._rampGain(sb.gain, 0, 0, 0);
    this.stagedTrack = nextTrack;
    this.stagedUrl = url;
    this.stagedDeckIdx = this.standbyIdx;
  }

  async _prefetchUpcomingDisk(count = 2) {
    if (!window.alya?.cache?.prefetchTrack) return;
    const upcoming = this.getUpcomingTracks(count);
    for (const track of upcoming) {
      if (!track || track.source !== 'remote' || !track.streamUrl) continue;
      if (this.prefetchedIds.has(track.id)) continue;
      this.prefetchedIds.add(track.id);
      window.alya.cache.prefetchTrack({
        trackId: track.id,
        url: track.streamUrl,
      }).then((res) => {
        if (!res?.ok) {
          this.prefetchedIds.delete(track.id);
        } else if (this.stagedTrack?.id === track.id && !this.isCrossfading && this.standbyDeck.usingCache === false) {
          this._prepareDeckSource(this.standbyDeck, track, res.url, true);
          this.stagedUrl = res.url;
        }
      }).catch(() => {
        this.prefetchedIds.delete(track.id);
      });
    }
  }

  async _beginAutoCrossfade(nextTrack, fadeSec) {
    if (this.stagedTrack?.id === nextTrack.id && this.stagedDeckIdx === this.standbyIdx) {
      await this._swapToStandby(nextTrack, fadeSec, 0);
      return;
    }
    await this.playTrack(nextTrack, { isManualSkip: false, startTime: 0 });
  }

  async _handleNaturalTrackEnd() {
    const nextTrack = this.onRequestAdvance(false);
    if (!nextTrack) {
      this.intendedPlaying = false;
      this.isBuffering = false;
      window.alya?.setPowerPlaying(false);
      this._emitState();
      return;
    }
    if (this.stagedTrack?.id === nextTrack.id && this.stagedDeckIdx === this.standbyIdx) {
      await this._swapToStandby(nextTrack, 0, 0);
    } else {
      await this.playTrack(nextTrack, { isManualSkip: false, startTime: 0 });
    }
  }

  _startWatchdog() {
    if (this._watchdogTimer) return;
    this._watchdogTimer = setInterval(() => {
      if (!this.intendedPlaying || !this.currentTrack || this.isCrossfading || this.interruptedByOffline) return;
      const deck = this.activeDeck;
      const el = deck.el;
      if (!el || el.ended) return;

      const now = performance.now();
      if (el.paused && !this.recoveryTimer) {
        this._recoverActiveDeck('unexpected-pause');
        return;
      }

      const ct = el.currentTime || 0;
      if (ct > this.lastGoodTime + 0.05) {
        this.lastGoodTime = ct;
        this.lastProgressWallMs = now;
        this.stallSinceWallMs = 0;
        return;
      }

      const stalledFor = this.stallSinceWallMs
        ? now - this.stallSinceWallMs
        : now - this.lastProgressWallMs;

      if (stalledFor >= STALL_THRESHOLD_MS && !this.recoveryTimer) {
        this._recoverActiveDeck('progress-frozen');
      }
    }, WATCHDOG_INTERVAL_MS);
  }

  async _recoverActiveDeck(reason) {
    if (!this.currentTrack || !this.intendedPlaying) return;
    const deck = this.activeDeck;
    const track = this.currentTrack;

    this.recoveryAttempts += 1;
    if (this.recoveryAttempts > MAX_RECOVERY_ATTEMPTS) {
      this.onError(`Skipped "${track.title}" (stream stuck: ${reason})`);
      this._tryAutoSkip();
      return;
    }

    const delayMs = Math.min(6000, 600 * (2 ** (this.recoveryAttempts - 1)));
    this.isBuffering = true;
    this.onStatus(`Recovering playback (${this.recoveryAttempts}/${MAX_RECOVERY_ATTEMPTS})...`);
    this._emitState();

    if (deck.usingCache && track.source === 'remote') {
      deck.bypassCache = true;
      window.alya?.cache?.invalidateTrack(track.id).catch(() => {});
      this.prefetchedIds.delete(track.id);
    }

    clearTimeout(this.recoveryTimer);
    this.recoveryTimer = setTimeout(async () => {
      this.recoveryTimer = null;
      if (!this.intendedPlaying || this.currentTrack?.id !== track.id) return;

      const resumePos = Math.max(0, this.lastGoodTime || deck.el.currentTime || 0);
      let nextUrl = deck.resolvedUrl;
      let usingCache = deck.usingCache;

      if (deck.bypassCache && track.source === 'remote') {
        nextUrl = track.streamUrl;
        usingCache = false;
      }
      if (this.recoveryAttempts >= 2 && track.fallbackUrl && !deck.triedFallback) {
        deck.triedFallback = true;
        nextUrl = track.fallbackUrl;
        usingCache = false;
      }

      if (!nextUrl) {
        this._tryAutoSkip();
        return;
      }

      try {
        deck.el.src = nextUrl;
        deck.resolvedUrl = nextUrl;
        deck.usingCache = usingCache;
        deck.el.load();
        if (resumePos > 0.5) {
          deck.el.currentTime = resumePos;
        }
        this._rampGain(deck.gain, 0, 0, 0);
        await deck.el.play();
        this._rampGain(deck.gain, 0, 1, 0.16);
        this.lastProgressWallMs = performance.now();
        this.stallSinceWallMs = 0;
        this.isBuffering = false;
        this.onStatus('');
        window.alya?.setPowerPlaying(true);
        this._emitState();
      } catch {
        this._recoverActiveDeck('retry-failed');
      }
    }, delayMs);
  }

  _tryAutoSkip() {
    clearTimeout(this.recoveryTimer);
    this.recoveryTimer = null;
    if (!this.settings.autoSkipOnError || this.consecutiveSkips >= 4) {
      this.intendedPlaying = false;
      this.isBuffering = false;
      window.alya?.setPowerPlaying(false);
      this._emitState();
      return;
    }
    this.consecutiveSkips += 1;
    const nextTrack = this.onRequestAdvance(false);
    if (nextTrack && nextTrack.id !== this.currentTrack?.id) {
      this.playTrack(nextTrack, { isManualSkip: false, startTime: 0 });
    } else {
      this.intendedPlaying = false;
      this.isBuffering = false;
      window.alya?.setPowerPlaying(false);
      this._emitState();
    }
  }

  _updateMediaSessionMetadata(track) {
    if (!('mediaSession' in navigator) || !track) return;
    try {
      const artwork = track.artworkUrl ? [{ src: track.artworkUrl, sizes: '512x512', type: 'image/jpeg' }] : [];
      navigator.mediaSession.metadata = new MediaMetadata({
        title: track.title || 'Untitled',
        artist: track.artist || 'Unknown Artist',
        album: track.album || 'Alya Beat',
        artwork,
      });
      navigator.mediaSession.playbackState = this.intendedPlaying ? 'playing' : 'paused';
    } catch {}
  }

  _updateMediaSessionPosition(pos, dur) {
    if (!('mediaSession' in navigator) || !navigator.mediaSession.setPositionState) return;
    if (dur > 0 && Number.isFinite(pos) && pos <= dur) {
      try {
        navigator.mediaSession.setPositionState({
          duration: dur,
          position: pos,
          playbackRate: this._clampPlaybackRate(this.settings.playbackRate),
        });
      } catch {}
    }
  }

  _emitState() {
    this.onState({
      track: this.currentTrack,
      isPlaying: this.intendedPlaying,
      isBuffering: this.isBuffering,
      volume: this.settings.volume,
      muted: this.muted,
      activeDeck: this.activeDeck.label,
      usingCache: Boolean(this.activeDeck.usingCache && this.currentTrack?.source === 'remote'),
    });
    if ('mediaSession' in navigator) {
      try {
        navigator.mediaSession.playbackState = this.intendedPlaying ? 'playing' : 'paused';
      } catch {}
    }
  }

  destroy() {
    clearInterval(this._watchdogTimer);
    clearTimeout(this.recoveryTimer);
    this._stopCrossfadeAnimation();
    for (const d of this.decks) {
      try { d.el.pause(); d.el.src = ''; } catch {}
    }
    try { this.ctx?.close(); } catch {}
    window.alya?.setPowerPlaying(false);
  }
}
