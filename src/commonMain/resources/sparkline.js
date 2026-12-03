// Sparklines as text for plain-JS pages: the twin of `sparkline` in
// src/commonMain/kotlin/afield/ui/visualization/Sparkline.kt. The characters draw as a chart in any
// text set in 'Iosevka Web', which takes them from Field Spark (tools/fonts/build_field_spark.py).
// SparklinesTest holds these constants to the generator's.

export const SPARK_BAR_BASE = 0xE900;
export const SPARK_BAR_LEVELS = 32;
export const SPARK_GAP = SPARK_BAR_BASE + SPARK_BAR_LEVELS + 1;
export const SPARK_LINE_BASE = 0xEA00;
export const SPARK_LINE_LEVELS = 16;

const finiteOrNull = v => (v === null || v === undefined || !Number.isFinite(Number(v))) ? null : Number(v);

/**
 * `values` as a sparkline string: a bar per value, or with `{style: "line"}` a line through them.
 * The chart spans `min`..`max`, by default the values' own range; a missing value leaves a gap.
 */
export function sparkline(values, { style = "bars", min = null, max = null } = {}) {
    const xs = Array.from(values || [], finiteOrNull);
    const finite = xs.filter(v => v !== null);
    if (!finite.length) return String.fromCharCode(SPARK_GAP).repeat(xs.length);
    const lo = min ?? Math.min(...finite), hi = max ?? Math.max(...finite);
    const level = (v, levels) => hi <= lo ? Math.floor(levels / 2) : Math.min(levels, Math.max(0, Math.round((v - lo) / (hi - lo) * levels)));
    let out = "";
    if (style === "line") {
        const top = SPARK_LINE_LEVELS - 1;
        if (xs.length === 1) out += String.fromCharCode(SPARK_LINE_BASE + (SPARK_LINE_LEVELS + 1) * level(xs[0], top));
        for (let i = 0; i < xs.length - 1; i++) {
            const a = xs[i], b = xs[i + 1];
            out += String.fromCharCode(a === null || b === null ? SPARK_GAP : SPARK_LINE_BASE + SPARK_LINE_LEVELS * level(a, top) + level(b, top));
        }
    } else {
        for (const x of xs) out += String.fromCharCode(x === null ? SPARK_GAP : SPARK_BAR_BASE + level(x, SPARK_BAR_LEVELS));
    }
    return out;
}

/** The largest of each of `bins` consecutive slices of `values`, so a long series fits a short spark and keeps its spikes. */
export function binnedMax(values, bins) {
    const xs = Array.from(values || [], Number);
    if (xs.length <= bins) return xs;
    const out = [];
    for (let b = 0; b < bins; b++) {
        const from = Math.floor(b * xs.length / bins), to = Math.floor((b + 1) * xs.length / bins);
        let m = -Infinity;
        for (let i = from; i < to; i++) if (xs[i] > m) m = xs[i];
        out.push(m);
    }
    return out;
}
