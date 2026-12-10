/**
 * Finds the stylesheets that the `xsl:import` and `xsl:include` elements of an XSLT source refer to,
 * so that the source view can link them.
 *
 * Paths are those of the XSLT page (starting with "xslt/"): a relative `href` is resolved against
 * the path of the stylesheet, as Berlioz resolves it in the XSLT folder or in the JAR overlay that
 * mirrors it, and `classpath:META-INF/berlioz/xslt/…` is mapped like the XSLT page maps JAR overlays.
 * Other references (other schemes, other classpath resources, paths outside the XSLT folder, files
 * that are not `.xsl` or `.xslt`) have no path.
 */

const XSLT_NAMESPACE = 'http://www.w3.org/1999/XSL/Transform';
const CLASSPATH_PREFIX = 'classpath:META-INF/berlioz/';
const BASE = 'http://stylesheet.invalid/';

/**
 * @param {string} href The `href` attribute (unquoted, entities not expanded).
 * @param {string} base The path of the stylesheet that contains it, e.g. "xslt/html/main.xsl".
 * @returns {string|null} the path of the stylesheet, or null.
 */
export function resolveStylesheet(href, base) {
  if (!href || href.includes('&')) return null;
  let reference = href;
  if (href.startsWith('classpath:')) {
    if (!href.startsWith(CLASSPATH_PREFIX)) return null;
    reference = '/' + href.slice(CLASSPATH_PREFIX.length);
  } else if (/^[a-z][a-z\d+.-]*:/i.test(href) || href.startsWith('//')) {
    return null;
  }
  let path;
  try {
    const url = new URL(reference, BASE + base);
    if (url.origin + '/' !== BASE) return null;
    path = decodeURIComponent(url.pathname).slice(1);
  } catch {
    return null;
  }
  if (!path.startsWith('xslt/') || !/\.xslt?$/i.test(path)) return null;
  return path;
}

/**
 * @param {Array<[string|null, string]>} tokens The tokens of the source (from `tokenize`).
 * @param {string} base The path of the stylesheet.
 * @returns {Map<number, string>} the paths of the stylesheets, by index of their `value` token.
 */
export function stylesheetReferences(tokens, base) {
  const prefixes = xsltPrefixes(tokens);
  const references = new Map();
  let element = null;
  let attribute = null;
  tokens.forEach(([type, text], index) => {
    if (type === 'tag') {
      // Tag tokens are starts ('<name', '</name') and ends ('>', '/>'), adjacent ones merged:
      // attributes follow when the token ends with the start of an element
      const start = /<([^\s/>!?<]+)$/.exec(text);
      element = start ? start[1] : null;
      attribute = null;
    } else if (type === 'attr') {
      attribute = text;
    } else if (type === 'value' && element && attribute === 'href') {
      const [prefix, local] = element.includes(':') ? element.split(':') : ['', element];
      const closed = text.length > 1 && text.endsWith(text[0]);
      if (closed && (local === 'import' || local === 'include') && prefixes.has(prefix)) {
        const path = resolveStylesheet(text.slice(1, -1), base);
        if (path) references.set(index, path);
      }
      attribute = null;
    }
  });
  return references;
}

// The prefixes bound to the XSLT namespace ('' for the default namespace), 'xsl' when none is found
function xsltPrefixes(tokens) {
  const prefixes = new Set();
  tokens.forEach(([type, text], index) => {
    if (type !== 'attr' || !/^xmlns(:|$)/.test(text)) return;
    const value = tokens[index + 2];
    if (value?.[0] === 'value' && value[1].slice(1, -1) === XSLT_NAMESPACE) {
      prefixes.add(text.includes(':') ? text.slice(6) : '');
    }
  });
  if (prefixes.size === 0) prefixes.add('xsl');
  return prefixes;
}
