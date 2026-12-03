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
/*graphics-structure-type:text:Text*/
class Text(
    members: List<Introspected.Member> = TextLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var g by Structure.FromStructure<UInt>()
}
fun TextByteSize(): Long = 4L
fun TextLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("g", 0, PrimitiveType.uint.left(), 4, false),
    )
fun HasBuffer.asText(): Text =
    asStructure(Text(), TextLayoutMembers())
fun BufferParameters.asText(): Text =
    buffer.asText()
/*end*/
/*graphics-pc-structure:viewport*/ var Structure.viewport by Structure.FromStructure<Any>() // width, height, columns, rows
/*graphics-pc-binding:viewport*/ var Mesh.viewport by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // width, height, columns, rows
/*graphics-pc-binding-group:viewport*/ var MeshGroup.viewport by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // width, height, columns, rows
/*graphics-pc-structure:text*/ var Structure.text by Structure.FromStructure<Any>()
/*graphics-pc-binding:text*/ var Mesh.text by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:text*/ var MeshGroup.text by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
var Box.window by Inheritance<Window>() /*from:agent_graphics_context*/ /**/
val Once.window by Onceing<Window>() /*from:agent_graphics_context*/ /**/
val Why.window by Whying() /*from:agent_graphics_context*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:agent_graphics_context*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:agent_graphics_context*/ /**/
val Why.renderer by Whying() /*from:agent_graphics_context*/ /**/
