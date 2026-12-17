import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  describeMatches,
  highlightPattern,
  isProblem,
  matches,
  MAX_FILTER,
  normalize,
  toFilter
} from './event-filter.js';

const EVENT = [
  'org.example.service.OrderService (http-worker-3)',
  'Unable to save order 42',
  'java.lang.IllegalStateException: Connection closed',
  '    at org.example.store.Store.save(Store.java:12)\nCaused by: java.io.IOException: Broken pipe\n    at sun.nio.ch.IOUtil.write(IOUtil.java:65)\n'
];

test('normalizes case and white space', () => {
  assert.equal(normalize('  Unable\t to\n\nSave  '), 'unable to save');
  assert.equal(normalize(null), '');
  assert.equal(toFilter('  ORDER   42 '), 'order 42');
});

test('matches any part of the event, ignoring case and white space', () => {
  assert.ok(matches(EVENT, toFilter('order 42')));
  assert.ok(matches(EVENT, toFilter('unable  to\nsave')));
  assert.ok(matches(EVENT, toFilter('connection CLOSED')));
});

test('matches the full logger and thread names', () => {
  assert.ok(matches(EVENT, toFilter('org.example.service')));
  assert.ok(matches(EVENT, toFilter('http-worker-3')));
});

test('matches the causes and stack trace elements', () => {
  assert.ok(matches(EVENT, toFilter('broken pipe')));
  assert.ok(matches(EVENT, toFilter('Store.java:12')));
  assert.ok(matches(EVENT, toFilter('caused by: java.io')));
});

test('matches plain text, within one part', () => {
  assert.ok(!matches(EVENT, toFilter('order.*42')));
  assert.ok(!matches(EVENT, toFilter('42 java')), 'Not across the message and the throwable');
  assert.ok(!matches(EVENT, toFilter('timeout')));
});

test('every event matches an empty filter', () => {
  assert.ok(matches(EVENT, toFilter('')));
  assert.ok(matches(EVENT, toFilter('   ')));
  assert.ok(matches([], toFilter(null)));
});

test('bounds the filter', () => {
  assert.equal(toFilter('x'.repeat(1000)).length, MAX_FILTER);
});

test('finds the occurrences to highlight', () => {
  assert.equal(highlightPattern(toFilter('')), null);
  const found = (text, filter) => Array.from(text.matchAll(highlightPattern(toFilter(filter))), (m) => [m.index, m[0]]);
  assert.deepEqual(found('Order 42, then order  42 again', 'ORDER 42'), [
    [0, 'Order 42'],
    [15, 'order  42']
  ]);
  assert.deepEqual(found('save(Store.java:12)\n    at', 'store.java:12) at'), [[5, 'Store.java:12)\n    at']]);
  assert.deepEqual(found('a.b*c[d]', 'b*c[d]'), [[2, 'b*c[d]']], 'Plain text');
  assert.deepEqual(found('abc', 'x'), []);
});

test('selects the warnings and errors', () => {
  assert.ok(['warn', 'error', 'WARN', 'ERROR'].every(isProblem));
  assert.ok(!['trace', 'debug', 'info', 'INFO', '', null, undefined].some(isProblem));
});

test('describes the warnings and errors', () => {
  assert.equal(describeMatches(2, 5, '', true), '2 of 5 events match');
  assert.equal(describeMatches(1, 5, 'order', true), '1 of 5 events match');
  assert.equal(describeMatches(0, 5, '', true), 'No warnings or errors');
  assert.equal(describeMatches(0, 5, ' order 42 ', true), 'No warnings or errors match “order 42”');
});

test('describes the matches', () => {
  assert.equal(describeMatches(3, 3, ''), '');
  assert.equal(describeMatches(3, 3, '  '), '');
  assert.equal(describeMatches(2, 5, 'order'), '2 of 5 events match');
  assert.equal(describeMatches(1, 1, 'order'), '1 of 1 event matches');
  assert.equal(describeMatches(0, 5, ' order 42 '), 'No events match “order 42”');
});
