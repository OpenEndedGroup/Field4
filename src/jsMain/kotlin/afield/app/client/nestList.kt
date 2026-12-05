package afield.app.client

import afield.app.protocol.Handled
import afield.app.protocol.Message
import afield.app.protocol.NestListRequest
import afield.app.protocol.NestListResponse
import afield.app.protocol.NestListRow
import afield.app.protocol.payload
import afield.app.protocol.sendWithReply
import kotlinx.browser.document
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import org.w3c.dom.HTMLElement
import kotlin.js.Date

/*
 * The nest panel's list view: the boxes nested in a box shown as rows — name, last modified, size,
 * properties — the way a Finder window lists a folder, instead of laid out on the nest's own canvas.
 * A toggle in the panel's corner switches between the two; the canvas stays in the DOM (hidden), so
 * the boxes, their connections and their outputs are untouched by the switch.
 *
 * Click a row to select that box, double-click to go back to the canvas and edit it. Column headers
 * sort. The rows come from the server (`nest-list-request`, afield/app/server/nestList.kt), which is
 * where the sidecar files that date a box live.
 */

private const val LIST_CLASS = "nested-list"
private const val TOGGLE_CLASS = "nested-view-toggle"

private enum class NestSort { NAME, MODIFIED, SIZE, PROPERTIES }

/** Adds the canvas/list toggle to a nest's root, once, and restores list mode if the nest was in it. */
internal fun installNestListToggle(nest: HTMLElement, nestedRoot: HTMLElement) {
    if (nestedRoot.querySelector(":scope > .$TOGGLE_CLASS") == null) {
        val toggle = document.createElement("button") as HTMLElement
        toggle.classList.add(TOGGLE_CLASS)
        toggle.setAttribute("type", "button")
        toggle.style.cssText = "position:absolute;top:4px;right:6px;z-index:5;font-size:10px;line-height:1;" +
            "padding:2px 5px;border:1px solid rgba(128,128,128,0.45);border-radius:4px;" +
            "background:rgba(128,128,128,0.15);color:inherit;cursor:pointer;opacity:0.75"
        toggle.addEventListener("mousedown", { it.stopPropagation() })
        toggle.addEventListener("click", { event ->
            event.stopPropagation()
            setNestListMode(nest, nestedRoot, nest.asDynamic().nestListMode != true)
        })
        nestedRoot.appendChild(toggle)
    }
    setNestListMode(nest, nestedRoot, nest.asDynamic().nestListMode == true)
}

/** Refreshes the list if this nest is showing it (its nested set or a box in it changed). */
internal fun refreshNestListIfShown(nest: HTMLElement) {
    if (nest.asDynamic().nestListMode != true) return
    val nestedRoot = nest.querySelector(".nested-root") as? HTMLElement ?: return
    requestNestList(nest, nestedRoot)
}

private fun setNestListMode(nest: HTMLElement, nestedRoot: HTMLElement, list: Boolean) {
    nest.asDynamic().nestListMode = list
    val toggle = nestedRoot.querySelector(":scope > .$TOGGLE_CLASS") as? HTMLElement
    toggle?.textContent = if (list) "▦ canvas" else "☰ list"
    toggle?.title = if (list) "Show the nested boxes on their canvas" else "Show the nested boxes as a list"
    (nestedRoot.querySelector(":scope > .nested-canvas") as? HTMLElement)?.style?.display = if (list) "none" else ""
    val existing = nestedRoot.querySelector(":scope > .$LIST_CLASS") as? HTMLElement
    if (!list) {
        existing?.style?.display = "none"
        canvasGestures.rebuildConnectionGroup()
        return
    }
    listHost(nestedRoot).style.display = "block"
    requestNestList(nest, nestedRoot)
    canvasGestures.rebuildConnectionGroup()
}

private fun listHost(nestedRoot: HTMLElement): HTMLElement =
    nestedRoot.querySelector(":scope > .$LIST_CLASS") as? HTMLElement ?: run {
        val host = document.createElement("div") as HTMLElement
        host.classList.add(LIST_CLASS)
        host.style.cssText = "position:absolute;inset:0;overflow:auto;padding:4px 6px 6px 6px;" +
            "box-sizing:border-box;font-size:12px"
        // The nest canvas pans on wheel and the main canvas drags on mousedown; a list scrolls and clicks.
        host.addEventListener("wheel", { it.stopPropagation() })
        host.addEventListener("mousedown", { it.stopPropagation() })
        nestedRoot.appendChild(host)
        host
    }

private fun requestNestList(nest: HTMLElement, nestedRoot: HTMLElement) {
    val uid = nest.asDynamic().uid as? String ?: return
    sendWithReply(
        Message("nest-list-request", uid = uid).payload(NestListRequest(uid)),
        "nest-list-response-$uid-${kotlin.random.Random.nextInt()}"
    ) { message, _ ->
        val response = Json.decodeFromJsonElement<NestListResponse>(message.payload!!)
        nest.asDynamic().nestListRows = response.rows.toTypedArray()
        renderNestList(nest, nestedRoot)
        Handled.yes
    }
}

private fun renderNestList(nest: HTMLElement, nestedRoot: HTMLElement) {
    if (nest.asDynamic().nestListMode != true) return
    @Suppress("UNCHECKED_CAST")
    val rows = (nest.asDynamic().nestListRows as? Array<NestListRow>)?.toList().orEmpty()
    val sort = NestSort.entries.firstOrNull { it.name == nest.asDynamic().nestListSort } ?: NestSort.NAME
    val descending = nest.asDynamic().nestListDescending == true
    val sorted = when (sort) {
        NestSort.NAME -> rows.sortedBy { it.name.lowercase() }
        NestSort.MODIFIED -> rows.sortedBy { it.modified ?: 0L }
        NestSort.SIZE -> rows.sortedBy { it.size }
        NestSort.PROPERTIES -> rows.sortedBy { it.properties.joinToString(",") }
    }.let { if (descending) it.reversed() else it }

    val host = listHost(nestedRoot)
    host.innerHTML = ""
    if (rows.isEmpty()) {
        host.textContent = "Nothing nested here."
        return
    }
    val table = document.createElement("table") as HTMLElement
    table.style.cssText = "width:100%;border-collapse:collapse;table-layout:auto"
    val head = document.createElement("tr") as HTMLElement
    listOf(NestSort.NAME to "Name", NestSort.MODIFIED to "Modified", NestSort.SIZE to "Size",
        NestSort.PROPERTIES to "Properties").forEach { (key, label) ->
        val th = document.createElement("th") as HTMLElement
        th.textContent = label + if (key == sort) (if (descending) " ▾" else " ▴") else ""
        th.style.cssText = "text-align:${if (key == NestSort.SIZE) "right" else "left"};font-weight:600;" +
            "padding:3px 8px;border-bottom:1px solid rgba(128,128,128,0.4);cursor:pointer;white-space:nowrap;" +
            "user-select:none"
        th.addEventListener("click", {
            nest.asDynamic().nestListDescending = if (key == sort) !descending else key == NestSort.MODIFIED
            nest.asDynamic().nestListSort = key.name
            renderNestList(nest, nestedRoot)
        })
        if (key == NestSort.PROPERTIES) th.style.paddingRight = "64px"
        head.appendChild(th)
    }
    table.appendChild(head)

    val selectedUids = selected.mapNotNull { it.asDynamic().uid as? String }.toSet()
    sorted.forEach { row ->
        val tr = document.createElement("tr") as HTMLElement
        tr.style.cssText = "cursor:default" +
            if (row.uid in selectedUids) ";outline:1.5px solid var(--field-box-selected-border);outline-offset:-1.5px;border-radius:3px" else ""
        fun cell(text: String, extra: String = "") {
            val td = document.createElement("td") as HTMLElement
            td.textContent = text
            td.style.cssText = "padding:3px 8px;border-bottom:1px solid rgba(128,128,128,0.15);$extra"
            tr.appendChild(td)
        }
        cell((if (row.nestedCount > 0) "▸ " else "") + row.name, "white-space:nowrap")
        cell(row.modified?.let(::formatModified) ?: "—", "white-space:nowrap;opacity:0.8")
        cell(formatSize(row.size), "text-align:right;white-space:nowrap;opacity:0.8")
        tr.appendChild(propertyLinks(row))
        tr.title = row.properties.joinToString(", ")
        tr.addEventListener("click", { event ->
            event.stopPropagation()
            val box = findBoxByUid(row.uid) ?: return@addEventListener
            selected.toList().forEach { if (it != box) deselectBox(it) }
            selectBox(box)
            renderNestList(nest, nestedRoot)
        })
        tr.addEventListener("dblclick", { event ->
            event.stopPropagation()
            setNestListMode(nest, nestedRoot, false)
            val property = row.properties.firstOrNull { it in editableFirst } ?: "code"
            navigateToBoxProperty(row.uid, property, center = true)
        })
        table.appendChild(tr)
    }
    host.appendChild(table)
}

private val editableFirst = listOf("code", "contents", "fragment", "vertex", "compute", "rectSL", "stackSL")

/** The properties as links: each opens that property of the box in the editor, staying in the list. */
private fun propertyLinks(row: NestListRow): HTMLElement {
    val td = document.createElement("td") as HTMLElement
    td.style.cssText = "padding:3px 8px;border-bottom:1px solid rgba(128,128,128,0.15)"
    val shown = row.properties.take(4)
    shown.forEachIndexed { i, property ->
        if (i > 0) td.appendChild(document.createTextNode(", "))
        val link = document.createElement("a") as HTMLElement
        link.textContent = property
        link.title = "Edit ${row.name}'s $property"
        link.style.cssText = "color:inherit;opacity:0.8;text-decoration:underline;" +
            "text-decoration-color:rgba(128,128,128,0.6);text-underline-offset:2px;cursor:pointer"
        link.addEventListener("click", { event ->
            event.stopPropagation()
            navigateToBoxProperty(row.uid, property)
            refreshNestListSelection(td)
        })
        link.addEventListener("dblclick", { it.stopPropagation() })
        td.appendChild(link)
    }
    if (row.properties.size > shown.size) {
        val more = document.createElement("span") as HTMLElement
        more.textContent = " +${row.properties.size - shown.size}"
        more.style.opacity = "0.6"
        td.appendChild(more)
    }
    return td
}

/** Re-highlight the selected row after a link changed the selection. */
private fun refreshNestListSelection(from: HTMLElement) {
    val nestedRoot = from.closest(".nested-root") as? HTMLElement ?: return
    val nest = nestedRoot.closest(".box") as? HTMLElement ?: return
    renderNestList(nest, nestedRoot)
}

private fun formatSize(bytes: Long): String = when {
    bytes == 0L -> "—"
    bytes < 1000 -> "$bytes B"
    bytes < 1_000_000 -> "${(bytes / 100) / 10.0} KB"
    else -> "${(bytes / 100_000) / 10.0} MB"
}

/** Finder's style: a time today, "Yesterday", else a short date. */
private fun formatModified(millis: Long): String {
    val then = Date(millis.toDouble())
    val now = Date()
    val time = then.asDynamic().toLocaleTimeString(js("undefined"), js("({hour: 'numeric', minute: '2-digit'})")) as String
    val dayMs = 86_400_000.0
    val startOfToday = Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
    return when {
        millis >= startOfToday -> "Today, $time"
        millis >= startOfToday - dayMs -> "Yesterday, $time"
        then.getFullYear() == now.getFullYear() ->
            then.asDynamic().toLocaleDateString(js("undefined"), js("({month: 'short', day: 'numeric'})")) as String
        else -> then.asDynamic().toLocaleDateString(js("undefined"), js("({year: 'numeric', month: 'short', day: 'numeric'})")) as String
    }
}
