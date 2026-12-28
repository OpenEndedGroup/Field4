package afield.animation.mocap

import afield.io.mocap.Bvh
import afield.math.linalg.Vec3
import java.nio.file.Path
import kotlin.math.*
import kotlin.test.*

class MotionTreeTest {
    @Test
    fun balletMecaniqueDropouts() {
        val samples =
            Path.of("public/docs/assets/motion_recordings/stairs.txt").toFile().readLines()
                .filter { it.isNotBlank() }
                .map { line ->
                    line.split(" ").filter { it != "-" }.associate {
                        val (id, x, y) = it.split(",")
                        id.toInt() to Vec3(x.toFloat(), y.toFloat(), 0f)
                    }
                }
        assertEquals(296, samples.size)
        assertEquals(82, samples.count { it.isEmpty() })
        val tree = MotionTree<Int>()
        val inner = MotionTree<Long>()
        val frames =
            samples.map { pose ->
                val f = tree.update(pose, 1.0 / 16)
                val g = inner.update(f, 1.0 / 16)
                assertEquals(f.junctions.map { it.id }.toSet(), g.terminalIds.keys)
                tree.validate()
                inner.validate()
                for (layer in listOf(f, g)) {
                    for (p in layer.vertices.values + layer.ghosts) {
                        assertTrue(p.position.isFinite() && p.velocity.isFinite())
                        assertTrue(p.presence in 0.0..1.0)
                    }
                }
                for ((key, position) in pose) {
                    val leaf = f.vertices.getValue(f.terminalIds.getValue(key))
                    assertTrue(leaf.position.distance(position) < .001f)
                }
                f
            }
        // A one-frame miss, then six missing frames during the same climb.
        val wrist = frames[106].terminalIds.getValue(15)
        assertEquals(1.0, frames[107].vertices.getValue(wrist).presence)
        assertEquals(wrist, frames[108].terminalIds[15])
        assertTrue(frames[141].vertices.getValue(wrist).presence in 0.4..0.5)
        assertEquals(wrist, frames[142].terminalIds[15])
        // The longer gap crosses grace + fade. No retired ID may reappear.
        assertTrue(frames[183].vertices.isEmpty())
        assertTrue(frames[184].junctions.isNotEmpty())
        assertTrue(frames[184].vertices.keys.intersect(frames[166].vertices.keys).isEmpty())
    }

    @Test
    fun movingCloud() {
        val tree = MotionTree<Int>()
        var reconnects = 0
        var previous = emptyMap<Long, MotionTreePoint>()
        repeat(700) { frame ->
            val input =
                (0 until 20)
                    .filter { frame < 600 && (frame + it * 17) % 150 < 120 }
                    .associateWith { i ->
                        val t = frame * .02 + i * .8
                        Vec3(cos(t).toFloat(), sin(t * 1.3).toFloat(), sin(t * .7).toFloat())
                    }
            val f = tree.update(input, 1.0 / 60)
            tree.validate()
            for (p in f.junctions + f.ghosts) {
                assertTrue(p.position.isFinite() && p.velocity.isFinite())
                if (!p.vestigial)
                    previous[p.id]?.let {
                        assertTrue(
                            Vec3(p.position).sub(it.position).mul(60f).distance(p.velocity) <
                                .0001f,
                        )
                    }
            }
            previous = f.vertices
            for (event in f.events.filter { it.kind == "reconnect" }) {
                reconnects++
                val (a, b) = event.ids
                assertEquals(f.vertices.getValue(a).position, f.vertices.getValue(b).position)
            }
        }
        assertTrue(previous.isEmpty())
        assertTrue(reconnects > 0)
        assertTrue(tree.update(emptyMap(), 1.0).vertices.isEmpty())
    }

    @Test
    fun dropoutsAndSnapshots() {
        val tree = MotionTree<String>()
        val points = mapOf("a" to Vec3(), "b" to Vec3(1f), "c" to Vec3(2f))
        val initial = tree.update(points, .1)
        val id = initial.terminalIds["a"]
        val bud = initial.junctions.single().id
        val absent = points - "a"
        tree.update(absent, .08)
        assertEquals(id, tree.update(points, .1).terminalIds["a"])
        tree.config = tree.config.copy(vestigeLifetime = 1.0)
        val retired = tree.update(absent, .61)
        assertEquals(bud, retired.ghosts.single().id)
        assertEquals(1.0, retired.ghosts.single().presence)
        assertTrue(bud !in retired.vertices && retired.trackedPoints().isEmpty())
        assertNotEquals(id, tree.update(points, .01).terminalIds["a"])
        tree.config = tree.config.copy(vestigeLifetime = 0.0)
        assertEquals(.49, tree.update(points, .5).ghosts.single().presence, 1e-6)
        assertTrue(tree.update(points, .5).ghosts.isEmpty())
        assertEquals(3, initial.edges.size)
        tree.reset()
        assertNotEquals(id, tree.update(points, .01).terminalIds["a"])
        assertFailsWith<IllegalArgumentException> { tree.update(points, 0.0) }
        assertFailsWith<IllegalArgumentException> { tree.update(mapOf("d" to Vec3(Float.NaN)), .1) }
        tree.validate()
    }

    @Test
    fun isolatedLeafAndPrediction() {
        val tree = MotionTree<Int>(MotionTreeConfig(rigidity = 0.0))
        val p = Vec3()
        val start = tree.update(mapOf(42 to p), .1)
        val id = start.terminalIds.getValue(42)
        assertTrue(start.edges.isEmpty())
        p.x = 1f
        val moved = tree.update(mapOf(42 to p), .1).vertices.getValue(id)
        assertEquals(0f, start.vertices.getValue(id).position.x)
        assertEquals((1 - exp(-1.0)).toFloat(), moved.position.x, 1e-6f)
        moved.position.x = -100f
        val predicted = tree.update(emptyMap(), .1).vertices.getValue(id)
        assertTrue(predicted.position.x > .63f)
        assertTrue(predicted.velocity.x in 0f..moved.velocity.x)
        assertEquals(1.0, predicted.presence)
        val faded = tree.update(emptyMap(), .25).vertices.getValue(id)
        assertEquals(.5, faded.presence, 1e-6)
        assertTrue(tree.update(emptyMap(), .26).vertices.isEmpty())
        tree.validate()
    }

    @Test
    fun geometryAndContacts() {
        val tree = MotionTree<Int>()
        val target = MotionTreeTarget(.2, .3)
        val input = mapOf(1 to Vec3(-1f, 0f, 0f), 2 to Vec3(1f, 0f, 0f))
        val f = tree.update(input, .1)
        assertEquals(.5, f.closestBranch(Vec3())!!.fraction)
        assertEquals(MotionContact.ENTER, target.update(f, Vec3()))
        assertEquals(MotionContact.HOLD, target.update(f, Vec3(0f, .25f, 0f)))
        assertEquals(MotionContact.EXIT, target.update(f, Vec3(2f, 0f, 0f)))
        assertEquals(MotionContact.OUTSIDE, target.update(f, Vec3(0f, .25f, 0f)))
        val triangle = input + (3 to Vec3(0f, sqrt(3f), 0f))
        repeat(20) { tree.update(triangle, .1) }
        val settled = tree.update(triangle, .1)
        assertEquals(1f / sqrt(3f), settled.junctions.single().position.y, .0001f)
        assertEquals(6, settled.branches().nodes.size)
        tree.reset()
        val same = tree.update(triangle.mapValues { Vec3() }, .1)
        assertEquals(0.0, same.closestBranch(Vec3())!!.distance)
        assertTrue(tree.update(emptyMap(), .7).vertices.isEmpty())
        tree.validate()
    }

    @Test
    fun translationCarriesTwoGenerationsImmediately() {
        val first = MotionTree<Int>(MotionTreeConfig(gain = 1.0))
        val second = MotionTree<Long>(MotionTreeConfig(gain = 1.0))
        val input =
            (0..11).associateWith {
                Vec3(cos(it.toDouble()).toFloat(), sin(it * .6).toFloat(), it * .1f)
            }
        fun sample(p: Map<Int, Vec3>): List<MotionTreeFrame<*>> {
            val a = first.update(p, .02)
            return listOf(a, second.update(a, .02))
        }
        for (frame in sample(input)) assertTrue(frame.junctions.all { it.velocity.length() == 0f })
        repeat(19) { sample(input) }
        val before = sample(input)
        val shift = Vec3(1.2f, -.7f, .4f)
        val after = sample(input.mapValues { Vec3(it.value).add(shift) })
        for (g in before.indices) for ((id, p) in before[g].vertices) {
            val displacement = Vec3(after[g].vertices.getValue(id).position).sub(p.position)
            assertTrue(displacement.distance(shift) < .002f, "generation $g, $id: $displacement")
        }
    }

    @Test
    fun rigidityReducesStretchOnDance() {
        val take = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_02.bvh.gz")
        val keys =
            take.joints
                .filter { it.parent < 0 || it.offset.any { d -> d != 0.0 } }
                .map { it.name }
                .toSet()
        // Compare identical topology and pinned leaves so smoothing cannot hide deformation.
        fun stretch(rigidity: Double): Double {
            val tree =
                MotionTree<String>(
                    MotionTreeConfig(rigidity = rigidity, gain = 1.0, attack = .0001),
                )
            var last = emptyMap<Pair<Long, Long>, Float>()
            var sum = 0.0
            for (i in take.restPoseFrames until take.frameCount step 4) {
                val input = take.trackedPoints(i, .056, true).filterKeys { it in keys }
                val f = tree.update(input, 4 * take.frameTime)
                val lengths =
                    f.edges.associate {
                        (it.a.id to it.b.id) to it.a.position.distance(it.b.position)
                    }
                if (last.isNotEmpty())
                    for ((key, value) in lengths) sum += abs(value - last.getValue(key))
                last = lengths
            }
            return sum
        }
        val soft = stretch(0.0)
        val rigid = stretch(1.0)
        println("CMU accumulated absolute length change: soft=$soft rigid=$rigid")
        assertTrue(rigid < soft)
    }

    @Test
    fun cmuDanceAndHandSites() {
        for (name in listOf("05_02", "05_07", "05_09", "05_12", "05_14", "05_18")) {
            val take = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$name.bvh.gz")
            val tree = MotionTree<String>()
            val hands = MotionTree<String>()
            val unique =
                take.joints
                    .filter { j -> j.parent < 0 || j.offset.any { it != 0.0 } }
                    .map { it.name }
                    .toSet()
            val tips = unique.filter { "Hand" in it || "Thumb" in it }
            assertEquals(8, tips.size)
            assertTrue("LThumb_end" in tips && "RightHandIndex1_end" in tips)
            for (i in take.restPoseFrames until take.frameCount step 4) {
                val pose = take.trackedPoints(i, scale = .056, center = true)
                assertEquals(0f, pose.getValue("Hips").x, 1e-6f)
                assertEquals(0f, pose.getValue("Hips").z, 1e-6f)
                assertTrue(pose.values.all { it.isFinite() })
                val full = tree.update(pose.filterKeys { it in unique }, take.frameTime * 4)
                val small = hands.update(pose.filterKeys { it in tips }, take.frameTime * 4)
                assertEquals(unique.size - 2, full.junctions.size)
                assertEquals(6, small.junctions.size)
                tree.validate()
                hands.validate()
            }
        }
    }

    @Test
    fun recordedGenerations() {
        val clip =
            MotionRecording(
                    Path.of("public/docs/assets/motion_recordings/ardy-somersault-seed0.f4motion"),
                )
                .clip()
        val tree = MotionTree<String>()
        val next = MotionTree<Long>()
        val paths = MotionTreeTrails(8)
        val count = clip.skeleton.size - 4
        for (frame in clip.frames) {
            val first = tree.update(frame.executed.trackedPoints(clip.skeleton), .05)
            val second = next.update(first, .05)
            assertEquals(count, second.junctions.size)
            assertEquals(count * 6, second.marks(.01).nodes.size)
            assertTrue(paths.update(second).nodes.size <= count * 8)
            tree.validate()
            next.validate()
        }
        val empty = next.update(emptyMap(), .7)
        repeat(8) { paths.update(empty) }
        assertTrue(paths.update(empty).nodes.isEmpty())
    }
}
