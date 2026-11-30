import afield.examples.chain.KirigamiSolidChain

val anglesDegrees: List<Double> = [0.0, 15.0, 30.0, 45.0]
val closed = KirigamiSolidChain.measure(angle = 0.0)
val stages = anglesDegrees.map { degrees ->
    degrees to KirigamiSolidChain.measure(angle = Math.toRadians(degrees))
}
val rows =
    stages.joinToString("\n") { (deg, m) ->
        val s = cos(m.angle) + sin(m.angle)
        "| ${deg.toInt()} deg | ${m.genus} | ${m.parts} | ${m.volume.f3} | " +
            "${(m.hullArea / closed.hullArea).f3} | ${(s * s).f3} | ${"%.0e".format(m.hingeGap)} |"
    }
markdown(
    "numbers",
    """
    | Opening | Genus | Parts | Volume | Hull area ratio | (cos θ + sin θ)² | Largest hinge gap |
    | --- | --- | --- | --- | --- | --- | --- |""".trimIndent() + "\n" + rows,
)

showImgGrid(
    *stages
        .map { (deg, m) ->
            "${deg.toInt()} deg, genus ${m.genus}" to
                imgFromBytes(
                    m.mesh.renderPng(
                        MeshView(yawDegrees = 25.0, pitchDegrees = 40.0, distance = 2.7, width = 520, height = 520),
                    ),
                )
        }
        .toTypedArray(),
    columns = 4,
    cellSide = 300,
)
