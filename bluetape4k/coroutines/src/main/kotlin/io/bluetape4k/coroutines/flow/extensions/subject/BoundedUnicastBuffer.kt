package io.bluetape4k.coroutines.flow.extensions.subject

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 값 수락과 종료를 같은 잠금으로 직렬화하고 대기자 재개는 잠금 밖에서 처리한다. */
internal class BoundedUnicastBuffer<T: Any>(private val capacity: Int) {

    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    private val values = ArrayDeque<T>()
    private var space: CompletableDeferred<Unit>? = null
    private var closed = false

    suspend fun put(value: T) {
        while (true) {
            currentCoroutineContext().ensureActive()
            val signal = synchronized(values) {
                if (closed) throw ClosedSendChannelException("Subject is closed")
                if (values.size < capacity) {
                    values.addLast(value)
                    return
                }
                space ?: CompletableDeferred<Unit>().also { space = it }
            }
            signal.await()
        }
    }

    fun poll(): T? {
        val value: T
        val signal = synchronized(values) {
            value = values.removeFirstOrNull() ?: return null
            space.also { space = null }
        }
        signal?.complete(Unit)
        return value
    }

    fun close(discard: Boolean = false) {
        val signal = synchronized(values) {
            closed = true
            if (discard) values.clear()
            space.also { space = null }
        }
        signal?.complete(Unit)
    }
}
