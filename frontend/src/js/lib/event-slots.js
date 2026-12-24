/**
 * The recent log events by time and level, as the attributes of a `<bar-chart>`: slots of the same
 * length from the oldest event kept to the time they were read, each a stack of the levels.
 */

import { withWeekday } from './bars.js';
import { formatCount } from './format.js';

/** The most slots, so that the bars stay wide enough to point at. */
export const MAX_SLOTS = 60;

const SECOND = 1000;
const MINUTE = 60 * SECOND;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

/** The lengths of a slot: each up to 12 hours divides the day, so that slots start at round times. */
const STEPS = [
  ...[1, 2, 5, 10, 15, 30].map((n) => n * SECOND),
  ...[1, 2, 5, 10, 15, 30].map((n) => n * MINUTE),
  ...[1, 2, 3, 6, 12].map((n) => n * HOUR),
  DAY
];

/** The levels, the most severe first: at the bottom of the bars, where they are easiest to compare. */
const LEVELS = ['error', 'warn', 'info', 'debug', 'trace'];
const NAMES = ['Error', 'Warning', 'Info', 'Debug', 'Trace'];

/** @returns {number} the start of the slot of a time, both in ms since the epoch in the local time of the server */
const startOf = (time, step) => Math.floor(time / step) * step;

const slotsBetween = (first, last, step) => (startOf(last, step) - startOf(first, step)) / step + 1;

/** @returns {number} the shortest slot, in ms, that needs at most `MAX_SLOTS` of them: whole days beyond 12 hours */
function stepFor(first, last) {
  const step = STEPS.find((s) => slotsBetween(first, last, s) <= MAX_SLOTS);
  if (step) return step;
  let days = 2;
  while (slotsBetween(first, last, days * DAY) > MAX_SLOTS) days += 1;
  return days * DAY;
}

/** @returns {string} `2026-12-09 14:05–14:10`, with seconds in slots shorter than a minute; the first date in slots of days */
function slotLabel(start, step) {
  const iso = (time) => new Date(time).toISOString();
  const date = iso(start).slice(0, 10);
  if (step > DAY) return `${date}–${iso(start + step - DAY).slice(0, 10)}`;
  if (step === DAY) return date;
  const time = (t) => iso(t).slice(11, step < MINUTE ? 19 : 16);
  return `${date} ${time(start)}–${time(start + step)}`;
}

/** @returns {string} `a second`, `5 minutes`, `an hour` */
function describeStep(step) {
  const [name, unit] = [
    ['day', DAY],
    ['hour', HOUR],
    ['minute', MINUTE],
    ['second', SECOND]
  ].find(([, length]) => step >= length);
  const n = step / unit;
  return n > 1 ? `${n} ${name}s` : `${name === 'hour' ? 'an' : 'a'} ${name}`;
}

/** @returns {string} `UTC`, `UTC+11:00`, `UTC-03:30` */
function describeOffset(offset) {
  if (offset === 0) return 'UTC';
  const minutes = Math.abs(offset);
  const pad = (n) => String(n).padStart(2, '0');
  return `UTC${offset < 0 ? '-' : '+'}${pad(Math.floor(minutes / 60))}:${pad(minutes % 60)}`;
}

/**
 * The slots cover every event, so that the filters change the bars and not the time axis.
 *
 * @param {{time: number, level: string, shown: boolean}[]} events the events kept, in any order:
 *   their time in ms since the epoch, their level in any case, and whether the filters show them
 * @param {object} options
 * @param {number} options.now when the events were read, by the clock of the server, in ms since the epoch
 * @param {number} [options.offset] the offset of the server from UTC, in minutes
 * @param {boolean} [options.replaced] whether earlier events were captured and are no longer kept
 * @returns {{labels: string, series: string, stacks: string, note: string} | null} the attributes
 *   of the chart and its description, `null` without any event
 */
export function eventSlots(events, { now, offset = 0, replaced = false }) {
  const timed = events.filter(({ time }) => Number.isFinite(time));
  if (timed.length === 0) return null;
  const local = (time) => time + offset * MINUTE;
  let first = Infinity;
  let last = Number.isFinite(now) ? now : -Infinity;
  for (const { time } of timed) {
    first = Math.min(first, time);
    last = Math.max(last, time);
  }
  first = local(first);
  last = local(last);
  const step = stepFor(first, last);
  const start = startOf(first, step);
  const slots = Array.from({ length: slotsBetween(first, last, step) }, () => LEVELS.map(() => 0));
  // The colour of a level is its place: warnings and errors always, then down to the finest level shown
  let finest = 1;
  for (const { time, level, shown } of timed) {
    const i = LEVELS.indexOf(level.toLowerCase());
    if (!shown || i < 0) continue;
    slots[(startOf(local(time), step) - start) / step][i] += 1;
    finest = Math.max(finest, i);
  }
  const labels = slots.map((_, i) => slotLabel(start + i * step, step));
  const totals = slots.map((slot) => slot.reduce((sum, n) => sum + n, 0));
  const most = Math.max(...totals);
  const note = [`Each bar is ${describeStep(step)}, in the time of the server (${describeOffset(offset)}).`];
  if (most > 0) {
    const label = withWeekday(labels[totals.indexOf(most)]);
    note.push(`Most: ${formatCount(most)} ${most === 1 ? 'event' : 'events'}, ${label}.`);
  }
  if (replaced) note.push('It starts at the oldest event kept: earlier ones were replaced.');
  return {
    labels: labels.join(','),
    series: NAMES.slice(0, finest + 1).join(','),
    stacks: slots.map((slot) => slot.slice(0, finest + 1).join(',')).join(';'),
    note: note.join(' ')
  };
}
