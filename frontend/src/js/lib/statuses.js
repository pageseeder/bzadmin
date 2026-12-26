/**
 * The status codes of a generator, as the Performance view of the Application page writes them for
 * its popover: `200 OK=9998,404 Not Found=2`.
 */

/** The classes of statuses, in the order of the chart. */
export const STATUS_CLASSES = ['2xx', '3xx', '4xx', '5xx'];

/**
 * @param {string|undefined} value the statuses, such as `200 OK=9998,404 Not Found=2`
 * @returns {{code: string, reason: string, class: string, count: number}[]} the statuses in the same
 *   order, without those that are invalid
 */
export function parseStatuses(value) {
  return (value ?? '').split(',').flatMap((item) => {
    const match = /^\s*([2-5])(\d\d) ([^=]*)=(\d+)\s*$/.exec(item);
    if (!match) return [];
    return [{ code: match[1] + match[2], reason: match[3], class: `${match[1]}xx`, count: Number(match[4]) }];
  });
}

/**
 * @param {{class: string, count: number}[]} statuses
 * @returns {number[]} the calls of each class of `STATUS_CLASSES`
 */
export function classCounts(statuses) {
  return STATUS_CLASSES.map((name) =>
    statuses.filter((status) => status.class === name).reduce((sum, status) => sum + status.count, 0)
  );
}

/**
 * @param {number} count
 * @param {number} total
 * @returns {string} the share as `f:status-share` writes it: two decimals under 1%, and never `0%` for
 *   some or `100%` for less than all (`<0.01%`, `0.02%`, `25.0%`, `>99.9%`)
 */
export function formatShare(count, total) {
  const share = total > 0 ? count / total : 0;
  if (share > 0 && share < 0.0001) return '<0.01%';
  if (share < 1 && share >= 0.9995) return '>99.9%';
  return `${(share * 100).toFixed(share > 0 && share < 0.01 ? 2 : 1)}%`;
}
