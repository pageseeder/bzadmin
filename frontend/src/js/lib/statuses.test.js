import assert from 'node:assert/strict';
import { test } from 'node:test';

import { classCounts, formatShare, parseStatuses } from './statuses.js';

test('reads the statuses of a generator', () => {
  assert.deepEqual(parseStatuses('200 OK=9998,404 Not Found=2'), [
    { code: '200', reason: 'OK', class: '2xx', count: 9998 },
    { code: '404', reason: 'Not Found', class: '4xx', count: 2 }
  ]);
  assert.deepEqual(parseStatuses(''), []);
  assert.deepEqual(parseStatuses(undefined), []);
  assert.deepEqual(parseStatuses('nonsense,700 Other=1,500 Error=x'), []);
});

test('adds up the calls of each class', () => {
  assert.deepEqual(classCounts(parseStatuses('200 OK=3,201 Created=1,404 Not Found=2,500 Error=5')), [4, 0, 2, 5]);
  assert.deepEqual(classCounts([]), [0, 0, 0, 0]);
});

test('never rounds a share to none or to all', () => {
  assert.equal(formatShare(0, 10), '0.0%');
  assert.equal(formatShare(0, 0), '0.0%');
  assert.equal(formatShare(1, 1000000), '<0.01%');
  assert.equal(formatShare(2, 10000), '0.02%');
  assert.equal(formatShare(1, 4), '25.0%');
  assert.equal(formatShare(9998, 10000), '>99.9%');
  assert.equal(formatShare(10, 10), '100.0%');
});
