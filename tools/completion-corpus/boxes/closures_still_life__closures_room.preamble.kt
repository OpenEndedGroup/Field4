import afield.graphics.closures.Closures2D
import afield.graphics.closures.Closures3D
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.garden by Inheritance<Closures2D>() /*from:closures_garden*/ /**/
val Once.garden by Onceing<Closures2D>() /*from:closures_garden*/ /**/
val Why.garden by Whying() /*from:closures_garden*/ /**/
var Box.table by Inheritance<Closures3D>() /*from:closures_table*/ /**/
val Once.table by Onceing<Closures3D>() /*from:closures_table*/ /**/
val Why.table by Whying() /*from:closures_table*/ /**/
var Box.window by Inheritance<Window>() /*from:closures_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:closures_renderer*/ /**/
val Why.window by Whying() /*from:closures_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:closures_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:closures_renderer*/ /**/
val Why.renderer by Whying() /*from:closures_renderer*/ /**/
