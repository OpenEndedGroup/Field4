# Field Document: actor_relay

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Ring · run me

<!-- field-box id="actor_relay_ring" index="0" -->

### Narrative

From `code`

Every relay reports each hop as a Pair. No relay handles a Pair, so the report travels
up to this box, their parent, and lands here.

```edn [field-box id="actor_relay_ring" role="properties"]
{"id" "actor_relay_ring" "index" 0 "name" "Ring · run me" "parents" ["root"] "children" ["actor_relay_1" "actor_relay_2" "actor_relay_3" "actor_relay_4" "actor_relay_5"] "properties" {"children" #{#afield/box "actor_relay_1" #afield/box "actor_relay_2" #afield/box "actor_relay_3" #afield/box "actor_relay_4" #afield/box "actor_relay_5"} "parents" #{#afield/box "root"} "name" "Ring · run me" "_tombstone" false "frame" #afield/rect [620.0 380.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "actor_relay_ring_code_.kt" "lines" 55 "characters" 2147 "sha256" "c0cd0c94089ef15ae2771d1e516712b05b13cfc72c34b3b4f3c5760ce4b85c06"}]}
```

```kotlin [field-property box="actor_relay_ring" name="code" path="actor_relay_ring_code_.kt"]
// Every relay reports each hop as a Pair. No relay handles a Pair, so the report travels
// up to this box, their parent, and lands here.
val names = (1..5).map { "relay $it" }
val laps = 2
val hops = mutableListOf<Pair<String, Int>>()

// The sequence chart: a lane per relay, a dot per hop, a line from each hop to the next.
val chart: () -> Unit = {
    val laneX = { name: String -> 40.0 + 100.0 * names.indexOf(name) }
    val rowY = { hop: Int -> 30.0 + 22.0 * (hop - 1) }
    val bottom = rowY(names.size * laps) + 20.0
    val lanes = names.map { name ->
        fline {
            moveTo(laneX(name), 10.0)
            lineTo(laneX(name), bottom)
            color = vec(0.55, 0.62, 0.72, 0.6)
            thickness = 1.0
        }
    }
    val path = fline {
        hops.forEachIndexed { i, (name, hop) ->
            if (i == 0) moveTo(laneX(name), rowY(hop)) else lineTo(laneX(name), rowY(hop))
        }
        color = vec(0.92, 0.59, 0.27, 0.9)
        thickness = 1.6
    }
    val dots = hops.map { (name, hop) ->
        fline {
            circle(laneX(name), rowY(hop), 5.0)
            color = vec(0.92, 0.59, 0.27, 1.0)
            filled = true
            stroked = false
        }
    }
    lines(lanes + path + dots, channel = "chart", w = 480.0, h = bottom + 10.0)
}

onMessage<Pair<String, Int>> {
    hops += payload
    chart()
}

go {
    // Start every run from zero: each relay forgets its count when told "reset".
    hops.clear()
    names.forEach { thisBox.named(it).sendAndAwait<String, Int>("reset") }
    thisBox.named("relay 1").send(1)
    // Wait for the token to go round `laps` times.
    while (hops.size < names.size * laps) delay(50)
    // Then ask each relay, and wait for each answer.
    val held = names.associateWith { thisBox.named(it).sendAndAwait<String, Int>("how many?").getOrNull() ?: 0 }
    markdown("census", held.entries.joinToString("  \n") { (name, n) -> "**$name** held the token $n times" })
    check(held.values.all { it == laps }) { "every relay should hold the token $laps times: $held" }
    println("the token made ${hops.size} hops; every relay held it $laps times")
}
```

## 2. relay 2

<!-- field-box id="actor_relay_2" index="1" -->

### Narrative

From `code`

Hold the token for a moment, report the hop, pass the token on.

```edn [field-box id="actor_relay_2" role="properties"]
{"id" "actor_relay_2" "index" 1 "name" "relay 2" "parents" ["root" "actor_relay_ring"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "actor_relay_ring"} "name" "relay 2" "_tombstone" false "frame" #afield/rect [1260.0 240.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "actor_relay_2_code_.kt" "lines" 21 "characters" 719 "sha256" "8399576b95c7ec3077850c39d52e646c80245f20b1f5df1ec3f6d98014dbb380"}]}
```

```kotlin [field-property box="actor_relay_2" name="code" path="actor_relay_2_code_.kt"]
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
```

## 3. relay 3

<!-- field-box id="actor_relay_3" index="2" -->

### Narrative

From `code`

Hold the token for a moment, report the hop, pass the token on.

```edn [field-box id="actor_relay_3" role="properties"]
{"id" "actor_relay_3" "index" 2 "name" "relay 3" "parents" ["root" "actor_relay_ring"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "actor_relay_ring"} "name" "relay 3" "_tombstone" false "frame" #afield/rect [1100.0 860.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "actor_relay_3_code_.kt" "lines" 21 "characters" 719 "sha256" "8399576b95c7ec3077850c39d52e646c80245f20b1f5df1ec3f6d98014dbb380"}]}
```

```kotlin [field-property box="actor_relay_3" name="code" path="actor_relay_3_code_.kt"]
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
```

## 4. relay 1

<!-- field-box id="actor_relay_1" index="3" -->

### Narrative

From `code`

Hold the token for a moment, report the hop, pass the token on.

```edn [field-box id="actor_relay_1" role="properties"]
{"id" "actor_relay_1" "index" 3 "name" "relay 1" "parents" ["root" "actor_relay_ring"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "actor_relay_ring"} "name" "relay 1" "_tombstone" false "frame" #afield/rect [620.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "actor_relay_1_code_.kt" "lines" 21 "characters" 719 "sha256" "8399576b95c7ec3077850c39d52e646c80245f20b1f5df1ec3f6d98014dbb380"}]}
```

```kotlin [field-property box="actor_relay_1" name="code" path="actor_relay_1_code_.kt"]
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
```

## 5. relay 4

<!-- field-box id="actor_relay_4" index="4" -->

### Narrative

From `code`

Hold the token for a moment, report the hop, pass the token on.

```edn [field-box id="actor_relay_4" role="properties"]
{"id" "actor_relay_4" "index" 4 "name" "relay 4" "parents" ["root" "actor_relay_ring"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "actor_relay_ring"} "name" "relay 4" "_tombstone" false "frame" #afield/rect [140.0 860.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "actor_relay_4_code_.kt" "lines" 21 "characters" 719 "sha256" "8399576b95c7ec3077850c39d52e646c80245f20b1f5df1ec3f6d98014dbb380"}]}
```

```kotlin [field-property box="actor_relay_4" name="code" path="actor_relay_4_code_.kt"]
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
```

## 6. relay 5

<!-- field-box id="actor_relay_5" index="5" -->

### Narrative

From `code`

Hold the token for a moment, report the hop, pass the token on.

```edn [field-box id="actor_relay_5" role="properties"]
{"id" "actor_relay_5" "index" 5 "name" "relay 5" "parents" ["root" "actor_relay_ring"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "actor_relay_ring"} "name" "relay 5" "_tombstone" false "frame" #afield/rect [40.0 240.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "actor_relay_5_code_.kt" "lines" 21 "characters" 719 "sha256" "8399576b95c7ec3077850c39d52e646c80245f20b1f5df1ec3f6d98014dbb380"}]}
```

```kotlin [field-property box="actor_relay_5" name="code" path="actor_relay_5_code_.kt"]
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
```

