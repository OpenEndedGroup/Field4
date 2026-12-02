package afield.runtime.kotlin

import afield.app.diagnostics.logging.lprintln
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.script.experimental.api.*
import kotlin.script.experimental.jvm.*
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.with
import kotlin.script.experimental.jvm.util.scriptCompilationClasspathFromContext
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.fir.extensions.FirReplHistoryProvider
import org.jetbrains.kotlin.fir.symbols.impl.FirReplSnippetSymbol
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.K2ReplCompilationState
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.K2ReplCompiler
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptDiagnosticsMessageCollector
import org.jetbrains.kotlin.scripting.compiler.plugin.services.firReplHistoryProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptCompilationConfigurationProvider
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache

/**
 * EXPERIMENT: one K2 compiler environment and library session for every box's REPL.
 *
 * A [KotlinInterface2] normally builds its own `K2ReplCompilationState`, and with it its own
 * `KotlinCoreEnvironment`, jar index and FIR library session, which deserializes the stdlib's and
 * Field's class metadata again: ~22–24 MiB per engine (`dev_docs/REPL_HEAP_FOOTPRINT.md`). With
 * `-Dafield.kotlin.sharedReplEnvironment=true` (or `AFIELD_SHARED_REPL_ENV=1`), engines whose
 * compile classpath matches build their state around one donor state's environment, module-data
 * provider and library session, keeping their own compilation configuration, host configuration
 * (so their own snippet history), message collector and evaluator.
 *
 * The REPL's FIR extension captured the donor's host configuration when the environment was made,
 * so its history provider is [Router], which forwards to the history of the engine compiling now.
 * That is why every compile on a shared environment holds [lock]: the environment is not safe to
 * enter from two compiles at once, and [Router] names one engine at a time.
 */
object SharedReplEnvironment {

    val enabled: Boolean = (System.getProperty("afield.kotlin.sharedReplEnvironment")
        ?: System.getenv("AFIELD_SHARED_REPL_ENV"))?.let { it == "true" || it == "1" } ?: false

    /** Held by every compile on a shared environment. */
    val lock = ReentrantLock()

    /** The history provider the donor's REPL extension sees; forwards to [current]. */
    object Router : FirReplHistoryProvider() {
        @Volatile var current: FirReplHistoryProvider? = null
        private fun target() = current ?: error("shared REPL environment entered without an engine")
        override fun getSnippets(): Iterable<FirReplSnippetSymbol> = target().getSnippets()
        override fun putSnippet(symbol: FirReplSnippetSymbol) = target().putSnippet(symbol)
        override fun isFirstSnippet(symbol: FirReplSnippetSymbol): Boolean = target().isFirstSnippet(symbol)
        override fun getSnippetCount(): Int = target().getSnippetCount()
    }

    private val donors = HashMap<String, K2ReplCompilationState>()
    private val forever = Disposer.newDisposable("SharedReplEnvironment")

    /** Runs [body] holding [lock], with [Router] forwarding to [history]. */
    fun <T> entered(history: FirReplHistoryProvider, body: () -> T): T = lock.withLock {
        val previous = Router.current
        Router.current = history
        try { body() } finally { Router.current = previous }
    }

    private fun field(state: K2ReplCompilationState, name: String): Any? =
        K2ReplCompilationState::class.java.getDeclaredField(name).apply { isAccessible = true }.get(state)

    /**
     * A compilation state for an engine with [config] and [host], sharing a donor's environment
     * when one with the same compile classpath and compiler options exists (made on first use).
     */
    fun stateFor(
        classLoader: ClassLoader,
        config: ScriptCompilationConfiguration,
        host: ScriptingHostConfiguration,
        collector: ScriptDiagnosticsMessageCollector,
    ): K2ReplCompilationState = lock.withLock {
        val classpath = scriptCompilationClasspathFromContext(classLoader = classLoader, wholeClasspath = true, unpackJarCollections = true)
        val key = classpath.joinToString(java.io.File.pathSeparator) + "\u0000" +
            config[ScriptCompilationConfiguration.compilerOptions].orEmpty().joinToString(" ")
        val donor = donors.getOrPut(key) {
            lprintln("info,kotlin,startup", "shared REPL environment: new donor (${classpath.size} classpath entries, ${donors.size} before)")
            val donorHost = host.with { repl { firReplHistoryProvider(Router) } }
            val donorConfig = config.with { hostConfiguration.update { donorHost } }
            K2ReplCompiler.createCompilationState(ScriptDiagnosticsMessageCollector(null), forever, donorConfig, donorHost)
        }
        val engineHost = host.with {
            scriptCompilationConfigurationProvider(
                org.jetbrains.kotlin.scripting.compiler.plugin.definitions.SingleScriptCompilationConfigurationProvider(config)
            )
            scriptRefinedCompilationConfigurationsCache(
                org.jetbrains.kotlin.scripting.compiler.plugin.definitions.ScriptRefinedCompilationConfigurationCacheImpl()
            )
        }
        val ctor = K2ReplCompilationState::class.java.declaredConstructors.single { it.parameterCount == 9 }
        ctor.newInstance(
            config, engineHost,
            field(donor, "projectEnvironment"), field(donor, "moduleDataProvider"),
            collector,
            field(donor, "compilerContext"), field(donor, "sharedLibrarySession"), field(donor, "sessionFactoryContext"),
            field(donor, "scriptConfigurationsProvider"),
        ) as K2ReplCompilationState
    }
}
