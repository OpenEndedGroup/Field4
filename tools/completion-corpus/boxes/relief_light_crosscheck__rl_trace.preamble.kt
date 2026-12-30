import afield.graphics.scene.fabricated.PathTracingRenderer
import afield.geometry.terrain.Relief
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.reliefTracer by Inheritance<PathTracingRenderer>() /**/
val Once.reliefTracer by Onceing<PathTracingRenderer>() /**/
val Why.reliefTracer by Whying() /**/
var Box.checkedRelief by Inheritance<Relief>() /**/
val Once.checkedRelief by Onceing<Relief>() /**/
val Why.checkedRelief by Whying() /**/
var Box.window by Inheritance<Window>() /*from:rl_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:rl_renderer*/ /**/
val Why.window by Whying() /*from:rl_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:rl_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:rl_renderer*/ /**/
val Why.renderer by Whying() /*from:rl_renderer*/ /**/
