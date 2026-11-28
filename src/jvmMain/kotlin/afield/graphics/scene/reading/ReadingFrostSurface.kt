package afield.graphics.scene.reading

import afield.math.linalg.*

/** Sigma is measured in internal scene pixels, before the final headset resolve. */
class ReadingFrostSettings {
    var enabled = false
    var opacity = 1f
    var blurPixels = 5f
    var brightness = 1.1f
    var blackLevel = 0f // minimum red/blue light; reconstructed display green follows these channels
    var clipEpsilon = .002f // metres behind the surface; excludes its own ink
}

internal data class ReadingFrostEdge(val a: ReadingFramePoint, val b: ReadingFramePoint)

/**
 * A frost outline in its own plane's metres. With [rectlets] (a text frame's union) inside means
 * inside a rectlet; without, it is decided from [edges] by winding, so any closed path can frost.
 */
internal class ReadingFrostShape(
    val edges: List<ReadingFrostEdge>,
    val rectlets: List<ReadingRectlet>,
    val left: Double,
    val bottom: Double,
    val right: Double,
    val top: Double,
    val evenOdd: Boolean = false,
) {
    companion object {
        fun of(g: ReadingFrameGeometry) =
            ReadingFrostShape(g.edges.map { ReadingFrostEdge(it.a, it.b) }, g.rectlets, g.left, g.bottom, g.right, g.top)

        fun of(s: ReadingPlanarShape, evenOdd: Boolean) =
            ReadingFrostShape(s.edges.map { ReadingFrostEdge(it.first, it.second) }, emptyList(),
                s.left, s.bottom, s.right, s.top, evenOdd)
    }
}

/**
 * Immutable geometry/pose for one frosted outline this frame; [settings] stay live on the [owner],
 * a [DiagramTextFrame] or a [DiagramPath].
 */
class ReadingFrostSurface
internal constructor(
    val owner: Any,
    val settings: ReadingFrostSettings,
    internal val geometry: ReadingFrostShape,
    internal val localToDiagram: Matrix4f,
    val opacity: Float,
) {
    /** The text frame whose frost this is; null for a path's. */
    val frame: DiagramTextFrame? get() = owner as? DiagramTextFrame

    internal constructor(frame: DiagramTextFrame, snapshot: DiagramFrame, opacity: Float) : this(
        frame,
        frame.frost,
        ReadingFrostShape.of(frame.geometry(snapshot)),
        Matrix4f()
            .translation(snapshot.textPoint(frame.span.run, 0f, 0f).add(snapshot.pose(frame.path).offset))
            .rotate(snapshot.textOrientation(frame.span.run))
            .rotateZ(frame.span.run.rotation),
        opacity,
    )
}

/** Positive means behind the panel. The sign is chosen independently of the run's winding. */
internal fun readingFrostClipPlane(world: Matrix4f, eye: Vector3f, epsilon: Float): Vector4f {
    val origin = world.transformPosition(Vector3f())
    val normal = world.transformDirection(Vector3f(0f, 0f, 1f)).normalize()
    if (Vector3f(eye).sub(origin).dot(normal) < 0f) normal.negate()
    return Vector4f(-normal.x, -normal.y, -normal.z, normal.dot(origin) - epsilon)
}
