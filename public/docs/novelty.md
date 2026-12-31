# Novelty: finding new images in a night's renders

A night of [keyframe sweeps](keyframe_autosweep.md) leaves a few thousand stills on disk. Most of
them look like something you have seen before. Some are blank, some are noise, some are stripes. A
few are new. Novelty is for the morning after. It reads the night's archives, measures each image
and arranges the collection so that similar images bunch together. Find the few unusual images
you want more of, and Novelty turns them into a *target* that the next night's sweep aims at.

Novelty runs as its own server, with its own Python and models, on this machine or on a GPU box.
A Field box shows it in its output area, and the AI chat in that document can drive it while you
watch.

![The Novelty explorer in a Field box's output area, on the grid view: a dark grid of 2,496 images sorted by interest, highest first, each with its score under it (0.998, 0.993, 0.993 and down). The first, an orange abstract with dark blots, is outlined in cyan and shown large in the image tab on the right, with its file name, size, nearest neighbours in the dino_norm space and a list of its measures as cyan bars. Down the left, the axis rail: a histogram for each measure (interest, the front and nov novelty columns), with the selected image's value marked on each](assets/novelty/grid.jpg)

## A tour

The pictures on this page are one corpus: 2,496 stills from a long Field session. The tour starts
where a morning usually does, with everything sorted by `interest`.

### The grid

The grid is every image, sorted by the axis named at its top left. `interest` is the default:
`(1 - boring) * rank(nov.dino_norm)`, high for images that are far from their neighbours and score low on blankness, noise and stripes. Click an image to open it in the **image** tab: its measures, its nearest
neighbours in each embedding space, and buttons that search for similar images (`≈`) or add it to
the target (`+`, `−`). The axis rail on the left has a histogram for every measure; drag on one to
filter, and the selected image's value is marked on each.

### The map

The map lays the images out so that similar ones sit together. Choose UMAP, t-SNE or PCA and
the space you want to work in from the top bar. Here it is UMAP over `dino_norm`, which compares structure
regardless of colour and exposure. Cyan contours show where images crowd together; the images far
from any contour are the unusual ones.

![The map view: a UMAP layout of the same images as thumbnails, in irregular islands and clusters on a dark ground inside a thin box, with cyan density contours drawn around the crowded parts. One image near the centre right, the selected one, has a cyan outline. The bar above has umap, tsne and pca, 2d and 3d, img, pts and iso toggles, a size slider, all and sel framing buttons and a sort dropdown](assets/novelty/map.jpg)

In 3D the layout sits in a box, and each of its three far walls carries the density of the two
axes that span it. Drag to turn it; the wheel zooms.

![The map in 3D: the thumbnails form a tilted cloud inside a wireframe box seen from above and to one side. Cyan density contours lie on the box's floor and on its two far walls, each the shadow of the cloud along one axis. The selected image is outlined in cyan in the middle of the cloud](assets/novelty/map3d.jpg)

### Two measures against each other

**xy** plots any two measures. Here, edge density across and colourfulness up: the flat blocks of
colour stand alone at the top, and the dense, busy textures spread along the bottom right. The
eight most interesting images are selected; their bounding box is marked on both axes with its
values.

![The xy view with norm.edge across and raw.colorful up. Thumbnails sit at their measured positions: a few saturated red and blue blocks high on the left, a dense mass of dark and textured images low down, spreading right into rust-coloured textures. Cyan density contours trace the dense part. Eight selected images have cyan frames, and a cyan rectangle encloses them, with its edges labelled on the axes: 7.8e-3 to 0.070 across, 0.073 to 0.301 up. The top bar reads top 8 by interest](assets/novelty/xy.jpg)

Choose a third measure in the `z` slot and it becomes a box you can turn, with the density of
each pair of axes on its walls.

![The same view with raw.warmth as a third axis: the thumbnails stand in a 3D box, named along its edges norm.edge, raw.colorful and raw.warmth with values at each end. The warm rust textures lean towards the right, the saturated blocks rise to the top, and the eight selected images keep their cyan frames inside the cloud. Density contours lie on the floor and walls](assets/novelty/xyz.jpg)

### Many measures at once

**pcp** draws every image as a line across parallel axes: the measures you pin in the rail, or a
default set. Drag on an axis to brush it. Here the brush on `boring`, at the right, keeps only the
images below 0.15, and the lines that pass through it show what they look like on the other seven
axes.

![The parallel coordinates view: eight vertical axes, interest, nov.dino_norm, norm.edge, norm.coverage, raw.colorful, raw.warmth, raw.dark and boring, each with its range at top and bottom. Thousands of thin pink lines cross between them; those filtered out are grey. A yellow brush box on the boring axis covers its lowest values, and a yellow chip in the rail reads boring …–0.150. The top bar reads boring < 0.150](assets/novelty/pcp.jpg)

### Families

**tree** clusters the images into a dendrogram. Drag the yellow cut line or set `k` to split the
tree into that many families. Each family gets a row of images below the tree, best first, with
its size and the mean of the sort axis. Click a node to zoom into that part of the tree. The method can be Ward, average,
complete or single linkage, a divisive split, or e-means clusters joined by Ward, and `metric` takes
a distance mixed from several spaces and measures.

![The tree view: a Ward dendrogram in pink across the top, its leaves a dense comb, with a dashed yellow cut line through it and cyan dots where it cuts ten branches. Below, one row per cluster, each led by its mean interest and size (0.671 with 248 images, 0.563 with 183, 0.538 with 447 and so on) and then a strip of its images, best first: warm orange abstracts, dark scenes with small bright details, green textures, cracked rust surfaces](assets/novelty/tree.jpg)

### A target for the next night

A target says "like these images, within these ranges, leaning to these words". The **target** tab
has a section for each: `+ sel` adds the selection as landmarks (and `− sel` as images to stay away
from), `⇣ filters` turns the rail's brushes into ranges, and words go to CLIP. A range that is struck
through does not count: a target can use any column of the corpus, `nov` and `front` included, but
not your own expressions, a search or another target's score. `mix` weighs the
three. The **best** strip shows the closest matches as you edit, `rank` sorts everything by the
target, and a description underneath says in words what the landmarks share.

![The target tab beside the grid, which is now sorted by target*. The target is named warm and busy. Under like, three landmark images in cyan frames: the orange abstract, a dark blue image with thin red marks, and red and yellow flame shapes. Under ranges, boring up to 0.200; under text, glowing orange light. Three mix sliders, like, ranges and text, then a best strip of eight images led by the three landmarks, and a description beginning: Just like these 3 images, #909, #322, #1468. Against the whole corpus they are much more flip-symmetric (+1.7σ), more colourful (+1.4σ)](assets/novelty/target.jpg)

`save` keeps the target, and `export` writes it as a package: the landmark embeddings, the
ranges, the words and the description. A sweep scores its renders against that package without a
server ([`novelty find --target`](#asking-from-a-shell)), and a later night can steer towards it.

### Your own picks

`interest` is a fixed formula, and it doesn't know what you like. Mark the images you do and don't
like, and Novelty learns a score from them. The pointer over an image in the grid shows `♥` and `✕`;
the same two are in the **image** tab, and ++h++ and ++x++ mark everything selected. Marking an
image the same way again takes the mark back. The landmarks of your saved targets count too, `+` as
liked and `−` as disliked.

From two likes on there is a new axis, `learned.like`, from 0 to 1: how much an image resembles the
ones you picked. Sort, plot and brush by it like any other. It is trained again within a second of
every mark, and the grid keeps its order until you click `⟲`, so images don't move while you are
marking them.

The small number after its name, `.82` say, is how well the score does on picks it was not shown: the
chance that it puts a liked image above a disliked one. 0.5 is a coin toss. Hover over the same number
in the **target** tab to see what `interest` gets on the same images. If the number is low, mark more
images, especially ones you don't like that sort near the top.

The **target** tab's `learned` section says what the score learns from: which embedding spaces,
`stats` (all the measures), any added scores, and `+−` for the landmarks. Type another name there to
keep a second score, `learned.texture` beside `learned.like`. The `learned` slider under `mix` adds
the score to the target. Every exported package carries your learned scores, so `novelty score`
and [`novelty find`](#asking-from-a-shell) rate tonight's renders by your picks on a machine that has never
seen the collection.

### Asking AI4

Open the box's AI chat with ++cmd+4++ and ask in your own words. The chat has Novelty's tools,
`novelty_rank`, `novelty_view`, `novelty_select`, `novelty_look`, `novelty_capture` and the rest,
and they act on the explorer in *this* box, so you watch it move while the agent works. `look`
sends the agent a contact sheet of the images it asks about, and `capture` a picture of the view on
screen, so it can say what it sees rather than guess from numbers. Here it was asked:

> Which part of this map is the most colourful? Select the ten most colourful images that are not
> boring, look at them, and tell me in two sentences what they have in common.

![The Field box with two output panels. Above, the explorer on the UMAP map, coloured by raw.colorful (a pink bar under each thumbnail), with ten images selected in cyan frames: a blue block, red and yellow flames, red blocks near the bottom. Its top bar reads Ten most colourful · boring <. Below, the box's AI Chat panel: the end of a contact sheet of the selected images labelled #1231, #216, #175 and #2255, then gpt-6.1-sol's capture of the map, the same view small, and its answer: The strongest colourfulness hotspot is the red-block cluster near the bottom of the map; I've selected the top ten by colourfulness with boring < 0.1. They share intensely saturated colour against deep black, mostly vivid red blocks or glowing, grainy forms, with a blue-dominated outlier](assets/novelty/ai.jpg)

The agent set the colour axis, filtered out the boring images, selected ten and named the
selection, looked at them and captured the map before answering. Tools that only read the corpus
(`novelty_rank`, `novelty_find`, `novelty_neighbours`, `novelty_group_profile`, ...) run on the
server. Tools that move the interface (`novelty_view`, `novelty_filter`, `novelty_select`,
`novelty_capture`, ...) run in the box's page, and say so when the box is not showing it. The tools
belong to this document and go away when the box no longer registers them; run the box again after
updating Novelty to pick up new ones. Other requests to try:

> Which cluster in the tree view is the darkest, and is it boring or just dark?

> Make a target from the three you selected, but sparser on the left. Save it and export it.

> I like these three and not the red ones. What does my score follow now, and which images rank
> highest that I haven't marked?

The agent can record likes and dislikes for you with `novelty_label`; the explorer's own chat asks you
to confirm each time.

## Show it in a box

With Novelty running (see [Installing](#installing)), this box shows it in an output area called
`novelty`:

```diffstatic {data-lang=kotlin}
novelty()
```

It looks for the server at `$NOVELTY_URL`, else `http://127.0.0.1:8077`. To use a GPU box, pass the
address of your tunnel, and choose the view to open on:

```diffstatic {data-lang=kotlin}
novelty("http://127.0.0.1:8078", view = "map", width = 1200, height = 720)
```

The explorer in a box keeps its views, the embedding space and the selection history in a slim top
bar. `◧` folds away the axis rail and `◨` the image, target and chat side; a narrow panel starts with
them folded. Click into it to use its keys: `1` to `5` for the views, `a` to frame everything, `[`
and `]` back and forward through the selection history. Press ++escape++ twice to give the keyboard
back to Field. Colour means one thing each: cyan is images (the selection, landmarks, subsets),
yellow is axes (the sort and colour axes, brushes and ranges).

`novelty()` returns the explorer, and `call` runs one of its tools on this box's page, the way the
AI chat does. The answer arrives off the runloop with the tool's text and pictures:

```diffstatic {data-lang=kotlin}
val n = novelty()
go {
    val best = n.call("rank", "n" to 8).await()
    println(best.text)
    n.call("view", "view" to "map", "frame" to "selection").await()
}
```

`n.page` is the live page, for `evaluate` and everything else [a page in a box](web.md) can do. Two
explorers in one document need different tool names, such as `novelty(tools = "night2")`;
`tools = null` shows the explorer without tools.

## Ingesting a night

Point Novelty at a sweep archive, the folder with `sweep.json` and `renders/*/manifest.json`, or a
folder of archives. Each still is joined to its render's keys and manifest, so its lanes, parent
weights, anchor, pole and gain become measures you can sort, plot and brush by. A plain folder of
images works too. Ask the AI chat to ingest a path, or call it yourself:

```diffstatic {data-lang=kotlin}
novelty().call("ingest", "path" to "/data/sweeps/2026-11-30")
```

`novelty ingest <path>` does the same from a shell. The full explorer, at the server's own address
in a browser, also has an ingest field that can rescan a path every 30 seconds while a sweep is
running.

Novelty measures levels, contrast and colour, and measures structure on a levels-normalised copy
(edge density, spectral slope, coverage, symmetry, clumpiness and more). It takes these same measures
for thirds of the frame as well. Each image gets scores for blankness, noise and stripes. `boring`
is the largest of those scores. Each image is also embedded in six spaces: CLIP, DINOv2, DINOv2 on the normalised grayscale image, an LPIPS
sketch, a colour histogram, and the measures themselves. `nov.<space>` is its distance to its five
nearest neighbours, and `front.<space>` its distance to the nearest image from an earlier batch:
did it break new ground on the night it arrived? Type `name = expression` in the rail's `ƒ` field to
add an axis of your own, such as `interest = (1 - boring) * rank(front.dino_norm)`.

## Adding a model

A *pack* adds a model without changing Novelty: either a score, which becomes an axis called
`score.<name>`, or an embedding space, with its own map, neighbours and `nov.<name>`. One comes with
Novelty: LAION's aesthetic predictor, which rates pictures as people rated similar ones. It is under
the MIT licence.

```diffstatic {data-lang=bash}
cd optional/novelty
.venv/bin/novelty packs add aesthetic
```

The running server finds it within half a minute, downloads its model (600 MB, almost all of it
CLIP) and adds `score.aesthetic` to the rail above `boring`. `novelty packs` lists what is
installed, with each pack's version and licence.

A pack is a directory with a `pack.toml`. This one runs an ONNX model on every image:

```diffstatic {data-lang=toml}
format = "novelty.pack/1"
name = "sharpness"
kind = "scalar"
version = "1"
license = "Apache-2.0"
label = "sharpness"
low = "softer"
high = "sharper"

[input]
size = 224
fit = "crop"

[model]
runtime = "onnx"
file = "sharpness.onnx"

[[files]]
name = "sharpness.onnx"
sha256 = "…64 hex digits…"
url = "https://example.org/sharpness.onnx"
```

`novelty packs check <directory>` reads the manifest, reports everything wrong with it at once, and
checks the model file against its checksum; `novelty packs add <directory>` installs it. The model
can also be TorchScript, or a Python function in the pack. Results are kept per version of the
model: change it and that one axis or space is computed again, while everything else stays.
[Novelty's README](https://github.com/OpenEndedGroup/Field4/blob/main/optional/novelty/README.md#packs)
has every field.

!!! warning "A Python pack is code"
    A pack whose runtime is `python` runs on the server with your account's permissions. Add one only
    if you trust where it came from.

## Asking from a shell

`novelty find` asks a question of a folder of renders in one command. It needs no server and no
ingest, so a script or an agent can run it in the middle of a night, on renders that finished a
minute ago:

```diffstatic {data-lang=bash}
novelty find tonight/ 'boring < 0.3 && norm.edge > 0.04'
```

The paths come first, folders, sweep archives or single images, and the expression last. It is the
language of the rail's `ƒ` field, over the same measures; `0.1 < norm.coverage < 0.5` also works as a
range, and `lane.count > 5000` reads the render's own keys. `novelty find --axes tonight/` lists
every name you can use. (The command is `optional/novelty/.venv/bin/novelty`.)

| | |
|---|---|
| `--like ref.jpg` | rank by similarity to an image, in `dino_norm` or the space `--space` names |
| `--target package/` | rank by a target you exported, with advice on what each image misses |
| `--sort 'norm.edge * (1 - boring)'` | rank by any expression, highest first |
| `--top 20` | keep the first 20 |
| `-l`, `-c` | print only the paths, or only how many matched |
| `--json`, `--jsonl` | each match with its score and values; `--show 'norm.*'` adds more measures |
| `--contact-sheet out.jpg` | also draw the matches as one labelled picture, for an agent to look at |
| `--explain` | every image, with the value of each term and why it passed or failed |

It exits with 0 if anything matched, 1 if nothing did and 2 if something went wrong, as `grep`
does. A script can say "if there is anything new, draw it":

```diffstatic {data-lang=bash}
novelty find tonight/ 'boring < 0.3 && nov.dino_norm > 0.25' --against last-week/ --contact-sheet new.jpg -l
```

`nov.<space>` and `front.<space>` are distances to a set of images you already have. `--against`
names that set: a folder or archive (repeat it for several), a Novelty data directory, or an
explorer's address. Without it, `find` uses the corpus of the explorer at `$NOVELTY_URL` or
`http://127.0.0.1:8077`, and stops with exit code 2 if none is running. Here `nov` is the mean
distance to the five nearest images *in that set*, so tonight's renders do not count as each other's
neighbours, and `front` is the distance to the nearest one.

A target with a range on `nov.<space>` or `front.<space>` is measured against the same set. If there is
none, `find --target` ranks without that range and says which one it left out, as `novelty score` always does.

The cheap measures run first, and a model runs only on the images that still need it. With
`--explain` you can see it happen. Here `d()` asks how far each render is from `best.png`, and this one
failed before that mattered:

```diffstatic {data-lang=text}
FAIL  tonight/renders/000000-15f302/still.png
  ✓ boring < 0.3                    boring = 0.005782
  ✗ norm.edge > 0.05                norm.edge = 0.03103  (off by 0.01897)
  · d(dino_norm, "best.png") < 0.2  not needed: already settled
```

Added models and your own picks work here too. `score.aesthetic` is there once
[its pack](#adding-a-model) is installed, and `learned.like` comes from the target package you name, as
it was when you exported it:

```diffstatic {data-lang=bash}
novelty find tonight/ 'boring < 0.3' --target packages/warm-and-busy --sort 'learned.like' --top 20
```

Everything measured is remembered by the image's content, in `find.sqlite` under Novelty's data
directory. Asking again of the 2,400 renders in ten archives takes well under a second, and
switching to another DINO or CLIP measures again only what that model produces.

## Installing

Select **novelty image-corpus explorer** in first-run setup and approve **BUILD**, or run:

```diffstatic {data-lang=bash}
./gradlew prepareNovelty
```

That makes a separate environment in `optional/novelty` (Torch, OpenCLIP, DINOv2, LPIPS and faiss;
several GB) and checks it by ingesting a small synthetic sweep. Model weights download the first
time you ingest real images. Start the server and its feature worker with:

```diffstatic {data-lang=bash}
optional/novelty/start-background.sh
```

It answers on `http://127.0.0.1:8077` (`NOVELTY_PORT` changes that) and writes its logs to
`optional/novelty/logs`. Images and measures live in `~/.field4/novelty`; set `NOVELTY_DATA` to
keep them elsewhere.

!!! note "The explorer's own chat tab"
    The chat tab inside the explorer runs Claude through your logged-in Claude Code CLI, with no API
    key, so it needs `claude` installed and logged in where the server runs. Field's AI chat needs
    none of that: it talks to the server directly.

### On a GPU box

Ingesting is much faster on a GPU. Put Novelty on the GPU machine, start it there, and reach it
through an SSH tunnel. On the GPU box:

```diffstatic {data-lang=bash}
cd Field4/optional/novelty
uv sync --frozen --python 3.12
./start-background.sh
```

On your machine:

```diffstatic {data-lang=bash}
ssh -f -N -o ServerAliveInterval=30 -L 8078:127.0.0.1:8077 you@gpu-box
```

Then `novelty("http://127.0.0.1:8078")` in a box. The server listens only on the GPU box itself; the
tunnel is how you reach it.

## For other programs

### Other agents

`novelty mcp` gives the same tools to any MCP client: Claude Code, Codex, or
[Field's own MCP client](aiFeatures.md#tools-from-an-mcp-server). It passes each call to a running
server. Without `--page`, the tools that move the interface act on whichever explorer page was used
last; with `--page field-<box uid>` they act on that box's page.

```diffstatic {data-lang=json}
{
  "mcpServers": {
    "novelty": {
      "command": "/path/to/Field4/optional/novelty/.venv/bin/novelty",
      "args": ["mcp", "--url", "http://127.0.0.1:8078"]
    }
  }
}
```

Inside Field, a box's own `novelty()` is usually the better choice: it needs no configuration,
belongs to its document, and always acts on the page in that box.

### The server's API

| | |
|---|---|
| `GET /api/health` | `ok`, the image count, the compute device and the open pages |
| `GET /api/tools` | every tool: name, description, JSON Schema, and kind: `server` (runs on the server), `ui` (runs in a page) or `headless` (server-only search and ranking) |
| `POST /api/tool/<name>?page=<id>` | one call; the body is the arguments as JSON, the answer `{content: [...], is_error}` with text and image blocks |
| `GET /api/learned`, `POST /api/learned` | the learned scores; `{name, ids, w}` marks images liked (1), disliked (−1) or neither (0), `{name, spaces, axes, targets}` sets what a score learns from |
| `GET /api/packs`, `POST /api/packs/run` | installed packs, their versions, licences and progress; look for new ones now and retry any that failed |
| `GET /api/pages` | the explorer pages connected now, most recently used first |

A page takes its id from `?page=` in its address; `novelty()` uses `field-<box uid>`, and each
browser tab of the full explorer gets one of its own. Interface tools sent without `page` go to the
page used most recently. `?embed=1` gives the slim layout of a box, and `view=`, `side=` and
`rail=0` choose what it opens on.

## See also

- [Sweeping saved keyframes overnight](keyframe_autosweep.md): what makes the archives Novelty reads.
- [Let AI4 drive a live webpage](ai4_live_iframe.md): general tools for any page in a box.
- [Novelty's README](https://github.com/OpenEndedGroup/Field4/blob/main/optional/novelty/README.md):
  every measure, the expression and metric languages, the tree methods, and every control.

??? aside "How these pictures are made"
    `tools/capture_novelty_docs.py` starts a Field from the checkout, runs `novelty(...)` in a box
    called Explorer, and for each figure runs a second box whose code calls Novelty's tools on
    Explorer's page over HTTP, as the AI chat does, then screenshots Explorer. The AI chat figure is
    a real panel turn, OpenAI `gpt-6.1-sol`, sent with `agent-task --chat-box Explorer`; the chat panel
    was then opened beside the box and the picture cropped just below the answer. The server was the one on our GPU box, holding 2,496 stills from a Field
    session's history rather than a sweep, reached through an SSH tunnel. The figures were made on
    2026-12-01; the docs build cannot remake them without that server, so the JPEGs are committed.
