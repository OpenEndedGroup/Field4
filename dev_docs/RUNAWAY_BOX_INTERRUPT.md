# Runaway box code: watchdog and interrupt

Box code runs on the Runloop thread. Before this change, a box whose code never returned
(`while (true) {}`, runaway recursion) stopped every frame for good: `stop-all` dispatches on a
Ktor coroutine but its work waits on the blocked Runloop, and the in-Field agent's RunBox could
only time out (`dev_docs/ai/IN_FIELD_AGENT_HARNESS.md`).

Source: `src/jvmMain/kotlin/afield/runtime/lifecycle/BoxInterrupt.kt`.

## How it works

- **Instrumentation.** `KotlinInterface2.evaluate*` calls `BoxBytecode.instrument` just before
  `evaluator.eval`; its interrupt pass rewrites the `.class` entries of the snippet's
  `KJvmCompiledModuleInMemory.compilerOutputFiles` (a mutable sorted map in the current compiler;
  if it ever becomes read-only, a warning is logged once and box code is simply not interruptible)
  with the compiler's shaded ASM: `INVOKESTATIC BoxInterrupt.poll()` at every method entry (not
  `<init>`/`<clinit>`) and before every backward jump or switch. `COMPUTE_MAXS` only: the call
  has no stack effect and is never placed at a label, so stack-map frames stay valid and no class
  loading happens. The shared bytecode pipeline keeps originals weakly and rewrites only when the
  requested pass set changes; see [BOX_BYTECODE_PASSES.md](BOX_BYTECODE_PASSES.md).
- **poll()** is one *opaque* read (`AtomicReference.getOpaque`) and a null check. When a request targets the current thread it
  clears itself and throws `BoxInterruptedError` (an `Error`, so box `catch (e: Exception)` does not
  swallow it). The evaluator reports it as the run's error; Framer and other dispatch already catch
  `Throwable`.
- **Requests** come from the `interrupt-box` RPC (palette "Interrupt Running Box"), from
  `FieldGraphTools.execute` when RunBox times out with box code on the Runloop stack (stage
  `interrupted`), and from the watchdog. `Thread.interrupt()` is only added when the Runloop is
  parked in `sleep`/`wait`/`park` *beneath* box code, because an interrupt flag left on the
  Runloop outside box code would break its idle park.
- **Watchdog** (`afield-runloop-watchdog`, daemon, started by `Runloop.start`): polls
  `Runloop.runLoop.frame` every 100 ms. After `AFIELD_RUNLOOP_WATCHDOG_REPORT_MS` (1500) of no
  frame it logs `warn,runloop,watchdog` with the culprit box and the top of the Runloop stack;
  after `AFIELD_RUNLOOP_WATCHDOG_INTERRUPT_MS` (30000, `0` = never) it requests an interrupt when
  a snippet class is on the stack and the Runloop has spent at least half the allowance on CPU;
  at four times the allowance it interrupts regardless of CPU time. A request is withdrawn as soon as the frame advances, so
  it can never land later in unrelated box code.
- **Naming the culprit.** `RunScope.current()` and `Box.context` are thread-locals, unreadable from
  the watchdog; instead each instrumented class name is recorded against its box label, and the
  innermost matching frame of `Runloop.mainThread.stackTrace` names the box.
- **Per-box allowance.** `Box.watchdog` (seconds, persisted; `0`/infinity = never, null = the
  global `interruptMs`) replaces the interrupt delay for a stall whose *outermost* snippet frame
  belongs to that box, i.e. the run the Runloop entered. Each class record also holds its box
  weakly (`SnippetOrigin.owner`) so the watchdog thread can read the property; it re-reads the
  stack for the allowance at most once a second of a stall (`BoxInterrupt.allowanceFor`).

Switches: one three-way mode, `afield.runtime.lifecycle.BoxInstrumentation`
(`src/jvmMain/kotlin/afield/runtime/lifecycle/BoxInstrumentation.kt`):

| mode | new box code | watchdog |
|---|---|---|
| `watchdog` (default) | instrumented | reports stalls, interrupts after `interruptMs` |
| `instrument` | instrumented: Interrupt Running Box, RunBox's timeout and anything else that reads instrumented code still work | reports stalls only |
| `off` | compiled unchanged | reports stalls, cannot name the box |

Set it from the **box code instrumentation** control in the Runtime section of `/welcome` (persisted as
`FieldPreferences.boxInstrumentation`; the older `boxInterrupt` boolean is still written and is read
when the mode is blank); from code with `BoxInstrumentation.mode = BoxInstrumentation.Mode.INSTRUMENT`
(this session only; `BoxInstrumentation.clearSession()` returns to the preference); or over HTTP with
`POST /api/box-instrumentation {"mode": "off", "persist": false}` (`persist` defaults to true, saving
the preference; `GET` returns the status, which `/welcome` also shows). `AFIELD_BOX_INSTRUMENTATION` /
`-Dafield.boxInstrumentation` override all of these, as do the older `AFIELD_BOX_INTERRUPT=0|1` /
`-Dafield.boxInterrupt` (as `off` / `watchdog`). A change applies to code compiled after it.
`AFIELD_RUNLOOP_WATCHDOG=0` (no watchdog thread at all); system properties
`afield.runloop.watchdog[.reportMs|.interruptMs]`.

## Overhead

Measured 2026-10-26 with a standalone copy of `poll()` (JDK 22, M1 Max, loaded host, best of 15–30
runs, 10M iterations), polls placed exactly where the rewrite puts them:

| loop | no polls | volatile read | opaque read |
|---|---|---|---|
| `double` sum over an array | 9.6 ms | 9.5 ms | — |
| 1000² grid calling `sin(x)*cos(y)` | 8.0 ms | 8.4 ms | — |
| `a[i] += i` over an `IntArray` | 2.2 ms | 43–57 ms | 3.1–3.3 ms |

The volatile read's acquire barrier on every back-edge stopped the JIT vectorising the store loop
(~20x). An opaque read cannot be hoisted out of the loop either, so a request is still seen within
an iteration, but it leaves the loop vectorisable: ~1.5x on the worst shape, noise elsewhere.
Loops that call functions are dominated by the call.

## Limits

- Loops inside library/JDK code that box code calls never poll (a `Thread.sleep` or lock wait is
  woken, see above). Such stalls are still reported.
- Only Kotlin box code (K2 engine) is instrumented; Python, Clojure, JS boxes are not.
- `Thread.stop` is unsupported since JDK 20, so there is no non-cooperative escape.
- A legitimately long synchronous computation can be interrupted after its allowance. Move it
  off the Runloop or raise the threshold. The limit was 5 s until 2026-10-27, which interrupted
  docs examples that compute for a few seconds in their body (`a_pen_that_sees` at 5046 ms). The
  docs runner starts Field with 300000 (5 minutes); its own per-capture timeouts govern there.

## Verification

Smoke `runtime.runaway-box-interrupt.smoke`
(`src/jvmMain/kotlin/afield/runtime/lifecycle/RunawayBoxInterruptSmokeTest.kt`) and jvmTest
`afield.runtime.lifecycle.BoxInterruptInstrumentationTest`. Demo transcript:
`dev_docs/agents/transcripts/runaway_box_interrupt.yaml`.
