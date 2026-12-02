// Hold the token for a moment, report the hop, pass the token on.
val index = thisBox.name.removePrefix("relay ").toInt()
val next = "relay ${index % 5 + 1}"
var held = 0

onMessage<Int> {
    held++
    markdown("holding the token at hop $payload")
    delay(150)
    // A Pair has no handler here, so it goes to the parent, Ring.
    thisBox.send(thisBox.name to payload)
    if (payload < 10) thisBox.named(next).send(payload + 1)
    markdown("held it $held time${if (held == 1) "" else "s"}, last at hop $payload")
}

// Ring's census: how many times did this relay hold the token? "reset" starts again.
onMessage<String> {
    if (payload == "reset") held = 0
    reply(held)
}
markdown("waiting for the token")
