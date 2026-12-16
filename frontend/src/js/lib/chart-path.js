/**
 * One third of the slope at a sample, for the cubic Bézier control points.
 * Use the gentler adjacent slope, flattening at extrema. This keeps both controls
 * between the samples and in order, so the curve cannot invent a peak or dip.
 */
function handle(before, y, after) {
  if (before == null) return (after - y) / 3;
  if (after == null) return (y - before) / 3;
  const left = y - before;
  const right = after - y;
  return left * right > 0 ? (Math.sign(left) * Math.min(Math.abs(left), Math.abs(right))) / 3 : 0;
}

/**
 * SVG paths for equally spaced samples, with y from 0 (top) to 100 (baseline).
 * Each run closes separately so neither the stroke nor the fill spans a gap.
 *
 * @param {(number|null)[]} values
 * @param {number} min
 * @param {number} max
 */
export function chartPath(values, min, max) {
  const range = max - min || 1;
  const ys = values.map((value) =>
    Number.isFinite(value) ? 100 - (100 * (Math.min(Math.max(value, min), max) - min)) / range : null
  );
  let line = '';
  let area = '';
  let start = 0;
  let run = '';
  let previousHandle = 0;
  ys.forEach((y, x) => {
    if (y === null) return;
    const before = ys[x - 1];
    const after = ys[x + 1];
    if (before == null && after == null) {
      // A round line cap makes an isolated sample visible.
      line += `M${x} ${y}h0`;
      return;
    }
    const offset = handle(before, y, after);
    if (before == null) {
      start = x;
      run = `M${x} ${y}`;
    } else {
      run += `C${(x - 2 / 3).toFixed(3)} ${before + previousHandle} ${(x - 1 / 3).toFixed(3)} ${y - offset} ${x} ${y}`;
    }
    previousHandle = offset;
    if (after == null) {
      line += run;
      area += `${run}V100H${start}Z`;
    }
  });
  return { line, area, currentY: ys.at(-1) ?? null };
}
