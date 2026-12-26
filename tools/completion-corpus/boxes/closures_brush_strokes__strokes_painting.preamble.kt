import afield.graphics.closures.Closures2D
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.painting by Inheritance<Closures2D>() /**/
val Once.painting by Onceing<Closures2D>() /**/
val Why.painting by Whying() /**/
var Box.window by Inheritance<Window>() /*from:strokes_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:strokes_renderer*/ /**/
val Why.window by Whying() /*from:strokes_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:strokes_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:strokes_renderer*/ /**/
val Why.renderer by Whying() /*from:strokes_renderer*/ /**/
