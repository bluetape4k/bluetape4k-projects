package io.bluetape4k.coroutines.flow.extensions

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch

/**
 * 여러 Flow를 동시에 수집해 도착 순서대로 병합합니다.
 *
 * ## 동작/계약
 * - 각 source를 별도 코루틴에서 수집하고, 도착한 값을 공용 큐에 넣어 하류로 방출합니다.
 * - source 간 상대 순서는 보장하지 않지만, 개별 source 내부 순서는 유지됩니다.
 * - 내부 Flow가 스스로 취소되면 원인을 전파하고 다른 소스 수집도 취소합니다.
 * - 모든 source가 끝나고 큐가 비면 종료됩니다.
 * - 기본 공유 버퍼는 64개이며 가득 차면 생산자가 대기합니다. 인접한 buffer 연산자는 채널과 결합될 수 있습니다.
 *
 * ```kotlin
 * val result = listOf(flowOf(1, 3), flowOf(2, 4)).merge().toList()
 * // result는 [1, 2, 3, 4] 또는 [1, 3, 2, 4] 등 도착 순서에 따름
 * ```
 */
fun <T: Any> Iterable<Flow<T>>.merge(): Flow<T> = mergeInternal(this.toList())

/**
 * 여러 Flow를 동시에 수집해 도착 순서대로 병합합니다.
 *
 * ## 동작/계약
 * - vararg 입력을 리스트로 변환한 뒤 [mergeInternal]에 위임합니다.
 * - 입력이 비어 있으면 아무 값도 방출하지 않고 완료됩니다.
 *
 * @param sources 병합할 source Flow 목록입니다.
 */
fun <T: Any> merge(vararg sources: Flow<T>): Flow<T> = mergeInternal(sources.asList())

internal fun <T: Any> mergeInternal(sources: List<Flow<T>>): Flow<T> = channelFlow {
    sources.forEach { source ->
        launch {
            this@channelFlow.propagateInnerCancellation {
                source.collect { send(it) }
            }
        }
    }
}.buffer(EAGER_FLOW_BUFFER_CAPACITY)
