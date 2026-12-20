// Pure logic shared by the renderer and the tests (no DOM, no Electron).
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.LawhLogic = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  var UI_ZOOMS = [50, 70, 80, 90, 100, 110, 125, 150, 200];

  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }

  // Move a box by (dx,dy) but keep it inside the visible board rect.
  // If the box is wider/taller than the board, that axis is never locked.
  function clampBoxDelta(box, dx, dy, view, margin) {
    margin = margin == null ? 8 : margin;
    var outX = dx, outY = dy;
    if (box.w <= view.w - margin * 2) {
      outX = clamp(dx, view.x + margin - box.x, view.x + view.w - margin - (box.x + box.w));
    }
    if (box.h <= view.h - margin * 2) {
      outY = clamp(dy, view.y + margin - box.y, view.y + view.h - margin - (box.y + box.h));
    }
    return { dx: outX, dy: outY };
  }

  // General text scaling: font size AND box width grow by the same ratio,
  // so a verse grows in width and height together (never height only).
  function scaledText(fontSize, boxWidth, ratio) {
    return {
      fontSize: clamp(fontSize * ratio, 10, 220),
      boxWidth: clamp(boxWidth * ratio, 60, 6000)
    };
  }

  // Erase the parts of a polyline inside radius r of point p.
  // Returns an array of remaining polylines (partial erase, like Android 3.9).
  function erasePolyline(points, p, r) {
    if (!points || points.length < 2) return [];
    var pieces = [], current = [];
    function flush() { if (current.length > 1) pieces.push(current); current = []; }
    for (var i = 0; i < points.length; i++) {
      var pt = points[i];
      var inside = Math.hypot(pt.x - p.x, pt.y - p.y) <= r;
      if (inside) flush();
      else current.push(pt);
    }
    flush();
    return pieces;
  }

  // Safe calculator: numbers, + - * / % ( ) . and unary minus only.
  function calc(expr) {
    var s = String(expr || '').replace(/×/g, '*').replace(/÷/g, '/').replace(/−/g, '-');
    if (!/^[0-9+\-*/().%\s]+$/.test(s) || !s.trim()) return null;
    try {
      var val = Function('"use strict";return (' + s + ')')();
      if (typeof val !== 'number' || !isFinite(val)) return null;
      return Math.round(val * 1e10) / 1e10;
    } catch (e) { return null; }
  }

  // Lesson (de)serialization with a version marker and basic validation.
  function serializeLesson(lesson) {
    return JSON.stringify({ app: 'lawh', version: 1, lesson: lesson });
  }
  function parseLesson(text) {
    var data = JSON.parse(text);
    if (!data || data.app !== 'lawh' || !data.lesson || !Array.isArray(data.lesson.pages)) {
      throw new Error('not a lawh lesson');
    }
    data.lesson.pages.forEach(function (page) {
      if (!Array.isArray(page.elements)) page.elements = [];
    });
    if (!data.lesson.pages.length) data.lesson.pages = [{ elements: [] }];
    if (!Array.isArray(data.lesson.simLinks)) data.lesson.simLinks = [];
    return data.lesson;
  }

  // Pick a student fairly: never the same name twice in a row when possible.
  function pickStudent(names, lastIndex, rand) {
    if (!names.length) return -1;
    if (names.length === 1) return 0;
    var i;
    do { i = Math.floor((rand || Math.random)() * names.length); } while (i === lastIndex);
    return i;
  }

  // ===== مختبرات «سبورة سفير العلم» (4.5) — منطق نقي قابل للاختبار =====
  function round2(v) { return Math.round(v * 100) / 100; }
  function gcd(a, b) { a = Math.abs(Math.round(a)); b = Math.abs(Math.round(b)); while (b) { var t = a % b; a = b; b = t; } return a || 1; }

  // 1) مختبر العربية: تشكيل الحرف ومدوده، وتقطيع الكلمة لمقاطع صوتية.
  var TASHKEEL = { fatha: 'َ', damma: 'ُ', kasra: 'ِ', sukun: 'ْ', shadda: 'ّ' };
  function arabicLetterCard(letter) {
    var L = String(letter || '').trim().charAt(0) || 'ب';
    return {
      letter: L,
      forms: [
        { label: 'فتحة', text: L + TASHKEEL.fatha },
        { label: 'ضمة', text: L + TASHKEEL.damma },
        { label: 'كسرة', text: L + TASHKEEL.kasra },
        { label: 'سكون', text: L + TASHKEEL.sukun },
        { label: 'شدة وفتحة', text: L + TASHKEEL.shadda + TASHKEEL.fatha }
      ],
      madd: [
        { label: 'مد بالألف', text: L + TASHKEEL.fatha + 'ا' },
        { label: 'مد بالواو', text: L + TASHKEEL.damma + 'و' },
        { label: 'مد بالياء', text: L + TASHKEEL.kasra + 'ي' }
      ]
    };
  }
  // تقطيع تقريبي تعليمي: كل مقطع يبدأ بحرف، ويضم حركاته، وحرف مد بعده،
  // والحرف الساكن يلتصق بالمقطع اللي قبله (مقطع مغلق).
  function arabicSyllables(word) {
    var s = String(word || '').trim().replace(/\s+/g, '');
    if (!s) return [];
    var marks = 'ًٌٍَُِّْٰ';
    var units = []; // {ch, marks}
    for (var i = 0; i < s.length; i++) {
      var ch = s[i];
      if (marks.indexOf(ch) >= 0 && units.length) units[units.length - 1].marks += ch;
      else units.push({ ch: ch, marks: '' });
    }
    var syll = [], cur = '';
    function isMadd(u, prev) {
      if (!prev) return false;
      return (u.ch === 'ا' && prev.marks.indexOf(TASHKEEL.fatha) >= 0) ||
             (u.ch === 'و' && prev.marks.indexOf(TASHKEEL.damma) >= 0) ||
             (u.ch === 'ي' && prev.marks.indexOf(TASHKEEL.kasra) >= 0) ||
             u.ch === 'ى';
    }
    for (var j = 0; j < units.length; j++) {
      var u = units[j], prev = units[j - 1];
      var closed = u.marks.indexOf(TASHKEEL.sukun) >= 0;
      if (j === 0) { cur = u.ch + u.marks; continue; }
      if (isMadd(u, prev) || closed || u.ch === 'ة') { cur += u.ch + u.marks; continue; }
      syll.push(cur); cur = u.ch + u.marks;
    }
    if (cur) syll.push(cur);
    return syll;
  }

  // 2) أوراق عمل A4: تجهيز أسطر النشاط حسب النوع.
  function worksheetLines(kind, text) {
    var lines = String(text || '').split('\n').map(function (x) { return x.trim(); }).filter(Boolean);
    if (!lines.length) lines = [''];
    if (kind === 'copy') return lines.map(function (l) { return { prompt: l, practice: 2 }; });
    if (kind === 'dictation') return lines.map(function (l, i) { return { prompt: 'إملاء ' + (i + 1) + ': اكتب ما تسمعه', practice: 1, answer: l }; });
    if (kind === 'discriminate') return lines.map(function (l) {
      var parts = l.split('|').map(function (x) { return x.trim(); });
      return { prompt: 'ضع دائرة حول: ' + (parts[0] || ''), choices: (parts[1] || '').split(/\s+/).filter(Boolean), practice: 0 };
    });
    // فهم قرائي: أول سطر فقرة، والباقي أسئلة
    return [{ prompt: lines[0], practice: 0 }].concat(lines.slice(1).map(function (q, i) {
      return { prompt: (i + 1) + '. ' + q, practice: 1 };
    }));
  }

  // 3) مختبر العلوم: قانون أوم، الطفو، حالات المادة.
  function ohmLaw(v, i, r) {
    v = +v; i = +i; r = +r;
    var known = [v, i, r].filter(function (x) { return isFinite(x) && x > 0; }).length;
    if (known < 2) return null;
    if (!(v > 0)) v = i * r;
    if (!(i > 0)) i = v / r;
    if (!(r > 0)) r = v / i;
    return { v: round2(v), i: round2(i), r: round2(r), p: round2(v * i) };
  }
  function buoyancy(objectDensity, fluidDensity) {
    var od = +objectDensity, fd = +fluidDensity;
    if (!(od > 0) || !(fd > 0)) return null;
    var frac = od / fd;
    return {
      floats: od < fd, neutral: Math.abs(od - fd) < 1e-9,
      submergedPercent: Math.round(Math.min(1, frac) * 100),
      verdict: od < fd ? 'يطفو' : (Math.abs(od - fd) < 1e-9 ? 'يعلق في المنتصف' : 'يغوص')
    };
  }
  function stateOfMatter(tempC, meltC, boilC) {
    var t = +tempC, m = meltC == null ? 0 : +meltC, b = boilC == null ? 100 : +boilC;
    if (!isFinite(t)) return null;
    if (t < m) return { state: 'صلبة', icon: '🧊' };
    if (t < b) return { state: 'سائلة', icon: '💧' };
    return { state: 'غازية', icon: '♨️' };
  }

  // 5) قوالب دراسات ومهارات جاهزة قابلة لتعديل النصوص.
  var TEMPLATES = {
    social: [
      { name: 'بطاقة درس دراسات', fields: ['العنوان', 'الموقع', 'أهم المعالم', 'أهمية المكان', 'سؤال للنقاش'] },
      { name: 'خط زمني', fields: ['الحدث الأول', 'الحدث الثاني', 'الحدث الثالث', 'النتيجة'] },
      { name: 'مقارنة بين مكانين', fields: ['وجه المقارنة', 'المكان الأول', 'المكان الثاني', 'الخلاصة'] },
      { name: 'شخصية تاريخية', fields: ['الاسم', 'متى عاش؟', 'أهم أعماله', 'ماذا نتعلم منه؟'] }
    ],
    skills: [
      { name: 'مهارة حياتية', fields: ['المهارة', 'متى نستخدمها؟', 'الخطوات', 'تدريب عملي'] },
      { name: 'حل مشكلة', fields: ['المشكلة', 'الأسباب', 'الحلول الممكنة', 'الحل الأفضل ولماذا؟'] },
      { name: 'عمل جماعي', fields: ['الهدف', 'دور كل فرد', 'الوقت', 'كيف نعرف أننا نجحنا؟'] },
      { name: 'تنظيم الوقت', fields: ['المهمة', 'الأولوية', 'الوقت اللازم', 'تم؟ ✓'] }
    ]
  };

  // 6) هندسة ودوال.
  function functionPoints(kind, a, b, c, xMin, xMax, n) {
    a = +a || 0; b = +b || 0; c = +c || 0;
    xMin = xMin == null ? -5 : +xMin; xMax = xMax == null ? 5 : +xMax; n = n || 41;
    var pts = [];
    for (var i = 0; i < n; i++) {
      var x = xMin + (xMax - xMin) * i / (n - 1);
      var y = kind === 'linear' ? a * x + b : a * x * x + b * x + c;
      pts.push({ x: round2(x), y: round2(y) });
    }
    var info = { points: pts };
    if (kind === 'quadratic' && a !== 0) {
      info.vertex = { x: round2(-b / (2 * a)), y: round2(c - b * b / (4 * a)) };
      var disc = b * b - 4 * a * c;
      info.roots = disc < 0 ? [] : disc === 0 ? [round2(-b / (2 * a))]
        : [round2((-b - Math.sqrt(disc)) / (2 * a)), round2((-b + Math.sqrt(disc)) / (2 * a))];
      info.opens = a > 0 ? 'لأعلى' : 'لأسفل';
    }
    if (kind === 'linear') { info.slope = a; info.intercept = b; }
    return info;
  }
  function shapeMeasure(kind, d1, d2) {
    d1 = +d1; d2 = +d2;
    if (!(d1 > 0)) return null;
    if (kind === 'circle') return { area: round2(Math.PI * d1 * d1), perimeter: round2(2 * Math.PI * d1), areaLabel: 'المساحة = ط × نق²', perLabel: 'المحيط = ٢ × ط × نق' };
    if (!(d2 > 0)) return null;
    if (kind === 'triangle') return { area: round2(d1 * d2 / 2), perimeter: null, areaLabel: 'المساحة = القاعدة × الارتفاع ÷ ٢', perLabel: '' };
    return { area: round2(d1 * d2), perimeter: round2(2 * (d1 + d2)), areaLabel: 'المساحة = الطول × العرض', perLabel: 'المحيط = ٢ × (الطول + العرض)' };
  }

  // 7) رياضيات بصرية.
  function placeValue(n) {
    n = Math.abs(Math.floor(+n || 0));
    var names = ['آحاد', 'عشرات', 'مئات', 'ألوف', 'عشرات الألوف', 'مئات الألوف', 'ملايين'];
    var digits = String(n).split('').map(Number);
    return digits.map(function (d, i) {
      var pos = digits.length - 1 - i;
      return { digit: d, place: names[pos] || ('10^' + pos), value: d * Math.pow(10, pos) };
    });
  }
  function fractionInfo(num, den) {
    num = Math.round(+num); den = Math.round(+den);
    if (!den) return null;
    var g = gcd(num, den);
    return { num: num, den: den, simpleNum: num / g, simpleDen: den / g,
             decimal: round2(num / den), percent: Math.round(num / den * 100) };
  }
  function multiplicationModel(a, b) {
    a = Math.round(+a); b = Math.round(+b);
    if (!(a > 0) || !(b > 0) || a > 99 || b > 99) return null;
    function split(n) { return n >= 10 ? [Math.floor(n / 10) * 10, n % 10].filter(Boolean) : [n]; }
    var parts = [];
    split(a).forEach(function (pa) { split(b).forEach(function (pb) { parts.push({ a: pa, b: pb, product: pa * pb }); }); });
    return { a: a, b: b, product: a * b, parts: parts };
  }

  // 8) اختبار تفاعلي أوفلاين: توليد رياضيات + تصحيح فوري.
  function makeMathQuiz(count, level, op, rand) {
    rand = rand || Math.random;
    count = clamp(Math.round(+count) || 5, 1, 20);
    var max = level === 'hard' ? 99 : level === 'medium' ? 25 : 10;
    var ops = op && op !== 'mix' ? [op] : ['+', '-', '×'];
    var qs = [];
    for (var i = 0; i < count; i++) {
      var o = ops[Math.floor(rand() * ops.length)];
      var a = 2 + Math.floor(rand() * max), b = 2 + Math.floor(rand() * max), ans;
      if (o === '×') { a = 2 + Math.floor(rand() * 9); b = 2 + Math.floor(rand() * 9); ans = a * b; }
      else if (o === '-') { if (b > a) { var t = a; a = b; b = t; } ans = a - b; }
      else ans = a + b;
      var choices = [ans];
      [ans + 1, ans - 1, ans + 10, ans + 2].forEach(function (c) {
        if (choices.length < 4 && c >= 0 && choices.indexOf(c) < 0) choices.push(c);
      });
      // خلط حتمي بالـrand
      for (var j = choices.length - 1; j > 0; j--) {
        var k = Math.floor(rand() * (j + 1)); var tmp = choices[j]; choices[j] = choices[k]; choices[k] = tmp;
      }
      qs.push({ q: a + ' ' + o + ' ' + b + ' = ؟', choices: choices.map(String), answer: choices.indexOf(ans) });
    }
    return qs;
  }
  function parseMcqLines(text) {
    return String(text || '').split('\n').map(function (l) { return l.trim(); }).filter(Boolean).map(function (l) {
      var p = l.split('|').map(function (x) { return x.trim(); }).filter(Boolean);
      if (p.length < 3) return null;
      return { q: p[0], choices: p.slice(1), answer: 0 }; // أول اختيار هو الصح، ويُخلط عند العرض
    }).filter(Boolean);
  }
  function gradeQuiz(questions, answers) {
    var correct = 0;
    (questions || []).forEach(function (q, i) { if (answers && answers[i] === q.answer) correct++; });
    var total = (questions || []).length;
    return { correct: correct, total: total, percent: total ? Math.round(correct / total * 100) : 0 };
  }

  // 9) خطة حصة → عرض بصري خمس صفحات.
  function planToSlides(fields) {
    fields = fields || {};
    function v(k, d) { return String(fields[k] || '').trim() || d; }
    return [
      { title: v('title', 'عنوان الدرس'), icon: '🎯', body: 'الأهداف:\n' + v('objectives', '—') },
      { title: 'التمهيد', icon: '🔥', body: v('warmup', 'سؤال أو نشاط قصير لجذب الانتباه') },
      { title: 'الشرح', icon: '📖', body: v('explain', 'النقاط الأساسية للدرس') },
      { title: 'النشاط والتطبيق', icon: '✍️', body: v('activity', 'تدريب عملي على ما تعلمناه') },
      { title: 'التقويم والواجب', icon: '🏁', body: v('assessment', 'أسئلة ختامية') + '\nالواجب: ' + v('homework', '—') }
    ];
  }

  // 10) ترتيب/نسخ/حذف الصفحات + لون خلفية حر + روابط محاكاة جاهزة.
  function movePage(pages, from, to) {
    if (!Array.isArray(pages) || from < 0 || from >= pages.length || to < 0 || to >= pages.length) return pages;
    var copy = pages.slice(); var item = copy.splice(from, 1)[0]; copy.splice(to, 0, item);
    return copy;
  }
  function duplicatePage(pages, index) {
    if (!Array.isArray(pages) || index < 0 || index >= pages.length) return pages;
    var copy = pages.slice();
    copy.splice(index + 1, 0, JSON.parse(JSON.stringify(pages[index])));
    return copy;
  }
  function deletePage(pages, index) {
    if (!Array.isArray(pages) || pages.length <= 1 || index < 0 || index >= pages.length) return pages;
    var copy = pages.slice(); copy.splice(index, 1); return copy;
  }
  function validHexColor(s) { return /^#[0-9a-fA-F]{6}$/.test(String(s || '')); }
  var SIM_LINKS = [
    { title: 'محاكاة قانون أوم — PhET', url: 'https://phet.colorado.edu/en/simulations/ohms-law' },
    { title: 'محاكاة الكثافة والطفو — PhET', url: 'https://phet.colorado.edu/en/simulations/density' },
    { title: 'محاكاة حالات المادة — PhET', url: 'https://phet.colorado.edu/en/simulations/states-of-matter-basics' },
    { title: 'محاكاة الدالة التربيعية — PhET', url: 'https://phet.colorado.edu/en/simulations/graphing-quadratics' },
    { title: 'محاكاة الكسور — PhET', url: 'https://phet.colorado.edu/en/simulations/fractions-intro' },
    { title: 'محاكاة الدوائر الكهربائية — PhET', url: 'https://phet.colorado.edu/en/simulations/circuit-construction-kit-dc' }
  ];

  return {
    UI_ZOOMS: UI_ZOOMS, clamp: clamp, clampBoxDelta: clampBoxDelta,
    scaledText: scaledText, erasePolyline: erasePolyline, calc: calc,
    serializeLesson: serializeLesson, parseLesson: parseLesson, pickStudent: pickStudent,
    TASHKEEL: TASHKEEL, arabicLetterCard: arabicLetterCard, arabicSyllables: arabicSyllables,
    worksheetLines: worksheetLines, ohmLaw: ohmLaw, buoyancy: buoyancy, stateOfMatter: stateOfMatter,
    TEMPLATES: TEMPLATES, functionPoints: functionPoints, shapeMeasure: shapeMeasure,
    placeValue: placeValue, fractionInfo: fractionInfo, multiplicationModel: multiplicationModel,
    makeMathQuiz: makeMathQuiz, parseMcqLines: parseMcqLines, gradeQuiz: gradeQuiz,
    planToSlides: planToSlides, movePage: movePage, duplicatePage: duplicatePage,
    deletePage: deletePage, validHexColor: validHexColor, SIM_LINKS: SIM_LINKS
  };
});
