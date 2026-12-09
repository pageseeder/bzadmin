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
 * @param {number|null} value the size in bytes, `null` without a file
 * @param {number} count the number of files
 * @returns {string} the tooltip of a slot: `2026-12-01: 2 KB, 2 files` or `2026-12-02: No file`
 */
export function describeSlot(label, value, count) {
  if (value === null) return `${label}: No file`;
  return `${label}: ${formatSize(value)}, ${formatCount(count)} ${count === 1 ? 'file' : 'files'}`;
}
