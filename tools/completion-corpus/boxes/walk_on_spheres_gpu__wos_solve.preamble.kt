import afield.graphics.vulkan.targets.PingPongRenderToTexture
import afield.graphics.texture.HasImageView
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.wosTarget by Inheritance<PingPongRenderToTexture>() /**/
val Once.wosTarget by Onceing<PingPongRenderToTexture>() /**/
val Why.wosTarget by Whying() /**/
var Box.wosPrevious by Inheritance<HasImageView>() /**/
val Once.wosPrevious by Onceing<HasImageView>() /**/
val Why.wosPrevious by Whying() /**/
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var pos : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("pos") { pos = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } ;            };         }
/*start*/
/*graphics-structure-type:Boundary:Boundary*/
class Boundary(
    members: List<Introspected.Member> = BoundaryLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var header by Structure.FromStructure<afield.math.linalg.Vector4f>()
    var segments by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun BoundaryByteSize(): Long = 32784L
fun BoundaryLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("header", 0, PrimitiveType.vec4.left(), 0, false),
        Introspected.Member("segments", 16, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asBoundary(): Boundary =
    asStructure(Boundary(), BoundaryLayoutMembers())
fun BufferParameters.asBoundary(): Boundary =
    buffer.asBoundary()
/*end*/
/*graphics-pc-structure:state*/ var Structure.state by Structure.FromStructure<Any>()
/*graphics-pc-binding:state*/ var Mesh.state by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:state*/ var MeshGroup.state by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-ssbo:Boundary*/ val ModulePointer.Boundary by FromUniform()
var Box.window by Inheritance<Window>() /*from:agent_graphics_context*/ /**/
val Once.window by Onceing<Window>() /*from:agent_graphics_context*/ /**/
val Why.window by Whying() /*from:agent_graphics_context*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:agent_graphics_context*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:agent_graphics_context*/ /**/
val Why.renderer by Whying() /*from:agent_graphics_context*/ /**/
