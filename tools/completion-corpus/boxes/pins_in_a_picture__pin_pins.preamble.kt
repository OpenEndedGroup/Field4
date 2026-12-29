import afield.math.linalg.Vector4f
import afield.graphics.closures.ShaderMap
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.shown by Inheritance<Vector4f>() /**/
val Once.shown by Onceing<Vector4f>() /**/
val Why.shown by Whying() /**/
var Box.bend by Inheritance<ShaderMap>() /**/
val Once.bend by Onceing<ShaderMap>() /**/
val Why.bend by Whying() /**/
var Box.traced by Inheritance<MutableList<FLine>>() /**/
val Once.traced by Onceing<MutableList<FLine>>() /**/
val Why.traced by Whying() /**/
var Box.window by Inheritance<Window>() /*from:pin_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pin_renderer*/ /**/
val Why.window by Whying() /*from:pin_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pin_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pin_renderer*/ /**/
val Why.renderer by Whying() /*from:pin_renderer*/ /**/
