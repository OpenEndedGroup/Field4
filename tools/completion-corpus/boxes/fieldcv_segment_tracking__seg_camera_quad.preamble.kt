import afield.graphics.texture.LoadedTexture
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
var Box.camera by Inheritance<LoadedTexture>() /**/
val Once.camera by Onceing<LoadedTexture>() /**/
val Why.camera by Whying() /**/
/*graphics-input:tc*/ val Mesh.tc by FromInput()
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var tc : FloatBuffer; lateinit var pos : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("pos") { pos = this ; mesh.write("tc") { tc = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } } ;            };         }
