package io.bluetape4k.coroutines.flow.extensions

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore

/**
 * inner Flow를 eager하게 동시 수집하되 결과는 source 순서대로 연결(concat)해 방출합니다.
 *
 * ## 동작/계약
 * - source 요소마다 `transform`을 즉시 실행해 inner 수집 코루틴을 시작합니다.
 * - inner 수집은 동시 실행되지만 출력은 source 순서의 큐를 순차 비우며 방출합니다.
 * - 각 내부 Flow는 최대 64개 값을 보관합니다. 작업 수까지 제한하려면 `concatMapEager(maxConcurrency, bufferCapacity, transform)`을 사용합니다.
 * - 내부 Flow가 스스로 취소되면 원래 취소 원인을 전파하고 형제 작업도 취소합니다.
 *
 * ```kotlin
 * val out = flowOf(1, 2).concatMapEager { v -> flowOf(v, v * 10) }.toList()
 * // out == [1, 10, 2, 20]
 * ```
 *
 * @param transform source 값을 inner Flow로 변환하는 함수입니다.
 */
fun <T: Any, R: Any> Flow<T>.concatMapEager(transform: suspend (T) -> Flow<R>): Flow<R> =
    concatMapEagerInternal(transform)

/**
 * inner Flow를 eager하게 수집하되 동시 inner 수와 inner별 출력 queue 용량을 제한합니다.
 *
 * ## 동작/계약
 * - 출력 대기 중인 채널을 포함해 최대 [maxConcurrency]개까지 내부 Flow를 시작합니다.
 * - 각 inner는 [bufferCapacity] 용량의 `Channel`을 사용하며, queue가 가득 차면
 *   inner producer가 suspend됩니다. `0`은 rendezvous queue입니다.
 * - downstream 방출은 source 순서를 유지합니다. 앞선 inner가 느려도 뒤 inner의
 *   값은 자신의 bounded queue까지만 누적됩니다.
 * - 변환 또는 내부 수집이 실패하거나 취소되면 원인을 전파하고 나머지 수집 작업을 취소합니다.
 *
 * ```kotlin
 * val out = source.concatMapEager(maxConcurrency = 4, bufferCapacity = 8) { load(it) }
 *     .toList()
 * ```
 *
 * @param maxConcurrency 동시에 수집할 inner Flow의 최대 개수입니다.
 * @param bufferCapacity inner별 출력 queue의 최대 용량입니다.
 * @param transform source 값을 inner Flow로 변환하는 함수입니다.
 */
fun <T: Any, R: Any> Flow<T>.concatMapEager(
    maxConcurrency: Int,
    bufferCapacity: Int = maxConcurrency,
    transform: suspend (T) -> Flow<R>,
): Flow<R> {
    require(maxConcurrency > 0) { "maxConcurrency must be positive" }
    require(bufferCapacity >= 0) { "bufferCapacity must be non-negative" }
    return collectEagerly(maxConcurrency, bufferCapacity, CoroutineStart.DEFAULT, transform)
}

internal fun <T: Any, R: Any> Flow<T>.concatMapEagerInternal(
    transform: suspend (T) -> Flow<R>,
): Flow<R> = collectEagerly(null, EAGER_FLOW_BUFFER_CAPACITY, CoroutineStart.DEFAULT, transform)

internal fun <T: Any, R: Any> Flow<T>.collectEagerly(
    maxConcurrency: Int?,
    bufferCapacity: Int,
    start: CoroutineStart,
    transform: suspend (T) -> Flow<R>,
): Flow<R> = channelFlow {
    // 기본형은 모든 내부 Flow를 미리 시작하므로 채널 목록의 크기는 제한하지 않는다.
    val pending = Channel<Channel<R>>(maxConcurrency ?: Channel.UNLIMITED)
    val permits = maxConcurrency?.let { Semaphore(it) }
    launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            this@channelFlow.propagateInnerCancellation {
                collect { item ->
                    ensureActive()
                    permits?.acquire()
                    val inner = transform(item)
                    val values = Channel<R>(bufferCapacity)
                    pending.send(values)
                    launch(start = start) {
                        this@channelFlow.collectInner(inner, values)
                    }
                }
            }
        } finally {
            pending.close()
        }
    }
    for (values in pending) {
        for (value in values) send(value)
        // 수집이 끝나도 출력 순서를 기다리는 채널은 동시성 한도에 포함한다.
        permits?.release()
    }
}

private suspend fun <R: Any> CoroutineScope.collectInner(inner: Flow<R>, values: Channel<R>) {
    try {
        propagateInnerCancellation {
            inner.collect { values.send(it) }
        }
    } finally {
        values.close()
    }
}
