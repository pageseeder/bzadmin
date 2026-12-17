/**
 * The text size of a raw log, remembered in this browser. Smaller sizes show longer lines without
 * wrapping on large screens.
 */

const KEY = 'bzadmin.rawlog-size';

/** The sizes, as the options of the selector; none is larger than the default. */
const SIZES = ['default', 'smaller', 'smallest'];

/**
 * @param {string | null | undefined} value a size, from the selector or the storage
 * @returns {string} the size, `default` when it is not a known one
 */
export function toLogSize(value) {
  return SIZES.includes(value) ? value : 'default';
}

/** @returns {string} the size remembered, `default` without one or when the storage is not available */
export function loadLogSize() {
  try {
    return toLogSize(globalThis.localStorage.getItem(KEY));
  } catch {
    return 'default';
  }
}

/** @param {string} value the size to remember; the default is not stored */
export function saveLogSize(value) {
  const size = toLogSize(value);
  try {
    if (size === 'default') globalThis.localStorage.removeItem(KEY);
    else globalThis.localStorage.setItem(KEY, size);
  } catch {
    // Storage blocked or full: the size lasts until the page is left
  }
}
