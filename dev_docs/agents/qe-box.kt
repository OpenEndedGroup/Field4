// Run in a Field Kotlin box. Edit the sentence here or in the live panel.
val sentence = "∃ x: x^2 = a ∧ x > 1"
val query = java.net.URLEncoder.encode(sentence, "UTF-8")
display(
    "elimination",
    """<iframe src="/qe-trace.html?q=$query" data-afield-intrinsic-width="980" data-afield-intrinsic-height="900" style="border:0;width:980px;height:900px;display:block"></iframe>""",
)
