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
/*start*/
/*compute-structure-type:Particles:Particles*/
class Particles(
    members: List<Introspected.Member> = ParticlesLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var step by Structure.FromStructure<UInt>() // this frame's simulation step, from 1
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
/*compute-pc-structure:particles*/ var Structure.particles by Structure.FromStructure<Any>()
/*compute-pc-binding:particles*/ var ComputeMesh.particles by ComputeMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*compute-pc-binding-group:particles*/ var ComputeMeshGroup.particles by ComputeMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*compute-pc-structure:count*/ var Structure.count by Structure.FromStructure<Any>()
/*compute-pc-binding:count*/ var ComputeMesh.count by ComputeMesh.BoundFromStructure<Any>()
/*compute-pc-binding-group:count*/ var ComputeMeshGroup.count by ComputeMeshGroup.BoundFromStructure<Any>()
/*compute-pc-structure:step*/ var Structure.step by Structure.FromStructure<Any>() // this frame's simulation step, from 1
/*compute-pc-binding:step*/ var ComputeMesh.step by ComputeMesh.BoundFromStructure<Any>() // this frame's simulation step, from 1
/*compute-pc-binding-group:step*/ var ComputeMeshGroup.step by ComputeMeshGroup.BoundFromStructure<Any>() // this frame's simulation step, from 1
/*compute-pc-structure:dt*/ var Structure.dt by Structure.FromStructure<Any>()
/*compute-pc-binding:dt*/ var ComputeMesh.dt by ComputeMesh.BoundFromStructure<Number>()
/*compute-pc-binding-group:dt*/ var ComputeMeshGroup.dt by ComputeMeshGroup.BoundFromStructure<Number>()
/*compute-pc-structure:damping*/ var Structure.damping by Structure.FromStructure<Any>()
/*compute-pc-binding:damping*/ var ComputeMesh.damping by ComputeMesh.BoundFromStructure<Number>()
/*compute-pc-binding-group:damping*/ var ComputeMeshGroup.damping by ComputeMeshGroup.BoundFromStructure<Number>()
/*compute-pc-structure:noiseScale*/ var Structure.noiseScale by Structure.FromStructure<Any>()
/*compute-pc-binding:noiseScale*/ var ComputeMesh.noiseScale by ComputeMesh.BoundFromStructure<Number>()
/*compute-pc-binding-group:noiseScale*/ var ComputeMeshGroup.noiseScale by ComputeMeshGroup.BoundFromStructure<Number>()
/*compute-pc-structure:strength*/ var Structure.strength by Structure.FromStructure<Any>()
/*compute-pc-binding:strength*/ var ComputeMesh.strength by ComputeMesh.BoundFromStructure<Number>()
/*compute-pc-binding-group:strength*/ var ComputeMeshGroup.strength by ComputeMeshGroup.BoundFromStructure<Number>()
/*compute-pc-structure:respawn*/ var Structure.respawn by Structure.FromStructure<Any>() // the fraction of particles teleported each step
/*compute-pc-binding:respawn*/ var ComputeMesh.respawn by ComputeMesh.BoundFromStructure<Number>() // the fraction of particles teleported each step
/*compute-pc-binding-group:respawn*/ var ComputeMeshGroup.respawn by ComputeMeshGroup.BoundFromStructure<Number>() // the fraction of particles teleported each step
/*compute-pc-structure:ringRadius*/ var Structure.ringRadius by Structure.FromStructure<Any>() // the particles ring the viewer at this radius,
/*compute-pc-binding:ringRadius*/ var ComputeMesh.ringRadius by ComputeMesh.BoundFromStructure<Number>() // the particles ring the viewer at this radius,
/*compute-pc-binding-group:ringRadius*/ var ComputeMeshGroup.ringRadius by ComputeMeshGroup.BoundFromStructure<Number>() // the particles ring the viewer at this radius,
/*compute-pc-structure:ringWidth*/ var Structure.ringWidth by Structure.FromStructure<Any>() // this deep each way,
/*compute-pc-binding:ringWidth*/ var ComputeMesh.ringWidth by ComputeMesh.BoundFromStructure<Number>() // this deep each way,
/*compute-pc-binding-group:ringWidth*/ var ComputeMeshGroup.ringWidth by ComputeMeshGroup.BoundFromStructure<Number>() // this deep each way,
/*compute-pc-structure:ringHeight*/ var Structure.ringHeight by Structure.FromStructure<Any>() // and this high each way
/*compute-pc-binding:ringHeight*/ var ComputeMesh.ringHeight by ComputeMesh.BoundFromStructure<Number>() // and this high each way
/*compute-pc-binding-group:ringHeight*/ var ComputeMeshGroup.ringHeight by ComputeMeshGroup.BoundFromStructure<Number>() // and this high each way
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
