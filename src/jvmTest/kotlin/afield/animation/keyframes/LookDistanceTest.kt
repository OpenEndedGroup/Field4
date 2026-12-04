package afield.animation.keyframes

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LookDistanceTest {
    private fun look(id: Int, schema: Int, vararg values: Pair<String, KValue>): KeyframeFile {
        val name = "look-$id.json"
        return KeyframeFile(id, Path.of(name), name, schema, values.toMap(), emptyList())
    }

    private fun scalar(number: Double) = KValue.Num(NumKind.DOUBLE, number)

    private fun measure(vararg keys: KeyframeFile, options: LookDistanceOptions = LookDistanceOptions(), center: Int? = null) =
        KeyframeCollection(Path.of("."), "**", keys.toList(), emptyList()).measureLookDistance(options, center)

    @Test
    fun rawAndStandardizedComponentsAndSourceDistanceShareOneMatrix() {
        val a = look(0, 9, "width" to scalar(2.0), "shift" to KValue.Vec2(0f, 1f),
            "program" to KValue.StackSL("input  0.2 *"), "old" to KValue.Bool(true))
        val b = look(1, 9, "width" to scalar(8.0), "shift" to KValue.Vec2(4f, 1f),
            "program" to KValue.StackSL("input\n0.8 *"))
        val raw = measure(a, b, options = LookDistanceOptions(standardize = false), center = 1)
        assertEquals(1, raw.centerId)
        assertEquals(11.0 + 1.0 / 3.0, raw.matrix[0][1], 1e-12)
        assertEquals(raw.matrix[0][1], raw.matrix[1][0])
        assertEquals(0.0, raw.matrix[1][1])
        assertEquals(listOf("width", "shift", "old", "program"), raw.neighbours.single().lanes.map { it.name })
        val standardized = measure(a, b)
        assertEquals(5.0 + 1.0 / 3.0, standardized.matrix[0][1], 1e-12)
        val onlyPrograms = measure(a, b, options = LookDistanceOptions(numericWeight = 0.0, sourceWeight = 3.0, otherWeight = 0.0))
        assertEquals(1.0, onlyPrograms.matrix[0][1], 1e-12)
    }

    @Test
    fun changedLaneFilterKeepsTheReferenceWhenItMatchesSchemaAndName() {
        val a = look(0, 2, "main" to scalar(0.0))
        val b = look(1, 2, "main" to scalar(0.0), "extra" to KValue.Bool(true))
        val c = look(2, 3, "main" to scalar(3.0))
        val d = look(3, 2, "main" to scalar(3.0))
        val e = look(4, 2)
        val filtered = measure(a, b, c, d, e, options = LookDistanceOptions(
            schema = 2, namePattern = "look-[0234]", changedLanePattern = "^main$"
        ), center = 0)
        assertEquals(listOf(0, 3, 4), filtered.ids)
        assertEquals(0, filtered.centerId)
        assertEquals("Missing", filtered.neighbours.last().lanes.single().kind)
        assertFailsWith<IllegalArgumentException> {
            measure(a, b, options = LookDistanceOptions(changedLanePattern = "main"))
        }
    }

    @Test
    fun sourceBlocksUseEditDistanceAndWhitespaceAloneHasNoCost() {
        val a = look(0, 2, "program" to KValue.SourceBlock("a", "val q = 1"))
        val b = look(1, 2, "program" to KValue.SourceBlock("a", "val\n q  = 1"))
        val c = look(2, 2, "program" to KValue.SourceBlock("a", "val q = 2"))
        val result = measure(a, b, c)
        assertEquals(0.0, result.matrix[0][1])
        assertEquals(0.25, result.matrix[0][2])
        val raw = measure(a, b, c, options = LookDistanceOptions(normalizeSource = false))
        assertEquals(1.0, raw.matrix[0][2])
    }

    @Test
    fun precomputedDistancesProduceThreeDimensionalCoordinates() {
        val keys = Array(4) { i -> look(i, 3, "x" to scalar((i * i).toDouble()), "y" to scalar((i % 3).toDouble())) }
        val result = measure(*keys, options = LookDistanceOptions(project = true))
        val coordinates = assertNotNull(result.coordinates)
        assertEquals(keys.size, coordinates.size)
        assertTrue(coordinates.all { row -> row.size == 3 && row.all(Double::isFinite) })
        assertTrue(coordinates.drop(1).any { !coordinates[0].contentEquals(it) })
    }
}
