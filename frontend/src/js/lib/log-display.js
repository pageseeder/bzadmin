/**
 * How a raw log is displayed, remembered in this browser: its text size, and whether it takes the
 * width of the window. Both let long lines show without wrapping on large screens.
 */

const SIZE_KEY = 'bzadmin.rawlog-size';
const WIDE_KEY = 'bzadmin.rawlog-wide';

/** The sizes, as the options of the selector; none is larger than the default. */
const SIZES = ['default', 'smaller', 'smallest'];

/** @returns {string | null} the value stored, `null` without one or when the storage is not available */
function load(key) {
  try {
    return globalThis.localStorage.getItem(key);
  } catch {
    return null;
  }
}

/** Stores a value, or removes it when it is `null`, the default. */
function save(key, value) {
  try {
    if (value === null) globalThis.localStorage.removeItem(key);
    else globalThis.localStorage.setItem(key, value);
  } catch {
    // Storage blocked or full: the choice lasts until the page is left
  }
}

/**
 * @param {string | null | undefined} value a size, from the selector or the storage
 * @returns {string} the size, `default` when it is not a known one
 */
export function toLogSize(value) {
  return SIZES.includes(value) ? value : 'default';
}

/** @returns {string} the size remembered, or `default` */
export function loadLogSize() {
  return toLogSize(load(SIZE_KEY));
}

/** @param {string} value the size to remember; the default is not stored */
export function saveLogSize(value) {
  const size = toLogSize(value);
  save(SIZE_KEY, size === 'default' ? null : size);
}

/** @returns {boolean} whether the log takes the width of the window, not by default */
export function loadLogWide() {
  return load(WIDE_KEY) === 'true';
}

/** @param {boolean} wide whether the log takes the width of the window; the default is not stored */
export function saveLogWide(wide) {
  save(WIDE_KEY, wide ? 'true' : null);
}
