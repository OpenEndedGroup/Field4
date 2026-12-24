# Trace real quantifier elimination in a Field box

Run [the Kotlin example](qe-box.kt) in a box. The panel uses the same static resource route as Field's iframe demo. No extra service or package is required. Edit the input and use Ctrl/⌘ Enter. The source ribbon belongs to the last compilation until you submit the next edit. Save the sentence in the Kotlin box if you want to keep it across reruns.

The worker emits one record per derivation as it computes. Playback follows the recorded order at a readable rate, independent of worker speed. Stop cancels the worker. Pause freezes playback. End selects the last available step. The thin vertical stroke marks the cursor. Arcs run from earlier parents to later results. Bar heights encode log expression length. In Branch growth, select the last step and inspect the fan of cases. The lower graph shows up to two generations of ancestry. Scroll horizontally for wide layers. Numbered parent links include dependencies between nodes on the same layer. Select any row to read the unabridged expression.

## Getting the data back into Field

In the same host box in Electron, after running the display, use the following on demand.

```kotlin
val tracePage = outputIframe("elimination")
tracePage.waitFor("window.qeTrace && !window.qeTrace.snapshot().running")
    .thenCompose { tracePage.evaluate("window.qeTrace.snapshot()") }
    .thenAccept { println(it) }
```

The [live iframe bridge](LIVE_OUTPUT_IFRAME.md) requires one Electron tab for the document. In a browser use JSON ↓ instead. The panel also exposes window.qeTrace.compile(sentence) and window.qeTrace.select(id). The former starts a fresh worker, cancels the old one and returns immediately. No AI tools are exposed.

Each snapshot has source, nodes, at, ancestors, running, result and error. Node IDs start at 1 in emission order. Each record gives its rule, text, earlier parent IDs, and optionally a half-open UTF-16 span in source. Take the union of reachable spans to recover the highlighted text. Parents describe operational dependencies, including rejected cases and guards. They need not form a minimal proof. Arithmetic normalization has comparison-level granularity. Internal products and individual terms of a generated formula are not separate nodes.

## Scope

This is a purpose-built virtual substitution engine. Use a quantifier prefix with distinct names, then Boolean combinations of real polynomial comparisons. See Syntax in the panel. The engine works from the innermost binder out. For each polynomial it branches on quadratic and linear leading coefficients, tests the left tail, every guarded real root, and the interval immediately to its right. It evaluates signs at a root by clearing squared denominators and using sign-guarded squaring. To the right, the first nonzero Taylor coefficient gives the sign. A universal step conjoins guarded implications. An existential step disjoins guarded witnesses. Sparse polynomials use BigInt coefficients. Simplification is deliberately limited.

The degree in the variable being eliminated must be at most two at each step. Earlier substitutions can raise that degree. There is no CAD fallback. Errors and budget stops keep the partial trace with a null result. Limits include 2,048 input characters, powers through 32, 3,000 records, 900,000 trace text characters, polynomial work limits and a 12-second worker timeout. A partial trace is not a verdict.

Run `node tools/qe-test.cjs` from the repository root. For a browser check, open /qe-trace.html on Field's server. In Moving root, selecting the discriminant should light the binder and equality alone. Select End and check that the second comparison also lights. Degree boundary should stop with a degree diagnostic. Compile another example to verify recovery.
