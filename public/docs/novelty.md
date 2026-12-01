# Novelty: finding new images in a night's renders

A night of [keyframe sweeps](keyframe_autosweep.md) leaves a few thousand stills on disk. Most look
like something you have seen before, and some are blank, noise or stripes. novelty is the explorer
for the morning after. It ingests the sweep archives, measures and embeds every image, and lays the
collection out so that the new and not boring ones stand out. From the images you pick, it builds a
*target* that the next night's sweep can aim at.

novelty is an optional package. It runs as its own server, with its own Python, Torch and models,
on this machine or on a GPU box. A box shows it in its output area, and the AI4 chat in that
document gets novelty's tools, so you can ask the agent for things and watch the explorer move.

## Show it in a box

With novelty running (see [Installing](#installing) below), this box shows the explorer in an
output area called `novelty`:

```diffstatic {data-lang=kotlin}
novelty()
```

It looks for the server at `$NOVELTY_URL`, else `http://127.0.0.1:8077`. To use a GPU box,
pass the address of your tunnel, and choose the view to start on:

```diffstatic {data-lang=kotlin}
novelty("http://127.0.0.1:8078", view = "map", width = 1200, height = 720)
```

The embedded explorer has the same views as the full one: `grid`, `map` (UMAP, t-SNE or PCA, in
2D or 3D, with density contours), `xy` (any two or three measures), `pcp` (parallel coordinates)
and `tree` (a dendrogram you can cut). Its top bar keeps the views, the embedding space and the
selection history. `◧` folds away the axis rail and `◨` the image, target and chat side; a narrow
panel starts with them folded. Click into the explorer to use its keys (`1`–`5` for the views, `a`
to frame everything, `[` and `]` through the selection history). Press ++escape++ twice to give
the keyboard back to Field.

Cyan means images: the selection, landmarks and subsets. Yellow means axes: the sort and colour
axes, brushes and ranges.

## Ask AI4

Open the box's AI chat with ++cmd+4++. The chat now has novelty's tools, named `novelty_rank`,
`novelty_view`, `novelty_look`, `novelty_capture` and so on, and they act on the explorer in
*this* box. Try:

> Show me the ten most novel images that aren't boring, then put them on the map and tell me what
> they have in common.

The agent sorts and filters the explorer, switches views and selects images while you watch.
`novelty_look` sends it a contact sheet of the images it asks about, and `novelty_capture` a
picture of the view on screen, so it can say what it sees. Other requests to try:

> Which cluster in the tree view is the darkest, and is it boring or just dark?

> Make a target from the three you selected, but sparser on the left. Save it and export it.

Tools that only read the corpus (`novelty_rank`, `novelty_find`, `novelty_neighbours`,
`novelty_group_profile`, ...) run on the server. Tools that move the interface (`novelty_view`,
`novelty_filter`, `novelty_select`, `novelty_capture`, ...) run in the box's page, and fail with a
message saying so when the box is not showing it. The tools belong to this document and go away
when the box stops registering them. Re-run the box after updating novelty to pick up new ones.

## From code

`novelty()` returns the explorer, and `call` sends a tool call to its page the way AI4 would.
The answer comes back off the runloop with the tool's text and its pictures:

```diffstatic {data-lang=kotlin}
val n = novelty()
go {
    val best = n.call("rank", "n" to 8).await()
    println(best.text)
    n.call("view", "view" to "map", "frame" to "selection").await()
}
```

`n.page` is the live page, for `evaluate` and the rest of [what a page in a box can do](web.md).
Two explorers in one document need different tool prefixes, such as
`novelty(tools = "night2")`; `tools = null` shows the explorer and registers no tools.

## Ingesting a night

Point novelty at a sweep archive, the folder with `sweep.json` and `renders/*/manifest.json`. A
folder of archives works too. Each render's still is attached to its `key.json` and manifest, so
its lanes, parent weights, anchor, pole and gain become measures you can sort and plot by. A plain
folder of images works as well.

Ask the agent to ingest a path, or call it yourself:

```diffstatic {data-lang=kotlin}
novelty().call("ingest", "path" to "/data/sweeps/2026-11-30")
```

From a shell, `novelty ingest <path>` does the same without the server. The full explorer, at the
server's own address in a browser, also has an ingest field that can rescan a path every 30 seconds
while a sweep runs.

Every image is measured for levels, contrast and colour, for structure on a levels-normalised copy
(edge density, spectral slope, coverage, symmetry, clumpiness and more), and for the same by
thirds of the frame. Three gates score it as blank, noise-like or stripes. It is embedded in six
spaces: CLIP, DINOv2, DINOv2 on the normalised grayscale image, an LPIPS sketch, a colour
histogram, and the measures themselves. `nov.<space>` is the distance to its five nearest
neighbours, and `front.<space>` the distance to the nearest image from an earlier batch: did this
image break new ground when its night arrived? `interest`, the default sort, is
`(1 - boring) * rank(nov.dino_norm)`.

## Targets for the next night

A target says "like these images, within these ranges, leaning to these words". Its landmarks are
images you pick, with negative ones to stay away from. Its ranges come from brushes on measures,
and its words are CLIP text. Save it, and `export` writes a package: the landmark embeddings, the
ranges, the text and a generated description. A sweep can score its renders against that package
with no server running:

```diffstatic {data-lang=bash}
optional/novelty/.venv/bin/novelty score target.zip renders/ --json
```

## Installing

Select **novelty image-corpus explorer** in first-run setup and approve **BUILD**, or run:

```diffstatic {data-lang=bash}
./gradlew prepareNovelty
```

That creates a separate `uv` environment in `optional/novelty` (Torch, OpenCLIP, DINOv2, LPIPS,
faiss; several GB), and proves it with a CPU ingest of a synthetic sweep. Model weights download
the first time you ingest a real corpus. The normal Field build never touches it.

Start the server and its feature worker, detached, with:

```diffstatic {data-lang=bash}
optional/novelty/start-background.sh
```

It answers on `http://127.0.0.1:8077` (`NOVELTY_PORT` changes that) and writes its logs to
`optional/novelty/logs`. The corpus lives in `~/.field4/novelty`; set `NOVELTY_DATA` to keep it
elsewhere.

!!! note "Chat inside the explorer"
    The explorer's own chat tab runs Claude through the Claude Agent SDK on your logged-in Claude
    Code CLI, with no API key. It needs `claude` installed and logged in on the machine running the
    server. The AI4 tools above need none of that: AI4 talks to the server directly.

### On a GPU box

Ingest is much faster on a GPU. Put novelty on the GPU machine, start it there, and reach it
through an SSH tunnel. On the GPU box:

```diffstatic {data-lang=bash}
cd Field4/optional/novelty
uv sync --frozen --python 3.12
./start-background.sh
```

On your machine:

```diffstatic {data-lang=bash}
ssh -f -N -L 8078:127.0.0.1:8077 you@gpu-box
```

Then `novelty("http://127.0.0.1:8078")` in a box, or set `NOVELTY_URL` to it before starting Field.
The server binds to localhost only; the tunnel is how you reach it.

## Other agents

`novelty mcp` hands the same tools to any MCP client, including Claude Code, Codex, and
[Field's own MCP client](aiFeatures.md#tools-from-an-mcp-server). It forwards each call to a
running server. Without `--page` its interface tools drive whichever explorer page was used last.
With `--page field-<box uid>` they drive that box's page:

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

A box's own `novelty()` tools are usually the better choice inside Field: they need no
configuration, belong to the document, and always reach the page in that box.

### The server's API

Everything above goes through a small HTTP API, which a script can use as well:

| | |
|---|---|
| `GET /api/health` | `ok`, image count, compute device, open pages |
| `GET /api/tools` | every tool: name, description, JSON Schema, and kind: `server` (runs on the server), `ui` (runs in a page) or `headless` (server-only search and ranking) |
| `POST /api/tool/<name>?page=<id>` | one call; the body is the arguments as JSON, the answer `{content: [...], is_error}` with text and image blocks |
| `GET /api/pages` | the explorer pages connected now, most recently used first |

A page takes its id from `?page=` in its address. `novelty()` uses `field-<box uid>`. Each browser
tab of the full explorer gets an id of its own. Interface tools sent without `page` go to the page
used most recently. `?embed=1` gives the slim layout; `view=`, `side=` and `rail=0` choose what it
opens on.

## See also

- [Sweeping saved keyframes overnight](keyframe_autosweep.md): what makes the archives novelty reads.
- [Let AI4 drive a live webpage](ai4_live_iframe.md): generic tools for any page in a box.
- [novelty's README](https://github.com/OpenEndedGroup/Field4/blob/main/optional/novelty/README.md):
  every measure, the expression and metric languages, the tree methods, and the interface in full.
