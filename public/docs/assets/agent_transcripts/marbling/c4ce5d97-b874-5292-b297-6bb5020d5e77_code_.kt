import afield.geometry.marbling.*

val bath = marbling(640, 440, paper = hexColor("#f4ead2")) {
    sprinkle(110, radius = 24, colors = [hexColor("#16324f")], seed = 1)
    sprinkle(110, radius = 24, colors = [hexColor("#b8352c")], seed = 2)
    sprinkle(120, radius = 20, colors = [hexColor("#e3b04b"), hexColor("#f4ead2")], seed = 3)
    sprinkle(90, radius = 13, colors = [hexColor("#2f7f78"), hexColor("#fbf3dc")], seed = 4)
    // nonpareil: there and back, then a fine comb across
    thereAndBack(vec(150, 0), spacing = 48)
    comb(vec(0, 30), spacing = 12)
    // bouquet: two rows of wide-set tines, weaving opposite ways
    comb(vec(0, -70), spacing = 120, width = 22, sway = 24, swayLength = 130)
    comb(vec(0, -70), spacing = 120, width = 22, offset = 0.5, sway = 24, swayLength = 130, swayPhase = 0.5)
}
showImg(bath.raster(960, samples = 3), maxSide = 960)
