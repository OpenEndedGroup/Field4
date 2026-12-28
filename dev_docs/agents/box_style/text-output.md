---
id: text-output
checks: [html-table, fixed-format]
see: [draw-with-flines]
---
# Put words, tables and code in `markdown`

`markdown(…)` uses Field's fonts and colours, escapes code, and opens its panel. Hand-built HTML does
none of that and buries the content in tags.

```kotlin
val tempo = 122.0
markdown("summary", """
| reading | value |
|---|---|
| tempo | ${tempo.f1} |
| voices | 4 |
""")
```
Not:
```kotlin
// avoid
display("summary", "<table><tr><td style='color:#ccc'>tempo</td><td>" + "%.1f".format(tempo) + "</td></tr></table>")
```

- **Numbers:** `x.f1`, `x.f2` for fixed decimals.
- **Quick looks:** `print(x.h)` shows Field's readable view of almost anything beside the code.
- **Code listings:** a fenced `~~~kotlin` block inside the Markdown.
- **Side by side:** `:::row`, then columns separated by `---`, then `:::end`.
- **Legends in a `three { }` scene:** `markdown("…", corner = "top-right")` inside the scene.

`println` output stays in the editor and never reaches the canvas. Use `markdown` or `display` for
anything the box should show.

**Exceptions.** Use `display` with HTML for something interactive or an embed. A table that must be HTML
says `idiom-ok: html-table` in a comment.

**Docs:** [displaying into a panel](../../../public/docs/box_output.md#displaying-into-a-panel) ·
[Markdown for captions and tables](../../../public/docs/visualizers.md#markdown-for-captions-and-tables)
