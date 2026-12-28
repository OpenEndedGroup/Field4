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
var Box.loads by Inheritance<RenderToTexture>() /**/
val Once.loads by Onceing<RenderToTexture>() /**/
val Why.loads by Whying() /**/
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:Paths:Paths*/
class Paths(
    members: List<Introspected.Member> = PathsLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var point by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun PathsByteSize(): Long = 16L
fun PathsLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("point", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asPaths(): Paths =
    asStructure(Paths(), PathsLayoutMembers())
fun BufferParameters.asPaths(): Paths =
    buffer.asPaths()
/*end*/
/*graphics-pc-structure:paths*/ var Structure.paths by Structure.FromStructure<Any>()
/*graphics-pc-binding:paths*/ var Mesh.paths by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:paths*/ var MeshGroup.paths by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:aspectRatio*/ var Structure.aspectRatio by Structure.FromStructure<Any>()
/*graphics-pc-binding:aspectRatio*/ var Mesh.aspectRatio by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:aspectRatio*/ var MeshGroup.aspectRatio by MeshGroup.BoundFromStructure<Number>()
var Box.paints by Inheritance<String>() /**/
val Once.paints by Onceing<String>() /**/
val Why.paints by Whying() /**/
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
