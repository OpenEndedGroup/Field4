import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import afield.cuda.GpuLink
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.historyA by Inheritance<FrameBufferGroup>() /**/
val Once.historyA by Onceing<FrameBufferGroup>() /**/
val Why.historyA by Whying() /**/
var Box.historyB by Inheritance<FrameBufferGroup>() /**/
val Once.historyB by Onceing<FrameBufferGroup>() /**/
val Why.historyB by Whying() /**/
/*start*/
/*compute-structure-type:Particles:Particles*/
class Particles(
    members: List<Introspected.Member> = ParticlesLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var step by Structure.FromStructure<UInt>()
    var count by Structure.FromStructure<UInt>()
    var pad0 by Structure.FromStructure<UInt>()
    var pad1 by Structure.FromStructure<UInt>()
    var s by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun ParticlesByteSize(): Long = 32L
fun ParticlesLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("step", 0, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("count", 4, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("pad0", 8, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("pad1", 12, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("s", 16, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asParticles(): Particles =
    asStructure(Particles(), ParticlesLayoutMembers())
fun BufferParameters.asParticles(): Particles =
    buffer.asParticles()
/*end*/
/*start*/
/*compute-structure-type:History:History*/
class History(
    members: List<Introspected.Member> = HistoryLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var head by Structure.FromStructure<UInt>()
    var start by Structure.FromStructure<UInt>()
    var step by Structure.FromStructure<UInt>()
    var len by Structure.FromStructure<UInt>()
    var p by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun HistoryByteSize(): Long = 32L
fun HistoryLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("head", 0, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("start", 4, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("step", 8, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("len", 12, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("p", 16, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asHistory(): History =
    asStructure(History(), HistoryLayoutMembers())
fun BufferParameters.asHistory(): History =
    buffer.asHistory()
/*end*/
/*compute-pc-structure:particles*/ var Structure.particles by Structure.FromStructure<Any>()
/*compute-pc-binding:particles*/ var ComputeMesh.particles by ComputeMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*compute-pc-binding-group:particles*/ var ComputeMeshGroup.particles by ComputeMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*compute-pc-structure:history*/ var Structure.history by Structure.FromStructure<Any>()
/*compute-pc-binding:history*/ var ComputeMesh.history by ComputeMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*compute-pc-binding-group:history*/ var ComputeMeshGroup.history by ComputeMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*compute-pc-structure:count*/ var Structure.count by Structure.FromStructure<Any>()
/*compute-pc-binding:count*/ var ComputeMesh.count by ComputeMesh.BoundFromStructure<Any>()
/*compute-pc-binding-group:count*/ var ComputeMeshGroup.count by ComputeMeshGroup.BoundFromStructure<Any>()
/*compute-pc-structure:len*/ var Structure.len by Structure.FromStructure<Any>()
/*compute-pc-binding:len*/ var ComputeMesh.len by ComputeMesh.BoundFromStructure<Any>()
/*compute-pc-binding-group:len*/ var ComputeMeshGroup.len by ComputeMeshGroup.BoundFromStructure<Any>()
/*compute-pc-structure:every*/ var Structure.every by Structure.FromStructure<Any>()
/*compute-pc-binding:every*/ var ComputeMesh.every by ComputeMesh.BoundFromStructure<Any>()
/*compute-pc-binding-group:every*/ var ComputeMeshGroup.every by ComputeMeshGroup.BoundFromStructure<Any>()
var Box.toB by Inheritance<GpuLink>() /*from:stereo_wall_link*/ /**/
val Once.toB by Onceing<GpuLink>() /*from:stereo_wall_link*/ /**/
val Why.toB by Whying() /*from:stereo_wall_link*/ /**/
var Box.toA by Inheritance<GpuLink>() /*from:stereo_wall_link*/ /**/
val Once.toA by Onceing<GpuLink>() /*from:stereo_wall_link*/ /**/
val Why.toA by Whying() /*from:stereo_wall_link*/ /**/
var Box.particles by Inheritance<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Once.particles by Onceing<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Why.particles by Whying() /*from:stereo_wall_link*/ /**/
var Box.rightPixels by Inheritance<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Once.rightPixels by Onceing<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Why.rightPixels by Whying() /*from:stereo_wall_link*/ /**/
var Box.wall by Inheritance<Window>() /*from:stereo_wall_card_a*/ /**/
val Once.wall by Onceing<Window>() /*from:stereo_wall_card_a*/ /**/
val Why.wall by Whying() /*from:stereo_wall_card_a*/ /**/
var Box.cardA by Inheritance<Renderer>() /*from:stereo_wall_card_a*/ /**/
val Once.cardA by Onceing<Renderer>() /*from:stereo_wall_card_a*/ /**/
val Why.cardA by Whying() /*from:stereo_wall_card_a*/ /**/
var Box.cardB by Inheritance<Renderer>() /*from:stereo_wall_card_b*/ /**/
val Once.cardB by Onceing<Renderer>() /*from:stereo_wall_card_b*/ /**/
val Why.cardB by Whying() /*from:stereo_wall_card_b*/ /**/
var Box.particleCount by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.particleCount by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.particleCount by Whying() /*from:stereo_wall_settings*/ /**/
var Box.historyLength by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.historyLength by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.historyLength by Whying() /*from:stereo_wall_settings*/ /**/
var Box.historyEvery by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.historyEvery by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.historyEvery by Whying() /*from:stereo_wall_settings*/ /**/
var Box.eyeWidth by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.eyeWidth by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.eyeWidth by Whying() /*from:stereo_wall_settings*/ /**/
var Box.eyeHeight by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.eyeHeight by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.eyeHeight by Whying() /*from:stereo_wall_settings*/ /**/
var Box.ringRadius by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.ringRadius by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.ringRadius by Whying() /*from:stereo_wall_settings*/ /**/
var Box.ipd by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.ipd by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.ipd by Whying() /*from:stereo_wall_settings*/ /**/
var Box.respawn by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.respawn by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.respawn by Whying() /*from:stereo_wall_settings*/ /**/
var Box.pointSize by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.pointSize by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.pointSize by Whying() /*from:stereo_wall_settings*/ /**/
var Box.pointBrightness by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.pointBrightness by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.pointBrightness by Whying() /*from:stereo_wall_settings*/ /**/
var Box.lineBrightness by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.lineBrightness by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.lineBrightness by Whying() /*from:stereo_wall_settings*/ /**/
