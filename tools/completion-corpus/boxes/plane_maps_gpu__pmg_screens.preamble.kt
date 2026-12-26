import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.closures.ShaderMap
import afield.graphics.texture.video.VideoTexture
import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:maps_spiral:Maps_spiral*/
class Maps_spiral(
    members: List<Introspected.Member> = Maps_spiralLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var k by Structure.FromStructure<Float>()
}
fun Maps_spiralByteSize(): Long = 4L
fun Maps_spiralLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("k", 0, PrimitiveType.float.left(), 4, false),
    )
fun HasBuffer.asMaps_spiral(): Maps_spiral =
    asStructure(Maps_spiral(), Maps_spiralLayoutMembers())
fun BufferParameters.asMaps_spiral(): Maps_spiral =
    buffer.asMaps_spiral()
/*end*/
/*graphics-ssbo:maps_spiral*/ val ModulePointer.maps_spiral by FromUniform()
var Box.spiral by Inheritance<ShaderMap>() /*from:pmg_inside*/ /**/
val Once.spiral by Onceing<ShaderMap>() /*from:pmg_inside*/ /**/
val Why.spiral by Whying() /*from:pmg_inside*/ /**/
var Box.film by Inheritance<VideoTexture>() /*from:pmg_film*/ /**/
val Once.film by Onceing<VideoTexture>() /*from:pmg_film*/ /**/
val Why.film by Whying() /*from:pmg_film*/ /**/
var Box.screen by Inheritance<RenderToTexture>() /*from:pmg_film*/ /**/
val Once.screen by Onceing<RenderToTexture>() /*from:pmg_film*/ /**/
val Why.screen by Whying() /*from:pmg_film*/ /**/
var Box.window by Inheritance<Window>() /*from:pmg_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pmg_renderer*/ /**/
val Why.window by Whying() /*from:pmg_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pmg_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pmg_renderer*/ /**/
val Why.renderer by Whying() /*from:pmg_renderer*/ /**/
