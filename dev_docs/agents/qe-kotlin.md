# Quantifier elimination from a Kotlin box

Launch [qe-lines.kt](qe-lines.kt) in Field. The sentence, pacing, arc layout and drawing belong to the box. The lower ticks mark the current step and its ancestry. The box leaves the latest snapshot in `latestTrace`. It uses the built-in GraalJS dependency with the bundled [engine](../../src/commonMain/resources/qe-engine.js). Nothing opens a browser or uses a network connection.

For one-off investigations, run this in a Kotlin box. The blocking call includes engine warm-up.

```kotlin
val t = afield.math.qe.QE.compile("∃ x: x^2 = a ∧ x > 1")
println(t.result ?: t.error)
val delta = t.steps.first { it.rule == "discriminant" }
println(delta.text)
println(t.origins(delta.id))
println(t.parents(delta.id))
println(t.children(delta.id))
println(t.affectedBy(t.source.indexOf('a')).map { it.id })
```

The discriminant depends on the binder and equality. The other comparison enters later. Select a step by its one-based ID with `t[id]`. The list `t.steps` uses ordinary zero-based Kotlin indexing. Both `ancestry(id)` and `downstream(id)` include the seed and return emission order. Each pair in `edges` goes from parent to child. `spans(id)` returns half-open UTF-16 ranges into `source`, suitable for editor selections. `origins(id)` returns their text. These are operational dependencies at comparison and binder granularity. They include rejected cases.

## Drawing while a compilation runs

Use `afield.math.qe.QE.start(sentence)` from inside the owning frames block. Consume `job.stepsAfter(lastId)` to append new geometry, starting at 0. A frame may see many events, or none. Use `job.snapshot()` for a consistent prefix and its graph. Stop consuming once the snapshot state leaves RUNNING and you have drawn its last step. A separate playback cursor lets the animation continue beyond compilation. Close the job in finally as in the example. Closing a completed job preserves the answer. Each run has its own context. The engine and parsed program can be shared.

`job.await()` blocks. `job.cancel()` and `job.close()` stop publication immediately and request asynchronous disposal. Only COMPLETE has a result. FAILED, CANCELLED and TIMED_OUT preserve the partial trace and an error string. The default 12,000 ms timeout includes initialization. Pass `timeoutMillis` to start or compile to change it.

See [syntax and limits](qe-trace.md#scope). Run the JVM suite with `./gradlew jvmTest --tests afield.math.qe.QETest`.
