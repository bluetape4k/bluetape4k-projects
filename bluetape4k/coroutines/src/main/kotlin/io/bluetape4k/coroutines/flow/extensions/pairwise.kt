package io.bluetape4k.coroutines.flow.extensions

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * 인접한 두 요소를 `Pair`로 묶어 방출합니다.
 *
 * ## 동작/계약
 * - 이전 원소와 현재 원소로 `(a, b)`를 생성합니다.
 * - 요소가 2개 미만이면 빈 Flow를 반환합니다.
 *
 * ```kotlin
 * val result = flowOf(1, 2, 3).pairwise().toList()
 * // result == [(1, 2), (2, 3)]
 * ```
 */
fun <T> Flow<T>.pairwise(): Flow<Pair<T, T>> =
    pairwiseInternal { a, b -> a to b }

/**
 * 인접한 두 요소에 변환 함수를 적용해 방출합니다.
 *
 * ## 동작/계약
 * - 요소가 2개 미만이면 transform이 호출되지 않습니다.
 * - 변환 결과가 null인 쌍은 방출하지 않습니다.
 * - 호출 순서는 원소 순서를 유지한 인접 쌍 순서입니다.
 *
 * ```kotlin
 * val result = flowOf(1, 2, 3).pairwise { a, b -> a + b }.toList()
 * // result == [3, 5]
 * ```
 *
 * @param transform 인접한 두 값을 결과값으로 변환하는 함수입니다.
 */
fun <T, R> Flow<T>.pairwise(transform: suspend (a: T, b: T) -> R): Flow<R> =
    pairwiseInternal(transform)

private fun <T, R> Flow<T>.pairwiseInternal(transform: suspend (a: T, b: T) -> R): Flow<R> =
    flow {
        var hasPrevious = false
        var previous: T? = null
        this@pairwiseInternal.collect { current ->
            if (hasPrevious) {
                // 이전 원소는 T로 저장했으며 null도 유효한 원소다.
                @Suppress("UNCHECKED_CAST")
                val result = transform(previous as T, current)
                if (result != null) emit(result)
            }
            previous = current
            hasPrevious = true
        }
    }
