'use strict';

const { contextBridge, ipcRenderer, webUtils } = require('electron');

contextBridge.exposeInMainWorld('alya', {
  // Audio Disk Cache (500 MB LRU)
  cache: {
    prefetchTrack: (payload) => ipcRenderer.invoke('cache:prefetchTrack', payload),
    getCachedFileUrl: (trackId) => ipcRenderer.invoke('cache:getCachedFileUrl', trackId),
    invalidateTrack: (trackId) => ipcRenderer.invoke('cache:invalidateTrack', trackId),
    clear: () => ipcRenderer.invoke('cache:clear'),
    stats: () => ipcRenderer.invoke('cache:stats'),
  },

  // Instant Local Library + Incremental Diff Scan
  library: {
    getCached: () => ipcRenderer.invoke('library:getCached'),
    scanFolders: (extraPaths = []) => ipcRenderer.invoke('library:scanFolders', extraPaths),
    addFolder: () => ipcRenderer.invoke('library:addFolder'),
    addFiles: (filePaths = []) => ipcRenderer.invoke('library:addFiles', filePaths),
    removeFolder: (folderPath) => ipcRenderer.invoke('library:removeFolder', folderPath),
    getFolders: () => ipcRenderer.invoke('library:getFolders'),
    onUpdated: (callback) => {
      if (typeof callback !== 'function') return () => {};
      const listener = (_evt, data) => callback(data);
      ipcRenderer.on('library:updated', listener);
      return () => ipcRenderer.removeListener('library:updated', listener);
    },
  },

  // Remote Music Search (main-process fetch, zero CORS issues)
  searchRemote: (query) => ipcRenderer.invoke('search:remote', query),

  // Drag-and-drop safe local path helper (Electron 32+)
  getPathForFile: (file) => {
    try {
      return webUtils && typeof webUtils.getPathForFile === 'function'
        ? webUtils.getPathForFile(file)
        : file?.path || '';
    } catch {
      return '';
    }
  },

  // App state / settings / version
  getState: () => ipcRenderer.invoke('app:getState'),
  saveState: (patch) => ipcRenderer.invoke('app:saveState', patch),
  getVersion: () => ipcRenderer.invoke('app:getVersion'),

  // Keep Windows from throttling/sleeping audio during playback
  setPowerPlaying: (playing) => ipcRenderer.send('power:setPlaying', Boolean(playing)),

  // Global OS media key events (MediaPlayPause, MediaNextTrack, MediaPreviousTrack)
  onMediaCommand: (callback) => {
    if (typeof callback !== 'function') return () => {};
    const listener = (_evt, command) => callback(command);
    ipcRenderer.on('media:command', listener);
    return () => ipcRenderer.removeListener('media:command', listener);
  },

  // Custom title bar controls
  windowControls: {
    minimize: () => ipcRenderer.send('window:minimize'),
    maximize: () => ipcRenderer.send('window:maximize'),
    close: () => ipcRenderer.send('window:close'),
  },
});
