const test = require('node:test');
const assert = require('node:assert');
const L = require('../src/shared/logic.js');

test('UI zooms match construction program steps', () => {
  assert.deepStrictEqual(L.UI_ZOOMS, [50, 70, 80, 90, 100, 110, 125, 150, 200]);
});

test('text drag is free horizontally inside visible board (Android 4.2 case)', () => {
  const box = { x: 700, y: 300, w: 185, h: 60 };
  const view = { x: 0, y: 0, w: 1600, h: 900 };
  assert.strictEqual(L.clampBoxDelta(box, 200, 0, view, 4).dx, 200);
  assert.strictEqual(L.clampBoxDelta(box, -200, 0, view, 4).dx, -200);
  assert.strictEqual(L.clampBoxDelta(box, 0, 150, view, 4).dy, 150);
});

test('box wider than board is never locked horizontally', () => {
  const box = { x: -100, y: 0, w: 2000, h: 60 };
  const view = { x: 0, y: 0, w: 1200, h: 800 };
  assert.strictEqual(L.clampBoxDelta(box, 300, 0, view, 4).dx, 300);
});

test('general text scaling grows width and font together (Android 4.3 case)', () => {
  const s = L.scaledText(40, 189, 2);
  assert.strictEqual(s.fontSize, 80);
  assert.strictEqual(s.boxWidth, 378);
});

test('eraser removes only the touched part of a stroke', () => {
  const pts = [];
  for (let x = 0; x <= 100; x += 5) pts.push({ x, y: 0 });
  const pieces = L.erasePolyline(pts, { x: 50, y: 0 }, 12);
  assert.strictEqual(pieces.length, 2);
  assert.ok(pieces[0].every(p => p.x < 38));
  assert.ok(pieces[1].every(p => p.x > 62));
});

test('calculator evaluates and rejects garbage', () => {
  assert.strictEqual(L.calc('7×8+4'), 60);
  assert.strictEqual(L.calc('(10+2)÷3'), 4);
  assert.strictEqual(L.calc('alert(1)'), null);
  assert.strictEqual(L.calc(''), null);
});

test('lesson round-trip and validation', () => {
  const lesson = { name: 'درس', plan: 'هدف', paper: 'grid', pages: [{ elements: [{ type: 'text', text: 'أحسنت' }] }] };
  const back = L.parseLesson(L.serializeLesson(lesson));
  assert.strictEqual(back.name, 'درس');
  assert.strictEqual(back.pages[0].elements[0].text, 'أحسنت');
  assert.throws(() => L.parseLesson('{"app":"other"}'));
});

test('student wheel never repeats the same winner back to back', () => {
  let seq = [0.0, 0.0, 0.6];
  const rand = () => seq.shift();
  assert.strictEqual(L.pickStudent(['أ', 'ب', 'ج'], 0, rand), 1);
  assert.strictEqual(L.pickStudent([], -1), -1);
});
