/**
 * Which model AI4 asks when nothing more specific was chosen: a flagship model for chat turns, a fast
 * one for small jobs such as box naming, and a fallback.
 *
 * With an LLM registry ([LlmRegistry], `~/.afield/llms.json`) the three are the models of the
 * registrations chosen for `ai4.chat`, `ai4.fast` and `ai4.fallback`, and [modelFor] answers for any
 * other use (`ai4.box-names`, `ai4.docs-search`, ...). The environment variables below still override
 * them for a run, but only where the use runs on the same registration as the role they name: a
 * model name means nothing to another provider.
 *
 * Before the registry, or with `AFIELD_AI_PROVIDER` set:
 * Each role is read, in order, from its environment variable (`AFIELD_AI_MODEL`,
 * `AFIELD_AI_FAST_MODEL`, `AFIELD_AI_FALLBACK_MODEL`), then from the configured model settings
 * (`ai-models.properties`), then from the selected provider's built-in default. A local provider has no built-in default
 * and asks you to pick a model in Welcome → AI → Local.
 */

package afield.ai.models

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

internal object Ai4ModelDefaults {
    // Every built-in default model id comes from the catalog's `providerDefaults`
    // (`llms_catalog.json`, which `tools/llms.py` reads too), so there is one list to update.
    // The OpenAI three double as role sentinels for [envOrDefault] and [configuredModelForDefault].
    val FLAGSHIP_MODEL: String = providerDefault("openai", "chat")
    val FRONTIER_FALLBACK_MODEL: String = providerDefault("openai", "fallback")
    val FAST_MODEL: String = providerDefault("openai", "fast")

    /** The catalog's built-in [role] (`chat`, `fast`, `fallback`) model for [provider], or null. */
    fun providerDefaultOrNull(provider: String, role: String): String? =
        (LlmRegistry.catalog["providerDefaults"]?.jsonObject?.get(provider)?.jsonObject?.get(role) as? JsonPrimitive)?.contentOrNull

    private fun providerDefault(provider: String, role: String): String =
        providerDefaultOrNull(provider, role) ?: error("llms_catalog.json has no providerDefaults.$provider.$role")

    fun flagshipModel(): String = modelFor("ai4.chat")

    fun fastModel(): String = modelFor("ai4.fast")

    fun fallbackModel(): String = modelFor("ai4.fallback")

    private val roles = listOf("ai4.fallback" to "AFIELD_AI_FALLBACK_MODEL", "ai4.fast" to "AFIELD_AI_FAST_MODEL", "ai4.chat" to "AFIELD_AI_MODEL")

    /** The model [use] runs: its registration's, or the old setting for the role it inherits. */
    fun modelFor(use: String): String {
        val chain = LlmRegistry.chain(use)
        val (role, variable) = roles.first { (role, _) -> role in chain }
        if (!aiRegistryMode()) {
            val default = mapOf("ai4.chat" to FLAGSHIP_MODEL, "ai4.fast" to FAST_MODEL, "ai4.fallback" to FRONTIER_FALLBACK_MODEL).getValue(role)
            return envOrDefault(variable, default)
        }
        val resolved = LlmRegistry.resolve(use)
        System.getenv(variable)?.takeIf { it.isNotBlank() }?.let { override ->
            if (role == use || LlmRegistry.resolve(role).name == resolved.name) return override
        }
        return resolved.registration.model.ifBlank {
            throw IllegalStateException("The registration '${resolved.name}' for $use names no model. Choose one on Field's LLMs page.")
        }
    }

    fun envOrDefault(name: String, default: String): String =
        System.getenv(name)?.takeIf { it.isNotBlank() }
            ?: if (!aiRegistryMode()) configuredModelForDefault(default) else when (default) {
                // A caller that names a role's built-in default means "that role's model".
                FLAGSHIP_MODEL -> modelFor("ai4.chat")
                FAST_MODEL -> modelFor("ai4.fast")
                FRONTIER_FALLBACK_MODEL -> modelFor("ai4.fallback")
                else -> default
            }

    internal fun configuredModelForDefault(
        default: String,
        settings: AiModelSettings = configuredAiModelSettings(),
        provider: String = configuredAiProvider()
    ): String {
        val configured = when (default) {
            FLAGSHIP_MODEL -> settings.flagshipModel
            FAST_MODEL -> settings.fastModel
            FRONTIER_FALLBACK_MODEL -> settings.fallbackModel
            else -> ""
        }
        if (configured.isNotBlank()) return configured

        return when (provider) {
            "local" -> if (default !in setOf(FLAGSHIP_MODEL, FAST_MODEL, FRONTIER_FALLBACK_MODEL)) default else settings.flagshipModel.takeIf { it.isNotBlank() }
                ?: System.getenv("AFIELD_AI_MODEL")?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Choose a local model in Welcome → AI → Local.")
            // Anthropic and OpenRouter take the catalog's defaults for the role; OpenRouter keeps
            // any other id it is handed, prefixed with `openai/` when it names no vendor.
            "anthropic", "openrouter" -> roleOf(default)?.let { providerDefaultOrNull(provider, it) }
                ?: if (provider == "openrouter" && "/" !in default) "openai/$default" else default
            else -> default
        }
    }

    private fun roleOf(default: String): String? = when (default) {
        FLAGSHIP_MODEL -> "chat"
        FAST_MODEL -> "fast"
        FRONTIER_FALLBACK_MODEL -> "fallback"
        else -> null
    }
}
