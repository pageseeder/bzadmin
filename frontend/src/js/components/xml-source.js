/**
 * Highlights the XML source in the `<code>` element it contains.
 *
 * <xml-source><pre><code>&lt;document level="portable"&gt;…</code></pre></xml-source>
 *
 * The text is replaced by spans with the classes `xml-tag`, `xml-attr`, `xml-value`,
 * `xml-comment`, `xml-cdata`, `xml-pi` and `xml-entity`, built with `textContent` (no markup is
 * parsed). Sources longer than `MAX_LENGTH` characters are left as text.
 *
 * With `stylesheet` (the path of an XSLT source, as on the XSLT page) and `link` (the URL of the
 * source view, to which `?path=` is appended), the `href` values of `xsl:import` and `xsl:include`
 * that refer to a stylesheet of the XSLT page are links to its source.
 */

import { tokenize } from '../lib/xml-tokens.js';
import { stylesheetReferences } from '../lib/xslt-refs.js';

const MAX_LENGTH = 512 * 1024;

class XmlSource extends HTMLElement {
  connectedCallback() {
    const code = this.querySelector('code');
    if (!code || this.hasAttribute('highlighted')) return;
    const source = code.textContent;
    if (source.length > MAX_LENGTH) return;
    const tokens = tokenize(source);
    const base = this.getAttribute('stylesheet');
    const link = this.getAttribute('link');
    const references = base && link ? stylesheetReferences(tokens, base) : new Map();
    const fragment = document.createDocumentFragment();
    for (const [index, [type, text]] of tokens.entries()) {
      const path = references.get(index);
      if (path) {
        const a = document.createElement('a');
        a.className = `xml-${type}`;
        a.href = `${link}?path=${encodeURIComponent(path)}`;
        a.textContent = text;
        fragment.append(a);
      } else if (type) {
        const span = document.createElement('span');
        span.className = `xml-${type}`;
        span.textContent = text;
        fragment.append(span);
      } else {
        fragment.append(text);
      }
    }
    code.replaceChildren(fragment);
    this.setAttribute('highlighted', '');
  }
}

export default XmlSource;
