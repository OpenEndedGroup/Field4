val looks = _keyframeScope.savedLooks("glow-family-looks".path)
val families = looks.families(3)
val heights = looks.familyHeights(3)

println("nearest to soft: " + looks.nearest("soft", 2).joinToString { (name, d) -> "$name ${d.f2}" })
markdown(
    "families",
    "| family | looks | joins at |\n|---|---|---|\n" +
        families.indices.joinToString("\n") { i ->
            "| ${i + 1} | ${families[i].joinToString()} | ${heights[i].f2} |"
        },
)
