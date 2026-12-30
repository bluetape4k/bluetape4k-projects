package io.bluetape4k.coroutines.support

import io.bluetape4k.concurrent.asCompletableFuture
import io.bluetape4k.concurrent.sequence
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletionStage
import java.util.concurrent.Future
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * `Future`를 중단 가능 방식으로 대기하고 완료 값을 반환합니다.
 *
 * ## Behaviour / Contract
 * - Delegates to `await()` directly when the receiver is a `CompletionStage`.
 * - Wraps other `Future` types via `asCompletableFuture()` then awaits.
 * - Throws `CancellationException` if the `Future` is already cancelled.
 * - Cancelling the caller propagates to the underlying `Future` via `cancel(false)`.
 *
 * ```kotlin
 * val future = java.util.concurrent.CompletableFuture.completedFuture(42)
 * val result = future.awaitSuspending()
 * // result == 42
 * ```
 */
@Suppress("UNCHECKED_CAST")
suspend fun <T> Future<T>.awaitSuspending(): T = when (this) {
    is CompletionStage<*> -> await() as T
    else                  -> when {
        isCancelled -> throw CancellationException()
        else        -> this.asCompletableFuture().await()
    }
}

/**
 * [awaitSuspending]의 이전 이름입니다.
 *
 * ## 동작/계약
 * - 내부 동작은 [awaitSuspending]과 동일합니다.
 * - 취소된 `Future`에 대해 `CancellationException`을 던집니다.
 * - 신규 코드는 `awaitSuspending()` 사용을 권장합니다.
 *
 * ```kotlin
 * val future = java.util.concurrent.CompletableFuture.completedFuture(42)
 * val result = future.suspendAwait()
 * // result == 42
 * ```
 */
@Deprecated("use awaitSuspending() instead.", replaceWith = ReplaceWith("awaitSuspending()"))
suspend fun <T> Future<T>.suspendAwait(): T = awaitSuspending()

/**
 * [timeout] 안에 완료 값을 반환합니다. 만료 또는 호출자 취소 시 원본 취소를 시도하고
 * 취소 요청의 실패와 관계없이 원래 취소 예외를 전파합니다.
 */
suspend fun <T> Future<T>.awaitUntil(timeout: Duration = 5.seconds): T =
    preservingCancellation({ cancelPending(it) }) {
        withTimeout(timeout) { awaitIsolated() }
    }

/** 입력 순서대로 결과를 반환하고, 만료 또는 취소 시 미완료 작업마다 취소를 시도합니다. */
suspend fun <T> Iterable<Future<T>>.awaitAllUntil(timeout: Duration = 5.seconds): List<T> {
    val futures = toList()
    return preservingCancellation({ cause -> futures.forEach { it.cancelPending(cause) } }) {
        withTimeout(timeout) { futures.awaitSequence() }
    }
}

/** [awaitUntil]과 같은 방식으로 대기하며 이 호출의 제한 시간이 만료되면 null을 반환합니다. */
suspend fun <T: Any> Future<T>.awaitUntilOrNull(timeout: Duration = 5.seconds): T? =
    preservingCancellation({ cancelPending(it) }) {
        withTimeoutOrNull(timeout) { awaitIsolated() }.also { if (it == null) cancelPending() }
    }

/** [awaitAllUntil]과 같은 방식으로 대기하며 이 호출의 제한 시간이 만료되면 null을 반환합니다. */
suspend fun <T: Any> Iterable<Future<T>>.awaitAllUntilOrNull(timeout: Duration = 5.seconds): List<T>? {
    val futures = toList()
    return preservingCancellation({ cause -> futures.forEach { it.cancelPending(cause) } }) {
        withTimeoutOrNull(timeout) { futures.awaitSequence() }.also { result ->
            if (result == null) futures.forEach { it.cancelPending() }
        }
    }
}

// await의 취소 핸들러가 원본의 cancel을 직접 호출하면 그 예외를 호출부에서 처리할 수 없다.
private suspend fun <T> Future<T>.awaitIsolated(): T {
    if (isDone) return awaitSuspending()
    val source = if (this is CompletionStage<*>) toCompletableFuture() else asCompletableFuture()
    @Suppress("UNCHECKED_CAST")
    return source.copy().await() as T
}

private suspend fun <T> List<Future<T>>.awaitSequence(): List<T> =
    map { it.asCompletableFuture() }.sequence().awaitIsolated()

private inline fun <T> preservingCancellation(onCancel: (CancellationException) -> Unit, block: () -> T): T =
    try {
        block()
    } catch (cause: CancellationException) {
        onCancel(cause)
        throw cause
    }

private fun Future<*>.cancelPending(cause: CancellationException? = null) {
    try {
        if (!isDone) cancel(false)
    } catch (failure: Exception) {
        // 만료 시 null을 반환하는 경로에는 예외를 첨부할 대상이 없다.
        if (failure !== cause) cause?.addSuppressed(failure)
    }
}
