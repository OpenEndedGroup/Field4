# A Terminal in a Box

`terminal()` puts a real terminal in a box's output area: your shell, or any program, running on a
pseudo-terminal, so colour, cursor movement, full-screen programs like `top` and `vim`, and
++ctrl+c++ all behave as they do in a terminal window. Click in it and type.

The simplest box starts your login shell in the document's directory:

```diffstatic {data-lang=kotlin}
terminal()
```

Closing the panel or reloading the page leaves the process running. Open the panel again to see
its output, or use **Kill** in the header to end it.

## Running a program

Pass `command` to run something other than your shell. The first word is found on your `PATH` and
in the usual install places (`~/.local/bin`, `/opt/homebrew/bin`, `/usr/local/bin`), so it works
in a Field started from the Dock as well. Give each terminal its own channel name and a box can
show several. Try the [`btop` system monitor](https://github.com/aristocratos/btop) below.
Install it with `brew install btop`, or pass `["top"]` to use `top`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/terminal/btop.png" capture="box" wait="4" padding="16" timeout="180" embed=true name="terminal-btop" w="560" h="200" alt="A Field box with an open output panel titled 'btop' holding a terminal running btop: boxed panes of per-core CPU graphs, memory and disk use, network traffic, and a table of processes sorted by CPU use."}
terminal("btop", command = ["btop"], height = 600)
```

A second call with another channel name gives the box a second terminal:

```diffstatic {data-lang=kotlin}
terminal("logs", command = ["tail", "-f", "/var/log/system.log"])
```

A single command line runs through your shell, with its pipes and globs:

```diffstatic_runner {data-lang=kotlin screenshot="assets/terminal/command_line.png" capture="box" wait="4" padding="16" timeout="180" embed=true name="terminal-command-line" w="560" h="200" alt="A Field box with an open output panel titled 'disk' holding a black terminal. It shows the output of df -h piped through head: a header row (Filesystem, Size, Used, Avail, Capacity, inode counts, Mounted on) and four volumes, then the line '[process exited with code 0]'. The header reads 'exited 0'."}
terminal("disk", "df -h | head -5", height = 200)
```

`directory` sets where it starts; without it, that is the document's directory, or your home if
the document has none yet. `width` and `height` are the panel's size in pixels.

## Pictures in the terminal

Programs can print images as well as text. The terminal understands the
[kitty graphics protocol](https://sw.kovidgoyal.net/kitty/graphics-protocol/), sixel, and iTerm's
inline images. File managers such as [`yazi`](https://yazi-rs.github.io) preview the picture you
have selected, and [`timg`](https://github.com/hzeller/timg) (`brew install timg`) prints one from
the command line:

```diffstatic {data-lang=kotlin}
terminal("photo", "timg -pk ~/Desktop/photo.png")
```

You can also print a PNG yourself, without installing a picture viewer. For this example,
we send the file as base64 text between the kitty protocol’s opening and closing escape sequences:

```diffstatic_runner {data-lang=kotlin screenshot="assets/terminal/kitty_image.png" capture="box" wait="4" padding="16" timeout="180" embed=true name="terminal-kitty-image" w="560" h="200" alt="A Field box with an open output panel titled 'picture' holding a black terminal. A rendered picture of a green toy car on a red cloth is printed at the top left, with the line '[process exited with code 0]' below it. The header reads 'exited 0'."}
import java.io.File

val picture = File("public/docs/assets/fabricate-toy-car-donmccurdy-reference-close.png").absolutePath
terminal("picture", """printf '\033_Ga=T,f=100,c=60;%s\033\\\n' "$(base64 < '$picture')"""", height = 380)
```

`c=60` scales the picture to 60 columns wide; leave it out to show it at its own size.

Pictures have to arrive in the output itself. A program that sends only a file's path, as some do
when they believe they are in kitty, shows nothing, and kitty's animations are not supported.

## Typing into it from code

`terminal()` returns a [`FieldTerminal`](reference/visualization.md#terminaloutput-kt-fieldterminal). Its `send(line)` types a line and a return, and
`write(text)` types text as it is:

```diffstatic {data-lang=kotlin}
val t = terminal()
t.send("cd ~/Desktop && ls -la")
```

You can call `send` straight away. A shell ignores anything typed before it is ready, so Field
holds what you send until the program has printed something and gone quiet, then types it.

## Waiting for a program

Four functions wait instead of returning immediately. They suspend, so call them inside `go { }`:

- `awaitOutput(pattern)` waits until the terminal's output contains text matching `pattern` (a
  `Regex` or a plain string), and returns the match. Colour codes are removed first, so match the
  text you see. Each search starts where the last match ended, so output that arrived before you
  called it still counts, and the same prompt is not matched twice.
- `sendAndAwait(line, pattern)` sends a line and waits for `pattern` in the reply. It ignores the
  copy of your line that the terminal echoes back.
- `awaitExit()` waits for the process to end and returns its exit code.
- `awaitReady()` waits until the program has printed something and gone quiet, such as a shell
  showing its prompt.

This box drives a Python session, waiting for its prompt and then for the answer to a sum:

```diffstatic_runner {data-lang=kotlin screenshot="assets/terminal/python_session.png" capture="box" wait="6" padding="16" timeout="180" embed=true name="terminal-python-session" w="560" h="200" alt="A Field box with an open output panel titled 'py' holding a black terminal. Its header reads python3, the directory and 'running'. In the terminal, Python's prompt shows '6 * 7' typed at it, then 42 on the next line, then a fresh prompt."}
go {
    val py = terminal("py", command = ["python3", "-q"], height = 110)
    py.awaitOutput(">>> ")
    val answer = py.sendAndAwait("6 * 7", Regex("""\d+"""))
    print("the answer is ${answer.value}")
}
```

`awaitExit` turns a build into a step you can act on:

```diffstatic {data-lang=kotlin}
go {
    val code = terminal("build", "./gradlew build").awaitExit()
    print(if (code == 0) "built" else "failed with $code")
}
```

Each of them throws if the process exits before what it is waiting for happens, and each takes a
`timeoutMs`. For `awaitOutput` and `sendAndAwait` it defaults to 30 seconds; `awaitExit` waits as
long as it takes unless you give one.

## Running the box again

Running the box again ends the terminal it showed on that channel and starts a fresh one. To keep
a running one instead, such as a long build or a server, pass `keep = true`, and the box shows the
same terminal again:

```diffstatic {data-lang=kotlin}
terminal("server", "python3 -m http.server 8000", keep = true)
```

`running` and `exitCode` tell you where a terminal is, and `kill()` ends it and everything it
started.

!!! note
    At most sixteen terminals run at once across Field, including any that Field's own pages have
    opened. A seventeenth `terminal()` throws; kill one first.

Look up the arguments to `terminal()` and the methods on `FieldTerminal` in
[terminalOutput.kt](reference/visualization.md#terminaloutput-kt).
[Box Output](box_output.md) covers channels, and [Output Panel Sizing](output_panel_sizing.md)
explains how the terminal panel gets its size.
