package io.bluetape4k.coroutines.flow.extensions

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive

internal const val EAGER_FLOW_BUFFER_CAPACITY = 64

/** 자식의 자체 취소만 연산자 전체로 전파한다. 이미 진행 중인 외부 취소의 원인은 유지한다. */
internal suspend inline fun CoroutineScope.propagateInnerCancellation(block: () -> Unit) {
    try {
        block()
        currentCoroutineContext().ensureActive()
    } catch (cause: CancellationException) {
        if (isActive) cancel(cause)
        throw cause
    }
}
