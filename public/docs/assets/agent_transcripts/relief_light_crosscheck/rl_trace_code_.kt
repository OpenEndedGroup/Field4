import afield.geometry.terrain.*
import afield.graphics.scene.fabricated.PathTraceEnvironment
import afield.graphics.scene.fabricated.PathTraceMaterial
import afield.graphics.scene.fabricated.PathTraceScene
import afield.graphics.scene.fabricated.PathTracingRenderer
import afield.graphics.scene.fabricated.importTriMesh

prop<PathTracingRenderer>(reliefTracer)
prop<Relief>(checkedRelief)

val targetSamples = 1024

// the mountains round Monte Cinto at zoom 12, about 28 m a sample
val hills =
    Heightmap.terrariumArea(zoom = 12, west = 8.80, south = 42.33, east = 9.00, north = 42.47)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
// three times as steep as they are, a sun 25 degrees up in the north-west
val relief = Relief(
    hills,
    ReliefStyle(sunAzimuth = 315.0, sunAltitude = 25.0, zScale = hills.trueZScale(3.0), aoRadius = 80.0),
)
checkedRelief = relief
println(
    "map ${hills.width} x ${hills.height}, zScale %.3f, sun ${relief.style.sunSize} degrees wide"
        .format(relief.style.zScale),
)

// the same terrain as triangles, one vertex per sample
val scene = PathTraceScene()
val ground = scene.material(PathTraceMaterial.plastic(0.6f, 0.6f, 0.6f, 0.8f))
val added = scene.importTriMesh(hills.reliefBlock(relief.style.zScale), ground)
println("mesh: ${added.triangleCount} triangles, top at y = %.2f".format(added.boundsMax.y))

// one tracer pixel per map sample; the integrator casts straight down, so no camera to set
reliefTracer =
    PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(1f), hills.width, hills.height).install()
reliefTracer.samplesPerFrame = 8
val reload = reliefTracer.reloadIntegrator(
    reliefLightIntegrator(reliefTracer.integratorSource(), relief, top = added.boundsMax.y + 10.0),
)
println("integrator: $reload")
reliefTracer.blitToScreen()

frames {
    while (reliefTracer.samples < targetSamples) frame()
    val traced = relief.tracedLight(reliefTracer.readLinear())
    val w = hills.width
    val h = hills.height
    val shadow = compareLight(relief.shadows, traced.sun, w, h, margin = 2, hit = traced.hit)
    val skyAgreement =
        compareLight(relief.ambientOcclusion, traced.sky, w, h, tolerance = 0.05, margin = 2, hit = traced.hit)
    println("traced ${reliefTracer.samples} rays per sample")
    println("shadows vs traced sun: $shadow")
    println("ambient occlusion vs traced sky: $skyAgreement")
    fun row(name: String, a: ReliefAgreement) =
        "| $name | %.4f | %+.4f | %.1f%% | %.1f%% |"
            .format(a.meanAbsolute, a.bias, a.within * 100, a.classAgreement * 100)
    markdown(
        channel = "agreement",
        text = listOf(
            "| ${reliefTracer.samples} rays a sample | mean abs diff | bias | within tolerance | same side of 0.5 |",
            "|---|---|---|---|---|",
            row("shadows vs traced sun (tolerance 0.1)", shadow),
            row("occlusion vs traced sky (tolerance 0.05)", skyAgreement),
        ).joinToString("\n"),
    )
    // three panels a row, each about 600 pixels: the relief, the trace, and where they differ
    val shadows = besides(
        greyImage(relief.shadows, w, h),
        greyImage(traced.sun, w, h),
        lightDifferenceImage(relief.shadows, traced.sun, w, h),
    ).scaledTo(1824)
    showImage(shadows.pixels, shadows.width, shadows.height, "shadows")
    val sky = besides(
        greyImage(relief.ambientOcclusion, w, h),
        greyImage(traced.sky, w, h),
        lightDifferenceImage(relief.ambientOcclusion, traced.sky, w, h, full = 0.2),
    ).scaledTo(1824)
    showImage(sky.pixels, sky.width, sky.height, "sky")
    println("relief light check done")
}
