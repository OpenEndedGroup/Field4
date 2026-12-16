import afield.graphics.texture.HasImageView
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.vulkan.targets.PingPongRenderToTexture
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.wosResult by Inheritance<HasImageView>() /**/
val Once.wosResult by Onceing<HasImageView>() /**/
val Why.wosResult by Whying() /**/
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var pos : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("pos") { pos = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } ;            };         }
/*graphics-pc-structure:shape*/ var Structure.shape by Structure.FromStructure<Any>()
/*graphics-pc-binding:shape*/ var Mesh.shape by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:shape*/ var MeshGroup.shape by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
var Box.wosTarget by Inheritance<PingPongRenderToTexture>() /*from:wos_solve*/ /**/
val Once.wosTarget by Onceing<PingPongRenderToTexture>() /*from:wos_solve*/ /**/
val Why.wosTarget by Whying() /*from:wos_solve*/ /**/
var Box.wosPrevious by Inheritance<HasImageView>() /*from:wos_solve*/ /**/
val Once.wosPrevious by Onceing<HasImageView>() /*from:wos_solve*/ /**/
val Why.wosPrevious by Whying() /*from:wos_solve*/ /**/
var Box.window by Inheritance<Window>() /*from:agent_graphics_context*/ /**/
val Once.window by Onceing<Window>() /*from:agent_graphics_context*/ /**/
val Why.window by Whying() /*from:agent_graphics_context*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:agent_graphics_context*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:agent_graphics_context*/ /**/
val Why.renderer by Whying() /*from:agent_graphics_context*/ /**/
