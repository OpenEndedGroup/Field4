var edge = 100.0
var fade = 3.0
var orangeTurn = 700.0
var greenTurn = 400.0

fun draw() {
    val tree =
        """
        Bitdepth 10
        RCT 6
        Width 512
        Height 512
        if c > 1
          if x > 0
            if x > ${greenTurn.toInt()}
              - W -2
              - W 3
            - Set -500
          if c > 0
            if x > 0
              if x > ${orangeTurn.toInt()}
                - W 1
                - W -2
              - Set 1000
            if N > ${edge.toInt()}
              - AvgN+NW -${fade.toInt()}
              - AvgW+N +800""".trimIndent()
    display("main", jxlArt(tree).toPngBytes())
}

draw()
controlGroup("Rainbow Cubicles") {
    slider("edge", min = -200.0, max = 600.0, step = 1.0, initialValue = edge) {
        edge = it
        draw()
    }
    slider("fade", min = 0.0, max = 20.0, step = 1.0, initialValue = fade) {
        fade = it
        draw()
    }
    slider("orange turn", min = 0.0, max = 512.0, step = 1.0, initialValue = orangeTurn) {
        orangeTurn = it
        draw()
    }
    slider("green turn", min = 0.0, max = 512.0, step = 1.0, initialValue = greenTurn) {
        greenTurn = it
        draw()
    }
}
