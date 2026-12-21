import { flash, on } from '../lib/dom.js';
import { toBerliozPath } from '../lib/berlioz-path.js';
import { keepFocus } from '../lib/focus.js';
import { postControl, reloadFragment } from '../lib/http.js';
import { switchViews } from '../lib/views.js';

// The Services page, and the page of the service matching a URL
const page = document.querySelector('.page-bzadmin-services, .page-bzadmin-services-lookup');
if (page) {
  const details = page.querySelector('#services-details');

  // When reloading the services
  on(page, 'submit', '#reload-services', async (event, form) => {
    event.preventDefault();
    const button = form.querySelector('button');
    const restoreFocus = keepFocus();
    button.disabled = true;
    try {
      const { authorized, applied, services } = await postControl(form);
      if (!authorized) {
        flash(button, 'Services not reloaded: requires the permission to operate', { type: 'error' });
        return;
      }
      if (!applied.includes('services')) {
        flash(button, 'Services not reloaded: Berlioz did not apply berlioz-reload', { type: 'error' });
        return;
      }
      // Show the services Berlioz now runs, in the current grouping
      const shown = await reloadFragment(location.href, '#services-details', details, {
        anchor: button,
        error: 'Unable to load services'
      });
      if (services === 'reload-failed') {
        flash(button, 'Reload failed: Berlioz keeps running the last valid services', { type: 'error' });
      } else if (shown) {
        flash(button, 'Services reloaded');
      }
    } catch (error) {
      flash(button, `Unable to reload services: ${error.message}`, { type: 'error' });
    } finally {
      button.disabled = false;
      restoreFocus();
    }
  });

  // When resetting the ETag seed: every response gets a new ETag, also after a restart
  on(page, 'submit', '#reset-etags', async (event, form) => {
    event.preventDefault();
    if (
      !confirm(
        'Reset the ETags? Every browser, proxy and CDN will download every response of the services again ' +
          'instead of revalidating it. The new seed is kept after a restart.'
      )
    ) {
      return;
    }
    const button = form.querySelector('button[type="submit"]');
    const restoreFocus = keepFocus();
    button.disabled = true;
    try {
      const { authorized, applied, etagsSaved } = await postControl(form);
      if (!authorized) {
        flash(button, 'ETags not reset: requires the permission to operate', { type: 'error' });
      } else if (!applied.includes('etags')) {
        flash(button, 'ETags not reset: Berlioz did not apply berlioz-reload', { type: 'error' });
      } else {
        const note = form.querySelector('#reset-etags-note');
        if (note) {
          note.textContent = etagsSaved
            ? 'Last reset just now'
            : 'Reset until the application restarts: WEB-INF is not writable';
        }
        flash(button, etagsSaved ? 'ETags reset' : 'ETags reset until the application restarts');
      }
    } catch (error) {
      flash(button, `Unable to reset ETags: ${error.message}`, { type: 'error' });
    } finally {
      button.disabled = false;
      restoreFocus();
    }
  });

  // When looking up the service matching a URL
  on(page, 'submit', '#service-lookup', async (event, form) => {
    event.preventDefault();
    const input = form.elements.url;
    input.value = toBerliozPath(input.value, form.dataset);
    const url = new URL(form.getAttribute('action'), location.href);
    url.search = new URLSearchParams(new FormData(form));
    const doc = await reloadFragment(url, '#service-lookup-result', page.querySelector('#service-lookup-result'), {
      anchor: form,
      error: 'Unable to find the service'
    });
    // The lookup page shows the same view with the result
    if (doc) history.replaceState(null, '', url);
  });

  // When changing the view (grouping or lookup)
  switchViews(page, details, { error: 'Unable to load services' });

  // Fallback for browsers without Invoker Commands (`commandfor` / `command="show-modal"`)
  if (!('command' in HTMLButtonElement.prototype)) {
    on(page, 'click', 'button[commandfor]', (event, button) => {
      document.getElementById(button.getAttribute('commandfor'))?.showModal();
    });
  }
}
