package com.fsryan.util.timebasis

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.js.JsAny

/** Browser: keeps the basis in `localStorage`, and tells the other open pages of the origin when it changes. */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage = FSTimeBasisLocalStorageStorage(key)

private class FSTimeBasisLocalStorageStorage(private val key: String): FSTimeBasisStorage {
    /** One channel for sending and receiving: a `BroadcastChannel` does not deliver its own messages to itself. */
    private val broadcastChannel: BroadcastChannel? by lazy { broadcastChannelOrNull(key) }

    override suspend fun read(): String? = localStorage.getItem(key)

    override suspend fun write(value: String) {
        localStorage.setItem(key, value)
        broadcastChannel?.postMessage(value)
    }

    override suspend fun clear() {
        localStorage.removeItem(key)
    }

    override val updates: Flow<String>
        get() = callbackFlow {
            val channel = broadcastChannel
            channel?.onmessage = { event -> event.data?.let { trySend(it) } }
            awaitClose { channel?.onmessage = null }
        }
}

private fun broadcastChannelOrNull(name: String): BroadcastChannel? {
    return try {
        BroadcastChannel(name)
    } catch (_: Throwable) {
        null
    }
}

private external interface WebStorage: JsAny {
    fun getItem(key: String): String?

    fun setItem(key: String, value: String)

    fun removeItem(key: String)
}

private external val localStorage: WebStorage

private external interface MessageEvent: JsAny {
    /** Only this library posts to the channel, and it posts strings. */
    val data: String?
}

private external class BroadcastChannel(name: String): JsAny {
    var onmessage: ((MessageEvent) -> Unit)?

    fun postMessage(message: String)
}
