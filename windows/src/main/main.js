const { app, BrowserWindow, ipcMain, dialog, shell } = require('electron');
const path = require('path');
const fs = require('fs');

let win = null;

function createWindow() {
  win = new BrowserWindow({
    width: 1400,
    height: 900,
    minWidth: 900,
    minHeight: 600,
    title: 'لوح — سبورة الدروس',
    icon: path.join(__dirname, '..', '..', 'assets', 'icon.png'),
    autoHideMenuBar: true,
    backgroundColor: '#071a3a',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  });
  win.loadFile(path.join(__dirname, '..', 'renderer', 'index.html'));
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https:\/\//.test(url)) shell.openExternal(url);
    return { action: 'deny' };
  });
}

app.whenReady().then(createWindow);
app.on('window-all-closed', () => app.quit());
app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });

// Save a lesson file (.lawh.json) chosen by the teacher.
ipcMain.handle('lesson:save', async (_e, json, suggestedName) => {
  const r = await dialog.showSaveDialog(win, {
    title: 'حفظ الدرس',
    defaultPath: (suggestedName || 'درس') + '.lawh.json',
    filters: [{ name: 'درس لوح', extensions: ['json'] }]
  });
  if (r.canceled || !r.filePath) return { ok: false, canceled: true };
  fs.writeFileSync(r.filePath, json, 'utf8');
  return { ok: true, path: r.filePath };
});

ipcMain.handle('lesson:open', async () => {
  const r = await dialog.showOpenDialog(win, {
    title: 'فتح درس',
    properties: ['openFile'],
    filters: [{ name: 'درس لوح', extensions: ['json'] }]
  });
  if (r.canceled || !r.filePaths[0]) return { ok: false, canceled: true };
  const text = fs.readFileSync(r.filePaths[0], 'utf8');
  return { ok: true, path: r.filePaths[0], text };
});

// Save an exported PNG image of the board.
ipcMain.handle('export:png', async (_e, dataUrl, suggestedName) => {
  const r = await dialog.showSaveDialog(win, {
    title: 'تصدير صورة',
    defaultPath: (suggestedName || 'لوح') + '.png',
    filters: [{ name: 'صورة PNG', extensions: ['png'] }]
  });
  if (r.canceled || !r.filePath) return { ok: false, canceled: true };
  fs.writeFileSync(r.filePath, Buffer.from(dataUrl.split(',')[1], 'base64'));
  return { ok: true, path: r.filePath };
});

// Export the board image as a PDF page (landscape A4).
ipcMain.handle('export:pdf', async (_e, dataUrls, suggestedName) => {
  const r = await dialog.showSaveDialog(win, {
    title: 'تصدير PDF',
    defaultPath: (suggestedName || 'لوح') + '.pdf',
    filters: [{ name: 'PDF', extensions: ['pdf'] }]
  });
  if (r.canceled || !r.filePath) return { ok: false, canceled: true };
  const pdfWin = new BrowserWindow({ show: false, webPreferences: { sandbox: true } });
  const html = '<!doctype html><html><head><meta charset="utf-8"><style>' +
    '@page{size:A4 landscape;margin:8mm}body{margin:0}img{width:100%;height:auto}</style></head>' +
    '<body>' + (Array.isArray(dataUrls) ? dataUrls : [dataUrls]).map(u => '<img src="' + u + '">').join('') + '</body></html>';
  await pdfWin.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent(html));
  const pdf = await pdfWin.webContents.printToPDF({ landscape: true, printBackground: true, pageSize: 'A4' });
  pdfWin.close();
  fs.writeFileSync(r.filePath, pdf);
  return { ok: true, path: r.filePath };
});

// Open the optional live-class room (Jitsi) in the default browser.
// This is the ONLY internet use in the program, and only on explicit click.
ipcMain.handle('live:open', async (_e, url) => {
  if (!/^https:\/\//.test(url)) return { ok: false };
  await shell.openExternal(url);
  return { ok: true };
});

// Save a binary file (lesson package .lawhz) from base64.
ipcMain.handle('file:saveBinary', async (_e, base64, fileName, ext) => {
  const r = await dialog.showSaveDialog(win, {
    title: 'حفظ ملف', defaultPath: fileName,
    filters: [{ name: ext || 'file', extensions: [ext || '*'] }]
  });
  if (r.canceled || !r.filePath) return { ok: false, canceled: true };
  fs.writeFileSync(r.filePath, Buffer.from(base64, 'base64'));
  return { ok: true, path: r.filePath };
});

// Lesson recordings live in the app data folder (like Android internal storage).
function recordingsDir() {
  const dir = path.join(app.getPath('userData'), 'recordings');
  fs.mkdirSync(dir, { recursive: true });
  return dir;
}
ipcMain.handle('rec:save', async (_e, base64, name) => {
  const safe = String(name || 'recording').replace(/[\\/:*?"<>|]/g, '-');
  const file = path.join(recordingsDir(), safe + '.webm');
  fs.writeFileSync(file, Buffer.from(base64, 'base64'));
  return { ok: true, path: file };
});
ipcMain.handle('rec:list', async () => {
  return fs.readdirSync(recordingsDir())
    .filter(f => /\.(webm|mp4|mkv|mov)$/i.test(f))
    .sort().reverse()
    .map(f => ({ name: f, path: path.join(recordingsDir(), f) }));
});
ipcMain.handle('file:saveCopy', async (_e, srcPath) => {
  const r = await dialog.showSaveDialog(win, {
    title: 'حفظ نسخة', defaultPath: path.basename(srcPath)
  });
  if (r.canceled || !r.filePath) return { ok: false, canceled: true };
  fs.copyFileSync(srcPath, r.filePath);
  return { ok: true, path: r.filePath };
});
