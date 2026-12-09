/** The shortest generated password: 12 of 94 characters, about 78 bits. */
export const MIN_LENGTH = 12;

/** The longest generated password. */
export const MAX_LENGTH = 64;

/** The length of a generated password by default: about 131 bits. */
export const DEFAULT_LENGTH = 20;

/** The printable ASCII characters, without the space (`!` to `~`). */
export const CHARACTERS = Array.from({ length: 0x7e - 0x21 + 1 }, (_, i) => String.fromCharCode(0x21 + i)).join('');

/** The largest multiple of the number of characters in a byte: bytes from it are drawn again. */
const LIMIT = 256 - (256 % CHARACTERS.length);

/**
 * A random password of printable ASCII characters, from a cryptographic source. Each character is
 * equally likely: bytes that would favour the first characters are drawn again, never reduced modulo.
 *
 * @param {number} [length=DEFAULT_LENGTH] the number of characters, from MIN_LENGTH to MAX_LENGTH
 * @param {(bytes: Uint8Array) => Uint8Array} [fill] fills bytes with random values (for tests)
 * @returns {string}
 * @throws {RangeError} when the length is not an integer from MIN_LENGTH to MAX_LENGTH
 */
export function randomPassword(length = DEFAULT_LENGTH, fill = (bytes) => crypto.getRandomValues(bytes)) {
  if (!Number.isInteger(length) || length < MIN_LENGTH || length > MAX_LENGTH) {
    throw new RangeError(`The length must be from ${MIN_LENGTH} to ${MAX_LENGTH}`);
  }
  let password = '';
  const bytes = new Uint8Array(length * 2);
  while (password.length < length) {
    fill(bytes);
    for (const byte of bytes) {
      if (byte < LIMIT) password += CHARACTERS[byte % CHARACTERS.length];
      if (password.length === length) break;
    }
  }
  return password;
}

/**
 * @param {string} value the length typed, possibly empty or out of range
 * @returns {number} that length bounded to MIN_LENGTH and MAX_LENGTH, or DEFAULT_LENGTH when it is not a number
 */
export function passwordLength(value) {
  const length = Number.parseInt(value, 10);
  if (Number.isNaN(length)) return DEFAULT_LENGTH;
  return Math.min(MAX_LENGTH, Math.max(MIN_LENGTH, length));
}
