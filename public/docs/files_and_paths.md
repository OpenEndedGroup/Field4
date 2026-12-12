# File management

A Field document is a folder that you can copy, move into a project, or send to somebody else.
If your code reads a file, you'll probably want that file to travel with it. Put it in the document
and give Field its name; Field looks there first, then in the document's workspace projects and
any other directories you have registered. A machine-specific path such as
`File("/Users/you/Desktop/scan.ply")` would need changing when the document moves.

## Reading a file by name

Put the file in the document's `files/` folder and read it by name:

```diffstatic {data-lang=kotlin}
val rows = "data.csv".file.readLines()
```

`"data.csv".file` is a `java.io.File`. Two more extensions run the same resolution and hand back a
different type:

<div data-code-lang="kotlin" markdown>

| Spelling | You get | Reach for it when |
| --- | --- | --- |
| `"data.csv".file` | `java.io.File` | Ordinary reads and writes. |
| `"data.csv".path` | `java.nio.file.Path` | Calling `Files` or another NIO API. |
| `"data.csv".absolutePath` | `String`, absolute and normalised | Passing a filename to a subprocess. |

</div>

There is a spelled-out form too, for when the name is in a variable rather than a literal:

```diffstatic {data-lang=kotlin}
val a = files.file("data.csv") // `files` is the current session's file manager
val b = fileManager.file(name) // `fileManager` is the same object under a longer name
val c = files.path("data.csv")
```

## Where a plain name is looked for

Field searches these locations in order and uses the first file it finds:

1. `files/` inside the document folder;
2. `files/` inside each workspace project the document belongs to, which lives at
   `_projects/<project>/files/` in the workspace;
3. directories registered with `FileManager.add(name, directory, search = true)`, in registration order;
4. an exact filename registered with `FileManager.addFile(name, target)`.

If none has it, you still get a path back: the one the name *would* have inside the document's
`files/`. That is what makes writing a new file work.

```diffstatic {data-lang=kotlin}
// Resolves to <document>/files/out/frame-0001.png whether or not anything is there yet.
// Intermediate directories are yours to create.
val out = "out/frame-0001.png".file
out.parentFile.mkdirs()
out.writeBytes(png)
```

Field caches a path once the file exists. If you look up a plain name before creating the file,
Field searches the roots again on the next lookup.

## Naming the root yourself

Start a path with `%document` or `%project` to go straight to that root.

```diffstatic {data-lang=kotlin}
val mine = "%document/data.csv".file // this document's files/ only, skipping the projects
val shared = "%project/palette.json".file // the project files/ only, skipping the document
val dir = "%document".path // the files/ directory itself
```

If the document belongs to one project, `%project` uses that project's `files/` folder. With
several projects, the file has to exist in a project so Field can resolve it. With no project,
or several projects and no matching file, resolution throws.

In a writable document, asking for `%document/...` or reading `files.documentFilesDirectory`
creates the document's `files/` directory if it is missing. In a read-only document, these lookups
return the path without creating the directory. Existing files can still be read.

Field also registers `%docs` when the loaded installation contains `public/docs/`. This points
to the bundled documentation, not to the current document or working directory. For example,
the [Loris study](loris.md) uses its included recording directly:

```diffstatic {data-lang=kotlin}
val source = "%docs/assets/subharmonic_sound/notld-barbara-source.wav".path
```

No files are copied into the document. Like other named directories, `%docs` can be replaced
with `FileManager.add("docs", anotherDirectory)`; an installation without bundled docs does not
register it.

## Roots of your own

Give a directory outside the document a name, then ask for files in it with `%name/`:

```diffstatic {data-lang=kotlin}
FileManager["textures"] = "~/Pictures/field-textures"

val brick = "%textures/brick.png".file
```

Registration is process-global rather than per-document, so every open document sees `%textures`,
and registering the same name again replaces it without saying so. The directory has to exist
already unless you ask for it:

```diffstatic {data-lang=kotlin}
FileManager.add("renders", "~/Desktop/field-renders", create = true)
FileManager["renders"] // the absolute Path stored, or null
FileManager.remove("renders") // unregisters; nothing on disk is touched
```

A name has to look like an identifier: letters, digits, `_` and `-`, not starting with a digit. A
leading `%` or `$` is stripped for you. `document` and `project` are reserved, since the resolver
owns them.

## Fallback files

Register an individual file when its friendly name differs from its installed location:

```diffstatic {data-lang=kotlin}
FileManager.addFile("my-helper", executablePath) // Path, File, or String
val helper = "my-helper".file
FileManager.removeFile("my-helper") // unregisters without deleting anything
```

Like named roots, these registrations are shared by every open document. A copy of the file in the
document, a project or a search directory still wins. Registering a name again replaces its target.

The name is an exact filename, including any extension, not a path or a glob. The target does not
have to exist yet: until it does, the name resolves as if it were not registered. Globs and
`%document/` or `%project/` paths ignore these registrations.

Field registers one of these itself, `field-slug`, pointing into the checkout it was started from.
Build it once with `bash native/field-slug/build.sh`
([build.sh](https://github.com/OpenEndedGroup/Field4/blob/main/native/field-slug/build.sh)) and `"field-slug".file` works from any
document.

## Globs

A spec containing `*`, `?`, `[` or `{` is matched by walking each search root recursively and taking
the first match in sorted path order:

```diffstatic {data-lang=kotlin}
val anyScan = "**/*.ply".file // first .ply under the document, then under the projects
val inFolder = "scans/*.ply".file
```

Sorting makes the choice repeatable, though a glob is a poor way to name one specific file. If a
glob matches nothing, resolution throws: Field cannot turn a pattern into a destination for a new
file. Use a plain name when you want to create one.

## Paths that skip all of this

Absolute paths, and paths starting `~/`, are expanded and normalised and otherwise passed straight
through:

```diffstatic {data-lang=kotlin}
val big = "~/Datasets/city.laz".file
```

Use an explicit path for a file that lives outside the document, such as a dataset too large to
copy in. Someone opening the document on another machine will need to provide that file and adjust
the path. If you refer to the same external directory more than once, give it a name as a root.

## Completing a path as you type

Press ++ctrl+space++ inside a string that already looks like a path and the completion panel lists
files instead of Kotlin. "Looks like a path" means one of the spellings above: absolute,
`"~/…"`, `"%name/…"` (or just `"%"`, which lists the names), or a relative path such as
`"scans/…"` whose folder exists in the document's `files/`. Picking a folder goes straight on to
what is inside it, so you can walk down a path one segment at a time. A string that
looks like nothing in particular, such as `"<div>"` or `"https://…"`, gets ordinary completion.

Some parameters say more about what they want. `Rhino3dm.load("…")` lists folders and `.3dm`
files, and starts from the document's `files/` even before you have typed a `/`, because its
`path` parameter is declared like this:

```diffstatic {data-lang=kotlin}
fun load(@CompletesPath("*.3dm") path: String, ...): RhinoModel
```

`@CompletesPath` takes the same `mask` a [file chooser](visualizers.md#choosing-a-file) does, a `root` for relative
paths (a FileManager spec; blank is the document's `files/`), and `chooseDirectory`.

Field's other file loaders are declared the same way, so each lists only what it can read:
`imgFromFile` images, `meshFromAnyFile` meshes, `npy` and `npz` NumPy arrays, `Bvh.read` motion
capture, `typefaceFromFile` fonts, `GltfSupport.loadGltfBasic` glTF, `dirt` and
`MegaTextureSpec.folder` folders. They also open what completion offers: a relative name that is not
a file in Field's working directory resolves the way `"name".file` does, in the document's `files/`,
its projects and `%name/` roots. Absolute and `~/` paths, and relative paths that worked before, open
as they always did.

The same panel completes strings that are not files. Once a box has run
`val model = Rhino3dm.load("house.3dm")`, typing `model.layer("` or `model.on("` offers the full
path of every layer in that model, narrowed as you type, so `"wal"` finds `"Building::Walls"`.
`layer`'s parameter names an object that computes the strings, asked again each time the panel
opens:

```diffstatic {data-lang=kotlin}
object RhinoLayerPaths : StringCompletions {
    override fun candidates(context: StringCompletionContext) =
        (context.receiver as? RhinoModel)?.layers?.map { it.path }.orEmpty()
}

fun layer(@CompletesWith(RhinoLayerPaths::class) name: String): RhinoLayer
```

`context.receiver` is the value `model` currently holds. Completion uses values the box
already holds, so `Rhino3dm.load("house.3dm").layer("` has no receiver yet. The same goes for a
`val` you have typed but haven't run, or a local inside a function. `context` also tells the
provider which box you're editing and what you've typed so far.

Index access completes the same way. `FileManager["` offers the names registered so far, and with
`val tools = PaintToolbox()`, both `tools["` and `tools.brush("` offer the tools it holds. For
`shelf.stock["pe`, Field checks for an annotation on `stock` first, then on the key parameter
of its `operator fun get` or `set`. In this box the inventory at the top supplies both the names
and the quantities:

```diffstatic {data-lang=kotlin}
class Shelf {
    @CompletesWith(Fruit::class)
    val stock = mutableMapOf("peach" to 6, "pear" to 2, "plum" to 4)
}

object Fruit : StringCompletions {
    override fun candidates(context: StringCompletionContext): List<String> =
        (context.receiver as? Map<*, *>)?.keys?.filterIsInstance<String>().orEmpty()

    override fun details(context: StringCompletionContext, candidate: String): StringCompletionDetails {
        val count = (context.receiver as? Map<*, *>)?.get(candidate) as? Int ?: return StringCompletionDetails()
        return StringCompletionDetails(
            comment = "$count in stock",
            documentation = "Quantity recorded in this shelf's inventory.",
            previewHtml = count.h,
        )
    }
}

val shelf = Shelf()
```

Run the box, then type `shelf.stock["pe` to see `peach` and `pear`. Try editing the peach count
or adding another fruit to `stock`, then rerun and open completion again. Field asks the
[`StringCompletions`](reference/workspace.md#stringliteralcompletion-kt-stringcompletions) provider for
[`candidates`](reference/workspace.md#stringliteralcompletion-kt--stringcompletions--candidates)
each time. Its optional
[`details`](reference/workspace.md#stringliteralcompletion-kt--stringcompletions--details)
method supplies the `comment`, `documentation`, and `previewHtml` in the popup.
Use `.h` to render a value with Field's visualizer. The
[keyframe lane popup](keyframer_examples.md#recall-a-saved-look-or-edit-it-over-a-base) uses all
three to show a lane's note and stored value.

Field follows `shelf.stock` by
reading the property's stored value, never by calling a getter, so a property computed by a getter
still finds its annotation but hands the provider no receiver. Field finds these annotations by
reflection on compiled code: on functions in Field itself, in your `src/personal` layer, and on the
members of a box's class once a variable holds one. It does not see a top-level function declared
in a box.

A few names in the document complete too. `named("` offers the boxes in the document,
`display("` and `displayOpen("` the output channels this box and its neighbours already use, and
`fromContextWithNameOrNull<Renderer>("` the variables of this box's parents, nearest first.
`notation.named("` offers the labels in the drawing layer. The first three providers are public
(`BoxNames`, `OutputChannels`, `ContextVariableNames`), so a function of your own that takes a box
name can declare `@CompletesWith(BoxNames::class)`.

## When resolution fails

<div class="field-reference" data-code-lang="kotlin" markdown>

| Spec | What happens |
| --- | --- |
| a blank name | Resolution throws because there is no filename to resolve. Supply a relative name or an explicit root path. |
| `"**/*.ply"` matching nothing | Throws and lists the searched roots. Check the pattern or use a plain filename when creating a new file. |
| `"%textures/x.png"` with nothing registered as `textures` | Throws because the root is unknown. Register `textures` with `FileManager.add` before resolving the path. |
| `"%project/x.csv"` in a document in no project | Throws because no project can supply the root. Add the document to a project or choose `%document`. |
| `"%project/x.csv"` in a document in two projects, file in neither | Throws because the intended project is ambiguous. Use a registered root to select the destination explicitly. |
| `"%document/../../elsewhere"` | Throws because the path escapes the named root. Register the external directory as its own root instead. |
| any of the above from a plain unit test or a bare thread | Throws because there is no live session to resolve against. Resolve in an active box and pass the resulting absolute path to the worker. |

</div>

The resolver answers "where is `data.csv`" for a particular open document, so it only works inside
a running box.

## Where did that path actually go

Every lookup is appended to the session root's `fileManagerAccessHistory` property: the request, the
resolved path, which root answered it, whether the file existed, and which box asked. Read it when a
name resolved somewhere you did not expect.

It holds the most recent `FileManager.maxAccessHistoryEntries` lookups, 1024 by default, and is
emptied when the session's file manager is first created, so it is a recent-activity log rather than
a complete one.

---

Full signatures and the rest of the API are in
[FileManager.kt in the Data reference](reference/data.md#filemanager-kt).

## See also

For the stored metadata, sidecars and history, see
[What a document is on disk](document_on_disk.md).
