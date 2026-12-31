# novelty

An explorer for incremental image dumps, mainly Field·4
[keyframe-sweep archives](https://openendedgroup.com/field4/keyframe_autosweep/). It ingests images,
measures them, embeds them in several spaces, then lays them out and clusters them. You build
*targets* from landmark images, axis ranges and text leanings, and export each target as a package
an agent can use to steer the next night's sweep.

It ships with Field·4 as an optional package; the user guide is
[Novelty: finding new images in a night's renders](../../public/docs/novelty.md). From the Field
checkout, `./gradlew prepareNovelty` installs it; by hand:

```bash
uv sync --frozen --python 3.12
./start-background.sh              # explorer on :8077, feature worker on :8765, waits for /api/health
.venv/bin/novelty serve            # or just the explorer, in the foreground
```

Data lives in `~/.field4/novelty` (set `NOVELTY_DATA` to move it; a `./data` directory beside the
package is used when it exists, as in a standalone checkout). Model weights download on first use.

## In a Field box

`novelty()` in a Field box shows the explorer in the box's output area at `/?embed=1&page=field-<box
uid>`, and registers every tool below as `novelty_<tool>` for that document's AI4 chat, aimed at that
page. `?embed=1` slims the top bar and lets the axis rail (`◧`) and the side (`◨`) fold away;
`view=`, `side=` and `rail=0` pick what it opens on. Inside the page, ⌘/ctrl chords are left to the
host and a second Escape hands the keyboard back to Field.

## Ingest

Type a path into the field at top right and press `+`. Tick `◉` to have it rescanned every 30 s.
You can also drop files onto the window, or run `novelty ingest <path>`. Ingest skips files it has
already seen (same path and mtime) and identical content (sha1).

- **Sweep archive** (`sweep.json` or `renders/*/manifest.json`): each render's image is attached to
  its `key.json` and `manifest.json` as the *recipe*. Lanes are flattened to `lane.*`, parent
  weights to `parent.*`, and anchor, pole and gain to `sweep.*`. A folder of several archives works
  too.
- **Plain folder**: every image under it is ingested. A sidecar `<name>.json` becomes `meta.*` fields.

## What gets computed

| | |
|---|---|
| `raw.*` | levels, contrast and colour on the image as it is: percentiles, range, black and clipped fractions, saturation, colourfulness, hue spread, warmth, tint |
| `norm.*` | structure on a levels-normalised luminance copy (p01..p99 stretched): edge density, spectral slope, fine detail, PNG compressibility, orientation coherence, symmetry, coverage, clumpiness, spread, box-counting dimension, blobs, centre bias, grain |
| `edge/cover/lum/sat.{left,hmid,right,top,vmid,bottom}` | the same measures by thirds, so a target can say "denser on the right" |
| `boring.*` | blank, noise-like and stripes gates, plus `boring` as their maximum |
| `nov.<space>` | mean distance to the 5 nearest images |
| `front.<space>` | distance to the nearest image from an *earlier batch*: did this break new ground when its batch arrived? Empty for the first batch |
| `score.<pack>` | a model added by a [pack](#packs), e.g. `score.aesthetic` |
| `learned.<name>` | 0..1, [learned from your likes and dislikes](#learned-scores) |
| `interest` | default expression `(1 - boring) * rank(nov.dino_norm)`; edit or add your own in `ƒ` |

Embedding spaces (top bar):

| space | what it is |
|---|---|
| `clip` | ViT-B/32 (LAION-2B); enables text leanings |
| `dino` | DINOv2 ViT-S/14 |
| `dino_norm` | DINOv2 on the levels-normalised grayscale image: structure regardless of colour and exposure, so "the same but green" lands next to the red one. Patch search uses its 8×8 token grid |
| `lpips` | count-sketch of the AlexNet LPIPS feature stack. Squared L2 approximates LPIPS, and `⁼` in the inspector re-ranks neighbours by exact LPIPS |
| `palette` | colour histogram only |
| `stats` | the z-scored measures above |
| `<pack>` | an embedding [pack](#packs) |

Each space's vectors are kept in `data/emb/<space>` with the name of the model that made them. Start
with another `NOVELTY_CLIP` or `NOVELTY_DINO` and only the spaces it changes are computed again; the old
vectors are set aside as `<space>@<model>` and come back if you switch back.

## Learned scores

`♥` and `✕` (on a grid cell under the pointer, in the image tab, or `h` and `x` for the whole
selection) record likes and dislikes under a name, `like` unless you type another in the target tab.
Marking the same way again takes it back. The landmarks of saved targets are examples too (`+−` turns
that off); an explicit mark outranks a landmark.

- **Model**: logistic regression on frozen features: the chosen spaces (default `dino_norm dino
  clip`), the measures (`stats`), and any `score.*` you add. Each block is centred on the corpus and
  scaled to the same size. A sample of 400 other images counts as weak dislikes, so likes alone are
  enough to start (two at least). Training takes about half a second and happens whenever a mark, an
  input or the corpus changes.
- **Held-out check**: the number after the axis name is the AUC on examples left out of training
  (five folds, three shuffles, regularisation chosen again inside each fold, near-duplicates left out
  together). It is measured against the dislikes, or against the sample when there are fewer than three;
  0.5 is chance. `interest_auc` is what the fixed `interest` gets on the same images. If you picked
  the likes from the top of `interest`, that comparison flatters `interest`.
- **Order**: marking updates the values but leaves the grid's order until you click `⟲`.
- **Agents**: `learned` lists the scores with their checks and the measures each follows, and sets
  their inputs; `label` records marks, on the user's word. `rank` takes `learned.<name>` like any axis.

## Packs

A pack is a directory with a `pack.toml` that adds an embedding space or a per-image score.

```bash
novelty packs                      # installed packs: version, licence, images done; and the shipped ones
novelty packs add aesthetic        # a shipped pack by name, or a directory
novelty packs check <dir>          # validate the manifest, fetch its files, verify their checksums
novelty packs remove <name>        # its results stay, so adding it again is free
novelty packs prune                # delete results no installed pack uses
```

`add` copies the pack to `$NOVELTY_DATA/packs/<name>`. You can also leave packs where they are and
name their directories in `NOVELTY_PACKS` (separated by `:`). A running explorer looks every 30 s and
computes what is missing; `novelty packs run` does it without one. Packs always run in the explorer's
own process, not on a `NOVELTY_WORKER`. A pack that fails shows as `score.<name> ×` in the rail with the reason on
hover; click it to try again.

Shipped: [`aesthetic`](packs/aesthetic/pack.toml), LAION-Aesthetics predictor V1 (MIT), a linear layer
on OpenAI's CLIP ViT-B/32 (a 600 MB download).

```toml
format = "novelty.pack/1"
name = "aesthetic"            # a-z 0-9 _ ; the axis is score.aesthetic (an embedding's space is its name)
kind = "scalar"               # or "embedding"
version = "1"
license = "MIT"               # shown with the axis
license_url = "https://…"     # optional, like source, label, low and high
source = "https://…"
label = "predicted aesthetic rating"
low = "plainer"               # what low and high values mean, used in target descriptions
high = "more pleasing"

[input]
size = 224                    # square, 8..2048, from the original image (its thumbnail if that is gone)
fit = "crop"                  # stretch (default), crop, pad
interpolation = "bicubic"     # bilinear (default), bicubic, lanczos
levels = false                # true: the levels-normalised grayscale image, as dino_norm sees it
mean = [0.48, 0.46, 0.41]     # optional; pixels are 0..1 before this
std = [0.27, 0.26, 0.28]

[model]
runtime = "python"            # or "onnx", "torch"
callable = "scorer:load"      # python: function load in scorer.py
# file = "model.onnx"         # onnx, or torch (TorchScript, or .pt2 from torch.export): a [[files]] name
batch = 32                    # default 32; 1 for a model with a fixed batch of one

[output]
# dim = 512                   # embedding: its length
# metric = "cosine"           # embedding: cosine (default; vectors are normalised) or l2
# weights = [1, 2, 3, 4, 5]   # scalar: turns a model's several numbers into one, e.g. a rating's mean

[[files]]                     # everything the model loads, checked before every use
name = "head.pth"
sha256 = "c7b14c…"
url = "https://…"             # https; leave out when the file is in the pack
```

A python pack's function takes `(files, device)`, `files` being name to path, and returns a function
from a `(B, 3, size, size)` tensor to `B` numbers or `(B, dim)` vectors. It is ordinary code, run with
your permissions: read a pack before you add it.

**Results** are kept under `data/scores/<name>/<key>`. The key covers all that can change a value: kind,
version, `[input]`, `[output]`, the runtime, the files' checksums, and a python pack's code. Change any
of it and that pack alone is computed again; change it back and the old results are still there.
Labels, licences, addresses and the batch size don't count.

## Chat

The `chat` tab on the right is Claude, driving the explorer while you watch. Ask for things in your
own terms ("the rarest images that aren't blank, and where they sit in edge × coverage", "make a
target from #15, #2 and #8 but sparser on the left, save and export it"). It switches views, sets
axes and transforms, filters, adds expression axes, runs similar/text/patch searches, selects
images, and builds targets. It also looks at the images and plots themselves, as contact sheets
and canvas captures.

- Claude runs through the **Claude Agent SDK on the logged-in Claude Code CLI**: no API key. It
  gets only the explorer's tools: no shell and no files, and your own Claude Code settings and
  MCP servers are not loaded.
- Server tools (`novelty/chat.py`): `overview`, `axes`, `look` (contact sheet), `image_info`,
  `neighbours`, `group_profile`, `clusters`, `targets`, `learned`, `label`, `score_target`, `ingest`,
  `export_target`. Interface tools
  (`novelty/static/chat.js`, the command layer that runs in the browser): `state`, `view`,
  `axes_config`, `filter`, `add_axis`, `search`, `select`, `top`, `capture`, `target`.
- Each message carries a short digest of the interface. `ingest`, `label` and `export_target` wait for
  ✓/✗ in the chat. `■` interrupts, `⟲` starts a new conversation. The conversation survives page
  reloads (the Claude session is resumed). `#id` in replies hovers and clicks through to images.
- `NOVELTY_CHAT_MODEL` (default: the CLI's default model) and `NOVELTY_CHAT_EFFORT` (default
  `medium`). The cost of the conversation so far shows next to `⟲`.

## MCP: Claude Code, Codex and other agents

`novelty mcp` is a stdio MCP server that hands the same tools to any MCP client. It is a thin
bridge: each call goes to a running explorer (`$NOVELTY_URL`, default `http://127.0.0.1:8077`), which
owns the corpus, models and GPU.

```bash
claude mcp add novelty -- ~/novelty/.venv/bin/novelty mcp
```

```toml
# ~/.codex/config.toml
[mcp_servers.novelty]
command = "/home/marc/novelty/.venv/bin/novelty"
args = ["mcp"]
default_tools_approval_mode = "approve"   # codex exec otherwise refuses MCP calls
```

- **Server tools** work with no browser open: everything the chat has (`overview`, `axes`, `look`,
  `image_info`, `neighbours`, `group_profile`, `clusters`, `targets`, `learned`, `label`, `score_target`,
  `ingest`, `export_target`), plus `find` (similar/text/patch search returning ranked ids) and `rank` (top n by
  any axis, default `interest`, with range filters). `clusters` takes `ids` to report which cluster
  each falls in.
- **Interface tools** (`state`, `view`, `filter`, `select`, `capture`, …) drive one explorer page, so
  you can watch an agent work: the page named by `novelty mcp --page <id>` (or `$NOVELTY_PAGE`), else
  the page used most recently in a browser. Every page has an id: `?page=<id>` in its address, or one
  per browser tab. Its calls appear in that page's chat log marked `⇢`. With no page open they return an
  error that says so.
- **HTTP**: `GET /api/health`, `GET /api/tools`, `GET /api/pages`, and `POST /api/tool/<name>?page=<id>`
  with the arguments as the JSON body (`{content: [...], is_error}` back). A named page that is not
  connected gets 8 s to appear before the call fails.
- Over MCP, `ingest`, `label`, `score_target` and `export_target` do not ask for ✓ in the page: the MCP
  client's own permissions are the gate.
- A night's loop, for example: `score_target` the new sweep against a saved target, `look` at the
  best, `group_profile` them, then write the next sweep.

## Interface

Views: `1` grid, `2` map, `3` xy, `4` pcp, `5` tree. A progress strip at the bottom edge shows
every long computation on the server. It fills when the total is known (ingest, novelty, divisive
splits) and shimmers with elapsed time when it isn't (UMAP, t-SNE, linkage).

- **Colour means one thing each**: cyan is images (the selection, image subsets such as lassos,
  landmarks, and the selected image's values); yellow is axes (the sort and colour axes, brushes and
  range expressions); white is hover. Dashed means inverse or negative.
- **Rail**: one histogram per axis. Drag to brush, **alt-drag for an inverse brush** (excludes
  the range), double-click to clear. Clicking a filter chip flips it to inverse; `×` removes it.
  Click a name to sort (again to flip); alt-click colours by it; `·` pins it (pinned axes are the
  pcp axes and the `σ≈` axes). `lin/log/rank` cycles the axis **transform** (log is asinh, so zero and negatives are fine), which applies
  in the rail, xy and pcp. Brushes stay in raw units.
- **ƒ**: `name = expression` adds an axis computed over whole columns:
  - `interest = (1 - boring) * rank(front.dino_norm)`
  - `contrast = z(d(clip, #12)) - z(d(clip, #40))`: closer to #12 than to #40
  - `near = dmin(dino_norm, sel)`: nearest of the current selection (`lm` = positive landmarks)
  - `gate = if(norm.coverage > 0.3 && boring < 0.5, rank(norm.edge), nan)`

  Functions: `d dmin sim rank z norm abs log log1p exp sqrt sign floor pow min max clip if isnan
  fill mean std pct`. Operators: `+ - * / % ^ < > <= >= == != && || !`. Names with spaces go in
  backticks.
- **grid**: virtualised and sorted. Shift-click adds to the selection; arrow keys move.
- **Selection history** (top bar): `‹` / `›` (or `[` / `]`) step back and forward through what you
  were looking at: the filters and the selection within them, restored together. The list beside
  them names each entry, filters first (`0.053 < nov.clip < 0.105 → (4)`, `◌ umap 2d (40) → #938`,
  or `#412` with no filter). A run of shift-clicks is one entry, and clearing the selection makes no
  entry of its own. A new selection after stepping back drops the entries ahead, as a browser does.
  The last 100 are kept across reloads.
- **map**: UMAP, t-SNE or PCA in 2D or 3D, as thumbnails and/or points, with density
  isocontours (`iso`, on by default). In 3D the layout sits in a box, and each of its three far
  walls carries the density of the two axes that span it. Thumbnails have no outline unless you
  choose a colour axis (alt-click a name), which draws a thin bar under each one. **Shift-drag
  lassos a filter** (and clears the selection), alt-shift-drag an inverse one, and cmd-drag
  selects. Drag pans (rotates in 3D); the wheel zooms.
- **Framing** (map and xy): `all` or `a` (or double-click) fits the visible images, `sel` or `.`
  fits the selection.
- Points glide to their new places when the xy axes or transforms change, or when the map's
  space, method or dimension changes, so you can see where density and images move.
- Map and xy draw with WebGL2: every image is an instanced quad sampling a thumbnail **atlas**
  (32px and 128px tiles on 2048² pages, built on the server and cached under `data/cache/atlas`).
  Only pages with on-screen images are loaded, into a small pool of texture layers, and the
  128px tier takes over when thumbnails are large enough. On a Mac, a frame with 2,500 thumbnails
  takes about 5 ms, 100k about 17 ms and 250k about 43 ms. The 2D views sit on Field's dot grid,
  which brightens while you pan, with a thin box around the whole dataset.
  When the browser drops their WebGL contexts (the GPU was reset, or too many are open), they come back
  when it returns them, or with new ones as soon as you use the view.
- **xy**: any two axes, each with its own transform (the tag next to it), with density
  isocontours at 10/30/50/70/90% of points. The full set's contours stay in gray when filtered.
  Points and/or thumbnails; lasso filters and selection as in the map. `⇄` swaps the axes. A
  selected image gets lines to both axes with its values on them; several get their bounding box,
  labelled at its edges.
- **xyz**: pick a third axis in xy's `z` dropdown and it becomes a 3D box. Each axis is
  normalised to its display range, under its own transform. Drag rotates and the wheel zooms. The
  box's far walls carry the density of the two axes spanning each one. The axes are named along
  the box edges that meet at its back corner, with values at both ends. Lasso, select, framing and
  hover work as in 2D; choose `z` again to go back to 2D.
- **pcp**: parallel coordinates over the pinned axes (a default set if none are pinned). Drag on
  an axis to brush (alt for inverse); click an axis to clear it. Drag a label to reorder; click it
  to sort, alt-click to colour, shift-click to unpin; click the transform under it (`lin`, `log`,
  `rank`) to cycle it. Click a line to pick it. Axes honour their transforms. The rail's pin square
  adds or removes a column; the first pin adds to the default columns. Hovering an axis reads off the value under the cursor, hovering a line shows its
  value on every axis, and hovering a name shows what it measures and its range.
- **tree**: a dendrogram you can explore. `metric` takes a distance expression (below) and the
  method is ward / average / complete / single / **divisive** (bisecting 2-medoids, top down) /
  **e-means** (faiss e-means clusters as leaves, Ward above them). Drag the yellow cut line, or
  use k; click a node to zoom into it, double-click or `↑` to go back up, `⌂` for the root. In the
  cluster list below, `⊕` splits, `⊖` merges, `⌕` zooms, `▦` filters (alt: inverse), `◎` takes
  landmarks.
- **image**: drag a box on the image to run a patch search (matches get a yellow box in the grid).
  `≈` finds images similar to the selection, `σ≈` finds near ones on pinned axes, `+`/`−` add
  landmarks (also the `+`/`-` keys). Neighbours are listed per space; `⁼` re-ranks by exact LPIPS.
- **target**: a target is "like these images, within these ranges, leaning to these words". Its
  three ingredients each have a section:
  - **like**: `+ sel` and `− sel` add the selection as positive or negative landmarks (as do `+`/`−`
    in the image tab). Alt-click a landmark flips its sign.
  - **ranges**: brush axes in the rail, then `⇣ filters` copies those brushes. A range can be on any
    column of the corpus: a measure, a recipe field, `score.*`, `learned.*`, `nov.*` or `front.*`. An
    image with no value there (`front.*` in the first batch) counts as 3σ outside. A name struck
    through is not scored: an expression, a search, an inverse brush, another target's score, or an
    axis the corpus has no values for.
  - **text**: type words for CLIP to lean towards; click `+` to make it `−`.

  - **learned**: which score `♥` and `✕` train, its counts and held-out check, and what it learns from.

  `mix` weighs the ingredients, and `learned` when you turn it up, and picks the space. `best` shows the current top matches live, and `rank`
  sorts everything by the target. The description updates as you go; `save` keeps the target and
  `export` writes a package. Rail histograms outline the target's ranges in yellow while the tab
  is open.

### Metric language (tree)

```
dino_norm                                  one space (any of clip dino dino_norm lpips palette stats)
dino_norm + 0.5*clip + 2*|norm.edge|       |axis| = absolute difference of the z-scored axis
max(palette, lpips) * (1 + |cover.left|)
sqrt(dino_norm^2 + clip^2)
```

Each space's pairwise distances are divided by their median so they can be added. Functions:
`min max sqrt log exp abs rank`. Metric trees build a full distance matrix, so they're limited
to 14000 images. The default Ward tree has no limit: above 3000 images it agglomerates e-means
micro-clusters. e-means runs in its own process, because faiss and torch ship conflicting OpenMP
runtimes on macOS.

## Target packages

`export` writes `data/exports/<name>-<time>/` and a zip of it:

- `README.md`: the description ("Just like these 3 images … but sparser on the left and much denser
  on the right … the score rises with lane.count (ρ=+0.65) …"), plus the landmarks with recipes,
  ranges, recipe correlations and best current matches.
- `target.json`: the same, machine-readable, with per-axis corpus statistics.
- Every [learned score](#learned-scores) travels in `target.json` and `vectors.npz`, whether or not the
  target weighs it, with its held-out check. `packs/` has the packs that scoring needs.
- `vectors.npz`: landmark embeddings. `landmarks/` holds thumbnails and `key.json`s; `best/` holds
  the top matches.

An agent scores its own renders against a package offline:

```bash
novelty score path/to/package path/to/tonights/renders
```

or against the live corpus (ingests, then ranks the new images in context):

```bash
curl -s -X POST localhost:8077/api/targets/<id>/score -H 'content-type: application/json' -d '{"paths": ["/abs/archive"], "ingest": true}'
```

Each result has a score, its components, `learned.*` and `score.*` values, and per-range advice ("denser on the right (1.2σ)").
`unscored` names the ranges that were left out.

Ranges on `nov.*` and `front.*` are distances to a reference set, which a package doesn't hold. The live
corpus is one, with `ingest` or without. `novelty score` has none: it leaves those ranges out and names
them on stderr. `novelty find --target path/to/package --against path/to/earlier/renders` scores them.

## Querying a folder from a shell

`novelty find PATH... 'EXPR'` prints the images for which an expression holds, with no server and no
ingest. It is meant for an agent's nightly loop: one call, an answer, a useful exit code.

```bash
novelty find tonight/ 'boring < 0.3 && norm.edge > 0.04' -l
novelty find tonight/ 'boring < 0.3' --target exports/warm-and-busy --top 20 --json
novelty find tonight/ '0.1 < norm.coverage < 0.5' --like ref.jpg --space clip --contact-sheet near.jpg
novelty find tonight/ 'nov.dino_norm > 0.25' --against last-week/ --sort 'front.dino_norm' --explain
novelty find tonight/ 'learned.like > 0.8 && score.aesthetic > 5' --target exports/warm-and-busy
```

- **Expression**: the `ƒ` language above, tested against the browser's evaluator. Three differences:
  `lo < x < hi` is a range; images are named by path, `d(clip, "ref.jpg")`, not by `#id`; and `like`
  and `target` are the scores `--like` and `--target` give. `rank`, `z`, `norm`, `mean`, `std` and
  `pct` work over all the images on the command line. `novelty find --axes PATH` lists every name.
- **Packs**: every pack installed in the data directory works here: `score.<name>`, and an embedding
  pack's space in `d()`, `--space`, `nov.` and `front.`. A pack runs after the built-in models.
- **Learned scores**: `learned.<name>` comes from the package `--target` names, as it was when the package
  was exported; export again after marking more. Naming a package doesn't rank by it if you give `--sort`.
- **A target's packs**: a package is scored with the very versions it was made with, installed or shipped.
  If one is missing, the query stops and says which to add. It never runs the package's own copy.
- **Exit status**: 0 something matched, 1 nothing did, 2 an error. An unreadable image (one a sweep
  is still writing, say) is reported on stderr and skipped; it is an error only if none could be read.
- **Order**: path order, or best first with `--like`, `--target` or `--sort`. `--top N` keeps the first N.
- **Output**: path, score and values, tab-separated; `-l`, `-c`, `--json`, `--jsonl`; `--show GLOB` adds
  axes; `--explain` reports every image term by term, and what each stage cost on stderr.
- **Reference set**: `nov.*` and `front.*` are distances to `--against` (folders or archives, a data
  directory, or an explorer's URL), else to the explorer at `$NOVELTY_URL` or `:8077`; with neither,
  the query stops and says so. They count only reference images, never the queried images themselves,
  so they match the explorer's `nov.*` when the folder *is* the reference. `front` is the distance
  to the nearest. An explorer has to be new enough to have `POST /api/reference`. A target's ranges on
  `nov.*` and `front.*` use the same set; with none, the target is scored without them and stderr says so.

**How it works.** A term that isn't measured yet is *unknown*, and `false && unknown` is false. So the
query is evaluated, the cheapest stage some image still depends on is run for just those images, and
it is evaluated again: recipe fields, then the handcrafted measures, then palette, LPIPS, CLIP and
DINOv2, then packs. A term under `rank()` or another whole-column function has to be measured for every image.

**The cache** is `cache/find.sqlite` in the data directory (`--no-cache` ignores it; deleting it is
safe). Entries are keyed by the image's sha1, the space, and that space's version: its model name plus
a digest of the functions that compute it, listed in `findcache.CODE`; a pack's version is the key in
[Packs](#packs). Changing `NOVELTY_DINO` measures
only `dino` and `dino_norm` again. A query answered from the cache doesn't load torch.

Tests: `.venv/bin/python -m unittest discover -s tests` (CPU, no downloads, about 30 s).

## Heavy lifting elsewhere

`./start-background.sh` starts (or restarts) the explorer on :8077 and a feature worker on :8765,
detached and bound to localhost; logs go to `logs/`. On a0 it lives in `~/novelty`, with the
`psw/history_screenshots/four-window` corpus ingested. From the Mac:

```bash
ssh -f -N -L 8078:127.0.0.1:8077 -L 8765:127.0.0.1:8765 marc@a0
```

Then http://127.0.0.1:8078 is a0's explorer.

To send only the feature computation to a GPU box, run `novelty worker --port 8765` there and start the explorer with
`NOVELTY_WORKER=http://host:8765`. Batches of 256² images go over the wire and features come back
bit-identical to local computation. `NOVELTY_DINO=vit_base_patch14_dinov2.lvd142m` and
`NOVELTY_CLIP=ViT-L-14:laion2b_s32b_b82k` switch to larger models (set them for the worker
too). `NOVELTY_SPACES` limits which spaces are computed.
