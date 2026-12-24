import { formatCount } from './format.js';

/**
 * Rates of cumulative counters (the hits, puts… of a cache) over a sliding window of samples, so
 * that the page shows what happens now rather than since the counters started.
 *
 * A counter that decreases means the counters were reset: the window starts again from that sample.
 *
 * @param {number} [span=60000] the length of the window in ms
 */
export function counterWindow(span = 60000) {
  let samples = [];
  const between = (first, last) => {
    if (!first || first === last) return null;
    const deltas = {};
    for (const name of Object.keys(last.counters)) {
      if (name in first.counters) deltas[name] = last.counters[name] - first.counters[name];
    }
    return { seconds: (last.time - first.time) / 1000, deltas };
  };
  return {
    /**
     * @param {number} time in ms
     * @param {Record<string, number>} counters the counters available at that time
     * @returns {boolean} `true` if the counters were reset since the previous sample
     */
    add(time, counters) {
      const last = samples.at(-1);
      const reset = last !== undefined && Object.keys(counters).some((name) => counters[name] < last.counters[name]);
      if (reset) samples = [];
      samples.push({ time, counters });
      // Keep the most recent sample older than the window, so that it spans the whole window
      while (samples.length > 2 && samples[1].time <= time - span) samples.shift();
      return reset;
    },

    /**
     * @returns {{seconds: number, deltas: Record<string, number>} | null} how much each counter
     *   available in the first and last samples increased, or `null` before two samples
     */
    rates() {
      return between(samples[0], samples.at(-1));
    },

    /** @returns the same as `rates()`, between the last two samples only */
    latest() {
      return between(samples.at(-2), samples.at(-1));
    }
  };
}

/**
 * @param {Record<string, number>} deltas how much the counters increased
 * @returns {number | null} the hits over the requests, from 0 to 1, or `null` without any request or
 *   when the hits or the misses are not counted
 */
export function hitRatio({ hits, misses }) {
  const requests = hits + misses;
  return requests > 0 ? hits / requests : null;
}

/**
 * @param {number} count
 * @param {number} seconds
 * @returns {string} the rate per second, or per minute when less than one per second
 */
export function formatRate(count, seconds) {
  const rate = count / seconds;
  if (count === 0) return 'None';
  if (rate >= 1) return `${formatCount(rate, 1)}/s`;
  return `${formatCount(rate * 60, 1)}/min`;
}
