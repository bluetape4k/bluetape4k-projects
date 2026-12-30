package io.bluetape4k.coroutines.support

import io.bluetape4k.support.requireNotEmpty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

/**
 * 두 `Deferred`가 모두 완료되면 결과를 결합해 새 `Deferred`로 반환합니다.
 *
 * ## 동작/계약
 * - 호출자 코루틴의 자식으로 실행합니다. LAZY 결과는 부모가 끝나기 전에 시작하거나 취소해야 합니다.
 * - 내부 `async`에서 `src1.await()`와 `src2.await()`를 기다린 뒤 `zipper`를 적용합니다.
 * - 둘 중 하나라도 실패/취소되면 해당 예외/취소가 반환 `Deferred`로 전파됩니다.
 * - `coroutineStart`로 반환 `Deferred`의 시작 시점을 제어할 수 있습니다.
 *
 * ```kotlin
 * val result = zip(d1, d2) { a, b -> a + b }.await()
 * // result == d1.await() + d2.await()
 * ```
 * @param src1 첫 번째 입력 `Deferred`입니다.
 * @param src2 두 번째 입력 `Deferred`입니다.
 * @param coroutineStart 반환 `Deferred`의 시작 모드입니다.
 * @param zipper 두 결과를 결합하는 함수입니다.
 */
suspend inline fun <T1, T2, R> zip(
    src1: Deferred<T1>,
    src2: Deferred<T2>,
    coroutineStart: CoroutineStart = CoroutineStart.DEFAULT,
    crossinline zipper: suspend (T1, T2) -> R,
): Deferred<R> =
    CoroutineScope(currentCoroutineContext()).async(start = coroutineStart) {
        zipper(src1.await(), src2.await())
    }

/** [zip]과 동일하게 호출자 코루틴의 자식으로 두 결과를 결합합니다. */
suspend inline fun <T1, T2, R> Deferred<T1>.zipWith(
    other: Deferred<T2>,
    coroutineStart: CoroutineStart = CoroutineStart.DEFAULT,
    crossinline zipper: suspend (T1, T2) -> R,
): Deferred<R> =
    zip(this, other, coroutineStart, zipper)


/**
 * `Deferred` 완료 값을 변환하는 새 `Deferred`를 생성합니다.
 *
 * ## 동작/계약
 * - 호출자 코루틴의 자식으로 실행합니다. LAZY 결과는 부모가 끝나기 전에 시작하거나 취소해야 합니다.
 * - 수신 `Deferred`를 `await()`한 뒤 `transform`을 적용합니다.
 * - 수신 `Deferred`의 실패/취소 또는 `transform` 예외는 그대로 전파됩니다.
 *
 * ```kotlin
 * val out = deferred.map { it * 10 }.await()
 * // out == deferred.await() * 10
 * ```
 * @param coroutineStart 반환 `Deferred`의 시작 모드입니다.
 * @param transform 완료 값을 변환하는 suspend 함수입니다.
 */
suspend inline fun <T, R> Deferred<T>.map(
    coroutineStart: CoroutineStart = CoroutineStart.DEFAULT,
    crossinline transform: suspend (T) -> R,
): Deferred<R> =
    CoroutineScope(currentCoroutineContext()).async(start = coroutineStart) {
        transform(this@map.await())
    }

/**
 * `Deferred<Collection<T>>`의 모든 원소를 `flatMap`으로 확장해 새 컬렉션으로 반환합니다.
 *
 * ## 동작/계약
 * - 호출자 코루틴의 자식으로 실행합니다. LAZY 결과는 부모가 끝나기 전에 시작하거나 취소해야 합니다.
 * - 수신 컬렉션을 `await()`한 뒤 각 원소에 `transform`을 적용하고 결과를 평탄화합니다.
 * - 반환 타입은 `List<R>`이지만 시그니처는 `Collection<R>`입니다.
 * - 수신 `Deferred` 실패/취소 또는 `transform` 예외는 그대로 전파됩니다.
 *
 * ```kotlin
 * val out = deferred.mapAll { listOf(it, it) }.await()
 * // out == 입력 원소별 Iterable을 평탄화한 컬렉션
 * ```
 */
suspend inline fun <K, T: Collection<K>, R> Deferred<T>.mapAll(
    coroutineStart: CoroutineStart = CoroutineStart.DEFAULT,
    crossinline transform: (K) -> Iterable<R>,
): Deferred<Collection<R>> =
    map(coroutineStart) { items -> items.flatMap { transform(it) } }

/**
 * `Deferred<Collection<T>>`의 각 원소를 1:1로 변환해 새 컬렉션으로 반환합니다.
 *
 * ## 동작/계약
 * - 호출자 코루틴의 자식으로 실행합니다. LAZY 결과는 부모가 끝나기 전에 시작하거나 취소해야 합니다.
 * - 수신 컬렉션을 `await()`한 뒤 `map`을 적용합니다.
 * - 반환 타입은 `List<R>`이지만 시그니처는 `Collection<R>`입니다.
 * - 수신 `Deferred` 실패/취소 또는 `transform` 예외는 그대로 전파됩니다.
 *
 * ```kotlin
 * val out = deferred.concatMap { it.toString() }.await()
 * // out == 입력 컬렉션과 같은 크기의 변환 결과 컬렉션
 * ```
 */
suspend inline fun <K, T: Collection<K>, R> Deferred<T>.concatMap(
    coroutineStart: CoroutineStart = CoroutineStart.DEFAULT,
    crossinline transform: (K) -> R,
): Deferred<Collection<R>> =
    map(coroutineStart) { items -> items.map { transform(it) } }

/**
 * 여러 `Deferred` 중 가장 먼저 완료된 값을 반환합니다.
 *
 * ## 동작/계약
 * - `args.requireNotEmpty("args")`로 빈 입력을 허용하지 않습니다.
 * - 값/실패/취소를 포함해 가장 먼저 종료된 `Deferred`의 결과를 그대로 재현합니다.
 * - 나머지 `Deferred`는 취소하지 않고 그대로 둡니다.
 *
 * ```kotlin
 * val winner = awaitAny(d1, d2, d3)
 * // winner == 가장 먼저 완료된 Deferred 값
 * ```
 * @param args 대기할 `Deferred` 목록입니다. 최소 1개 이상이어야 합니다.
 */
suspend fun <T> awaitAny(vararg args: Deferred<T>): T {
    args.requireNotEmpty("args")
    return select { args.forEach { arg -> arg.onAwait { it } } }
}

/**
 * 컬렉션 확장 버전의 [awaitAny]입니다.
 *
 * ## 동작/계약
 * - `requireNotEmpty("deferreds")`로 빈 컬렉션 입력을 허용하지 않습니다.
 * - 원소가 1개면 바로 `await()`하여 반환합니다.
 * - 원소가 여러 개면 값/실패/취소를 포함해 가장 먼저 종료된 결과를 그대로 재현합니다.
 *
 * ```kotlin
 * val winner = deferreds.awaitAny()
 * // winner == 가장 먼저 완료된 Deferred 값
 * ```
 */
suspend fun <T> Collection<Deferred<T>>.awaitAny(): T {
    requireNotEmpty("deferreds")
    if (size == 1) {
        return first().await()
    }
    return select { forEach { item -> item.onAwait { it } } }
}

/**
 * 가장 먼저 완료된 값을 반환하고 나머지 `Deferred`를 취소합니다.
 *
 * ## 동작/계약
 * - `requireNotEmpty("deferreds")`로 빈 컬렉션 입력을 허용하지 않습니다.
 * - 원소가 1개면 취소 없이 바로 `await()` 값을 반환합니다.
 * - 원소가 여러 개면 값/실패/취소를 포함해 가장 먼저 종료된 `Deferred`를 winner로 간주합니다.
 * - winner 결과를 반환하거나 다시 던지기 전에 나머지 `Deferred`에는 `cancel()`을 시도합니다.
 *
 * ```kotlin
 * val winner = deferreds.awaitAnyAndCancelOthers()
 * // winner == 가장 먼저 완료된 Deferred 값
 * ```
 */
suspend fun <T> Collection<Deferred<T>>.awaitAnyAndCancelOthers(): T {
    requireNotEmpty("deferreds")
    if (size == 1) {
        return first().await()
    }
    val deferreds = toList()
    val firstFinished = coroutineScope {
        val signals = deferreds.mapIndexed { index, deferred ->
            async(start = CoroutineStart.UNDISPATCHED) {
                val result = runCatching { deferred.await() }
                    .onFailure { e ->
                        if (e is CancellationException) {
                            currentCoroutineContext().ensureActive()
                        }
                    }
                IndexedValue(index, result)
            }
        }
        val winner = signals.awaitAny()
        signals.forEachIndexed { index, signal ->
            if (index != winner.index) {
                signal.cancel()
            }
        }
        winner
    }
    deferreds.forEachIndexed { index, deferred ->
        if (index != firstFinished.index) {
            runCatching { deferred.cancel() }
        }
    }
    return firstFinished.value.getOrThrow()
}

/**
 * 지정한 시간 동안 `Deferred`의 결과를 기다립니다. 기본 대기 시간은 5초입니다.
 *
 * 시간이 지나면 waiter에 `TimeoutCancellationException`을 전달합니다. 원본 `Deferred`를 직접
 * 취소하지 않으므로 작업은 계속 실행될 수 있습니다. 원본 실패와 호출자 취소는 그대로 전파됩니다.
 *
 * @param timeout 결과를 기다릴 최대 시간입니다.
 * @return 원본 `Deferred`가 완료한 값입니다.
 */
suspend fun <T> Deferred<T>.awaitUntil(timeout: kotlin.time.Duration = 5.seconds): T =
    withTimeout(timeout) { await() }

/**
 * 지정한 시간 동안 `Deferred`의 결과를 기다리고, 시간이 지나면 `null`을 반환합니다.
 * 기본 대기 시간은 5초입니다.
 *
 * 실제 결과가 `null`일 수 있으므로 반환된 `null`만으로 원본 값과 timeout을 구분할 수 없습니다.
 * timeout은 waiter에만 적용되며 원본 `Deferred`를 직접 취소하지 않습니다. 원본 실패와 호출자
 * 취소는 그대로 전파됩니다.
 *
 * @param timeout 결과를 기다릴 최대 시간입니다.
 * @return 원본 값 또는 timeout 시 `null`입니다.
 */
suspend fun <T> Deferred<T>.awaitUntilOrNull(timeout: kotlin.time.Duration = 5.seconds): T? =
    withTimeoutOrNull(timeout) { await() }

suspend fun <T> Collection<Deferred<T>>.awaitAllUntil(timeout: kotlin.time.Duration = 5.seconds): List<T> =
    withTimeout(timeout) { awaitAll() }

suspend fun <T> Collection<Deferred<T>>.awaitAllUntilOrNull(timeout: kotlin.time.Duration = 5.seconds): List<T>? =
    withTimeoutOrNull(timeout) { awaitAll() }
