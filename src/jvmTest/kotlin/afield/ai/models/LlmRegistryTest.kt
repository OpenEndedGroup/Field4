package afield.ai.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [LlmRegistry] gives the answers `tools/llms.py` gives, and AI4 builds each use's client from them. */
class LlmRegistryTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun sharedResolutionCasesMatchThePythonRegistry() {
        val text = LlmRegistryTest::class.java.getResourceAsStream("/llms_resolution_cases.json")!!.bufferedReader().readText()
        val root = json.parseToJsonElement(text).jsonObject
        val registrations = root["registrations"]!!.jsonObject.mapValues { (name, v) -> registration(name, v.jsonObject) }
        for (case in root["cases"]!!.jsonArray.map { it.jsonObject }) {
            val uses = case["uses"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
            val env = case["env"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
            val found = LlmRegistry.resolve(case["use"]!!.jsonPrimitive.content, case["suggestion"]?.jsonPrimitive?.content.orEmpty(),
                LlmRegistry.Data(registrations, uses), env)
            assertEquals(case["name"]!!.jsonPrimitive.content to case["source"]!!.jsonPrimitive.content, found.name to found.source, case.toString())
            assertEquals(case["problems"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(), found.problems, case.toString())
        }
    }

    private fun registration(name: String, o: JsonObject) = LlmRegistration(
        name = name, cli = o["cli"]?.jsonPrimitive?.content.orEmpty(), provider = o["provider"]?.jsonPrimitive?.content.orEmpty(),
        model = o["model"]?.jsonPrimitive?.content.orEmpty(), effort = o["effort"]?.jsonPrimitive?.content.orEmpty(),
        baseUrl = o["baseUrl"]?.jsonPrimitive?.content.orEmpty()
    )

    @Test fun chainsAndEnvironmentNames() {
        assertEquals(listOf("routine.self-improve", "routines", "agent"), LlmRegistry.chain("routine.self-improve"))
        assertEquals(listOf("ai4.autocomplete", "ai4.fast", "ai4.chat"), LlmRegistry.chain("ai4.autocomplete"))
        assertEquals("FIELD_LLM_AI4_BOX_NAMES", LlmRegistry.envName("ai4.box-names"))
        assertFailsWith<IllegalArgumentException> { LlmRegistry.chain("ai4.nonsense") }
    }

    @Test fun everyUseAI4AsksForIsInTheCatalog() {
        val src = File("src/jvmMain/kotlin")
        val asked = src.walkTopDown().filter { it.extension == "kt" }
            .flatMap { Regex("""(?:use = |modelFor\(|activeAiProviderRuntimeConfig\()"((?:ai4|tools)\.[a-z.-]+)"""").findAll(it.readText()).map { m -> m.groupValues[1] } }
            .toSet()
        assertTrue(asked.size >= 8, "found $asked")
        for (use in asked) LlmRegistry.chain(use)
    }

    @Test fun withARegistryEachUseGetsItsOwnProviderModelAndKey() = isolated { dir ->
        File(dir, "keys").mkdirs()
        File(dir, "keys/openai.txt").writeText("sk-test-openai\n")
        File(dir, "llms.json").writeText("""
            {"version": 1, "migrated": ["agent", "ai4", "routines"],
             "registrations": {
               "openai": {"provider": "openai", "model": "gpt-6.1-sol", "effort": "high", "key": [{"file": "~/.afield/keys/openai.txt"}]},
               "gpu": {"provider": "local", "baseUrl": "http://gpu-host:8081/v1", "model": "qwen3.8-27b", "contextTokens": 65536}
             },
             "uses": {"ai4.chat": "openai", "ai4.fast": "gpu"}}
        """.trimIndent())
        assertTrue(aiRegistryMode())
        val chat = activeAiProviderRuntimeConfig()
        assertEquals(listOf("openai", "sk-test-openai", "https://api.openai.com/v1", "openai"),
            listOf(chat.provider, chat.apiKey, chat.baseUrl, chat.registration))
        val names = activeAiProviderRuntimeConfig("ai4.box-names")
        assertEquals(listOf("local", "local-no-key-required", "http://gpu-host:8081/v1", "gpu", "ai4.box-names"),
            listOf(names.provider, names.apiKey, names.baseUrl, names.registration, names.use))
        assertEquals(65536, names.contextTokens)
        assertEquals("gpt-6.1-sol", Ai4ModelDefaults.flagshipModel())
        assertEquals("qwen3.8-27b", Ai4ModelDefaults.modelFor("ai4.autocomplete"))
        assertEquals("qwen3.8-27b", Ai4ModelDefaults.envOrDefault("AFIELD_NOT_SET_ANYWHERE", Ai4ModelDefaults.FAST_MODEL),
            "a caller naming the fast role's built-in default gets the fast registration's model")
        assertEquals("gpt-6.1-sol", Ai4ModelDefaults.fallbackModel(), "ai4.fallback inherits ai4.chat")
        assertEquals(LlmReasoningEffort.HIGH, configuredAiReasoningEffort())
        assertEquals("local", configuredAiProvider("ai4.knob-names"))
    }

    @Test fun aMissingKeySaysWhereItLooked() = isolated { dir ->
        File(dir, "llms.json").writeText("""{"migrated": ["agent", "ai4", "routines"], "registrations": {"router": {"provider": "openrouter", "model": "x/y", "key": [{"file": "~/.afield/keys/router.txt"}]}}, "uses": {"ai4.chat": "router"}}""")
        val error = assertFailsWith<MissingOpenAiCredentialException> { activeAiProviderRuntimeConfig() }
        assertTrue(error.message!!.contains("router") && error.message!!.contains("keys/router.txt"), error.message)
    }

    @Test fun withoutARegistryTheOldSettingsStillWork() = isolated { dir ->
        File(dir, "ai-provider.txt").writeText("local\n")
        File(dir, "ai-models.properties").writeText("local.baseUrl=http\\://old-host\\:8081/v1\nlocal.flagshipModel=old-model\n")
        assertFalse(aiRegistryMode())
        assertEquals("local", configuredAiProvider())
        assertEquals("http://old-host:8081/v1", activeAiProviderRuntimeConfig().baseUrl)
        assertEquals("old-model", Ai4ModelDefaults.flagshipModel())
    }

    private fun isolated(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("field-llms-").toFile()
        val prior = System.getProperty("afield.ai.configDir")
        System.setProperty("afield.ai.configDir", dir.absolutePath)
        val importer = LlmRegistry.importLegacy
        LlmRegistry.importLegacy = null
        try { block(dir) } finally {
            LlmRegistry.importLegacy = importer
            if (prior == null) System.clearProperty("afield.ai.configDir") else System.setProperty("afield.ai.configDir", prior)
            dir.deleteRecursively()
        }
    }
}
