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
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:Vec4s:Vec4s*/
class Vec4s(
    members: List<Introspected.Member> = Vec4sLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var a by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun Vec4sByteSize(): Long = 16L
fun Vec4sLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("a", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asVec4s(): Vec4s =
    asStructure(Vec4s(), Vec4sLayoutMembers())
fun BufferParameters.asVec4s(): Vec4s =
    buffer.asVec4s()
/*end*/
/*graphics-pc-structure:particles*/ var Structure.particles by Structure.FromStructure<Any>()
/*graphics-pc-binding:particles*/ var Mesh.particles by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:particles*/ var MeshGroup.particles by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:colors*/ var Structure.colors by Structure.FromStructure<Any>()
/*graphics-pc-binding:colors*/ var Mesh.colors by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:colors*/ var MeshGroup.colors by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:aspectRatio*/ var Structure.aspectRatio by Structure.FromStructure<Any>()
/*graphics-pc-binding:aspectRatio*/ var Mesh.aspectRatio by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:aspectRatio*/ var MeshGroup.aspectRatio by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:pointSize*/ var Structure.pointSize by Structure.FromStructure<Any>()
/*graphics-pc-binding:pointSize*/ var Mesh.pointSize by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:pointSize*/ var MeshGroup.pointSize by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:offset*/ var Structure.offset by Structure.FromStructure<Any>() // where this copy sits, left or right
/*graphics-pc-binding:offset*/ var Mesh.offset by Mesh.BoundFromStructure<Number>() // where this copy sits, left or right
/*graphics-pc-binding-group:offset*/ var MeshGroup.offset by MeshGroup.BoundFromStructure<Number>() // where this copy sits, left or right
var Box.particleBuffer by Inheritance<FrameBufferGroup>() /*from:population_particles*/ /**/
val Once.particleBuffer by Onceing<FrameBufferGroup>() /*from:population_particles*/ /**/
val Why.particleBuffer by Whying() /*from:population_particles*/ /**/
var Box.speedBuffer by Inheritance<FrameBufferGroup>() /*from:population_particles*/ /**/
val Once.speedBuffer by Onceing<FrameBufferGroup>() /*from:population_particles*/ /**/
val Why.speedBuffer by Whying() /*from:population_particles*/ /**/
var Box.colorBuffer by Inheritance<FrameBufferGroup>() /*from:population_particles*/ /**/
val Once.colorBuffer by Onceing<FrameBufferGroup>() /*from:population_particles*/ /**/
val Why.colorBuffer by Whying() /*from:population_particles*/ /**/
var Box.particleCount by Inheritance<Int>() /*from:population_particles*/ /**/
val Once.particleCount by Onceing<Int>() /*from:population_particles*/ /**/
val Why.particleCount by Whying() /*from:population_particles*/ /**/
var Box.window by Inheritance<Window>() /*from:population_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:population_renderer*/ /**/
val Why.window by Whying() /*from:population_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:population_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:population_renderer*/ /**/
val Why.renderer by Whying() /*from:population_renderer*/ /**/
