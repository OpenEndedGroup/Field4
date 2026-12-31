import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.sourcePaint by Inheritance<RenderToTexture>() /**/
val Once.sourcePaint by Onceing<RenderToTexture>() /**/
val Why.sourcePaint by Whying() /**/
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:Grid:Grid*/
class Grid(
    members: List<Introspected.Member> = GridLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var v by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun GridByteSize(): Long = 16L
fun GridLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("v", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asGrid(): Grid =
    asStructure(Grid(), GridLayoutMembers())
fun BufferParameters.asGrid(): Grid =
    buffer.asGrid()
/*end*/
/*start*/
/*graphics-structure-type:pigments_paint:Pigments_paint*/
class Pigments_paint(
    members: List<Introspected.Member> = Pigments_paintLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var k by Structure.FromStructure<Float>()
}
fun Pigments_paintByteSize(): Long = 4L
fun Pigments_paintLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("k", 0, PrimitiveType.float.left(), 4, false),
    )
fun HasBuffer.asPigments_paint(): Pigments_paint =
    asStructure(Pigments_paint(), Pigments_paintLayoutMembers())
fun BufferParameters.asPigments_paint(): Pigments_paint =
    buffer.asPigments_paint()
/*end*/
/*graphics-pc-structure:wind*/ var Structure.wind by Structure.FromStructure<Any>()
/*graphics-pc-binding:wind*/ var Mesh.wind by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:wind*/ var MeshGroup.wind by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:reach*/ var Structure.reach by Structure.FromStructure<Any>()
/*graphics-pc-binding:reach*/ var Mesh.reach by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:reach*/ var MeshGroup.reach by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:strength*/ var Structure.strength by Structure.FromStructure<Any>()
/*graphics-pc-binding:strength*/ var Mesh.strength by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:strength*/ var MeshGroup.strength by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:body*/ var Structure.body by Structure.FromStructure<Any>()
/*graphics-pc-binding:body*/ var Mesh.body by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:body*/ var MeshGroup.body by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:mixing*/ var Structure.mixing by Structure.FromStructure<Any>()
/*graphics-pc-binding:mixing*/ var Mesh.mixing by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:mixing*/ var MeshGroup.mixing by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:ground*/ var Structure.ground by Structure.FromStructure<Any>()
/*graphics-pc-binding:ground*/ var Mesh.ground by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:ground*/ var MeshGroup.ground by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:aspectRatio*/ var Structure.aspectRatio by Structure.FromStructure<Any>()
/*graphics-pc-binding:aspectRatio*/ var Mesh.aspectRatio by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:aspectRatio*/ var MeshGroup.aspectRatio by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:compare*/ var Structure.compare by Structure.FromStructure<Any>()
/*graphics-pc-binding:compare*/ var Mesh.compare by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:compare*/ var MeshGroup.compare by MeshGroup.BoundFromStructure<Number>()
/*graphics-ssbo:pigments_paint*/ val ModulePointer.pigments_paint by FromUniform()
var Box.nStrokes by Inheritance<Int>() /*from:implicit_painting_currents*/ /**/
val Once.nStrokes by Onceing<Int>() /*from:implicit_painting_currents*/ /**/
val Why.nStrokes by Whying() /*from:implicit_painting_currents*/ /**/
var Box.paths by Inheritance<FrameBufferGroup>() /*from:implicit_painting_currents*/ /**/
val Once.paths by Onceing<FrameBufferGroup>() /*from:implicit_painting_currents*/ /**/
val Why.paths by Whying() /*from:implicit_painting_currents*/ /**/
var Box.wind by Inheritance<FrameBufferGroup>() /*from:implicit_painting_currents*/ /**/
val Once.wind by Onceing<FrameBufferGroup>() /*from:implicit_painting_currents*/ /**/
val Why.wind by Whying() /*from:implicit_painting_currents*/ /**/
var Box.window by Inheritance<Window>() /*from:implicit_painting_press*/ /**/
val Once.window by Onceing<Window>() /*from:implicit_painting_press*/ /**/
val Why.window by Whying() /*from:implicit_painting_press*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:implicit_painting_press*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:implicit_painting_press*/ /**/
val Why.renderer by Whying() /*from:implicit_painting_press*/ /**/
var Box.coast by Inheritance<String>() /*from:implicit_painting_coastlines*/ /**/
val Once.coast by Onceing<String>() /*from:implicit_painting_coastlines*/ /**/
val Why.coast by Whying() /*from:implicit_painting_coastlines*/ /**/
