import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*graphics-input:nor*/ val Mesh.nor by FromInput()
/*graphics-input:uv*/ val Mesh.uv by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var pos : FloatBuffer; lateinit var nor : FloatBuffer; lateinit var uv : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("uv") { uv = this ; mesh.write("nor") { nor = this ; mesh.write("pos") { pos = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } } } ;            };         }
/*graphics-pc-structure:p*/ var Structure.p by Structure.FromStructure<Any>()
/*graphics-pc-binding:p*/ var Mesh.p by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:p*/ var MeshGroup.p by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:m*/ var Structure.m by Structure.FromStructure<Any>()
/*graphics-pc-binding:m*/ var Mesh.m by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:m*/ var MeshGroup.m by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:eye*/ var Structure.eye by Structure.FromStructure<Any>() // the camera's position, xyz
/*graphics-pc-binding:eye*/ var Mesh.eye by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // the camera's position, xyz
/*graphics-pc-binding-group:eye*/ var MeshGroup.eye by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // the camera's position, xyz
/*graphics-pc-structure:stage*/ var Structure.stage by Structure.FromStructure<Any>() // 0 the three stages side by side; 1 base coat; 2 with flakes; 3 with clear coat
/*graphics-pc-binding:stage*/ var Mesh.stage by Mesh.BoundFromStructure<Number>() // 0 the three stages side by side; 1 base coat; 2 with flakes; 3 with clear coat
/*graphics-pc-binding-group:stage*/ var MeshGroup.stage by MeshGroup.BoundFromStructure<Number>() // 0 the three stages side by side; 1 base coat; 2 with flakes; 3 with clear coat
/*graphics-pc-structure:flakeSize*/ var Structure.flakeSize by Structure.FromStructure<Any>() // flakes per unit of uv, across the tube
/*graphics-pc-binding:flakeSize*/ var Mesh.flakeSize by Mesh.BoundFromStructure<Number>() // flakes per unit of uv, across the tube
/*graphics-pc-binding-group:flakeSize*/ var MeshGroup.flakeSize by MeshGroup.BoundFromStructure<Number>() // flakes per unit of uv, across the tube
/*graphics-pc-structure:sparkle*/ var Structure.sparkle by Structure.FromStructure<Any>() // how bright the flakes glint
/*graphics-pc-binding:sparkle*/ var Mesh.sparkle by Mesh.BoundFromStructure<Number>() // how bright the flakes glint
/*graphics-pc-binding-group:sparkle*/ var MeshGroup.sparkle by MeshGroup.BoundFromStructure<Number>() // how bright the flakes glint
/*graphics-pc-structure:coat*/ var Structure.coat by Structure.FromStructure<Any>() // clear-coat strength
/*graphics-pc-binding:coat*/ var Mesh.coat by Mesh.BoundFromStructure<Number>() // clear-coat strength
/*graphics-pc-binding-group:coat*/ var MeshGroup.coat by MeshGroup.BoundFromStructure<Number>() // clear-coat strength
