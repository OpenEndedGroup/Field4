@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.text

import java.awt.Shape
import java.awt.geom.PathIterator
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The file behind [makeFont]: outlines to `glyf`, rules to `GSUB`, and the tables every program expects
 * beside them. Written from the OpenType specification.
 *
 * # Rules to lookups
 *
 * Each step is one lookup. A step read from the left is a chaining-context lookup (type 6, format 3)
 * with one subtable per rule, so the engine's own "first subtable that matches wins, then carry on after
 * what it wrote" is exactly the rule order [GlyphStep] promises. The rule's work is done by helper
 * lookups that no feature names: single (1), multiple (2) and ligature (4) substitutions. A step read
 * from the end is a reverse chaining lookup (type 8).
 *
 * Every subtable is reached through an extension (type 7), whose offset has 32 bits. Without it a font
 * of a few hundred rules overruns the 16-bit offsets of the ordinary lookup list.
 */
internal class FontCompiler(private val maker: FontMaker) {
    private val glyphs = maker.glyphs

    /** Glyphs in the file: the maker's own, then the colour layers, which only `COLR` refers to. */
    private val shapes: List<GlyphShape>
    private val layerRecords = ArrayList<Triple<Int, Int, Int>>() // glyph, first layer, count
    private val layerList = ArrayList<Pair<Int, Int>>() // glyph, palette index
    private val palette = LinkedHashMap<Int, Int>() // BGRA to index

    init {
        val all = ArrayList(glyphs)
        // Glyphs often share a layer, such as the ground behind each letter. The file holds it once.
        val placed = HashMap<List<List<OutlinePoint>>, Int>()
        glyphs.forEachIndexed { id, g ->
            if (g.layers.isEmpty()) return@forEachIndexed
            layerRecords += Triple(id, layerList.size, g.layers.size)
            g.layers.forEachIndexed { k, (c, rings) ->
                fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255).roundToInt()
                val bgra = (byte(c.z) shl 24) or (byte(c.y) shl 16) or (byte(c.x) shl 8) or byte(c.w)
                val shape = placed.getOrPut(rings) { all.size.also { all += GlyphShape("${g.name}.layer$k", g.advance, rings) } }
                layerList += shape to palette.getOrPut(bgra) { palette.size }
            }
        }
        require(all.size <= 65535) { "\"${maker.name}\" needs ${all.size} glyphs with its colour layers; a font holds 65,535" }
        shapes = all
    }

    private val inked = shapes.filter { it.rings.isNotEmpty() }
    private val points = inked.flatMap { it.rings.flatten() }
    private val xMin = points.minOfOrNull { it.x } ?: 0
    private val xMax = points.maxOfOrNull { it.x } ?: 0
    private val yMin = points.minOfOrNull { it.y } ?: 0
    private val yMax = points.maxOfOrNull { it.y } ?: 0
    private val ascent = Math.round(maker.ascent.toDouble()).toInt()
    private val descent = Math.round(maker.descent.toDouble()).toInt()
    private val leading = Math.round(maker.leading.toDouble()).toInt()
    private var longestRule = 0

    fun compile(): ByteArray {
        val (glyf, loca) = outlines()
        val gsub = if (maker.steps.any { it.rules.isNotEmpty() }) substitutions() else null
        val tables = sortedMapOf(
            "OS/2" to os2(), "cmap" to cmap(), "glyf" to glyf, "head" to head(), "hhea" to hhea(),
            "hmtx" to Bin().apply { shapes.forEach { u16(it.advance); i16(leftOf(it)) } }.done(),
            "loca" to loca, "maxp" to maxp(), "post" to post(),
        )
        gsub?.let { tables["GSUB"] = it }
        if (layerList.isNotEmpty()) { tables["COLR"] = colr(); tables["CPAL"] = cpal() }
        // java.awt.Font tells fonts apart by their full name and caches what it draws under it, so a font
        // that is made again with other glyphs has to have another full name or its old letters come back.
        val digest = MessageDigest.getInstance("SHA-256")
        tables.forEach { (tag, data) -> digest.update(tag.toByteArray()); digest.update(data) }
        tables["name"] = names(digest.digest().take(4).joinToString("") { "%02x".format(it) })
        return sfnt(tables)
    }

    private fun sfnt(tables: Map<String, ByteArray>): ByteArray {
        val count = tables.size
        val log = 31 - Integer.numberOfLeadingZeros(count)
        val out = Bin()
        out.u32(0x00010000).u16(count).u16(16 shl log).u16(log).u16(count * 16 - (16 shl log))
        var at = 12 + 16 * count
        var headAt = 0
        tables.forEach { (tag, data) ->
            if (tag == "head") headAt = at
            out.tag(tag).u32(checksum(data)).u32(at.toLong()).u32(data.size.toLong())
            at += (data.size + 3) / 4 * 4
        }
        tables.values.forEach { out.bytes(it); out.align() }
        val file = out.done()
        val adjust = 0xB1B0AFBAL - checksum(file) and 0xFFFFFFFFL
        for (k in 0..3) file[headAt + 8 + k] = (adjust shr (24 - 8 * k)).toByte()
        return file
    }

    private fun checksum(data: ByteArray): Long {
        var sum = 0L
        for (i in data.indices) sum += (data[i].toLong() and 0xFF) shl (24 - 8 * (i % 4))
        return sum and 0xFFFFFFFFL
    }

    // ---- outlines ----

    private fun leftOf(g: GlyphShape) = g.rings.flatten().minOfOrNull { it.x } ?: 0

    private fun outlines(): Pair<ByteArray, ByteArray> {
        val glyf = Bin()
        val loca = Bin()
        shapes.forEach { g ->
            loca.u32(glyf.size.toLong())
            if (g.rings.isEmpty()) return@forEach
            val all = g.rings.flatten()
            require(all.size <= 65535) { "glyph ${g.name} has ${all.size} points; TrueType allows 65,535" }
            glyf.i16(g.rings.size).i16(all.minOf { it.x }).i16(all.minOf { it.y }).i16(all.maxOf { it.x }).i16(all.maxOf { it.y })
            var end = -1
            g.rings.forEach { end += it.size; glyf.u16(end) }
            glyf.u16(0)
            val dx = all.indices.map { all[it].x - if (it == 0) 0 else all[it - 1].x }
            val dy = all.indices.map { all[it].y - if (it == 0) 0 else all[it - 1].y }
            // Bit 1: x fits a byte; bit 4: that byte is positive, or, without bit 1, x is unchanged. Bits 2 and 5 say the same of y.
            all.indices.forEach { i ->
                var flag = if (all[i].on) 1 else 0
                if (dx[i] == 0) flag = flag or 0x10 else if (abs(dx[i]) < 256) flag = flag or if (dx[i] > 0) 0x12 else 0x02
                if (dy[i] == 0) flag = flag or 0x20 else if (abs(dy[i]) < 256) flag = flag or if (dy[i] > 0) 0x24 else 0x04
                glyf.u8(flag)
            }
            for (deltas in listOf(dx, dy)) deltas.forEach { d -> if (d != 0) { if (abs(d) < 256) glyf.u8(abs(d)) else glyf.i16(d) } }
            glyf.align()
        }
        loca.u32(glyf.size.toLong())
        return glyf.done() to loca.done()
    }

    // ---- the fixed tables ----

    private fun head() = Bin()
        .u32(0x00010000).u32(0x00010000).u32(0).u32(0x5F0F3CF5)
        .u16(0x000B).u16(maker.em)
        // Creation and modification dates stay constant, so the same drawings make the same file.
        .u32(0).u32(0xE0000000).u32(0).u32(0xE0000000)
        .i16(xMin).i16(yMin).i16(xMax).i16(yMax)
        .u16(0).u16(8).i16(2).i16(1).i16(0).done()

    private fun hhea(): ByteArray {
        val boxes = inked.map { g -> g.rings.flatten().let { p -> Triple(g.advance, p.minOf { it.x }, p.maxOf { it.x }) } }
        return Bin().u32(0x00010000).i16(ascent).i16(-descent).i16(leading)
            .u16(shapes.maxOf { it.advance })
            .i16(boxes.minOfOrNull { it.second } ?: 0).i16(boxes.minOfOrNull { it.first - it.third } ?: 0).i16(boxes.maxOfOrNull { it.third } ?: 0)
            .i16(1).i16(0).i16(0).i16(0).i16(0).i16(0).i16(0).i16(0).u16(shapes.size).done()
    }

    private fun maxp() = Bin().u32(0x00010000).u16(shapes.size)
        .u16(shapes.maxOf { g -> g.rings.sumOf { it.size } }).u16(shapes.maxOf { it.rings.size })
        .u16(0).u16(0).u16(2).u16(0).u16(0).u16(0).u16(0).u16(0).u16(0).u16(0).u16(0).done()

    private fun os2(): ByteArray {
        val chars = maker.characters.keys
        fun top(c: Char, other: Double) = maker.characters[c.code]?.let { glyphs[it].rings.flatten().maxOfOrNull { p -> p.y } } ?: (maker.em * other).toInt()
        val em = maker.em
        val b = Bin().u16(4).i16(shapes.map { it.advance }.filter { it > 0 }.average().takeIf { !it.isNaN() }?.toInt() ?: 0)
            .u16(400).u16(5).u16(0)
        for (part in listOf(0.65, 0.6, 0.0, 0.075, 0.65, 0.6, 0.0, 0.35, 0.05, 0.3)) b.i16((em * part).toInt())
        b.i16(0)
        repeat(10) { b.u8(0) }
        return b.u32(1).u32(0).u32(0).u32(0).tag("FLD4")
            .u16(0x00C0) // Regular, and take the line height from the next three numbers
            .u16(chars.first().coerceAtMost(0xFFFF)).u16(chars.last().coerceAtMost(0xFFFF))
            .i16(ascent).i16(-descent).i16(leading)
            .u16(maxOf(ascent, yMax)).u16(maxOf(descent, -yMin, 0))
            .u32(1).u32(0).i16(top('x', 0.5)).i16(top('H', 0.7)).u16(0).u16(32).u16(longestRule).done()
    }

    private fun post(): ByteArray {
        val b = Bin().u32(0x00020000).u32(0).i16(-maker.em / 10).i16(maker.em / 20).u32(0).u32(0).u32(0).u32(0).u32(0)
        b.u16(shapes.size)
        shapes.indices.forEach { b.u16(if (it == 0) 0 else 257 + it) }
        shapes.drop(1).forEach { g ->
            val ascii = g.name.map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '_') it else '_' }.joinToString("").take(63)
            b.u8(ascii.length).bytes(ascii.toByteArray(Charsets.US_ASCII))
        }
        return b.done()
    }

    private fun names(version: String): ByteArray {
        val plain = maker.name.filter { it.code in 33..126 && it !in "[](){}<>/%" }.ifEmpty { "Font" }
        val entries = listOf(
            1 to maker.name, 2 to "Regular", 3 to "$plain-$version", 4 to "${maker.name} $version",
            5 to "Version 1.000", 6 to "$plain-Regular",
        )
        val text = Bin()
        val records = Bin()
        entries.forEach { (id, value) ->
            val utf16 = value.toByteArray(Charsets.UTF_16BE)
            records.u16(3).u16(1).u16(0x409).u16(id).u16(utf16.size).u16(text.size)
            text.bytes(utf16)
        }
        return Bin().u16(0).u16(entries.size).u16(6 + 12 * entries.size).bytes(records.done()).bytes(text.done()).done()
    }

    private fun cmap(): ByteArray {
        // Runs of neighbouring characters whose glyphs are neighbours too.
        val runs = ArrayList<IntArray>() // first char, last char, first glyph
        maker.characters.forEach { (c, g) ->
            val last = runs.lastOrNull()
            if (last != null && c == last[1] + 1 && g == last[2] + c - last[0]) last[1] = c else runs += intArrayOf(c, c, g)
        }
        val near = runs.filter { it[1] < 0xFFFF } + listOf(intArrayOf(0xFFFF, 0xFFFF, 0))
        val n = near.size
        val log = 31 - Integer.numberOfLeadingZeros(n)
        val four = Bin().u16(4).u16(16 + 8 * n).u16(0).u16(2 * n).u16(2 shl log).u16(log).u16(2 * n - (2 shl log))
        near.forEach { four.u16(it[1]) }
        four.u16(0)
        near.forEach { four.u16(it[0]) }
        near.forEach { four.u16(it[2] - it[0] and 0xFFFF) }
        near.forEach { _ -> four.u16(0) }
        val table = four.done()
        return Bin().u16(0).u16(2).u16(0).u16(3).u32(20).u16(3).u16(1).u32(20).bytes(table).done()
    }

    private fun colr(): ByteArray {
        val b = Bin().u16(0).u16(layerRecords.size).u32(14).u32(14L + 6 * layerRecords.size).u16(layerList.size)
        layerRecords.forEach { (g, first, count) -> b.u16(g).u16(first).u16(count) }
        layerList.forEach { (g, c) -> b.u16(g).u16(c) }
        return b.done()
    }

    private fun cpal(): ByteArray {
        val b = Bin().u16(0).u16(palette.size).u16(1).u16(palette.size).u32(14).u16(0)
        palette.keys.forEach { b.u32(it.toLong() and 0xFFFFFFFFL) }
        return b.done()
    }

    // ---- substitutions ----

    /** The work a rule does at one place of its match. */
    private sealed interface Work
    private data class Swap(val map: Map<Int, Int>) : Work
    private data class Spread(val map: Map<Int, List<Int>>) : Work
    private data class Join(val map: Map<List<Int>, Int>) : Work

    /** A rule reduced to what one subtable can hold. */
    private class Lowered(val input: List<List<Int>>, val behind: List<List<Int>>, val ahead: List<List<Int>>, val work: List<Pair<Int, Work>>)

    private fun substitutions(): ByteArray {
        val steps = maker.steps.filter { it.rules.isNotEmpty() }
        val helpers = LinkedHashMap<Work, Int>()
        val named = steps.size + 1
        fun helper(work: Work) = helpers.getOrPut(work) { named + helpers.size }

        val lookups = ArrayList<Pair<Int, List<ByteArray>>>() // type, subtables
        lookups += 6 to listOf(chained(holdTogether(steps), ::helper))
        steps.forEach { step ->
            step.rules.forEach { rule ->
                val reach = rule.input.size + rule.behind.size + rule.ahead.size
                longestRule = maxOf(longestRule, rule.input.size + rule.ahead.size)
                val shown = rule.toString().take(120)
                require(rule.input.size <= LONGEST_RUN) {
                    "step \"${step.name}\": a rule replaces ${rule.input.size} glyphs at once, and text engines stop at $LONGEST_RUN. The rule: $shown…"
                }
                for ((side, places) in listOf("behind" to rule.behind, "ahead" to rule.ahead)) {
                    require(places.size <= FARTHEST_LOOK) {
                        "step \"${step.name}\": a rule looks $side at ${places.size} glyphs, and $FARTHEST_LOOK is the most allowed. The rule: $shown…"
                    }
                }
                check(reach > 0)
            }
            lookups += if (step.fromEnd) 8 to step.rules.map { reversed(step, it) }
            else 6 to step.rules.flatMap { rule -> lower(step, rule).map { chained(it, ::helper) } }
        }
        helpers.keys.forEach { work ->
            lookups += when (work) {
                is Swap -> 1 to listOf(swap(work))
                is Spread -> 2 to listOf(spread(work))
                is Join -> 4 to listOf(join(work))
            }
        }

        // Script and feature lists: the same steps for every script, under one feature.
        val b = Bin()
        val scripts = Bin().u16(2).tag("DFLT").u16(14).tag("latn").u16(14).u16(4).u16(0).u16(0).u16(0xFFFF).u16(1).u16(0).done()
        val features = Bin().u16(1).tag(maker.feature).u16(8).u16(0).u16(named).apply { repeat(named) { u16(it) } }.done()
        b.u16(1).u16(0).u16(10).u16(10 + scripts.size).u16(10 + scripts.size + features.size)
        b.bytes(scripts).bytes(features)

        val listAt = b.size
        val list = Bin().u16(lookups.size)
        var at = 2 + 2 * lookups.size
        lookups.forEach { (_, tables) ->
            require(at <= 0xFFFF) { "\"${maker.name}\" has too many rules for one font: its lookup list passes 64 KB. Use classes to join rules together." }
            list.u16(at)
            at += 6 + 10 * tables.size
        }
        // Each lookup is followed at once by its extension stubs, 8 bytes each; the subtables come after all of them.
        var dataAt = at
        val data = Bin()
        val placed = HashMap<List<Byte>, Int>()
        lookups.forEach { (type, tables) ->
            val lookupAt = list.size
            list.u16(7).u16(0).u16(tables.size)
            tables.indices.forEach { list.u16(6 + 2 * tables.size + 8 * it) }
            tables.forEach { table ->
                val where = placed.getOrPut(table.asList()) { (dataAt + data.size).also { data.bytes(table); data.align() } }
                list.u16(1).u16(type).u32((where - list.size + 4).toLong())
            }
            check(list.size == lookupAt + 6 + 10 * tables.size)
        }
        dataAt = list.size
        check(dataAt == at)
        return b.bytes(list.done()).bytes(data.done()).done().also { check(listAt > 0) }
    }

    /**
     * A lookup that changes nothing: a typed glyph the rules mention, after another such glyph.
     *
     * Chromium keeps the shaping of the text before the cursor while somebody types, and reshapes from
     * the last place no rule reached across. A rule that is waiting for its last character has not
     * matched yet, so without this `99+1` would be kept as it stands and the `=` shaped alone. Matching
     * here marks all such neighbours as belonging together.
     */
    private fun holdTogether(steps: List<GlyphStep>): Lowered {
        val typed = maker.characters.values.toSet()
        val mentioned = steps.flatMap { it.rules }.flatMap { it.input + it.behind + it.ahead }.flatMap { it.ids }.filter { it in typed }.distinct()
        return Lowered(listOf(mentioned), listOf(mentioned), emptyList(), emptyList())
    }

    /** Split a rule until each output place copies from the input place that OpenType can copy it from. */
    private fun lower(step: GlyphStep, rule: GlyphRule): List<Lowered> {
        val behind = rule.behind.map { it.ids }
        val ahead = rule.ahead.map { it.ids }
        val output = rule.output ?: return listOf(Lowered(rule.input.map { it.ids }, behind, ahead, emptyList()))

        fun split(input: List<List<Int>>, out: List<List<Int>>, from: List<Int>): List<Lowered> {
            val n = input.size
            val m = out.size
            val stray = out.indices.firstOrNull { j ->
                val s = from[j]
                s >= 0 && when {
                    n <= m -> s != minOf(j, n - 1)
                    j == 0 -> s > n - m
                    else -> s != j + n - m
                }
            }
            if (stray != null) {
                val s = from[stray]
                return input[s].indices.flatMap { k ->
                    split(
                        input.mapIndexed { i, ids -> if (i == s) listOf(ids[k]) else ids },
                        out.mapIndexed { j, ids -> if (from[j] == s) listOf(ids[k]) else ids },
                        from.map { if (it == s) -1 else it },
                    )
                }
            }
            fun written(j: Int, k: Int) = if (from[j] < 0) out[j][0] else out[j][k]
            fun swapAt(place: Int, j: Int): Pair<Int, Work>? {
                val map = input[place].withIndex().associate { (k, id) -> id to written(j, k) }
                return if (map.all { it.key == it.value }) null else place to Swap(map)
            }
            val work: List<Pair<Int, Work>?> = when {
                n == m -> input.indices.map { swapAt(it, it) }
                n < m -> (0 until n - 1).map { swapAt(it, it) } +
                    ((n - 1) to Spread(input[n - 1].withIndex().associate { (k, id) -> id to (n - 1 until m).map { written(it, k) } }))
                else -> {
                    val joined = n - m + 1
                    val ways = input.take(joined).fold(1L) { a, ids -> a * ids.size }
                    require(ways <= MOST_JOINS) {
                        "step \"${step.name}\": \"${rule.toString().take(120)}\" joins $joined glyphs that can be chosen in $ways ways, more than the $MOST_JOINS allowed. " +
                            "Join them two at a time, or replace the extra ones with a blank(\"…\") glyph."
                    }
                    var choices = listOf(emptyList<Int>())
                    for (i in 0 until joined) choices = choices.flatMap { c -> input[i].indices.map { c + it } }
                    val map = choices.associate { c -> c.mapIndexed { i, k -> input[i][k] } to (if (from[0] < 0) out[0][0] else out[0][c[from[0]]]) }
                    // The places after the joined ones first, while their numbers still count from the match's start.
                    (1 until m).map { swapAt(it + n - m, it) } + (0 to Join(map))
                }
            }
            return listOf(Lowered(input, behind, ahead, work.filterNotNull()))
        }
        return split(rule.input.map { it.ids }, output.map { it.ids }, rule.sources())
    }

    private fun chained(rule: Lowered, helper: (Work) -> Int): ByteArray {
        val head = Bin()
        val covers = Covers(2 + 2 * (3 + rule.behind.size + rule.input.size + rule.ahead.size) + 2 + 4 * rule.work.size)
        head.u16(3)
        for (places in listOf(rule.behind.reversed(), rule.input, rule.ahead)) {
            head.u16(places.size)
            places.forEach { head.u16(covers.at(it)) }
        }
        head.u16(rule.work.size)
        rule.work.forEach { (place, work) -> head.u16(place).u16(helper(work)) }
        return head.bytes(covers.done()).done()
    }

    private fun reversed(step: GlyphStep, rule: GlyphRule): ByteArray {
        require(rule.input.size == 1 && (rule.output == null || rule.output.size == 1)) {
            "step \"${step.name}\" reads from the end, where a rule replaces one glyph with one glyph. This one does not: ${rule.toString().take(120)}"
        }
        val from = rule.input[0].ids
        val to = rule.output?.get(0)?.ids ?: from
        val map = from.withIndex().associate { (k, id) -> id to if (to.size == 1) to[0] else to[k] }.toSortedMap()
        val covers = Covers(10 + 2 * (rule.behind.size + rule.ahead.size + map.size))
        val b = Bin().u16(1).u16(covers.at(from)).u16(rule.behind.size)
        rule.behind.reversed().forEach { b.u16(covers.at(it.ids)) }
        b.u16(rule.ahead.size)
        rule.ahead.forEach { b.u16(covers.at(it.ids)) }
        b.u16(map.size)
        map.values.forEach { b.u16(it) }
        return b.bytes(covers.done()).done()
    }

    private fun swap(work: Swap): ByteArray {
        val map = work.map.toSortedMap()
        val covers = Covers(6 + 2 * map.size)
        val b = Bin().u16(2).u16(covers.at(map.keys)).u16(map.size)
        map.values.forEach { b.u16(it) }
        return b.bytes(covers.done()).done()
    }

    private fun spread(work: Spread): ByteArray {
        val map = work.map.toSortedMap()
        val covers = Covers(6 + 2 * map.size)
        val b = Bin().u16(1).u16(covers.at(map.keys)).u16(map.size)
        val rows = Bin()
        val rowsAt = 6 + 2 * map.size + covers.size
        map.values.forEach { row -> b.u16(rowsAt + rows.size); rows.u16(row.size); row.forEach { rows.u16(it) } }
        return b.bytes(covers.done()).bytes(rows.done()).done()
    }

    private fun join(work: Join): ByteArray {
        val sets = work.map.entries.groupBy { it.key[0] }.toSortedMap()
        val covers = Covers(6 + 2 * sets.size)
        val b = Bin().u16(1).u16(covers.at(sets.keys)).u16(sets.size)
        val body = Bin()
        val bodyAt = 6 + 2 * sets.size + covers.size
        sets.values.forEach { set ->
            b.u16(bodyAt + body.size)
            body.u16(set.size)
            var at = 2 + 2 * set.size
            set.forEach { body.u16(at); at += 4 + 2 * (it.key.size - 1) }
            set.forEach { (from, to) -> body.u16(to).u16(from.size); from.drop(1).forEach { body.u16(it) } }
        }
        return b.bytes(covers.done()).bytes(body.done()).done()
    }

    /** Coverage tables that follow a subtable's own [start] bytes, each written once. */
    private class Covers(private val start: Int) {
        private val out = Bin()
        private val seen = HashMap<List<Int>, Int>()
        val size get() = out.size

        fun at(ids: Collection<Int>): Int = seen.getOrPut(ids.distinct().sorted()) {
            val sorted = ids.distinct().sorted()
            val where = start + out.size
            val runs = ArrayList<IntArray>()
            sorted.forEach { id -> if (runs.isNotEmpty() && runs.last()[1] == id - 1) runs.last()[1] = id else runs += intArrayOf(id, id) }
            if (runs.size * 6 < sorted.size * 2) {
                out.u16(2).u16(runs.size)
                var index = 0
                runs.forEach { (a, z) -> out.u16(a).u16(z).u16(index); index += z - a + 1 }
            } else {
                out.u16(1).u16(sorted.size)
                sorted.forEach { out.u16(it) }
            }
            where
        }

        fun done() = out.done()
    }

    companion object {
        /** The most glyphs a rule may replace at once. HarfBuzz ignores a rule that replaces 65. */
        const val LONGEST_RUN = 64

        /** The most glyphs a rule may look at on one side: as far as the text engines have been tested, not where they stop. */
        const val FARTHEST_LOOK = 1000

        /** The most combinations one ligature lookup may list. */
        const val MOST_JOINS = 8000L
    }
}

/** Big-endian bytes. */
private class Bin {
    private var data = ByteArray(256)
    var size = 0
        private set

    fun u8(v: Int): Bin {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v.toByte()
        return this
    }

    fun u16(v: Int): Bin {
        require(v in 0..0xFFFF) { "a font table needed the number $v where the format has 16 bits; the font has too many rules or glyphs in one place" }
        return u8(v shr 8).u8(v and 0xFF)
    }

    fun i16(v: Int): Bin {
        require(v in -32768..32767) { "a font coordinate or width is $v; TrueType allows -32768 to 32767" }
        return u16(v and 0xFFFF)
    }

    fun u32(v: Long): Bin = u16((v shr 16 and 0xFFFF).toInt()).u16((v and 0xFFFF).toInt())

    fun tag(s: String): Bin = apply { require(s.length == 4); s.forEach { u8(it.code) } }

    fun bytes(b: ByteArray): Bin = apply { b.forEach { u8(it.toInt()) } }

    fun align(): Bin = apply { while (size % 4 != 0) u8(0) }

    fun done(): ByteArray = data.copyOf(size)
}

/**
 * The rings of [shape], which is in text space with y down, as TrueType rings in whole units with y up.
 *
 * A cubic is cut into equal pieces and each piece replaced by the quadratic that shares its ends. The
 * error of doing so falls with the cube of the number of pieces, by a known constant, so the number that
 * [tolerance] needs is worked out rather than searched for.
 *
 * Outer rings come out clockwise and holes the other way, which is TrueType's convention. The rings must
 * already run in opposite directions to each other; only the sense of the whole glyph is settled here.
 */
internal fun quadraticRings(shape: Shape, tolerance: Double): List<List<OutlinePoint>> {
    val rings = ArrayList<MutableList<OutlinePoint>>()
    val c = DoubleArray(6)
    var x = 0.0
    var y = 0.0
    fun put(px: Double, py: Double, on: Boolean) {
        val p = OutlinePoint(px.roundToInt(), (-py).roundToInt(), on)
        if (rings.last().lastOrNull() != p) rings.last() += p
    }
    val path = shape.getPathIterator(null)
    while (!path.isDone) {
        when (path.currentSegment(c)) {
            PathIterator.SEG_MOVETO -> { rings += mutableListOf<OutlinePoint>(); put(c[0], c[1], true); x = c[0]; y = c[1] }
            PathIterator.SEG_LINETO -> { put(c[0], c[1], true); x = c[0]; y = c[1] }
            PathIterator.SEG_QUADTO -> { put(c[0], c[1], false); put(c[2], c[3], true); x = c[2]; y = c[3] }
            PathIterator.SEG_CUBICTO -> {
                val px = doubleArrayOf(x, c[0], c[2], c[4])
                val py = doubleArrayOf(y, c[1], c[3], c[5])
                fun third(p: DoubleArray) = p[3] - 3 * p[2] + 3 * p[1] - p[0]
                val pieces = ceil(cbrt(hypot(third(px), third(py)) * sqrt(3.0) / 36 / tolerance)).toInt().coerceIn(1, 200)
                fun at(p: DoubleArray, t: Double) = (1 - t).let { u -> u * u * u * p[0] + 3 * u * u * t * p[1] + 3 * u * t * t * p[2] + t * t * t * p[3] }
                fun slope(p: DoubleArray, t: Double) = (1 - t).let { u -> 3 * (u * u * (p[1] - p[0]) + 2 * u * t * (p[2] - p[1]) + t * t * (p[3] - p[2])) }
                for (k in 0 until pieces) {
                    val a = k.toDouble() / pieces
                    val b = (k + 1.0) / pieces
                    // The mean of the two cubic control points' own estimates, (3c1 - p0)/2 and (3c2 - p3)/2.
                    fun control(p: DoubleArray) = (at(p, a) + at(p, b)) / 2 + (slope(p, a) - slope(p, b)) * (b - a) / 4
                    put(control(px), control(py), false)
                    put(at(px, b), at(py, b), true)
                }
                x = c[4]; y = c[5]
            }
        }
        path.next()
    }
    fun doubleArea(ring: List<OutlinePoint>) = ring.indices.sumOf { i ->
        val a = ring[i]
        val b = ring[(i + 1) % ring.size]
        a.x.toLong() * b.y - b.x.toLong() * a.y
    }
    val kept = rings.map { r -> if (r.size > 1 && r.last() == r.first()) r.dropLast(1) else r }.filter { it.size >= 3 && doubleArea(it) != 0L }
    val counterClockwise = (kept.maxByOrNull { abs(doubleArea(it)) }?.let { doubleArea(it) } ?: 0L) > 0
    return if (counterClockwise) kept.map { it.reversed() } else kept
}
