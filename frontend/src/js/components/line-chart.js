/**
 * Renders a live SVG area chart of one or more series, fed with `push()`.
 *
 * <line-chart capacity="100" min="0" max="100" series="2"></line-chart>
 *
 * chart.push(total, used); // one value per series
 *
 * Each series keeps the last `capacity` values, newest on the right. The line and gradient
 * use `--chart-series-N-line` (N from 1). Missing (`null`) values leave a gap and no current dot.
 */

import { summarizeHistory } from '../lib/chart-history.js';
import { chartPath } from '../lib/chart-path.js';

const SVG = 'http://www.w3.org/2000/svg';

let nextChartId = 0;

function svgElement(name, attributes = {}) {
  const element = document.createElementNS(SVG, name);
  for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
  return element;
}

function gradient(id, colour) {
  const fill = svgElement('linearGradient', { id, x2: 0, y2: 1 });
  fill.append(
    svgElement('stop', { offset: 0, 'stop-color': colour, 'stop-opacity': 0.38 }),
    svgElement('stop', { offset: 1, 'stop-color': colour, 'stop-opacity': 0.03 })
  );
  return fill;
}

function toInteger(value, fallback) {
  const n = Number.parseInt(value, 10);
  return Number.isNaN(n) || n < 1 ? fallback : n;
}

function toNumber(value, fallback) {
  const n = value === null ? NaN : Number(value);
  return Number.isNaN(n) ? fallback : n;
}

class LineChart extends HTMLElement {
  static observedAttributes = ['capacity', 'series', 'min', 'max'];

  #id = (nextChartId += 1);
  #data = null;
  #frame = 0;
  #count = 0;

  connectedCallback() {
    this.#render();
  }

  disconnectedCallback() {
    cancelAnimationFrame(this.#frame);
    this.#frame = 0;
  }

  attributeChangedCallback(name) {
    // Changing the shape of the data discards it
    if (name === 'capacity' || name === 'series') {
      this.#data = null;
      this.#count = 0;
    }
    if (this.isConnected) this.#schedule();
  }

  get capacity() {
    return toInteger(this.getAttribute('capacity'), 100);
  }

  /**
   * Append one value per series, dropping the oldest values once the chart is full.
   *
   * @param {...(number|null)} values
   */
  push(...values) {
    this.#series().forEach((buffer, index) => {
      const value = values[index];
      buffer.push(value === null || value === undefined || !Number.isFinite(Number(value)) ? null : Number(value));
      buffer.shift();
    });
    this.#count = Math.min(this.#count + 1, this.capacity);
    this.#schedule();
  }

  /** Clear all values. */
  clear() {
    this.#data = null;
    this.#count = 0;
    this.#schedule();
  }

  #series() {
    if (!this.#data) {
      const count = toInteger(this.getAttribute('series'), 1);
      this.#data = Array.from({ length: count }, () => new Array(this.capacity).fill(null));
    }
    return this.#data;
  }

  #schedule() {
    if (!this.#frame && this.isConnected) {
      this.#frame = requestAnimationFrame(() => {
        this.#frame = 0;
        this.#render();
      });
    }
  }

  #render() {
    const min = toNumber(this.getAttribute('min'), 0);
    const max = toNumber(this.getAttribute('max'), 100);
    // Scale only the plot. Dots in the outer SVG stay round at any chart width.
    const svg = svgElement('svg', { 'aria-hidden': true });
    const width = this.capacity - 1;
    const plot = svgElement('svg', { viewBox: `${width ? 0 : -1} 0 ${width || 1} 100`, preserveAspectRatio: 'none' });
    const defs = svgElement('defs');
    const lines = svgElement('g', { class: 'chart-lines' });
    svg.append(defs, plot);
    this.#series().forEach((buffer, index) => {
      const { line, area, currentY } = chartPath(buffer, min, max);
      if (!line) return;
      const colour = `var(--chart-series-${index + 1}-line)`;
      if (area) {
        const id = `bzadmin-chart-${this.#id}-${index}`;
        defs.append(gradient(id, colour));
        plot.append(svgElement('path', { d: area, fill: `url(#${id})` }));
      }
      lines.append(svgElement('path', { d: line, stroke: colour }));
      if (currentY !== null) {
        svg.append(svgElement('circle', { cx: '100%', cy: `${currentY}%`, r: 4 }));
      }
    });
    plot.append(lines);
    this.replaceChildren(svg);
    const history = document.getElementById(this.getAttribute('history-target'));
    if (history) history.textContent = `${this.#count} sample${this.#count === 1 ? '' : 's'}`;
    const table = document.getElementById(this.getAttribute('aria-details'));
    this.#series().forEach((buffer, index) => {
      const row = table?.querySelector(`[data-series="${index}"]`);
      if (!row) return;
      const summary = summarizeHistory(this.#count ? buffer.slice(-this.#count) : []);
      for (const name of ['min', 'max']) {
        const cell = row.querySelector(`[data-history="${name}"]`);
        if (cell) cell.textContent = summary[name] === null ? '—' : `${summary[name].toFixed(1)}%`;
      }
    });
  }
}

export default LineChart;
