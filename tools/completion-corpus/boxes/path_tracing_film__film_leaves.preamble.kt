import afield.graphics.scene.fabricated.PathTracingRenderer
import afield.graphics.scene.fabricated.PathTraceScreen
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.tracer by Inheritance<PathTracingRenderer>() /*from:film_room*/ /**/
val Once.tracer by Onceing<PathTracingRenderer>() /*from:film_room*/ /**/
val Why.tracer by Whying() /*from:film_room*/ /**/
var Box.screen by Inheritance<PathTraceScreen>() /*from:film_room*/ /**/
val Once.screen by Onceing<PathTraceScreen>() /*from:film_room*/ /**/
val Why.screen by Whying() /*from:film_room*/ /**/
var Box.window by Inheritance<Window>() /*from:film_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:film_renderer*/ /**/
val Why.window by Whying() /*from:film_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:film_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:film_renderer*/ /**/
val Why.renderer by Whying() /*from:film_renderer*/ /**/
