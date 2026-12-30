import afield.math.coding.*

// Hold the button down and point at the letter you want. Everything you could write is in there.
propUp<ContextModel>(letters)

// What you have written, for any box beneath this one.
propDown<String>(said) = ""

val page = dasher(letters, follow = "call me anything you like") { said = it.text }

controlGroup { slider("speed", 0.3, 4.0, step = 0.1, initialValue = 1.0) { page.speed = it } }
