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

/**
 * @param {string} label
 * @param {number|null} value the size in bytes, or the number of requests with `unit` 'requests';
 *   `null` without data
 * @param {number} count the number of files
 * @param {string} [unit] 'size' (default) or 'requests'
 * @returns {string} the tooltip of a slot: `2026-12-01: 2 KB, 2 files`, `2026-12-02: No file`, or
 *   `2026-12-09 14:00: 1,203 requests`
 */
export function describeSlot(label, value, count, unit = 'size') {
  if (unit === 'requests') return `${label}: ${formatCount(value ?? 0)} ${value === 1 ? 'request' : 'requests'}`;
  if (value === null) return `${label}: No file`;
  return `${label}: ${formatSize(value)}, ${formatCount(count)} ${count === 1 ? 'file' : 'files'}`;
}

/**
 * @param {number} max the largest value
 * @param {string} [unit] 'size' (default) or 'requests'
 * @returns {string} the label of the largest value, above the bars
 */
export function describeMax(max, unit = 'size') {
  return unit === 'requests' ? `${formatCount(max)} ${max === 1 ? 'request' : 'requests'}` : formatSize(max);
}
