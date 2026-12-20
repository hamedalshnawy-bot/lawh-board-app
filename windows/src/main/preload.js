const { contextBridge, ipcRenderer, webFrame } = require('electron');

contextBridge.exposeInMainWorld('lawhNative', {
  saveLesson: (json, name) => ipcRenderer.invoke('lesson:save', json, name),
  openLesson: () => ipcRenderer.invoke('lesson:open'),
  exportPng: (dataUrl, name) => ipcRenderer.invoke('export:png', dataUrl, name),
  exportPdf: (dataUrl, name) => ipcRenderer.invoke('export:pdf', dataUrl, name),
  openLive: (url) => ipcRenderer.invoke('live:open', url),
  saveBinary: (b64, name, ext) => ipcRenderer.invoke('file:saveBinary', b64, name, ext),
  saveRecording: (b64, name) => ipcRenderer.invoke('rec:save', b64, name),
  listRecordings: () => ipcRenderer.invoke('rec:list'),
  saveCopy: (path) => ipcRenderer.invoke('file:saveCopy', path),
  setUiZoom: (factor) => webFrame.setZoomFactor(factor),
  getUiZoom: () => webFrame.getZoomFactor()
});
