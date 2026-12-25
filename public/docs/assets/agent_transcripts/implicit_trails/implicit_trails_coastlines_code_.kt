import afield.lang.rectsl.RectAnimationOracle
import afield.lang.rectsl.RectSLGlsl
import afield.lang.rectsl.RectSLSdfOptions

// Edit the three bars and relaunch. The compute shader imports scene(p,t).
val score =
    """
#rectsl
->wall 9 6 abstract
->duration 12
->fps 30

"west" rect 0.62 ->w 2.4 ->h -1.65 ->x -0.35 ->y -0.54 ->rot ;
"pivot" rect 0.55 ->w 2.8 ->h '( 0=0 12=6.283185 ) ->rot ;
"east" rect 0.85 ->w 1.6 ->h 1.85 ->x 0.38 ->y 0.72 ->rot ;
"""
val program = RectAnimationOracle.compile(score).program
prop<String>(coast) = RectSLGlsl.emitSdf(program, "scene", RectSLSdfOptions(0.95)).glsl
