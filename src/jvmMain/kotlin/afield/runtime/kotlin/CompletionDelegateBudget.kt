package afield.runtime.kotlin

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * How many boxes keep a K1 completion delegate at once.
 *
 * Every edit of a Kotlin box's `code` warms a K1 completion delegate for it
 * ([KotlinInterface2.warmCompletionAsync]), and the delegate passes from engine to engine with the
 * box, so a document keeps one per box it has ever edited or run through the backdoor: a full K1
 * compiler environment each, measured at ~26 MiB (`dev_docs/REPL_HEAP_FOOTPRINT.md`). With
 * `-Dafield.kotlin.completionDelegates=<n>` (or `AFIELD_COMPLETION_DELEGATES`) only the `n` most
 * recently used delegates are kept; the least recently used is disposed, and that box's next edit
 * or completion builds it again (the intro compile, about a second). Unset or `0`: no limit, as before.
 */
object CompletionDelegateBudget {

    val capacity: Int = (System.getProperty("afield.kotlin.completionDelegates") ?: System.getenv("AFIELD_COMPLETION_DELEGATES"))
        ?.toIntOrNull() ?: 0

    // Access-ordered: the eldest entry is the engine whose delegate was used longest ago.
    private val engines = LinkedHashMap<KotlinInterface2, Unit>(16, 0.75f, true)

    /** [engine]'s delegate was just used or built. */
    @OptIn(DelicateCoroutinesApi::class)
    fun touch(engine: KotlinInterface2) {
        if (capacity <= 0) return
        val evicted = synchronized(engines) {
            engines[engine] = Unit
            val over = engines.size - capacity
            if (over <= 0) emptyList() else engines.keys.take(over).also { it.forEach(engines::remove) }
        }
        evicted.forEach { e -> GlobalScope.launch(Dispatchers.Default) { e.releaseCompletionDelegate() } }
    }

    /** [engine] no longer holds a delegate of its own (disposed, or handed it on). */
    fun forget(engine: KotlinInterface2) {
        if (capacity <= 0) return
        synchronized(engines) { engines.remove(engine) }
    }

    /** How many engines hold a counted delegate, for tests and the footprint probe. */
    fun size(): Int = synchronized(engines) { engines.size }
}
