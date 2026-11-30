/**
 * The message of a request that the admin filter refused, such as an operation disabled by
 * `berlioz.admin.access=view`.
 *
 * The filter answers with a short, fixed plain-text message; other bodies (HTML error pages,
 * generator output) are not messages, so they are ignored.
 */

/** The longest message kept: the filter's messages are a sentence. */
const MAX_LENGTH = 300;

/**
 * @param {string | null} contentType the `Content-Type` of the response
 * @param {string} body the body of the response
 * @returns {string | null} the message, or `null` when the response does not carry one
 */
export function refusalMessage(contentType, body) {
  if (!contentType || !/^text\/plain\b/i.test(contentType)) return null;
  const text = body.replace(/\s+/g, ' ').trim();
  if (!text) return null;
  return text.length > MAX_LENGTH ? `${text.slice(0, MAX_LENGTH)}…` : text;
}
