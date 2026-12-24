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
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:Positions:Positions*/
class Positions(
    members: List<Introspected.Member> = PositionsLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var p by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun PositionsByteSize(): Long = 16L
fun PositionsLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("p", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asPositions(): Positions =
    asStructure(Positions(), PositionsLayoutMembers())
fun BufferParameters.asPositions(): Positions =
    buffer.asPositions()
/*end*/
/*graphics-pc-structure:positions*/ var Structure.positions by Structure.FromStructure<Any>()
/*graphics-pc-binding:positions*/ var Mesh.positions by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:positions*/ var MeshGroup.positions by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:turn*/ var Structure.turn by Structure.FromStructure<Any>()
/*graphics-pc-binding:turn*/ var Mesh.turn by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:turn*/ var MeshGroup.turn by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:aspect*/ var Structure.aspect by Structure.FromStructure<Any>()
/*graphics-pc-binding:aspect*/ var Mesh.aspect by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:aspect*/ var MeshGroup.aspect by MeshGroup.BoundFromStructure<Number>()
var Box.window by Inheritance<Window>() /*from:em_window*/ /**/
val Once.window by Onceing<Window>() /*from:em_window*/ /**/
val Why.window by Whying() /*from:em_window*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:em_window*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:em_window*/ /**/
val Why.renderer by Whying() /*from:em_window*/ /**/
