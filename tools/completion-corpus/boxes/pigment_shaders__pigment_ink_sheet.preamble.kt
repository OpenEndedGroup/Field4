import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.texture.HasImageView
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.paint.ShaderPigments
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:Tooth:Tooth*/
class Tooth(
    members: List<Introspected.Member> = ToothLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var v by Structure.FromStructure<Float>()
}
fun ToothByteSize(): Long = 4L
fun ToothLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("v", 0, PrimitiveType.float.left(), 4, false),
    )
fun HasBuffer.asTooth(): Tooth =
    asStructure(Tooth(), ToothLayoutMembers())
fun BufferParameters.asTooth(): Tooth =
    buffer.asTooth()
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
/*graphics-pc-structure:tooth*/ var Structure.tooth by Structure.FromStructure<Any>()
/*graphics-pc-binding:tooth*/ var Mesh.tooth by Mesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-binding-group:tooth*/ var MeshGroup.tooth by MeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*graphics-pc-structure:strength*/ var Structure.strength by Structure.FromStructure<Any>()
/*graphics-pc-binding:strength*/ var Mesh.strength by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:strength*/ var MeshGroup.strength by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:grain*/ var Structure.grain by Structure.FromStructure<Any>()
/*graphics-pc-binding:grain*/ var Mesh.grain by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:grain*/ var MeshGroup.grain by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:ground*/ var Structure.ground by Structure.FromStructure<Any>()
/*graphics-pc-binding:ground*/ var Mesh.ground by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:ground*/ var MeshGroup.ground by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-ssbo:pigments_paint*/ val ModulePointer.pigments_paint by FromUniform()
var Box.rising by Inheritance<HasImageView>() /*from:pigment_ink*/ /**/
val Once.rising by Onceing<HasImageView>() /*from:pigment_ink*/ /**/
val Why.rising by Whying() /*from:pigment_ink*/ /**/
var Box.falling by Inheritance<HasImageView>() /*from:pigment_ink*/ /**/
val Once.falling by Onceing<HasImageView>() /*from:pigment_ink*/ /**/
val Why.falling by Whying() /*from:pigment_ink*/ /**/
var Box.tooth by Inheritance<FrameBufferGroup>() /*from:pigment_paper*/ /**/
val Once.tooth by Onceing<FrameBufferGroup>() /*from:pigment_paper*/ /**/
val Why.tooth by Whying() /*from:pigment_paper*/ /**/
var Box.paint by Inheritance<ShaderPigments>() /*from:pigment_palette*/ /**/
val Once.paint by Onceing<ShaderPigments>() /*from:pigment_palette*/ /**/
val Why.paint by Whying() /*from:pigment_palette*/ /**/
var Box.window by Inheritance<Window>() /*from:pigment_press*/ /**/
val Once.window by Onceing<Window>() /*from:pigment_press*/ /**/
val Why.window by Whying() /*from:pigment_press*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pigment_press*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pigment_press*/ /**/
val Why.renderer by Whying() /*from:pigment_press*/ /**/
