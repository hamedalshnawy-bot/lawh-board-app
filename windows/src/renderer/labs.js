'use strict';
/* لوح 4.5 — مختبرات «سبورة سفير العلم» العشر.
   كل أداة تولّد بطاقة عنصر (type:'lab') على السبورة: تتحرك وتتكبر
   وتتحذف وتتحفظ مع الدرس وحزمة .lawhz زي أي عنصر. أوفلاين بالكامل؛
   روابط المحاكاة لا تفتح إلا بضغط المعلم صراحة. */
const LAB_ACCENTS = {
  arabic: '#0e7c86', worksheet: '#b45309', science: '#0284c7', flip: '#9333ea',
  template: '#16a34a', geometry: '#e11d48', mathvisual: '#f97316', quiz: '#db2777',
  slide: '#0a2a5e', pages: '#334155'
};
const LABS = [
  ['🔤', 'مختبر العربية', () => arabicLabDialog()],
  ['📄', 'أوراق عمل A4', () => worksheetDialog()],
  ['🧪', 'مختبر العلوم', () => scienceLabDialog()],
  ['🃏', 'بطاقات أسئلة', () => flipCardDialog()],
  ['🗂️', 'قوالب دراسات ومهارات', () => templateLabDialog()],
  ['📐', 'هندسة ودوال', () => geometryLabDialog()],
  ['🔢', 'رياضيات بصرية', () => mathVisualDialog()],
  ['🏆', 'اختبار تفاعلي', () => quizLabDialog()],
  ['🎞️', 'خطة حصة كعرض', () => planSlidesDialog()],
  ['📑', 'الصفحات والمحاكاة', () => pagesManagerDialog()]
];
function esc(s) {
  return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;')
    .replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}
function addLabCard(kind, title, lines, data, opts) {
  opts = opts || {};
  pushUndo();
  const c = boardCenter();
  const w = opts.w || 580, h = opts.h || 400;
  const off = (els().filter(e => e.type === 'lab').length % 5) * 34;
  const el = { type: 'lab', kind, title, lines: lines || [], data: data || {},
    accent: LAB_ACCENTS[kind] || '#0e7c86',
    x: c.x - w / 2 + off, y: c.y - h / 2 + off, w, h };
  els().push(el); select(el); markDirty(); draw();
  toast('اتحطت على السبورة — اسحبها لتحريكها، ومن الأركان لتكبيرها');
  return el;
}

// ---------- رسم بطاقة المختبر على السبورة ----------
function labWrap(c, text, maxW) {
  const out = [];
  String(text).split('\n').forEach(par => {
    const words = par.split(/\s+/).filter(Boolean);
    if (!words.length) { out.push(''); return; }
    let line = words[0];
    for (let i = 1; i < words.length; i++) {
      if (c.measureText(line + ' ' + words[i]).width <= maxW) line += ' ' + words[i];
      else { out.push(line); line = words[i]; }
    }
    out.push(line);
  });
  return out;
}
function drawLabCard(c, el) {
  const { x, y, w, h } = el, accent = el.accent || '#0e7c86';
  c.save();
  c.shadowColor = 'rgba(2,6,23,0.25)'; c.shadowBlur = 14; c.shadowOffsetY = 5;
  c.fillStyle = '#ffffff'; c.beginPath(); c.roundRect(x, y, w, h, 22); c.fill();
  c.shadowColor = 'transparent';
  c.strokeStyle = accent; c.lineWidth = 3; c.beginPath(); c.roundRect(x, y, w, h, 22); c.stroke();
  // شريط العنوان
  c.fillStyle = accent; c.beginPath(); c.roundRect(x, y, w, 56, [22, 22, 0, 0]); c.fill();
  c.fillStyle = '#fff'; c.font = '800 25px "Segoe UI",Tahoma,sans-serif';
  c.textAlign = 'right'; c.textBaseline = 'middle'; c.direction = 'rtl';
  c.fillText(el.title || 'مختبر', x + w - 22, y + 29, w - 44);
  const d = el.data || {};
  if (el.kind === 'flip') {
    c.fillStyle = '#14213d'; c.textAlign = 'center';
    c.font = '700 20px "Segoe UI",Tahoma,sans-serif'; c.fillStyle = accent;
    c.fillText(el.flipped ? 'الإجابة' : 'السؤال' + (d.subject ? ' — ' + d.subject : ''), x + w / 2, y + 92);
    c.fillStyle = '#14213d'; c.font = '800 40px "Segoe UI",Tahoma,sans-serif';
    const lines = labWrap(c, el.flipped ? (d.back || '') : (d.front || ''), w - 70);
    lines.slice(0, 5).forEach((l, i) => c.fillText(l, x + w / 2, y + 150 + i * 52));
    c.font = '600 18px "Segoe UI",Tahoma,sans-serif'; c.fillStyle = '#64748b';
    c.fillText('👆 اضغط على البطاقة لقلبها', x + w / 2, y + h - 30);
    c.restore(); return;
  }
  let cursorY = y + 88;
  const visualH = d.visual ? Math.min(190, h * 0.42) : 0;
  if (d.big) {
    c.fillStyle = '#14213d'; c.textAlign = 'center'; c.textBaseline = 'middle';
    c.font = '64px "Amiri Quran",serif';
    c.fillText(d.big, x + w / 2, cursorY + 30, w - 60);
    cursorY += 78;
  }
  if (d.chips && d.chips.length) {
    c.font = '700 30px "Amiri Quran",serif'; c.textAlign = 'center'; c.textBaseline = 'middle';
    const widths = d.chips.map(s => Math.max(64, c.measureText(s).width + 34));
    const total = widths.reduce((a, b) => a + b + 10, -10);
    let cx = x + w / 2 + total / 2;
    d.chips.forEach((s, i) => {
      cx -= widths[i];
      c.fillStyle = '#ecfeff'; c.strokeStyle = accent; c.lineWidth = 2;
      c.beginPath(); c.roundRect(cx, cursorY, widths[i], 52, 14); c.fill(); c.stroke();
      c.fillStyle = '#14213d'; c.fillText(s, cx + widths[i] / 2, cursorY + 28);
      cx -= 10;
    });
    cursorY += 68;
  }
  c.fillStyle = '#1e293b'; c.font = '600 22px "Segoe UI",Tahoma,sans-serif';
  c.textAlign = 'right'; c.textBaseline = 'middle'; c.direction = 'rtl';
  const maxLines = Math.max(1, Math.floor((y + h - visualH - 18 - cursorY) / 34));
  let drawn = 0;
  for (const raw of (el.lines || [])) {
    for (const l of labWrap(c, raw, w - 48)) {
      if (drawn >= maxLines) break;
      c.fillText(l, x + w - 24, cursorY + 14, w - 48);
      cursorY += 34; drawn++;
    }
    if (drawn >= maxLines) break;
  }
  if (d.visual) drawLabVisual(c, el, x + 24, y + h - visualH - 14, w - 48, visualH);
  if (el.kind === 'quiz' && d.score) {
    c.fillStyle = accent; c.beginPath(); c.roundRect(x + 18, y + 66, 150, 40, 20); c.fill();
    c.fillStyle = '#fff'; c.font = '800 20px "Segoe UI",Tahoma,sans-serif'; c.textAlign = 'center';
    c.fillText('النتيجة: ' + d.score.percent + '%', x + 93, y + 87);
  }
  c.restore();
}
function drawLabVisual(c, el, x, y, w, h) {
  const d = el.data || {}, accent = el.accent || '#0e7c86';
  c.save();
  c.strokeStyle = '#cbd5e1'; c.lineWidth = 2;
  c.beginPath(); c.roundRect(x, y, w, h, 14); c.stroke();
  c.direction = 'ltr';
  if (d.visual === 'circuit') {
    const cy = y + h / 2, x0 = x + 60, x1 = x + w - 60;
    c.strokeStyle = '#334155'; c.lineWidth = 4; c.beginPath();
    c.moveTo(x0, cy); c.lineTo(x0 + 70, cy);
    // مقاومة متعرجة
    let rx = x0 + 70;
    for (let i = 0; i < 6; i++) { c.lineTo(rx + 12, cy + (i % 2 ? 16 : -16)); rx += 24; }
    c.lineTo(x1 - 90, cy); c.stroke();
    // بطارية
    c.beginPath(); c.moveTo(x0, cy - 26); c.lineTo(x0, cy + 26);
    c.moveTo(x0 - 16, cy - 14); c.lineTo(x0 - 16, cy + 14); c.stroke();
    // مصباح
    c.fillStyle = '#fde68a'; c.beginPath(); c.arc(x1 - 45, cy, 30, 0, 7); c.fill();
    c.strokeStyle = '#b45309'; c.stroke();
    c.font = '30px sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle';
    c.fillText('💡', x1 - 45, cy + 2);
    c.fillStyle = '#14213d'; c.font = '700 19px "Segoe UI",Tahoma,sans-serif'; c.direction = 'rtl';
    c.fillText('V = I × R', x + w / 2, y + h - 24);
  } else if (d.visual === 'tank') {
    const tw = Math.min(300, w * 0.55), tx = x + (w - tw) / 2, ty = y + 16, th = h - 40;
    c.fillStyle = '#bae6fd'; c.fillRect(tx, ty + th * 0.3, tw, th * 0.7);
    c.strokeStyle = '#0284c7'; c.lineWidth = 3; c.strokeRect(tx, ty, tw, th);
    const sub = (d.submergedPercent || 0) / 100;
    const bw = 110, bh = 64;
    const by = d.floats ? ty + th * 0.3 - bh * (1 - sub) : ty + th - bh - 6;
    c.fillStyle = '#f59e0b'; c.strokeStyle = '#92400e';
    c.beginPath(); c.roundRect(tx + tw / 2 - bw / 2, by, bw, bh, 10); c.fill(); c.stroke();
    c.fillStyle = '#14213d'; c.font = '700 18px "Segoe UI",Tahoma,sans-serif';
    c.textAlign = 'center'; c.direction = 'rtl';
    c.fillText(d.verdict + ' — مغمور ' + (d.submergedPercent || 0) + '%', x + w / 2, y + h - 12);
  } else if (d.visual === 'thermo') {
    const bx = x + w / 2 - 14, by = y + 14, bh = h - 44;
    const frac = Math.max(0, Math.min(1, ((d.temp || 0) + 20) / 140));
    c.strokeStyle = '#334155'; c.lineWidth = 3;
    c.beginPath(); c.roundRect(bx, by, 28, bh, 14); c.stroke();
    c.fillStyle = (d.temp || 0) < 0 ? '#38bdf8' : (d.temp || 0) >= 100 ? '#ef4444' : '#f97316';
    c.beginPath(); c.roundRect(bx + 4, by + bh * (1 - frac), 20, bh * frac - 2, 10); c.fill();
    c.font = '44px sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle';
    c.fillText(d.icon || '💧', x + w / 2 - 90, y + h / 2);
    c.fillStyle = '#14213d'; c.font = '800 26px "Segoe UI",Tahoma,sans-serif'; c.direction = 'rtl';
    c.fillText((d.temp || 0) + '°م — ' + (d.state || ''), x + w / 2 + 80, y + h / 2);
  } else if (d.visual === 'graph' && d.points) {
    const pad = 34, gx = x + pad, gy = y + 12, gw = w - pad * 2, gh = h - 40;
    const xs = d.points.map(p => p.x), ys = d.points.map(p => p.y);
    const xMin = Math.min(...xs), xMax = Math.max(...xs);
    let yMin = Math.min(0, ...ys), yMax = Math.max(0, ...ys);
    if (yMax - yMin < 1) { yMax += 1; yMin -= 1; }
    const X = v => gx + (v - xMin) / (xMax - xMin) * gw;
    const Y = v => gy + gh - (v - yMin) / (yMax - yMin) * gh;
    c.strokeStyle = '#e2e8f0'; c.lineWidth = 1;
    for (let i = 0; i <= 4; i++) {
      c.beginPath(); c.moveTo(gx, gy + gh * i / 4); c.lineTo(gx + gw, gy + gh * i / 4); c.stroke();
      c.beginPath(); c.moveTo(gx + gw * i / 4, gy); c.lineTo(gx + gw * i / 4, gy + gh); c.stroke();
    }
    c.strokeStyle = '#64748b'; c.lineWidth = 2;
    c.beginPath(); c.moveTo(gx, Y(0)); c.lineTo(gx + gw, Y(0));
    c.moveTo(X(0), gy); c.lineTo(X(0), gy + gh); c.stroke();
    c.strokeStyle = accent; c.lineWidth = 4; c.lineJoin = 'round'; c.beginPath();
    d.points.forEach((p, i) => i ? c.lineTo(X(p.x), Y(p.y)) : c.moveTo(X(p.x), Y(p.y)));
    c.stroke();
    if (d.vertex) {
      c.fillStyle = '#e11d48'; c.beginPath(); c.arc(X(d.vertex.x), Y(d.vertex.y), 6, 0, 7); c.fill();
    }
  } else if (d.visual === 'shape') {
    const cx = x + w / 2, cy = y + h / 2 - 8, s = Math.min(w, h) * 0.62;
    c.strokeStyle = accent; c.fillStyle = accent + '33'; c.lineWidth = 4;
    c.beginPath();
    if (d.shape === 'circle') c.arc(cx, cy, s / 2, 0, 7);
    else if (d.shape === 'triangle') { c.moveTo(cx, cy - s / 2); c.lineTo(cx + s / 2, cy + s / 2); c.lineTo(cx - s / 2, cy + s / 2); c.closePath(); }
    else c.rect(cx - s * 0.7, cy - s / 2, s * 1.4, s);
    c.fill(); c.stroke();
    c.fillStyle = '#14213d'; c.font = '700 19px "Segoe UI",Tahoma,sans-serif';
    c.textAlign = 'center'; c.direction = 'rtl';
    c.fillText(d.dims || '', cx, y + h - 14);
  } else if (d.visual === 'fraction') {
    const den = Math.min(24, d.den || 1), num = Math.min(den, d.num || 0);
    const bw = (w - 40) / den, by = y + h / 2 - 34;
    for (let i = 0; i < den; i++) {
      c.fillStyle = i < num ? accent : '#e2e8f0';
      c.strokeStyle = '#fff'; c.lineWidth = 2;
      c.beginPath(); c.roundRect(x + 20 + i * bw, by, bw - 3, 68, 8); c.fill(); c.stroke();
    }
    c.fillStyle = '#14213d'; c.font = '800 24px "Segoe UI",Tahoma,sans-serif'; c.textAlign = 'center';
    c.fillText(d.num + ' / ' + d.den, x + w / 2, by + 100 > y + h ? y + h - 16 : by + 100);
  } else if (d.visual === 'placevalue' && d.digits) {
    const cols = d.digits, cw = Math.min(120, (w - 40) / cols.length);
    const startX = x + w / 2 + cw * cols.length / 2;
    cols.forEach((dg, i) => {
      const cx = startX - cw * (i + 1);
      for (let k = 0; k < dg.digit; k++) {
        c.fillStyle = accent; c.globalAlpha = 0.35 + 0.65 * (k + 1) / 9;
        c.beginPath(); c.roundRect(cx + cw / 2 - 13, y + h - 52 - k * 13, 26, 10, 3); c.fill();
      }
      c.globalAlpha = 1; c.fillStyle = '#14213d';
      c.font = '800 24px "Segoe UI",Tahoma,sans-serif'; c.textAlign = 'center';
      c.fillText(String(dg.digit), cx + cw / 2, y + 26);
      c.font = '600 15px "Segoe UI",Tahoma,sans-serif';
      c.fillText(dg.place, cx + cw / 2, y + h - 18);
    });
  } else if (d.visual === 'multgrid') {
    const a = Math.min(12, d.a || 1), b = Math.min(12, d.b || 1);
    const cell = Math.min((w - 60) / b, (h - 30) / a, 30);
    const gx = x + (w - cell * b) / 2, gy = y + (h - cell * a) / 2;
    for (let r = 0; r < a; r++) for (let col = 0; col < b; col++) {
      c.fillStyle = (r + col) % 2 ? accent + '55' : accent + 'aa';
      c.strokeStyle = '#fff'; c.lineWidth = 1.5;
      c.beginPath(); c.roundRect(gx + col * cell + 1, gy + r * cell + 1, cell - 2, cell - 2, 4); c.fill(); c.stroke();
    }
  } else if (d.visual === 'worksheet') {
    c.strokeStyle = '#94a3b8'; c.lineWidth = 2; c.setLineDash([2, 7]);
    const rows = Math.min(5, d.rows || 4);
    for (let i = 0; i < rows; i++) {
      const ly = y + 30 + i * ((h - 44) / Math.max(1, rows - 1 || 1));
      c.beginPath(); c.moveTo(x + 26, ly); c.lineTo(x + w - 26, ly); c.stroke();
    }
    c.setLineDash([]);
  }
  c.restore();
}
function labTap(el) {
  if (el.kind === 'flip') {
    el.flipped = !el.flipped; playSound('ding'); markDirty(); draw();
  } else if (el.kind === 'quiz') {
    quizAnswerDialog(el);
  }
}
function labEditDialog(el) {
  const d = el.data || {};
  const box = modal('<h2>تعديل البطاقة</h2><label>العنوان</label>' +
    '<input type="text" id="labTitle" value="' + esc(el.title) + '">' +
    (el.kind === 'flip'
      ? '<label>السؤال (الوجه)</label><textarea id="labFront" rows="2">' + esc(d.front) + '</textarea>' +
        '<label>الإجابة (الظهر)</label><textarea id="labBack" rows="2">' + esc(d.back) + '</textarea>'
      : '<label>نص البطاقة (سطر لكل نقطة)</label><textarea id="labLines" rows="7">' +
        esc((el.lines || []).join('\n')) + '</textarea>') +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>حفظ</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    pushUndo();
    el.title = box.querySelector('#labTitle').value.trim() || el.title;
    if (el.kind === 'flip') {
      d.front = box.querySelector('#labFront').value.trim();
      d.back = box.querySelector('#labBack').value.trim();
    } else {
      el.lines = box.querySelector('#labLines').value.split('\n').filter(s => s.trim());
    }
    closeModal(); markDirty(); draw();
  };
}

// ---------- 1) مختبر العربية ----------
function arabicLabDialog() {
  const box = modal('<h2>🔤 مختبر العربية</h2>' +
    '<label>النوع</label><select id="arMode">' +
    '<option value="letter">حرف بالتشكيل والمدود</option>' +
    '<option value="word">كلمة بالمقاطع الصوتية</option>' +
    '<option value="words">كلمات متعددة (كلمة في كل سطر)</option></select>' +
    '<label>الحرف أو الكلمة (بالتشكيل إن أمكن)</label>' +
    '<input type="text" id="arText" value="ب">' +
    '<div class="labPreview" id="arPrev"></div>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>حط على السبورة</button></div>');
  const prev = () => {
    const mode = box.querySelector('#arMode').value;
    const text = box.querySelector('#arText').value.trim();
    let html = '';
    if (mode === 'letter') {
      const c = L.arabicLetterCard(text);
      html = c.forms.map(f => f.label + ': <b>' + esc(f.text) + '</b>').join(' &nbsp; ') +
        '<br>' + c.madd.map(f => f.label + ': <b>' + esc(f.text) + '</b>').join(' &nbsp; ');
    } else if (mode === 'word') {
      html = 'المقاطع: <b>' + L.arabicSyllables(text).map(esc).join(' ـ ') + '</b>';
    } else {
      html = text.split('\n').filter(Boolean).map(w =>
        esc(w) + ' ← ' + L.arabicSyllables(w).map(esc).join(' ـ ')).join('<br>');
    }
    box.querySelector('#arPrev').innerHTML = html || 'اكتب حرفًا أو كلمة';
  };
  box.querySelector('#arMode').onchange = prev;
  box.querySelector('#arText').oninput = prev;
  prev();
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const mode = box.querySelector('#arMode').value;
    const text = box.querySelector('#arText').value.trim();
    if (!text) { toast('اكتب حرفًا أو كلمة الأول'); return; }
    closeModal();
    if (mode === 'letter') {
      const c = L.arabicLetterCard(text);
      addLabCard('arabic', 'حرف «' + c.letter + '» بالتشكيل والمدود',
        ['التشكيل: ' + c.forms.map(f => f.text + ' (' + f.label + ')').join('   ')],
        { big: c.letter, chips: c.madd.map(m => m.text) }, { h: 420 });
    } else if (mode === 'word') {
      const syll = L.arabicSyllables(text);
      addLabCard('arabic', 'مقاطع كلمة «' + text + '»',
        ['عدد المقاطع: ' + syll.length, 'اقرأ كل مقطع لوحده ثم الكلمة كاملة'],
        { big: text, chips: syll }, { h: 420 });
    } else {
      const words = text.split('\n').map(s => s.trim()).filter(Boolean);
      addLabCard('arabic', 'بطاقات كلمات بالمقاطع',
        words.map(w => w + ' ← ' + L.arabicSyllables(w).join(' ـ ')), {}, { h: 440 });
    }
  };
}

// ---------- 2) أوراق عمل A4 ----------
const WORKSHEET_KINDS = { copy: 'نسخ', dictation: 'إملاء', discriminate: 'تمييز', reading: 'فهم قرائي' };
function worksheetDialog() {
  const box = modal('<h2>📄 أوراق عمل A4</h2>' +
    '<label>النوع</label><select id="wsKind">' +
    Object.keys(WORKSHEET_KINDS).map(k => '<option value="' + k + '">' + WORKSHEET_KINDS[k] + '</option>').join('') +
    '</select><label>عنوان الورقة</label><input type="text" id="wsTitle" value="ورقة عمل — اللغة العربية">' +
    '<label id="wsHint">اكتب النص (سطر لكل تمرين)</label>' +
    '<textarea id="wsText" rows="6">كَتَبَ التِّلْمِيذُ الدَّرْسَ\nقَرَأَتْ سَلْمَى الْقِصَّةَ</textarea>' +
    '<p class="labNote">التمييز: اكتب «الحرف | كلمات مفصولة بمسافات» في كل سطر. الفهم القرائي: أول سطر الفقرة وبعده الأسئلة.</p>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button data-png>حفظ PNG للطباعة A4</button>' +
    '<button class="primary" data-ok>أدرج على السبورة</button></div>');
  const build = () => {
    const kind = box.querySelector('#wsKind').value;
    const title = box.querySelector('#wsTitle').value.trim() || 'ورقة عمل';
    const items = L.worksheetLines(kind, box.querySelector('#wsText').value);
    return { kind, title, items };
  };
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-png]').onclick = async () => {
    const ws = build(); closeModal();
    const url = renderWorksheetPng(ws);
    if (native && native.exportPng) {
      const r = await native.exportPng(url, ws.title);
      if (r.ok) toast('اتحفظت ورقة العمل PNG جاهزة للطباعة');
    } else downloadBlob(dataUrlBlob(url), ws.title + '.png');
  };
  box.querySelector('[data-ok]').onclick = () => {
    const ws = build(); closeModal();
    const lines = ws.items.map(it => it.choices ? it.prompt + '  ←  ' + it.choices.join('   ') : it.prompt);
    addLabCard('worksheet', '📄 ' + ws.title + ' (' + WORKSHEET_KINDS[ws.kind] + ')',
      lines, { visual: 'worksheet', rows: 4, worksheet: ws }, { w: 540, h: 640 });
  };
}
function renderWorksheetPng(ws) {
  const c = document.createElement('canvas'); c.width = 1240; c.height = 1754; // A4 @150dpi
  const g = c.getContext('2d');
  g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height);
  g.strokeStyle = '#0e7c86'; g.lineWidth = 6; g.strokeRect(36, 36, c.width - 72, c.height - 72);
  g.direction = 'rtl'; g.textAlign = 'right'; g.textBaseline = 'middle';
  g.fillStyle = '#0a2a5e'; g.font = '800 52px "Segoe UI",Tahoma,sans-serif';
  g.fillText(ws.title, c.width - 90, 120, c.width - 180);
  g.font = '600 32px "Segoe UI",Tahoma,sans-serif'; g.fillStyle = '#334155';
  g.fillText('الاسم: ..............................     التاريخ: ..................     النوع: ' +
    WORKSHEET_KINDS[ws.kind], c.width - 90, 195, c.width - 180);
  let y = 300;
  ws.items.forEach((it, i) => {
    g.fillStyle = '#14213d'; g.font = '700 40px "Segoe UI",Tahoma,sans-serif';
    labWrap(g, (i + 1) + '. ' + it.prompt, c.width - 200).forEach(l => {
      g.fillText(l, c.width - 100, y, c.width - 200); y += 58;
    });
    if (it.choices) {
      g.font = '800 48px "Amiri Quran",serif';
      g.fillText(it.choices.join('      '), c.width - 140, y + 10, c.width - 280);
      y += 90;
    }
    for (let p = 0; p < (it.practice || 0); p++) {
      y += 64;
      g.strokeStyle = '#94a3b8'; g.lineWidth = 3; g.setLineDash([3, 10]);
      g.beginPath(); g.moveTo(110, y); g.lineTo(c.width - 110, y); g.stroke(); g.setLineDash([]);
      y += 26;
    }
    y += 54;
  });
  g.fillStyle = '#64748b'; g.font = '600 26px "Segoe UI",Tahoma,sans-serif'; g.textAlign = 'center';
  g.fillText('لوح — سبورة الدروس • محاسب حامد الشناوي • رحمة وصدقة على روح والده أحمد المنزلاوي',
    c.width / 2, c.height - 80, c.width - 160);
  return c.toDataURL('image/png');
}

// ---------- 3) مختبر العلوم ----------
function scienceLabDialog() {
  const box = modal('<h2>🧪 مختبر العلوم التفاعلي</h2>' +
    '<label>التجربة</label><select id="scMode">' +
    '<option value="ohm">قانون أوم (V = I × R)</option>' +
    '<option value="buoyancy">الطفو والغوص</option>' +
    '<option value="states">حالات المادة</option></select>' +
    '<div id="scFields"></div><div class="labPreview" id="scPrev"></div>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>أدرج الرسم والنتيجة</button></div>');
  const fields = {
    ohm: '<label>الجهد V (فولت) — سيب خانة واحدة فاضية لحسابها</label><input type="number" id="scV" value="12">' +
      '<label>التيار I (أمبير)</label><input type="number" id="scI" placeholder="؟">' +
      '<label>المقاومة R (أوم)</label><input type="number" id="scR" value="4">',
    buoyancy: '<label>كثافة الجسم (جم/سم³)</label><input type="number" step="0.1" id="scOd" value="0.6">' +
      '<label>كثافة السائل (الماء = 1)</label><input type="number" step="0.1" id="scFd" value="1">',
    states: '<label>درجة الحرارة (°م) — للماء: تجمد 0 وغليان 100</label>' +
      '<input type="number" id="scT" value="25">'
  };
  const val = id => { const e = box.querySelector(id); return e && e.value !== '' ? +e.value : null; };
  const compute = () => {
    const mode = box.querySelector('#scMode').value;
    if (mode === 'ohm') {
      const r = L.ohmLaw(val('#scV'), val('#scI'), val('#scR'));
      return r && { title: 'قانون أوم', data: { visual: 'circuit' },
        lines: ['الجهد V = ' + r.v + ' فولت', 'التيار I = ' + r.i + ' أمبير',
          'المقاومة R = ' + r.r + ' أوم', 'القدرة P = V × I = ' + r.p + ' واط'] };
    }
    if (mode === 'buoyancy') {
      const od = val('#scOd'), fd = val('#scFd'), r = L.buoyancy(od, fd);
      return r && { title: 'الطفو والغوص',
        data: { visual: 'tank', floats: r.floats, submergedPercent: r.submergedPercent, verdict: r.verdict },
        lines: ['كثافة الجسم = ' + od + ' جم/سم³', 'كثافة السائل = ' + fd + ' جم/سم³',
          'النتيجة: الجسم ' + r.verdict + ' (الجزء المغمور ' + r.submergedPercent + '%)'] };
    }
    const t = val('#scT'), r = L.stateOfMatter(t);
    return r && { title: 'حالات المادة — الماء',
      data: { visual: 'thermo', temp: t, state: r.state, icon: r.icon },
      lines: ['درجة الحرارة = ' + t + '°م', 'الحالة: ' + r.icon + ' ' + r.state,
        'أقل من 0° صلبة • من 0° إلى 100° سائلة • 100° فأكثر غازية'] };
  };
  const refresh = () => {
    box.querySelector('#scFields').innerHTML = fields[box.querySelector('#scMode').value];
    box.querySelectorAll('#scFields input').forEach(inp => inp.oninput = refreshPrev);
    refreshPrev();
  };
  const refreshPrev = () => {
    const r = compute();
    box.querySelector('#scPrev').innerHTML = r ? r.lines.map(esc).join('<br>') : 'اكتب قيمتين على الأقل';
  };
  box.querySelector('#scMode').onchange = refresh;
  refresh();
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const r = compute();
    if (!r) { toast('اكتب قيمتين على الأقل عشان أحسب'); return; }
    closeModal();
    addLabCard('science', '🧪 ' + r.title, r.lines, r.data, { h: 460 });
  };
}

// ---------- 4) بطاقات أسئلة تنقلب ----------
function flipCardDialog() {
  const box = modal('<h2>🃏 بطاقة سؤال وإجابة</h2>' +
    '<label>المادة</label><input type="text" id="fcSubject" value="علوم">' +
    '<label>السؤال (وجه البطاقة)</label><textarea id="fcFront" rows="2">ما وحدة قياس التيار الكهربائي؟</textarea>' +
    '<label>الإجابة (ظهر البطاقة)</label><textarea id="fcBack" rows="2">الأمبير</textarea>' +
    '<p class="labNote">البطاقة تنقلب بالضغط عليها على السبورة، وتتحفظ مع الدرس.</p>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button data-again>أدرج واعمل واحدة تانية</button>' +
    '<button class="primary" data-ok>أدرج البطاقة</button></div>');
  const add = () => {
    const front = box.querySelector('#fcFront').value.trim();
    const back = box.querySelector('#fcBack').value.trim();
    if (!front || !back) { toast('اكتب السؤال والإجابة'); return false; }
    addLabCard('flip', '🃏 بطاقة أسئلة', [],
      { subject: box.querySelector('#fcSubject').value.trim(), front, back }, { w: 520, h: 340 });
    return true;
  };
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => { if (add()) closeModal(); };
  box.querySelector('[data-again]').onclick = () => {
    if (add()) { box.querySelector('#fcFront').value = ''; box.querySelector('#fcBack').value = '';
      box.querySelector('#fcFront').focus(); }
  };
}

// ---------- 5) قوالب دراسات ومهارات ----------
function templateLabDialog() {
  const cats = { social: 'دراسات اجتماعية', skills: 'مهارات حياتية' };
  const box = modal('<h2>🗂️ قوالب دراسات ومهارات</h2>' +
    '<label>المجال</label><select id="tpCat">' +
    Object.keys(cats).map(k => '<option value="' + k + '">' + cats[k] + '</option>').join('') + '</select>' +
    '<label>القالب</label><select id="tpKind"></select>' +
    '<label>عدّل النصوص براحتك (سطر لكل خانة: العنوان: النص)</label>' +
    '<textarea id="tpFields" rows="7"></textarea>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>أدرج القالب</button></div>');
  const fillKinds = () => {
    const cat = box.querySelector('#tpCat').value;
    box.querySelector('#tpKind').innerHTML = L.TEMPLATES[cat]
      .map((t, i) => '<option value="' + i + '">' + esc(t.name) + '</option>').join('');
    fillFields();
  };
  const fillFields = () => {
    const t = L.TEMPLATES[box.querySelector('#tpCat').value][+box.querySelector('#tpKind').value];
    box.querySelector('#tpFields').value = t.fields.map(f => f + ': ').join('\n');
  };
  box.querySelector('#tpCat').onchange = fillKinds;
  box.querySelector('#tpKind').onchange = fillFields;
  fillKinds();
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const cat = box.querySelector('#tpCat').value;
    const t = L.TEMPLATES[cat][+box.querySelector('#tpKind').value];
    const lines = box.querySelector('#tpFields').value.split('\n').map(s => s.trim()).filter(Boolean);
    closeModal();
    addLabCard('template', '🗂️ ' + t.name + ' — ' + cats[cat], lines, { category: cat }, { h: 440 });
  };
}

// ---------- 6) هندسة ودوال ----------
function geometryLabDialog() {
  const box = modal('<h2>📐 مختبر الهندسة والدوال</h2>' +
    '<label>النوع</label><select id="geoMode">' +
    '<option value="quadratic">دالة تربيعية: ص = أ س² + ب س + ج</option>' +
    '<option value="linear">دالة خطية: ص = م س + ج</option>' +
    '<option value="rect">مستطيل — مساحة ومحيط</option>' +
    '<option value="triangle">مثلث — مساحة</option>' +
    '<option value="circle">دائرة — مساحة ومحيط</option></select>' +
    '<div id="geoFields"></div><div class="labPreview" id="geoPrev"></div>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>أدرج الرسم</button></div>');
  const fields = {
    quadratic: '<label>أ</label><input type="number" step="any" id="gA" value="1">' +
      '<label>ب</label><input type="number" step="any" id="gB" value="-2">' +
      '<label>ج</label><input type="number" step="any" id="gC" value="-3">',
    linear: '<label>الميل م</label><input type="number" step="any" id="gA" value="2">' +
      '<label>الجزء المقطوع ج</label><input type="number" step="any" id="gB" value="1">',
    rect: '<label>الطول</label><input type="number" step="any" id="gA" value="8">' +
      '<label>العرض</label><input type="number" step="any" id="gB" value="5">',
    triangle: '<label>القاعدة</label><input type="number" step="any" id="gA" value="6">' +
      '<label>الارتفاع</label><input type="number" step="any" id="gB" value="4">',
    circle: '<label>نصف القطر نق</label><input type="number" step="any" id="gA" value="7">'
  };
  const val = id => { const e = box.querySelector(id); return e ? +e.value : 0; };
  const compute = () => {
    const mode = box.querySelector('#geoMode').value;
    if (mode === 'quadratic' || mode === 'linear') {
      const a = val('#gA'), b = val('#gB'), c = val('#gC');
      const info = L.functionPoints(mode, a, b, c);
      const lines = mode === 'quadratic'
        ? ['ص = ' + a + 'س² + ' + b + 'س + ' + c, 'المنحنى يفتح ' + (info.opens || '—'),
           info.vertex ? 'رأس المنحنى: (' + info.vertex.x + ' ، ' + info.vertex.y + ')' : '',
           'الجذور: ' + (info.roots && info.roots.length ? info.roots.join(' ، ') : 'لا جذور حقيقية')]
        : ['ص = ' + a + 'س + ' + b, 'الميل = ' + a + ' — الجزء المقطوع من ص = ' + b];
      return { title: mode === 'quadratic' ? 'دالة تربيعية' : 'دالة خطية',
        lines: lines.filter(Boolean),
        data: { visual: 'graph', points: info.points, vertex: info.vertex || null } };
    }
    const m = L.shapeMeasure(mode, val('#gA'), val('#gB'));
    if (!m) return null;
    const names = { rect: 'مستطيل', triangle: 'مثلث', circle: 'دائرة' };
    const dims = mode === 'circle' ? 'نق = ' + val('#gA')
      : (mode === 'rect' ? 'الطول ' + val('#gA') + ' × العرض ' + val('#gB')
        : 'القاعدة ' + val('#gA') + ' × الارتفاع ' + val('#gB'));
    return { title: names[mode], data: { visual: 'shape', shape: mode, dims },
      lines: [dims, m.areaLabel + ' = ' + m.area,
        m.perimeter != null ? m.perLabel + ' = ' + m.perimeter : ''].filter(Boolean) };
  };
  const refreshPrev = () => {
    const r = compute();
    box.querySelector('#geoPrev').innerHTML = r ? r.lines.map(esc).join('<br>') : 'اكتب أبعادًا صحيحة أكبر من صفر';
  };
  const refresh = () => {
    box.querySelector('#geoFields').innerHTML = fields[box.querySelector('#geoMode').value];
    box.querySelectorAll('#geoFields input').forEach(inp => inp.oninput = refreshPrev);
    refreshPrev();
  };
  box.querySelector('#geoMode').onchange = refresh;
  refresh();
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const r = compute();
    if (!r) { toast('اكتب أبعادًا صحيحة'); return; }
    closeModal();
    addLabCard('geometry', '📐 ' + r.title, r.lines, r.data, { h: 480 });
  };
}

// ---------- 7) رياضيات بصرية ----------
function mathVisualDialog() {
  const box = modal('<h2>🔢 رياضيات بصرية</h2>' +
    '<label>النوع</label><select id="mvMode">' +
    '<option value="place">القيمة المكانية</option>' +
    '<option value="fraction">الكسور</option>' +
    '<option value="mult">شبكة / نموذج الضرب</option></select>' +
    '<div id="mvFields"></div><div class="labPreview" id="mvPrev"></div>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>أدرج على السبورة</button></div>');
  const fields = {
    place: '<label>العدد</label><input type="number" id="mvA" value="345">',
    fraction: '<label>البسط</label><input type="number" id="mvA" value="3">' +
      '<label>المقام</label><input type="number" id="mvB" value="4">',
    mult: '<label>العدد الأول</label><input type="number" id="mvA" value="6">' +
      '<label>العدد الثاني</label><input type="number" id="mvB" value="4">'
  };
  const val = id => { const e = box.querySelector(id); return e ? +e.value : 0; };
  const compute = () => {
    const mode = box.querySelector('#mvMode').value;
    if (mode === 'place') {
      const n = Math.abs(Math.floor(val('#mvA'))), digits = L.placeValue(n);
      return { title: 'القيمة المكانية — ' + n,
        lines: [digits.map(d => d.digit + ' ' + d.place + ' = ' + d.value).join('  +  '),
          'الصورة الممتدة: ' + digits.map(d => d.value).join(' + ') + ' = ' + n],
        data: { visual: 'placevalue', digits } };
    }
    if (mode === 'fraction') {
      const f = L.fractionInfo(val('#mvA'), val('#mvB'));
      if (!f || f.den <= 0 || f.num < 0) return null;
      return { title: 'الكسر ' + f.num + '/' + f.den,
        lines: ['أبسط صورة: ' + f.simpleNum + '/' + f.simpleDen,
          'بالعشري: ' + f.decimal + ' — بالنسبة: ' + f.percent + '%',
          'المظلَّل ' + f.num + ' من ' + f.den + ' أجزاء متساوية'],
        data: { visual: 'fraction', num: f.num, den: f.den } };
    }
    const m = L.multiplicationModel(val('#mvA'), val('#mvB'));
    if (!m) return null;
    return { title: 'الضرب ' + m.a + ' × ' + m.b + ' = ' + m.product,
      lines: [m.a + ' صفوف × ' + m.b + ' أعمدة = ' + m.product + ' مربعًا',
        m.parts.length > 1 ? 'نموذج المساحة: ' + m.parts.map(p => p.a + '×' + p.b + '=' + p.product).join(' + ') : 'عدّ المربعات للتأكد'],
      data: { visual: 'multgrid', a: m.a, b: m.b } };
  };
  const refreshPrev = () => {
    const r = compute();
    box.querySelector('#mvPrev').innerHTML = r ? r.lines.map(esc).join('<br>') : 'اكتب أعدادًا صحيحة';
  };
  const refresh = () => {
    box.querySelector('#mvFields').innerHTML = fields[box.querySelector('#mvMode').value];
    box.querySelectorAll('#mvFields input').forEach(inp => inp.oninput = refreshPrev);
    refreshPrev();
  };
  box.querySelector('#mvMode').onchange = refresh;
  refresh();
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const r = compute();
    if (!r) { toast('اكتب أعدادًا صحيحة'); return; }
    closeModal();
    addLabCard('mathvisual', '🔢 ' + r.title, r.lines, r.data, { h: 460 });
  };
}

// ---------- 8) اختبار تفاعلي أوفلاين ----------
function quizLabDialog() {
  const box = modal('<h2>🏆 اختبار تفاعلي (أوفلاين — نتيجة فورية)</h2>' +
    '<label>النوع</label><select id="qzMode">' +
    '<option value="math">رياضيات تلقائي</option>' +
    '<option value="mcq">اختيار من متعدد (أي مادة)</option></select>' +
    '<div id="qzFields"></div>' +
    '<p class="labNote">بعد الإدراج اضغط على بطاقة الاختبار في السبورة للإجابة، والنتيجة تظهر فورًا وتتحفظ على البطاقة.</p>' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>أدرج الاختبار</button></div>');
  const fields = {
    math: '<label>عدد الأسئلة</label><input type="number" id="qzCount" value="5" min="1" max="20">' +
      '<label>المستوى</label><select id="qzLevel"><option value="easy">سهل</option>' +
      '<option value="medium">متوسط</option><option value="hard">صعب</option></select>' +
      '<label>العملية</label><select id="qzOp"><option value="mix">مختلط</option>' +
      '<option value="+">جمع</option><option value="-">طرح</option><option value="×">ضرب</option></select>',
    mcq: '<label>سؤال في كل سطر: السؤال | الإجابة الصح | اختيار خطأ | اختيار خطأ</label>' +
      '<textarea id="qzText" rows="5">عاصمة مصر؟ | القاهرة | باريس | لندن\nما لون السماء؟ | أزرق | أخضر | أحمر</textarea>'
  };
  const refresh = () => {
    box.querySelector('#qzFields').innerHTML = fields[box.querySelector('#qzMode').value];
  };
  box.querySelector('#qzMode').onchange = refresh;
  refresh();
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const mode = box.querySelector('#qzMode').value;
    let questions;
    if (mode === 'math') {
      questions = L.makeMathQuiz(+box.querySelector('#qzCount').value,
        box.querySelector('#qzLevel').value, box.querySelector('#qzOp').value);
    } else {
      questions = L.parseMcqLines(box.querySelector('#qzText').value).map(q => {
        const choices = q.choices.slice();
        for (let i = choices.length - 1; i > 0; i--) {
          const k = Math.floor(Math.random() * (i + 1));
          const t = choices[i]; choices[i] = choices[k]; choices[k] = t;
        }
        return { q: q.q, choices, answer: choices.indexOf(q.choices[0]) };
      });
    }
    if (!questions.length) { toast('مفيش أسئلة صحيحة — راجع الصيغة'); return; }
    closeModal();
    addLabCard('quiz', '🏆 اختبار تفاعلي — اضغط للإجابة',
      questions.map((q, i) => (i + 1) + '. ' + q.q),
      { questions, answers: [], score: null }, { h: 460 });
  };
}
function quizAnswerDialog(el) {
  const d = el.data || {};
  const questions = d.questions || [];
  if (!questions.length) { toast('بطاقة الاختبار فاضية'); return; }
  let idx = 0;
  const answers = [];
  const show = () => {
    const q = questions[idx];
    const box = modal('<h2>🏆 سؤال ' + (idx + 1) + ' من ' + questions.length + '</h2>' +
      '<p class="quizQ">' + esc(q.q) + '</p>' +
      q.choices.map((ch, i) => '<button class="listBtn quizChoice" data-i="' + i + '">' + esc(ch) + '</button>').join('') +
      '<div class="labPreview" id="qzFeed" hidden></div>' +
      '<div class="row"><button data-cancel>إلغاء الاختبار</button>' +
      '<button class="primary" data-next hidden>' + (idx === questions.length - 1 ? 'النتيجة' : 'السؤال اللي بعده') + '</button></div>');
    box.querySelector('[data-cancel]').onclick = closeModal;
    box.querySelectorAll('.quizChoice').forEach(b => b.onclick = () => {
      const pick = +b.dataset.i;
      answers[idx] = pick;
      const right = pick === q.answer;
      box.querySelectorAll('.quizChoice').forEach((x, i) => {
        x.disabled = true;
        if (i === q.answer) x.classList.add('quizRight');
        else if (i === pick) x.classList.add('quizWrong');
      });
      const feed = box.querySelector('#qzFeed');
      feed.hidden = false;
      feed.textContent = right ? '✅ إجابة صحيحة — أحسنت!' :
        '❌ مش صح — الإجابة الصحيحة: ' + q.choices[q.answer];
      playSound(right ? 'ding' : 'boing');
      box.querySelector('[data-next]').hidden = false;
    });
    box.querySelector('[data-next]').onclick = () => {
      idx++;
      if (idx < questions.length) { show(); return; }
      const score = L.gradeQuiz(questions, answers);
      pushUndo();
      d.answers = answers; d.score = score;
      el.lines = questions.map((q, i) =>
        (answers[i] === q.answer ? '✅ ' : '❌ ') + (i + 1) + '. ' + q.q +
        ' ← ' + q.choices[q.answer]);
      markDirty(); draw();
      const box2 = modal('<h2>🏆 النتيجة الفورية</h2>' +
        '<p class="quizQ">' + score.correct + ' من ' + score.total + ' — ' + score.percent + '%</p>' +
        '<p>' + (score.percent >= 85 ? 'ممتاز! 🌟' : score.percent >= 60 ? 'أحسنت، وكمل تدريب 💪' : 'حاول تاني، هتقدر 🌱') + '</p>' +
        '<div class="row"><button class="primary" data-ok>تمام</button></div>');
      box2.querySelector('[data-ok]').onclick = closeModal;
      if (score.percent >= 60) { playSound('confetti'); burst(toScreen(boardCenter()), 'stars'); }
    };
  };
  show();
}

// ---------- 9) خطة حصة → عرض خمس صفحات ----------
function planSlidesDialog() {
  const planLines = (lesson.plan || '').split('\n').filter(Boolean);
  const box = modal('<h2>🎞️ تحويل خطة الحصة لعرض بصري (٥ صفحات)</h2>' +
    '<p class="labNote">الصفحات الخمس تتضاف بعد صفحاتك الحالية من غير ما يتحذف أي حاجة موجودة.</p>' +
    '<label>عنوان الدرس</label><input type="text" id="plTitle" value="' + esc(lesson.name === 'درس جديد' ? '' : lesson.name) + '" placeholder="الكسور — النصف والربع">' +
    '<label>الأهداف</label><textarea id="plObj" rows="2" placeholder="في نهاية الدرس يقدر الطالب..."></textarea>' +
    '<label>التمهيد</label><textarea id="plWarm" rows="2" placeholder="سؤال أو صورة أو نشاط قصير"></textarea>' +
    '<label>الشرح (النقاط الأساسية)</label><textarea id="plExplain" rows="3">' + esc(planLines.join('\n')) + '</textarea>' +
    '<label>النشاط والتطبيق</label><textarea id="plAct" rows="2"></textarea>' +
    '<label>التقويم</label><textarea id="plAssess" rows="2"></textarea>' +
    '<label>الواجب</label><input type="text" id="plHw">' +
    '<div class="row"><button data-cancel>إلغاء</button>' +
    '<button class="primary" data-ok>أضف الصفحات الخمس</button></div>');
  box.querySelector('[data-cancel]').onclick = closeModal;
  box.querySelector('[data-ok]').onclick = () => {
    const slides = L.planToSlides({
      title: box.querySelector('#plTitle').value,
      objectives: box.querySelector('#plObj').value,
      warmup: box.querySelector('#plWarm').value,
      explain: box.querySelector('#plExplain').value,
      activity: box.querySelector('#plAct').value,
      assessment: box.querySelector('#plAssess').value,
      homework: box.querySelector('#plHw').value
    });
    closeModal();
    pushUndo();
    const firstNew = lesson.pages.length;
    slides.forEach((s, i) => {
      lesson.pages.push({ elements: [{ type: 'lab', kind: 'slide',
        title: s.icon + ' ' + s.title + '  (' + (i + 1) + '/5)',
        lines: s.body.split('\n'), data: {}, accent: LAB_ACCENTS.slide,
        x: 90, y: 60, w: 820, h: 500 }] });
    });
    pageIdx = firstNew; selected = null;
    markDirty(); syncTitle(); draw(); positionVideos();
    toast('اتضافت ٥ صفحات عرض بعد صفحاتك — موجوداتك زي ما هي');
  };
}

// ---------- 10) ترتيب الصفحات + لون خلفية حر + روابط محاكاة ----------
function pagesManagerDialog() {
  const rows = lesson.pages.map((p, i) =>
    '<div class="pageRow' + (i === pageIdx ? ' current' : '') + '">' +
    '<span>صفحة ' + (i + 1) + ' — ' + p.elements.length + ' عنصر' + (i === pageIdx ? ' (الحالية)' : '') + '</span>' +
    '<span class="pageBtns">' +
    '<button data-act="open" data-i="' + i + '" title="افتح">👁</button>' +
    '<button data-act="up" data-i="' + i + '" title="حرّك لفوق"' + (i === 0 ? ' disabled' : '') + '>⬆</button>' +
    '<button data-act="down" data-i="' + i + '" title="حرّك لتحت"' + (i === lesson.pages.length - 1 ? ' disabled' : '') + '>⬇</button>' +
    '<button data-act="dup" data-i="' + i + '" title="انسخ الصفحة">⧉</button>' +
    '<button data-act="del" data-i="' + i + '" title="احذف الصفحة"' + (lesson.pages.length <= 1 ? ' disabled' : '') + '>🗑</button>' +
    '</span></div>').join('');
  const box = modal('<h2>📑 الصفحات والمحاكاة</h2>' +
    '<p class="labNote">رتّب وانسخ واحذف الصفحات — والحفظ التلقائي شغال على كل تعديل. إطار التحديد ثابت حوالين العنصر وانت بتحركه أو تكبّره.</p>' +
    rows +
    '<label>لون خلفية السبورة (حر)</label>' +
    '<div class="bgRow"><input type="color" id="bgColor" value="' +
    (L.validHexColor(lesson.bgColor) ? lesson.bgColor : '#fdfefe') + '">' +
    '<button data-bg-apply>طبّق اللون</button><button data-bg-reset>اللون الافتراضي</button></div>' +
    '<div class="row"><button data-sim>🧪 روابط محاكاة داخل السبورة</button>' +
    '<button data-add>➕ صفحة جديدة</button>' +
    '<button class="primary" data-close>إغلاق</button></div>');
  box.querySelector('[data-close]').onclick = closeModal;
  box.querySelector('[data-add]').onclick = () => {
    pushUndo(); lesson.pages.splice(pageIdx + 1, 0, { elements: [] }); pageIdx++;
    selected = null; markDirty(); syncTitle(); draw(); positionVideos(); pagesManagerDialog();
  };
  box.querySelector('[data-sim]').onclick = simLinksDialog;
  box.querySelector('[data-bg-apply]').onclick = () => {
    pushUndo(); lesson.bgColor = box.querySelector('#bgColor').value;
    markDirty(); draw(); toast('اتغيّر لون خلفية السبورة');
  };
  box.querySelector('[data-bg-reset]').onclick = () => {
    pushUndo(); lesson.bgColor = ''; markDirty(); draw(); pagesManagerDialog();
  };
  box.querySelectorAll('[data-act]').forEach(b => b.onclick = () => {
    const i = +b.dataset.i, act = b.dataset.act;
    if (act === 'open') { closeModal(); gotoPage(i); return; }
    pushUndo();
    if (act === 'up') { lesson.pages = L.movePage(lesson.pages, i, i - 1); if (pageIdx === i) pageIdx = i - 1; else if (pageIdx === i - 1) pageIdx = i; }
    if (act === 'down') { lesson.pages = L.movePage(lesson.pages, i, i + 1); if (pageIdx === i) pageIdx = i + 1; else if (pageIdx === i + 1) pageIdx = i; }
    if (act === 'dup') { lesson.pages = L.duplicatePage(lesson.pages, i); }
    if (act === 'del') {
      lesson.pages = L.deletePage(lesson.pages, i);
      pageIdx = Math.min(pageIdx, lesson.pages.length - 1);
    }
    selected = null; markDirty(); syncTitle(); draw(); positionVideos();
    pagesManagerDialog();
  });
}
function simLinksDialog() {
  const custom = Array.isArray(lesson.simLinks) ? lesson.simLinks : [];
  const all = L.SIM_LINKS.concat(custom);
  const box = modal('<h2>🧪 روابط محاكاة داخل السبورة</h2>' +
    '<p class="labNote">روابط جاهزة ومحفوظة مع الدرس. البرنامج أوفلاين — الرابط لا يفتح إلا لما تضغط بنفسك «افتح» أو تضغط على الكارت في السبورة.</p>' +
    all.map((s, i) =>
      '<div class="pageRow"><span>' + esc(s.title) + '</span><span class="pageBtns">' +
      '<button data-insert="' + i + '">أدرج كارت</button>' +
      '<button data-open="' + i + '">افتح الآن</button></span></div>').join('') +
    '<label>رابط محاكاة خاص بيك (يتحفظ مع الدرس)</label>' +
    '<input type="text" id="simTitle" placeholder="اسم المحاكاة">' +
    '<input type="text" id="simUrl" dir="ltr" placeholder="https://…">' +
    '<div class="row"><button data-back>رجوع للصفحات</button>' +
    '<button data-add>احفظ الرابط</button>' +
    '<button class="primary" data-close>إغلاق</button></div>');
  box.querySelector('[data-close]').onclick = closeModal;
  box.querySelector('[data-back]').onclick = pagesManagerDialog;
  box.querySelectorAll('[data-insert]').forEach(b => b.onclick = () => {
    const s = all[+b.dataset.insert];
    closeModal(); pushUndo();
    const c = boardCenter();
    const el = { type: 'card', kind: 'sim', url: s.url, title: s.title,
      x: c.x - 180, y: c.y - 46, w: 360 };
    els().push(el); select(el); markDirty(); draw();
    toast('كارت المحاكاة اتحط على السبورة — اضغط عليه لفتحه');
  });
  box.querySelectorAll('[data-open]').forEach(b => b.onclick = () => {
    openCard({ url: all[+b.dataset.open].url });
  });
  box.querySelector('[data-add]').onclick = () => {
    const title = box.querySelector('#simTitle').value.trim();
    let url = box.querySelector('#simUrl').value.trim();
    if (url && !/^https?:\/\//i.test(url)) url = 'https://' + url;
    if (!title || !/^https?:\/\/[^\s]+\.[^\s]+/.test(url)) { toast('اكتب اسمًا ورابطًا صحيحًا'); return; }
    if (!Array.isArray(lesson.simLinks)) lesson.simLinks = [];
    lesson.simLinks.push({ title, url });
    markDirty(); simLinksDialog();
    toast('اتحفظ رابط المحاكاة مع الدرس');
  };
}
