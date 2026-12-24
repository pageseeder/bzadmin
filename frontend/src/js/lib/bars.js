/**
 * The data of a `<bar-chart>`, read from its attributes, and the tooltip of each slot.
 */

import { formatCount, formatSize } from './format.js';

/**
 * @param {string|null} value
 * @returns {string[]} the items of a comma-separated list, trimmed
 */
export function toList(value) {
  return value ? value.split(',').map((s) => s.trim()) : [];
}

/**
 * @param {string|null} value the URL of each slot, separated by spaces (URLs have none), `-` for none
 * @param {number} slots the number of slots
 * @returns {(string|null)[]} the URL of each slot, `null` without one
 */
export function slotLinks(value, slots) {
  const links = value ? value.trim().split(/\s+/) : [];
  return Array.from({ length: slots }, (_, i) => (links[i] && links[i] !== '-' ? links[i] : null));
}

/**
 * @param {string[]} labels one per slot
 * @param {string[]} values one per slot; empty, missing or invalid for a slot without data
 * @returns {(number|null)[]} the value of each slot, `null` without data
 */
export function slotValues(labels, values) {
  return labels.map((_, i) => {
    const n = values[i] === undefined || values[i] === '' ? NaN : Number(values[i]);
    return Number.isFinite(n) && n >= 0 ? n : null;
  });
}

const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

/**
 * @param {string} label
 * @returns {string} the label with the day of the week before it when it starts with a valid date:
 *   `Tue 2026-12-01`, `Wed 2026-12-09 14:00`; otherwise the label
 */
export function withWeekday(label) {
  const match = /^(\d{4})-(\d{2})-(\d{2})(?!\d)/.exec(label);
  if (!match) return label;
  const [year, month, day] = match.slice(1).map(Number);
  const date = new Date(Date.UTC(year, month - 1, day));
  const valid = date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day;
  return valid ? `${WEEKDAYS[date.getUTCDay()]} ${label}` : label;
}

/**
 * @param {string} slot its label
 * @param {number|null} value the size in bytes, the number of requests with `unit` 'requests', of log
 *   events with `unit` 'events', or the estimated number of clients with `unit` 'clients'; `null` without data
 * @param {number} count the number of files
 * @param {string} [unit] 'size' (default), 'requests', 'events' or 'clients'
 * @param {number} [minutes] with `unit` 'requests', the minutes that the requests cover, to give
 *   their rate an hour too
 * @returns {string} the tooltip of a slot, with the day of the week: `Tue 2026-12-01: 2 KB, 2 files`,
 *   `Wed 2026-12-02: No file`, `Wed 2026-12-09 14:00: 1,203 requests`,
 *   `Wed 2026-12-09 14:00–14:05: 100 requests, 1,200 an hour` or
 *   `Wed 2026-12-09 14:00: about 312 clients`
 */
export function describeSlot(slot, value, count, unit = 'size', minutes = 0) {
  const label = withWeekday(slot);
  if (unit !== 'size' && value === null) return `${label}: Not in the file`;
  if (unit === 'requests') return `${label}: ${describeValue(value ?? 0, unit, minutes)}`;
  if (unit === 'events') return `${label}: ${describeEvents(value ?? 0)}`;
  if (unit === 'clients') return `${label}: ${describeClients(value ?? 0)}`;
  if (value === null) return `${label}: No file`;
  return `${label}: ${formatSize(value)}, ${formatCount(count)} ${count === 1 ? 'file' : 'files'}`;
}

/**
 * @param {number} max the largest value
 * @param {string} [unit] 'size' (default), 'requests', 'events' or 'clients'
 * @param {boolean} [hourly] with `unit` 'requests', whether the values are rates an hour
 * @returns {string} the label of the largest value, above the bars: `1,203 requests`,
 *   `1,200 requests an hour`
 */
export function describeMax(max, unit = 'size', hourly = false) {
  if (unit === 'events') return describeEvents(max);
  if (unit === 'clients') return describeClients(max);
  if (unit === 'requests' && hourly) return `${formatRate(max)} ${max === 1 ? 'request' : 'requests'} an hour`;
  return unit === 'requests' ? `${formatCount(max)} ${max === 1 ? 'request' : 'requests'}` : formatSize(max);
}

/** @returns {string} `1,203 events`, `1 event`, `no events` */
function describeEvents(n) {
  return n === 0 ? 'no events' : `${formatCount(n)} ${n === 1 ? 'event' : 'events'}`;
}

/**
 * @param {number} n an estimated number of clients
 * @returns {string} `about 312 clients`, `no clients`: an estimate is never exact, except none
 */
function describeClients(n) {
  return n === 0 ? 'no clients' : `about ${formatCount(n)} ${n === 1 ? 'client' : 'clients'}`;
}

/**
 * @param {string|null} value the stacks of the slots, separated by `;`, each the comma-separated
 *   values of its series, such as `0,1,0,3;0,0,0,0`
 * @param {number} slots the number of slots
 * @param {number} series the number of series
 * @returns {number[][]} the values of each slot, one per series, 0 when missing or invalid
 */
export function stackValues(value, slots, series) {
  const stacks = value ? value.split(';') : [];
  return Array.from({ length: slots }, (_, i) => {
    const parts = toList(stacks[i] ?? null);
    return Array.from({ length: series }, (_, j) => {
      const n = Number(parts[j]);
      return Number.isFinite(n) && n >= 0 ? n : 0;
    });
  });
}

/**
 * @param {number} value
 * @param {number} max the largest value, at the full height
 * @param {string} [scale] 'linear' (default) or 'log', in which a value counts as `log(1 + value)`
 *   so that small values, such as a few errors among many requests, stay visible
 * @returns {number} the height of the value, from 0 to 1
 */
export function scaled(value, max, scale = 'linear') {
  if (max <= 0 || value <= 0) return 0;
  const ratio = scale === 'log' ? Math.log1p(value) / Math.log1p(max) : value / max;
  return Math.min(ratio, 1);
}

/**
 * @param {string} label
 * @param {number[]} values the requests, or events, of each series
 * @param {string[]} series the names of the series, bottom to top
 * @param {string} [unit] 'requests' (default) or 'events'
 * @returns {string} the tooltip of a stacked slot, with the series that have some from the top:
 *   `Wed 2026-12-09 14:00: 1,203 requests (2xx 1,191, 4xx 10, 5xx 2)`
 */
export function describeStack(label, values, series, unit = 'requests') {
  const total = values.reduce((sum, v) => sum + v, 0);
  const parts = series
    .map((name, i) => [name, values[i] ?? 0])
    .filter(([, v]) => v > 0)
    .reverse();
  const text = describeSlot(label, total, 0, unit);
  if (parts.length === 0) return text;
  // A single series is named without its count, the total of the slot
  if (parts.length === 1) return `${text} (${parts[0][0]})`;
  return `${text} (${parts.map(([name, v]) => `${name} ${formatCount(v)}`).join(', ')})`;
}

/**
 * @param {string|null} value the values of the slots, separated by `;`, each the comma-separated
 *   values of the series, such as `12,9.5;,3`
 * @param {number} slots the number of slots
 * @param {number} series the number of series
 * @returns {(number|null)[][]} the values of each series, one per slot: `null` when empty, missing
 *   or invalid, a slot without data for that series
 */
export function lineValues(value, slots, series) {
  const stacks = value ? value.split(';') : [];
  const parsed = Array.from({ length: slots }, (_, i) => {
    const parts = toList(stacks[i] ?? null);
    return Array.from({ length: series }, (_, j) => {
      const n = parts[j] === undefined || parts[j] === '' ? NaN : Number(parts[j]);
      return Number.isFinite(n) && n >= 0 ? n : null;
    });
  });
  return Array.from({ length: series }, (_, j) => parsed.map((stack) => stack[j]));
}

/**
 * @param {string} label
 * @param {(number|null)[]} values the value of each series in the slot, `null` without data
 * @param {string[]} series the names of the series
 * @param {string} [unit] 'requests' (default) or 'clients'
 * @param {number[]} [minutes] with `unit` 'requests', the minutes that the value of each series
 *   covers, to give their rate an hour too
 * @returns {string} the tooltip of a slot of several lines, one line of text per series with data:
 *   `14:00\nWed 23 Dec: 1,203 requests\nAverage: 1,104.5 requests`, or
 *   `14:00–14:15\nWed 23 Dec: 300 requests, 1,200 an hour`
 */
export function describeLines(label, values, series, unit = 'requests', minutes = []) {
  const parts = series
    .map((name, i) => [name, values[i] ?? null, minutes[i] ?? 0])
    .filter(([, v]) => v !== null)
    .map(([name, v, m]) => `${name}: ${describeValue(v, unit, m)}`);
  if (parts.length === 0) return `${withWeekday(label)}: Not in the file`;
  return [withWeekday(label), ...parts].join('\n');
}

/**
 * @returns {string} `1,203 requests`, `2.5 requests`, `about 312 clients`; with the minutes that
 *   requests cover, their rate too: `100 requests, 1,200 an hour`
 */
function describeValue(v, unit, minutes = 0) {
  const decimals = Number.isInteger(v) ? 0 : 1;
  if (unit === 'clients') return v === 0 ? 'no clients' : `about ${formatCount(v, decimals)} clients`;
  const text = `${formatCount(v, decimals)} ${v === 1 ? 'request' : 'requests'}`;
  return minutes > 0 && minutes !== 60 ? `${text}, ${formatRate(perHour(v, minutes))} an hour` : text;
}

/**
 * @param {number|null} value a number of requests, `null` without data
 * @param {number} minutes the minutes that they cover, more than 0
 * @returns {number|null} their rate an hour, `null` without data
 */
export function perHour(value, minutes) {
  return value === null ? null : (value * 60) / minutes;
}

/** @returns {string} a rate, whole from 10 up and to one decimal at most below: `1,200`, `2.5` */
function formatRate(rate) {
  if (rate >= 10 || Number.isInteger(rate)) return formatCount(Math.round(rate));
  const tenths = Math.round(rate * 10) / 10;
  return formatCount(tenths, Number.isInteger(tenths) ? 0 : 1);
}
