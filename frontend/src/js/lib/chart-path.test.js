import assert from 'node:assert/strict';
import { test } from 'node:test';
import { chartPath } from './chart-path.js';

test('the curve passes through every sample and stays between adjacent values', () => {
  const values = [0, 1, 98, 100, 100, 99, 0, 70.125, 0];
  const { line, area, currentY } = chartPath(values, 0, 100);
  const [start, ...curves] = line.split('C');
  assert.equal(start, 'M0 100');
  assert.equal(curves.length, values.length - 1);
  curves.forEach((curve, i) => {
    const [x1, y1, x2, y2, x, y] = curve.split(' ').map(Number);
    assert.ok(i < x1 && x1 < x2 && x2 < x);
    assert.equal(x, i + 1);
    assert.equal(y, 100 - values[x]);
    const previous = 100 - values[i];
    assert.ok(previous <= y ? previous <= y1 && y1 <= y2 && y2 <= y : previous >= y1 && y1 >= y2 && y2 >= y);
  });
  assert.equal(area, `${line}V100H0Z`);
  assert.equal(currentY, 100);
});

test('gaps split the stroke and fill and a missing latest sample has no dot', () => {
  const { line, area, currentY } = chartPath([null, 10, 40, null, 30, 60, null], 0, 100);
  const runs = line.match(/M[^M]+/g);
  assert.equal(runs.length, 2);
  assert.match(runs[0], /^M1 90C.* 2 60$/);
  assert.match(runs[1], /^M4 70C.* 5 40$/);
  assert.equal(area, `${runs[0]}V100H1Z${runs[1]}V100H4Z`);
  assert.equal(currentY, null);
});

test('empty and isolated readings, zero and custom bounds use the same scale for the dot and line', () => {
  assert.deepEqual(chartPath([null, NaN], 0, 100), { line: '', area: '', currentY: null });
  assert.deepEqual(chartPath([0], -10, 30), { line: 'M0 75h0', area: '', currentY: 75 });
  assert.deepEqual(chartPath([-1, null, 101], 0, 100), { line: 'M0 100h0M2 0h0', area: '', currentY: 0 });
});
