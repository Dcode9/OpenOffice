package com.dcode9.openoffice

import android.app.Application
import android.content.ComponentCallbacks2
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Application coordinator that propagates Android memory-pressure signals
 * (`ComponentCallbacks2`) to active document caches.
 */
class OpenOfficeApp : Application() {

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MemoryTrimBus.dispatch(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        MemoryTrimBus.dispatch(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
    }
}

object MemoryTrimBus {
    private val listeners = CopyOnWriteArrayList<(Int) -> Unit>()

    fun register(listener: (Int) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun dispatch(level: Int) {
        listeners.forEach { runCatching { it(level) } }
    }
}
