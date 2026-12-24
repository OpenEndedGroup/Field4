// A palette action that blocks its handler, as one waiting for a dead server would.
actions["tidy"] = action("Tidy the sketch", "blocks for a while") { Thread.sleep(26000) }
