# Map of the docs

Pick a page and see what it links to, from other pages to [agent transcripts](agent_transcripts.md)
and the source files its examples call. The map lays itself out as you watch. Linked pages settle
near each other, and files cluster by directory. Choose **flat (2D)** to see the connections in
a plane.

Drag to turn the map, right-drag to pan and scroll to zoom. Click a node to list what it links to
and what links to it. The node draws its neighbours closer as you select it. Double-click to
centre it in the view, or follow its title to open the page or the file's section of the
[reference](reference/index.md). Switch on **cites file**, **calls (fences)**
or **mentions (prose)** and the source files move in beside the pages that use them. Switch on
**similar meaning** and each page is joined to the pages whose prose reads most like its own,
whether or not either links the other. A selected page lists them under *Similar in meaning*. The
map icon at the right of every page's title opens the map at that page.

<iframe
  src="assets/docs_map/graph.html"
  title="Map of the docs"
  class="docs-map-frame"
  loading="lazy">
</iframe>

<a id="docs-map-window" href="assets/docs_map/graph.html" target="_blank">Open the map in its own window</a>

<script>
// A page's map icon opens this one with ?node=<that page>; the map above
// reads it from here, and the full-window map gets it too.
(() => { const a = document.getElementById("docs-map-window"); if (a && location.search) a.href = a.getAttribute("href") + location.search; })();
</script>

The map is rebuilt with the site, so it always matches the pages you are reading.

## Where to go next

- [What's already in the box](reference/index.md) lists the library by area, with the
  documentation that sits beside each source file.
- [The agent transcript gallery](agent_transcripts.md) opens the documents the transcripts build.
- [What's new](changelog.md) lists the pages added most recently.

## See also

For a guide to what you can do in each part of Field, start with [Where to Go Next](staging.md).
