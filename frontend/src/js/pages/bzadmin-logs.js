import { clearFlash, dim, flash, on } from '../lib/dom.js';
import { describeMatches, highlightPattern, matches, toFilter, MAX_FILTER } from '../lib/event-filter.js';

/** The most occurrences of the filter highlighted, so that a short filter stays fast. */
const MAX_HIGHLIGHTS = 2000;
import { fetchDocument, post, reloadFragment } from '../lib/http.js';

/** The maximum number of lines of a raw log kept in the page when new lines are added. */
const MAX_LINES = 5000;

// The Recent and Files views, the recent events and a log file on their own page
const page = document.querySelector('.page-bzadmin-logs, .page-bzadmin-logs-recent, .page-bzadmin-logs-raw');
if (page) {
  /** Shows a log file in place of the list of files, and of their size by date, or of the log file shown. */
  const showLog = async (form, id) => {
    form.elements.id.value = id;
    const doc = await reloadFragment(
      `${form.action}?id=${encodeURIComponent(id)}`,
      '#log-content',
      page.querySelector('#log-content'),
      {
        anchor: form.querySelector('[type=submit]'),
        error: 'Unable to load log'
      }
    );
    if (doc) page.querySelector('#log-days')?.remove();
  };

  // When selecting a log file to view
  on(page, 'submit', '#switch-logs', (event, form) => {
    event.preventDefault();
    showLog(form, form.elements.id.value);
  });

  // When opening a log file from the list of files (the link opens its page without script)
  on(page, 'click', '.log-file-link', (event, link) => {
    const form = page.querySelector('#switch-logs');
    if (!form || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) return;
    event.preventDefault();
    showLog(form, link.dataset.id);
  });

  /** Removes a line of a raw log: a span followed by its line feed. */
  const removeLine = (line) => {
    if (line.nextSibling?.nodeType === Node.TEXT_NODE) line.nextSibling.remove();
    line.remove();
  };

  /** A cursor of the file (`identity.position.line`, see LogCursor) moved to the start of a line. */
  const cursorAt = (cursor, line) => cursor.replace(/\.\d+\.\d+$/, `.${line.dataset.position}.${line.dataset.n ?? 0}`);

  /**
   * Fetches lines of a raw log for a form of the log shown.
   *
   * @returns the fetched lines, or null when the file was replaced and is shown again from its end.
   */
  const fetchLines = async (form) => {
    const content = page.querySelector('#log-content');
    const doc = await fetchDocument(`${form.action}?${new URLSearchParams(new FormData(form))}`);
    const fetched = doc.querySelector('#log-content');
    const log = fetched?.querySelector('pre.rawlog');
    if (!log) throw new Error('No log in the response');
    // The file was rotated or truncated: show it again from its end
    if (log.dataset.reset === 'true') {
      content.replaceChildren(...document.adoptNode(fetched).childNodes);
      // A compressed log has no new lines to show
      const anchor = content.querySelector('#follow-log [type=submit]') ?? content.querySelector('pre.rawlog');
      flash(anchor, 'The log file was replaced: showing its end');
      return null;
    }
    return fetched;
  };

  /** Counts the complete lines in a list of line spans. */
  const describe = (lines, kind) => {
    const count = lines.filter((line) => !line.dataset.incomplete).length;
    return count === 0 ? `No ${kind} lines` : `${count} ${kind} line${count === 1 ? '' : 's'}`;
  };

  // When showing the lines added to a raw log since it was loaded (the forms are part of the swapped content)
  on(page, 'submit', '#follow-log', async (event, form) => {
    event.preventDefault();
    const content = page.querySelector('#log-content');
    const button = form.querySelector('[type=submit]');
    dim(content, true);
    try {
      const fetched = await fetchLines(form);
      if (!fetched) return;
      const code = content.querySelector('pre.rawlog code');
      const added = [...fetched.querySelectorAll('pre.rawlog > code > span')];
      // The last line had no line feed yet: it is sent again
      const incomplete = code.lastElementChild;
      if (incomplete?.dataset.incomplete) removeLine(incomplete);
      code.append(...document.adoptNode(fetched.querySelector('pre.rawlog code')).childNodes);
      // Drop the oldest lines: the earlier lines are then read from the first line kept
      if (code.children.length > MAX_LINES) {
        for (let count = code.children.length; count > MAX_LINES; count--) removeLine(code.firstElementChild);
        const earlier = content.querySelector('#earlier-log');
        earlier.elements.before.value = cursorAt(form.elements.cursor.value, code.firstElementChild);
        earlier.hidden = false;
      }
      form.elements.cursor.value = fetched.querySelector('#follow-log').elements.cursor.value;
      // Keep the button in view, under the new lines
      button.scrollIntoView({ block: 'nearest' });
      flash(button, describe(added, 'new'));
    } catch (error) {
      flash(button, `Unable to load new lines: ${error.message}`, { type: 'error' });
    } finally {
      dim(content, false);
    }
  });

  // When showing the lines of a raw log before the first one shown
  on(page, 'submit', '#earlier-log', async (event, form) => {
    event.preventDefault();
    const content = page.querySelector('#log-content');
    // The messages go after the text, so that the button stays in place
    const text = form.querySelector('p > span');
    dim(content, true);
    try {
      const fetched = await fetchLines(form);
      if (!fetched) return;
      const code = content.querySelector('pre.rawlog code');
      const added = [...fetched.querySelectorAll('pre.rawlog > code > span')];
      code.prepend(...document.adoptNode(fetched.querySelector('pre.rawlog code')).childNodes);
      // Drop the newest lines: the new lines are then read from the first line dropped (a compressed
      // log has no new lines: the page shows them again when it is reloaded)
      if (code.children.length > MAX_LINES) {
        const follow = content.querySelector('#follow-log');
        let line;
        for (let count = code.children.length; count > MAX_LINES; count--) {
          line = code.lastElementChild;
          removeLine(line);
        }
        if (follow) follow.elements.cursor.value = cursorAt(follow.elements.cursor.value, line);
      }
      const before = fetched.querySelector('#earlier-log').elements.before.value;
      form.elements.before.value = before;
      // The first line of the file is shown
      clearFlash(text);
      if (!before) form.hidden = true;
      flash(before ? text : content.querySelector('pre.rawlog'), describe(added, 'earlier'));
    } catch (error) {
      flash(text, `Unable to load earlier lines: ${error.message}`, { type: 'error' });
    } finally {
      dim(content, false);
    }
  });

  /**
   * The texts of a recent event that the filter matches: the full logger and thread names (the
   * tooltip of the logger), the message, and the throwable with its causes and stack.
   */
  const eventTexts = (row) => {
    const [, logger, , message] = row.cells;
    if (!logger || !message) return [];
    const texts = [logger.title];
    for (const node of message.childNodes) {
      if (node.nodeType === Node.TEXT_NODE) texts.push(node.textContent);
    }
    for (const part of message.querySelectorAll('.throwable > summary, .throwable > pre')) texts.push(part.textContent);
    return texts;
  };

  /**
   * Highlights the occurrences of the filter in the rows shown, with the CSS Custom Highlight API
   * (`::highlight(event-filter)`): ranges over the text, so the rows are not changed, as they would
   * be by wrapping the occurrences in `<mark>`. Without the API, nothing is highlighted.
   */
  const highlightEvents = (rows, filter) => {
    if (!window.CSS?.highlights || typeof Highlight === 'undefined') return;
    const pattern = highlightPattern(filter);
    if (!pattern) {
      CSS.highlights.delete('event-filter');
      return;
    }
    const ranges = [];
    for (const row of rows) {
      for (const cell of [row.cells[1], row.cells[3]]) {
        if (!cell) continue;
        const walker = document.createTreeWalker(cell, NodeFilter.SHOW_TEXT);
        for (let node = walker.nextNode(); node; node = walker.nextNode()) {
          for (const match of node.data.matchAll(pattern)) {
            if (ranges.length === MAX_HIGHLIGHTS) break;
            const range = new Range();
            range.setStart(node, match.index);
            range.setEnd(node, match.index + match[0].length);
            ranges.push(range);
          }
        }
      }
    }
    CSS.highlights.set('event-filter', new Highlight(...ranges));
  };

  /**
   * Shows only the recent events that match the filter, and says how many; the rows keep their
   * place, so the sort and open stack traces are kept.
   */
  const filterEvents = () => {
    const input = page.querySelector('#filter-events');
    const status = page.querySelector('#filter-events-status');
    const tbody = page.querySelector('table.events tbody');
    if (!input || !status || !tbody) return;
    const filter = toFilter(input.value);
    const shown = [];
    for (const row of tbody.rows) {
      const match = matches(eventTexts(row), filter);
      row.hidden = !match;
      if (match) shown.push(row);
    }
    highlightEvents(shown, filter);
    status.textContent = describeMatches(shown.length, tbody.rows.length, input.value);
  };

  /** Keeps the filter in the address, without a new history entry. */
  const rememberFilter = (value) => {
    const url = new URL(window.location.href);
    if (value.trim()) url.searchParams.set('q', value);
    else url.searchParams.delete('q');
    if (url.href !== window.location.href) window.history.replaceState(window.history.state, '', url);
  };

  // The filter of the recent events: shown only with script, from the filter in the address
  const filterInput = page.querySelector('#filter-events');
  if (filterInput && page.querySelector('table.events')) {
    filterInput.closest('.events-filter').hidden = false;
    const q = new URL(window.location.href).searchParams.get('q');
    if (q) {
      filterInput.value = q.slice(0, MAX_FILTER);
      filterEvents();
    }
    let pending;
    const apply = () => {
      clearTimeout(pending);
      filterEvents();
      rememberFilter(filterInput.value);
    };
    filterInput.addEventListener('input', () => {
      clearTimeout(pending);
      pending = setTimeout(apply, 200);
    });
    filterInput.addEventListener('keydown', (event) => {
      if (event.key !== 'Escape' || !filterInput.value) return;
      event.preventDefault();
      filterInput.value = '';
      apply();
    });
  }

  /**
   * Reloads the recent events, their key metrics and the note on the capture threshold. Only the
   * rows of the table are replaced, so that the sortable table keeps its current sort.
   */
  const reloadEvents = async () => {
    const button = page.querySelector('#refresh-events');
    const table = page.querySelector('table.events');
    if (!button || !table) return;
    dim(table, true);
    try {
      const doc = await fetchDocument(button.dataset.href);
      const tbody = doc.querySelector('table.events tbody');
      if (!tbody) throw new Error('No events in the response');
      table.closest('sortable-table').replaceRows(tbody);
      // The filter stays in effect until cleared
      filterEvents();
      for (const selector of ['#recent-metrics', '#recent-threshold-note']) {
        const fetched = doc.querySelector(selector);
        if (fetched) page.querySelector(selector)?.replaceWith(document.adoptNode(fetched));
      }
      clearFlash(button);
    } catch (error) {
      flash(button, `Unable to load events: ${error.message}`, { type: 'error' });
    } finally {
      dim(table, false);
    }
  };

  // When refreshing the recent events
  on(page, 'click', '#refresh-events', reloadEvents);

  // When changing the capture threshold of the recent events (the form is part of the swapped content);
  // the levels of the application's loggers do not change
  on(page, 'submit', '#set-threshold', async (event, form) => {
    event.preventDefault();
    const threshold = form.elements.threshold.value;
    try {
      await post(form.action, { threshold });
      flash(form, `Capture threshold changed to ${threshold}`);
      await reloadEvents();
    } catch (error) {
      flash(form, `Unable to change the capture threshold to ${threshold}: ${error.message}`, { type: 'error' });
    }
  });
}
