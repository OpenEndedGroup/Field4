package afield.app.server

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Applies one socket's property edits in the order they arrived, box by box.
 *
 * Every `set-string` carries a whole value, so the last one sent has to be the last one applied. Each used to
 * start in a coroutine of its own, and two sent together could land the other way round: a chat resized and
 * then pointed at another property came back after a reload with the property it had before.
 *
 * Boxes don't wait for each other: the first edit to a Kotlin box may build its engine, which takes a while.
 *
 * @param dispatcher where the edits run
 */
internal class EditLanes(dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    // Not a child of the socket's scope: an edit already received still applies when its page goes away.
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val tails = ConcurrentHashMap<String, Job>()

    /** Runs [edit] after every edit already submitted for [uid]. Call it from the one coroutine reading the socket. */
    fun submit(uid: String, edit: suspend CoroutineScope.() -> Unit) {
        val previous = tails[uid]
        val job = scope.launch {
            previous?.join()
            edit()
        }
        tails[uid] = job
        job.invokeOnCompletion { tails.remove(uid, job) }
    }

    /** Waits up to [timeoutMillis] for the edits already submitted, then drops what is left. */
    suspend fun finish(timeoutMillis: Long = 5_000) = withContext(NonCancellable) {
        // Not `tails.values.toList()`: with one entry that throws if the edit finishes in the middle of it.
        withTimeoutOrNull(timeoutMillis) { scope.coroutineContext.job.children.forEach { it.join() } }
        scope.cancel()
    }
}
