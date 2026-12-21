import { announce, isPlainClick, on } from './dom.js';
import { reloadFragment } from './http.js';

/**
 * Switch between the views of a page without loading it again: the links of its secondary
 * navigation replace the content of `target` with that of the view, and update the address.
 *
 * @param {Element} page
 * @param {Element} target the element with the content of the view, with an id
 * @param {object} options
 * @param {string} options.error prefix of the error message, e.g. 'Unable to load services'
 * @param {(doc: Document) => void} [options.onLoad] called with the fetched page, once its view is shown
 */
export function switchViews(page, target, { error, onLoad }) {
  on(page, 'click', '.secondary-nav a', async (event, link) => {
    if (!isPlainClick(event)) return;
    event.preventDefault();
    const doc = await reloadFragment(link.href, `#${target.id}`, target, {
      anchor: link.closest('.page-header'),
      error
    });
    if (!doc) return;
    onLoad?.(doc);
    for (const choice of page.querySelectorAll('.secondary-nav a')) {
      choice.classList.toggle('active', choice === link);
      if (choice === link) choice.setAttribute('aria-current', 'page');
      else choice.removeAttribute('aria-current');
    }
    history.replaceState(null, '', link.href);
    announce(`${link.textContent.trim()} view shown`);
  });
}
