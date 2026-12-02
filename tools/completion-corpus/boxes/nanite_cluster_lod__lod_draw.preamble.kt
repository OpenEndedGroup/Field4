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
/*graphics-structure-type:lodVerts:LodVerts*/
class LodVerts(
    members: List<Introspected.Member> = LodVertsLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var v by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun LodVertsByteSize(): Long = 16L
fun LodVertsLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("v", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asLodVerts(): LodVerts =
    asStructure(LodVerts(), LodVertsLayoutMembers())
fun BufferParameters.asLodVerts(): LodVerts =
    buffer.asLodVerts()
/*end*/
/*start*/
/*graphics-structure-type:lodClusters:LodClusters*/
class LodClusters(
    members: List<Introspected.Member> = LodClustersLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var c by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun LodClustersByteSize(): Long = 16L
fun LodClustersLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("c", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asLodClusters(): LodClusters =
    asStructure(LodClusters(), LodClustersLayoutMembers())
fun BufferParameters.asLodClusters(): LodClusters =
    buffer.asLodClusters()
/*end*/
/*start*/
/*graphics-structure-type:lodTris:LodTris*/
class LodTris(
    members: List<Introspected.Member> = LodTrisLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var t by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun LodTrisByteSize(): Long = 16L
fun LodTrisLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("t", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asLodTris(): LodTris =
    asStructure(LodTris(), LodTrisLayoutMembers())
fun BufferParameters.asLodTris(): LodTris =
    buffer.asLodTris()
/*end*/
/*graphics-pc-structure:p*/ var Structure.p by Structure.FromStructure<Any>()
/*graphics-pc-binding:p*/ var Mesh.p by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:p*/ var MeshGroup.p by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:m*/ var Structure.m by Structure.FromStructure<Any>()
/*graphics-pc-binding:m*/ var Mesh.m by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:m*/ var MeshGroup.m by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:eye*/ var Structure.eye by Structure.FromStructure<Any>() // camera position; w = pixels per unit at distance 1
/*graphics-pc-binding:eye*/ var Mesh.eye by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // camera position; w = pixels per unit at distance 1
/*graphics-pc-binding-group:eye*/ var MeshGroup.eye by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // camera position; w = pixels per unit at distance 1
/*graphics-pc-structure:lod*/ var Structure.lod by Structure.FromStructure<Any>() // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
/*graphics-pc-binding:lod*/ var Mesh.lod by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
/*graphics-pc-binding-group:lod*/ var MeshGroup.lod by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
/*graphics-pc-structure:place*/ var Structure.place by Structure.FromStructure<Any>() // where this copy is drawn: xyz = position, w = turn about y in radians
/*graphics-pc-binding:place*/ var Mesh.place by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // where this copy is drawn: xyz = position, w = turn about y in radians
/*graphics-pc-binding-group:place*/ var MeshGroup.place by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // where this copy is drawn: xyz = position, w = turn about y in radians
/*graphics-pc-structure:lodVerts*/ var Structure.lodVerts by Structure.FromStructure<Any>()
/*graphics-pc-binding:lodVerts*/ var Mesh.lodVerts by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:lodVerts*/ var MeshGroup.lodVerts by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:lodClusters*/ var Structure.lodClusters by Structure.FromStructure<Any>()
/*graphics-pc-binding:lodClusters*/ var Mesh.lodClusters by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:lodClusters*/ var MeshGroup.lodClusters by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:lodTris*/ var Structure.lodTris by Structure.FromStructure<Any>()
/*graphics-pc-binding:lodTris*/ var Mesh.lodTris by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:lodTris*/ var MeshGroup.lodTris by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
var Box.window by Inheritance<Window>() /*from:agent_graphics_context*/ /**/
val Once.window by Onceing<Window>() /*from:agent_graphics_context*/ /**/
val Why.window by Whying() /*from:agent_graphics_context*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:agent_graphics_context*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:agent_graphics_context*/ /**/
val Why.renderer by Whying() /*from:agent_graphics_context*/ /**/
