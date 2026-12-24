/**
 * Renders an SVG bar chart of sizes from comma-separated values, one bar per label.
 *
 * <bar-chart values="2048,,4096" labels="2026-12-01,2026-12-02,2026-12-03" counts="2,0,1"
 *            marked="2026-12-03" marked-label="Includes archives at their size on disk"></bar-chart>
 *
 * An empty value is a slot without data: it gets a short mark at the baseline and the tooltip
 * "No file", not a zero-height bar, so that the gap is visible. Bars are scaled to the largest
 * value, the label above them; the first and last labels are shown under the axis. The bars whose label is in `marked` get a second fill,
 * named in a legend by `marked-label`. Pointing at a slot, or tapping or clicking it, shows a tooltip
 * above the chart, over the slot, with its label, after the day of the week when it is a date, its size and number of
 * files (`counts`); a tap or click elsewhere, or Escape, hides it. The tooltip is for the eyes only:
 * the element's description gives the data to assistive technology.
 *
 * With `unit="requests"`, the values are numbers of requests: the tooltips and the largest value
 * are counts, and `counts` is not used. With `unit="clients"`, the values are estimated numbers of
 * clients: "about 312 clients". With `unit="events"`, they are numbers of log events.
 *
 * With `unit="requests"` and `interval` (the minutes of a slot, such as `15`), the values are the
 * requests of each slot, drawn as their rate an hour, so that charts of different intervals share
 * a scale: the largest value is "1,200 requests an hour", and a tooltip gives both, "300 requests,
 * 1,200 an hour". `minutes`, in the shape of `values` (or of `stacks` for lines), gives the minutes
 * that a value covers when less than the interval, such as at the ends of a file. Not for stacked bars.
 *
 * With `ticks`, one short label per slot (such as the hour, `00,01,…`), each is shown under its bar
 * in place of the first and last labels.
 *
 * With `series` (names, bottom to top, such as `5xx,4xx,3xx,2xx`) and `stacks` (per slot, separated
 * by `;`, the comma-separated values of the series), each bar is a stack of its series, and `values` is
 * not used: the total of each stack is its value. The series have the fills `--chart-stack-1` (at the
 * bottom) to `--chart-stack-5`, and a legend names them; the tooltip gives the values of the series.
 *
 * With `links` (one URL per slot, separated by spaces, `-` for none), a slot with a URL selects it:
 * a click on its bar, or a second tap on touch screens (the first shows the tooltip), follows the
 * link, as does its tick, which is a link. `link-action` says what it does in the tooltip, after
 * "Click to" or "Tap again to" ("show only this hour"). The links are for pointers only (out of the tab order,
 * inside the image): the page must offer the same links elsewhere, such as in a table of the data.
 *
 * With `scale="log"`, heights are `log(1 + value)` of the largest: small values, such as a few errors
 * among many requests, stay visible. A stack is scaled by its running totals, so that the series at
 * the bottom get the most room.
 *
 * With `type="line"`, the values are joined by a smooth line through the middle of their slots
 * (`chartPath`, as `<line-chart>`), over the same axis, ticks and tooltips: `values` draws one line;
 * `series` and `stacks` one line for each series, not stacked, the tooltip giving the value of each.
 * The line emphasized, the only one or the series named by `emphasis`, is drawn last, in
 * `--chart-line-emphasis` (by default `--chart-line`), with a gradient of `--chart-line` under it;
 * the others in `--chart-line-other`. An empty value is a slot without data: a gap in its line.
 * The slot pointed at has a guide from the axis. There is no legend: the page gives one.
 *
 * Each bar, or stack, has a faint gradient over it, lighter at the top (`.chart-sheen` in the CSS),
 * that does not take the pointer. Pointing at a slot fades the bars of the others.
 *
 * Colours come from classes (`--chart-bar`, `--chart-bar-marked` in the CSS), not `style`, to fit
 * the CSP. The element itself carries `role="img"`, its label and a description of the same data
 * (`aria-describedby` or `aria-details`).
 */

import { chartPath } from '../lib/chart-path.js';
import {
  describeLines,
  describeMax,
  lineValues,
  perHour,
  describeSlot,
  describeStack,
  scaled,
  slotLinks,
  slotValues,
  stackValues,
  toList
} from '../lib/bars.js';

const SVG = 'http://www.w3.org/2000/svg';

// The drawing area, in user units; the SVG scales with the width of the element
const WIDTH = 720;
const HEIGHT = 160;
// The gap between bars, the widest bar and the radius of their tops
const GAP = 2;
const MAX_BAR = 40;
const RADIUS = 6;

function element(name, attributes = {}) {
  const node = document.createElementNS(SVG, name);
  Object.entries(attributes).forEach(([key, value]) => node.setAttribute(key, String(value)));
  return node;
}

let nextChartId = 0;

// The most series of a stacked chart that have their own fill
const MAX_SERIES = 5;
// The least height of a bar, or of a series in a stack, that has a value
const MIN_HEIGHT = 1.5;

/** A bar from `base` (the baseline by default) to its height, with rounded top corners. */
function bar(x, width, height, base = 0) {
  const r = Math.min(RADIUS, width / 2, height - base);
  const top = HEIGHT - height;
  const bottom = HEIGHT - base;
  return [
    `M ${x} ${bottom}`,
    `V ${top + r}`,
    `Q ${x} ${top} ${x + r} ${top}`,
    `H ${x + width - r}`,
    `Q ${x + width} ${top} ${x + width} ${top + r}`,
    `V ${bottom} Z`
  ].join(' ');
}

/** A swatch and its label in the legend. */
function legendItem(swatchClass, label) {
  const item = document.createElement('span');
  item.className = 'bar-chart-legend-item';
  const swatch = document.createElement('span');
  swatch.className = `bar-chart-swatch ${swatchClass}`;
  item.append(swatch, document.createTextNode(label));
  return item;
}

class BarChart extends HTMLElement {
  /** The tooltip of each slot */
  #tips = [];
  /** The URL of each slot, or null */
  #links = [];
  #linkAction = '';
  #svg = null;
  #tip = null;
  #active = -1;
  /** The type of the pointer that pressed the chart last, for the click that follows */
  #pressedBy = '';

  #onDocumentPointer = (event) => {
    if (!this.contains(event.target)) this.#hide();
  };

  #onKey = (event) => {
    if (event.key === 'Escape') this.#hide();
  };

  static observedAttributes = [
    'values',
    'labels',
    'counts',
    'marked',
    'marked-label',
    'unit',
    'ticks',
    'series',
    'stacks',
    'scale',
    'links',
    'link-action',
    'type',
    'emphasis',
    'interval',
    'minutes'
  ];

  connectedCallback() {
    this.#render();
    document.addEventListener('pointerdown', this.#onDocumentPointer);
    document.addEventListener('keydown', this.#onKey);
  }

  disconnectedCallback() {
    document.removeEventListener('pointerdown', this.#onDocumentPointer);
    document.removeEventListener('keydown', this.#onKey);
  }

  /** @returns {number} the slot under the pointer, from its horizontal position */
  #slotAt(event) {
    const rect = this.#svg.getBoundingClientRect();
    if (rect.width <= 0 || this.#tips.length === 0) return -1;
    const i = Math.floor(((event.clientX - rect.left) / rect.width) * this.#tips.length);
    return Math.min(Math.max(i, 0), this.#tips.length - 1);
  }

  /** Shows the tooltip of a slot above the chart, kept inside the element at the edges. */
  #show(i, touch = false) {
    if (i < 0 || !this.#tip) return;
    if (i !== this.#active) {
      this.#svg.children[i + 1]?.classList.add('is-active');
      if (this.#active >= 0) this.#svg.children[this.#active + 1]?.classList.remove('is-active');
      this.#active = i;
    }
    const n = this.#tips.length;
    const tip = this.#tip;
    tip.textContent = this.#tips[i];
    if (this.#links[i] && this.#linkAction) {
      const action = document.createElement('span');
      action.className = 'bar-chart-tip-action';
      action.textContent = `${touch ? 'Tap again' : 'Click'} to ${this.#linkAction}`;
      tip.append(action);
    }
    // Over the middle of the slot, or from its outer edge near the ends of the chart
    const middle = (i + 0.5) / n;
    const start = middle < 0.15;
    const end = middle > 0.85;
    tip.classList.toggle('is-start', start);
    tip.classList.toggle('is-end', end);
    tip.style.left = `${(start ? i / n : end ? (i + 1) / n : middle) * 100}%`;
    // Just above the drawing, clear of the pointer; SVG elements have no offsetTop
    tip.style.top = `${this.#svg.getBoundingClientRect().top - this.getBoundingClientRect().top}px`;
    tip.hidden = false;
  }

  /**
   * Follows the link of a slot as a click on a link of the page would, so that the page can handle it
   * (such as to show the result in place); otherwise the browser navigates.
   */
  #follow(i) {
    const link = document.createElement('a');
    link.href = this.#links[i];
    link.hidden = true;
    this.append(link);
    link.click();
    link.remove();
  }

  #hide() {
    if (this.#tip) this.#tip.hidden = true;
    if (this.#active >= 0) this.#svg?.children[this.#active + 1]?.classList.remove('is-active');
    this.#active = -1;
  }

  #pending = false;

  // Changes made together, such as new labels and values, are drawn once, before the next paint
  attributeChangedCallback() {
    if (!this.isConnected || this.#pending) return;
    this.#pending = true;
    // Unless drawn meanwhile, as on upgrade, whose attributes come before connectedCallback
    queueMicrotask(() => {
      if (this.#pending && this.isConnected) this.#render();
    });
  }

  #id = (nextChartId += 1);

  #render() {
    this.#pending = false;
    const labels = toList(this.getAttribute('labels'));
    const line = this.getAttribute('type') === 'line';
    // Lines are not filled: as many as given
    const series = toList(this.getAttribute('series')).slice(0, line ? undefined : MAX_SERIES);
    const stacks = series.length > 0 ? stackValues(this.getAttribute('stacks'), labels.length, series.length) : null;
    let values = stacks
      ? stacks.map((stack) => stack.reduce((sum, v) => sum + v, 0))
      : slotValues(labels, toList(this.getAttribute('values')));
    const scale = this.getAttribute('scale') === 'log' ? 'log' : 'linear';
    const counts = toList(this.getAttribute('counts')).map((c) => Number(c) || 0);
    const marked = new Set(toList(this.getAttribute('marked')));
    const unit = this.getAttribute('unit') ?? 'size';
    const ticks = toList(this.getAttribute('ticks'));
    const links = slotLinks(this.getAttribute('links'), labels.length);
    // A line for each series, null in a slot without data; or one line of the values
    let lines = line ? (stacks ? lineValues(this.getAttribute('stacks'), labels.length, series.length) : [values]) : [];
    // Requests by interval: the counts kept for the tooltips, their rates an hour drawn
    const interval = Number(this.getAttribute('interval'));
    const hourly = unit === 'requests' && interval > 0 && (line || !stacks);
    const counted = line ? lines : [values];
    let minutes = [];
    if (hourly) {
      const given = stacks
        ? lineValues(this.getAttribute('minutes'), labels.length, series.length)
        : [slotValues(labels, toList(this.getAttribute('minutes')))];
      minutes = counted.map((_, j) => labels.map((_, i) => given[j]?.[i] || interval));
      const rates = counted.map((l, j) => l.map((v, i) => perHour(v, minutes[j][i])));
      if (line) lines = rates;
      else values = rates[0];
    }
    const emphasis = stacks ? series.indexOf(this.getAttribute('emphasis')) : 0;
    const max = line
      ? Math.max(0, ...lines.flat().filter((v) => v !== null))
      : Math.max(0, ...values.filter((v) => v !== null));

    // Stretched to the width of the element at a fixed height: the radius of the tops stays small
    const svg = element('svg', {
      viewBox: `0 0 ${WIDTH} ${HEIGHT}`,
      preserveAspectRatio: 'none',
      'aria-hidden': 'true',
      focusable: 'false'
    });
    if (links.some(Boolean)) svg.classList.add('bar-chart-linked');
    svg.append(element('line', { class: 'bar-chart-grid', x1: 0, x2: WIDTH, y1: 0.5, y2: 0.5 }));
    const tips = [];
    // The gradient over the bars, one for the chart, from the top of each bar to its foot
    const sheen = `bar-chart-${this.#id}-sheen`;
    let sheens = 0;
    const slot = labels.length > 0 ? WIDTH / labels.length : WIDTH;
    const width = Math.max(Math.min(slot - GAP, MAX_BAR), 1);
    labels.forEach((label, i) => {
      const value = values[i];
      const x = i * slot + (slot - width) / 2;
      const group = element('g', { class: links[i] ? 'bar-chart-slot is-linked' : 'bar-chart-slot' });
      if (line && stacks) {
        tips.push(
          describeLines(
            label,
            counted.map((l) => l[i]),
            series,
            unit,
            minutes.map((m) => m[i])
          )
        );
      } else if (stacks) {
        tips.push(describeStack(label, stacks[i], series, unit === 'events' ? unit : 'requests'));
      } else {
        tips.push(describeSlot(label, counted[0][i], counts[i] ?? 0, unit, minutes[0]?.[i]));
      }
      // The whole height of the slot shows the tooltip, however short the bar
      group.append(element('rect', { class: 'bar-chart-hit', x: i * slot, y: 0, width: slot, height: HEIGHT }));
      if (line) {
        // The guide of the slot pointed at; the lines are drawn over all the slots
        const middle = (i + 0.5) * slot;
        group.append(element('line', { class: 'bar-chart-guide', x1: middle, x2: middle, y1: 0, y2: HEIGHT }));
        svg.append(group);
        return;
      }
      // An hour without requests or clients is a mark at the baseline too: a sliver would read as a few
      if (value === null || (unit !== 'size' && value === 0)) {
        group.append(element('rect', { class: 'bar-chart-empty', x, y: HEIGHT - 2, width, height: 2 }));
      } else if (stacks) {
        // Each series from the running total below it, the top one rounded, each at least a sliver
        const last = stacks[i].findLastIndex((v) => v > 0);
        let total = 0;
        let base = 0;
        stacks[i].forEach((v, j) => {
          if (v === 0) return;
          total += v;
          const height = Math.max(scaled(total, max, scale) * (HEIGHT - 1), base + MIN_HEIGHT);
          const cls = `bar-chart-stack bar-chart-stack-${j + 1}`;
          const d =
            j === last
              ? bar(x, width, height, base)
              : `M ${x} ${HEIGHT - base} V ${HEIGHT - height} H ${x + width} V ${HEIGHT - base} Z`;
          group.append(element('path', { class: cls, d }));
          base = height;
        });
        group.append(element('path', { class: 'chart-sheen', d: bar(x, width, base), fill: `url(#${sheen})` }));
        sheens += 1;
      } else {
        // At least a sliver, so that a small day is not mistaken for a day without a file
        const height = max > 0 ? Math.max(scaled(value, max, scale) * (HEIGHT - 1), MIN_HEIGHT) : MIN_HEIGHT;
        const cls = marked.has(label) ? 'bar-chart-bar bar-chart-marked' : 'bar-chart-bar';
        group.append(element('path', { class: cls, d: bar(x, width, height) }));
        group.append(element('path', { class: 'chart-sheen', d: bar(x, width, height), fill: `url(#${sheen})` }));
        sheens += 1;
      }
      svg.append(group);
    });
    svg.append(element('line', { class: 'bar-chart-axis', x1: 0, x2: WIDTH, y1: HEIGHT - 0.5, y2: HEIGHT - 0.5 }));
    if (sheens > 0) {
      // After the slots, whose index is that of their element (after the grid)
      const gradient = element('linearGradient', { id: sheen, x1: 0, x2: 0, y1: 0, y2: 1 });
      gradient.append(
        element('stop', { class: 'chart-sheen-top', offset: 0 }),
        element('stop', { class: 'chart-sheen-middle', offset: 0.55 }),
        element('stop', { class: 'chart-sheen-bottom', offset: 1 })
      );
      const defs = element('defs');
      defs.append(gradient);
      svg.append(defs);
    }
    if (line) {
      // In units of slots across and of 0 (top) to 100 (axis) down, as chartPath draws them
      const plot = element('svg', {
        class: 'bar-chart-plot',
        width: WIDTH,
        height: HEIGHT - 1,
        viewBox: `-0.5 0 ${Math.max(labels.length, 1)} 100`,
        preserveAspectRatio: 'none',
        overflow: 'visible'
      });
      // The line emphasized last, over the others
      const order = lines.map((_, j) => j).filter((j) => j !== emphasis);
      if (emphasis >= 0) order.push(emphasis);
      order.forEach((j) => {
        const { line: d, area } = chartPath(
          lines[j].map((v) => (v === null ? null : scaled(v, max, scale))),
          0,
          1
        );
        if (j === emphasis && area) {
          const id = `bar-chart-${this.#id}-fill`;
          const fill = element('linearGradient', { id, x1: 0, x2: 0, y1: 0, y2: 1 });
          fill.append(
            element('stop', { class: 'bar-chart-fill-top', offset: 0 }),
            element('stop', { class: 'bar-chart-fill-bottom', offset: 1 })
          );
          const defs = element('defs');
          defs.append(fill);
          plot.append(defs, element('path', { class: 'bar-chart-area', d: area, fill: `url(#${id})` }));
        }
        if (d)
          plot.append(element('path', { class: j === emphasis ? 'bar-chart-line is-emphasis' : 'bar-chart-line', d }));
      });
      svg.append(plot);
    }

    const top = document.createElement('div');
    top.className = 'bar-chart-max';
    const largest = describeMax(max, unit, hourly);
    top.textContent = scale === 'log' ? `${largest}, log scale` : largest;
    const parts = [top, svg];
    if (ticks.length > 0) {
      // A label under each bar, in slots as wide as those of the bars
      const row = document.createElement('div');
      row.className = 'bar-chart-ticks';
      labels.forEach((_, i) => {
        // A link for pointers: the page offers the same links in the tab order
        const tick = document.createElement(links[i] ? 'a' : 'span');
        if (links[i]) {
          tick.href = links[i];
          tick.tabIndex = -1;
        }
        tick.textContent = ticks[i] ?? '';
        row.append(tick);
      });
      parts.push(row);
    } else if (labels.length > 1) {
      // The first and last labels under the axis, so that the bars can be placed without hovering
      const range = document.createElement('div');
      range.className = 'bar-chart-range';
      const first = document.createElement('span');
      first.textContent = labels[0];
      const last = document.createElement('span');
      last.textContent = labels[labels.length - 1];
      range.append(first, last);
      parts.push(range);
    }
    const legendLabel = this.getAttribute('marked-label');
    if (stacks && !line) {
      // The series from the top, as they are stacked
      const legend = document.createElement('div');
      legend.className = 'bar-chart-legend';
      for (let j = series.length - 1; j >= 0; j--) legend.append(legendItem(`bar-chart-stack-${j + 1}`, series[j]));
      parts.push(legend);
    } else if (legendLabel && values.some((v, i) => v !== null && marked.has(labels[i]))) {
      const legend = document.createElement('div');
      legend.className = 'bar-chart-legend';
      legend.append(legendItem('bar-chart-marked', legendLabel));
      parts.push(legend);
    }
    // The tooltip, on pointing (mouse, pen) or on a tap or click (touch too)
    const tip = document.createElement('div');
    tip.className = 'bar-chart-tip';
    tip.hidden = true;
    tip.setAttribute('aria-hidden', 'true');
    parts.push(tip);
    svg.addEventListener('pointermove', (event) => {
      if (event.pointerType !== 'touch') this.#show(this.#slotAt(event));
    });
    svg.addEventListener('pointerleave', (event) => {
      if (event.pointerType !== 'touch') this.#hide();
    });
    // Some versions of iOS Safari give a tap's click the pointer type "mouse", or none: the press
    // that starts it tells the truth
    svg.addEventListener('pointerdown', (event) => {
      this.#pressedBy = event.pointerType;
    });
    svg.addEventListener('click', (event) => {
      const i = this.#slotAt(event);
      const touch = (this.#pressedBy || event.pointerType) === 'touch';
      this.#pressedBy = '';
      // A click selects at once; a tap shows the tooltip first, and selects when it is shown
      if (i >= 0 && this.#links[i] && (!touch || i === this.#active)) this.#follow(i);
      else this.#show(i, touch);
    });
    this.#svg = svg;
    this.#tip = tip;
    this.#tips = tips;
    this.#links = links;
    this.#linkAction = this.getAttribute('link-action') ?? '';
    this.#active = -1;
    this.replaceChildren(...parts);
  }
}

export default BarChart;
