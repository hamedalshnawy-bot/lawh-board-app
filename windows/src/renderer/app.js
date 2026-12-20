'use strict';
/* لوح — نسخة الكمبيوتر (ويندوز) 4.5 — مطابقة لنسخة الموبايل 4.5 + مختبرات سفير العلم */
const L = window.LawhLogic;
const $ = s => document.querySelector(s);
const native = window.lawhNative || null;

// ---------- اللغة (عربي/إنجليزي) ----------
let english = localStorage.getItem('lawh-lang') === 'en';
function tr(ar) { return english && window.LAWH_EN[ar] ? window.LAWH_EN[ar] : ar; }
function applyLang() {
  document.documentElement.lang = english ? 'en' : 'ar';
  document.documentElement.dir = english ? 'ltr' : 'rtl';
  document.querySelectorAll('[data-i18n]').forEach(el => { el.textContent = tr(el.dataset.i18n); });
  document.querySelectorAll('[data-i18n-title]').forEach(el => { el.title = tr(el.dataset.i18nTitle); });
  buildDock(); buildRail(); updateBadges(); draw();
}

// ---------- الحالة ----------
const COLORS = ['#111827', '#c0392b', '#0e7c86', '#2f6bff', '#e2a03c'];
const COLOR_NAMES = ['أسود', 'أحمر', 'فيروزي', 'أزرق', 'ذهبي'];
const WIDTHS = [2.5, 4.5, 9];
let lesson = freshLesson();
let pageIdx = 0;
let tool = 'pen';           // pen marker eraser shape text hand laser focus insert...
let penStyle = 0;           // 0 عادي 1 خطاط 2 فرشاة 7 رصاص 6 نيون 8 منقط 9 مزدوج 3 طبشير 4 ماركر 5 بخاخ
let shapeKind = 'rect';
let color = COLORS[0], lineWidth = WIDTHS[1];
let view = { scale: 1, panX: 0, panY: 0 };
let selected = null;        // element reference
let undoStack = [], redoStack = [];
let dirty = false, savedName = '';
let laserOn = false, focusOn = false, focusPt = null;
let laserTrail = [];
let timerLeft = 0, timerInt = null;
let celebrateSecs = 5;

function freshLesson() {
  return { name: 'درس جديد', plan: '', paper: 'grid', bgColor: '', simLinks: [], pages: [{ elements: [] }] };
}
function page() { return lesson.pages[pageIdx]; }
function els() { return page().elements; }

const canvas = $('#board'), ctx = canvas.getContext('2d');
function resize() {
  const r = canvas.parentElement.getBoundingClientRect();
  const dpr = window.devicePixelRatio || 1;
  canvas.width = Math.max(50, r.width * dpr);
  canvas.height = Math.max(50, r.height * dpr);
  canvas.dataset.dpr = dpr;
  draw(); positionVideos();
}
window.addEventListener('resize', resize);
function boardRect() { return canvas.parentElement.getBoundingClientRect(); }
function toBoard(e) {
  const r = boardRect();
  return { x: (e.clientX - r.left - view.panX) / view.scale, y: (e.clientY - r.top - view.panY) / view.scale };
}
function toScreen(p) { return { x: p.x * view.scale + view.panX, y: p.y * view.scale + view.panY }; }

function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.hidden = false;
  clearTimeout(t._h); t._h = setTimeout(() => { t.hidden = true; }, 2600);
}
function markDirty() {
  dirty = true;
  $('#autosaveBadge').innerHTML = '● ' + tr('لم يُحفظ بعد');
  clearTimeout(markDirty._h);
  markDirty._h = setTimeout(autosaveDraft, 1200);
}
function autosaveDraft() {
  try {
    localStorage.setItem('lawh-draft', L.serializeLesson(lesson));
    $('#autosaveBadge').innerHTML = '● ' + tr('اتحفظ تلقائيًا') + ' ' +
      new Date().toLocaleTimeString(english ? 'en' : 'ar-EG', { hour: '2-digit', minute: '2-digit' });
  } catch (e) { $('#autosaveBadge').innerHTML = '● ' + tr('تعذّر الحفظ التلقائي'); }
}
function pushUndo() {
  undoStack.push(JSON.stringify(lesson));
  if (undoStack.length > 60) undoStack.shift();
  redoStack = [];
}
function undo() {
  if (!undoStack.length) return;
  redoStack.push(JSON.stringify(lesson));
  lesson = JSON.parse(undoStack.pop());
  pageIdx = Math.min(pageIdx, lesson.pages.length - 1);
  selected = null; markDirty(); syncTitle(); draw(); positionVideos();
}
function redo() {
  if (!redoStack.length) return;
  undoStack.push(JSON.stringify(lesson));
  lesson = JSON.parse(redoStack.pop());
  pageIdx = Math.min(pageIdx, lesson.pages.length - 1);
  selected = null; markDirty(); syncTitle(); draw(); positionVideos();
}
function syncTitle() {
  $('#lessonTitle').textContent = lesson.name;
  $('#pageBadge').textContent = english
    ? 'Page ' + (pageIdx + 1) + ' of ' + lesson.pages.length
    : 'صفحة ' + (pageIdx + 1) + ' من ' + lesson.pages.length;
}
function updateBadges() {
  $('#zoomBadge').textContent = (english ? 'Zoom: ' : 'التكبير: ') + Math.round(view.scale * 100) + '%';
  const names = { pen: 'قلم', marker: 'ماركر', eraser: 'ممحاة', 'eraser-obj': 'ممحاة عناصر',
    shape: 'أشكال', text: 'كتابة', hand: 'تحريك', laser: 'ليزر', focus: 'تركيز',
    water: 'مسدس مياه', 'arrow-dot': 'سهم منقط', 'arrow-double': 'سهم مزدوج' };
  $('#modeBadge').textContent = (english ? 'Mode: ' : 'الوضع الحالي: ') + tr(names[tool] || 'قلم');
  syncTitle();
}

// ---------- تعريفات الأدوات (نفس ترتيب الموبايل) ----------
const TILE_COLORS = ['#0ea5e9', '#ec4899', '#14b8a6', '#334155', '#f43f5e', '#a855f7', '#f59e0b',
  '#22c55e', '#f97316', '#6366f1', '#06b6d4', '#eab308', '#8b5cf6', '#3b82f6', '#10b981', '#64748b', '#ef4444', '#0e7c86'];
function tileBg(i) {
  const c = TILE_COLORS[i % TILE_COLORS.length];
  return 'background:linear-gradient(160deg,' + c + 'dd,' + c + '77);border-color:' + c;
}
// الشريط السفلي: 18 زرًا بنفس ترتيب الأندرويد
const DOCK = [
  ['📌', 'كارت موقع', () => cardDialog('site')],
  ['🎙️', 'ملاحظة صوتية', toggleVoiceNote],
  ['🔦', 'تركيز', () => setTool(focusOn ? 'pen' : 'focus')],
  ['🌑', 'شاشة سودا', () => { $('#blackScreen').hidden = false; }],
  ['🎥', 'فيديو الحصة', videoMenu],
  ['☀️', 'ليزر', () => setTool(laserOn ? 'pen' : 'laser')],
  ['⏰', 'المؤقت', timerDialog],
  ['🖼️', 'إدراج', () => openSheet('insert')],
  ['T', 'كتابة', () => setTool('text')],
  ['🔷', 'أشكال', () => openSheet('shapes')],
  ['✏️', 'قلم', () => openSheet('pens')],
  ['🖍️', 'ماركر', () => { penStyle = 4; setTool('pen'); }],
  ['🧽', 'ممحاة', () => setTool('eraser')],
  ['▦', 'نوع الورقة', paperDialog],
  ['🔍', 'عدسة مكبرة', toggleMagnifier],
  ['✋', 'تحريك', () => setTool('hand')],
  ['📹', 'حصة مباشرة', liveClassDialog],
  ['⛶', 'حجم الواجهة', uiSizeDialog]
];
const RAIL = [
  ['✏️', 'قلم', () => { penStyle = 0; setTool('pen'); }],
  ['🖍️', 'ماركر', () => { penStyle = 4; setTool('pen'); }],
  ['🧽', 'ممحاة', () => setTool('eraser')],
  ['＋', 'المزيد', () => openSheet('insert')]
];
function buildDock() {
  const dock = $('#dock'); dock.innerHTML = '';
  DOCK.forEach((d, i) => {
    const b = document.createElement('button');
    b.className = 'dockBtn'; b.style.cssText = tileBg(i);
    b.setAttribute('aria-label', tr(d[1])); b.title = tr(d[1]);
    b.innerHTML = '<span class="ic">' + d[0] + '</span><small>' + tr(d[1]) + '</small>';
    b.onclick = () => { closeSheet(); d[2](); refreshActive(); };
    dock.appendChild(b);
  });
}
function buildRail() {
  const rail = $('#rail'); rail.innerHTML = '';
  RAIL.forEach((d, i) => {
    const b = document.createElement('button');
    b.className = 'railBtn'; b.style.cssText = tileBg(i + 10);
    b.setAttribute('aria-label', tr(d[1])); b.title = tr(d[1]);
    b.innerHTML = d[0] + '<small>' + tr(d[1]) + '</small>';
    b.onclick = () => { closeSheet(); d[2](); refreshActive(); };
    rail.appendChild(b);
  });
}
function buildPalette() {
  const sw = $('#swatches'); sw.innerHTML = '';
  COLORS.forEach((c, i) => {
    const b = document.createElement('button');
    b.className = 'swatch' + (c === color ? ' active' : '');
    b.style.background = c; b.title = tr(COLOR_NAMES[i]); b.setAttribute('aria-label', tr(COLOR_NAMES[i]));
    b.onclick = () => { color = c; buildPalette(); if (selected) { pushUndo(); selected.color = c; markDirty(); draw(); } };
    sw.appendChild(b);
  });
  const custom = document.createElement('input');
  custom.type = 'color'; custom.value = color; custom.title = english ? 'Custom color' : 'لون مخصص';
  custom.style.cssText = 'width:38px;height:38px;border:none;background:none;cursor:pointer';
  custom.oninput = () => { color = custom.value; };
  sw.appendChild(custom);
  const wd = $('#widths'); wd.innerHTML = '';
  const wnames = ['خط رفيع', 'خط متوسط', 'خط عريض'];
  WIDTHS.forEach((w, i) => {
    const b = document.createElement('button');
    b.className = 'widthBtn' + (w === lineWidth ? ' active' : '');
    b.title = tr(wnames[i]); b.setAttribute('aria-label', tr(wnames[i]));
    b.innerHTML = '<i style="height:' + (2 + i * 3) + 'px"></i>';
    b.onclick = () => { lineWidth = w; buildPalette(); };
    wd.appendChild(b);
  });
}
function setTool(t) {
  tool = t;
  laserOn = t === 'laser'; focusOn = t === 'focus';
  if (!focusOn) draw();
  updateBadges(); refreshActive();
}
function refreshActive() {
  document.querySelectorAll('#dock .dockBtn').forEach((b, i) => {
    const map = { 2: 'focus', 5: 'laser', 8: 'text', 12: 'eraser', 15: 'hand' };
    b.classList.toggle('active', map[i] === tool);
  });
}
$('#blackScreen').onclick = () => { $('#blackScreen').hidden = true; };

// ---------- الرسم ----------
function draw() {
  const dpr = parseFloat(canvas.dataset.dpr || 1);
  const r = boardRect();
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, r.width, r.height);
  drawPaper(ctx, r.width, r.height);
  ctx.save();
  ctx.translate(view.panX, view.panY); ctx.scale(view.scale, view.scale);
  els().forEach(el => drawElement(ctx, el));
  if (liveStroke) drawStroke(ctx, liveStroke);
  if (liveShape) drawElement(ctx, liveShape);
  ctx.restore();
  if (laserOn && laserTrail.length) {
    ctx.save();
    laserTrail.forEach((p, i) => {
      ctx.globalAlpha = (i + 1) / laserTrail.length * 0.85;
      ctx.fillStyle = '#ff2d55';
      ctx.beginPath(); ctx.arc(p.x, p.y, 5 + i * 0.35, 0, 7); ctx.fill();
    });
    ctx.restore();
  }
  if (focusOn && focusPt) {
    ctx.save();
    ctx.fillStyle = 'rgba(2,6,23,0.78)';
    ctx.beginPath();
    ctx.rect(0, 0, r.width, r.height);
    ctx.arc(focusPt.x, focusPt.y, 130, 0, 7, true);
    ctx.fill('evenodd');
    ctx.strokeStyle = '#fbbf24'; ctx.lineWidth = 3;
    ctx.beginPath(); ctx.arc(focusPt.x, focusPt.y, 130, 0, 7); ctx.stroke();
    ctx.restore();
  }
  drawSelection();
  if (!$('#magnifier').hidden) drawMagnifier();
}
function drawPaper(c, w, h) {
  c.fillStyle = L.validHexColor(lesson.bgColor) ? lesson.bgColor : '#fdfefe'; c.fillRect(0, 0, w, h);
  const step = 34 * view.scale;
  const ox = ((view.panX % step) + step) % step, oy = ((view.panY % step) + step) % step;
  if (lesson.paper === 'grid' || lesson.paper === 'lined') {
    c.strokeStyle = lesson.paper === 'grid' ? '#dbe7f5' : '#c7d8ee'; c.lineWidth = 1;
    c.beginPath();
    if (lesson.paper === 'grid') for (let x = ox; x < w; x += step) { c.moveTo(x, 0); c.lineTo(x, h); }
    for (let y = oy; y < h; y += step) { c.moveTo(0, y); c.lineTo(w, y); }
    c.stroke();
    if (lesson.paper === 'lined') { c.strokeStyle = '#f3b8c6'; c.beginPath(); c.moveTo(64, 0); c.lineTo(64, h); c.stroke(); }
  } else if (lesson.paper === 'dots') {
    c.fillStyle = '#b9cbe4';
    for (let x = ox; x < w; x += step) for (let y = oy; y < h; y += step) {
      c.beginPath(); c.arc(x, y, 2, 0, 7); c.fill();
    }
  }
}
function drawStroke(c, s) {
  const pts = s.pts; if (pts.length < 2) return;
  c.save();
  c.strokeStyle = s.color; c.fillStyle = s.color;
  c.lineCap = 'round'; c.lineJoin = 'round';
  const style = s.style || 0;
  if (style === 4) c.globalAlpha = 0.45;                    // ماركر
  if (style === 7) c.globalAlpha = 0.75;                    // رصاص
  if (style === 3) c.globalAlpha = 0.85;                    // طبشير
  if (style === 6) { c.shadowColor = s.color; c.shadowBlur = 16; } // نيون
  if (style === 8) c.setLineDash([1, s.width * 2.6]);       // منقط
  const passes = style === 9 ? [-s.width * 0.9, s.width * 0.9] : [0]; // مزدوج
  passes.forEach(off => {
    for (let i = 1; i < pts.length; i++) {
      const a = pts[i - 1], b = pts[i];
      let wdt = s.width;
      if (style === 1 || style === 2) wdt = b.w || s.width; // خطاط/فرشاة سمك متغير
      if (style === 6) wdt = s.width * 0.8;
      c.lineWidth = Math.max(0.6, wdt);
      c.beginPath(); c.moveTo(a.x, a.y + off); c.lineTo(b.x, b.y + off); c.stroke();
      if (style === 5) { // بخاخ
        for (let k = 0; k < 7; k++) {
          c.globalAlpha = 0.35;
          c.beginPath();
          c.arc(b.x + (Math.random() - 0.5) * s.width * 5, b.y + (Math.random() - 0.5) * s.width * 5, 1.1, 0, 7);
          c.fill();
        }
        c.globalAlpha = 1;
      }
      if (style === 3) { // خشونة طبشير
        c.globalAlpha = 0.3;
        c.beginPath(); c.moveTo(a.x + 1.5, a.y + 1.5); c.lineTo(b.x + 1.5, b.y + 1.5); c.stroke();
        c.globalAlpha = 0.85;
      }
    }
  });
  if (style === 6) { // قلب فاتح للنيون
    c.shadowBlur = 0; c.strokeStyle = '#ffffff'; c.globalAlpha = 0.85;
    c.lineWidth = Math.max(1, s.width * 0.32);
    c.beginPath(); pts.forEach((p, i) => i ? c.lineTo(p.x, p.y) : c.moveTo(p.x, p.y)); c.stroke();
  }
  c.restore();
}
const SHAPES = [
  ['triangle', 'مثلث', '△'], ['square', 'مربع', '▢'], ['rect', 'مستطيل', '▭'], ['diamond', 'معين', '◇'],
  ['hexagon', 'سداسي', '⬡'], ['pentagon', 'خماسي', '⬠'], ['rtriangle', 'مثلث قايم', '◣'],
  ['cylinder', 'أسطوانة', '🛢️'], ['cube', 'مكعب', '🧊'], ['trapezoid', 'شبه منحرف', '⏢'],
  ['parallelogram', 'متوازي أضلاع', '▱'], ['bubble', 'بالونة كلام', '💬'], ['heart', 'قلب', '❤️'],
  ['star', 'نجمة', '⭐'], ['division', 'قسمة مطولة', '➗'], ['circle', 'دايرة', '○'],
  ['blockarrow', 'سهم عريض', '➡️'], ['check', 'علامة صح', '✔️'], ['cross', 'علامة غلط', '✖️'],
  ['brace', 'قوس {', '{'], ['plus', 'زائد +', '➕'], ['semicircle', 'نص دايرة', '◗'],
  ['ring', 'حلقة', '⭕'], ['cloud', 'سحابة', '☁️']
];
function shapePath(c, el) {
  const { x, y, w, h } = el, cx = x + w / 2, cy = y + h / 2;
  c.beginPath();
  const poly = pts => pts.forEach((p, i) => i ? c.lineTo(p[0], p[1]) : c.moveTo(p[0], p[1])) || c.closePath();
  switch (el.kind) {
    case 'rect': case 'square': c.rect(x, y, w, h); break;
    case 'circle': c.ellipse(cx, cy, Math.abs(w) / 2, Math.abs(h) / 2, 0, 0, 7); break;
    case 'semicircle': c.arc(cx, y + h, Math.abs(w) / 2, Math.PI, 0); c.closePath(); break;
    case 'ring': c.ellipse(cx, cy, Math.abs(w) / 2, Math.abs(h) / 2, 0, 0, 7);
      c.ellipse(cx, cy, Math.abs(w) / 3.2, Math.abs(h) / 3.2, 0, 0, 7, true); break;
    case 'triangle': poly([[cx, y], [x + w, y + h], [x, y + h]]); break;
    case 'rtriangle': poly([[x, y], [x, y + h], [x + w, y + h]]); break;
    case 'diamond': poly([[cx, y], [x + w, cy], [cx, y + h], [x, cy]]); break;
    case 'pentagon': case 'hexagon': {
      const n = el.kind === 'pentagon' ? 5 : 6, pts = [];
      for (let i = 0; i < n; i++) { const a = -Math.PI / 2 + i * 2 * Math.PI / n; pts.push([cx + Math.cos(a) * w / 2, cy + Math.sin(a) * h / 2]); }
      poly(pts); break;
    }
    case 'trapezoid': poly([[x + w * 0.22, y], [x + w * 0.78, y], [x + w, y + h], [x, y + h]]); break;
    case 'parallelogram': poly([[x + w * 0.25, y], [x + w, y], [x + w * 0.75, y + h], [x, y + h]]); break;
    case 'star': {
      const pts = [];
      for (let i = 0; i < 10; i++) { const a = -Math.PI / 2 + i * Math.PI / 5, r = i % 2 ? 0.45 : 1; pts.push([cx + Math.cos(a) * w / 2 * r, cy + Math.sin(a) * h / 2 * r]); }
      poly(pts); break;
    }
    case 'heart':
      c.moveTo(cx, y + h * 0.95);
      c.bezierCurveTo(x - w * 0.1, y + h * 0.45, x + w * 0.18, y - h * 0.05, cx, y + h * 0.3);
      c.bezierCurveTo(x + w * 0.82, y - h * 0.05, x + w * 1.1, y + h * 0.45, cx, y + h * 0.95);
      break;
    case 'cloud':
      c.arc(x + w * 0.3, cy + h * 0.1, w * 0.22, Math.PI * 0.5, Math.PI * 1.5);
      c.arc(cx, y + h * 0.32, w * 0.26, Math.PI, 0);
      c.arc(x + w * 0.72, cy + h * 0.1, w * 0.2, Math.PI * 1.5, Math.PI * 0.5);
      c.closePath(); break;
    case 'bubble':
      c.roundRect(x, y, w, h * 0.78, 18);
      c.moveTo(x + w * 0.3, y + h * 0.78); c.lineTo(x + w * 0.22, y + h); c.lineTo(x + w * 0.48, y + h * 0.78);
      break;
    case 'blockarrow': poly([[x, y + h * 0.3], [x + w * 0.55, y + h * 0.3], [x + w * 0.55, y], [x + w, cy], [x + w * 0.55, y + h], [x + w * 0.55, y + h * 0.7], [x, y + h * 0.7]]); break;
    case 'plus': poly([[cx - w * 0.16, y], [cx + w * 0.16, y], [cx + w * 0.16, cy - h * 0.16], [x + w, cy - h * 0.16], [x + w, cy + h * 0.16], [cx + w * 0.16, cy + h * 0.16], [cx + w * 0.16, y + h], [cx - w * 0.16, y + h], [cx - w * 0.16, cy + h * 0.16], [x, cy + h * 0.16], [x, cy - h * 0.16], [cx - w * 0.16, cy - h * 0.16]]); break;
    case 'check': c.moveTo(x, cy); c.lineTo(cx - w * 0.1, y + h); c.lineTo(x + w, y); break;
    case 'cross': c.moveTo(x, y); c.lineTo(x + w, y + h); c.moveTo(x + w, y); c.lineTo(x, y + h); break;
    case 'brace':
      c.moveTo(x + w * 0.7, y); c.bezierCurveTo(x + w * 0.3, y, x + w * 0.45, cy - h * 0.1, x + w * 0.15, cy);
      c.bezierCurveTo(x + w * 0.45, cy + h * 0.1, x + w * 0.3, y + h, x + w * 0.7, y + h); break;
    case 'cube': {
      const dx = w * 0.28, dy = -h * 0.28;
      c.rect(x, y, w * 0.72, h * 0.72);
      c.moveTo(x, y); c.lineTo(x + dx, y + dy); c.lineTo(x + dx + w * 0.72, y + dy); c.lineTo(x + w * 0.72, y);
      c.moveTo(x + w * 0.72, y + h * 0.72); c.lineTo(x + dx + w * 0.72, y + dy + h * 0.72); c.lineTo(x + dx + w * 0.72, y + dy);
      break;
    }
    case 'cylinder':
      c.ellipse(cx, y + h * 0.14, w / 2, h * 0.14, 0, 0, 7);
      c.moveTo(x, y + h * 0.14); c.lineTo(x, y + h * 0.86);
      c.ellipse(cx, y + h * 0.86, w / 2, h * 0.14, 0, Math.PI, 0, true);
      c.lineTo(x + w, y + h * 0.14); break;
    case 'division': // قالب القسمة المطولة: خط علوي + فاصل
      c.moveTo(x + w * 0.25, y + h * 0.25); c.lineTo(x + w, y + h * 0.25);
      c.moveTo(x + w * 0.25, y + h * 0.25); c.quadraticCurveTo(x + w * 0.1, cy, x + w * 0.25, y + h * 0.9);
      c.moveTo(x + w * 0.25, y + h * 0.62); c.lineTo(x + w, y + h * 0.62); break;
    default: c.rect(x, y, w, h);
  }
}
function textLines(el) {
  ctx.save();
  ctx.font = el.fontSize + 'px ' + (el.amiri ? "'Amiri Quran',serif" : "'Segoe UI',Tahoma,sans-serif");
  const maxW = el.boxW || 520, out = [];
  String(el.text).split('\n').forEach(par => {
    const words = par.split(/\s+/).filter(Boolean);
    if (!words.length) { out.push(''); return; }
    let line = words[0];
    for (let i = 1; i < words.length; i++) {
      if (ctx.measureText(line + ' ' + words[i]).width <= maxW) line += ' ' + words[i];
      else { out.push(line); line = words[i]; }
    }
    out.push(line);
  });
  ctx.restore();
  return out;
}
function elementBox(el) {
  if (el.type === 'stroke') {
    const xs = el.pts.map(p => p.x), ys = el.pts.map(p => p.y);
    const x = Math.min(...xs), y = Math.min(...ys);
    return { x, y, w: Math.max(...xs) - x, h: Math.max(...ys) - y };
  }
  if (el.type === 'text') {
    const lines = textLines(el);
    ctx.save();
    ctx.font = el.fontSize + 'px ' + (el.amiri ? "'Amiri Quran',serif" : "'Segoe UI',Tahoma,sans-serif");
    const w = Math.max(30, ...lines.map(l => ctx.measureText(l).width));
    ctx.restore();
    return { x: el.x - w / 2, y: el.y - el.fontSize * 0.75, w, h: lines.length * el.fontSize * 1.45 };
  }
  if (el.type === 'sticker' || el.type === 'stamp') {
    const s = el.size || 90;
    return { x: el.x - s / 2, y: el.y - s / 2, w: s, h: s };
  }
  if (el.type === 'note') return { x: el.x - 95, y: el.y - 34, w: 190, h: 68 };
  if (el.type === 'card') return { x: el.x, y: el.y, w: el.w || 320, h: 92 };
  return { x: el.x, y: el.y, w: el.w || 200, h: el.h || 150 };
}
const STAMP_DEFS = [
  ['⭐', 'نجمة'], ['⭐⭐', 'نجمتين'], ['⭐⭐⭐', '٣ نجوم'], ['أحسنت', 'أحسنت'], ['ممتاز', 'ممتاز'],
  ['عاش', 'عاش'], ['✅', 'صح'], ['ممتاز جدًا', 'ممتاز جدًا'], ['😊', 'وجه مبتسم'], ['🤩', 'وجه ممتاز'],
  ['❤️❤️', 'قلوب'], ['👑', 'تاج'], ['🏆', 'كأس'], ['🥇', 'ميدالية'], ['🎈', 'بالونة'], ['رائع', 'رائع']
];
function drawElement(c, el) {
  c.save();
  if (el.type === 'stroke') drawStroke(c, el);
  else if (el.type === 'shape') {
    shapePath(c, el);
    if (el.fill) { c.globalAlpha = 0.35; c.fillStyle = el.color; c.fill('evenodd'); c.globalAlpha = 1; }
    c.strokeStyle = el.color; c.lineWidth = el.width || 4; c.lineJoin = 'round'; c.stroke();
  } else if (el.type === 'text') {
    const lines = textLines(el);
    c.font = el.fontSize + 'px ' + (el.amiri ? "'Amiri Quran',serif" : "'Segoe UI',Tahoma,sans-serif");
    c.fillStyle = el.color || '#111827'; c.textAlign = 'center'; c.textBaseline = 'middle';
    c.direction = 'rtl';
    lines.forEach((l, i) => c.fillText(l, el.x, el.y + i * el.fontSize * 1.45));
  } else if (el.type === 'sticker') {
    const s = el.size || 90;
    const g = c.createRadialGradient(el.x - s * 0.2, el.y - s * 0.25, s * 0.1, el.x, el.y, s * 0.62);
    g.addColorStop(0, '#ffffff'); g.addColorStop(0.35, el.disc || '#fde68a'); g.addColorStop(1, el.disc2 || '#f59e0b');
    c.fillStyle = g; c.beginPath(); c.arc(el.x, el.y, s / 2, 0, 7); c.fill();
    c.strokeStyle = '#ffffff'; c.lineWidth = 3; c.stroke();
    c.font = (s * 0.58) + 'px "Segoe UI Emoji",sans-serif';
    c.textAlign = 'center'; c.textBaseline = 'middle';
    c.fillText(el.emoji, el.x, el.y + s * 0.04);
  } else if (el.type === 'stamp') {
    const s = el.size || 110, label = STAMP_DEFS[el.kind][0];
    const isWord = /[\u0600-\u06FF]/.test(label);
    c.translate(el.x, el.y); c.rotate(-0.06);
    c.strokeStyle = '#e11d48'; c.lineWidth = 4;
    c.beginPath(); c.roundRect(-s * 0.75, -s * 0.42, s * 1.5, s * 0.84, 18); c.stroke();
    c.fillStyle = '#e11d48'; c.textAlign = 'center'; c.textBaseline = 'middle';
    c.font = '800 ' + (isWord ? s * 0.34 : s * 0.42) + 'px "Segoe UI",Tahoma,sans-serif';
    c.fillText(label, 0, 2);
  } else if (el.type === 'image') {
    const img = imageCache(el);
    if (img && img.complete && img.naturalWidth) c.drawImage(img, el.x, el.y, el.w, el.h);
    else { c.fillStyle = '#e2e8f0'; c.fillRect(el.x, el.y, el.w, el.h); }
  } else if (el.type === 'card') {
    const w = el.w || 320;
    c.fillStyle = '#0a2a5e'; c.beginPath(); c.roundRect(el.x, el.y, w, 92, 16); c.fill();
    c.font = '40px sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle';
    c.fillText(el.kind === 'youtube' ? '▶️' : el.kind === 'sim' ? '🧪' : '🌐', el.x + w - 42, el.y + 46);
    c.fillStyle = '#fff'; c.font = '700 19px "Segoe UI",Tahoma,sans-serif'; c.textAlign = 'right'; c.direction = 'rtl';
    c.fillText(el.title || el.url, el.x + w - 84, el.y + 34, w - 100);
    c.font = '14px sans-serif'; c.globalAlpha = 0.8;
    c.fillText(el.url, el.x + w - 84, el.y + 64, w - 100);
  } else if (el.type === 'note') {
    c.fillStyle = '#7c3aed'; c.beginPath(); c.roundRect(el.x - 95, el.y - 34, 190, 68, 34); c.fill();
    c.fillStyle = '#fff'; c.font = '700 20px "Segoe UI",Tahoma,sans-serif';
    c.textAlign = 'center'; c.textBaseline = 'middle';
    c.fillText('🎙️ ' + tr('ملاحظة صوتية'), el.x, el.y);
  } else if (el.type === 'lab') {
    if (typeof drawLabCard === 'function') drawLabCard(c, el);
  } else if (el.type === 'video') {
    c.fillStyle = '#111827'; c.beginPath(); c.roundRect(el.x, el.y, el.w, el.h, 14); c.fill();
    c.fillStyle = '#fff'; c.font = '54px sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle';
    c.fillText('▶️', el.x + el.w / 2, el.y + el.h / 2);
  }
  c.restore();
}
const _imgCache = new Map();
function imageCache(el) {
  if (!_imgCache.has(el.src)) {
    const img = new Image();
    img.onload = () => draw();
    img.src = el.src;
    _imgCache.set(el.src, img);
  }
  return _imgCache.get(el.src);
}

// ---------- التحديد واللمس ----------
let liveStroke = null, liveShape = null;
let drag = null; // {mode:'move'|'corner'|'side-l'|'side-r'|'pan'|'draw'|'shape', ...}
function hitElement(p) {
  const list = els();
  for (let i = list.length - 1; i >= 0; i--) {
    const el = list[i], b = elementBox(el);
    const pad = el.type === 'stroke' ? 12 : 6;
    if (p.x >= b.x - pad && p.x <= b.x + b.w + pad && p.y >= b.y - pad && p.y <= b.y + b.h + pad) return el;
  }
  return null;
}
function drawSelection() {
  const bar = $('#selBar');
  if (!selected || !els().includes(selected)) { bar.hidden = true; return; }
  const b = elementBox(selected);
  const tl = toScreen({ x: b.x, y: b.y }), br = toScreen({ x: b.x + b.w, y: b.y + b.h });
  const dpr = parseFloat(canvas.dataset.dpr || 1), r = boardRect();
  ctx.save(); ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.strokeStyle = '#0e7c86'; ctx.lineWidth = 2.5;
  ctx.strokeRect(tl.x, tl.y, br.x - tl.x, br.y - tl.y);
  ctx.fillStyle = '#fff';
  [[tl.x, tl.y], [br.x, tl.y], [tl.x, br.y], [br.x, br.y],
   [tl.x, (tl.y + br.y) / 2], [br.x, (tl.y + br.y) / 2]].forEach(pt => {
    ctx.beginPath(); ctx.arc(pt[0], pt[1], 9, 0, 7); ctx.fill(); ctx.stroke();
  });
  ctx.restore();
  bar.hidden = false;
  bar.style.left = Math.max(4, Math.min(r.width - 200, (tl.x + br.x) / 2 - 96)) + 'px';
  bar.style.top = Math.min(r.height - 60, br.y + 14) + 'px';
  $('#selEdit').style.display = (selected.type === 'text' || selected.type === 'lab') ? '' : 'none';
}
function select(el) { selected = el; draw(); }
function moveElement(el, dx, dy) {
  if (el.type === 'stroke') el.pts.forEach(p => { p.x += dx; p.y += dy; });
  else { el.x += dx; el.y += dy; }
}
function scaleElement(el, ratio) {
  ratio = L.clamp(ratio, 0.2, 5);
  if (el.type === 'text') {
    const s = L.scaledText(el.fontSize, el.boxW || 520, ratio);
    el.fontSize = s.fontSize; el.boxW = s.boxWidth;
  } else if (el.type === 'sticker' || el.type === 'stamp') {
    el.size = L.clamp((el.size || 90) * ratio, 34, 700);
  } else if (el.type === 'stroke') {
    const b = elementBox(el), cx = b.x + b.w / 2, cy = b.y + b.h / 2;
    el.pts.forEach(p => { p.x = cx + (p.x - cx) * ratio; p.y = cy + (p.y - cy) * ratio; });
    el.width = L.clamp(el.width * ratio, 0.8, 60);
  } else if (el.w) { el.w = L.clamp(el.w * ratio, 90, 4000); if (el.h) el.h = L.clamp(el.h * ratio, 60, 3000); }
}
$('#selDelete').onclick = () => { if (selected) { pushUndo(); els().splice(els().indexOf(selected), 1); selected = null; markDirty(); draw(); positionVideos(); } };
$('#selEdit').onclick = () => { if (!selected) return; if (selected.type === 'text') textDialog(selected); else if (selected.type === 'lab') labEditDialog(selected); };
$('#selPlus').onclick = () => { if (selected) { pushUndo(); scaleElement(selected, 1.18); markDirty(); draw(); positionVideos(); } };
$('#selMinus').onclick = () => { if (selected) { pushUndo(); scaleElement(selected, 1 / 1.18); markDirty(); draw(); positionVideos(); } };

function eraseAt(p, wholeObject) {
  const r = 26 / view.scale + lineWidth * 2;
  let changed = false;
  for (let i = els().length - 1; i >= 0; i--) {
    const el = els()[i];
    if (el.type === 'stroke' && !wholeObject) {
      const pieces = L.erasePolyline(el.pts, p, r);
      const before = el.pts.length;
      const kept = pieces.reduce((n, pc) => n + pc.length, 0);
      if (kept !== before) {
        changed = true;
        els().splice(i, 1, ...pieces.map(pc => ({ ...el, pts: pc })));
      }
    } else if (el.type === 'shape' && !wholeObject) {
      // محي جزئي للشكل: يتحول لخطوط حدود ثم يتمسح الجزء الممرور عليه فقط
      const b = elementBox(el);
      if (p.x > b.x - r && p.x < b.x + b.w + r && p.y > b.y - r && p.y < b.y + b.h + r) {
        const outline = shapeOutlinePoints(el);
        const pieces = L.erasePolyline(outline, p, r);
        if (pieces.reduce((n, pc) => n + pc.length, 0) !== outline.length) {
          changed = true;
          els().splice(i, 1, ...pieces.map(pc => ({ type: 'stroke', pts: pc, color: el.color, width: el.width || 4, style: 0 })));
        }
      }
    } else {
      const b = elementBox(el);
      if (p.x >= b.x && p.x <= b.x + b.w && p.y >= b.y && p.y <= b.y + b.h) {
        if (wholeObject || el.type !== 'stroke') { els().splice(i, 1); changed = true; if (selected === el) selected = null; }
      }
    }
  }
  if (changed) { markDirty(); draw(); positionVideos(); }
  return changed;
}
function shapeOutlinePoints(el) {
  // تقريب حدود الشكل بنقط على مستطيله/منحناه عبر مسار مؤقت
  const pts = [], N = 90;
  const tmp = document.createElement('canvas').getContext('2d');
  shapePath(tmp, el);
  // لا توجد قراءة نقاط من Path2D، فنقرّب بالإطار والمنحنى الإهليجي للأشكال الدائرية
  const b = elementBox(el), cx = b.x + b.w / 2, cy = b.y + b.h / 2;
  if (['circle', 'ring', 'semicircle', 'heart', 'cloud'].includes(el.kind)) {
    for (let i = 0; i <= N; i++) { const a = i / N * Math.PI * 2; pts.push({ x: cx + Math.cos(a) * b.w / 2, y: cy + Math.sin(a) * b.h / 2 }); }
  } else {
    const corners = [[b.x, b.y], [b.x + b.w, b.y], [b.x + b.w, b.y + b.h], [b.x, b.y + b.h], [b.x, b.y]];
    for (let s = 0; s < 4; s++) for (let i = 0; i < N / 4; i++) {
      const t = i / (N / 4);
      pts.push({ x: corners[s][0] + (corners[s + 1][0] - corners[s][0]) * t, y: corners[s][1] + (corners[s + 1][1] - corners[s][1]) * t });
    }
  }
  return pts;
}

canvas.addEventListener('pointerdown', e => {
  try { canvas.setPointerCapture(e.pointerId); } catch (err) { /* مؤشر صناعي/غير نشط */ }
  const p = toBoard(e), sp = { x: e.clientX - boardRect().left, y: e.clientY - boardRect().top };
  closeSheet();
  if (tool === 'laser') { laserTrail = [sp]; drag = { mode: 'laser' }; draw(); return; }
  if (tool === 'focus') { focusPt = sp; drag = { mode: 'focus' }; draw(); return; }
  // مقابض التحديد أولًا
  if (selected && els().includes(selected)) {
    const b = elementBox(selected);
    const corners = [[b.x, b.y], [b.x + b.w, b.y], [b.x, b.y + b.h], [b.x + b.w, b.y + b.h]];
    const hr = 16 / view.scale;
    for (const [hx, hy] of corners) {
      if (Math.hypot(p.x - hx, p.y - hy) < hr) {
        pushUndo();
        drag = { mode: 'corner', el: selected, cx: b.x + b.w / 2, cy: b.y + b.h / 2,
                 d0: Math.max(10, Math.hypot(p.x - (b.x + b.w / 2), p.y - (b.y + b.h / 2))),
                 snap: JSON.stringify(selected) };
        return;
      }
    }
    if (selected.type === 'text') {
      const sides = [[b.x, 'side-l'], [b.x + b.w, 'side-r']];
      for (const [hx, mode] of sides) {
        if (Math.abs(p.x - hx) < hr && p.y > b.y && p.y < b.y + b.h) {
          pushUndo();
          drag = { mode, el: selected, startX: p.x, startW: selected.boxW || 520, startElX: selected.x };
          return;
        }
      }
    }
  }
  if (tool === 'eraser' || tool === 'eraser-obj') {
    pushUndo(); drag = { mode: 'erase', last: p };
    eraseAt(p, tool === 'eraser-obj'); return;
  }
  if (tool === 'water') { pushUndo(); drag = { mode: 'water', last: p }; waterAt(p); return; }
  if (tool === 'text') { textDialog(null, p); return; }
  if (tool === 'shape') {
    pushUndo();
    liveShape = { type: 'shape', kind: shapeKind, x: p.x, y: p.y, w: 1, h: 1, color, width: lineWidth, fill: $('#chkFill').checked };
    drag = { mode: 'shape', start: p };
    return;
  }
  const hit = hitElement(p);
  if (hit && (tool === 'hand' || hit.type !== 'stroke')) {
    const wasSelected = selected === hit;
    select(hit);
    pushUndo();
    drag = { mode: 'move', el: hit, last: p, moved: false, wasSelected, downAt: Date.now() };
    return;
  }
  if (tool === 'hand') { drag = { mode: 'pan', start: sp, pan0: { ...view } }; return; }
  // رسم
  pushUndo();
  const style = tool === 'arrow-dot' ? 8 : tool === 'arrow-double' ? 9 : penStyle;
  liveStroke = { type: 'stroke', pts: [{ x: p.x, y: p.y, w: lineWidth }], color, width: lineWidth, style };
  drag = { mode: 'draw', last: p, lastT: performance.now() };
  if (tool === 'arrow-dot' || tool === 'arrow-double') drag.arrow = true;
});
canvas.addEventListener('pointermove', e => {
  const p = toBoard(e), sp = { x: e.clientX - boardRect().left, y: e.clientY - boardRect().top };
  if (tool === 'focus' && !drag) { focusPt = sp; draw(); return; }
  if (!drag) return;
  if (drag.mode === 'laser') { laserTrail.push(sp); if (laserTrail.length > 26) laserTrail.shift(); draw(); }
  else if (drag.mode === 'focus') { focusPt = sp; draw(); }
  else if (drag.mode === 'pan') {
    view.panX = drag.pan0.panX + (sp.x - drag.start.x);
    view.panY = drag.pan0.panY + (sp.y - drag.start.y);
    draw(); positionVideos();
  } else if (drag.mode === 'draw' && liveStroke) {
    const now = performance.now(), dt = Math.max(1, now - drag.lastT);
    const dist = Math.hypot(p.x - drag.last.x, p.y - drag.last.y);
    const speed = dist / dt;
    // خطاط/فرشاة: السمك يقل مع السرعة
    const w = L.clamp(lineWidth * 2.6 - speed * 22, lineWidth * 0.35, lineWidth * 2.6);
    liveStroke.pts.push({ x: p.x, y: p.y, w });
    drag.last = p; drag.lastT = now; draw();
  } else if (drag.mode === 'shape' && liveShape) {
    liveShape.x = Math.min(drag.start.x, p.x); liveShape.y = Math.min(drag.start.y, p.y);
    liveShape.w = Math.abs(p.x - drag.start.x); liveShape.h = Math.abs(p.y - drag.start.y);
    draw();
  } else if (drag.mode === 'erase') {
    const steps = Math.max(1, Math.floor(Math.hypot(p.x - drag.last.x, p.y - drag.last.y) / 8));
    for (let i = 1; i <= steps; i++) {
      eraseAt({ x: drag.last.x + (p.x - drag.last.x) * i / steps, y: drag.last.y + (p.y - drag.last.y) * i / steps },
        tool === 'eraser-obj');
    }
    drag.last = p;
  } else if (drag.mode === 'water') { waterAt(p); drag.last = p; }
  else if (drag.mode === 'move') {
    const dx = p.x - drag.last.x, dy = p.y - drag.last.y;
    if (Math.abs(dx) + Math.abs(dy) > 0.5) drag.moved = true;
    const b = elementBox(drag.el), r = boardRect();
    const viewRect = { x: -view.panX / view.scale, y: -view.panY / view.scale, w: r.width / view.scale, h: r.height / view.scale };
    const c = L.clampBoxDelta(b, dx, dy, viewRect, 4);
    moveElement(drag.el, c.dx, c.dy);
    drag.last = p; markDirty(); draw(); positionVideos();
  } else if (drag.mode === 'corner') {
    const d = Math.max(10, Math.hypot(p.x - drag.cx, p.y - drag.cy));
    const ratio = d / drag.d0;
    const snap = JSON.parse(drag.snap);
    Object.assign(drag.el, snap);
    scaleElement(drag.el, ratio);
    markDirty(); draw(); positionVideos();
  } else if (drag.mode === 'side-l' || drag.mode === 'side-r') {
    const dx = p.x - drag.startX;
    const grow = drag.mode === 'side-r' ? dx * 2 : -dx * 2;
    drag.el.boxW = L.clamp(drag.startW + grow, 80, 6000);
    markDirty(); draw();
  }
});
canvas.addEventListener('pointerup', e => {
  const p = toBoard(e);
  if (drag && drag.mode === 'draw' && liveStroke) {
    if (liveStroke.pts.length > 1) {
      if (drag.arrow) addArrowHead(liveStroke);
      els().push(liveStroke); markDirty();
    } else undoStack.pop();
    liveStroke = null;
  }
  if (drag && drag.mode === 'shape' && liveShape) {
    if (liveShape.w > 8 && liveShape.h > 8) { els().push(liveShape); select(liveShape); markDirty(); }
    else undoStack.pop();
    liveShape = null;
  }
  if (drag && drag.mode === 'move' && !drag.moved) {
    undoStack.pop();
    const el = drag.el;
    if (el.type === 'text' && drag.wasSelected) textDialog(el);
    else if (el.type === 'sticker') stickerTap(el);
    else if (el.type === 'stamp') stampTap(el);
    else if (el.type === 'note') playNote(el);
    else if (el.type === 'card') openCard(el);
    else if (el.type === 'video') playVideoElement(el);
    else if (el.type === 'lab') labTap(el);
  }
  if (drag && (drag.mode === 'erase' || drag.mode === 'water')) markDirty();
  drag = null; draw(); positionVideos();
});
canvas.addEventListener('pointercancel', () => { liveStroke = null; liveShape = null; drag = null; draw(); });
canvas.addEventListener('wheel', e => {
  e.preventDefault();
  const sp = { x: e.clientX - boardRect().left, y: e.clientY - boardRect().top };
  const before = { x: (sp.x - view.panX) / view.scale, y: (sp.y - view.panY) / view.scale };
  view.scale = L.clamp(view.scale * (e.deltaY < 0 ? 1.12 : 1 / 1.12), 0.25, 4);
  view.panX = sp.x - before.x * view.scale;
  view.panY = sp.y - before.y * view.scale;
  updateBadges(); draw(); positionVideos();
}, { passive: false });
canvas.addEventListener('dblclick', e => {
  const hit = hitElement(toBoard(e));
  if (hit && hit.type === 'text') textDialog(hit);
});
function addArrowHead(s) {
  const pts = s.pts, a = pts[pts.length - 2], b = pts[pts.length - 1];
  const ang = Math.atan2(b.y - a.y, b.x - a.x), len = 20;
  [2.6, -2.6].forEach(off => {
    els().push({ type: 'stroke', color: s.color, width: s.width, style: 0,
      pts: [b, { x: b.x + Math.cos(ang + off) * len, y: b.y + Math.sin(ang + off) * len }] });
  });
}
function waterAt(p) {
  // مسدس مياه: يغسل الحبر تدريجيًا حول النقطة
  const r = 46 / view.scale;
  for (let i = els().length - 1; i >= 0; i--) {
    const el = els()[i];
    if (el.type === 'stroke') {
      const pieces = L.erasePolyline(el.pts, p, r * 0.55);
      if (pieces.reduce((n, pc) => n + pc.length, 0) !== el.pts.length) {
        els().splice(i, 1, ...pieces.map(pc => ({ ...el, pts: pc })));
      }
    }
  }
  splash(p); draw();
}
function splash(p) {
  const layer = $('#celebrateLayer'), r = boardRect(), s = toScreen(p);
  for (let i = 0; i < 10; i++) {
    const d = document.createElement('div');
    d.textContent = '💧';
    d.style.cssText = 'position:absolute;font-size:18px;left:' + (s.x + (Math.random() - 0.5) * 70) +
      'px;top:' + (s.y + (Math.random() - 0.5) * 50) + 'px;transition:all .5s;opacity:1';
    layer.appendChild(d);
    requestAnimationFrame(() => { d.style.transform = 'translateY(34px)'; d.style.opacity = '0'; });
    setTimeout(() => d.remove(), 560);
  }
}

// ---------- النوافذ ----------
function modal(html) {
  const back = $('#modalBack'), box = $('#modal');
  box.innerHTML = html; back.hidden = false;
  back.onclick = e => { if (e.target === back) closeModal(); };
  const first = box.querySelector('input,textarea,select,button');
  if (first) first.focus();
  return box;
}
function closeModal() { $('#modalBack').hidden = true; $('#modal').innerHTML = ''; }
function listDialog(title, items) {
  const box = modal('<h2>' + title + '</h2>' +
    items.map((it, i) => '<button class="listBtn" data-i="' + i + '">' + it[0] + '</button>').join('') +
    '<div class="row"><button data-close>' + tr('إغلاق') + '</button></div>');
  box.querySelectorAll('.listBtn').forEach(b => b.onclick = () => { closeModal(); items[+b.dataset.i][1](); });
  box.querySelector('[data-close]').onclick = closeModal;
}
function confirmDialog(title, body, okLabel, onOk, danger) {
  const box = modal('<h2>' + title + '</h2><p>' + body + '</p><div class="row">' +
    '<button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="' + (danger ? 'danger' : 'primary') + '" data-ok>' + okLabel + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => { closeModal(); onOk(); };
}

// ---------- الشيتات (قوائم ببلاطات ملونة وسكرول) ----------
const INSERT = [
  ['🌐', 'موقع', () => cardDialog('site')], ['▶️', 'يوتيوب', () => cardDialog('youtube')],
  ['📄', 'ملف PDF', importPdf], ['🖼️', 'صورة', importImage],
  ['🎡', 'مجلة الطالب', wheelDialog], ['🎈', 'تشجيع', () => openSheet('celebrate')],
  ['📖', 'آية', quranDialog], ['⭐', 'ملصق', () => openSheet('stickers')],
  ['📑', 'الصفحات', pagesDialog], ['📤', 'تصدير', exportDialog],
  ['🗒️', 'خطة الدرس', planDialog], ['🎙️', 'ملاحظة صوتية', toggleVoiceNote],
  ['🧮', 'آلة حاسبة', calcDialog], ['📚', 'دروسي', lessonsDialog],
  ['➗', 'قسمة مطولة', () => { shapeKind = 'division'; setTool('shape'); toast(tr('قسمة مطولة')); }],
  ['🎥', 'فيديو الحصة', videoMenu],
  ['🧪', 'مختبرات', () => openSheet('labs')]
];
const PENS = [
  ['✏️', 'قلم عادي', 0], ['🖌️', 'قلم خطاط', 1], ['🖍️', 'فرشاة', 2], ['✎', 'قلم رصاص', 7],
  ['💡', 'قلم نيون', 6], ['┄', 'قلم منقط', 8], ['═', 'قلم مزدوج', 9], ['🤍', 'طبشير', 3],
  ['🖊️', 'ماركر', 4], ['💨', 'بخاخ', 5]
];
const PEN_TOOLS = [
  ['🧽', 'ممحاة خط', 'eraser'], ['🗑️', 'ممحاة عناصر', 'eraser-obj'], ['🔫', 'مسدس مياه', 'water'],
  ['➵', 'سهم منقط', 'arrow-dot'], ['⇒', 'سهم مزدوج', 'arrow-double'], ['✋', 'تحريك', 'hand']
];
const STICKERS = [
  ['⭐', 'نجمة', 'sparkle'], ['🌟', 'نجمة لامعة', 'sparkle'], ['✅', 'صح', 'ding'], ['🎉', 'احتفال', 'confetti'],
  ['👏', 'تصفيق', 'applause'], ['💡', 'فكرة', 'idea'], ['❤️', 'قلب', 'hearts'], ['👍', 'عاش', 'boing'],
  ['🔥', 'نار', 'fire'], ['🏆', 'كأس', 'trophy'], ['🥇', 'ميدالية', 'medal'], ['👑', 'تاج', 'fanfare'],
  ['🎈', 'بالونة', 'pop'], ['💯', 'مية مية', 'ding'], ['🚀', 'صاروخ', 'rocket'], ['📌', 'دبوس', 'ding']
];
const DISC = [['#fde68a', '#f59e0b'], ['#bae6fd', '#0284c7'], ['#fecdd3', '#e11d48'], ['#bbf7d0', '#16a34a'],
  ['#e9d5ff', '#9333ea'], ['#fed7aa', '#ea580c'], ['#a5f3fc', '#0891b2'], ['#fbcfe8', '#db2777']];
const CELEBRATE = [
  ['👏', 'تصفيق', () => celebrate('applause')], ['✨', 'نجوم', () => celebrate('stars')],
  ['🎆', 'ألعاب نارية', () => celebrate('fireworks')], ['🎈', 'بالونات', () => celebrate('balloons')],
  ['❤️', 'قلوب', () => celebrate('hearts')], ['🎊', 'كونفتي', () => celebrate('confetti')],
  ['🏆', 'كأس', () => celebrate('trophy')], ['🥇', 'ميدالية', () => celebrate('medal')],
  ['أحسنت', 'أحسنت', () => cheerWord('أحسنت')], ['ممتاز', 'ممتاز', () => cheerWord('ممتاز')],
  ['برافو', 'برافو', () => cheerWord('برافو')], ['رائع', 'رائع', () => cheerWord('رائع')],
  ['📣', 'صافرة', () => celebrate('whistle')],
  ['⏱️', '٣ ثواني', () => { celebrateSecs = 3; toast('3'); }],
  ['⏱️', '٥ ثواني', () => { celebrateSecs = 5; toast('5'); }],
  ['⏱️', '١٠ ثواني', () => { celebrateSecs = 10; toast('10'); }]
];
function openSheet(mode) {
  const titles = { insert: 'إدراج في الصفحة', celebrate: 'تشجيع واحتفال', stamps: 'أختام',
    pens: 'أدوات الرسم', shapes: 'الأشكال', stickers: 'ملصق', labs: 'مختبرات سفير العلم' };
  $('#sheetTitle').textContent = tr(titles[mode] || 'إدراج');
  const grid = $('#sheetGrid'); grid.innerHTML = '';
  let items = [];
  if (mode === 'insert') items = INSERT;
  else if (mode === 'labs') items = LABS;
  else if (mode === 'celebrate') items = CELEBRATE;
  else if (mode === 'pens') items = PENS.map(p => [p[0], p[1], () => { penStyle = p[2]; setTool('pen'); }])
    .concat(PEN_TOOLS.map(p => [p[0], p[1], () => setTool(p[2])]));
  else if (mode === 'shapes') items = SHAPES.map(s => [s[2], s[1], () => { shapeKind = s[0]; setTool('shape'); }]);
  else if (mode === 'stickers') items = STICKERS.map((s, i) => [s[0], s[1], () => addSticker(s, i)]);
  else if (mode === 'stamps') items = STAMP_DEFS.map((s, i) => [s[0], s[1], () => addStamp(i)]);
  items.forEach((it, i) => {
    const b = document.createElement('button');
    b.className = 'sheetTile'; b.style.cssText = tileBg(i);
    b.setAttribute('aria-label', tr(it[1]));
    b.innerHTML = '<span class="ic">' + it[0] + '</span><small>' + tr(it[1]) + '</small>';
    b.onclick = () => { closeSheet(); it[2](); };
    grid.appendChild(b);
  });
  if (mode === 'insert') {
    const b = document.createElement('button');
    b.className = 'sheetTile'; b.style.cssText = tileBg(7);
    b.innerHTML = '<span class="ic">🏷️</span><small>' + tr('أختام') + '</small>';
    b.onclick = () => openSheet('stamps');
    grid.appendChild(b);
  }
  $('#sheet').hidden = false;
}
function closeSheet() { $('#sheet').hidden = true; }
$('#sheetClose').onclick = closeSheet;

// ---------- نص وآية وكارت ----------
function addTextElement(text, at, opts) {
  opts = opts || {};
  pushUndo();
  const r = boardRect();
  const center = at || { x: (r.width / 2 - view.panX) / view.scale, y: (r.height / 2 - view.panY) / view.scale };
  const el = { type: 'text', text, x: center.x, y: center.y,
    fontSize: opts.fontSize || 44, boxW: opts.boxW || 560, color: opts.color || color, amiri: !!opts.amiri };
  els().push(el); select(el); markDirty(); draw();
  return el;
}
function textDialog(existing, at) {
  const box = modal('<h2>' + tr(existing ? 'تعديل النص' : 'نص جديد') + '</h2>' +
    '<textarea id="txtIn" rows="4" placeholder="' + tr('اكتب الكلام هنا') + '">' +
    (existing ? existing.text.replace(/</g, '&lt;') : '') + '</textarea>' +
    '<div class="row"><button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="primary" data-ok>' + tr(existing ? 'حفظ' : 'حط على الصفحة') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const v = box.querySelector('#txtIn').value.trim();
    closeModal();
    if (!v) return;
    if (existing) { pushUndo(); existing.text = v; markDirty(); draw(); }
    else addTextElement(v, at);
  };
}
function quranDialog() {
  const surahs = window.QURAN.s;
  const box = modal('<h2>' + tr('آية') + '</h2><label>' + tr('اختار السورة') + '</label>' +
    '<select id="qSurah">' + surahs.map((s, i) => '<option value="' + i + '">' + (i + 1) + '. ' + s.n + '</option>').join('') + '</select>' +
    '<label>' + (english ? 'From verse' : 'من آية') + '</label><input type="number" id="qFrom" value="1" min="1">' +
    '<label>' + tr('إلى آية (اختياري — لآية واحدة سيبها فاضية)') + '</label><input type="number" id="qTo" min="1">' +
    '<label><input type="checkbox" id="qBasmala" checked> ' + tr('أضف البسملة قبل الآيات') + '</label><br>' +
    '<label><input type="checkbox" id="qTitle" checked> ' + tr('اكتب اسم السورة كعنوان') + '</label>' +
    '<div class="row"><button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="primary" data-ok>' + tr('حط الآيات') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const si = +box.querySelector('#qSurah').value;
    const surah = surahs[si];
    let from = Math.max(1, +box.querySelector('#qFrom').value || 1);
    let to = +box.querySelector('#qTo').value || from;
    to = Math.min(surah.v.length, Math.max(from, to));
    if (to - from + 1 > 40) { toast(tr('الحد الأقصى ٤٠ آية في المرة')); return; }
    const parts = [];
    if (box.querySelector('#qTitle').checked) parts.push('سورة ' + surah.n);
    if (box.querySelector('#qBasmala').checked && si !== 0 && si !== 8) parts.push(surahs[0].v[0]);
    for (let i = from; i <= to; i++) parts.push(surah.v[i - 1] + ' ﴿' + i + '﴾');
    parts.push('﴿ ' + surah.n + ' : ' + (from === to ? from : from + '–' + to) + ' ﴾');
    closeModal();
    addTextElement(parts.join('\n'), null, { fontSize: 40, boxW: 720, amiri: true, color: '#111827' });
    toast(tr('الآيات اتحطت على الصفحة'));
  };
}
function cardDialog(kind) {
  const box = modal('<h2>' + tr(kind === 'youtube' ? 'كارت يوتيوب' : 'كارت موقع') + '</h2>' +
    '<label>' + tr(kind === 'youtube' ? 'لينك يوتيوب' : 'لينك الموقع (https://…)') + '</label>' +
    '<input type="text" id="cardUrl" dir="ltr" placeholder="https://…">' +
    '<div class="row"><button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="primary" data-ok>' + tr('حط الكارت') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    let url = box.querySelector('#cardUrl').value.trim();
    if (url && !/^https?:\/\//i.test(url)) url = 'https://' + url;
    if (!/^https?:\/\/[^\s]+\.[^\s]+/.test(url)) { toast(tr('رابط غير مدعوم')); return; }
    closeModal(); pushUndo();
    const r = boardRect();
    const el = { type: 'card', kind, url, title: url.replace(/^https?:\/\/(www\.)?/, '').slice(0, 42),
      x: (r.width / 2 - view.panX) / view.scale - 160, y: (r.height / 2 - view.panY) / view.scale - 46, w: 320 };
    els().push(el); select(el); markDirty(); draw();
  };
}
function openCard(el) {
  if (native) native.openLive(el.url).catch(() => window.open(el.url, '_blank'));
  else window.open(el.url, '_blank');
}
function paperDialog() {
  const box = modal('<h2>' + tr('نوع الورقة') + '</h2>' +
    [['grid', 'مربعات'], ['lined', 'مسطر'], ['blank', 'فاضي'], ['dots', 'نقط']]
      .map(p => '<button class="listBtn" data-paper="' + p[0] + '">' +
        (lesson.paper === p[0] ? '✓ ' : '') + tr(p[1]) + '</button>').join('') +
    '<label>لون خلفية السبورة (حر)</label>' +
    '<div class="bgRow"><input type="color" id="paperBg" value="' +
    (L.validHexColor(lesson.bgColor) ? lesson.bgColor : '#fdfefe') + '">' +
    '<button data-bg-apply>طبّق اللون</button><button data-bg-reset>الافتراضي</button></div>' +
    '<div class="row"><button data-close>' + tr('إغلاق') + '</button></div>');
  box.querySelectorAll('[data-paper]').forEach(b => b.onclick = () => {
    lesson.paper = b.dataset.paper; markDirty(); draw(); paperDialog();
  });
  box.querySelector('[data-bg-apply]').onclick = () => {
    pushUndo(); lesson.bgColor = box.querySelector('#paperBg').value; markDirty(); draw();
    toast('اتغيّر لون خلفية السبورة');
  };
  box.querySelector('[data-bg-reset]').onclick = () => {
    pushUndo(); lesson.bgColor = ''; markDirty(); draw(); paperDialog();
  };
  box.querySelector('[data-close]').onclick = closeModal;
}
function planDialog() {
  const box = modal('<h2>' + tr('خطة الدرس') + '</h2>' +
    '<textarea id="planIn" rows="8" placeholder="' + tr('اكتب خطة الدرس: الأهداف / الخطوات / الواجب') + '">' +
    (lesson.plan || '').replace(/</g, '&lt;') + '</textarea>' +
    '<div class="row"><button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="primary" data-ok>' + tr('حفظ') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    lesson.plan = box.querySelector('#planIn').value;
    closeModal(); markDirty(); toast(tr('خطة الدرس اتحفظت مع الدرس'));
  };
}

// ---------- ملصقات وأختام وتشجيع ----------
function boardCenter() {
  const r = boardRect();
  return { x: (r.width / 2 - view.panX) / view.scale, y: (r.height / 2 - view.panY) / view.scale };
}
function addSticker(def, i) {
  pushUndo();
  const c = boardCenter(), disc = DISC[i % DISC.length];
  const el = { type: 'sticker', emoji: def[0], label: def[1], sound: def[2],
    x: c.x, y: c.y, size: 110, disc: disc[0], disc2: disc[1] };
  els().push(el); select(el); markDirty(); draw();
  burst(toScreen(c), def[1] === 'قلب' ? 'hearts' : 'stars');
  playSound(def[2]);
  if (def[0] === '🎈') celebrate('balloons');
}
function addStamp(kind) {
  pushUndo();
  const c = boardCenter();
  const el = { type: 'stamp', kind, x: c.x, y: c.y - 60, size: 120 };
  els().push(el); select(el); markDirty(); draw();
  const label = STAMP_DEFS[kind][1];
  burst(toScreen(c), label === 'قلوب' ? 'hearts' : 'stars');
  if (window.LawhLogic && ['أحسنت', 'ممتاز', 'عاش', 'ممتاز جدًا', 'رائع'].includes(label)) speak(label);
  else playSound(kind === 14 ? 'pop' : kind === 12 ? 'trophy' : kind === 13 ? 'medal' : 'sparkle');
  if (kind === 14) celebrate('balloons');
}
function stickerTap(el) {
  burst(toScreen(el), el.label === 'قلب' ? 'hearts' : 'stars');
  playSound(el.sound || 'ding');
  if (el.emoji === '🎈') celebrate('balloons');
  pulseElement(el);
}
function stampTap(el) {
  const label = STAMP_DEFS[el.kind][1];
  burst(toScreen(el), label === 'قلوب' ? 'hearts' : 'stars');
  if (['أحسنت', 'ممتاز', 'عاش', 'ممتاز جدًا', 'رائع'].includes(label)) speak(label);
  else playSound(el.kind === 14 ? 'pop' : 'sparkle');
  pulseElement(el);
}
function pulseElement(el) {
  const orig = el.size || 100;
  let t = 0;
  const iv = setInterval(() => {
    t += 0.16;
    el.size = orig * (1 + Math.sin(Math.min(t, Math.PI)) * 0.35);
    draw();
    if (t >= Math.PI) { el.size = orig; clearInterval(iv); draw(); }
  }, 30);
}
function playSound(name) {
  const S = window.LawhSounds;
  if (name === 'fanfare') name = 'trophy';
  if (S && S[name]) { try { S[name](); } catch (e) { /* صوت اختياري */ } }
}
function speak(word) {
  playSound('confetti');
  try {
    const u = new SpeechSynthesisUtterance(word);
    u.lang = 'ar-EG'; u.rate = 0.92; u.pitch = 1.1;
    const voices = speechSynthesis.getVoices();
    const ar = voices.find(v => /^ar/i.test(v.lang));
    if (ar) u.voice = ar;
    else toast(tr('صوت النطق العربي مش متاح على الجهاز — فعّل صوت عربي من إعدادات تحويل النص إلى كلام'));
    speechSynthesis.cancel(); speechSynthesis.speak(u);
  } catch (e) { /* النطق يعتمد على أصوات ويندوز */ }
}
function burst(at, kind) {
  const layer = $('#celebrateLayer');
  const chars = kind === 'hearts' ? ['❤️', '💖', '💗'] : kind === 'confetti'
    ? ['🎊', '✨', '🎉'] : ['⭐', '✨', '🌟'];
  for (let i = 0; i < 22; i++) {
    const d = document.createElement('div');
    d.textContent = chars[i % chars.length];
    const ang = Math.random() * Math.PI * 2, dist = 70 + Math.random() * 170;
    d.style.cssText = 'position:absolute;font-size:' + (18 + Math.random() * 22) + 'px;left:' + at.x +
      'px;top:' + at.y + 'px;transition:all .9s cubic-bezier(.17,.67,.35,1);opacity:1;pointer-events:none';
    layer.appendChild(d);
    requestAnimationFrame(() => {
      d.style.transform = 'translate(' + Math.cos(ang) * dist + 'px,' + (Math.sin(ang) * dist + 90) + 'px) rotate(' + (Math.random() * 360) + 'deg)';
      d.style.opacity = '0';
    });
    setTimeout(() => d.remove(), 960);
  }
}
function celebrate(kind) {
  const r = boardRect(), center = { x: r.width / 2, y: r.height / 2 };
  if (kind === 'balloons') return balloons();
  const map = { applause: 'applause', stars: 'sparkle', fireworks: 'fireworks', hearts: 'hearts',
    confetti: 'confetti', trophy: 'trophy', medal: 'medal', whistle: 'whistle' };
  playSound(map[kind] || 'confetti');
  const burstKind = kind === 'hearts' ? 'hearts' : kind === 'confetti' ? 'confetti' : 'stars';
  const end = Date.now() + celebrateSecs * 1000;
  (function rain() {
    burst({ x: Math.random() * r.width, y: Math.random() * r.height * 0.7 }, burstKind);
    if (Date.now() < end) setTimeout(rain, 420);
  })();
  if (kind === 'trophy' || kind === 'medal') {
    const d = document.createElement('div');
    d.textContent = kind === 'trophy' ? '🏆' : '🥇';
    d.style.cssText = 'position:absolute;left:50%;top:36%;transform:translate(-50%,-50%);font-size:170px;' +
      'filter:drop-shadow(0 20px 30px #0006);animation:pulse .5s ease-in-out infinite alternate;pointer-events:auto;cursor:pointer';
    d.onclick = () => { burst(center, 'stars'); playSound(map[kind]); };
    $('#celebrateLayer').appendChild(d);
    setTimeout(() => d.remove(), celebrateSecs * 1000);
  }
}
function balloons() {
  const layer = $('#celebrateLayer'), r = boardRect();
  const cols = ['🎈', '🎈', '🎈', '🎈', '🎈', '🎈', '🎈', '🎈'];
  const hues = [0, 45, 90, 150, 200, 260, 310, 20];
  let left = cols.length;
  cols.forEach((b, i) => {
    const d = document.createElement('div');
    d.className = 'balloon'; d.textContent = b;
    d.style.cssText = 'font-size:118px;left:' + (40 + i * (r.width - 160) / (cols.length - 1)) +
      'px;bottom:' + (30 + (i % 3) * 46) + 'px;filter:hue-rotate(' + hues[i] + 'deg) drop-shadow(0 10px 14px #0005);animation-delay:' + (i * 0.22) + 's';
    d.title = english ? 'Pop me!' : 'فرقعني!';
    d.onclick = ev => {
      playSound('pop');
      burst({ x: ev.clientX - r.left, y: ev.clientY - r.top }, 'confetti');
      d.remove();
      if (--left === 0) cheerWord('أحسنت');
    };
    layer.appendChild(d);
    setTimeout(() => { if (d.isConnected) d.remove(); }, Math.max(celebrateSecs, 8) * 1000);
  });
  playSound('whoosh');
}
function cheerWord(word) {
  const layer = $('#celebrateLayer');
  const grads = { 'أحسنت': 'linear-gradient(135deg,#f43f5e,#f97316)', 'ممتاز': 'linear-gradient(135deg,#8b5cf6,#ec4899)',
    'برافو': 'linear-gradient(135deg,#06b6d4,#22c55e)', 'رائع': 'linear-gradient(135deg,#f59e0b,#ef4444)',
    'عاش': 'linear-gradient(135deg,#10b981,#0ea5e9)', 'ممتاز جدًا': 'linear-gradient(135deg,#d946ef,#f43f5e)' };
  const d = document.createElement('div');
  d.className = 'cheerBanner'; d.textContent = word;
  d.style.background = grads[word] || grads['أحسنت'];
  d.onclick = () => speak(word);
  layer.appendChild(d);
  speak(word);
  celebrate('confetti');
  setTimeout(() => d.remove(), Math.max(celebrateSecs, 4) * 1000);
}

// ---------- مؤقت وحاسبة وعجلة وعدسة ----------
function timerDialog() {
  if (timerInt) {
    listDialog(tr('المؤقت'), [[tr('إيقاف'), stopTimer]]);
    return;
  }
  const box = modal('<h2>' + tr('المؤقت') + '</h2><label>' + tr('اكتب عدد الدقايق (أي رقم)') + '</label>' +
    '<input type="number" id="timerMin" value="5" min="1" max="240">' +
    '<div class="row"><button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="primary" data-ok>' + tr('تشغيل') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const m = +box.querySelector('#timerMin').value;
    if (!m || m <= 0) { toast(tr('اكتب رقم دقايق صحيح')); return; }
    closeModal(); startTimer(Math.round(m * 60));
  };
}
function startTimer(secs) {
  stopTimer();
  timerLeft = secs;
  const badge = $('#timerBadge'); badge.hidden = false;
  const show = () => {
    badge.textContent = '⏰ ' + Math.floor(timerLeft / 60) + ':' + String(timerLeft % 60).padStart(2, '0');
  };
  show();
  timerInt = setInterval(() => {
    timerLeft--; show();
    if (timerLeft <= 0) {
      stopTimer(); playSound('timerDone'); celebrate('confetti');
      confirmDialog(tr('خلص الوقت'), tr('المؤقت وصل للصفر.'), tr('تمام'), () => {});
    }
  }, 1000);
}
function stopTimer() {
  if (timerInt) clearInterval(timerInt);
  timerInt = null; $('#timerBadge').hidden = true;
}
function calcDialog() {
  const keys = [['±', '√', 'x²', '1/x'], ['C', '÷', '×', '⌫'], ['7', '8', '9', '−'],
    ['4', '5', '6', '+'], ['1', '2', '3', '='], ['0', '.', '%', '']];
  const box = modal('<h2>' + tr('آلة حاسبة') + '</h2>' +
    '<div class="calcDisp"><div class="expr" id="calcExpr"></div><div class="val" id="calcVal">0</div></div>' +
    '<div class="calcGrid">' + keys.flat().map(k => k
      ? '<button data-k="' + k + '" style="' + ('+−×÷='.includes(k) ? 'background:linear-gradient(160deg,#14b8a6,#0e7c86);color:#fff;border:none' : '') + '">' + k + '</button>'
      : '<span></span>').join('') + '</div>' +
    '<div class="row"><button data-write>' + tr('اكتب النتيجة على السبورة') + '</button>' +
    '<button data-close>' + tr('إغلاق') + '</button></div>');
  let expr = '', lastVal = null;
  const val = box.querySelector('#calcVal'), ex = box.querySelector('#calcExpr');
  function press(k) {
    if (k === 'C') { expr = ''; lastVal = null; }
    else if (k === '⌫') expr = expr.slice(0, -1);
    else if (k === '=') {
      const v = L.calc(expr);
      if (v === null) { val.textContent = tr('خطأ'); ex.textContent = tr('دوس C للمسح'); return; }
      ex.textContent = expr + ' ='; lastVal = v; expr = String(v);
    } else if (k === '±') expr = expr.startsWith('-') ? expr.slice(1) : '-' + expr;
    else if (k === '√') { const v = L.calc(expr); if (v !== null && v >= 0) { lastVal = Math.sqrt(v); expr = String(Math.round(lastVal * 1e10) / 1e10); } }
    else if (k === 'x²') { const v = L.calc(expr); if (v !== null) { lastVal = v * v; expr = String(lastVal); } }
    else if (k === '1/x') { const v = L.calc(expr); if (v) { lastVal = 1 / v; expr = String(Math.round(lastVal * 1e10) / 1e10); } }
    else expr += k;
    val.textContent = expr || '0';
    if (k !== '=') ex.textContent = '';
  }
  box.querySelectorAll('[data-k]').forEach(b => b.onclick = () => press(b.dataset.k));
  box.querySelector('[data-close]').onclick = closeModal;
  box.querySelector('[data-write]').onclick = () => {
    const v = lastVal !== null ? lastVal : L.calc(expr);
    if (v === null) { toast(tr('خطأ')); return; }
    closeModal(); addTextElement(String(v), null, { fontSize: 54 });
    toast(tr('اتكتب على السبورة'));
  };
}
let wheelNames = JSON.parse(localStorage.getItem('lawh-wheel') || '[]');
let wheelLast = -1, wheelWinner = '';
function wheelDialog() {
  const box = modal('<h2>' + tr('عجلة الطالب') + '</h2><div class="wheelWrap">' +
    '<canvas id="wheelCanvas" width="340" height="340"></canvas>' +
    '<div id="wheelResult" style="font-size:26px;font-weight:800"></div>' +
    '<textarea id="wheelNames" rows="5" placeholder="' + tr('أسماء الطلاب (اسم في كل سطر)') + '">' +
    wheelNames.join('\n').replace(/</g, '&lt;') + '</textarea>' +
    '<label><input type="checkbox" id="wheelNoRepeat"> ' + tr('بدون تكرار (يشيل الفايز تلقائي)') + '</label>' +
    '<div class="row"><button data-shuffle>' + tr('اخلط الأسماء') + '</button>' +
    '<button data-write>' + tr('اكتب الفايز على السبورة') + '</button>' +
    '<button class="primary" data-spin>' + tr('لُف العجلة') + '</button>' +
    '<button data-close>' + tr('إغلاق') + '</button></div></div>');
  const cv = box.querySelector('#wheelCanvas'), c = cv.getContext('2d');
  function names() {
    return box.querySelector('#wheelNames').value.split('\n').map(s => s.trim()).filter(Boolean);
  }
  function drawWheel(rot) {
    const ns = names().length ? names() : ['؟'];
    const cols = ['#f43f5e', '#f97316', '#eab308', '#22c55e', '#06b6d4', '#6366f1', '#ec4899', '#14b8a6'];
    c.clearRect(0, 0, 340, 340);
    ns.forEach((n, i) => {
      const a0 = rot + i * 2 * Math.PI / ns.length, a1 = rot + (i + 1) * 2 * Math.PI / ns.length;
      c.fillStyle = cols[i % cols.length];
      c.beginPath(); c.moveTo(170, 170); c.arc(170, 170, 162, a0, a1); c.closePath(); c.fill();
      c.strokeStyle = '#fff'; c.lineWidth = 3; c.stroke();
      c.save(); c.translate(170, 170); c.rotate((a0 + a1) / 2);
      c.fillStyle = '#fff'; c.font = '700 19px "Segoe UI",Tahoma,sans-serif';
      c.textAlign = 'right'; c.textBaseline = 'middle';
      c.fillText(n.slice(0, 14), 152, 0); c.restore();
    });
    c.fillStyle = '#0a2a5e'; c.beginPath(); c.arc(170, 170, 30, 0, 7); c.fill();
    c.fillStyle = '#f59e0b';
    c.beginPath(); c.moveTo(170, 2); c.lineTo(154, 34); c.lineTo(186, 34); c.closePath(); c.fill();
  }
  drawWheel(0);
  box.querySelector('#wheelNames').oninput = () => drawWheel(0);
  box.querySelector('[data-close]').onclick = closeModal;
  box.querySelector('[data-shuffle]').onclick = () => {
    const ns = names().sort(() => Math.random() - 0.5);
    box.querySelector('#wheelNames').value = ns.join('\n'); drawWheel(0);
  };
  box.querySelector('[data-write]').onclick = () => {
    if (!wheelWinner) { toast(tr('لف العجلة الأول')); return; }
    closeModal(); addTextElement(wheelWinner, null, { fontSize: 64 });
    toast(tr('اتكتب على السبورة'));
  };
  box.querySelector('[data-spin]').onclick = () => {
    const ns = names();
    if (!ns.length) { toast(tr('اكتب اسم واحد على الأقل')); return; }
    wheelNames = ns; localStorage.setItem('lawh-wheel', JSON.stringify(ns));
    const winIdx = L.pickStudent(ns, wheelLast);
    wheelLast = winIdx; wheelWinner = ns[winIdx];
    const seg = 2 * Math.PI / ns.length;
    const target = -Math.PI / 2 - (winIdx + 0.5) * seg + Math.PI * 2 * 6;
    const t0 = performance.now(), dur = 3600;
    box.querySelector('#wheelResult').textContent = tr('بيلف…');
    playSound('whoosh');
    (function anim(now) {
      const t = Math.min(1, (now - t0) / dur), ease = 1 - Math.pow(1 - t, 3);
      drawWheel(target * ease);
      if (t < 1) requestAnimationFrame(anim);
      else {
        box.querySelector('#wheelResult').textContent = '🎉 ' + wheelWinner;
        playSound('applause');
        if (box.querySelector('#wheelNoRepeat').checked) {
          const rest = ns.filter((_, i) => i !== winIdx);
          box.querySelector('#wheelNames').value = rest.join('\n');
          wheelNames = rest; localStorage.setItem('lawh-wheel', JSON.stringify(rest));
        }
      }
    })(t0);
  };
}
function toggleMagnifier() {
  const m = $('#magnifier');
  m.hidden = !m.hidden;
  if (!m.hidden) drawMagnifier();
}
$('#magClose').onclick = () => { $('#magnifier').hidden = true; };
(function magDragSetup() {
  const m = $('#magnifier'), handle = $('#magHandle');
  let dragM = null;
  handle.addEventListener('pointerdown', e => {
    handle.setPointerCapture(e.pointerId);
    dragM = { x: e.clientX - m.offsetLeft, y: e.clientY - m.offsetTop };
  });
  handle.addEventListener('pointermove', e => {
    if (!dragM) return;
    const r = boardRect();
    m.style.left = L.clamp(e.clientX - dragM.x, -60, r.width - 200) + 'px';
    m.style.top = L.clamp(e.clientY - dragM.y, -40, r.height - 320) + 'px';
    drawMagnifier();
  });
  handle.addEventListener('pointerup', () => { dragM = null; });
})();
function drawMagnifier() {
  const m = $('#magnifier'); if (m.hidden) return;
  const mc = $('#magCanvas'), c = mc.getContext('2d');
  const zoom = 2.2, size = 260;
  const centerBoard = {
    x: (m.offsetLeft + 150 - view.panX) / view.scale,
    y: (m.offsetTop + 140 - view.panY) / view.scale
  };
  c.setTransform(1, 0, 0, 1, 0, 0);
  c.fillStyle = '#fdfefe'; c.fillRect(0, 0, size, size);
  c.save();
  c.translate(size / 2, size / 2);
  c.scale(view.scale * zoom, view.scale * zoom);
  c.translate(-centerBoard.x, -centerBoard.y);
  els().forEach(el => drawElement(c, el));
  c.restore();
}

// ---------- دروس وصفحات ----------
function library() { try { return JSON.parse(localStorage.getItem('lawh-lessons') || '{}'); } catch (e) { return {}; } }
function saveLibrary(lib) { localStorage.setItem('lawh-lessons', JSON.stringify(lib)); }
function saveLessonDialog() {
  const box = modal('<h2>' + tr('حفظ الدرس') + '</h2><label>' + tr('اسم الدرس') + '</label>' +
    '<input type="text" id="lessonName" value="' + lesson.name.replace(/"/g, '&quot;') + '">' +
    '<div class="row"><button data-file>' + (english ? 'Save as file…' : 'حفظ كملف على الجهاز…') + '</button>' +
    '<button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="primary" data-ok>' + tr('احفظ') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const name = box.querySelector('#lessonName').value.trim() || 'درس جديد';
    const lib = library();
    const doSave = () => {
      lesson.name = name; lib[name] = L.serializeLesson(lesson); saveLibrary(lib);
      savedName = name; dirty = false; closeModal(); syncTitle(); autosaveDraft();
      toast(tr('اتحفظ:') + ' ' + name);
    };
    if (lib[name] && name !== savedName) {
      confirmDialog(tr('فيه درس بنفس الاسم'), tr('تكتب فوقه؟'), tr('اكتب فوقه'), doSave);
    } else doSave();
  };
  box.querySelector('[data-file]').onclick = async () => {
    const name = box.querySelector('#lessonName').value.trim() || lesson.name;
    lesson.name = name; closeModal();
    if (native) {
      const r = await native.saveLesson(L.serializeLesson(lesson), name);
      if (r.ok) { dirty = false; toast(tr('اتحفظ:') + ' ' + name); }
    } else downloadBlob(new Blob([L.serializeLesson(lesson)], { type: 'application/json' }), name + '.lawh.json');
  };
}
function lessonsDialog() {
  const lib = library(), names = Object.keys(lib);
  if (!names.length) { toast(tr('مفيش دروس محفوظة لسه — احفظ الدرس من زرار الحفظ فوق.')); return; }
  const box = modal('<h2>' + tr('دروسي') + '</h2><p>' + tr('دوس على اسم الدرس تفتحه. الحذف والتسمية جنبه.') + '</p>' +
    names.map(n => '<div style="display:flex;gap:8px;align-items:center;margin:6px 0">' +
      '<button class="listBtn" style="flex:1;margin:0" data-open="' + n.replace(/"/g, '&quot;') + '">📘 ' + n.replace(/</g, '&lt;') + '</button>' +
      '<button data-rename="' + n.replace(/"/g, '&quot;') + '">' + tr('تسمية') + '</button>' +
      '<button class="danger" data-del="' + n.replace(/"/g, '&quot;') + '">' + tr('حذف') + '</button></div>').join('') +
    '<div class="row"><button data-import>' + tr('استيراد حزمة') + '</button>' +
    '<button data-new>' + tr('درس جديد') + '</button>' +
    '<button data-close>' + tr('إغلاق') + '</button></div>');
  box.querySelector('[data-close]').onclick = closeModal;
  box.querySelector('[data-new]').onclick = () => { closeModal(); newLesson(); };
  box.querySelector('[data-import]').onclick = () => { closeModal(); importPackage(); };
  box.querySelectorAll('[data-open]').forEach(b => b.onclick = () => {
    try {
      lesson = L.parseLesson(lib[b.dataset.open]);
      pageIdx = 0; selected = null; savedName = b.dataset.open; dirty = false;
      undoStack = []; redoStack = [];
      closeModal(); syncTitle(); draw(); positionVideos();
      toast(tr('اتفتح:') + ' ' + b.dataset.open);
    } catch (e) { toast(tr('الملف مش سليم')); }
  });
  box.querySelectorAll('[data-del]').forEach(b => b.onclick = () => {
    const name = b.dataset.del;
    const doDel = () => {
      const l2 = library(); delete l2[name]; saveLibrary(l2);
      if (savedName === name) { savedName = ''; dirty = true; }
      closeModal(); toast(tr('اتحذف')); lessonsDialog();
    };
    if (name === savedName) {
      confirmDialog(tr('حذف'), tr('الدرس ده مفتوح دلوقتي — حذفه هيمسح النسخة المحفوظة ويفضل اللي على الشاشة من غير حفظ. تكمل؟'),
        tr('احذف'), doDel, true);
    } else confirmDialog(tr('حذف'), name, tr('احذف'), doDel, true);
  });
  box.querySelectorAll('[data-rename]').forEach(b => b.onclick = () => {
    const old = b.dataset.rename;
    const box2 = modal('<h2>' + tr('تسمية') + '</h2><label>' + tr('اسم جديد') + '</label>' +
      '<input type="text" id="renameIn" value="' + old.replace(/"/g, '&quot;') + '">' +
      '<div class="row"><button data-cancel>' + tr('إلغاء') + '</button>' +
      '<button class="primary" data-ok>' + tr('حفظ') + '</button></div>');
    box2.querySelector('[data-cancel]').onclick = closeModal;
    box2.querySelector('[data-ok]').onclick = () => {
      const nn = box2.querySelector('#renameIn').value.trim();
      if (!nn) return;
      const l2 = library();
      if (l2[nn] && nn !== old) { toast(tr('فيه درس بنفس الاسم')); return; }
      l2[nn] = l2[old]; delete l2[old]; saveLibrary(l2);
      if (savedName === old) { savedName = nn; lesson.name = nn; syncTitle(); }
      closeModal(); toast(tr('اتسمّى:') + ' ' + nn);
    };
  });
}
function newLesson() {
  const start = () => {
    lesson = freshLesson(); pageIdx = 0; selected = null; savedName = '';
    undoStack = []; redoStack = []; dirty = false;
    view = { scale: 1, panX: 0, panY: 0 };
    syncTitle(); updateBadges(); draw(); positionVideos(); autosaveDraft();
  };
  if (dirty) {
    const box = modal('<h2>' + tr('درس جديد؟') + '</h2><p>' + tr('فيه تعديلات غير محفوظة') + ' ' +
      tr('لو كمّلت هتضيع. تحفظ الأول؟') + '</p><div class="row">' +
      '<button data-cancel>' + tr('إلغاء') + '</button>' +
      '<button data-skip>' + tr('كمّل من غير حفظ') + '</button>' +
      '<button class="primary" data-save>' + tr('احفظ وكمّل') + '</button></div>');
    box.querySelector('[data-cancel]').onclick = closeModal;
    box.querySelector('[data-skip]').onclick = () => { closeModal(); start(); };
    box.querySelector('[data-save]').onclick = () => { closeModal(); saveLessonDialog(); };
  } else start();
}
function pagesDialog() {
  listDialog(tr('الصفحات'), [
    ['📑 ترتيب ونسخ وحذف الصفحات + خلفية ومحاكاة', pagesManagerDialog],
    [tr('صفحة جديدة'), () => { pushUndo(); lesson.pages.splice(pageIdx + 1, 0, { elements: [] }); pageIdx++; selected = null; markDirty(); syncTitle(); draw(); positionVideos(); }],
    [tr('الصفحة اللي قبل'), () => gotoPage(pageIdx - 1)],
    [tr('الصفحة اللي بعد'), () => gotoPage(pageIdx + 1)],
    [tr('امسح الصفحة دي'), () => confirmDialog(tr('امسح الصفحة؟'), '', tr('امسح'), () => {
      pushUndo(); page().elements = []; selected = null; markDirty(); draw(); positionVideos();
    }, true)],
    [tr('احذف الصفحة دي'), () => {
      if (lesson.pages.length <= 1) { toast(tr('لازم صفحة واحدة على الأقل')); return; }
      confirmDialog(tr('احذف الصفحة؟'), '', tr('احذف'), () => {
        pushUndo(); lesson.pages.splice(pageIdx, 1);
        pageIdx = Math.min(pageIdx, lesson.pages.length - 1);
        selected = null; markDirty(); syncTitle(); draw(); positionVideos();
      }, true);
    }]
  ]);
}
function gotoPage(i) {
  pageIdx = L.clamp(i, 0, lesson.pages.length - 1);
  selected = null; syncTitle(); draw(); positionVideos();
}

// ---------- تصدير واستيراد ----------
function downloadBlob(blob, name) {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob); a.download = name; a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 4000);
}
function renderPageImage(pageObj, w, h) {
  w = w || 1600; h = h || 1000;
  const c = document.createElement('canvas'); c.width = w; c.height = h;
  const g = c.getContext('2d');
  const keepPaper = lesson.paper;
  g.fillStyle = L.validHexColor(lesson.bgColor) ? lesson.bgColor : '#fdfefe'; g.fillRect(0, 0, w, h);
  // حدود المحتوى
  let minX = 0, minY = 0, maxX = 1200, maxY = 760;
  pageObj.elements.forEach(el => {
    const b = elementBox(el);
    minX = Math.min(minX, b.x); minY = Math.min(minY, b.y);
    maxX = Math.max(maxX, b.x + b.w); maxY = Math.max(maxY, b.y + b.h);
  });
  const scale = Math.min(w / (maxX - minX + 80), h / (maxY - minY + 80));
  g.save();
  g.translate(40 - minX * scale, 40 - minY * scale); g.scale(scale, scale);
  pageObj.elements.forEach(el => drawElement(g, el));
  g.restore();
  lesson.paper = keepPaper;
  return c.toDataURL('image/png');
}
function exportDialog() {
  listDialog(tr('تصدير'), [
    [tr('صورة PNG للصفحة الحالية'), async () => {
      toast(tr('بيجهّز الصورة…'));
      const url = renderPageImage(page());
      if (native) { const r = await native.exportPng(url, lesson.name); if (r.ok) toast(tr('اتحفظ:') + ' ' + lesson.name); }
      else downloadBlob(await (await fetch(url)).blob(), lesson.name + '.png');
    }],
    [tr('كل الصفحات في ملف PDF'), async () => {
      toast(tr('بيجهّز الـPDF…'));
      const urls = lesson.pages.map(p => renderPageImage(p));
      if (native) { const r = await native.exportPdf(urls, lesson.name); if (r.ok) toast(tr('اتحفظ:') + ' ' + lesson.name); }
      else urls.forEach((u, i) => downloadBlob(dataUrlBlob(u), lesson.name + '-' + (i + 1) + '.png'));
    }],
    [tr('حزمة درس (.lawhz) — نسخة احتياطية أو للمشاركة'), () => exportPackage(false)],
    [tr('استيراد حزمة درس'), importPackage],
    [tr('مشاركة الدرس'), () => exportPackage(true)],
    [tr('اللغة: English'), toggleLanguage],
    [tr('حول لوح والتراخيص'), showAbout]
  ]);
}
function dataUrlBlob(u) {
  const [head, b64] = u.split(',');
  const bin = atob(b64), arr = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
  return new Blob([arr], { type: head.match(/:(.*?);/)[1] });
}
// حزمة .lawhz = ZIP (تخزين بلا ضغط) فيه lesson.json — متوافقة مع فكرة الأندرويد
function zipStore(files) {
  const enc = new TextEncoder();
  const chunks = [], central = [];
  let offset = 0;
  const crcTable = zipStore._t || (zipStore._t = (() => {
    const t = [];
    for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; }
    return t;
  })());
  const crc = data => { let c = 0xFFFFFFFF; for (const b of data) c = crcTable[(c ^ b) & 0xFF] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0; };
  files.forEach(f => {
    const name = enc.encode(f.name), data = typeof f.data === 'string' ? enc.encode(f.data) : f.data;
    const sum = crc(data);
    const head = new DataView(new ArrayBuffer(30));
    head.setUint32(0, 0x04034b50, true); head.setUint16(4, 20, true);
    head.setUint32(14, sum, true); head.setUint32(18, data.length, true); head.setUint32(22, data.length, true);
    head.setUint16(26, name.length, true);
    chunks.push(new Uint8Array(head.buffer), name, data);
    const cen = new DataView(new ArrayBuffer(46));
    cen.setUint32(0, 0x02014b50, true); cen.setUint16(4, 20, true); cen.setUint16(6, 20, true);
    cen.setUint32(16, sum, true); cen.setUint32(20, data.length, true); cen.setUint32(24, data.length, true);
    cen.setUint16(28, name.length, true); cen.setUint32(42, offset, true);
    central.push(new Uint8Array(cen.buffer), name);
    offset += 30 + name.length + data.length;
  });
  const cenSize = central.reduce((n, c) => n + c.length, 0);
  const end = new DataView(new ArrayBuffer(22));
  end.setUint32(0, 0x06054b50, true);
  end.setUint16(8, files.length, true); end.setUint16(10, files.length, true);
  end.setUint32(12, cenSize, true); end.setUint32(16, offset, true);
  return new Blob([...chunks, ...central, new Uint8Array(end.buffer)], { type: 'application/zip' });
}
async function unzipLesson(blob) {
  const buf = new Uint8Array(await blob.arrayBuffer());
  const dv = new DataView(buf.buffer);
  let pos = 0;
  while (pos + 30 <= buf.length && dv.getUint32(pos, true) === 0x04034b50) {
    const method = dv.getUint16(pos + 8, true);
    const size = dv.getUint32(pos + 18, true);
    const nameLen = dv.getUint16(pos + 26, true), extraLen = dv.getUint16(pos + 28, true);
    const name = new TextDecoder().decode(buf.slice(pos + 30, pos + 30 + nameLen));
    const dataStart = pos + 30 + nameLen + extraLen;
    let data = buf.slice(dataStart, dataStart + size);
    if (method === 8) { // deflate
      const stream = new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
      data = new Uint8Array(await new Response(stream).arrayBuffer());
    }
    if (name.endsWith('lesson.json')) return new TextDecoder().decode(data);
    pos = dataStart + size;
  }
  throw new Error('no lesson.json');
}
async function exportPackage(share) {
  toast(tr('بيجهّز الحزمة…'));
  const blob = zipStore([{ name: 'lesson.json', data: L.serializeLesson(lesson) }]);
  const fileName = lesson.name + '.lawhz';
  if (share && navigator.share) {
    try {
      await navigator.share({ title: tr('مشاركة الدرس'), files: [new File([blob], fileName)] });
      return;
    } catch (e) { /* رجوع للتنزيل */ }
  }
  if (native && native.saveBinary) {
    const b64 = await blobToBase64(blob);
    const r = await native.saveBinary(b64, fileName, 'lawhz');
    if (r.ok) toast(tr('اتصدّرت الحزمة:') + ' ' + lesson.name);
  } else downloadBlob(blob, fileName);
}
function blobToBase64(blob) {
  return new Promise(res => {
    const fr = new FileReader();
    fr.onload = () => res(String(fr.result).split(',')[1]);
    fr.readAsDataURL(blob);
  });
}
function pickFile(accept) {
  return new Promise(res => {
    const inp = $('#filePick');
    inp.accept = accept; inp.value = '';
    inp.onchange = () => res(inp.files[0] || null);
    inp.click();
  });
}
async function importPackage() {
  const f = await pickFile('.lawhz,.zip,.json');
  if (!f) return;
  toast(tr('بيستورد الحزمة…'));
  try {
    const text = f.name.endsWith('.json') ? await f.text() : await unzipLesson(f);
    lesson = L.parseLesson(text);
    pageIdx = 0; selected = null; savedName = ''; dirty = true;
    undoStack = []; redoStack = [];
    syncTitle(); draw(); positionVideos(); markDirty();
    toast(tr('اتستورد الدرس:') + ' ' + lesson.name);
  } catch (e) { toast(tr('الحزمة تالفة')); }
}
async function importImage() {
  const f = await pickFile('image/*');
  if (!f) return;
  if (f.size > 30 * 1024 * 1024) { toast(tr('الملف أكبر من الحد المسموح')); return; }
  toast(tr('بيستورد الصورة…'));
  const src = await new Promise(res => { const fr = new FileReader(); fr.onload = () => res(fr.result); fr.readAsDataURL(f); });
  const img = new Image();
  img.onload = () => {
    pushUndo();
    const c = boardCenter();
    const scale = Math.min(640 / img.naturalWidth, 460 / img.naturalHeight, 1);
    const el = { type: 'image', src, x: c.x - img.naturalWidth * scale / 2, y: c.y - img.naturalHeight * scale / 2,
      w: img.naturalWidth * scale, h: img.naturalHeight * scale };
    els().push(el); select(el); markDirty(); draw();
    toast(tr('الصورة نزلت على الصفحة — اضغط مطولًا عليها لتحريكها وتكبيرها'));
  };
  img.src = src;
}
async function importPdf() {
  const f = await pickFile('application/pdf');
  if (!f) return;
  if (f.size > 50 * 1024 * 1024) { toast(tr('الملف أكبر من الحد المسموح')); return; }
  toast(tr('بيستورد الـPDF…'));
  try {
    if (!window.pdfjsLib) throw new Error('pdfjs missing');
    pdfjsLib.GlobalWorkerOptions.workerSrc = '../../node_modules/pdfjs-dist/build/pdf.worker.min.js';
    const pdf = await pdfjsLib.getDocument({ data: await f.arrayBuffer() }).promise;
    pushUndo();
    for (let i = 1; i <= Math.min(pdf.numPages, 60); i++) {
      const pg = await pdf.getPage(i);
      const vp = pg.getViewport({ scale: 1.6 });
      const c = document.createElement('canvas'); c.width = vp.width; c.height = vp.height;
      await pg.render({ canvasContext: c.getContext('2d'), viewport: vp }).promise;
      const src = c.toDataURL('image/png');
      if (i > 1) { lesson.pages.splice(pageIdx + 1, 0, { elements: [] }); pageIdx++; }
      els().push({ type: 'image', src, x: 60, y: 40, w: Math.min(980, vp.width), h: Math.min(980, vp.width) * vp.height / vp.width });
    }
    selected = null; markDirty(); syncTitle(); draw(); positionVideos();
  } catch (e) { toast(tr('فشل استيراد الـPDF:') + ' ' + e.message); }
}

// ---------- صوت وفيديو ----------
let noteRecorder = null, noteChunks = [];
async function toggleVoiceNote() {
  if (noteRecorder && noteRecorder.state === 'recording') { noteRecorder.stop(); return; }
  if (screenRecorder && screenRecorder.state === 'recording') { toast(tr('أوقف تسجيل الحصة الأول — المايك مشغول')); return; }
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    noteChunks = [];
    noteRecorder = new MediaRecorder(stream);
    const t0 = Date.now();
    noteRecorder.ondataavailable = e => noteChunks.push(e.data);
    noteRecorder.onstop = async () => {
      stream.getTracks().forEach(t => t.stop());
      const blob = new Blob(noteChunks, { type: noteRecorder.mimeType || 'audio/webm' });
      if (blob.size < 800) { toast(tr('التسجيل كان قصير أوي أو فشل — الملاحظة ماتضافتش')); return; }
      const src = await new Promise(res => { const fr = new FileReader(); fr.onload = () => res(fr.result); fr.readAsDataURL(blob); });
      pushUndo();
      const c = boardCenter();
      const el = { type: 'note', src, x: c.x, y: c.y, dur: Math.round((Date.now() - t0) / 1000) };
      els().push(el); select(el); markDirty(); draw();
      toast(tr('الملاحظة اتحفظت'));
    };
    noteRecorder.start();
    toast(tr('بيسجّل… دوس المايك تاني للإيقاف والحفظ'));
  } catch (e) { toast(tr('من غير إذن المايك مش هينفع أسجّل')); }
}
function playNote(el) {
  const a = new Audio(el.src);
  a.play().catch(() => toast(tr('مش عارف أشغّل الملاحظة')));
}
let screenRecorder = null, screenChunks = [], screenStream = null;
function videoMenu() {
  if (screenRecorder && screenRecorder.state === 'recording') {
    listDialog(tr('فيديو الحصة'), [
      [tr('إيقاف التسجيل وحفظ الفيديو'), stopScreenRecording],
      [tr('مشاهدة الفيديوهات المسجّلة'), listRecordings]
    ]);
    return;
  }
  listDialog(tr('فيديو الحصة'), [
    [tr('تسجيل فيديو جديد'), startScreenRecording],
    [tr('استيراد فيديو'), importVideo],
    [tr('مشاهدة الفيديو المسجّل'), listRecordings]
  ]);
}
function startScreenRecording() {
  if (noteRecorder && noteRecorder.state === 'recording') { toast(tr('أوقف الملاحظة الصوتية الأول — المايك مشغول')); return; }
  confirmDialog(tr('قبل ما تبدأ التسجيل'),
    tr('التسجيل بيصوّر الشاشة كلها مش السبورة بس، وبيسجّل صوت المايك، وبيكمل لو خرجت من البرنامج. أي إشعار أو تطبيق تفتحه هيتسجل. الحد الأقصى ساعتين أو ٢ جيجا للجلسة الواحدة.'),
    tr('فاهم، ابدأ'), async () => {
      try {
        const display = await navigator.mediaDevices.getDisplayMedia({
          video: { frameRate: 30 }, audio: true
        });
        let mic = null;
        try { mic = await navigator.mediaDevices.getUserMedia({ audio: true }); }
        catch (e) { toast(tr('اسمح بالمايك عشان الصوت يتسجل مع الفيديو')); }
        const tracks = [...display.getVideoTracks(), ...display.getAudioTracks(),
          ...(mic ? mic.getAudioTracks() : [])];
        screenStream = new MediaStream(tracks);
        screenChunks = [];
        screenRecorder = new MediaRecorder(screenStream, { videoBitsPerSecond: 4000000 });
        const t0 = Date.now();
        screenRecorder.ondataavailable = e => {
          screenChunks.push(e.data);
          const size = screenChunks.reduce((n, c) => n + c.size, 0);
          if (size > 2 * 1024 * 1024 * 1024 || Date.now() - t0 > 2 * 3600 * 1000) stopScreenRecording();
        };
        screenRecorder.onstop = async () => {
          screenStream.getTracks().forEach(t => t.stop());
          const blob = new Blob(screenChunks, { type: screenRecorder.mimeType || 'video/webm' });
          if (blob.size < 2000) { toast(tr('الملف طلع فاضي — التسجيل ما اشتغلش على الجهاز ده')); return; }
          const name = 'حصة-' + new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-');
          if (native && native.saveRecording) {
            const r = await native.saveRecording(await blobToBase64(blob), name);
            if (r.ok) {
              toast(tr('فيديو الحصة اتحفظ'));
              listDialog(tr('فيديو الحصة'), [
                [tr('شغّله'), () => playVideoFile(r.path)],
                [tr('مشاركة الفيديو'), () => shareRecording(r.path)]
              ]);
            }
          } else downloadBlob(blob, name + '.webm');
        };
        display.getVideoTracks()[0].onended = () => stopScreenRecording();
        screenRecorder.start(1000);
        toast(tr('بيتسجل — اضغط زرار الفيديو تاني عشان توقف'));
      } catch (e) { toast(tr('تسجيل الشاشة اتلغى')); }
    });
}
function stopScreenRecording() {
  if (screenRecorder && screenRecorder.state === 'recording') screenRecorder.stop();
}
async function importVideo() {
  const f = await pickFile('video/*,.mkv,.avi,.mpg,.mpeg');
  if (!f) return;
  if (f.size > 500 * 1024 * 1024) { toast(tr('الملف أكبر من الحد المسموح')); return; }
  toast(tr('بينسخ الفيديو…'));
  let src;
  if (native && native.saveRecording) {
    const r = await native.saveRecording(await blobToBase64(f), f.name.replace(/\.[^.]+$/, ''));
    src = r.ok ? 'file:///' + r.path.replace(/\\/g, '/') : URL.createObjectURL(f);
  } else src = URL.createObjectURL(f);
  pushUndo();
  const c = boardCenter();
  const el = { type: 'video', src, x: c.x - 320, y: c.y - 190, w: 640, h: 380 };
  els().push(el); select(el); markDirty(); draw(); positionVideos();
}
function positionVideos() {
  document.querySelectorAll('video.boardVideo').forEach(v => v.remove());
  els().filter(el => el.type === 'video').forEach(el => {
    const v = document.createElement('video');
    v.className = 'boardVideo'; v.src = el.src; v.controls = true; v.preload = 'metadata';
    const tl = toScreen(el);
    v.style.left = tl.x + 'px'; v.style.top = tl.y + 'px';
    v.style.width = el.w * view.scale + 'px'; v.style.height = el.h * view.scale + 'px';
    v.onerror = () => toast(tr('مش عارف أشغّل الملف'));
    $('#boardWrap').appendChild(v);
  });
}
function playVideoElement(el) {
  const v = [...document.querySelectorAll('video.boardVideo')].find(x => x.src === el.src || x.currentSrc === el.src);
  if (v) { v.play().catch(() => {}); }
}
function playVideoFile(path) {
  const box = modal('<h2>' + tr('الفيديوهات') + '</h2>' +
    '<video controls autoplay style="width:100%;border-radius:14px;background:#000" src="file:///' +
    path.replace(/\\/g, '/') + '"></video>' +
    '<div class="row"><button data-share>' + tr('مشاركة الفيديو') + '</button>' +
    '<button data-close>' + tr('إغلاق') + '</button></div>');
  box.querySelector('[data-close]').onclick = closeModal;
  box.querySelector('[data-share]').onclick = () => shareRecording(path);
}
async function shareRecording(path) {
  if (native && native.saveCopy) {
    const r = await native.saveCopy(path);
    if (r.ok) toast(tr('اتحفظ:') + ' ' + r.path);
  }
}
async function listRecordings() {
  if (!native || !native.listRecordings) { toast(tr('مفيش ملفات محفوظة لسه')); return; }
  const files = await native.listRecordings();
  if (!files.length) { toast(tr('مفيش ملفات محفوظة لسه')); return; }
  listDialog(tr('تسجيلاتي السابقة'),
    files.map(f => ['🎬 ' + f.name, () => playVideoFile(f.path)]));
}

// ---------- حصة مباشرة وحجم الواجهة ولغة وحول ----------
function liveClassDialog() {
  const room = 'Lawh-' + Math.random().toString(36).slice(2, 10) + '-' + Date.now().toString(36);
  const url = 'https://meet.jit.si/' + room + '#config.startWithAudioMuted=false&config.startWithVideoMuted=false';
  const box = modal('<h2>' + tr('حصة مباشرة') + '</h2>' +
    '<p>' + (english
      ? 'The program is fully offline and only connects to the internet when you press this button. A free Jitsi Meet room opens with a shareable link — anyone with the link can join, no account needed.'
      : 'البرنامج أوفلاين بالكامل، ولا يتصل بالإنترنت إلا لما تدوس الزر ده. هتتفتح غرفة Jitsi Meet مجانية برابط قابل للمشاركة، وأي حد معاه الرابط يقدر يدخل من غير حساب.') + '</p>' +
    '<p>' + (english
      ? 'To let students hear a video you play: choose “Share audio” before sharing your screen in the meeting, keep media volume up and the meeting mic open. The board itself is not streamed from inside Lawh — share your screen from the meeting.'
      : 'عشان الطلبة يسمعوا صوت فيديو بتشغّله: فعّل «مشاركة الصوت / Share audio» قبل بدء مشاركة الشاشة في الاجتماع، وعلّي صوت الميديا وسيب مايك الاجتماع مفتوح. السبورة نفسها لا تُبث من داخل لوح — شارك شاشتك من الاجتماع.') + '</p>' +
    '<input type="text" id="liveUrl" dir="ltr" readonly value="' + url + '">' +
    '<div class="row"><button data-copy>' + (english ? 'Copy link' : 'نسخ الرابط') + '</button>' +
    '<button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button class="primary" data-open>' + (english ? 'Open class' : 'افتح الحصة') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-copy]').onclick = () => {
    navigator.clipboard.writeText(url).then(() => toast(english ? 'Link copied' : 'اتنسخ الرابط'));
  };
  box.querySelector('[data-open]').onclick = () => {
    closeModal();
    if (native) native.openLive(url); else window.open(url, '_blank');
  };
}
function uiSizeDialog() {
  const cur = Math.round((parseFloat(localStorage.getItem('lawh-ui-zoom') || '1')) * 100);
  listDialog(english ? 'Interface size' : 'حجم الواجهة والأيقونات',
    L.UI_ZOOMS.map(p => [p + '%' + (p === 100 ? (english ? ' (default)' : ' (الافتراضي)') : '') + (p === cur ? ' ✓' : ''),
      () => setUiZoom(p / 100)]));
}
function setUiZoom(factor) {
  localStorage.setItem('lawh-ui-zoom', String(factor));
  if (native && native.setUiZoom) native.setUiZoom(factor);
  else document.body.style.zoom = factor;
  setTimeout(resize, 60);
  toast((english ? 'Interface size ' : 'حجم الواجهة ') + Math.round(factor * 100) + '%');
}
function toggleLanguage() {
  english = !english;
  localStorage.setItem('lawh-lang', english ? 'en' : 'ar');
  applyLang();
  toast(english ? 'Language: English' : 'اللغة: العربية');
}
function showAbout() {
  const msg = english
    ? 'Lawh for Windows 4.5 — offline lesson board. No internet, no account, no tracking; only the optional live class connects when you press it.<br><br>' +
      'Developer: Accountant Hamed El-Shenawy. This program is ongoing charity for the soul of his father Ahmed Al-Manzalawi — may God have mercy on him.<br><br>' +
      'Quran text: bundled offline (114 surahs). Verify against a trusted mushaf; source and checksum are documented in LICENSES.txt in the source package.<br>' +
      'Font: Amiri Quran (SIL OFL 1.1). Icons: Material Symbols (Apache 2.0).'
    : 'لوح للكمبيوتر 4.5 — سبورة دروس تعمل دون إنترنت، دون حساب، دون تتبع؛ والحصة المباشرة الاختيارية فقط تتصل عند ضغطها. الجديد في 4.5: مختبرات «سبورة سفير العلم» العشر من زر الإدراج.<br><br>' +
      'المطوّر: محاسب حامد الشناوي<br>هذا البرنامج رحمة وصدقة جارية على روح والده أحمد المنزلاوي — رحمه الله وغفر له.<br><br>' +
      'نص القرآن مضمّن دون إنترنت (114 سورة) — راجعه على مصحف موثوق، ومصدره وبصمته موثقان في ملف LICENSES.txt مع السورس.<br>' +
      'الخط: Amiri Quran (رخصة SIL OFL 1.1). الأيقونات: Material Symbols (Apache 2.0).';
  const box = modal('<h2>' + tr('حول لوح والتراخيص') + '</h2><p>' + msg + '</p>' +
    '<div class="row"><button class="primary" data-ok>' + tr('تمام') + '</button></div>');
  box.querySelector('[data-ok]').onclick = closeModal;
}
function exitApp() {
  if (!dirty) { window.close(); return; }
  const box = modal('<h2>' + tr('تقفل لوح؟') + '</h2><p>' + tr('فيه تعديلات لسه ما اتحفظتش في درس.') + '</p>' +
    '<div class="row"><button data-cancel>' + tr('إلغاء') + '</button>' +
    '<button data-skip>' + tr('اقفل من غير حفظ') + '</button>' +
    '<button class="primary" data-save>' + tr('احفظ واقفل') + '</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-skip]').onclick = () => window.close();
  box.querySelector('[data-save]').onclick = () => { closeModal(); saveLessonDialog(); };
}

// ---------- تهيئة ----------
$('#btnUndo').onclick = undo;
$('#btnRedo').onclick = redo;
$('#btnSave').onclick = saveLessonDialog;
$('#btnExit').onclick = exitApp;
$('#btnPrevPage').onclick = () => gotoPage(pageIdx - 1);
$('#btnNextPage').onclick = () => gotoPage(pageIdx + 1);
document.addEventListener('keydown', e => {
  if (e.target.matches('input,textarea,select')) return;
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'z') { e.preventDefault(); e.shiftKey ? redo() : undo(); }
  else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') { e.preventDefault(); saveLessonDialog(); }
  else if ((e.ctrlKey || e.metaKey) && (e.key === '+' || e.key === '=')) { e.preventDefault(); setUiZoom(Math.min(2, parseFloat(localStorage.getItem('lawh-ui-zoom') || '1') * 1.1)); }
  else if ((e.ctrlKey || e.metaKey) && e.key === '-') { e.preventDefault(); setUiZoom(Math.max(0.5, parseFloat(localStorage.getItem('lawh-ui-zoom') || '1') / 1.1)); }
  else if ((e.ctrlKey || e.metaKey) && e.key === '0') { e.preventDefault(); setUiZoom(1); }
  else if (e.key === 'Delete' && selected) $('#selDelete').click();
  else if (e.key === 'Escape') { closeSheet(); closeModal(); select(null); }
  else if (e.key === 'PageDown') gotoPage(pageIdx + 1);
  else if (e.key === 'PageUp') gotoPage(pageIdx - 1);
});
window.addEventListener('beforeunload', () => autosaveDraft());
(function init() {
  buildDock(); buildRail(); buildPalette();
  const zoom = parseFloat(localStorage.getItem('lawh-ui-zoom') || '1');
  if (native && native.setUiZoom) native.setUiZoom(zoom);
  else if (zoom !== 1) document.body.style.zoom = zoom;
  // استرجاع مسودة غير محفوظة
  const draft = localStorage.getItem('lawh-draft');
  if (draft) {
    try {
      const restored = L.parseLesson(draft);
      const hasContent = restored.pages.some(p => p.elements.length);
      if (hasContent) {
        confirmDialog(tr('لقيت درس غير محفوظ'), restored.name, tr('استرجع'), () => {
          lesson = restored; pageIdx = 0; dirty = true;
          syncTitle(); draw(); positionVideos();
          toast(tr('اتسترجع الدرس'));
        });
      }
    } catch (e) { /* مسودة تالفة تُتجاهل */ }
  }
  applyLang();
  resize();
  updateBadges();
})();
window.LawhApp = { lesson: () => lesson, pageIdx: () => pageIdx, els, gotoPage, draw };
