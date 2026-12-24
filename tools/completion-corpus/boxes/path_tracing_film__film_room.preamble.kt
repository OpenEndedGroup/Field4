import afield.graphics.scene.fabricated.PathTracingRenderer
import afield.graphics.scene.fabricated.PathTraceScreen
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.tracer by Inheritance<PathTracingRenderer>() /**/
val Once.tracer by Onceing<PathTracingRenderer>() /**/
val Why.tracer by Whying() /**/
var Box.screen by Inheritance<PathTraceScreen>() /**/
val Once.screen by Onceing<PathTraceScreen>() /**/
val Why.screen by Whying() /**/
var Box.window by Inheritance<Window>() /*from:film_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:film_renderer*/ /**/
val Why.window by Whying() /*from:film_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:film_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:film_renderer*/ /**/
val Why.renderer by Whying() /*from:film_renderer*/ /**/
