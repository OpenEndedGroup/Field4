package afield.media.image

import afield.media.image.util.NodeTool
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Byte pictures: which byte is where, what colour it is (in Kotlin and in the page), how wide a record is, and breaking files. */
class BytePictureTest {
    private val orders = listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)

    // ---- where a byte is ---------------------------------------------------------------------

    @Test
    fun `every byte has one pixel and every pixel gives its bytes back, at every look`() {
        val random = Random(3)
        for (look in ByteLook.entries) repeat(12) {
            val size = random.nextInt(1, 5000)
            val grid = ByteGrid(size, random.nextInt(1, 200), random.nextInt(0, size), look.bytes)
            val seen = IntArray(size)
            for (y in 0 until grid.rows) for (x in 0 until grid.columns) for (at in grid.bytesAt(x, y)) {
                seen[at]++
                assertEquals(x to y, grid.pixelOf(at), "$look $grid byte $at")
            }
            for (at in 0 until size) assertEquals(if (at < grid.offset) 0 else 1, seen[at], "$look $grid byte $at")
        }
        val grid = ByteGrid(100, 10, 5)
        assertNull(grid.pixelOf(4))
        assertNull(grid.pixelOf(100))
        assertEquals(-1, grid.byteAt(5, 9)) // the last row has 5 bytes
        assertTrue(grid.bytesAt(10, 0).isEmpty())
    }

    @Test
    fun `the page draws the colours Kotlin does, and finds the same bytes`() {
        val node = assertNotNull(NodeTool.resolveNode(), NodeTool.unavailableMessage())
        val random = Random(9)
        val floats = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN).also { b -> repeat(1024) { b.putFloat((100 * sin(it * 0.1)).toFloat()) } }.array()
        val bytes = random.nextBytes(3000) + ByteArray(700) + ByteArray(300) { -1 } + "the same words again ".repeat(60).toByteArray() + floats
        val original = bytes.copyOf(bytes.size - 50).also { it[4000] = 9; it[17] = 3 }
        val cases = buildList {
            for (look in ByteLook.entries) for (order in orders) for ((width, offset) in listOf(37 to 0, 64 to 13, 255 to 1))
                for (compare in listOf(false, true)) add(Triple(look to order, width to offset, compare))
        }
        val dir = Files.createTempDirectory("byte-picture")
        try {
            val script = checkNotNull(javaClass.getResourceAsStream("/byte-viewer.js")) { "byte-viewer.js is not on the classpath" }.use { it.readBytes() }
            Files.write(dir.resolve("viewer.js"), script)
            Files.write(dir.resolve("bytes"), bytes)
            Files.write(dir.resolve("original"), original)
            Files.writeString(dir.resolve("cases.json"), cases.joinToString(",", "[", "]") { (l, w, c) -> """["${l.first}",${l.second == ByteOrder.LITTLE_ENDIAN},${w.first},${w.second},$c]""" })
            Files.writeString(dir.resolve("run.js"), """
                const fs = require('fs'), path = require('path'), at = n => path.join(__dirname, n);
                (0, eval)(fs.readFileSync(at('viewer.js'), 'utf8'));
                const {Picture} = globalThis.fieldBytes, bytes = new Uint8Array(fs.readFileSync(at('bytes'))), original = new Uint8Array(fs.readFileSync(at('original')));
                const out = [];
                for (const [look, little, width, offset, compare] of JSON.parse(fs.readFileSync(at('cases.json'), 'utf8'))) {
                  const p = new Picture(bytes); p.original = compare ? original : null; p.set(width, offset, look, little);
                  const line = new Uint32Array(p.columns); let wrong = 0;
                  for (let y = 0; y < p.rows; y++) {
                    p.row(y, 0, p.columns, 1, line, 0); for (const v of line) out.push(v | 0);
                    for (let x = 0; x < p.columns; x++) { const s = p.span(x, y); out.push(s ? s[0] : -1, s ? s[1] : -1); if (s) for (let i = s[0]; i < s[1]; i++) { const q = p.pixelOf(i); if (q[0] !== x || q[1] !== y) wrong++; } }
                  }
                  out.push(wrong);
                }
                fs.writeFileSync(at('out'), Buffer.from(Int32Array.from(out).buffer));
            """.trimIndent())
            val run = ProcessBuilder(node, dir.resolve("run.js").toString()).redirectErrorStream(true).start()
            val said = run.inputStream.bufferedReader().readText()
            assertTrue(run.waitFor(60, TimeUnit.SECONDS) && run.exitValue() == 0, said)
            val page = ByteBuffer.wrap(Files.readAllBytes(dir.resolve("out"))).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
            for ((l, w, compare) in cases) {
                val (look, order) = l
                val grid = ByteGrid(bytes.size, w.first, w.second, look.bytes)
                val colours = byteColours(bytes, grid, look, order, 0, 0, grid.columns, grid.rows, original.takeIf { compare })
                for (y in 0 until grid.rows) {
                    for (x in 0 until grid.columns) assertEquals(colours[y * grid.columns + x], page.get(), "$look $order width ${w.first} offset ${w.second} compare $compare at $x, $y")
                    for (x in 0 until grid.columns) {
                        val span = grid.bytesAt(x, y)
                        assertEquals(if (span.isEmpty()) -1 to -1 else span.first to span.last + 1, page.get() to page.get(), "$look at $x, $y")
                    }
                }
                assertEquals(0, page.get(), "$look: bytes the page puts in another pixel")
            }
            assertEquals(0, page.remaining())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `numbers read back as they were written`() {
        for (order in orders) for (type in BufferElement.entries) {
            val b = ByteBuffer.allocate(16).order(order)
            for (v in listOf(0.0, 1.0, 100.0, if (type.signed) -7.0 else 7.0)) {
                type.write(b, 3, v)
                assertEquals(v, type.read(b, 3), "$type $order")
            }
        }
        val b = ByteBuffer.allocate(8)
        BufferElement.U32.write(b, 0, 4e9)
        assertEquals(4e9, BufferElement.U32.read(b, 0))
        BufferElement.U16.write(b, 0, 70000.0)
        assertEquals(65535.0, BufferElement.U16.read(b, 0))
        val file = byteArrayOf(9, 9, 1, 2, 3, 4)
        val canvas = bufferCanvas(file, width = 2, skip = 2)
        assertEquals(3f, canvas[0, 1])
        canvas[1, 1] = 77f
        assertEquals(77, file[5])
    }

    // ---- how wide ----------------------------------------------------------------------------

    /** [n] records of random fields, after a random header, and how long one is. */
    private fun layout(random: Random): Triple<List<String>, Int, ByteArray> {
        val kinds = listOf("smooth f32", "random f32", "smooth f64", "counter", "random i32", "smooth i16", "random i16", "enum", "random u8", "padding", "name")
        while (true) {
            val fields = List(random.nextInt(1, 9)) { kinds.random(random) }
            val n = 10.0.pow(random.nextDouble(1.7, 3.7)).toInt()
            fun walk(step: Double): DoubleArray { var v = 0.0; return DoubleArray(n) { v += (random.nextDouble() - 0.5) * 3.4 * step; v } }
            val columns = fields.map { kind ->
                fun bytes(size: Int, put: ByteBuffer.(Int) -> Unit) = size to ByteBuffer.allocate(size * n).order(ByteOrder.LITTLE_ENDIAN).also { b -> repeat(n) { b.put(it) } }.array()
                when (kind) {
                    "smooth f32" -> walk(random.nextDouble(0.01, 10.0)).let { w -> bytes(4) { putFloat(w[it].toFloat()) } }
                    "random f32" -> 10.0.pow(random.nextDouble(-2.0, 3.0)).let { s -> bytes(4) { putFloat(((random.nextDouble() - 0.5) * s).toFloat()) } }
                    "smooth f64" -> walk(1.0).let { w -> bytes(8) { putDouble(w[it]) } }
                    "counter" -> (random.nextInt(1, 50) to random.nextInt(1_000_000)).let { (k, from) -> bytes(4) { putInt(it * k + from) } }
                    "random i32" -> 10.0.pow(random.nextInt(1, 9)).toInt().let { most -> bytes(4) { putInt(random.nextInt(most)) } }
                    "smooth i16" -> walk(30.0).let { w -> bytes(2) { putShort(w[it].toInt().toShort()) } }
                    "random i16" -> bytes(2) { putShort(random.nextInt().toShort()) }
                    "enum" -> random.nextInt(2, 9).let { most -> bytes(1) { put(random.nextInt(most).toByte()) } }
                    "random u8" -> bytes(1) { put(random.nextInt().toByte()) }
                    "padding" -> bytes(random.nextInt(1, 8).let { it }) { repeat(capacity() / n) { put(0) } }
                    else -> bytes(random.nextInt(4, 24)) { val room = capacity() / n; val used = random.nextInt(1, room + 1); repeat(room) { k -> put(if (k < used) random.nextInt(97, 123).toByte() else 0) } }
                }
            }
            val width = columns.sumOf { it.first }
            if (width < 2) continue
            val header = if (random.nextBoolean()) random.nextBytes(random.nextInt(200)) else ByteArray(0)
            val body = ByteArray(width * n)
            var at = 0
            for ((size, data) in columns) { for (r in 0 until n) data.copyInto(body, r * width + at, r * size, (r + 1) * size); at += size }
            return Triple(fields, width, header + body)
        }
    }

    @Test
    fun `the record length is the first guess when any field is regular`() {
        val random = Random(20261230)
        // With only these there is nothing for a row to share with the next but a range of values.
        val irregular = setOf("random f32", "random i32", "random i16", "random u8", "padding")
        val right = mutableMapOf(true to 0, false to 0)
        val seen = mutableMapOf(true to 0, false to 0)
        repeat(500) {
            val (fields, width, bytes) = layout(random)
            val guesses = likelyWidths(bytes)
            val regular = fields.any { it !in irregular }
            seen[regular] = seen.getValue(regular) + 1
            if (guesses.firstOrNull()?.width == width) right[regular] = right.getValue(regular) + 1
            else println("missed $width bytes x ${bytes.size / width}: ${fields.joinToString()} -> ${guesses.take(3).map { "${it.width} (%.2f)".format(it.strength) }}")
        }
        println("likelyWidths: first guess right for ${right[true]} of ${seen[true]} layouts with a regular field, ${right[false]} of ${seen[false]} without")
        assertTrue(right.getValue(true) >= seen.getValue(true) * 0.98, "right for only ${right[true]} of ${seen[true]} with a regular field")
        assertTrue(right.getValue(false) >= seen.getValue(false) * 0.35, "right for only ${right[false]} of ${seen[false]} without one")
    }

    @Test
    fun `a multiple is listed under the width it repeats`() {
        val random = Random(1)
        val bytes = ByteArray(24 * 3000) { i -> if (i % 24 == 5) random.nextInt().toByte() else (i % 24 * 9).toByte() }
        val best = likelyWidths(bytes, maxWidth = 200).first()
        assertEquals(24, best.width)
        assertEquals(listOf(48, 72, 96, 120, 144, 168, 192), best.multiples)
        assertTrue(likelyWidths(bytes, maxWidth = 200).none { it.width in best.multiples })
    }

    @Test
    fun `rows of a picture and frames of a sound are found, and noise has no width`() {
        val picture = sky(200, 150).toBmpBytes()
        assertEquals(600, likelyWidths(picture).first().width, "${likelyWidths(picture)}")
        // A photograph's rows line up almost as well a pixel out, so the peak is a hill; 3 is true as well.
        val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)
        val raw = girl.pngRows(filter = 0).let { rows -> ByteArray(408 * 480 * 3) { rows.bytes[it / 1224 * 1225 + 1 + it % 1224] } }
        val guesses = likelyWidths(raw)
        assertEquals(1224, guesses.first().width, "$guesses")
        assertTrue(guesses.first().multiples.containsAll(listOf(2448, 3672, 4896)), "$guesses")
        assertTrue(guesses.any { it.width == 3 }, "$guesses")
        val sound = ByteBuffer.allocate(4 * 30000).order(ByteOrder.LITTLE_ENDIAN)
        repeat(30000) { sound.putShort((9000 * sin(it * 0.031)).toInt().toShort()).putShort((400 * sin(it * 0.17)).toInt().toShort()) }
        // The frame, and perhaps one turn of the wave as well.
        assertTrue(4 in likelyWidths(sound.array()).map { it.width }, "${likelyWidths(sound.array())}")
        assertEquals(emptyList(), likelyWidths(Random(4).nextBytes(100_000)))
        assertEquals(emptyList(), likelyWidths(ByteArray(5000)))
        assertEquals(emptyList(), likelyWidths(byteArrayOf(1, 2, 3)))
    }

    // ---- picked bytes ------------------------------------------------------------------------

    @Test
    fun `a pick is the same bytes at any width, and gives whole records`() {
        val bytes = ByteBuffer.allocate(8 + 12 * 50).order(ByteOrder.LITTLE_ENDIAN).also { b -> b.putLong(0); repeat(50) { b.putInt(it).putFloat(it * 0.5f).putInt(-it) } }.array()
        val run = BytePick(8 + 12 * 3 + 5, 12)
        assertEquals(listOf(3, 4), run.records(bytes, 12, offset = 8) { i32(0) })
        assertEquals(listOf(1.5f, 2f), run.records(bytes, 12, offset = 8) { f32(4) })
        val column = BytePick(8 + 4, 4, stride = 12, count = 50)
        assertEquals(200, column.size)
        assertContentEquals(FloatArray(50) { it * 0.5f }.toList(), column.bytes(bytes).records(4) { f32(0) })
        for (pick in listOf(run, column)) {
            val listed = pick.ranges.flatten().toSet()
            assertEquals(pick.size, listed.size)
            for (at in bytes.indices) assertEquals(at in listed, at in pick, "byte $at of $pick")
        }
        assertFailsWith<IllegalArgumentException> { bytes.records(12) { f64(8) } }
        assertEquals("abc", byteArrayOf(97, 98, 99, 0, 100).records(5) { text(0, 5) }.single())
    }

    // ---- breaking ----------------------------------------------------------------------------

    private fun sky(w: Int, h: Int) = Img.generateRGB(w, h) { x, y ->
        val v = (0.5 + 0.3 * sin(x * 0.07) * sin(y * 0.05) + 0.2 * y / h).toFloat()
        Triple(v, v * v, 1 - v)
    }

    @Test
    fun `an edit changes the chosen bytes of a copy and nothing else`() {
        val was = Random(2).nextBytes(1000)
        val keep = was.copyOf()
        val edits: List<Pair<String, Glitch.() -> Unit>> = listOf(
            "shift" to { shift(7) }, "repeat" to { repeat(9) }, "sort" to { sort(50, 3) }, "reverse" to { reverse(40) }, "shuffle" to { shuffle(16) },
            "noise" to { noise(0.5) }, "add" to { add(3) }, "paste" to { paste(ByteArray(30) { 5 }) },
        )
        for ((name, edit) in edits) for (pick in listOf(BytePick(100, 300), BytePick(101, 3, 20, 30))) {
            val now = was.glitch(pick, edit)
            assertContentEquals(keep, was, name)
            assertTrue(was.indices.any { now[it] != was[it] }, "$name did nothing")
            for (i in was.indices) if (i !in pick) assertEquals(was[i], now[i], "$name changed byte $i, outside $pick")
            if (name in setOf("shift", "sort", "reverse", "shuffle")) assertContentEquals(pick.bytes(was).sorted(), pick.bytes(now).sorted(), "$name lost bytes")
        }
        val swapped = was.glitch(0 until 100) { swap(500) }
        assertContentEquals(was.copyOfRange(500, 600), swapped.copyOfRange(0, 100))
        assertContentEquals(was.copyOfRange(0, 100), swapped.copyOfRange(500, 600))
        assertFailsWith<IllegalArgumentException> { was.glitch(0 until 100) { swap(50) } }
        assertContentEquals(byteArrayOf(3, 1, 2), byteArrayOf(1, 2, 3).glitch { shift(1) })
    }

    @Test
    fun `sound files open whole, and the parts of each cover it once`() {
        val img = sky(90, 60)
        val files = mapOf("bmp" to img.toBmpBytes(), "png" to img.toPngBytes(), "jpeg" to img.toJpegBytes(0.95), "gif" to img.toGif(bitPrice = 0.0).bytes)
        for ((name, bytes) in files) {
            for (strict in listOf(false, true)) {
                val open = decodePicture(bytes, strict)
                assertEquals(emptyList(), open.trouble, name)
                assertEquals(60, open.rows, name)
                assertTrue(open.image!!.meanAbsDiff(img) < 0.03, "$name: ${open.image!!.meanAbsDiff(img)}")
            }
            val parts = fileParts(bytes)
            assertEquals(bytes.indices.toList(), parts.flatMap { it.range }, name)
            assertEquals("pixels", parts.maxBy { it.range.last - it.range.first }.name, name)
        }
        assertEquals(emptyList(), fileParts(ByteArray(40)))
    }

    @Test
    fun `one changed byte stops a strict PNG reader and not a forgiving one`() {
        val png = sky(90, 60).toPngBytes()
        val pixels = fileParts(png).first { it.name == "pixels" }.range
        val broken = png.glitch(pixels.last - 200..pixels.last - 200) { add(1) }
        assertNull(decodePicture(broken, strict = true).image)
        val open = decodePicture(broken)
        assertNotNull(open.image)
        assertTrue(open.trouble.any { "checksum" in it }, "${open.trouble}")
    }

    @Test
    fun `a PNG broken under its compression is a sound file again`() {
        val img = sky(90, 60)
        for (filter in 0..4) {
            val rows = img.pngRows(filter)
            val whole = decodePicture(rows.png(), strict = true)
            assertEquals(emptyList(), whole.trouble)
            assertEquals(0.0, whole.image!!.meanAbsDiff(decodePicture(img.toPngBytes()).image!!), "filter $filter")
            assertEquals(0.0, imgFromBytes(rows.png(), 3).meanAbsDiff(whole.image!!), "ImageIO, filter $filter")
            assertContentEquals(rows.bytes, pngRows(rows.png()).bytes)
            // The byte at row 20, pixel 30, red.
            val at = 20 * rows.rowBytes + 1 + 30 * 3
            val hit = decodePicture(rows.glitch(at..at) { add(90) }.png(), strict = true).image!!
            val changed = buildSet { for (y in 0 until 60) for (x in 0 until 90) if (hit.at(x, y) != whole.image!!.at(x, y)) add(x to y) }
            val expected = when (filter) {
                0 -> setOf(30 to 20)
                1 -> (30 until 90).map { it to 20 }.toSet()
                2 -> (20 until 60).map { 30 to it }.toSet()
                else -> null
            }
            if (expected != null) assertEquals(expected, changed, "filter $filter")
            else assertTrue(changed.size > 60 && changed.all { it.second >= 20 }, "filter $filter changed ${changed.size}")
        }
    }

    @Test
    fun `no damage makes the readers throw`() {
        val img = sky(60, 40)
        val files = mapOf("bmp" to img.toBmpBytes(), "png" to img.toPngBytes(), "jpeg" to img.toJpegBytes(), "gif" to img.toGif().bytes)
        val random = Random(8)
        for ((name, bytes) in files) {
            var opened = 0
            repeat(150) { k ->
                val from = random.nextInt(bytes.size)
                val broken = bytes.glitch(from until random.nextInt(from + 1, bytes.size + 1)) { noise(0.05, seed = k) }
                if (decodePicture(broken).image != null) opened++
                decodePicture(broken, strict = true)
                fileParts(broken)
            }
            println("$name: $opened of 150 damaged files gave a picture")
        }
    }
}
