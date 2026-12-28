import afield.graphics.scene.reading.ReadingGallery
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
var Box.readingWalkEnabled by Inheritance<Boolean>(true) /**/
val Once.readingWalkEnabled by Onceing<Boolean>() /**/
val Why.readingWalkEnabled by Whying() /**/
var Box.readingWalkSpeed by Inheritance<Float>(.65f) /**/
val Once.readingWalkSpeed by Onceing<Float>() /**/
val Why.readingWalkSpeed by Whying() /**/
var Box.textCacheWidth by Inheritance<Int>(2048) /*from:root*/ /**/
val Once.textCacheWidth by Onceing<Int>() /*from:root*/ /**/
val Why.textCacheWidth by Whying() /*from:root*/ /**/
var Box.textCacheHeight by Inheritance<Int>(1024) /*from:root*/ /**/
val Once.textCacheHeight by Onceing<Int>() /*from:root*/ /**/
val Why.textCacheHeight by Whying() /*from:root*/ /**/
var Box.textCacheMinimum by Inheritance<Int>(512) /*from:root*/ /**/
val Once.textCacheMinimum by Onceing<Int>() /*from:root*/ /**/
val Why.textCacheMinimum by Whying() /*from:root*/ /**/
var Box.textCacheHalving by Inheritance<Int>(2) /*from:root*/ /**/
val Once.textCacheHalving by Onceing<Int>() /*from:root*/ /**/
val Why.textCacheHalving by Whying() /*from:root*/ /**/
var Box.textCacheTaps by Inheritance<Int>(513) /*from:root*/ /**/
val Once.textCacheTaps by Onceing<Int>() /*from:root*/ /**/
val Why.textCacheTaps by Whying() /*from:root*/ /**/
var Box.textCacheCutoff by Inheritance<Float>(4f) /*from:root*/ /**/
val Once.textCacheCutoff by Onceing<Float>() /*from:root*/ /**/
val Why.textCacheCutoff by Whying() /*from:root*/ /**/
var Box.showSkeleton by Inheritance<Boolean>(false) /*from:root*/ /**/
val Once.showSkeleton by Onceing<Boolean>() /*from:root*/ /**/
val Why.showSkeleton by Whying() /*from:root*/ /**/
var Box.showPhysicsNodes by Inheritance<Boolean>(true) /*from:root*/ /**/
val Once.showPhysicsNodes by Onceing<Boolean>() /*from:root*/ /**/
val Why.showPhysicsNodes by Whying() /*from:root*/ /**/
var Box.showBodyForces by Inheritance<Boolean>(true) /*from:root*/ /**/
val Once.showBodyForces by Onceing<Boolean>() /*from:root*/ /**/
val Why.showBodyForces by Whying() /*from:root*/ /**/
var Box.frostBlackLevel by Inheritance<Float>(.012f) /*from:root*/ /**/
val Once.frostBlackLevel by Onceing<Float>() /*from:root*/ /**/
val Why.frostBlackLevel by Whying() /*from:root*/ /**/
var Box.frostBlurGamma by Inheritance<Float>(1f) /*from:root*/ /**/
val Once.frostBlurGamma by Onceing<Float>() /*from:root*/ /**/
val Why.frostBlurGamma by Whying() /*from:root*/ /**/
var Box.textBlurGain by Inheritance<Float>(1f) /*from:root*/ /**/
val Once.textBlurGain by Onceing<Float>() /*from:root*/ /**/
val Why.textBlurGain by Whying() /*from:root*/ /**/
var Box.textBlurContrast by Inheritance<Float>(1f) /*from:root*/ /**/
val Once.textBlurContrast by Onceing<Float>() /*from:root*/ /**/
val Why.textBlurContrast by Whying() /*from:root*/ /**/
var Box.poem by Inheritance<ReadingGallery>() /*from:text1_score*/ /**/
val Once.poem by Onceing<ReadingGallery>() /*from:text1_score*/ /**/
val Why.poem by Whying() /*from:text1_score*/ /**/
var Box.strokeModuleFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_stroke*/ /**/
val Once.strokeModuleFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_stroke*/ /**/
val Why.strokeModuleFactory by Whying() /*from:text1_stroke*/ /**/
var Box.pointModuleFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_point*/ /**/
val Once.pointModuleFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_point*/ /**/
val Why.pointModuleFactory by Whying() /*from:text1_point*/ /**/
var Box.textModuleFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_text*/ /**/
val Once.textModuleFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_text*/ /**/
val Why.textModuleFactory by Whying() /*from:text1_text*/ /**/
var Box.mediumHorizontalFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur*/ /**/
val Once.mediumHorizontalFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur*/ /**/
val Why.mediumHorizontalFactory by Whying() /*from:text1_blur*/ /**/
var Box.mediumVerticalFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur_medium_v*/ /**/
val Once.mediumVerticalFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur_medium_v*/ /**/
val Why.mediumVerticalFactory by Whying() /*from:text1_blur_medium_v*/ /**/
var Box.broadHorizontalFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur_broad_h*/ /**/
val Once.broadHorizontalFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur_broad_h*/ /**/
val Why.broadHorizontalFactory by Whying() /*from:text1_blur_broad_h*/ /**/
var Box.broadVerticalFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur_broad_v*/ /**/
val Once.broadVerticalFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_blur_broad_v*/ /**/
val Why.broadVerticalFactory by Whying() /*from:text1_blur_broad_v*/ /**/
var Box.compositeModuleFactory by Inheritance<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_composite*/ /**/
val Once.compositeModuleFactory by Onceing<afield.graphics.scene.reading.DiagramModuleFactory>() /*from:text1_composite*/ /**/
val Why.compositeModuleFactory by Whying() /*from:text1_composite*/ /**/
