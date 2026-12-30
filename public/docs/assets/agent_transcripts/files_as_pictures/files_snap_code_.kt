val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

// Red, green, blue, one byte each, row after row, and nothing to say how long a row is.
val raw = ByteArray(408 * 480 * 3) { (girl.data[it] * 255).roundToInt().toByte() }

showBytes(raw, width = 1086, look = ByteLook.RGB, height = 480, title = "a picture with no header")
displayOpen("bytes")
