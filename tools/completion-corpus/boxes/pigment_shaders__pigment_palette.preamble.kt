import afield.graphics.paint.ShaderPigments
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.paint by Inheritance<ShaderPigments>() /**/
val Once.paint by Onceing<ShaderPigments>() /**/
val Why.paint by Whying() /**/
var Box.window by Inheritance<Window>() /*from:pigment_press*/ /**/
val Once.window by Onceing<Window>() /*from:pigment_press*/ /**/
val Why.window by Whying() /*from:pigment_press*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pigment_press*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pigment_press*/ /**/
val Why.renderer by Whying() /*from:pigment_press*/ /**/
