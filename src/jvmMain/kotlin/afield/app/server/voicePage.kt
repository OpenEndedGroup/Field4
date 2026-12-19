package afield.app.server

import afield.ai.models.VoiceActionResult
import afield.ai.models.VoiceFrontEnd
import afield.ai.models.VoiceSettings
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * The server side of /welcome's Voice panel: talking to AI4 out loud through `optional/voice`
 * ([VoiceFrontEnd]). Loopback + same-site, like the /llms routes: the answers say where tools live on
 * this machine, and the actions start processes that open a microphone and spend the OpenAI key.
 */

@Serializable
data class VoiceControl(val action: String = "", val document: String = "")

/** The named documents open in this server, which the panel offers to talk to. */
private fun openDocumentNames(): List<String> =
    documents.values.asSequence()
        .filter { it.sessions.isNotEmpty() && !it.ephemeral }
        .map { it.documentName }
        .distinct().sorted().toList()

internal fun Route.installVoiceRoutes(policy: DocsAccessPolicy) {
    get("/api/voice-status") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@get
        call.respond(withContext(Dispatchers.IO) { VoiceFrontEnd.status(openDocumentNames()) })
    }
    post("/api/voice-settings") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@post
        val request = call.receive<VoiceSettings>()
        val result = try {
            withContext(Dispatchers.IO) { VoiceFrontEnd.save(request) }
        } catch (e: IllegalArgumentException) {
            VoiceActionResult(false, e.message ?: "invalid voice settings")
        }
        call.respond(
            if (result.success) HttpStatusCode.OK else HttpStatusCode.BadRequest,
            result.copy(status = result.status?.copy(documents = openDocumentNames())),
        )
    }
    post("/api/voice-control") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@post
        val request = call.receive<VoiceControl>()
        val result = withContext(Dispatchers.IO) {
            when (request.action) {
                "start" -> VoiceFrontEnd.start(request.document.trim().takeIf { it in openDocumentNames() } ?: "")
                "stop" -> VoiceFrontEnd.stop()
                "test-speaker" -> VoiceFrontEnd.testSpeaker()
                "test-mic" -> VoiceFrontEnd.testMicrophone()
                else -> null
            }
        } ?: return@post call.respond(HttpStatusCode.BadRequest, VoiceActionResult(false, "unknown action '${request.action}'"))
        call.respond(result.copy(status = result.status?.copy(documents = openDocumentNames())))
    }
}
