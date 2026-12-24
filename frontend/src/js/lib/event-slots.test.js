import assert from 'node:assert/strict';
import { test } from 'node:test';

import { eventSlots, MAX_SLOTS } from './event-slots.js';

const at = (iso, level = 'info', shown = true) => ({ time: Date.parse(iso), level, shown });
const read = (iso, options = {}) => ({ now: Date.parse(iso), ...options });

test('has no chart without events', () => {
  assert.equal(eventSlots([], read('2026-12-09T14:00:00Z')), null);
  assert.equal(eventSlots([{ time: NaN, level: 'info', shown: true }], read('2026-12-09T14:00:00Z')), null);
});

test('stacks the levels by slot, up to the time the events were read', () => {
  const chart = eventSlots(
    [at('2026-12-09T14:00:03.500Z', 'ERROR'), at('2026-12-09T14:00:01Z'), at('2026-12-09T14:00:01.900Z', 'warn')],
    read('2026-12-09T14:00:04Z')
  );
  assert.deepEqual(chart, {
    labels:
      '2026-12-09 14:00:01–14:00:02,2026-12-09 14:00:02–14:00:03,2026-12-09 14:00:03–14:00:04,2026-12-09 14:00:04–14:00:05',
    series: 'Error,Warning,Info',
    stacks: '0,1,1;0,0,0;1,0,0;0,0,0',
    note: 'Each bar is a second, in the time of the server (UTC). Most: 2 events, Wed 2026-12-09 14:00:01–14:00:02.'
  });
});

test('starts the slots at round times of the server', () => {
  // 09:47 to 11:47 the next day, in UTC+05:30
  const chart = eventSlots([at('2026-12-09T04:17:00Z')], read('2026-12-10T06:17:00Z', { offset: 330, replaced: true }));
  const labels = chart.labels.split(',');
  assert.equal(labels[0], '2026-12-09 09:30–10:00');
  assert.equal(labels.at(-1), '2026-12-10 11:30–12:00');
  assert.equal(
    chart.note,
    'Each bar is 30 minutes, in the time of the server (UTC+05:30). Most: 1 event, Wed 2026-12-09 09:30–10:00.' +
      ' It starts at the oldest event kept: earlier ones were replaced.'
  );
  assert.match(
    eventSlots([at('2026-12-09T00:00:00Z')], read('2026-12-09T00:00:00Z', { offset: -210 })).note,
    /UTC-03:30/
  );
});

test('names slots of an hour, of a day and of several days', () => {
  const event = [at('2026-01-05T10:00:00Z')];
  assert.match(eventSlots(event, read('2026-01-07T10:00:00Z')).note, /^Each bar is an hour,/);
  const days = eventSlots(event, read('2026-02-20T10:00:00Z'));
  assert.match(days.note, /^Each bar is a day,/);
  assert.ok(days.labels.startsWith('2026-01-05,2026-01-06,'));
  const long = eventSlots(event, read('2026-12-31T10:00:00Z'));
  assert.match(long.note, /^Each bar is 7 days,/);
  assert.match(long.labels.split(',')[0], /^\d{4}-\d{2}-\d{2}–\d{4}-\d{2}-\d{2}$/);
});

test('never has more slots than the most, and counts every event once', () => {
  const start = Date.parse('2026-03-01T23:59:59.999Z');
  for (const span of [0, 999, 61e3, 3.7e6, 9e7, 5e8, 6e9, 9e10]) {
    const events = Array.from({ length: 50 }, (_, i) => ({
      time: start + (span * i) / 49,
      level: 'info',
      shown: true
    }));
    const chart = eventSlots(events, { now: start + span, offset: 660 });
    const stacks = chart.stacks.split(';');
    assert.ok(stacks.length <= MAX_SLOTS, `${stacks.length} slots for ${span} ms`);
    assert.equal(stacks.length, chart.labels.split(',').length);
    assert.equal(
      stacks.reduce((sum, stack) => sum + Number(stack.split(',')[2]), 0),
      50
    );
  }
});

test('keeps the time axis when the filters hide events', () => {
  const options = read('2026-12-09T15:00:00Z');
  const events = [at('2026-12-09T14:00:00Z', 'debug'), at('2026-12-09T14:30:00Z', 'error')];
  const all = eventSlots(events, options);
  assert.equal(all.series, 'Error,Warning,Info,Debug');
  const errors = eventSlots(
    events.map((e) => ({ ...e, shown: e.level === 'error' })),
    options
  );
  assert.equal(errors.labels, all.labels);
  assert.equal(errors.series, 'Error,Warning');
  const none = eventSlots(
    events.map((e) => ({ ...e, shown: false })),
    options
  );
  assert.equal(none.labels, all.labels);
  assert.doesNotMatch(none.note, /Most/);
});

test('includes an event captured after the time of the read', () => {
  const chart = eventSlots([at('2026-12-09T14:00:05Z')], read('2026-12-09T14:00:00Z'));
  assert.equal(chart.stacks, '0,0,1');
});
