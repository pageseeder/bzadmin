/**
 * Renders a small SVG donut chart from comma-separated values.
 *
 * <donut-chart values="12.5,40,47.5" labels="Used,Free,Unallocated" center="100" center-label="GB"></donut-chart>
 *
 * Slices start at 12 o'clock and go clockwise. They are filled with `--chart-slice-N` (N from 1)
 * and outlined with `--chart-border`. Each slice has a tooltip with its label, value and
 * percentage. Pointing at a slice fades the others. A faint gradient, lighter at the top, lies over
 * the slices (`.chart-sheen` in the CSS), without taking the pointer.
 *
 * The hole has a radius of 0.6 of the chart's, or `hole` (from `0`, a pie without a hole, to `0.85`).
 * `center` (such as a total, `1,234`) and `center-label` (`requests`) are written in the hole, for
 * the eyes only: the element's label, or the page, gives the same.
 *
 * Without any value above zero, nothing is drawn but the text in the hole, unless `empty-ring` is set:
 * a grey ring (`--chart-empty`) then stands for the chart.
 */

const SVG = 'http://www.w3.org/2000/svg';

// Slightly smaller than the viewBox so that the border is not clipped
const RADIUS = 0.95;

// The radius of the hole, as a share of the radius, unless given; the largest, so that a ring stays visible
const HOLE = 0.6;
const MAX_HOLE = 0.85;

// The size of the text in the hole, in units of the radius, and the share of its width it may fill
const CENTER_SIZE = 0.34;
const LABEL_SIZE = 0.19;
const CENTER_FILL = 0.85;

let nextChartId = 0;

function toList(value) {
  return value ? value.split(',').map((s) => s.trim()) : [];
}

function point(angle, radius) {
  return `${(radius * Math.cos(angle)).toFixed(4)} ${(radius * Math.sin(angle)).toFixed(4)}`;
}

/** A slice from one angle to another, to the centre or, with a hole, to its inner radius. */
function slicePath(start, end, inner) {
  const large = end - start > Math.PI ? 1 : 0;
  const outer = `M ${point(start, RADIUS)} A ${RADIUS} ${RADIUS} 0 ${large} 1 ${point(end, RADIUS)}`;
  if (inner <= 0) return `${outer} L 0 0 Z`;
  return `${outer} L ${point(end, inner)} A ${inner} ${inner} 0 ${large} 0 ${point(start, inner)} Z`;
}

/** The whole disc, or the whole ring with a hole (even-odd). */
function wholePath(inner) {
  const circle = (r, sweep) => `M ${r} 0 A ${r} ${r} 0 1 ${sweep} ${-r} 0 A ${r} ${r} 0 1 ${sweep} ${r} 0 Z`;
  return inner > 0 ? `${circle(RADIUS, 1)} ${circle(inner, 0)}` : circle(RADIUS, 1);
}

function element(name, attributes = {}) {
  const node = document.createElementNS(SVG, name);
  Object.entries(attributes).forEach(([key, value]) => node.setAttribute(key, String(value)));
  return node;
}

class DonutChart extends HTMLElement {
  static observedAttributes = ['values', 'labels', 'hole', 'center', 'center-label', 'empty-ring'];

  #id = (nextChartId += 1);

  connectedCallback() {
    this.#render();
  }

  attributeChangedCallback() {
    if (this.isConnected) this.#render();
  }

  #render() {
    const values = toList(this.getAttribute('values')).map((v) => Math.max(Number(v) || 0, 0));
    const labels = toList(this.getAttribute('labels'));
    const given = this.hasAttribute('hole') ? Number(this.getAttribute('hole')) : HOLE;
    const hole = Math.min(Math.max(Number.isFinite(given) ? given : HOLE, 0), MAX_HOLE);
    const inner = hole * RADIUS;
    const total = values.reduce((sum, v) => sum + v, 0);
    const svg = element('svg', { viewBox: '-1 -1 2 2', role: 'img' });
    const descriptions = [];
    let angle = -Math.PI / 2;
    values.forEach((value, index) => {
      const pct = total > 0 ? (value * 100) / total : 0;
      const description = `${labels[index] ? `${labels[index]}: ` : ''}${value} (${pct.toFixed(1)}%)`;
      descriptions.push(description);
      if (value === 0) return;
      let d;
      if (value === total) {
        d = wholePath(inner);
      } else {
        const end = angle + (value / total) * 2 * Math.PI;
        d = slicePath(angle, end, inner);
        angle = end;
      }
      const slice = element('path', { class: 'donut-chart-slice', d, 'fill-rule': 'evenodd' });
      slice.setAttribute('vector-effect', 'non-scaling-stroke');
      slice.style.fill = `var(--chart-slice-${index + 1})`;
      slice.style.stroke = 'var(--chart-border)';
      const title = element('title');
      title.textContent = description;
      slice.append(title);
      svg.append(slice);
    });
    if (total === 0 && this.hasAttribute('empty-ring')) {
      svg.append(element('path', { class: 'donut-chart-empty', d: wholePath(inner), 'fill-rule': 'evenodd' }));
    }
    if (total > 0) {
      // The light from above, over every slice: one gradient for the whole disc or ring
      const id = `donut-chart-${this.#id}-sheen`;
      const gradient = element('linearGradient', { id, x1: 0, x2: 0, y1: 0, y2: 1 });
      gradient.append(
        element('stop', { class: 'chart-sheen-top', offset: 0 }),
        element('stop', { class: 'chart-sheen-middle', offset: 0.55 }),
        element('stop', { class: 'chart-sheen-bottom', offset: 1 })
      );
      const defs = element('defs');
      defs.append(gradient);
      svg.append(
        defs,
        element('path', { class: 'chart-sheen', d: wholePath(inner), 'fill-rule': 'evenodd', fill: `url(#${id})` })
      );
    }
    const center = hole > 0 ? this.getAttribute('center') : null;
    if (center) {
      const label = this.getAttribute('center-label');
      // Smaller for long values, to stay inside the hole (digits are about 0.6 em wide)
      const size = Math.min(CENTER_SIZE, (2 * inner * CENTER_FILL) / (center.length * 0.6));
      const value = element('text', {
        class: 'donut-chart-center',
        x: 0,
        y: label ? 0.02 : size * 0.35,
        'font-size': size.toFixed(3),
        'text-anchor': 'middle'
      });
      value.textContent = center;
      svg.append(value);
      if (label) {
        const caption = element('text', {
          class: 'donut-chart-center-label',
          x: 0,
          y: 0.02 + LABEL_SIZE * 1.2,
          'font-size': LABEL_SIZE,
          'text-anchor': 'middle'
        });
        caption.textContent = label;
        svg.append(caption);
      }
    }
    svg.setAttribute('aria-label', descriptions.join(', '));
    this.replaceChildren(svg);
  }
}

export default DonutChart;
