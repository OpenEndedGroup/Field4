package afield.app.server

import afield.ui.visualization.ByteView
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The bytes behind a byte picture a box is showing.
 *
 * `GET /byte-viewer/{id}/{part}` answers with the raw `bytes` of a [ByteView], the `original` it is compared with, or
 * as JSON its `state`, and `widths`, the likeness of neighbouring rows at each width. The id names an entry in the view's weak registry, so
 * once a box has gone the route answers `410 Gone`. It reads only what a box chose to show, never a path from the request.
 */
fun Route.installByteViewerRoutes() {
    get("/byte-viewer/{id}/{part}") {
        val view = ByteView.find(call.parameters["id"].orEmpty())
        // Measuring the widths takes a moment on a long file, so none of this runs on the network thread.
        val answer = withContext(Dispatchers.Default) { view?.served(call.parameters["part"].orEmpty()) }
        call.response.headers.append("Cache-Control", "no-store")
        if (answer == null) call.respondText("These bytes are no longer on show. Run the box again.", status = HttpStatusCode.Gone)
        else call.respondBytes(answer, if (call.parameters["part"] in setOf("widths", "state")) ContentType.Application.Json else ContentType.Application.OctetStream)
    }
}
