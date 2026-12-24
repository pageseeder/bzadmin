import { test } from 'node:test';
import assert from 'node:assert/strict';
import { rangeLabel, regroup, toInterval } from './trend-interval.js';

test('accepts only the intervals offered', () => {
  assert.equal(toInterval('15'), 15);
  assert.equal(toInterval(30), 30);
  assert.equal(toInterval('7'), 5);
  assert.equal(toInterval(null), 5);
});

test('labels an interval with its end', () => {
  assert.equal(rangeLabel('10:05', 5), '10:05–10:10');
  assert.equal(rangeLabel('2026-12-09 23:30', 30), '2026-12-09 23:30–24:00');
  assert.equal(rangeLabel('Total', 5), 'Total');
});

test('adds up the slots of one line by interval, counting the minutes with data', () => {
  const chart = {
    labels: '2026-12-09 00:00,2026-12-09 00:05,2026-12-09 00:10,2026-12-09 00:15,2026-12-09 00:20,2026-12-09 00:25',
    ticks: '00,,,,,',
    values: ',,4,1,0,2'
  };
  assert.deepEqual(regroup(chart, 5, 15), {
    labels: '2026-12-09 00:00–00:15,2026-12-09 00:15–00:30',
    ticks: '00,',
    interval: '15',
    values: '4,3',
    minutes: '5,15'
  });
  assert.deepEqual(regroup(chart, 5, 10).values, ',5,2');
  assert.deepEqual(regroup(chart, 5, 10).minutes, '10,10,10');
  assert.deepEqual(regroup(chart, 5, 5).labels.split(',')[0], '2026-12-09 00:00–00:05');
});

test('adds up each series of several lines on its own', () => {
  const chart = {
    labels: '00:00,00:05,00:10,00:15',
    ticks: '00,,,',
    series: 'Wed,Thu,Average',
    stacks: '1,,1;2,,2;3,4,3.5;0.1,0,0.2'
  };
  const result = regroup(chart, 5, 10);
  assert.equal(result.labels, '00:00–00:10,00:10–00:20');
  assert.equal(result.stacks, '3,,3;3.1,4,3.7');
  assert.equal(result.minutes, '10,10,10;10,10,10');
  assert.equal(regroup(chart, 5, 20).minutes, '20,10,20');
});
