import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  describeMax,
  describeSlot,
  describeLines,
  describeStack,
  lineValues,
  perHour,
  scaled,
  slotLinks,
  slotValues,
  stackValues,
  toList,
  withWeekday
} from './bars.js';

test('reads the slots, empty ones without data', () => {
  const labels = toList('2026-12-01, 2026-12-02,2026-12-03,2026-12-04');
  assert.deepEqual(labels, ['2026-12-01', '2026-12-02', '2026-12-03', '2026-12-04']);
  assert.deepEqual(slotValues(labels, toList('2048,,0,x')), [2048, null, 0, null]);
  assert.deepEqual(slotValues(labels, toList('5')), [5, null, null, null], 'Missing values');
  assert.deepEqual(toList(null), []);
});

test('describes a slot with its size and number of files', () => {
  assert.equal(describeSlot('2026-12-01', 2048, 2), 'Tue 2026-12-01: 2 KB, 2 files');
  assert.equal(describeSlot('2026-12-01', 52428800, 1), 'Tue 2026-12-01: 52.4 MB, 1 file');
  assert.equal(describeSlot('2026-12-02', null, 0), 'Wed 2026-12-02: No file');
});

test('describes a slot and the largest value as requests or clients', () => {
  assert.equal(describeSlot('2026-12-09 14:00', 1203, 0, 'requests'), 'Wed 2026-12-09 14:00: 1,203 requests');
  assert.equal(describeSlot('2026-12-09 15:00', 1, 0, 'requests'), 'Wed 2026-12-09 15:00: 1 request');
  assert.equal(describeSlot('2026-12-09 16:00', 0, 0, 'requests'), 'Wed 2026-12-09 16:00: 0 requests');
  assert.equal(describeMax(1203, 'requests'), '1,203 requests');
  assert.equal(describeSlot('2026-12-09 14:00', 1203, 0, 'clients'), 'Wed 2026-12-09 14:00: about 1,203 clients');
  assert.equal(describeSlot('2026-12-09 15:00', 1, 0, 'clients'), 'Wed 2026-12-09 15:00: about 1 client');
  assert.equal(describeSlot('2026-12-09 16:00', 0, 0, 'clients'), 'Wed 2026-12-09 16:00: no clients');
  assert.equal(describeSlot('2026-12-09 17:00', null, 0, 'clients'), 'Wed 2026-12-09 17:00: Not in the file');
  assert.equal(describeSlot('2026-12-09 17:00', null, 0, 'requests'), 'Wed 2026-12-09 17:00: Not in the file');
  assert.equal(describeMax(312, 'clients'), 'about 312 clients');
  assert.equal(describeMax(2048), '2 KB');
});

test('reads the stacks of the slots', () => {
  assert.deepEqual(stackValues('1,2,3;0,x;', 3, 3), [
    [1, 2, 3],
    [0, 0, 0],
    [0, 0, 0]
  ]);
  assert.deepEqual(stackValues(null, 1, 2), [[0, 0]]);
});

test('scales values linearly or by their logarithm', () => {
  assert.equal(scaled(50, 100), 0.5);
  assert.equal(scaled(0, 100, 'log'), 0);
  assert.equal(scaled(100, 100, 'log'), 1);
  assert.ok(scaled(5, 1000, 'log') > 0.25, 'A few errors among many requests stand out');
  assert.equal(scaled(5, 0), 0);
});

test('describes a stacked slot with its series, from the top', () => {
  const series = ['5xx', '4xx', '3xx', '2xx'];
  assert.equal(
    describeStack('2026-12-09 14:00', [2, 10, 0, 1191], series),
    'Wed 2026-12-09 14:00: 1,203 requests (2xx 1,191, 4xx 10, 5xx 2)'
  );
  assert.equal(describeStack('2026-12-09 15:00', [0, 0, 0, 3], series), 'Wed 2026-12-09 15:00: 3 requests (2xx)');
  assert.equal(describeStack('2026-12-09 16:00', [0, 0, 0, 0], series), 'Wed 2026-12-09 16:00: 0 requests');
});

test('puts the day of the week before a date', () => {
  assert.equal(withWeekday('2026-12-01'), 'Tue 2026-12-01');
  assert.equal(withWeekday('2026-12-13 08:00'), 'Sun 2026-12-13 08:00');
  assert.equal(withWeekday('2026-02-30'), '2026-02-30', 'Not a valid date');
  assert.equal(withWeekday('2026-12-011'), '2026-12-011');
  assert.equal(withWeekday('14:00'), '14:00');
});

test('reads the link of each slot', () => {
  assert.deepEqual(
    slotLinks(' /a?hour=0  -\n/a?hour=2&x=1,2 ', 4),
    ['/a?hour=0', null, '/a?hour=2&x=1,2', null],
    'Missing links'
  );
  assert.deepEqual(slotLinks(null, 2), [null, null]);
  assert.deepEqual(slotLinks('/a /b /c', 2), ['/a', '/b'], 'Only one per slot');
});

test('reads the lines of the series, an empty value without data', () => {
  assert.deepEqual(lineValues(';1,2;0,x;,3.5', 4, 2), [
    [null, 1, 0, null],
    [null, 2, null, 3.5]
  ]);
  assert.deepEqual(lineValues(null, 2, 1), [[null, null]]);
});

test('describes the lines of a slot, those with data', () => {
  assert.equal(
    describeLines('14:00', [1203, null, 1104.5], ['Wed 23 Dec', 'Tue 22 Dec', 'Average']),
    '14:00\nWed 23 Dec: 1,203 requests\nAverage: 1,104.5 requests'
  );
  assert.equal(describeLines('2026-12-23 14:00', [1], ['Wed 23 Dec']), 'Wed 2026-12-23 14:00\nWed 23 Dec: 1 request');
  assert.equal(describeLines('14:00', [12, 0], ['A', 'B'], 'clients'), '14:00\nA: about 12 clients\nB: no clients');
  assert.equal(describeLines('14:00', [null], ['A']), '14:00: Not in the file');
});

test('gives the rate an hour of requests by interval', () => {
  assert.equal(perHour(100, 5), 1200);
  assert.equal(perHour(null, 5), null);
  assert.equal(
    describeSlot('2026-12-09 14:00–14:05', 100, 0, 'requests', 5),
    'Wed 2026-12-09 14:00–14:05: 100 requests, 1,200 an hour'
  );
  assert.equal(describeSlot('14:00–14:30', 1, 0, 'requests', 30), '14:00–14:30: 1 request, 2 an hour');
  assert.equal(describeSlot('14:00–14:30', 0.1, 0, 'requests', 30), '14:00–14:30: 0.1 requests, 0.2 an hour');
  assert.equal(describeSlot('14:00', 7, 0, 'requests', 60), '14:00: 7 requests');
  assert.equal(describeMax(1200, 'requests', true), '1,200 requests an hour');
  assert.equal(describeMax(2.46, 'requests', true), '2.5 requests an hour');
  assert.equal(
    describeLines('14:00–14:15', [300, 12.5], ['Wed 23 Dec', 'Average'], 'requests', [15, 10]),
    '14:00–14:15\nWed 23 Dec: 300 requests, 1,200 an hour\nAverage: 12.5 requests, 75 an hour'
  );
});

test('describes slots of log events', () => {
  assert.equal(describeSlot('14:00–14:05', 1, 0, 'events'), '14:00–14:05: 1 event');
  assert.equal(describeMax(1203, 'events'), '1,203 events');
  assert.equal(describeMax(0, 'events'), 'no events');
  assert.equal(
    describeStack('2026-12-09 14:00–14:05', [2, 0, 10], ['Error', 'Warning', 'Info'], 'events'),
    'Wed 2026-12-09 14:00–14:05: 12 events (Info 10, Error 2)'
  );
  assert.equal(describeStack('14:00', [0, 0], ['Error', 'Warning'], 'events'), '14:00: no events');
});
