/**
 * The requests of a Trends chart by a longer interval than the slots of 5 minutes that the page
 * gives: the slots of each interval added up, in the page, without reading the file again.
 */

import { lineValues, slotValues, toList } from './bars.js';

/** The intervals offered, in minutes: each divides the hour. */
export const INTERVALS = [5, 10, 15, 20, 30];

/**
 * @param {string|null|undefined} value an interval, from the switch or the storage
 * @returns {number} the interval in minutes, 5 when it is not one of `INTERVALS`
 */
export function toInterval(value) {
  const n = Number(value);
  return INTERVALS.includes(n) ? n : INTERVALS[0];
}

/** @returns {number} the value to one decimal at most, so that the sums of averages stay short */
function round(value) {
  return Math.round(value * 10) / 10;
}

/** @returns {string} `HH:MM` of a number of minutes from midnight, `24:00` at the end of the day */
function toTime(minutes) {
  return `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;
}

/**
 * @param {string} label the label of the first slot of an interval, ending with its time: `10:05`
 *   or `2026-12-09 10:05`
 * @param {number} minutes the interval
 * @returns {string} the label with the end of the interval: `10:05–10:10`; the label as it is
 *   without a time at its end
 */
export function rangeLabel(label, minutes) {
  const match = /(\d{2}):(\d{2})$/.exec(label);
  if (!match) return label;
  return `${label}–${toTime(Number(match[1]) * 60 + Number(match[2]) + minutes)}`;
}

/**
 * The values of the slots of an interval added up, and the minutes of those that have data, so that
 * a rate counts only the time that the file covers.
 *
 * @param {(number|null)[]} values the value of each slot, `null` without data
 * @param {number} step the minutes of a slot
 * @returns {{value: number|null, minutes: number}} the total, `null` when no slot has data, and the
 *   minutes it covers, all of the interval without data
 */
function addUp(values, step) {
  const known = values.filter((v) => v !== null);
  if (known.length === 0) return { value: null, minutes: step * values.length };
  return { value: round(known.reduce((sum, v) => sum + v, 0)), minutes: step * known.length };
}

/**
 * @param {{labels: string|null, ticks: string|null, values?: string|null, stacks?: string|null,
 *   series?: string|null}} chart the attributes of a chart of slots of `step` minutes: `values` for
 *   one line, or `series` and `stacks` for several
 * @param {number} step the minutes of a slot, 5
 * @param {number} interval the minutes of the interval, a multiple of `step`
 * @returns {{labels: string, ticks: string, interval: string, minutes: string, values?: string,
 *   stacks?: string}} the attributes of the chart by interval: each label the range of its interval,
 *   each tick that of its first slot, and `minutes` the minutes that each value covers, in the
 *   shape of `values` or `stacks`
 */
export function regroup(chart, step, interval) {
  const labels = toList(chart.labels);
  const ticks = toList(chart.ticks);
  const n = Math.max(1, Math.round(interval / step));
  const starts = labels.map((_, i) => i).filter((i) => i % n === 0);
  const result = {
    labels: starts.map((i) => rangeLabel(labels[i], step * n)).join(','),
    ticks: starts.map((i) => ticks[i] ?? '').join(','),
    interval: String(step * n)
  };
  const series = toList(chart.series ?? null);
  if (series.length > 0) {
    // One line for each series, regrouped each on its own, then written back slot by slot
    const lines = lineValues(chart.stacks ?? null, labels.length, series.length).map((line) =>
      starts.map((i) => addUp(line.slice(i, i + n), step))
    );
    result.stacks = starts.map((_, k) => lines.map((line) => line[k].value ?? '').join(',')).join(';');
    result.minutes = starts.map((_, k) => lines.map((line) => line[k].minutes).join(',')).join(';');
  } else {
    const values = slotValues(labels, toList(chart.values ?? null));
    const groups = starts.map((i) => addUp(values.slice(i, i + n), step));
    result.values = groups.map((g) => g.value ?? '').join(',');
    result.minutes = groups.map((g) => g.minutes).join(',');
  }
  return result;
}
