package app.dowidget.wear.render

import android.content.Context
import android.view.ViewGroup
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.ResourceBuilders.Resources
import java.lang.reflect.Constructor
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Future

/**
 * Inflates a ProtoLayout tile layout with androidx.wear.tiles.renderer.TileRenderer.
 *
 * The renderer is reached by reflection on purpose: its constructor/listener shape changed across tiles versions
 * (old: layout in the constructor + LoadActionListener; 1.2+: (Context, Executor, Consumer<State>) and
 * inflateAsync(Layout, Resources, ViewGroup) -> ListenableFuture<View>). Reflection keeps this file compiling
 * whatever 1.6.x exposes, and a mismatch becomes a readable error in _summary.txt instead of a broken test build.
 */
internal object TileInflater {

    /** Which renderer entry point worked last ("ctor(...) + inflateAsync"), for the summary. */
    @Volatile var lastPath: String? = null
        private set

    /**
     * Inflates into [parent] and returns a handle that closes the renderer (call it only after the capture:
     * closing a ProtoLayout instance can detach its view). [pump] runs the main looper while the future is pending.
     */
    fun inflate(
        context: Context,
        layout: Layout,
        resources: Resources,
        parent: ViewGroup,
        timeoutMs: Long,
        pump: () -> Unit,
    ): AutoCloseable {
        val cls = Class.forName("androidx.wear.tiles.renderer.TileRenderer")
        val (renderer, ctorDesc) = newRenderer(cls, context)
        val handle = AutoCloseable {
            runCatching { cls.methods.firstOrNull { it.name == "close" && it.parameterCount == 0 }?.invoke(renderer) }
        }
        try {
            val async = cls.methods.firstOrNull { it.name == "inflateAsync" && accepts(it, layout, resources, parent) }
            if (async != null) {
                val result = unwrap { async.invoke(renderer, layout, resources, parent) }
                val future = result as? Future<*>
                    ?: error("inflateAsync returned ${result?.javaClass?.name}, not a Future")
                val deadline = System.currentTimeMillis() + timeoutMs
                while (!future.isDone) {
                    pump()
                    if (System.currentTimeMillis() > deadline) {
                        future.cancel(true)
                        throw WearRenderTimeoutException("TileRenderer.inflateAsync did not finish in $timeoutMs ms")
                    }
                    Thread.sleep(2)
                }
                try {
                    future.get()
                } catch (e: ExecutionException) {
                    throw e.cause ?: e
                }
                lastPath = "$ctorDesc + inflateAsync"
                return handle
            }
            val sync = cls.methods.firstOrNull { it.name == "inflate" && accepts(it, layout, resources, parent) }
            if (sync != null) {
                unwrap { sync.invoke(renderer, layout, resources, parent) }
                lastPath = "$ctorDesc + inflate"
                return handle
            }
            error(
                "TileRenderer has no inflateAsync/inflate(Layout, Resources, ViewGroup). Methods: " +
                    cls.methods.filter { it.name.startsWith("inflate") }.joinToString { it.toGenericString() },
            )
        } catch (t: Throwable) {
            handle.close()
            throw t
        }
    }

    private fun accepts(m: Method, layout: Layout, resources: Resources, parent: ViewGroup): Boolean {
        val p = m.parameterTypes
        return p.size == 3 && p[0].isInstance(layout) && p[1].isInstance(resources) && p[2].isInstance(parent)
    }

    private fun newRenderer(cls: Class<*>, context: Context): Pair<Any, String> {
        val direct = Executor { it.run() }
        val ctors: List<Constructor<*>> = cls.constructors.sortedBy { it.parameterCount }
        // (Context, Executor, listener)
        ctors.firstOrNull { c ->
            val p = c.parameterTypes
            p.size == 3 && p[0].isAssignableFrom(context.javaClass) && p[1] == Executor::class.java && p[2].isInterface
        }?.let { c ->
            val instance = unwrap { c.newInstance(context, direct, noop(c.parameterTypes[2])) }!!
            return instance to "TileRenderer(Context, Executor, ${c.parameterTypes[2].simpleName})"
        }
        // (Context, int theme, Executor, listener)
        ctors.firstOrNull { c ->
            val p = c.parameterTypes
            p.size == 4 && p[0].isAssignableFrom(context.javaClass) && p[1] == Int::class.javaPrimitiveType &&
                p[2] == Executor::class.java && p[3].isInterface
        }?.let { c ->
            val instance = unwrap { c.newInstance(context, 0, direct, noop(c.parameterTypes[3])) }!!
            return instance to "TileRenderer(Context, int, Executor, ${c.parameterTypes[3].simpleName})"
        }
        error("No usable TileRenderer constructor. Constructors: " + ctors.joinToString { it.toGenericString() })
    }

    /** A do-nothing implementation of the load-action listener interface (clicks never happen in a render). */
    private fun noop(iface: Class<*>): Any =
        Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "NoopLoadActionListener"
                else -> null
            }
        }

    private inline fun <T> unwrap(block: () -> T): T = try {
        block()
    } catch (e: InvocationTargetException) {
        throw e.targetException ?: e
    }
}
