package afield.ai.conversation

import afield.app.protocol.AiChatAppend
import afield.app.protocol.AiChatBase
import afield.app.protocol.AiChatLive
import afield.app.protocol.Message
import afield.app.protocol.payload
import afield.app.protocol.Set_output

/**
 * How a running AI4 reply reaches the chat panels: the whole transcript once, then only what changes.
 *
 * A chat with screenshots is tens of megabytes, so sending the transcript for every streamed chunk made each
 * chunk cost the whole conversation. [AiChatPanelStream] sends the edits instead, and [AiTrailingThrottle] paces
 * them, along with the saves of the transcript itself.
 */

/**
 * One turn's updates to the panels of box [uid].
 *
 * The first [push] sends a full `set-output` whose [AiChatLive] mark says where the reply starts in it. Each
 * later one sends an [AiChatAppend] holding only the characters after the part of the reply that is unchanged.
 * Updates are numbered. A client that finds a number missing asks for the chat again (`ai-chat-history`), and
 * [snapshot] answers with the transcript and the number it corresponds to.
 *
 * @param prefix the transcript before the reply; it must end where a transcript block can start.
 * @param shown the transcript the panels showed before the turn; the first full send leaves out the start of [prefix] that it shares ([AiChatBase]).
 * @param send delivers a message to every client of the document. It is called under this object's lock, so the
 *   updates leave in the order they are numbered; it must not block.
 */
internal class AiChatPanelStream(private val uid: String, prefix: String, shown: String = "", private val send: (Message) -> Unit) {
    private var prefix = prefix

    /** What every panel is known to show the start of: the transcript before the turn, then the prefix last sent whole. */
    private var known = shown
    private var turn = newTurn()
    private var seq = -1
    private var tail = ""
    private var done = false

    /** The transcript as the panels now show it, and its mark, null once the reply is done; null before the first [push]. */
    @Synchronized
    fun snapshot(): Pair<String, AiChatLive?>? = if (seq < 0) null else (prefix + tail) to mark()

    /** Show [next] as everything after the prefix; [done] when it is the finished reply. */
    @Synchronized
    fun push(next: String, done: Boolean = false) {
        this.done = done
        if (seq < 0) {
            seq = 0
            tail = next
            // The panels already show the start of it, so a long chat is not sent again to open a turn.
            val whole = prefix + tail
            val shared = commonPrefix(known, whole)
            val base = if (shared >= MIN_BASE) AiChatBase.of(whole, shared) else null
            known = prefix
            send(Message("set-output").payload(Set_output(uid, "outputarea", "ai-chat", if (base == null) whole else whole.substring(shared), mark(base))))
            return
        }
        if (next == tail && !done) return
        val keep = commonPrefix(tail, next)
        seq++
        tail = next
        send(Message("ai-chat-append").payload(AiChatAppend(uid, turn, seq, keep, next.substring(keep), done)))
    }

    /** The part before the reply changed after all (a build wait's row opened or closed): the next [push] is full. */
    @Synchronized
    fun rebase(next: String) {
        if (next == prefix) return
        prefix = next
        turn = newTurn()
        seq = -1
    }

    private fun mark(base: AiChatBase? = null) = if (done) null else AiChatLive(turn, seq, prefix.length, base)

    companion object {
        /** A shared start shorter than this is not worth the extra check. */
        const val MIN_BASE = 4096

        private fun newTurn() = java.util.UUID.randomUUID().toString()

        /**
         * How many UTF-16 units [a] and [b] share at their start. It never ends between the halves of a surrogate
         * pair: an append starting with a lone half would not survive UTF-8.
         */
        fun commonPrefix(a: String, b: String): Int {
            val limit = minOf(a.length, b.length)
            var i = 0
            while (i < limit && a[i] == b[i]) i++
            return if (i > 0 && a[i - 1].isHighSurrogate()) i - 1 else i
        }
    }
}

/**
 * Runs [action] at most once per [intervalMs], and always once more after the last [request].
 *
 * The first request runs at once on the caller's thread; those inside the interval are answered together when it
 * ends, through [later]. So a pause in a stream never leaves its last words unshown or unsaved.
 *
 * @param later runs a block after a delay in milliseconds, on any thread.
 */
internal class AiTrailingThrottle(
    private val intervalMs: Long,
    private val later: (Long, () -> Unit) -> Unit,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val action: () -> Unit,
) {
    private var last: Long? = null
    private var dirty = false
    private var scheduled = false
    private var closed = false

    /** Ask for a run; [now] skips the wait. */
    @Synchronized
    fun request(now: Boolean = false) {
        if (closed) return
        dirty = true
        val wait = last?.let { it + intervalMs - clock() } ?: 0L
        if (now || wait <= 0) run()
        else if (!scheduled) {
            scheduled = true
            later(wait) { fire() }
        }
    }

    /** No run starts after this returns, and none is under way. */
    @Synchronized
    fun close() { closed = true }

    @Synchronized
    private fun fire() {
        scheduled = false
        if (!closed && dirty) run()
    }

    private fun run() {
        dirty = false
        last = clock()
        action()
    }
}
