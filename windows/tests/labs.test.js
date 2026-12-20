const test = require('node:test');
const assert = require('node:assert');
const L = require('../src/shared/logic.js');

// 1 مختبر العربية
test('arabic letter card: tashkeel forms and madd', () => {
  const c = L.arabicLetterCard('ب');
  assert.strictEqual(c.forms.length, 5);
  assert.strictEqual(c.forms[0].text, 'بَ');
  assert.deepStrictEqual(c.madd.map(m => m.text), ['بَا', 'بُو', 'بِي']);
});
test('arabic syllables split with madd and closed syllable', () => {
  assert.deepStrictEqual(L.arabicSyllables('بَابَ'), ['بَا', 'بَ']);
  assert.deepStrictEqual(L.arabicSyllables('كَتَبَ'), ['كَ', 'تَ', 'بَ']);
  assert.deepStrictEqual(L.arabicSyllables('مَدْرَسَة'), ['مَدْ', 'رَ', 'سَة']);
  assert.deepStrictEqual(L.arabicSyllables(''), []);
});

// 2 أوراق عمل
test('worksheet lines per kind', () => {
  assert.strictEqual(L.worksheetLines('copy', 'أ ب\nج د').length, 2);
  const d = L.worksheetLines('dictation', 'كتاب');
  assert.strictEqual(d[0].answer, 'كتاب');
  assert.ok(!d[0].prompt.includes('كتاب')); // الإملاء لا يكشف الكلمة
  const disc = L.worksheetLines('discriminate', 'ب | ب ت ب ث');
  assert.deepStrictEqual(disc[0].choices, ['ب', 'ت', 'ب', 'ث']);
  const read = L.worksheetLines('reading', 'فقرة قصيرة\nسؤال؟');
  assert.strictEqual(read.length, 2);
});

// 3 علوم
test('ohm law solves any missing value and power', () => {
  assert.deepStrictEqual(L.ohmLaw(12, null, 4), { v: 12, i: 3, r: 4, p: 36 });
  assert.strictEqual(L.ohmLaw(null, 2, 5).v, 10);
  assert.strictEqual(L.ohmLaw(9, 3, null).r, 3);
  assert.strictEqual(L.ohmLaw(9, null, null), null);
});
test('buoyancy and states of matter', () => {
  assert.deepStrictEqual(L.buoyancy(0.5, 1), { floats: true, neutral: false, submergedPercent: 50, verdict: 'يطفو' });
  assert.strictEqual(L.buoyancy(2, 1).verdict, 'يغوص');
  assert.strictEqual(L.buoyancy(1, 1).verdict, 'يعلق في المنتصف');
  assert.strictEqual(L.stateOfMatter(-5).state, 'صلبة');
  assert.strictEqual(L.stateOfMatter(25).state, 'سائلة');
  assert.strictEqual(L.stateOfMatter(120).state, 'غازية');
});

// 5 قوالب
test('templates exist for social studies and skills with editable fields', () => {
  assert.ok(L.TEMPLATES.social.length >= 4);
  assert.ok(L.TEMPLATES.skills.length >= 4);
  assert.ok(L.TEMPLATES.social.every(t => t.fields.length >= 3));
});

// 6 هندسة ودوال
test('quadratic points, vertex and roots; linear slope', () => {
  const q = L.functionPoints('quadratic', 1, -2, -3);
  assert.deepStrictEqual(q.vertex, { x: 1, y: -4 });
  assert.deepStrictEqual(q.roots, [-1, 3]);
  assert.strictEqual(q.points.length, 41);
  const lin = L.functionPoints('linear', 2, 1, 0, -1, 1, 3);
  assert.deepStrictEqual(lin.points.map(p => p.y), [-1, 1, 3]);
});
test('shape measures', () => {
  assert.deepStrictEqual(L.shapeMeasure('rect', 5, 3).area, 15);
  assert.strictEqual(L.shapeMeasure('rect', 5, 3).perimeter, 16);
  assert.strictEqual(L.shapeMeasure('triangle', 6, 4).area, 12);
  assert.strictEqual(L.shapeMeasure('circle', 7).perimeter, 43.98);
  assert.strictEqual(L.shapeMeasure('rect', 0, 3), null);
});

// 7 رياضيات بصرية
test('place value, fraction simplify, multiplication model', () => {
  assert.deepStrictEqual(L.placeValue(345).map(d => d.value), [300, 40, 5]);
  assert.deepStrictEqual(L.placeValue(345).map(d => d.place), ['مئات', 'عشرات', 'آحاد']);
  const f = L.fractionInfo(6, 8);
  assert.deepStrictEqual([f.simpleNum, f.simpleDen, f.percent], [3, 4, 75]);
  const m = L.multiplicationModel(23, 14);
  assert.strictEqual(m.product, 322);
  assert.strictEqual(m.parts.reduce((s, p) => s + p.product, 0), 322);
});

// 8 اختبار تفاعلي
test('math quiz generation is valid and gradeable offline', () => {
  let seed = 42;
  const rand = () => { seed = (seed * 1103515245 + 12345) % 2147483648; return seed / 2147483648; };
  const qs = L.makeMathQuiz(5, 'easy', 'mix', rand);
  assert.strictEqual(qs.length, 5);
  qs.forEach(q => {
    assert.strictEqual(q.choices.length, 4);
    assert.ok(q.answer >= 0 && q.answer < 4);
    const m = q.q.match(/(\d+) ([+\-×]) (\d+)/);
    const a = +m[1], b = +m[3];
    const expected = m[2] === '+' ? a + b : m[2] === '-' ? a - b : a * b;
    assert.strictEqual(+q.choices[q.answer], expected);
  });
  const g = L.gradeQuiz(qs, qs.map(q => q.answer));
  assert.deepStrictEqual(g, { correct: 5, total: 5, percent: 100 });
  assert.strictEqual(L.gradeQuiz(qs, []).correct, 0);
});
test('mcq lines parsing (first choice is correct)', () => {
  const qs = L.parseMcqLines('عاصمة مصر؟ | القاهرة | باريس | لندن\nسطر ناقص');
  assert.strictEqual(qs.length, 1);
  assert.strictEqual(qs[0].choices[qs[0].answer], 'القاهرة');
});

// 9 خطة → خمس صفحات
test('plan to five slides', () => {
  const slides = L.planToSlides({ title: 'الكسور', objectives: 'يفهم النصف', homework: 'صفحة ٥' });
  assert.strictEqual(slides.length, 5);
  assert.strictEqual(slides[0].title, 'الكسور');
  assert.ok(slides[4].body.includes('صفحة ٥'));
});

// 10 صفحات وخلفية وروابط محاكاة
test('page reorder duplicate delete guards', () => {
  const pages = [{ elements: [{ type: 'text', text: 'أ' }] }, { elements: [] }, { elements: [] }];
  assert.strictEqual(L.movePage(pages, 0, 2)[2].elements[0].text, 'أ');
  const dup = L.duplicatePage(pages, 0);
  assert.strictEqual(dup.length, 4);
  dup[1].elements[0].text = 'معدّل';
  assert.strictEqual(pages[0].elements[0].text, 'أ'); // نسخة عميقة
  assert.strictEqual(L.deletePage(pages, 1).length, 2);
  assert.strictEqual(L.deletePage([{ elements: [] }], 0).length, 1); // لا حذف لآخر صفحة
});
test('hex color validation and ready sim links', () => {
  assert.ok(L.validHexColor('#0e7c86'));
  assert.ok(!L.validHexColor('red'));
  assert.ok(L.SIM_LINKS.length >= 5);
  assert.ok(L.SIM_LINKS.every(s => /^https:\/\//.test(s.url)));
});
test('lesson round-trip keeps lab cards, bg color and sim links', () => {
  const lesson = { name: 'درس', paper: 'grid', bgColor: '#fef3c7',
    simLinks: [{ title: 'أوم', url: 'https://example.org' }],
    pages: [{ elements: [{ type: 'lab', kind: 'flip', front: 'س', back: 'ج', flipped: true, x: 1, y: 2, w: 300, h: 200 }] }] };
  const back = L.parseLesson(L.serializeLesson(lesson));
  assert.strictEqual(back.bgColor, '#fef3c7');
  assert.strictEqual(back.simLinks[0].title, 'أوم');
  assert.strictEqual(back.pages[0].elements[0].flipped, true);
});
