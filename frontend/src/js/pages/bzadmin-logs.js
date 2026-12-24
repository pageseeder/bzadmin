import { announce, clearFlash, copy, dim, flash, isPlainClick, on } from '../lib/dom.js';
import { describeMatches, highlightPattern, isProblem, matches, toFilter, MAX_FILTER } from '../lib/event-filter.js';
import { eventSlots } from '../lib/event-slots.js';
import { keepFocus } from '../lib/focus.js';

/** The most occurrences of the filter highlighted, so that a short filter stays fast. */
const MAX_HIGHLIGHTS = 2000;
import { fetchDocument, post, reloadFragment, swapFragment } from '../lib/http.js';
import { loadLogSize, loadLogWide, saveLogSize, saveLogWide, toLogSize } from '../lib/log-display.js';
import { regroup, toInterval } from '../lib/trend-interval.js';

/** The maximum number of lines of a raw log kept in the page when new lines are added. */
const MAX_LINES = 5000;

// The Recent, Files and Requests views, the recent events and a log file on their own page
const page = document.querySelector(
  '.page-bzadmin-logs, .page-bzadmin-logs-recent, .page-bzadmin-logs-raw, .page-bzadmin-logs-requests'
);
if (page) {
  /**
   * Shows the text size and width of the raw log, kept on the page so that they stay when another
   * file is shown, in their controls, which are part of the swapped content.
   */
  const showLogOptions = () => {
    const options = page.querySelector('.rawlog-options');
    if (!options) return;
    options.querySelector('#rawlog-size').value = page.dataset.rawlogSize;
    options.querySelector('#rawlog-wide').checked = page.dataset.rawlogWide === 'true';
    options.hidden = false;
  };
  page.dataset.rawlogSize = loadLogSize();
  page.dataset.rawlogWide = loadLogWide();
  showLogOptions();

  // Requests view: copy a client address, to look it up elsewhere, or the URL of a path on this host, to test it.
  // The origin is prepended, not resolved: a path such as '//host/x' stays on this host
  on(page, 'click', '.request-copy', (event, button) => {
    const value = button.closest('td').querySelector('a');
    copy(button, value, button.dataset.copy === 'url' ? location.origin + value.textContent : undefined);
  });

  // When choosing the text size of the raw log
  on(page, 'change', '#rawlog-size', (event, select) => {
    page.dataset.rawlogSize = toLogSize(select.value);
    saveLogSize(select.value);
  });

  // When showing the raw log at the width of the window, or of the page
  on(page, 'change', '#rawlog-wide', (event, checkbox) => {
    page.dataset.rawlogWide = checkbox.checked;
    saveLogWide(checkbox.checked);
  });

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
    if (!doc) return;
    page.querySelector('#log-days')?.remove();
    showLogOptions();
  };

  // When selecting a log file to view
  on(page, 'submit', '#switch-logs', (event, form) => {
    event.preventDefault();
    showLog(form, form.elements.id.value);
  });

  // When opening a log file from the list of files (the link opens its page without script)
  on(page, 'click', '.log-file-link', (event, link) => {
    const form = page.querySelector('#switch-logs');
    if (!form || !isPlainClick(event)) return;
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
      showLogOptions();
      // A compressed log has no new lines to show
      const anchor = content.querySelector('#follow-log [type=submit]') ?? content.querySelector('pre.rawlog');
      flash(anchor, 'The log file was replaced: showing its end');
      return null;
    }
    return fetched;
  };

  /** The control to focus when the one used is gone: Show new lines, or the log of a compressed file. */
  const logFocus = () =>
    page.querySelector('#follow-log [type=submit]') ?? page.querySelector('#log-content pre.rawlog');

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
    const restoreFocus = keepFocus();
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
      restoreFocus(logFocus());
    }
  });

  // When showing the lines of a raw log before the first one shown
  on(page, 'submit', '#earlier-log', async (event, form) => {
    event.preventDefault();
    const content = page.querySelector('#log-content');
    // The messages go after the text, so that the button stays in place
    const text = form.querySelector('p > span');
    const restoreFocus = keepFocus();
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
      // Without earlier lines, the button is gone: the start of the file is at the top of the log
      restoreFocus(content.querySelector('pre.rawlog'));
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
   * Draws the recent events by time and level, from the rows of the table: those that the filters show,
   * over the time of all of them. Without any event, there is no chart.
   */
  const drawEvents = () => {
    const section = page.querySelector('#events-chart');
    const tbody = page.querySelector('table.events tbody');
    if (!section || !tbody) return;
    const rows = [...tbody.rows];
    const { now, offset, captured } = section.dataset;
    const slots = eventSlots(
      // The time of an event is the sort key of its first cell, its level the class of its row
      rows.map((row) => ({ time: Number(row.cells[0]?.dataset.sort), level: row.className, shown: !row.hidden })),
      { now: Number(now), offset: Number(offset) || 0, replaced: Number(captured) > rows.length }
    );
    section.hidden = !slots;
    if (!slots) return;
    const chart = section.querySelector('bar-chart');
    for (const name of ['labels', 'series', 'stacks']) chart.setAttribute(name, slots[name]);
    section.querySelector('#events-chart-note').textContent = slots.note;
  };

  /**
   * Shows only the recent events that match the filters (the text, and only the warnings and errors
   * when the box is checked), and says how many; the rows keep their place, so the sort and open stack traces are kept.
   */
  const filterEvents = () => {
    const input = page.querySelector('#filter-events');
    const problemsOnly = page.querySelector('#filter-events-problems')?.checked ?? false;
    const status = page.querySelector('#filter-events-status');
    const tbody = page.querySelector('table.events tbody');
    if (!input || !status || !tbody) return;
    const filter = toFilter(input.value);
    const shown = [];
    for (const row of tbody.rows) {
      // The level of an event is a class of its row
      const match = (!problemsOnly || [...row.classList].some(isProblem)) && matches(eventTexts(row), filter);
      row.hidden = !match;
      if (match) shown.push(row);
    }
    highlightEvents(shown, filter);
    drawEvents();
    status.textContent = describeMatches(shown.length, tbody.rows.length, input.value, problemsOnly);
  };

  /** Keeps the filters in the address, without a new history entry. */
  const rememberFilters = (value, problemsOnly) => {
    const url = new URL(window.location.href);
    if (value.trim()) url.searchParams.set('q', value);
    else url.searchParams.delete('q');
    if (problemsOnly) url.searchParams.set('level', 'warn');
    else url.searchParams.delete('level');
    if (url.href !== window.location.href) window.history.replaceState(window.history.state, '', url);
  };

  // The filters of the recent events: shown only with script, from the filters in the address
  const filterInput = page.querySelector('#filter-events');
  if (filterInput && page.querySelector('table.events')) {
    filterInput.closest('.events-filter').hidden = false;
    const problemsInput = page.querySelector('#filter-events-problems');
    const { searchParams } = new URL(window.location.href);
    filterInput.value = (searchParams.get('q') ?? '').slice(0, MAX_FILTER);
    problemsInput.checked = searchParams.get('level') === 'warn';
    if (filterInput.value || problemsInput.checked) filterEvents();
    else drawEvents();
    let pending;
    const apply = () => {
      clearTimeout(pending);
      filterEvents();
      rememberFilters(filterInput.value, problemsInput.checked);
    };
    problemsInput.addEventListener('change', apply);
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
      // When they were read, for the chart
      const chart = page.querySelector('#events-chart');
      if (chart) Object.assign(chart.dataset, doc.querySelector('#events-chart')?.dataset);
      // The filters stay in effect until cleared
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
    // The feedback goes on the line of the note, which says the new threshold, so that the form does not move
    const anchor = page.querySelector('.recent-events-note .info-button') ?? form;
    try {
      await post(form.action, { threshold });
      flash(anchor, 'Capture threshold updated');
      await reloadEvents();
    } catch (error) {
      flash(anchor, `Unable to change the capture threshold to ${threshold}: ${error.message}`, { type: 'error' });
    }
  });

  /**
   * Shows the analysis of a request log in place of the view, and puts its file and filters in the
   * address, so that a reload, the Back button and a shared link show the same analysis. A response
   * that is not OK (an invalid filter, a file that is gone, too many reads) is opened as a page,
   * which explains it.
   */
  const showRequests = async (url, anchor, push = true) => {
    const view = page.querySelector('#request-log-view');
    if (!view) return;
    const restoreFocus = keepFocus();
    dim(view, true);
    try {
      await swapFragment(url, '#request-log-view', view);
      // The form keeps the focus; a filter followed from the counts leads to the new results
      restoreFocus(view.querySelector('#request-log h2') ?? view.querySelector('#request-log'));
      announce('Requests analysed');
      clearFlash(anchor);
      if (push) history.pushState({ requests: true }, '', url);
    } catch (error) {
      if (error.status) window.location.assign(url);
      else flash(anchor, `Unable to analyse requests: ${error.message}`, { type: 'error' });
    } finally {
      dim(view, false);
    }
  };

  // When analysing a log file with the filters of the form
  on(page, 'submit', '#request-log-form', (event, form) => {
    event.preventDefault();
    const params = new URLSearchParams(new FormData(form));
    // Blank filters and the default number of requests stay out of the address
    for (const [name, value] of [...params]) {
      if (value.trim() === '' || (name === 'rows' && value === '1000')) params.delete(name);
    }
    showRequests(`${form.action}?${params}`, form.querySelector('[type=submit]'));
  });

  // When showing every log file or only the request logs: the selector is reloaded, without analysing
  on(page, 'change', '#request-log-all', async (event, checkbox) => {
    const form = checkbox.form;
    const select = form.querySelector('#request-log-file');
    const selected = select.value;
    const url = checkbox.checked ? `${form.action}?all=true` : form.action;
    if (
      await reloadFragment(url, '#request-log-file', select, {
        anchor: checkbox.closest('label'),
        error: 'Unable to list the log files'
      })
    ) {
      if ([...select.options].some((option) => option.value === selected)) select.value = selected;
    }
  });

  // When clearing the filters: the same file is analysed again without them
  on(page, 'click', '#request-log-clear', (event, link) => {
    if (!isPlainClick(event)) return;
    event.preventDefault();
    const form = link.closest('form');
    for (const input of form.querySelectorAll('.request-log-filters input[type=text]')) input.value = '';
    for (const select of form.querySelectorAll('.request-log-filters select')) select.selectedIndex = 0;
    form.requestSubmit();
  });

  // When adding a filter from a value of the counts, or removing the filters
  on(page, 'click', '#request-log a[href*="/logs/requests"]', (event, link) => {
    if (!isPlainClick(event)) return;
    event.preventDefault();
    showRequests(link.href, page.querySelector('#request-log-form [type=submit]') ?? link);
  });

  // Back and Forward between analyses
  window.addEventListener('popstate', (event) => {
    if (event.state?.requests || page.querySelector('#request-log-view')) {
      showRequests(window.location.href, page.querySelector('#request-log-form [type=submit]'), false);
    }
  });
}

// Trends view: the days are shown as soon as one is checked, or another log chosen
const trendForm = document.querySelector('.page-bzadmin-logs-trends #trend-form');
if (trendForm) {
  trendForm.querySelector('.trend-form-actions').hidden = true;
  trendForm.addEventListener('change', () => {
    dim(document.querySelector('#request-trend'), true);
    trendForm.requestSubmit();
  });
}

// Trends: the requests by the interval chosen, regrouped in the page from the slots of 5 minutes, remembered in this browser
const trendRequests = document.querySelector('.trend-requests');
if (trendRequests) {
  const INTERVAL_KEY = 'bzadmin.trend-interval';
  const charts = [...trendRequests.querySelectorAll('bar-chart')];
  // The attributes of each chart as the page gives them, by 5 minutes
  const original = new Map(
    charts.map((chart) => [
      chart,
      Object.fromEntries(
        ['labels', 'ticks', 'values', 'stacks', 'series'].map((name) => [name, chart.getAttribute(name)])
      )
    ])
  );
  const showInterval = (interval) => {
    charts.forEach((chart) => {
      const attributes = regroup(original.get(chart), 5, interval);
      Object.entries(attributes).forEach(([name, value]) => chart.setAttribute(name, value));
      chart.setAttribute(
        'aria-label',
        chart.getAttribute('aria-label').replace(/by \d+ minutes/, `by ${interval} minutes`)
      );
    });
    trendRequests.querySelector('#trend-requests-interval').textContent = String(interval);
  };
  let stored = null;
  try {
    stored = globalThis.localStorage.getItem(INTERVAL_KEY);
  } catch {
    // Storage blocked: by 5 minutes
  }
  const interval = toInterval(stored);
  const switcher = trendRequests.querySelector('.trend-interval-switch');
  switcher.querySelector(`input[value="${interval}"]`).checked = true;
  switcher.hidden = false;
  showInterval(interval);
  switcher.addEventListener('change', (event) => {
    const chosen = toInterval(event.target.value);
    showInterval(chosen);
    try {
      if (chosen === 5) globalThis.localStorage.removeItem(INTERVAL_KEY);
      else globalThis.localStorage.setItem(INTERVAL_KEY, String(chosen));
    } catch {
      // Storage blocked or full: the choice lasts until the page is left
    }
  });
}
