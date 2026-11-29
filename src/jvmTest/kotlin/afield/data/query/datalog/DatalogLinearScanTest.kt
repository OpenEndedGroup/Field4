package afield.data.query.datalog

import afield.tools.docs.DocsFences
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Liveness and linear-scan register allocation in Field's Datalog, after Max Bernstein and Yannis
 * Smaragdakis ("Linear scan register allocation in Datalog", bernsteinbear.com/blog/lsra-datalog).
 * [PROGRAM] is read from the "Allocating registers" fences of `public/docs/datalog.md` through
 * [DocsFences], so editing the page's program is what these tests check; they pin the Wimmer 2010 example's intervals and allocation, and check the declarative scan
 * against a plain imperative linear scan over the same intervals.
 */
class DatalogLinearScanTest {

    private fun solved() = Datalog().apply { add(PROGRAM) }

    @Test
    fun `every allocation fence on the page runs the same program`() {
        for (name in FENCES) assertEquals(PROGRAM, DocsFences.string("datalog.md", name), "fence $name drifted from ${FENCES.first()}")
    }

    @Test
    fun `liveness intervals of the Wimmer example`() {
        val d = solved()
        val got = d.query("interval(V, S, E)").rows.map { "${it[0]} ${it[1]}..${it[2]}" }.sorted()
        assertEquals(EXPECTED_INTERVALS, got)
    }

    @Test
    fun `two registers, r10 and r12 spilled`() {
        val d = solved()
        val regs = d.query("reg_of(V, R)").rows.map { "${it[0]}=${it[1]}" }.sorted()
        assertEquals(EXPECTED_REGS, regs)
        assertEquals(EXPECTED_SPILLED, d.query("spilled(V)").column("V").map { it.toString() }.sorted())
    }

    @Test
    fun `declarative scan agrees with an imperative linear scan`() {
        val d = solved()
        val intervals = d.query("interval(V, S, E)").rows.map {
            Triple(it[0].toString(), (it[1] as Long).toInt(), (it[2] as Long).toInt())
        }
        // Classic Poletto-Sarkar scan with the gist's victim order: the interval ending last, a
        // later start breaking ties; a register whose interval ended at N is free after N.
        val held = arrayOfNulls<Triple<String, Int, Int>>(2)
        val spilled = sortedSetOf<String>()
        val assigned = sortedMapOf<String, Int>()
        for (iv in intervals.sortedBy { it.second }) {
            for (r in held.indices) if (held[r] != null && held[r]!!.third < iv.second) held[r] = null
            val free = held.indexOfFirst { it == null }
            if (free >= 0) { held[free] = iv; assigned[iv.first] = free; continue }
            val worst = held.indices.maxWith(compareBy({ held[it]!!.third }, { held[it]!!.second }))
            val w = held[worst]!!
            if (w.third > iv.third || (w.third == iv.third && w.second > iv.second)) {
                spilled += w.first; assigned.remove(w.first); held[worst] = iv; assigned[iv.first] = worst
            } else spilled += iv.first
        }
        assertEquals(assigned.map { "${it.key}=${it.value}" }.sorted(),
            d.query("reg_of(V, R)").rows.map { "${it[0]}=${it[1]}" }.sorted())
        assertEquals(spilled.toList(), d.query("spilled(V)").column("V").map { it.toString() }.sorted())
    }

    @Test
    fun `the spill decision has a proof`() {
        val d = solved()
        val r12 = d.why("spilled(r12)")!!.render()
        kotlin.test.assertTrue("allocated(r12)" in r12, r12)
        // r12 lost its register at instruction 4, where r13 was defined and r12 ended last
        val evicted = d.why("victim(4, r12)", depth = 3)!!.render()
        kotlin.test.assertTrue("evict(" in evicted && "r13" in evicted, evicted)
        kotlin.test.assertTrue("no proof reconstructed" !in evicted, evicted)
        println(evicted)
    }

    companion object {
        val EXPECTED_INTERVALS =
            listOf("r10 0..14", "r11 1..2", "r12 3..14", "r13 4..10", "r14 9..12", "r15 11..12", "r16 15..16")
        val EXPECTED_REGS = listOf("r11=1", "r13=1", "r14=0", "r15=1", "r16=0")
        val EXPECTED_SPILLED = listOf("r10", "r12")

        /** The page's four register-allocation fences, which all carry the same program. */
        val FENCES = listOf("datalog-lsra-intervals", "datalog-lsra-rounds", "datalog-lsra-allocation", "datalog-lsra-why")

        /** The program as `public/docs/datalog.md` prints it: the page is the only copy. */
        val PROGRAM = DocsFences.string("datalog.md", FENCES.first())
    }
}
