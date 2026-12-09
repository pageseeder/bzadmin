import { test } from 'node:test';
import assert from 'node:assert/strict';
import { describeSlot, slotValues, toList } from './bars.js';

test('reads the slots, empty ones without data', () => {
  const labels = toList('2026-12-01, 2026-12-02,2026-12-03,2026-12-04');
  assert.deepEqual(labels, ['2026-12-01', '2026-12-02', '2026-12-03', '2026-12-04']);
  assert.deepEqual(slotValues(labels, toList('2048,,0,x')), [2048, null, 0, null]);
  assert.deepEqual(slotValues(labels, toList('5')), [5, null, null, null], 'Missing values');
  assert.deepEqual(toList(null), []);
});

test('describes a slot with its size and number of files', () => {
  assert.equal(describeSlot('2026-12-01', 2048, 2), '2026-12-01: 2 KB, 2 files');
  assert.equal(describeSlot('2026-12-01', 52428800, 1), '2026-12-01: 52.4 MB, 1 file');
  assert.equal(describeSlot('2026-12-02', null, 0), '2026-12-02: No file');
});
