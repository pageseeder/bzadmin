import { adminConfig } from '../lib/admin-login.js';
import { clearFlash, flash, on } from '../lib/dom.js';
import { fetchDocument, postControl, reloadFragment } from '../lib/http.js';
import { passwordLength, randomPassword } from '../lib/password.js';

const page = document.querySelector('.page-bzadmin-config');
if (page) {
  const details = page.querySelector('#config-details');

  /**
   * Post a reload, then show the configuration Berlioz now uses in the current view, with the result.
   *
   * @param {HTMLFormElement} form
   * @param {string} scope the scope that must be applied, e.g. 'config'
   * @param {string} done the message when it was applied
   */
  const reload = async (form, scope, done) => {
    const button = form.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
      const { authorized, applied, services, configuration } = await postControl(form);
      if (!authorized) {
        flash(button, 'Not reloaded: requires the permission to operate', { type: 'error' });
        return;
      }
      if (!applied.includes(scope)) {
        flash(button, 'Not reloaded: Berlioz did not apply berlioz-reload', { type: 'error' });
        return;
      }
      const shown = await reloadFragment(location.href, '#config-details', details, {
        anchor: button,
        error: 'Unable to load configuration'
      });
      const failed = [
        applied.includes('config') &&
          configuration === 'reload-failed' &&
          'the configuration (Berlioz keeps the last valid one)',
        applied.includes('services') &&
          services === 'reload-failed' &&
          'the services (Berlioz keeps running the last valid ones)'
      ].filter(Boolean);
      if (failed.length) {
        flash(button, `Reload of ${failed.join(' and of ')} failed`, { type: 'error', timeout: 10000 });
      } else if (shown) {
        flash(button, done.replace('{applied}', applied.join(', ')));
      }
    } catch (error) {
      flash(button, `Unable to reload: ${error.message}`, { type: 'error' });
    } finally {
      button.disabled = false;
    }
  };

  // When reloading the global configuration only
  on(page, 'submit', '#reload-configuration', (event, form) => {
    event.preventDefault();
    reload(form, 'config', 'Configuration reloaded');
  });

  // When reloading the rules of the redirect filters (Redirects view): each filter loads them on its next request
  on(page, 'submit', '#reload-redirects', async (event, form) => {
    event.preventDefault();
    const button = form.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
      const { authorized, applied } = await postControl(form);
      if (!authorized) {
        flash(button, 'Rules not reloaded: requires the permission to operate', { type: 'error' });
        return;
      }
      if (!applied.includes('redirects')) {
        flash(button, 'Rules not reloaded: no filter with a config file', { type: 'error' });
        return;
      }
      // Show the filters with their pending reload
      const shown = await reloadFragment(location.href, '#config-details', details, {
        anchor: button,
        error: 'Unable to load the redirect filters'
      });
      if (shown) flash(button, 'Rules reloaded on the next request through each filter');
    } catch (error) {
      flash(button, `Unable to reload rules: ${error.message}`, { type: 'error' });
    } finally {
      button.disabled = false;
    }
  });

  // When reloading the configuration, the services, the XSLT cache and the redirect rules (not the ETags)
  on(page, 'submit', '#reload-all', (event, form) => {
    event.preventDefault();
    const question =
      'Reload the configuration and the services, clear the XSLT cache and reload the redirect rules? ' +
      'The ETags are kept.';
    if (confirm(question)) reload(form, 'config', 'Reloaded ({applied})');
  });

  // When showing or hiding a password (Login view): the button is pressed while the password shows
  on(page, 'click', '.password-reveal', (event, button) =>
    reveal(button, button.getAttribute('aria-pressed') !== 'true')
  );

  // When generating a password (Login view): shown, so that it can be kept
  on(page, 'click', '#password-hash-generate', (event, button) => {
    const form = button.form;
    const length = form.querySelector('#password-hash-length');
    length.value = String(passwordLength(length.value));
    form.elements.password.value = randomPassword(Number(length.value));
    reveal(form.querySelector('.password-reveal'), true);
    clearFlash(form.querySelector('button[type="submit"]'));
  });

  // When making a password hash (Login view): the password stays in its field, to be copied
  on(page, 'submit', '#password-hash', async (event, form) => {
    event.preventDefault();
    const button = form.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
      const doc = await fetchDocument(form.action, 'application/xml', {
        method: 'POST',
        body: new URLSearchParams({ password: form.elements.password.value })
      });
      const hash = doc.querySelector('password-hash')?.getAttribute('hash');
      if (!hash) throw new Error('no hash in the response');
      clearFlash(button);
      const result = page.querySelector('#password-hash-result');
      result.querySelector('#password-hash-config').textContent = adminConfig(form.dataset.username, hash);
      result.hidden = false;
    } catch (error) {
      flash(button, hashError(error), { type: 'error' });
    } finally {
      button.disabled = false;
    }
  });

  on(page, 'click', '#password-hash-copy', (event, button) =>
    copy(button, page.querySelector('#password-hash-config'))
  );
  on(page, 'click', '#password-hash-copy-password', (event, button) =>
    copy(button, page.querySelector('#password-hash-password'))
  );

  // When switching between the global properties and the deployment
  on(page, 'click', '.secondary-nav a', async (event, link) => {
    event.preventDefault();
    const doc = await reloadFragment(link.href, '#config-details', details, {
      anchor: link.closest('.page-header'),
      error: 'Unable to load configuration'
    });
    if (!doc) return;
    // The control buttons depend on the view: the Redirects view reloads the rules
    const controls = doc.querySelector('#config-controls');
    if (controls) page.querySelector('#config-controls')?.replaceChildren(...document.adoptNode(controls).childNodes);
    for (const choice of page.querySelectorAll('.secondary-nav a')) {
      choice.classList.toggle('active', choice === link);
      if (choice === link) choice.setAttribute('aria-current', 'page');
      else choice.removeAttribute('aria-current');
    }
    history.replaceState(null, '', link.href);
  });
}

/**
 * Shows or hides the password of the field that a reveal button controls.
 *
 * @param {HTMLButtonElement} button a `.password-reveal` button
 * @param {boolean} shown whether the password shows
 */
function reveal(button, shown) {
  const field = document.getElementById(button.getAttribute('aria-controls'));
  field.type = shown ? 'text' : 'password';
  button.setAttribute('aria-pressed', String(shown));
  button.querySelector('svg-icon')?.setAttribute('name', shown ? 'eye-slash' : 'eye');
  // The password can be copied while it shows
  const copier = button.parentElement.querySelector('#password-hash-copy-password');
  if (copier) copier.hidden = !shown;
}

/**
 * Copies the text of an element or the value of a field, or selects it when the clipboard refuses.
 *
 * @param {HTMLElement} button
 * @param {HTMLElement} source a field or an element with text
 */
async function copy(button, source) {
  const field = source instanceof HTMLInputElement;
  try {
    await navigator.clipboard.writeText(field ? source.value : source.textContent);
    flash(button, 'Copied');
  } catch {
    // Select it instead, to copy by hand
    if (field) {
      source.select();
    } else {
      getSelection().selectAllChildren(source);
    }
    flash(button, 'Unable to copy: selected instead', { type: 'error' });
  }
}

/**
 * @param {Error & {status?: number}} error
 * @returns {string} why no hash was made
 */
function hashError(error) {
  switch (error.status) {
    case 400:
      return 'Not hashed: the password is empty or longer than 1024 characters';
    case 403:
      return 'Not hashed: requires the permission to operate';
    case 429:
      return 'Not hashed: the server is making another hash, try again';
    default:
      return `Unable to make the hash: ${error.message}`;
  }
}
