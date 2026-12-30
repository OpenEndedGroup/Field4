# Field Document: logo_demo

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 13 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole" "mainLanguage" "isLogoRoot"]}
```

## 1. logo · children of this box are Logo

<!-- field-box id="logo_root" index="0" -->

### Narrative

From `code`

This root stays Kotlin; its `mainLanguage` makes the boxes under it Logo.

```edn [field-box id="logo_root" role="properties"]
{"id" "logo_root" "index" 0 "name" "logo · children of this box are Logo" "parents" ["root"] "children" ["logo_flower" "logo_words" "logo_tree" "logo_dragon"] "properties" {"children" #{#afield/box "logo_flower" #afield/box "logo_words" #afield/box "logo_tree" #afield/box "logo_dragon"} "parents" #{#afield/box "root"} "name" "logo · children of this box are Logo" "_tombstone" false "frame" #afield/rect [40.0 40.0 380.0 80.0] "mainLanguage" "logo" "isLogoRoot" true} "blockProperties" [{"name" "code" "language" "kotlin" "path" "logo_root_code_.kt" "lines" 2 "characters" 122 "sha256" "377fb67ffd706232fb3c47c82aadee3aeacbd561368d86fdd0b239a45b3a8f20"}]}
```

```kotlin [field-property box="logo_root" name="code" path="logo_root_code_.kt"]
// This root stays Kotlin; its `mainLanguage` makes the boxes under it Logo.
println("Logo root: launch the boxes below")
```

## 2. dragon

<!-- field-box id="logo_dragon" index="1" -->

```edn [field-box id="logo_dragon" role="properties"]
{"id" "logo_dragon" "index" 1 "name" "dragon" "parents" ["root" "logo_root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root"} "name" "dragon" "_tombstone" false "frame" #afield/rect [980.0 220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_dragon_code_.kt" "lines" 11 "characters" 165 "sha256" "e6fc1f53f0d98dd32b645d9d5f6045c108f096b432f380e85ccd904df4961e20"}]}
```

```logo [field-property box="logo_dragon" name="code" path="logo_dragon_code_.kt"]
to dragon :level :turn
  if :level = 0 [fd 6 stop]
  dragon :level - 1 90
  rt :turn
  dragon :level - 1 -90
end

showstack
setpc "orange
setspeed 2000
dragon 10 90
```

## 3. logo · more turtles, and Kotlin

<!-- field-box id="logo_root2" index="2" -->

### Narrative

From `code`

A second Kotlin root, so each row of Logo boxes hangs from its own.

```edn [field-box id="logo_root2" role="properties"]
{"id" "logo_root2" "index" 2 "name" "logo · more turtles, and Kotlin" "parents" ["root"] "children" ["logo_spiral" "logo_chase" "logo_fox" "logo_slider" "logo_lent"] "properties" {"children" #{#afield/box "logo_spiral" #afield/box "logo_chase" #afield/box "logo_fox" #afield/box "logo_slider" #afield/box "logo_lent"} "parents" #{#afield/box "root"} "name" "logo · more turtles, and Kotlin" "_tombstone" false "frame" #afield/rect [40.0 900.0 380.0 80.0] "mainLanguage" "logo" "isLogoRoot" true} "blockProperties" [{"name" "code" "language" "kotlin" "path" "logo_root2_code_.kt" "lines" 2 "characters" 116 "sha256" "5f9d4981d20d8334ce5c6345e9d6614f8dd9e4d7ed49cdfb2371462eaf8fac61"}]}
```

```kotlin [field-property box="logo_root2" name="code" path="logo_root2_code_.kt"]
// A second Kotlin root, so each row of Logo boxes hangs from its own.
println("Logo root: launch the boxes below")
```

## 4. a spiral that never ends

<!-- field-box id="logo_spiral" index="3" -->

```edn [field-box id="logo_spiral" role="properties"]
{"id" "logo_spiral" "index" 3 "name" "a spiral that never ends" "parents" ["root" "logo_root2"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root2"} "name" "a spiral that never ends" "_tombstone" false "frame" #afield/rect [500.0 1220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_spiral_code_.kt" "lines" 9 "characters" 108 "sha256" "3b39200573c47c8b502fb788d852b3d37dc88d1c812d2f615a15c7cf72e93f1b"}]}
```

```logo [field-property box="logo_spiral" name="code" path="logo_spiral_code_.kt"]
to spiral :length
  setpc hue :length
  fd :length
  rt 89
  spiral :length + 1
end

setspeed 3000
spiral 1
```

## 5. a fox and three rabbits

<!-- field-box id="logo_fox" index="4" -->

```edn [field-box id="logo_fox" role="properties"]
{"id" "logo_fox" "index" 4 "name" "a fox and three rabbits" "parents" ["root" "logo_root2"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root2"} "name" "a fox and three rabbits" "_tombstone" false "frame" #afield/rect [2020.0 1220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_fox_code_.kt" "lines" 44 "characters" 882 "sha256" "2c88301963e54bcc7d65e69dd9f3a11d5e1e042982d7d8795ae7dcd3bd541014"}]}
```

```logo [field-property box="logo_fox" name="code" path="logo_fox_code_.kt"]
to nearest :these
  local "best
  make "best first :these
  foreach bf :these [if (distance ?) < (distance :best) [make "best ?]]
  output :best
end

to hunt
  local "prey
  make "prey nearest [1 2 3]
  turnto towards :prey 6
  say ifelse (distance :prey) < 60 ["yum] ["||]
  fd 3
  hunt
end

to graze
  ifelse (said 0) = "yum [run_away] [say "|| rt (random 31) - 15 fd 1]
  graze
end

to run_away
  say ifelse (distance 0) < 60 ["eek!] ["||]
  turnto (towards 0) + 180 10
  fd 3
end

to turnto :heading :most
  local "by
  make "by (modulo :heading - heading + 180 360) - 180
  if :by > :most [make "by :most]
  if :by < -:most [make "by -:most]
  rt :by
end

setscreen 600 300
wrap
tell [0 1 2 3]
pu
each [setpos list (random 600) - 300 (random 300) - 150 rt random 360]
tell [1 2 3] setpc "white setspeed 130
each [launch [graze]]
tell 0 setpc "orange setspeed 150
launch [hunt]
```

## 6. words, lists and scope

<!-- field-box id="logo_words" index="5" -->

```edn [field-box id="logo_words" role="properties"]
{"id" "logo_words" "index" 5 "name" "words, lists and scope" "parents" ["root" "logo_root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root"} "name" "words, lists and scope" "_tombstone" false "frame" #afield/rect [500.0 40.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_words_code_.kt" "lines" 23 "characters" 288 "sha256" "11a8a0afe89c9339d6849de58b87cf54c97c77011a98cb6c4b08131975f84fae"}]}
```

```logo [field-property box="logo_words" name="code" path="logo_words_code_.kt"]
to plural :word
  output word :word "s
end
print plural "wug

to increment :var
  make :var (thing :var) + 1
end
make "x 5
increment "x
print :x

to myadd :a :b
  local "zero
  make "zero 0
  changezero 3
  output :a + :b + :zero
end

to changezero :n
  make "zero :n
end
print myadd 3 4
```

## 7. a color, from Kotlin

<!-- field-box id="kt_color" index="6" -->

```edn [field-box id="kt_color" role="properties"]
{"id" "kt_color" "index" 6 "name" "a color, from Kotlin" "parents" ["root"] "children" ["logo_lent"] "properties" {"children" #{#afield/box "logo_lent"} "parents" #{#afield/box "root"} "name" "a color, from Kotlin" "_tombstone" false "frame" #afield/rect [1540.0 1000.0 220.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "kt_color_code_.kt" "lines" 9 "characters" 258 "sha256" "b25bd8deb724fec641f27f31b302873ff6e5db2f09797a414fd1338ff3bc511b"}]}
```

```kotlin [field-property box="kt_color" name="code" path="kt_color_code_.kt"]
prop(ink) = vec(1.0, 0.4, 0.2, 1.0)
prop(pace) = 200.0

loop {
    val t = AnimationClock.nowSeconds()
    ink = vec(0.6 + 0.4 * sin(t * 2), 0.6 + 0.4 * sin(t * 2 + 2), 0.6 + 0.4 * sin(t * 2 + 4), 1.0)
    pace = 220.0 + 180.0 * sin(t * 1.3)
    delay(16)
}
```

## 8. a turtle that borrows them

<!-- field-box id="logo_lent" index="7" -->

```edn [field-box id="logo_lent" role="properties"]
{"id" "logo_lent" "index" 7 "name" "a turtle that borrows them" "parents" ["root" "logo_root2" "kt_color"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root2" #afield/box "kt_color"} "name" "a turtle that borrows them" "_tombstone" false "frame" #afield/rect [1540.0 1220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_lent_code_.kt" "lines" 10 "characters" 107 "sha256" "f3241ac72872a750116eaaf173ad4bbd3e7dcd2e2fc6d1be232b4958f029e2ec"}]}
```

```logo [field-property box="logo_lent" name="code" path="logo_lent_code_.kt"]
to star
  setpc boxprop "ink
  setspeed 40 + boxprop "pace
  fd 150
  rt 145
  star
end

setpensize 2
star
```

## 9. flower

<!-- field-box id="logo_flower" index="8" -->

```edn [field-box id="logo_flower" role="properties"]
{"id" "logo_flower" "index" 8 "name" "flower" "parents" ["root" "logo_root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root"} "name" "flower" "_tombstone" false "frame" #afield/rect [40.0 220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_flower_code_.kt" "lines" 17 "characters" 195 "sha256" "60bbf405c9a30b21e354cecbed670df34a8aea575349d38e4f98592ee1a76621"}]}
```

```logo [field-property box="logo_flower" name="code" path="logo_flower_code_.kt"]
to petal :size
  repeat 2 [
    repeat 60 [fd :size rt 1]
    rt 120
  ]
end

to flower :size
  repeat 12 [
    setpc hue 30 * repcount
    petal :size
    rt 30
  ]
end

setspeed 500
flower 2.5
```

## 10. a tree, and what it is thinking

<!-- field-box id="logo_tree" index="9" -->

```edn [field-box id="logo_tree" role="properties"]
{"id" "logo_tree" "index" 9 "name" "a tree, and what it is thinking" "parents" ["root" "logo_root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root"} "name" "a tree, and what it is thinking" "_tombstone" false "frame" #afield/rect [500.0 220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_tree_code_.kt" "lines" 13 "characters" 189 "sha256" "e4f43d058b4ef64e70aace904a20cef1d43cae257674890b283fe26935ca26dc"}]}
```

```logo [field-property box="logo_tree" name="code" path="logo_tree_code_.kt"]
to tree :size
  if :size < 12 [stop]
  fd :size
  lt 28 tree :size * 0.72
  rt 56 tree :size * 0.72
  lt 28 bk :size
end

showstack
setpc "forest
setspeed 400
pu setpos [0 -140] pd
tree 80
```

## 11. four turtles, each after the next

<!-- field-box id="logo_chase" index="10" -->

```edn [field-box id="logo_chase" role="properties"]
{"id" "logo_chase" "index" 10 "name" "four turtles, each after the next" "parents" ["root" "logo_root2"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root2"} "name" "four turtles, each after the next" "_tombstone" false "frame" #afield/rect [40.0 1220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_chase_code_.kt" "lines" 17 "characters" 265 "sha256" "d5ec72d865d76564afc653ba5109f713cd9a16f8e6ab3dbd4b9f3b95f0d80250"}]}
```

```logo [field-property box="logo_chase" name="code" path="logo_chase_code_.kt"]
to chase :who
  if (distance :who) < 6 [say "|got you!| stop]
  seth towards :who
  fd 2
  chase :who
end

setscreen 300 300
tell [0 1 2 3]
each [
  pu
  rt 90 * who fd 140 rt 90 fd 140
  pd
  setpc hue 90 * who
]
setspeed 80
each [launch [chase modulo who + 1 4]]
```

## 12. the dragon, taken by Kotlin

<!-- field-box id="kt_edit" index="11" -->

```edn [field-box id="kt_edit" role="properties"]
{"id" "kt_edit" "index" 11 "name" "the dragon, taken by Kotlin" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the dragon, taken by Kotlin" "_tombstone" false "frame" #afield/rect [1540.0 220.0 220.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "kt_edit_code_.kt" "lines" 20 "characters" 641 "sha256" "e688738e2b1b1acb4a5ce7e5a77833fa750e1814174c2a274c12f382b0e7dc33"}]}
```

```kotlin [field-property box="kt_edit" name="code" path="kt_edit_code_.kt"]
val dragon = named("dragon")
if (dragon.logoLines.isEmpty()) dragon.logo.run(dragon.code!!)

// One FLine of 1,025 points, cut into overlapping strands.
val curve = dragon.logoLines.first()
val points = curve.nodes.map { it.to }
lines(
    points.windowed(40, 8).mapIndexed { i, run ->
        fline {
            run.forEachIndexed { k, p -> if (k == 0) moveTo(p) else lineTo(p) }
            color = vec(1.0, 0.3 + i / 200.0, 0.2, 0.35)
            thickness = 1.0 + 4.0 * i / 124.0
        }
    },
    w = 400.0,
    h = 300.0,
    fitToSize = true,
    sizePanel = true,
    framing = LinesFraming.fixed(-75.0, -150.0, 312.0, 234.0),
)
```

## 13. a tree on a slider

<!-- field-box id="logo_slider" index="12" -->

```edn [field-box id="logo_slider" role="properties"]
{"id" "logo_slider" "index" 12 "name" "a tree on a slider" "parents" ["root" "logo_root2"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "logo_root2"} "name" "a tree on a slider" "_tombstone" false "frame" #afield/rect [980.0 1220.0 220.0 80.0] "code_language" "Logo"} "blockProperties" [{"name" "code" "language" "logo" "path" "logo_slider_code_.kt" "lines" 18 "characters" 294 "sha256" "de9292760a1dd6e57c08b3955981e4967af43b9d1bea202e111f3d99d27db476"}]}
```

```logo [field-property box="logo_slider" name="code" path="logo_slider_code_.kt"]
slider "angle 0 120 25
slider "shrink 0.5 0.75 0.7

to tree :size
  if :size < 6 [stop]
  setpensize :size / 14 + 0.5
  fd :size
  lt :angle tree :size * :shrink
  rt 2 * :angle tree :size * :shrink
  lt :angle
  pu bk :size pd
end

ht
setpc "salmon
pu setpos [0 -120] pd
setspeed 2000
tree 80
```

