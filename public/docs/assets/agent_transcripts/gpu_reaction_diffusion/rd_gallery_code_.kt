// every rule, one tile each; this replaces the single rule above (run that box to go back)
rdClear()
val engines = rdGallery(columns = 4, substeps = 48)
println(engines.map { it.rule.name })
