import { clearFlash, copy, flash, on } from '../lib/dom.js';
import { fetchDocument, post, reloadFragment } from '../lib/http.js';

const page = document.querySelector('.page-bzadmin-application');
if (page) {
  const details = page.querySelector('#application-details');
  // Replace the rows, totals, key metrics, scope, packages and start only, so that the sortable table keeps
  // its current sort; the whole table when its columns changed (a status code returned for the first time).
  // Returns whether the statistics were replaced; not when `current` says that a later request replaces them.
  const reloadStatistics = async (url, button, current = () => true) => {
    const table = page.querySelector('.statistics-table');
    if (!table) return false;
    try {
      const doc = await fetchDocument(url);
      if (!current()) return false;
      const fetched = doc.querySelector('.statistics-table');
      const tbody = fetched?.tBodies[0];
      if (!tbody) throw new Error(`No statistics in ${url}`);
      if (fetched.dataset.columns !== table.dataset.columns) {
        table.closest('.table-scroll').replaceWith(document.adoptNode(fetched.closest('.table-scroll')));
      } else {
        table.closest('sortable-table').replaceRows(tbody);
        // The totals are in the footer, which is not sorted
        if (fetched.tFoot && table.tFoot) table.tFoot.replaceWith(document.adoptNode(fetched.tFoot));
      }
      // The key metrics, and when the statistics started (changed by a reset)
      for (const id of ['#statistics-metrics', '#statistics-since']) {
        const fetchedPart = doc.querySelector(id);
        if (fetchedPart) page.querySelector(id)?.replaceWith(document.adoptNode(fetchedPart));
      }
      // The scope of the table, a status: updated in place, so that its change is announced
      const scope = page.querySelector('#statistics-scope');
      const fetchedScope = doc.querySelector('#statistics-scope');
      if (scope && fetchedScope) {
        scope.textContent = fetchedScope.textContent;
        scope.hidden = fetchedScope.hidden;
      }
      // The packages, without replacing the list itself, which may have the focus
      const packages = page.querySelector('#statistics-package');
      const fetchedPackages = doc.querySelector('#statistics-package');
      if (packages && fetchedPackages) {
        // The selection first: moving the options empties the fetched list
        const selected = fetchedPackages.value;
        packages.replaceChildren(...[...fetchedPackages.options].map((option) => document.adoptNode(option)));
        packages.value = selected;
      }
      clearFlash(button);
      return true;
    } catch (error) {
      if (current()) flash(button, `Unable to load statistics: ${error.message}`, { type: 'error' });
      return false;
    }
  };

  // Refresh statistics table
  on(page, 'click', '#refresh-statistics', (event, button) => {
    reloadStatistics(button.dataset.href, button);
  });

  // The package filter applies as soon as a package is selected: its button is for pages without script
  const enhanceFilter = () => {
    const button = page.querySelector('#statistics-filter button[type="submit"]');
    if (button) button.hidden = true;
  };
  enhanceFilter();

  // Filter the rows by package: the statistics of the package, then Refresh and the address keep it.
  // Only the last selection applies, when arrow keys change the selection quickly.
  let filtering = 0;
  const filter = async (form) => {
    filtering += 1;
    const request = filtering;
    const refresh = page.querySelector('#refresh-statistics');
    const select = form.elements.namedItem('package');
    const selected = select.value;
    const withPackage = (href) => {
      const url = new URL(href, location.href);
      if (selected) url.searchParams.set('package', selected);
      else url.searchParams.delete('package');
      return url.href;
    };
    const url = withPackage(refresh.dataset.href);
    if (!(await reloadStatistics(url, select, () => request === filtering))) return;
    refresh.dataset.href = url;
    history.replaceState(null, '', withPackage(location.href));
  };
  // Security view: a command to test from outside, to paste in a terminal
  on(page, 'click', '.security-command-copy', (event, button) =>
    copy(button, button.closest('.security-command').querySelector('code'))
  );

  on(page, 'change', '#statistics-package', (event, select) => filter(select.form));
  on(page, 'submit', '#statistics-filter', (event, form) => {
    event.preventDefault();
    filter(form);
  });

  // Reset statistics (POST), then reload the table
  on(page, 'click', '#reset-statistics', async (event, button) => {
    if (!confirm('Reset all statistics data?')) return;
    try {
      await post(button.dataset.href);
    } catch (error) {
      flash(button, `Unable to reset statistics: ${error.message}`, { type: 'error' });
      return;
    }
    reloadStatistics(page.querySelector('#refresh-statistics').dataset.href, button);
  });

  // When switching between the overview, the performance, the status codes and the libraries
  on(page, 'click', '.secondary-nav a', async (event, link) => {
    event.preventDefault();
    const doc = await reloadFragment(link.href, '#application-details', details, {
      anchor: link.closest('.page-header'),
      error: 'Unable to load application details'
    });
    if (!doc) return;
    enhanceFilter();
    for (const choice of page.querySelectorAll('.secondary-nav a')) {
      choice.classList.toggle('active', choice === link);
      if (choice === link) choice.setAttribute('aria-current', 'page');
      else choice.removeAttribute('aria-current');
    }
    history.replaceState(null, '', link.href);
  });

  // Fallback for browsers without Invoker Commands (`commandfor` / `command="show-modal"`)
  if (!('command' in HTMLButtonElement.prototype)) {
    on(page, 'click', 'button[commandfor]', (event, button) => {
      document.getElementById(button.getAttribute('commandfor'))?.showModal();
    });
  }
}
