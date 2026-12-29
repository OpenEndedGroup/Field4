import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.math.linalg.Vector4f
import afield.graphics.closures.ShaderMap
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:FLineVertex:FLineVertex*/
class FLineVertex(
    members: List<Introspected.Member> = FLineVertexLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var position by Structure.FromStructure<afield.math.linalg.Vector4f>() // w: thickness in pixels, negative on the first vertex of a line
    var color by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun FLineVertexByteSize(): Long = 32L
fun FLineVertexLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("position", 0, PrimitiveType.vec4.left(), 0, false),
        Introspected.Member("color", 16, PrimitiveType.vec4.left(), 0, false),
    )
fun HasBuffer.asFLineVertex(): FLineVertex =
    asStructure(FLineVertex(), FLineVertexLayoutMembers())
fun BufferParameters.asFLineVertex(): FLineVertex =
    buffer.asFLineVertex()
/*end*/
/*start*/
/*graphics-structure-type:FLineVertices:FLineVertices*/
class FLineVertices(
    members: List<Introspected.Member> = FLineVerticesLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    val v: FLineVertex
        get() = childStructure("v") { members, baseOffset, pathPrefix, root ->
            FLineVertex(members, baseOffset, pathPrefix, root)
        }
}
fun FLineVerticesByteSize(): Long = 32L
fun FLineVerticesLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("v", 0, FLineVertexLayoutMembers().right(), 32, false),
    )
fun HasBuffer.asFLineVertices(): FLineVertices =
    asStructure(FLineVertices(), FLineVerticesLayoutMembers())
fun BufferParameters.asFLineVertices(): FLineVertices =
    buffer.asFLineVertices()
/*end*/
/*graphics-pc-structure:vertices*/ var Structure.vertices by Structure.FromStructure<Any>()
/*graphics-pc-binding:vertices*/ var Mesh.vertices by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:vertices*/ var MeshGroup.vertices by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:count*/ var Structure.count by Structure.FromStructure<Any>()
/*graphics-pc-binding:count*/ var Mesh.count by Mesh.BoundFromStructure<Any>()
/*graphics-pc-binding-group:count*/ var MeshGroup.count by MeshGroup.BoundFromStructure<Any>()
/*graphics-pc-structure:view*/ var Structure.view by Structure.FromStructure<Any>()
/*graphics-pc-binding:view*/ var Mesh.view by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:view*/ var MeshGroup.view by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-structure:viewport*/ var Structure.viewport by Structure.FromStructure<Any>()
/*graphics-pc-binding:viewport*/ var Mesh.viewport by Mesh.BoundFromStructure<afield.math.linalg.Vector2f>()
/*graphics-pc-binding-group:viewport*/ var MeshGroup.viewport by MeshGroup.BoundFromStructure<afield.math.linalg.Vector2f>()
var Box.shown by Inheritance<Vector4f>() /*from:pin_pins*/ /**/
val Once.shown by Onceing<Vector4f>() /*from:pin_pins*/ /**/
val Why.shown by Whying() /*from:pin_pins*/ /**/
var Box.bend by Inheritance<ShaderMap>() /*from:pin_pins*/ /**/
val Once.bend by Onceing<ShaderMap>() /*from:pin_pins*/ /**/
val Why.bend by Whying() /*from:pin_pins*/ /**/
var Box.traced by Inheritance<MutableList<FLine>>() /*from:pin_pins*/ /**/
val Once.traced by Onceing<MutableList<FLine>>() /*from:pin_pins*/ /**/
val Why.traced by Whying() /*from:pin_pins*/ /**/
var Box.window by Inheritance<Window>() /*from:pin_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pin_renderer*/ /**/
val Why.window by Whying() /*from:pin_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pin_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pin_renderer*/ /**/
val Why.renderer by Whying() /*from:pin_renderer*/ /**/
