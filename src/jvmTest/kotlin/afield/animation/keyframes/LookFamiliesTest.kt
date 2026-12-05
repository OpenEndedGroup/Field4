package afield.animation.keyframes

import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.io.path.ExperimentalPathApi
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Look families and the neighbour graph moved from `keyframe_distance.js` into Kotlin. The expected
 * values below are what the deleted JavaScript (`clusterLooks`, `cutLookFamilies`,
 * `connectedLookEdges`) returned for the same matrix under node, so the browser shows the same
 * families and links as before.
 */
class LookFamiliesTest {
    // Weighted L1 distances between nine 2-D points in three loose groups plus an outlier.
    private val points = listOf(0.0 to 0.0, 1.0 to 0.2, 0.3 to 1.1, 5.0 to 5.0, 5.5 to 4.2, 4.7 to 6.1, 10.0 to 0.0, 10.4 to 0.9, 2.5 to 7.7)
    private val matrix = Array(points.size) { i ->
        DoubleArray(points.size) { j -> Math.abs(points[i].first - points[j].first) + 1.7 * Math.abs(points[i].second - points[j].second) }
    }

    private val expectedFamilies = mapOf(
        1 to listOf(listOf(0, 1, 2, 3, 4, 5, 6, 7, 8) to 13.732),
        2 to listOf(listOf(0, 1, 2, 6, 7) to 10.645, listOf(3, 4, 5, 8) to 6.986666666666666),
        3 to listOf(listOf(0, 1, 2) to 2.2, listOf(6, 7) to 1.93, listOf(3, 4, 5, 8) to 6.986666666666666),
        4 to listOf(listOf(0, 1, 2) to 2.2, listOf(6, 7) to 1.93, listOf(3, 4, 5) to 3.1, listOf(8) to 0.0),
        5 to listOf(listOf(0, 1, 2) to 2.2, listOf(6, 7) to 1.93, listOf(3, 4) to 1.86, listOf(5) to 0.0, listOf(8) to 0.0),
        6 to listOf(listOf(0, 1) to 1.34, listOf(2) to 0.0, listOf(6, 7) to 1.93, listOf(3, 4) to 1.86, listOf(5) to 0.0, listOf(8) to 0.0),
    )

    @Test
    fun familiesMatchTheBrowsersFormerAverageLinkage() {
        val root = lookFamilyTree(matrix, matrix.indices.toList())
        for ((k, expected) in expectedFamilies) {
            val cut = cutLookFamilies(listOf(root), k)
            assertEquals(expected.map { it.first }, cut.map { it.leaves().sorted() }, "members at k=$k")
            expected.zip(cut).forEach { (e, node) -> assertEquals(e.second, node.height, 1e-9, "height at k=$k") }
        }
        assertEquals(9, cutLookFamilies(listOf(root), 20).size)
    }

    @Test
    fun neighbourGraphMatchesTheBrowsersFormerEdges() {
        val expected = listOf(
            listOf(0, 1), listOf(0, 2), listOf(0, 6), listOf(1, 2), listOf(1, 6), listOf(2, 4),
            listOf(3, 4), listOf(3, 5), listOf(3, 8), listOf(4, 5), listOf(5, 8), listOf(6, 7)
        )
        assertEquals(expected, connectedLookEdges(matrix).sortedWith(compareBy({ it[0] }, { it[1] })))
        assertEquals(emptyList(), connectedLookEdges(arrayOf(doubleArrayOf(0.0))))
    }

    @Test
    fun schemaForestKeepsOneTreePerSchema() {
        val root = lookFamilyTree(matrix, listOf(4))
        assertEquals(listOf(4), root.leaves())
        val forest = listOf(lookFamilyTree(matrix, listOf(0, 1, 2)), lookFamilyTree(matrix, listOf(6, 7)))
        assertEquals(listOf(listOf(0, 1, 2), listOf(6, 7)), cutLookFamilies(forest, 1).map { it.leaves() })
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(6, 7)), cutLookFamilies(forest, 3).map { it.leaves() })
    }

    @OptIn(ExperimentalPathApi::class)
    @Test
    fun savedLooksAnswersDistancesNeighboursAndFamiliesFromDisk() {
        val dir = Files.createTempDirectory("look-families")
        try {
            val scope = KeyframeScope()
            for ((name, p) in listOf("a" to (0.0 to 0.0), "b" to (0.1 to 0.0), "c" to (5.0 to 5.0), "d" to (5.0 to 5.2))) {
                scope.Key("x" to p.first, "y" to p.second).save(dir.resolve("$name.json"))
            }
            val looks = scope.savedLooks(dir, standardize = false)
            assertEquals(listOf("a", "b", "c", "d"), looks.names.sorted())
            assertEquals(0.1, looks.distance("a", "b"), 1e-9)
            assertEquals("b", looks.nearest("a", 1).single().first)
            assertEquals(setOf(setOf("a", "b"), setOf("c", "d")), looks.families(2).map { it.toSet() }.toSet())
            assertEquals(3, looks.neighbourLinks().size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
