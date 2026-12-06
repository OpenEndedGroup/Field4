import afield.graphics.texture.LoadedTexture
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
var Box.reliefTexture by Inheritance<LoadedTexture>() /**/
val Once.reliefTexture by Onceing<LoadedTexture>() /**/
val Why.reliefTexture by Whying() /**/
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var pos : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("pos") { pos = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } ;            };         }
/*graphics-pc-structure:p*/ var Structure.p by Structure.FromStructure<Any>()
/*graphics-pc-binding:p*/ var Mesh.p by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:p*/ var MeshGroup.p by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:m*/ var Structure.m by Structure.FromStructure<Any>()
/*graphics-pc-binding:m*/ var Mesh.m by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:m*/ var MeshGroup.m by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:size*/ var Structure.size by Structure.FromStructure<Any>() // the block's extent in x and z, grid units
/*graphics-pc-binding:size*/ var Mesh.size by Mesh.BoundFromStructure<afield.math.linalg.Vector2f>() // the block's extent in x and z, grid units
/*graphics-pc-binding-group:size*/ var MeshGroup.size by MeshGroup.BoundFromStructure<afield.math.linalg.Vector2f>() // the block's extent in x and z, grid units
/*graphics-pc-structure:base*/ var Structure.base by Structure.FromStructure<Any>() // how far the floor sits below the sea
/*graphics-pc-binding:base*/ var Mesh.base by Mesh.BoundFromStructure<Number>() // how far the floor sits below the sea
/*graphics-pc-binding-group:base*/ var MeshGroup.base by MeshGroup.BoundFromStructure<Number>() // how far the floor sits below the sea
var Box.window by Inheritance<Window>() /*from:srb_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:srb_renderer*/ /**/
val Why.window by Whying() /*from:srb_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:srb_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:srb_renderer*/ /**/
val Why.renderer by Whying() /*from:srb_renderer*/ /**/
