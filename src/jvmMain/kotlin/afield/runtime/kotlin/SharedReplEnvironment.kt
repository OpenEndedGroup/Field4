package afield.runtime.kotlin

import afield.app.diagnostics.logging.lprintln
import java.util.concurrent.locks.ReentrantLock
import kotlinx.coroutines.asCoroutineDispatcher
import kotlin.concurrent.withLock
import kotlin.script.experimental.api.*
import kotlin.script.experimental.jvm.*
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.with
import kotlin.script.experimental.jvm.util.scriptCompilationClasspathFromContext
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.com.intellij.psi.PsiElementFinder
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.java.FirJavaElementFinder
import org.jetbrains.kotlin.fir.session.FirJvmSessionFactory
import org.jetbrains.kotlin.fir.session.FirSharableJavaComponents
import org.jetbrains.kotlin.fir.session.firCachesFactoryForCliMode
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
 * compile classpath, base loader and implicit receivers match build their state around one donor state's environment, module-data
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

    /**
     * The thread shared compiles run on. Compiles of different boxes queue here as suspended
     * coroutines; a compile is never entered from `Dispatchers.Default`, so a burst of boxes
     * compiling at once cannot park the whole default pool on [lock]. [lock] is still taken, by
     * this thread and by `resolveTypesViaFir` (completion, from whatever thread asks), which then
     * waits for a running compile: a stall of up to one compile, not a deadlock, because a compile
     * never waits for another thread (its refinement handlers only resolve Maven artifacts and
     * read the document's published classes; the wait for a document's shared boxes to restore
     * happens before a compile reaches this thread, see [isCompileThread]).
     */
    val dispatcher: kotlinx.coroutines.CoroutineDispatcher =
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, COMPILE_THREAD).apply { isDaemon = true } }
            .asCoroutineDispatcher()

    /**
     * Whether the caller is on [dispatcher]'s thread. Code a compile calls back into (refinement)
     * must never block there for another compile: every compile, a shared Kotlin box's included,
     * queues on this one thread.
     */
    val isCompileThread: Boolean get() = Thread.currentThread().name == COMPILE_THREAD

    private const val COMPILE_THREAD = "shared-kotlin-compile"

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

    /**
     * One engine's part of a shared environment: its snippet history, and the snippet module data
     * its compiles added to the shared module-data provider.
     *
     * The provider's `moduleDataHistory` is one list, and each new snippet module takes every
     * snippet module in it as a friend dependency. Left alone, engine B's snippets would depend on
     * engine A's and keep them (and A, through their sessions) alive: the release smoke test caught
     * a disposed engine staying reachable. So between compiles the list holds only library module
     * data, and [entered] puts this engine's own snippet modules back for the length of a compile.
     */
    class Lease(val history: FirReplHistoryProvider) {
        internal val mine = ArrayList<FirModuleData>()
        @Volatile internal var released = false
    }

    @Suppress("UNCHECKED_CAST")
    private fun historyList(state: K2ReplCompilationState): MutableList<FirModuleData> {
        val provider = field(state, "moduleDataProvider")!!
        return provider.javaClass.getMethod("getModuleDataHistory").invoke(provider) as MutableList<FirModuleData>
    }

    private fun isSnippet(m: FirModuleData) = m.dependencies.isNotEmpty()

    /** Runs [body] holding [lock], with [Router] forwarding to [lease]'s history and its snippet modules in place. */
    fun <T> entered(state: K2ReplCompilationState, lease: Lease, body: () -> T): T = lock.withLock {
        check(!lease.released) { "shared REPL environment entered by a released engine" }
        val list = historyList(state)
        val previous = Router.current
        list.addAll(lease.mine)
        Router.current = lease.history
        try { body() } finally {
            Router.current = previous
            // Each compile registers its snippet session as the project's Java element finder, and
            // the last one stayed registered: a heap dump showed it keeping whichever engine compiled
            // last reachable after that engine was disposed. The next compile registers its own.
            PsiElementFinder.EP.getPoint(state.project).let { point ->
                if (point.extensionList.any { it is FirJavaElementFinder }) point.unregisterExtension(FirJavaElementFinder::class.java)
            }
            val snippets = list.filter(::isSnippet)
            list.removeAll(snippets)
            lease.mine.clear(); lease.mine.addAll(snippets)
        }
    }

    /**
     * Forgets [lease]'s snippet modules; the engine is being disposed.
     *
     * The scripting provider's cache of refined configurations, one per script, reaches every
     * engine that compiled in the environment (its refine handlers are bound to the engine), so it
     * is cleared here; it refills lazily.
     */
    fun release(lease: Lease) = lock.withLock {
        lease.released = true; lease.mine.clear()
        for (donor in donors.values) {
            clearMap(field(donor, "scriptConfigurationsProvider"), "cache")
        }
    }

    /**
     * The engine's own session-factory context. A context carries the Java components its sessions
     * share, among them the enhanced-symbol cache: shared, it filled with symbols from every
     * engine's snippet sessions, and one engine's scope caches then reached the others (heap dump:
     * `FirIntersectionOverrideStorage` -> `JavaClassMembersEnhancementScope` ->
     * `FirEnhancedSymbolsStorage` -> another engine's `FirNamedFunctionSymbol` -> its session). The
     * library package-part provider is the donor's.
     */
    private fun engineContext(donor: K2ReplCompilationState): FirJvmSessionFactory.Context {
        val d = field(donor, "sessionFactoryContext") as FirJvmSessionFactory.Context
        // Not through the constructor: it builds a library package-part provider, and the
        // environment keeps every provider it hands out (for `updateClasspath`), so each engine
        // leaked one (~2.5 MiB of module mappings). A copy of the donor's fields instead, with
        // Java components of its own.
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val c = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, FirJvmSessionFactory.Context::class.java)
            as FirJvmSessionFactory.Context
        for (f in FirJvmSessionFactory.Context::class.java.declaredFields) {
            if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
            f.isAccessible = true
            f.set(c, if (f.name == "predefinedJavaComponents") FirSharableJavaComponents(firCachesFactoryForCliMode) else f.get(d))
        }
        return c
    }

    private fun path(o: Any?, name: String): Any? {
        var c: Class<*>? = o?.javaClass ?: return null
        while (c != null) {
            c.declaredFields.firstOrNull { it.name == name }?.let { f -> f.isAccessible = true; return f.get(o) }
            c = c.superclass
        }
        lprintln("warning,kotlin", "shared REPL environment: no field $name on ${o.javaClass.name}")
        return null
    }

    private fun clearMap(o: Any?, name: String) {
        (path(o, name) as? MutableMap<*, *>)?.clear()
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
        // The loader by identity: a donor's configuration names its base loader, and a document's
        // loader carries that document's shared types. So each document gets its own donor.
        val key = System.identityHashCode(classLoader).toString() + "\u0000" +
            classpath.joinToString(java.io.File.pathSeparator) + "\u0000" +
            config[ScriptCompilationConfiguration.compilerOptions].orEmpty().joinToString(" ") + "\u0000" +
            config[ScriptCompilationConfiguration.implicitReceivers].orEmpty().joinToString(",") { it.typeName }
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
            field(donor, "compilerContext"), field(donor, "sharedLibrarySession"), engineContext(donor),
            field(donor, "scriptConfigurationsProvider"),
        ) as K2ReplCompilationState
    }
}
