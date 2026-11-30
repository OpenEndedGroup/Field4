package afield.ai.planning

import java.io.DataOutputStream
import java.io.File
import kotlin.random.Random
import kotlin.test.Test

/**
 * Writes a Push-T training set for the out-of-process trainer (`python/pusht_train/`), off by
 * default: `PUSHT_EXPORT=<dir>`. Each record is one transition: 8 state doubles, 2 action doubles,
 * 8 next-state doubles, plus an episode id and step index, little-endian float32, so windows can be
 * rebuilt. Contact play, random play and noisy exact-planner episodes.
 */
class PushTDatasetExport {
    @Test
    fun export() {
        val dir = System.getenv("PUSHT_EXPORT") ?: return
        val contact = System.getenv("PUSHT_CONTACT")?.toInt() ?: 30000
        val random = System.getenv("PUSHT_RANDOM")?.toInt() ?: 5000
        val planner = System.getenv("PUSHT_PLANNER")?.toInt() ?: 1200
        val length = 40
        val episodes = ArrayList<Pair<List<DoubleArray>, List<DoubleArray>>>()
        episodes += (0 until contact).toList().parallelStream().map { contactPlay(Random(1_000_000 + it), length) }.toList()
        episodes += (0 until random).toList().parallelStream().map { randomPlay(Random(2_000_000 + it), length) }.toList()
        episodes += plannerPlay(planner, length, 77)
        File(dir).mkdirs()
        val out = DataOutputStream(File(dir, "pusht_transitions.f32").outputStream().buffered(1 shl 20))
        val buf = java.nio.ByteBuffer.allocate(20 * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var n = 0
        for ((e, ep) in episodes.withIndex()) {
            val (s, a) = ep
            for (t in a.indices) {
                buf.clear()
                for (v in s[t]) buf.putFloat(v.toFloat())
                for (v in a[t]) buf.putFloat(v.toFloat())
                for (v in s[t + 1]) buf.putFloat(v.toFloat())
                buf.putFloat(e.toFloat()); buf.putFloat(t.toFloat())
                out.write(buf.array())
                n++
            }
        }
        out.close()
        println("EXPORT $n transitions from ${episodes.size} episodes")
    }
}
