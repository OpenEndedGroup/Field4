package afield.graphics.shader

import afield.app.diagnostics.logging.lprintln
import afield.app.protocol.Handled
import afield.app.protocol.LineHeatLine
import afield.app.protocol.LineHeatUpdate
import afield.app.protocol.ShaderLinePixels
import afield.app.protocol.handlers
import afield.document.graph.Box
import afield.document.graph.documentKey
import afield.document.graph.documentKeyHere
import afield.runtime.bytecode.LineHeat
import afield.runtime.lifecycle.RunsAt
import afield.runtime.lifecycle.inMain
import afield.runtime.lifecycle.installHandlers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Live line heat for shader properties: what [LineHeat] does for a box's Kotlin, for its GLSL.
 *
 * While an editor shows live line heat on a `fragment`, `compute` or other GLSL property, the shaders made from that
 * text, in whichever boxes, are rebuilt with line counters ([ShaderLineCounts]) and their counts go out on the same
 * `line-heat` message. When the last such editor looks away they are rebuilt without. Unlike Kotlin, a shader need not
 * wait for its box's next run.
 */
internal object ShaderLineHeat {
    private val properties = setOf(
        "vertex", "fragment", "compute", "task", "mesh", "raygen", "miss", "closesthit", "anyhit", "intersection", "callable"
    )

    fun isShader(property: String): Boolean = property.lowercase().removeSuffix("_s") in properties || property == "vertex_fragment"

    /** What an editor has been told about one text, so that an update carries only what is new. */
    class Told {
        val totals = HashMap<ShaderLineProgram, HashMap<Int, Long>>()
        val seenFrames = HashMap<ShaderLineProgram, Long>()
        val shown = HashMap<Int, Long>()
        var hash: Int? = null
        var refusal: String? = null
    }

    /** The line whose pixels each watched text has lit, by text ([ShaderTexts.textId]). */
    private val pixels = ConcurrentHashMap<String, Int>()

    /** Some editor started or stopped watching: bring the shaders made from [property] of [document]'s box [uid] in line. */
    fun watchChanged(document: String, uid: String, property: String) {
        if (!isShader(property)) return
        inMain { refresh(ShaderTexts.textId(document, ShaderTexts.key(uid, property))) }
    }

    /** Build or rebuild the shaders using the text [id] ([ShaderTexts.textId]) with the counting its watchers now need. */
    fun refresh(id: String) {
        val watchedTexts = LineHeat.watchedShaderTexts()
        if (id !in watchedTexts) pixels.remove(id)
        ShaderTexts.usersOf(id).forEach { box ->
            val texts = ShaderTexts.textsOf(box)
            val watched = texts.any { it in watchedTexts }
            val highlights = texts.any(pixels::containsKey)
            val current = box._watchedLineCounts
            val wanted = when {
                box._shaderLineCounts != null || !watched -> null
                current != null && current.highlights == highlights -> current
                else -> ShaderLineCounts(LineCounting.EXACT, highlights).also { it.document = box.documentKey }
            }
            if (wanted !== current) {
                box._watchedLineCounts = wanted
                reload(box)
            }
            if (highlights) light(box, id)
        }
    }

    private fun light(box: Box, id: String) {
        val counts = box._shaderLineCounts ?: box._watchedLineCounts ?: return
        if (!counts.highlights) return
        runCatching { counts.highlight(pixels[id], id.substringAfter('\u0000')) }
            .onFailure { lprintln("warning,graphics", "cannot light the pixels of ${box.name}: ${it.message}") }
    }

    private fun reload(box: Box) {
        fun attempt(what: String, live: Any?, reload: (Box) -> Boolean) {
            if (live == null) return
            runCatching { reload(box) }.onFailure { lprintln("warning,graphics", "could not rebuild the $what shader of ${box.name} to count it: $it") }
        }
        attempt("graphics", box._shader, ::reloadShader)
        attempt("compute", box._computeShader, ::reloadComputeShader)
        attempt("mesh", box._meshShader, ::reloadMeshShader)
    }

    /** Light the pixels that reach [line] of the [property] of [document]'s box [uid], or none when [line] is 0. */
    fun showPixels(document: String, uid: String, property: String, line: Int) {
        val id = ShaderTexts.textId(document, ShaderTexts.key(uid, property))
        if (line > 0) pixels[id] = line
        else {
            // The highlighting code stays in until the watch ends; clearing the line is enough to put the picture back.
            ShaderTexts.usersOf(id).forEach { box ->
                (box._shaderLineCounts ?: box._watchedLineCounts)?.let { runCatching { it.highlight(null) } }
            }
            return
        }
        refresh(id)
    }

    /** One update for an editor showing [property] of [document]'s box [uid], or null when no frame has finished since the last. */
    fun step(document: String, uid: String, property: String, told: Told): LineHeatUpdate? {
        val key = ShaderTexts.key(uid, property)
        val id = ShaderTexts.textId(document, key)
        val boxes = ShaderTexts.usersOf(id)
        val counts = boxes.mapNotNull { it._shaderLineCounts ?: it._watchedLineCounts }.distinct()
        val text = ShaderTexts.textAt(id) ?: return null
        val hash = LineHeat.codeHash(text)
        if (hash != told.hash) {
            told.hash = hash
            told.totals.clear(); told.seenFrames.clear(); told.shown.clear()
        }

        // A box's vertex shader is counted along with its fragment shader, and has nothing to say about this text.
        val every = counts.flatMap { it.stages.values }.distinct()
        val stages = every.filter { it.lines(key).isNotEmpty() }.ifEmpty { every }
        stages.forEach { it.drainIfStopped() }
        val fresh = stages.filter { it.frames > (told.seenFrames[it] ?: 0L) }
        val refusal = counts.firstNotNullOfOrNull { c -> c.refusals.entries.firstOrNull { it.key == property.removeSuffix("_s") || property == "vertex_fragment" } }
            ?.let { "Not counted: ${it.value}." }
        if (fresh.isEmpty()) {
            if (refusal == null || refusal == told.refusal) return null
            told.refusal = refusal
            return LineHeatUpdate(uid, property, hash, emptyList(), note = refusal)
        }
        told.totals.keys.retainAll(stages.toSet())

        val now = HashMap<Int, Long>()
        val deltas = HashMap<Int, Long>()
        val least = HashMap<Int, Long>()
        var runs = 0L
        fresh.forEach { stage ->
            told.seenFrames[stage] = stage.frames
            val before = told.totals.getOrPut(stage) { HashMap() }
            runs += stage.runs
            val place = linesNow(stage.compiledText(key) ?: text, text)
            stage.lines(key).forEach { l ->
                val delta = l.total - (before.put(l.line, l.total) ?: 0L)
                val line = place(l.line) ?: return@forEach
                now.merge(line, l.count, Long::plus)
                least.merge(line, l.least, Long::plus)
                deltas.merge(line, delta, Long::plus)
            }
        }
        val exact = fresh.all { it.mode == LineCounting.EXACT }
        val unit = when (fresh.map { it.stage }.distinct().singleOrNull()) {
            "fragment" -> "pixels"
            "vertex" -> "vertices"
            else -> "invocations"
        }
        val lines = now.entries.sortedBy { it.key }.map { (line, count) ->
            val delta = deltas.getValue(line)
            val total = told.shown.merge(line, delta, Long::plus)!!
            LineHeatLine(
                line, delta.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(), total,
                label = if (count == 0L) "" else if (exact) compact(count) else "reached",
                detail = detail(count, total, runs, least.getValue(line), exact, unit),
            )
        }
        val absent = fresh.map { stage ->
            val compiled = stage.compiledText(key) ?: text
            stage.absentLines(compiled).mapNotNull(linesNow(compiled, text))
        }.reduce { a, b -> a.intersect(b.toSet()).toList() }
        val hidden = fresh.any { it.stage == "fragment" && !it.afterDepthTest }
        return LineHeatUpdate(uid, property, hash, lines, unreached = lines.filter { it.total == 0L }.map { it.line }, absent = absent,
            note = if (hidden) "This shader discards, or writes depth or memory, so the count includes pixels that something nearer hides." else "")
    }

    /**
     * Where a line of [compiled] stands in [now], the same text with an edit that has not been run: null for a line
     * inside the edit, which the running shader's counts say nothing about.
     */
    internal fun linesNow(compiled: String, now: String): (Int) -> Int? {
        if (compiled == now) return { it }
        val old = compiled.lines()
        val new = now.lines()
        val most = minOf(old.size, new.size)
        val before = (0 until most).takeWhile { old[it] == new[it] }.size
        val after = (1..most - before).takeWhile { old[old.size - it] == new[new.size - it] }.size
        return { line ->
            when {
                line <= before -> line
                line > old.size - after -> line + new.size - old.size
                else -> null
            }
        }
    }

    private fun detail(count: Long, total: Long, runs: Long, least: Long, exact: Boolean, unit: String): String {
        if (!exact) return if (count > 0) "reached in the last frame" else if (total > 0) "not reached in the last frame" else "never reached"
        if (total == 0L) return "never reached, in ${grouped(runs)} $unit"
        val share = when {
            runs == 0L -> ""
            count <= runs -> ": ${percent(count.toDouble() / runs)} of ${grouped(runs)} $unit"
            else -> ": ${String.format(Locale.US, "%.1f", count.toDouble() / runs)} times for each of ${grouped(runs)} $unit"
        }
        val part = if (least == 0L && count > 0) "; part of the line was not reached" else ""
        return "reached ${grouped(count)} times in the last frame$share$part"
    }

    private fun percent(f: Double) = String.format(Locale.US, if (f < 0.01 && f > 0) "%.3f%%" else "%.1f%%", f * 100)
    private fun grouped(n: Long) = String.format(Locale.US, "%,d", n)

    /** [n] in at most four digits, for the margin of the editor. */
    fun compact(n: Long): String {
        if (n < 10_000) return grouped(n)
        val (scaled, suffix) = when {
            n < 1_000_000 -> n / 1e3 to "k"
            n < 1_000_000_000 -> n / 1e6 to "M"
            else -> n / 1e9 to "G"
        }
        return String.format(Locale.US, if (scaled < 100) "%.1f%s" else "%.0f%s", scaled, suffix)
    }
}

/** `shader-line-pixels` ([ShaderLinePixels]): the editor asks which pixels reach one line of a fragment shader. */
@RunsAt(installHandlers)
fun installShaderLinePixelsHandler() {
    handlers["shader-line-pixels"] = mutableSetOf({ message, _ ->
        val req = Json.decodeFromJsonElement<ShaderLinePixels>(message.payload!!)
        val document = documentKeyHere(req.uid)
        inMain { ShaderLineHeat.showPixels(document, req.uid, req.property, req.line) }
        Handled.yes
    })
}
