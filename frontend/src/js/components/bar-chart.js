/**
 * Renders an SVG bar chart of sizes from comma-separated values, one bar per label.
 *
 * <bar-chart values="2048,,4096" labels="2026-12-01,2026-12-02,2026-12-03" counts="2,0,1"
 *            marked="2026-12-03" marked-label="Includes compressed files (size on disk)"></bar-chart>
 *
 * An empty value is a slot without data: it gets a short mark at the baseline and the tooltip
 * "No file", not a zero-height bar, so that the gap is visible. Bars are scaled to the largest
 * value, the label above them; the first and last labels are shown under the axis. The bars whose label is in `marked` get a second fill,
 * named in a legend by `marked-label`. Each slot has an SVG `<title>` with its label, size and
 * number of files (`counts`).
 *
 * With `unit="requests"`, the values are numbers of requests: the tooltips and the largest value
 * are counts, and `counts` is not used.
 *
 * With `ticks`, one short label per slot (such as the hour, `00,01,…`), each is shown under its bar
 * in place of the first and last labels.
 *
 * Colours come from classes (`--chart-bar`, `--chart-bar-marked` in the CSS), not `style`, to fit
 * the CSP. The element itself carries `role="img"`, its label and `aria-details` to the table of
 * the same data.
 */

import { describeMax, describeSlot, slotValues, toList } from '../lib/bars.js';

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

/** A bar from the baseline with rounded top corners. */
function bar(x, width, height) {
  const r = Math.min(RADIUS, width / 2, height);
  const top = HEIGHT - height;
  return [
    `M ${x} ${HEIGHT}`,
    `V ${top + r}`,
    `Q ${x} ${top} ${x + r} ${top}`,
    `H ${x + width - r}`,
    `Q ${x + width} ${top} ${x + width} ${top + r}`,
    `V ${HEIGHT} Z`
  ].join(' ');
}

class BarChart extends HTMLElement {
  static observedAttributes = ['values', 'labels', 'counts', 'marked', 'marked-label', 'unit', 'ticks'];

  connectedCallback() {
    this.#render();
  }

  attributeChangedCallback() {
    if (this.isConnected) this.#render();
  }

  #render() {
    const labels = toList(this.getAttribute('labels'));
    const values = slotValues(labels, toList(this.getAttribute('values')));
    const counts = toList(this.getAttribute('counts')).map((c) => Number(c) || 0);
    const marked = new Set(toList(this.getAttribute('marked')));
    const unit = this.getAttribute('unit') ?? 'size';
    const ticks = toList(this.getAttribute('ticks'));
    const max = Math.max(0, ...values.filter((v) => v !== null));

    // Stretched to the width of the element at a fixed height: the radius of the tops stays small
    const svg = element('svg', {
      viewBox: `0 0 ${WIDTH} ${HEIGHT}`,
      preserveAspectRatio: 'none',
      'aria-hidden': 'true',
      focusable: 'false'
    });
    svg.append(element('line', { class: 'bar-chart-grid', x1: 0, x2: WIDTH, y1: 0.5, y2: 0.5 }));
    const slot = labels.length > 0 ? WIDTH / labels.length : WIDTH;
    const width = Math.max(Math.min(slot - GAP, MAX_BAR), 1);
    labels.forEach((label, i) => {
      const value = values[i];
      const x = i * slot + (slot - width) / 2;
      const group = element('g', { class: 'bar-chart-slot' });
      const title = element('title');
      title.textContent = describeSlot(label, value, counts[i] ?? 0, unit);
      group.append(title);
      // The whole height of the slot shows the tooltip, however short the bar
      group.append(element('rect', { class: 'bar-chart-hit', x: i * slot, y: 0, width: slot, height: HEIGHT }));
      // An hour without requests is a mark at the baseline too: a sliver would read as a few requests
      if (value === null || (unit === 'requests' && value === 0)) {
        group.append(element('rect', { class: 'bar-chart-empty', x, y: HEIGHT - 2, width, height: 2 }));
      } else {
        // At least a sliver, so that a small day is not mistaken for a day without a file
        const height = max > 0 ? Math.max((value / max) * (HEIGHT - 1), 1.5) : 1.5;
        const cls = marked.has(label) ? 'bar-chart-bar bar-chart-marked' : 'bar-chart-bar';
        group.append(element('path', { class: cls, d: bar(x, width, height) }));
      }
      svg.append(group);
    });
    svg.append(element('line', { class: 'bar-chart-axis', x1: 0, x2: WIDTH, y1: HEIGHT - 0.5, y2: HEIGHT - 0.5 }));

    const scale = document.createElement('div');
    scale.className = 'bar-chart-max';
    scale.textContent = describeMax(max, unit);
    const parts = [scale, svg];
    if (ticks.length > 0) {
      // A label under each bar, in slots as wide as those of the bars
      const row = document.createElement('div');
      row.className = 'bar-chart-ticks';
      labels.forEach((_, i) => {
        const tick = document.createElement('span');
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
    if (legendLabel && values.some((v, i) => v !== null && marked.has(labels[i]))) {
      const legend = document.createElement('div');
      legend.className = 'bar-chart-legend';
      const swatch = document.createElement('span');
      swatch.className = 'bar-chart-swatch';
      legend.append(swatch, document.createTextNode(legendLabel));
      parts.push(legend);
    }
    this.replaceChildren(...parts);
  }
}

export default BarChart;
