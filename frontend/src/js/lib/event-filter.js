/**
 * The filters of the recent log events: by level (only warnings and errors) and by text. For the text, an event
 * matches when its text contains the text of the filter, ignoring case, with spaces trimmed at both
 * ends and runs of white space read as one space. The text is plain: no regular expressions, wildcards
 * or operators.
 *
 * See the contract in docs/design/logs.md (Text filter, Warnings and errors only).
 */

/** The longest filter, as the `maxlength` of its field. */
export const MAX_FILTER = 256;

/**
 * @param {string | null | undefined} text the text of a filter or event
 * @returns {string} the text in lower case, with white space collapsed and trimmed
 */
export function normalize(text) {
  return (text ?? '').replace(/\s+/g, ' ').trim().toLowerCase();
}

/**
 * @param {string | null | undefined} text the text of a filter, from its field or the address
 * @returns {string} the filter to pass to `matches`: normalized, at most `MAX_FILTER` characters
 */
export function toFilter(text) {
  return normalize((text ?? '').slice(0, MAX_FILTER));
}

/**
 * @param {Array<string | null | undefined>} parts the texts of an event: the full logger and thread
 *   names, the message, the throwable and its causes
 * @param {string} filter a filter made by `toFilter`
 * @returns {boolean} whether the event matches; every event matches an empty filter
 */
export function matches(parts, filter) {
  if (!filter) return true;
  // Each part on its own, so that a match never spans two parts
  return parts.some((part) => normalize(part).includes(filter));
}

/**
 * @param {string | null | undefined} level the level of an event, in any case
 * @returns {boolean} whether the event is a warning or an error
 */
export function isProblem(level) {
  return /^(warn|error)$/i.test(level ?? '');
}

/**
 * The occurrences of a filter in the text as shown, to highlight them: the same rule as `matches`,
 * with any run of white space in the text matching a space of the filter.
 *
 * @param {string} filter a filter made by `toFilter`
 * @returns {RegExp | null} a global pattern, or `null` for an empty filter
 */
export function highlightPattern(filter) {
  if (!filter) return null;
  const source = filter
    .split(' ')
    .map((word) => word.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'))
    .join('\\s+');
  return new RegExp(source, 'gi');
}

/**
 * Kept short: the status shares a row with the filters and the capture threshold, in a space reserved
 * for it (`.events-filter-status`), so that it never moves the controls.
 *
 * @param {number} shown the number of events that match
 * @param {number} total the number of events in the table
 * @param {string} filter the text of the filter, as typed
 * @param {boolean} [problemsOnly] whether only warnings and errors are shown
 * @returns {string} the status of the filters, empty without filter
 */
export function describeMatches(shown, total, filter, problemsOnly = false) {
  if (!filter.trim() && !problemsOnly) return '';
  return shown === 0 ? 'No matches' : `${shown} of ${total}`;
}
