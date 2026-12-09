package afield.graphics.three

import afield.math.linalg.vec
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `label(at, text, group = n)`: a label travels with explode group `n`, as a mesh with `group = n`
 * does. The viewer moves it with the same `explodeApply` the meshes use, so this checks the group
 * reaches the payload and that the region, given the label's one point and group, puts it on its part.
 */
class ThreeLabelGroupTest {

    @Test
    fun theGroupReachesThePayload() {
        val payload = ThreeSceneBuilder(12).apply {
            label(vec(1.0, 2.0, 3.0), "on part 2", style = "chip", group = 2)
            label(vec(4.0, 5.0, 6.0), "stays put")
        }.payload("test")
        assertEquals(listOf(2, -1), payload.labels.map { it.group })
        val wire = Json.encodeToString(ThreeLabel.serializer(), payload.labels[0])
        assertEquals(2, Json.decodeFromString(ThreeLabel.serializer(), wire).group)
    }

    @Test
    fun theViewerMovesALabelByItsGroupsOffset() {
        ViewerJavaScript.Session.open(
            regionName = "inspector-explode",
            exports = ViewerJavaScript.KNOWN_REGIONS.getValue("inspector-explode"),
        ).use { js ->
            val offsets = js.fromJson("[[0,0,0],[10,0,0],[0,-5,2]]")
            fun moved(group: Int): List<Double> {
                val p = js.call("explodeApply", js.fromJson("[1,2,3]"), js.fromJson("[$group]"), offsets, null)
                return List(3) { p.getArrayElement(it.toLong()).asDouble() }
            }
            assertEquals(listOf(11.0, 2.0, 3.0), moved(1))
            assertEquals(listOf(1.0, -3.0, 5.0), moved(2))
            // No group, or one the scene does not have, leaves the label where it was put.
            assertEquals(listOf(1.0, 2.0, 3.0), moved(-1))
            assertEquals(listOf(1.0, 2.0, 3.0), moved(7))
        }
    }
}
