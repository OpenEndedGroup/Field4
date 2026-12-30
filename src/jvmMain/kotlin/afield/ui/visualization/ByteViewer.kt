@file:afield.runtime.completion.CompletionCategory("Visualization")

package afield.ui.visualization

import afield.document.graph.Box
import afield.document.workspace.loaderFile
import afield.graphics.vulkan.buffers.BufferReadable
import afield.lang.remotejs.inBrowser
import afield.media.image.ByteGrid
import afield.media.image.ByteLook
import afield.media.image.BytePick
import afield.media.image.ByteRecord
import afield.media.image.WidthGuess
import afield.media.image.likelyWidths
import afield.media.image.rowLikeness
import afield.runtime.completion.CompletesPath
import afield.ui.output.registerStringCallback
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

/**
 * A live picture of any bytes, in an output panel: [showBytes].
 *
 * Drag the right edge of the picture to change how many bytes are in a row. When that is the length of one record,
 * the picture falls into columns. Drag across the picture to pick bytes, which come back to the box as a [BytePick].
 * The picture is drawn in the page, by `byte-viewer.js`, from a copy of the bytes served at
 * `/byte-viewer/{id}`; measurements behind that choice are in `dev_docs/BYTE_PICTURES.md`.
 */

/**
 * A byte picture on show in a panel, and what someone has done to it. [showBytes] makes one.
 *
 * It remembers the width, look and picked bytes when its box runs again with the same settings.
 */
class ByteView internal constructor(private val box: Box, val channel: String, bytes: ByteArray, internal val asked: Asked, internal val onPick: (ByteView.(BytePick) -> Unit)?, internal val onClear: (ByteView.() -> Unit)?, internal val id: String) : AutoCloseable {
    /** The settings [showBytes] was called with; when a rerun changes them, they win over what was dragged. */
    internal data class Asked(val width: Int?, val offset: Int, val look: ByteLook, val order: ByteOrder, val pick: BytePick?)

    @Volatile private var held = bytes
    // Never reused, so that a page cannot be answered from its cache after a rerun.
    @Volatile private var version = versions.incrementAndGet()
    @Volatile private var likeness: Triple<ByteArray, FloatArray, List<WidthGuess>>? = null

    /** Bytes in one row. Setting it moves the picture. */
    @Volatile var width: Int = 1
        set(value) { require(value >= 1) { "width must be 1 or more, got $value" }; field = value; tell() }

    /** The byte at the top left. Setting it moves the picture. */
    @Volatile var offset: Int = asked.offset
        set(value) { require(value >= 0) { "offset must be 0 or more, got $value" }; field = value; tell() }

    /** How bytes become colours. */
    @Volatile var look: ByteLook = asked.look
        set(value) { field = value; tell() }

    /** Which end of a longer number comes first. */
    @Volatile var order: ByteOrder = asked.order
        set(value) { field = value; tell() }

    /** The picked bytes, or null. Setting it marks them on the picture without calling `onPick`. */
    @Volatile var pick: BytePick? = asked.pick
        set(value) { field = value; tell() }

    /** A second version to compare with: bytes that differ from it are drawn pink. */
    @Volatile var original: ByteArray? = null
        set(value) { field = value; version = versions.incrementAndGet(); tell() }

    /** What is on show. Setting it changes the picture in place, keeping the width and the picked bytes. */
    var bytes: ByteArray
        get() = held
        set(value) { require(value.isNotEmpty()) { "there are no bytes to show" }; held = value; version = versions.incrementAndGet(); if (!awaited) { awaited = shown; tell() } }

    /** True from telling the page there are new bytes until it asks for them, so that a loop writing thousands of times a second sends only what is seen. */
    @Volatile private var awaited = false

    /** The likely record lengths of [bytes], best first; see [likelyWidths]. */
    val widths: List<WidthGuess> get() = measured().third

    /** Copy [memory] onto the picture: call it again whenever the memory has changed. */
    fun update(memory: ByteBuffer) { bytes = memory.copied() }

    /** [update] from an array of floats. */
    fun update(memory: FloatArray) { bytes = memory.asBytes() }

    /** [update] from a buffer on the GPU, which waits for it to be read back. */
    fun update(memory: BufferReadable) { bytes = memory.readBytes() }

    /** The whole records the picked bytes touch, each turned into a value, at the picture's own [width] and [offset]. Empty with nothing picked. */
    fun <T> records(decode: ByteRecord.() -> T): List<T> = pick?.records(bytes, width, offset, order, decode).orEmpty()

    @Synchronized private fun measured(): Triple<ByteArray, FloatArray, List<WidthGuess>> {
        likeness?.let { if (it.first === held) return it }
        val now = held
        return Triple(now, rowLikeness(now), likelyWidths(now)).also { likeness = it }
    }

    // ---- to and from the page ---------------------------------------------------------------

    @Volatile private var shown = false
    private var quiet = false

    internal fun start(previous: ByteView?) {
        quiet = true
        width = asked.width ?: widths.firstOrNull()?.width ?: 256
        if (previous != null && previous.asked == asked) {
            if (asked.width != null || previous.bytes.contentEquals(bytes)) width = previous.width
            offset = min(previous.offset, bytes.size - 1)
            look = previous.look
            order = previous.order
            pick = previous.pick?.takeIf { it.span.last < bytes.size }
            page = previous.page
        }
        quiet = false
        synchronized(sources) {
            sources.entries.removeIf { it.value.get() == null }
            sources[id] = WeakReference(this)
        }
        registerStringCallback("byte-view-$id") { received(it) }
        shown = true
    }

    /** Scroll and zoom, which only the page uses. */
    private var page: Map<String, Any?> = emptyMap()

    private fun state(): Map<String, Any?> = mapOf(
        "width" to width, "offset" to offset, "look" to look.name, "little" to (order == ByteOrder.LITTLE_ENDIAN), "version" to version, "compare" to (original != null),
        "pick" to pick?.let { mapOf("start" to it.start, "length" to it.length, "stride" to it.stride, "count" to it.count) },
    )

    private fun tell() {
        if (!shown || quiet) return
        box.inBrowser("window.dispatchEvent(new CustomEvent('field-byte-view', {detail: {id: '$id', state: ${json.writeValueAsString(state())}}}))")
    }

    internal fun received(text: String) {
        val m = runCatching { json.readTree(text) }.getOrNull() ?: return
        quiet = true
        val before = pick
        try {
            m["width"]?.asInt()?.takeIf { it >= 1 }?.let { width = it }
            m["offset"]?.asInt()?.takeIf { it in 0 until bytes.size }?.let { offset = it }
            m["look"]?.asText()?.let { name -> ByteLook.entries.firstOrNull { it.name == name } }?.let { look = it }
            m["little"]?.asBoolean()?.let { order = if (it) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN }
            m["page"]?.let { p -> page = mapOf("row" to p["row"]?.asInt(), "column" to p["column"]?.asInt(), "zoom" to p["zoom"]?.asDouble()) }
            if (m.has("pick")) pick = m["pick"].takeIf { it.isObject }?.let { p ->
                runCatching { BytePick(p["start"].asInt(), p["length"].asInt(), p["stride"].asInt(), p["count"].asInt()) }.getOrNull()?.takeIf { it.span.last < bytes.size }
            }
        } finally {
            quiet = false
        }
        val now = pick
        if (now == null) {
            if (before != null) onClear?.invoke(this)
            return
        }
        // A new width changes which records a pick touches, so the box hears about that too.
        if (now != before || m["again"]?.asBoolean() == true) onPick?.invoke(this, now)
    }

    override fun close() {
        shown = false
        // The view that replaces this one on its panel has the same id.
        synchronized(sources) { if (sources[id]?.get() === this) sources.remove(id) }
    }

    /** What the page asks for: the settings as they are now, the bytes, the version to compare with, or how alike the rows are at each width. */
    internal fun served(part: String): ByteArray? = when (part) {
        "bytes" -> { awaited = false; held }
        "original" -> original
        "state" -> json.writeValueAsBytes(mapOf("state" to state(), "page" to page))
        "widths" -> measured().let { (_, curve, guesses) ->
            json.writeValueAsBytes(mapOf("likeness" to curve, "guesses" to guesses.map { mapOf("width" to it.width, "likeness" to it.likeness, "strength" to it.strength, "multiples" to it.multiples.take(6)) }))
        }
        else -> null
    }

    internal fun html(panelWidth: Int, height: Int, title: String): String {
        val config = json.writeValueAsString(mapOf("id" to id, "size" to bytes.size, "title" to title, "height" to height, "state" to state(), "page" to page, "compare" to (original != null)))
            .replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
        return """<div class="field-byte-view" data-afield-intrinsic-width="$panelWidth" style="width:${panelWidth}px;max-width:100%" aria-busy="true"><script type="application/json" class="fbv-config">$config</script><script>$runtime</script></div>"""
    }

    override fun toString() = "ByteView(${bytes.size} bytes, $width a row, ${look.name}${pick?.let { ", picked ${it.start} … ${it.span.last}" } ?: ""})"

    companion object {
        /** The longest run of bytes a page is sent; a JavaScript array and a panel both cope with this much. */
        const val MOST = 256 * 1024 * 1024
        private val json = jacksonObjectMapper()
        private val versions = AtomicInteger()
        private val sources = mutableMapOf<String, WeakReference<ByteView>>()
        internal fun find(id: String): ByteView? = synchronized(sources) { sources[id]?.get() }
        internal val runtime: String by lazy {
            checkNotNull(ByteView::class.java.getResourceAsStream("/byte-viewer.js")) { "byte-viewer.js is missing" }.bufferedReader().use { it.readText() }
        }
    }
}

/** A copy of everything in this buffer, wherever its position is. */
private fun ByteBuffer.copied(): ByteArray = duplicate().clear().let { b -> ByteArray(b.remaining()).also { b.get(it) } }

/** The bytes of these floats as they lie in memory. */
fun FloatArray.asBytes(order: ByteOrder = ByteOrder.nativeOrder()): ByteArray =
    ByteBuffer.allocate(size * 4).order(order).also { it.asFloatBuffer().put(this) }.array()

/** The bytes of a buffer on the GPU, read back now. */
fun BufferReadable.readBytes(): ByteArray {
    var out = ByteArray(0)
    mapAndRead_bytes { out = copied() }
    return out
}

/**
 * Show [bytes] as a picture you can drag: a file, a sound, or a piece of Field's own memory.
 *
 * ```
 * val file = path.file("mystery.dat").readBytes()
 * showBytes(file) { pick ->
 *     val points = records { vec(f32(0), f32(4)) } // the records the drag touched
 *     print("${points.size} records from byte ${pick.start}")
 * }
 * ```
 *
 * Drag the right edge of the picture to change the width, or drag along the graph above it, whose peaks are the widths
 * where neighbouring rows look alike. Drag across the picture to pick bytes. Hold the drag below the picture and it
 * scrolls on; a click with Shift stretches what is picked, and Ctrl or Cmd with A picks everything. A plain click, or Escape,
 * picks nothing again. With Alt held, or
 * **column** chosen, a drag picks the same bytes in every row. The wheel scrolls, and with Ctrl or Cmd it zooms, until
 * each byte shows its value. After a click on the picture, the left and right arrow keys change the width by one.
 *
 * @param width bytes in a row. Left out, it is the best of [likelyWidths], or 256 when none stands out
 * @param offset bytes to leave out at the start, such as a header
 * @param look how bytes become colours
 * @param order which end of a longer number comes first
 * @param channel the output panel to use
 * @param pick bytes to start with picked
 * @param title words above the picture
 * @param panelWidth width of the panel in pixels
 * @param height height of the picture in pixels
 * @param onClear called when the picked bytes are let go
 * @param onPick called with the picked bytes while they are dragged out, and when the width changes under them. The view is its
 *   receiver, so `records`, `width` and `bytes` are at hand
 */
fun Box.showBytes(
    bytes: ByteArray,
    width: Int? = null,
    offset: Int = 0,
    look: ByteLook = ByteLook.Grey,
    order: ByteOrder = ByteOrder.LITTLE_ENDIAN,
    channel: String = "bytes",
    pick: BytePick? = null,
    title: String = "",
    panelWidth: Int = 900,
    height: Int = 460,
    onClear: (ByteView.() -> Unit)? = null,
    onPick: (ByteView.(BytePick) -> Unit)? = null,
): ByteView {
    require(bytes.isNotEmpty()) { "there are no bytes to show" }
    require(bytes.size <= ByteView.MOST) { "showBytes takes up to ${ByteView.MOST / 1048576} MB, and this is ${bytes.size / 1048576} MB: show a part with copyOfRange" }
    require(width == null || width >= 1) { "width must be 1 or more, got $width" }
    require(offset in bytes.indices) { "offset is 0 to ${bytes.size - 1}, got $offset" }
    require(panelWidth >= 320 && height in 80..4000) { "panelWidth is 320 or more and height 80 to 4000" }
    require(pick == null || pick.span.last < bytes.size) { "the pick runs past the end of the ${bytes.size} bytes" }
    val key = "_byteView:$channel"
    val previous = getPropertyRaw(key, null) as? ByteView
    val view = ByteView(this, channel, bytes, ByteView.Asked(width, offset, look, order, pick), onPick, onClear, previous?.id ?: UUID.randomUUID().toString())
    view.start(previous)
    setPropertyRaw(key, view)
    previous?.close()
    display(channel, view.html(panelWidth, height, title))
    view.pick?.let { now ->
        // As a restored control does, tell the box what is already picked.
        onPick?.invoke(view, now)
    }
    return view
}

/** [showBytes] for a file, found as [afield.media.image.imgFromFile] finds one. The file is read and never written. */
fun Box.showBytes(
    @CompletesPath("*") path: String, width: Int? = null, offset: Int = 0, look: ByteLook = ByteLook.Grey, order: ByteOrder = ByteOrder.LITTLE_ENDIAN,
    channel: String = "bytes", pick: BytePick? = null, panelWidth: Int = 900, height: Int = 460, onClear: (ByteView.() -> Unit)? = null, onPick: (ByteView.(BytePick) -> Unit)? = null,
): ByteView {
    val file = loaderFile(path)
    require(file.isFile) { "no such file: ${file.absolutePath}" }
    require(file.length() in 1..ByteView.MOST.toLong()) { "${file.name} has ${file.length()} bytes; showBytes takes 1 byte to ${ByteView.MOST / 1048576} MB" }
    return showBytes(file.readBytes(), width, offset, look, order, channel, pick, file.name, panelWidth = panelWidth, height = height, onClear = onClear, onPick = onPick)
}

/** [showBytes] for memory: a copy of the whole buffer. Call [ByteView.update] when it has changed. */
fun Box.showBytes(
    memory: ByteBuffer, width: Int? = null, offset: Int = 0, look: ByteLook = ByteLook.F32, order: ByteOrder = ByteOrder.nativeOrder(),
    channel: String = "bytes", title: String = "", panelWidth: Int = 900, height: Int = 460, onClear: (ByteView.() -> Unit)? = null, onPick: (ByteView.(BytePick) -> Unit)? = null,
): ByteView = showBytes(memory.copied(), width, offset, look, order, channel, title = title, panelWidth = panelWidth, height = height, onClear = onClear, onPick = onPick)

/** [showBytes] for an array of floats, such as vertices or the state of a simulation. [width] is still in bytes: 4 for each float. */
fun Box.showBytes(
    memory: FloatArray, width: Int? = null, offset: Int = 0, look: ByteLook = ByteLook.F32,
    channel: String = "bytes", title: String = "", panelWidth: Int = 900, height: Int = 460, onClear: (ByteView.() -> Unit)? = null, onPick: (ByteView.(BytePick) -> Unit)? = null,
): ByteView = showBytes(memory.asBytes(), width, offset, look, ByteOrder.nativeOrder(), channel, title = title, panelWidth = panelWidth, height = height, onClear = onClear, onPick = onPick)

/** [showBytes] for a buffer on the GPU that can be read back, such as what a compute shader wrote. */
fun Box.showBytes(
    memory: BufferReadable, width: Int? = null, offset: Int = 0, look: ByteLook = ByteLook.F32,
    channel: String = "bytes", title: String = "", panelWidth: Int = 900, height: Int = 460, onClear: (ByteView.() -> Unit)? = null, onPick: (ByteView.(BytePick) -> Unit)? = null,
): ByteView = showBytes(memory.readBytes(), width, offset, look, ByteOrder.nativeOrder(), channel, title = title, panelWidth = panelWidth, height = height, onClear = onClear, onPick = onPick)
