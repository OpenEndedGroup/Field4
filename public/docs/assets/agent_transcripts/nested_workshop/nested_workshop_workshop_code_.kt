// Everything nested in here, at any depth, sees `size`.
prop<Double>(size) = 90.0

// Nothing nested in here answers a String, so their questions arrive at Workshop.
onMessage<String> { reply("Workshop heard '$payload' from ${from?.name}") }
markdown("Workshop: size = $size. Open the nested area to find Bench.")
