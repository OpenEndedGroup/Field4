import afield.simulation.agents.ReactionDiffusionGpu
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.bpEngine by Inheritance<ReactionDiffusionGpu>() /**/
val Once.bpEngine by Onceing<ReactionDiffusionGpu>() /**/
val Why.bpEngine by Whying() /**/
var Box.window by Inheritance<Window>() /*from:bpg_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:bpg_renderer*/ /**/
val Why.window by Whying() /*from:bpg_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:bpg_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:bpg_renderer*/ /**/
val Why.renderer by Whying() /*from:bpg_renderer*/ /**/
