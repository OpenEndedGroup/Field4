@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.brep

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.shadedNormals
import afield.geometry.path.FLine
import afield.geometry.path.samplePoints
import afield.math.linalg.Vec3
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.io.ByteSequence
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Exact boundary-representation solids, built by springrep running on GraalWasm.
 *
 * springrep (<https://github.com/springcraft-ai/springrep>, by Springcraft, MIT OR Apache-2.0 and
 * used here under MIT) is a B-rep kernel in safe Rust: planes, cylinders, cones, spheres, tori and
 * NURBS faces trimmed by exact edges, with booleans, fillets, chamfers, sweeps, STEP read and write,
 * and a validity check after every operation. Field's other solids ([afield.geometry.solid]) are
 * triangle meshes; a [Brep] is the exact part, and [Brep.mesh] is where it becomes triangles.
 *
 * The kernel is `native/field-springrep`, a thin text-command shim compiled to
 * `wasm32-unknown-unknown` and vendored as `springrep/field_springrep.wasm`, so nothing is
 * installed on any platform. One WebAssembly instance holds every solid of the JVM, reached under
 * a lock; solids are freed when their [Brep] is closed, or never, which costs memory and nothing
 * else.
 */
object Springrep {
    private val lock = Any()
    private var context: Context? = null
    private var exports: Value? = null

    // A wasm-only context with the builder's defaults: no host access, no host class lookup, no
    // polyglot access, no IO, no environment. The module is built for wasm32-wasip1 only because
    // springrep reads a clock (`Instant::now`, which traps on wasm32-unknown-unknown); GraalWasm's
    // built-in WASI module supplies it, and with IO denied WASI reaches no file. Bytes cross through
    // the exported memory's buffer interop, which needs no permission.
    private fun ensure(): Value {
        exports?.let { return it }
        val bytes = Springrep::class.java.getResourceAsStream("/springrep/field_springrep.wasm")?.use { it.readBytes() }
            ?: error("springrep: field_springrep.wasm is not on the classpath; run native/field-springrep/build.sh")
        val ctx = Context.newBuilder("wasm")
            .option("engine.WarnInterpreterOnly", "false")
            .option("wasm.Builtins", "wasi_snapshot_preview1")
            .build()
        val module = ctx.eval(Source.newBuilder("wasm", ByteSequence.create(bytes), "field_springrep.wasm").build())
        val ex = module.newInstance().getMember("exports")
        // A wasip1 cdylib runs its static constructors from `_initialize`, once, before any export.
        if (ex.hasMember("_initialize")) ex.getMember("_initialize").execute()
        context = ctx
        exports = ex
        return ex
    }

    /** Runs one shim command and returns its reply body, or throws [BrepException] with the kernel's reason. */
    internal fun call(command: String): ByteArray = synchronized(lock) {
        val ex = ensure()
        val input = command.toByteArray(Charsets.UTF_8)
        val ok = try {
            val n = input.size
            val p = ex.getMember("sr_alloc").execute(n).asInt()
            val mem = ex.getMember("memory")
            for (i in 0 until n) mem.writeBufferByte((p + i).toLong(), input[i])
            val r = ex.getMember("sr_exec").execute(p, n).asInt() == 1
            ex.getMember("sr_free").execute(p, n)
            r
        } catch (t: org.graalvm.polyglot.PolyglotException) {
            // A Rust panic traps the instance; start a fresh one next time (its solids are gone).
            context?.close()
            context = null
            exports = null
            throw BrepException("springrep stopped on `${command.take(60)}`: ${t.message}")
        }
        val len = ex.getMember("sr_reply_len").execute().asInt()
        val ptr = ex.getMember("sr_reply_ptr").execute().asInt().toLong()
        val out = ByteArray(len)
        ex.getMember("memory").readBuffer(ptr, out, 0, len)
        if (!ok || out.isEmpty() || out[0] != 'O'.code.toByte()) {
            throw BrepException(String(out, 1, (len - 1).coerceAtLeast(0), Charsets.UTF_8))
        }
        out.copyOfRange(1, len)
    }

    internal fun text(command: String) = String(call(command), Charsets.UTF_8)

    internal fun solid(command: String) = Brep(text(command).trim().toInt())

    /**
     * How GraalWasm runs the kernel in this JVM: the Truffle runtime's name, `"Interpreted"` when
     * no optimizing runtime is on the module path and every call is interpreted.
     */
    val runtime: String get() = synchronized(lock) { ensure(); context!!.engine.implementationName }

    /** Drops the WebAssembly instance and every solid in it; the next call starts a fresh one. */
    fun restart() = synchronized(lock) {
        context?.close()
        context = null
        exports = null
    }

    /** The springrep release inside the vendored WebAssembly. */
    val version: String get() = text("version")
}

/** A springrep operation that failed: the message is the kernel's own. */
class BrepException(message: String) : RuntimeException(message)

private fun n(x: Number) = x.toDouble().toString()

private fun frameArgs(origin: Vec3, z: Vec3, x: Vec3) =
    "${n(origin.x)} ${n(origin.y)} ${n(origin.z)} ${n(z.x)} ${n(z.y)} ${n(z.z)} ${n(x.x)} ${n(x.y)} ${n(x.z)}"

private val Z = Vec3(0f, 0f, 1f)
private val X = Vec3(1f, 0f, 0f)
private val O = Vec3(0f, 0f, 0f)

private fun checkFeature(feature: String): String {
    require(feature.isNotEmpty() && feature.none { it.isWhitespace() }) { "a feature name is one word, not '$feature'" }
    return feature
}

/**
 * An exact solid held by [Springrep]. Its faces are named `feature.role` — `plate.end`,
 * `bore.side` — and [fillet] picks edges by the two face names that meet there. Every result has
 * passed springrep's validity check.
 */
class Brep internal constructor(val handle: Int) : AutoCloseable {
    private var closed = false

    /** The measures, computed exactly from the surfaces rather than from a mesh. */
    data class Measure(val volume: Double, val area: Double, val faces: Int)

    /** Volume, area and face count. */
    fun measure(): Measure {
        val (v, a, f) = Springrep.text("measure $handle").trim().split(" ")
        return Measure(v.toDouble(), a.toDouble(), f.toInt())
    }

    /** The enclosed volume, in the cube of the model's units. */
    val volume: Double get() = measure().volume

    /** The boundary area, in the square of the model's units. */
    val area: Double get() = measure().area

    /** How many faces bound this solid. */
    val faceCount: Int get() = measure().faces

    /** This solid with [other] added. */
    operator fun plus(other: Brep): Brep = Springrep.solid("union $handle ${other.handle}")

    /** This solid with [other] cut away. */
    operator fun minus(other: Brep): Brep = Springrep.solid("difference $handle ${other.handle}")

    /** What this solid and [other] share. */
    infix fun intersect(other: Brep): Brep = Springrep.solid("intersection $handle ${other.handle}")

    /**
     * Rounds the edges where each pair of named faces meets, at [radius]. `"plate.end" to
     * "bore.side"` rounds the rim of a hole through the top of a plate.
     */
    fun fillet(radius: Number, vararg edges: Pair<String, String>, feature: String = "round"): Brep =
        Springrep.solid("fillet $handle ${n(radius)} ${checkFeature(feature)} " +
            edges.joinToString(" ") { "${checkFeature(it.first)} ${checkFeature(it.second)}" })

    /** Bevels the edges where each pair of named faces meets, [distance] back from the edge. */
    fun chamfer(distance: Number, vararg edges: Pair<String, String>, feature: String = "bevel"): Brep =
        Springrep.solid("chamfer $handle ${n(distance)} ${checkFeature(feature)} " +
            edges.joinToString(" ") { "${checkFeature(it.first)} ${checkFeature(it.second)}" })

    /** Problems springrep's checker finds; empty for a valid solid. */
    fun check(): List<String> {
        val lines = Springrep.text("check $handle").lines()
        return lines.drop(1).filter { it.isNotBlank() }
    }

    /** This solid as STEP AP214 text, every face kept exact. */
    fun step(name: String = "part"): String = Springrep.text("step $handle ${checkFeature(name)}")

    /** Writes [step] to [path] and returns the file. */
    fun writeStep(path: String, name: String = "part"): File {
        val f = File(path.replaceFirst(Regex("^~"), System.getProperty("user.home")))
        f.parentFile?.mkdirs()
        f.writeText(step(name))
        return f
    }

    /**
     * Triangles within [tolerance] of the exact surfaces, with normals split at creases sharper than 35°. [faceOf]
     * gets, for each triangle, the index of the face it came from.
     */
    fun mesh(tolerance: Number = 0.05, faceOf: IntArray? = null): TriMesh = meshWithFaces(tolerance).let { (m, faces) ->
        faceOf?.let { faces.copyInto(it, 0, 0, minOf(it.size, faces.size)) }
        m
    }

    /** [mesh] together with each triangle's face index. */
    fun meshWithFaces(tolerance: Number = 0.05): Pair<TriMesh, IntArray> {
        val buf = ByteBuffer.wrap(Springrep.call("mesh $handle ${n(tolerance)}")).order(ByteOrder.LITTLE_ENDIAN)
        val nv = buf.int
        val nt = buf.int
        val pos = FloatArray(nv * 3) { buf.float }
        val idx = IntArray(nt * 3) { buf.int }
        val faces = IntArray(nt) { buf.int }
        return TriMesh(pos, idx).shadedNormals() to faces
    }

    /** Frees the solid inside the kernel; using it afterwards throws. */
    override fun close() {
        if (!closed) {
            closed = true
            runCatching { Springrep.call("free $handle") }
        }
    }

    override fun toString(): String = runCatching { measure() }.map {
        "Brep(${it.faces} faces, volume ${"%.6f".format(it.volume)}, area ${"%.6f".format(it.area)})"
    }.getOrElse { "Brep($handle, ${it.message})" }

    companion object {
        /** A box of [size] with a corner at [corner], faces named `feature.*`. */
        fun block(size: Vec3, corner: Vec3 = O, feature: String = "block"): Brep =
            Springrep.solid("block ${frameArgs(corner, Z, X)} ${n(size.x)} ${n(size.y)} ${n(size.z)} ${checkFeature(feature)}")

        /** A cylinder of [radius] and [height] standing on [base] along [axis]. */
        fun cylinder(radius: Number, height: Number, base: Vec3 = O, axis: Vec3 = Z, feature: String = "cylinder"): Brep =
            Springrep.solid("cylinder ${frameArgs(base, axis, perpendicular(axis))} ${n(radius)} ${n(height)} ${checkFeature(feature)}")

        /** A sphere of [radius] about [center]. */
        fun sphere(radius: Number, center: Vec3 = O, feature: String = "sphere"): Brep =
            Springrep.solid("sphere ${frameArgs(center, Z, X)} ${n(radius)} ${checkFeature(feature)}")

        /** A torus about [axis] through [center]. */
        fun torus(major: Number, minor: Number, center: Vec3 = O, axis: Vec3 = Z, feature: String = "torus"): Brep =
            Springrep.solid("torus ${frameArgs(center, axis, perpendicular(axis))} ${n(major)} ${n(minor)} ${checkFeature(feature)}")

        /** A cone (or frustum) from radius [bottom] at [base] to radius [top], [height] along [axis]. */
        fun cone(bottom: Number, top: Number, height: Number, base: Vec3 = O, axis: Vec3 = Z, feature: String = "cone"): Brep =
            Springrep.solid("cone ${frameArgs(base, axis, perpendicular(axis))} ${n(bottom)} ${n(top)} ${n(height)} ${checkFeature(feature)}")

        /**
         * A [width] by [depth] rectangle centred on ([cx], [cy]) in the plane z = [z], pushed up
         * [height]. Faces: `feature.start`, `feature.end` (the top) and the sides.
         */
        fun extrudeRect(width: Number, depth: Number, height: Number, cx: Number = 0, cy: Number = 0, z: Number = 0, feature: String = "plate"): Brep =
            Springrep.solid("extrude-rect ${frameArgs(Vec3(0f, 0f, z.toFloat()), Z, X)} ${n(cx)} ${n(cy)} ${n(width)} ${n(depth)} ${n(height)} ${checkFeature(feature)}")

        /** A circle of [diameter] centred on ([cx], [cy]) at z = [z], pushed up [height]; its wall is `feature.side`. */
        fun extrudeCircle(diameter: Number, height: Number, cx: Number = 0, cy: Number = 0, z: Number = 0, feature: String = "bore"): Brep =
            Springrep.solid("extrude-circle ${frameArgs(Vec3(0f, 0f, z.toFloat()), Z, X)} ${n(cx)} ${n(cy)} ${n(diameter)} ${n(height)} ${checkFeature(feature)}")

        /**
         * A closed [profile] in the xy plane at z = [z], pushed up [height]. A profile of straight
         * segments keeps its corners exactly; curved segments are sampled into [samples] points.
         * Side `i` (from point `i` to `i + 1`) is the face `feature.e<i>`.
         */
        fun extrude(profile: FLine, height: Number, z: Number = 0, samples: Int = 96, feature: String = "prism"): Brep {
            // A Close is a straight segment back to the last move and carries no point of its
            // own; the polygon closes itself, so it adds nothing to the outline.
            val straight = profile.nodes.all { it is FLine.MoveTo || it is FLine.LineTo || it is FLine.Close }
            var pts = if (straight) profile.nodes.filter { it !is FLine.Close }.map { it.to } else profile.samplePoints(samples)
            if (pts.size > 2 && kotlin.math.hypot((pts.first().x - pts.last().x).toDouble(), (pts.first().y - pts.last().y).toDouble()) < 1e-6) pts = pts.dropLast(1)
            require(pts.size >= 3) { "a profile needs at least three points" }
            // springrep wants the outline counter-clockwise.
            val signed = pts.indices.sumOf { i -> val a = pts[i]; val b = pts[(i + 1) % pts.size]; a.x.toDouble() * b.y - b.x.toDouble() * a.y }
            if (signed < 0) pts = pts.reversed()
            return Springrep.solid("extrude-polygon ${frameArgs(Vec3(0f, 0f, z.toFloat()), Z, X)} ${n(height)} ${checkFeature(feature)} ${pts.size} " +
                pts.joinToString(" ") { "${n(it.x)} ${n(it.y)}" })
        }

        /** The first solid of a STEP file, read back exactly. */
        fun readStep(text: String, feature: String = "import"): Brep = Springrep.solid("step-read ${checkFeature(feature)} $text")

        private fun perpendicular(axis: Vec3): Vec3 =
            if (kotlin.math.abs(axis.z) < 0.9) Vec3(-axis.y, axis.x, 0f) else Vec3(1f, 0f, 0f)
    }
}
