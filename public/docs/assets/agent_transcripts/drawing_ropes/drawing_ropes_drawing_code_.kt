notation {
    roughness = 1.0
    fillStyle = "solid"
    rect(20, 640, 1360, 22, name = "floor", fill = "#868e96", fillStyle = "hachure")

    // a slack rope between two posts, and things to catch
    val left = pin(rect(320, 230, 26, 80, fill = "#868e96"))
    val right = pin(rect(800, 230, 26, 80, fill = "#868e96"))
    strokeWidth = 3.0
    arrow(left, right, name = "hammock", via = [vec(420, 400), vec(573, 440), vec(726, 400)])
    strokeWidth = 1.0
    rect(500, 120, 130, 70, label = "crate", fill = "#e8590c")
    ellipse(420, 40, 70, 70, fill = "#1971c2")
    diamond(630, 20, 90, 80, fill = "#2f9e44")
    text("catch!", 510, 40, size = 36)

    // two marks on one rope, over a peg
    val peg = pin(ellipse(965, 130, 120, 120, fill = "#868e96"))
    val heavy = rect(900, 300, 110, 80, label = "heavy", fill = "#c2255c")
    val light = rect(1070, 440, 50, 34, fill = "#d0bfff")
    arrow(heavy, light, name = "pulley", via = [vec(955, 180), vec(1025, 115), vec(1095, 180)])

    // a lamp on a stroke of the pen
    pin(rect(1190, 90, 160, 20, fill = "#868e96"))
    ellipse(1130, 330, 90, 60, label = "lamp", fill = "#f08c00")
    stroke((0..30).map { k -> vec(1270 - 95 * k / 30.0, 112 + 224 * k / 30.0 + 60 * sin(k * PI / 30)) }, name = "cord")
}
