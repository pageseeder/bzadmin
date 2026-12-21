/**
 * Keep the keyboard focus through an operation that disables or replaces the control that started
 * it: browsers move the focus to the body when the focused element is disabled, hidden or removed,
 * so that the next Tab starts again from the top of the page.
 *
 * Call it before the operation, then call the returned function once the content is in place and
 * the control enabled again. It does nothing when the focus was not lost, or was moved elsewhere
 * in the meantime. Otherwise the focus goes, in order of preference, to the same element, to the
 * element which replaced it (with the same `id`), or to `fallback`.
 *
 * @param {Document} [doc]
 * @returns {(fallback?: HTMLElement|null) => void}
 */
export function keepFocus(doc = document) {
  const focused = doc.activeElement;
  // A control already disabled is that of an operation in progress, which restores the focus itself
  if (!focused || focused === doc.body || !canFocus(focused)) return () => {};
  return (fallback = null) => {
    const current = doc.activeElement;
    // Browsers may only move the focus from a control hidden or disabled when the page is next rendered
    const lost = !current || current === doc.body || (current === focused && !canFocus(focused));
    if (!lost) return;
    const same = [focused, focused.id ? doc.getElementById(focused.id) : null].find(canFocus);
    // The same control is where the user left it: do not scroll
    if (same) same.focus({ preventScroll: true });
    else if (fallback?.isConnected) focusOn(fallback);
  };
}

/**
 * Move the focus to an element, such as a heading, which may not be a control: it can then be
 * focused by script, without a stop in the tab order.
 *
 * @param {HTMLElement} element
 */
export function focusOn(element) {
  if (element.tabIndex < 0 && !element.hasAttribute('tabindex')) element.setAttribute('tabindex', '-1');
  element.focus();
}

function canFocus(element) {
  return Boolean(element?.isConnected && !element.disabled && element.checkVisibility());
}
