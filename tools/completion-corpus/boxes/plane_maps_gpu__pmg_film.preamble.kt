import afield.graphics.texture.video.VideoTexture
import afield.graphics.vulkan.targets.RenderToTexture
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
var Box.film by Inheritance<VideoTexture>() /**/
val Once.film by Onceing<VideoTexture>() /**/
val Why.film by Whying() /**/
var Box.screen by Inheritance<RenderToTexture>() /**/
val Once.screen by Onceing<RenderToTexture>() /**/
val Why.screen by Whying() /**/
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
var Box.window by Inheritance<Window>() /*from:pmg_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pmg_renderer*/ /**/
val Why.window by Whying() /*from:pmg_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pmg_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pmg_renderer*/ /**/
val Why.renderer by Whying() /*from:pmg_renderer*/ /**/
