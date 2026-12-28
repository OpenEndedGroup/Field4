import afield.animation.keyframes.KeyframeScope
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.scene.reading.ReadingGallery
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
var Box.readingKeyframes by Inheritance<KeyframeScope>() /*from:root*/ /**/
val Once.readingKeyframes by Onceing<KeyframeScope>() /*from:root*/ /**/
val Why.readingKeyframes by Whying() /*from:root*/ /**/
var Box.readingBodyEnabled by Inheritance<Boolean>(true) /*from:text1_body*/ /**/
val Once.readingBodyEnabled by Onceing<Boolean>() /*from:text1_body*/ /**/
val Why.readingBodyEnabled by Whying() /*from:text1_body*/ /**/
var Box.readingBodyHands by Inheritance<Boolean>(true) /*from:text1_body*/ /**/
val Once.readingBodyHands by Onceing<Boolean>() /*from:text1_body*/ /**/
val Why.readingBodyHands by Whying() /*from:text1_body*/ /**/
var Box.readingBodyHead by Inheritance<Boolean>(true) /*from:text1_body*/ /**/
val Once.readingBodyHead by Onceing<Boolean>() /*from:text1_body*/ /**/
val Why.readingBodyHead by Whying() /*from:text1_body*/ /**/
var Box.readingBodyWaft by Inheritance<Boolean>(true) /*from:text1_body*/ /**/
val Once.readingBodyWaft by Onceing<Boolean>() /*from:text1_body*/ /**/
val Why.readingBodyWaft by Whying() /*from:text1_body*/ /**/
var Box.readingBodyWaftStrength by Inheritance<Float>(4f) /*from:text1_body*/ /**/
val Once.readingBodyWaftStrength by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyWaftStrength by Whying() /*from:text1_body*/ /**/
var Box.readingBodyPull by Inheritance<Float>(0f) /*from:text1_body*/ /**/
val Once.readingBodyPull by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyPull by Whying() /*from:text1_body*/ /**/
var Box.readingBodyPush by Inheritance<Float>(14f) /*from:text1_body*/ /**/
val Once.readingBodyPush by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyPush by Whying() /*from:text1_body*/ /**/
var Box.readingBodyReach by Inheritance<Float>(.4f) /*from:text1_body*/ /**/
val Once.readingBodyReach by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyReach by Whying() /*from:text1_body*/ /**/
var Box.readingBodyInsideReach by Inheritance<Float>(0f) /*from:text1_body*/ /**/
val Once.readingBodyInsideReach by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyInsideReach by Whying() /*from:text1_body*/ /**/
var Box.readingBodyGap by Inheritance<Float>(.018f) /*from:text1_body*/ /**/
val Once.readingBodyGap by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyGap by Whying() /*from:text1_body*/ /**/
var Box.readingBodyFalloff by Inheritance<Float>(1f) /*from:text1_body*/ /**/
val Once.readingBodyFalloff by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyFalloff by Whying() /*from:text1_body*/ /**/
var Box.readingBodyMaximum by Inheritance<Float>(4.5f) /*from:text1_body*/ /**/
val Once.readingBodyMaximum by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyMaximum by Whying() /*from:text1_body*/ /**/
var Box.readingBodyRadiusScale by Inheritance<Float>(1f) /*from:text1_body*/ /**/
val Once.readingBodyRadiusScale by Onceing<Float>() /*from:text1_body*/ /**/
val Why.readingBodyRadiusScale by Whying() /*from:text1_body*/ /**/
var Box.bodyInteractionStats by Inheritance<Map<String, Float>>() /*from:text1_body*/ /**/
val Once.bodyInteractionStats by Onceing<Map<String, Float>>() /*from:text1_body*/ /**/
val Why.bodyInteractionStats by Whying() /*from:text1_body*/ /**/
var Box.bodyForceAtDistance by Inheritance<(Float) -> Float>() /*from:text1_body*/ /**/
val Once.bodyForceAtDistance by Onceing<(Float) -> Float>() /*from:text1_body*/ /**/
val Why.bodyForceAtDistance by Whying() /*from:text1_body*/ /**/
var Box.bodyWaftPreset by Inheritance<() -> Unit>() /*from:text1_body*/ /**/
val Once.bodyWaftPreset by Onceing<() -> Unit>() /*from:text1_body*/ /**/
val Why.bodyWaftPreset by Whying() /*from:text1_body*/ /**/
var Box.bodyInteractionDemo by Inheritance<() -> Unit>() /*from:text1_body*/ /**/
val Once.bodyInteractionDemo by Onceing<() -> Unit>() /*from:text1_body*/ /**/
val Why.bodyInteractionDemo by Whying() /*from:text1_body*/ /**/
var Box.readingWalkEnabled by Inheritance<Boolean>(true) /*from:text1_navigation*/ /**/
val Once.readingWalkEnabled by Onceing<Boolean>() /*from:text1_navigation*/ /**/
val Why.readingWalkEnabled by Whying() /*from:text1_navigation*/ /**/
var Box.readingWalkSpeed by Inheritance<Float>(.65f) /*from:text1_navigation*/ /**/
val Once.readingWalkSpeed by Onceing<Float>() /*from:text1_navigation*/ /**/
val Why.readingWalkSpeed by Whying() /*from:text1_navigation*/ /**/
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
