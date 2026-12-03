import afield.graphics.texture.LoadedTexture
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
var Box.photo by Inheritance<LoadedTexture>() /**/
val Once.photo by Onceing<LoadedTexture>() /**/
val Why.photo by Whying() /**/
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var pos : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("pos") { pos = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } ;            };         }
/*graphics-pc-structure:power*/ var Structure.power by Structure.FromStructure<Any>() // Hölder exponent p: high draws crossing lines, low leaves dots
/*graphics-pc-binding:power*/ var Mesh.power by Mesh.BoundFromStructure<Number>() // Hölder exponent p: high draws crossing lines, low leaves dots
/*graphics-pc-binding-group:power*/ var MeshGroup.power by MeshGroup.BoundFromStructure<Number>() // Hölder exponent p: high draws crossing lines, low leaves dots
/*graphics-pc-structure:pencils*/ var Structure.pencils by Structure.FromStructure<Any>() // number of pencils, 1..4; 1 is single-pencil engraving
/*graphics-pc-binding:pencils*/ var Mesh.pencils by Mesh.BoundFromStructure<Number>() // number of pencils, 1..4; 1 is single-pencil engraving
/*graphics-pc-binding-group:pencils*/ var MeshGroup.pencils by MeshGroup.BoundFromStructure<Number>() // number of pencils, 1..4; 1 is single-pencil engraving
/*graphics-pc-structure:angle*/ var Structure.angle by Structure.FromStructure<Any>() // the first pencil's line direction when nothing follows the picture, radians
/*graphics-pc-binding:angle*/ var Mesh.angle by Mesh.BoundFromStructure<Number>() // the first pencil's line direction when nothing follows the picture, radians
/*graphics-pc-binding-group:angle*/ var MeshGroup.angle by MeshGroup.BoundFromStructure<Number>() // the first pencil's line direction when nothing follows the picture, radians
/*graphics-pc-structure:spacing*/ var Structure.spacing by Structure.FromStructure<Any>() // distance between lines, window pixels
/*graphics-pc-binding:spacing*/ var Mesh.spacing by Mesh.BoundFromStructure<Number>() // distance between lines, window pixels
/*graphics-pc-binding-group:spacing*/ var MeshGroup.spacing by MeshGroup.BoundFromStructure<Number>() // distance between lines, window pixels
/*graphics-pc-structure:follow*/ var Structure.follow by Structure.FromStructure<Any>() // 0 fixed pencils; 1 lines along the tangent (paper Fig. 18a); 2 along the gradient (18b)
/*graphics-pc-binding:follow*/ var Mesh.follow by Mesh.BoundFromStructure<Number>() // 0 fixed pencils; 1 lines along the tangent (paper Fig. 18a); 2 along the gradient (18b)
/*graphics-pc-binding-group:follow*/ var MeshGroup.follow by MeshGroup.BoundFromStructure<Number>() // 0 fixed pencils; 1 lines along the tangent (paper Fig. 18a); 2 along the gradient (18b)
/*graphics-pc-structure:directions*/ var Structure.directions by Structure.FromStructure<Any>() // K, candidate directions for the k* rule over the full circle (paper: 30)
/*graphics-pc-binding:directions*/ var Mesh.directions by Mesh.BoundFromStructure<Number>() // K, candidate directions for the k* rule over the full circle (paper: 30)
/*graphics-pc-binding-group:directions*/ var MeshGroup.directions by MeshGroup.BoundFromStructure<Number>() // K, candidate directions for the k* rule over the full circle (paper: 30)
/*graphics-pc-structure:radius*/ var Structure.radius by Structure.FromStructure<Any>() // R, the contrast stencil's reach, window pixels
/*graphics-pc-binding:radius*/ var Mesh.radius by Mesh.BoundFromStructure<Number>() // R, the contrast stencil's reach, window pixels
/*graphics-pc-binding-group:radius*/ var MeshGroup.radius by MeshGroup.BoundFromStructure<Number>() // R, the contrast stencil's reach, window pixels
/*graphics-pc-structure:colour*/ var Structure.colour by Structure.FromStructure<Any>() // 0 grey; 1 RGB on one shared screen (paper Sec. 4.4); 2 CMYK, each ink at its own angle
/*graphics-pc-binding:colour*/ var Mesh.colour by Mesh.BoundFromStructure<Number>() // 0 grey; 1 RGB on one shared screen (paper Sec. 4.4); 2 CMYK, each ink at its own angle
/*graphics-pc-binding-group:colour*/ var MeshGroup.colour by MeshGroup.BoundFromStructure<Number>() // 0 grey; 1 RGB on one shared screen (paper Sec. 4.4); 2 CMYK, each ink at its own angle
/*graphics-pc-structure:layers*/ var Structure.layers by Structure.FromStructure<Any>() // L, multilevel threshold layers (paper Eq. 7); 1 is binary
/*graphics-pc-binding:layers*/ var Mesh.layers by Mesh.BoundFromStructure<Number>() // L, multilevel threshold layers (paper Eq. 7); 1 is binary
/*graphics-pc-binding-group:layers*/ var MeshGroup.layers by MeshGroup.BoundFromStructure<Number>() // L, multilevel threshold layers (paper Eq. 7); 1 is binary
/*graphics-pc-structure:noise*/ var Structure.noise by Structure.FromStructure<Any>() // rho, threshold noise amplitude (paper Sec. 4.3)
/*graphics-pc-binding:noise*/ var Mesh.noise by Mesh.BoundFromStructure<Number>() // rho, threshold noise amplitude (paper Sec. 4.3)
/*graphics-pc-binding-group:noise*/ var MeshGroup.noise by MeshGroup.BoundFromStructure<Number>() // rho, threshold noise amplitude (paper Sec. 4.3)
/*graphics-pc-structure:confidence*/ var Structure.confidence by Structure.FromStructure<Any>() // below this k* contrast the smoothed direction takes over (not in the paper); 0 is the raw rule
/*graphics-pc-binding:confidence*/ var Mesh.confidence by Mesh.BoundFromStructure<Number>() // below this k* contrast the smoothed direction takes over (not in the paper); 0 is the raw rule
/*graphics-pc-binding-group:confidence*/ var MeshGroup.confidence by MeshGroup.BoundFromStructure<Number>() // below this k* contrast the smoothed direction takes over (not in the paper); 0 is the raw rule
