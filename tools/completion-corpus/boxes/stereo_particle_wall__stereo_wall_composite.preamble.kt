import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.vulkan.targets.RenderToTexture
import afield.cuda.GpuLink
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:Pixels:Pixels*/
class Pixels(
    members: List<Introspected.Member> = PixelsLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var px by Structure.FromStructure<UInt>()
}
fun PixelsByteSize(): Long = 4L
fun PixelsLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("px", 0, PrimitiveType.uint.left(), 4, false),
    )
fun HasBuffer.asPixels(): Pixels =
    asStructure(Pixels(), PixelsLayoutMembers())
fun BufferParameters.asPixels(): Pixels =
    buffer.asPixels()
/*end*/
/*graphics-pc-structure:left*/ var Structure.left by Structure.FromStructure<Any>()
/*graphics-pc-binding:left*/ var Mesh.left by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:left*/ var MeshGroup.left by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:right*/ var Structure.right by Structure.FromStructure<Any>()
/*graphics-pc-binding:right*/ var Mesh.right by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:right*/ var MeshGroup.right by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:width*/ var Structure.width by Structure.FromStructure<Any>()
/*graphics-pc-binding:width*/ var Mesh.width by Mesh.BoundFromStructure<Any>()
/*graphics-pc-binding-group:width*/ var MeshGroup.width by MeshGroup.BoundFromStructure<Any>()
/*graphics-pc-structure:height*/ var Structure.height by Structure.FromStructure<Any>()
/*graphics-pc-binding:height*/ var Mesh.height by Mesh.BoundFromStructure<Any>()
/*graphics-pc-binding-group:height*/ var MeshGroup.height by MeshGroup.BoundFromStructure<Any>()
/*graphics-pc-structure:decode*/ var Structure.decode by Structure.FromStructure<Any>()
/*graphics-pc-binding:decode*/ var Mesh.decode by Mesh.BoundFromStructure<Any>()
/*graphics-pc-binding-group:decode*/ var MeshGroup.decode by MeshGroup.BoundFromStructure<Any>()
var Box.leftEye by Inheritance<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Once.leftEye by Onceing<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Why.leftEye by Whying() /*from:stereo_wall_eyes*/ /**/
var Box.rightEye by Inheritance<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Once.rightEye by Onceing<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Why.rightEye by Whying() /*from:stereo_wall_eyes*/ /**/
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
