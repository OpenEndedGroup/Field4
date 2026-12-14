import afield.simulation.agents.ReactionDiffusionGpu
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.rdEngine by Inheritance<ReactionDiffusionGpu>() /*from:rd_rule*/ /**/
val Once.rdEngine by Onceing<ReactionDiffusionGpu>() /*from:rd_rule*/ /**/
val Why.rdEngine by Whying() /*from:rd_rule*/ /**/
var Box.window by Inheritance<Window>() /*from:rd_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:rd_renderer*/ /**/
val Why.window by Whying() /*from:rd_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:rd_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:rd_renderer*/ /**/
val Why.renderer by Whying() /*from:rd_renderer*/ /**/
