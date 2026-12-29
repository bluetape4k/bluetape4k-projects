package io.bluetape4k.coroutines.flow.extensions

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow


/**
 * `start`부터 `count`개 Int를 순차 방출하는 Flow를 생성합니다.
 *
 * ## 동작/계약
 * - `count <= 0`이면 빈 Flow를 반환합니다.
 * - 수신 객체를 변경하지 않고 새 cold Flow를 반환합니다.
 *
 * ```kotlin
 * val out = flowRangeOf(0, 3).toList()
 * // out == [0, 1, 2]
 * ```
 * @param start 시작 값입니다.
 * @param count 방출할 요소 개수입니다.
 * @throws IllegalArgumentException 마지막 값이 자료형의 최댓값을 넘으면 생성 시 발생합니다.
 */
@JvmName("flowRangeOfInt")
fun flowRangeOf(start: Int, count: Int): Flow<Int> {
    if (count <= 0) return emptyFlow()
    val offset = count - 1
    require(start <= Int.MAX_VALUE - offset) { "Range exceeds Int.MAX_VALUE: start=$start, count=$count" }
    return (start..(start + offset)).asFlow()
}

/**
 * `start`부터 `count`개 Long을 순차 방출하는 Flow를 생성합니다.
 *
 * ## 동작/계약
 * - `count <= 0`이면 빈 Flow를 반환합니다.
 * - 수신 객체를 변경하지 않고 새 cold Flow를 반환합니다.
 *
 * ```kotlin
 * val out = flowRangeOf(0L, 3).toList()
 * // out == [0L, 1L, 2L]
 * ```
 * @param start 시작 값입니다.
 * @param count 방출할 요소 개수입니다.
 * @throws IllegalArgumentException 마지막 값이 자료형의 최댓값을 넘으면 생성 시 발생합니다.
 */
@JvmName("flowRangeOfLong")
fun flowRangeOf(start: Long, count: Int): Flow<Long> {
    if (count <= 0) return emptyFlow()
    val offset = count - 1
    require(start <= Long.MAX_VALUE - offset) { "Range exceeds Long.MAX_VALUE: start=$start, count=$count" }
    return (start..(start + offset)).asFlow()
}

/**
 * [flowRangeOf] Int 오버로드의 별칭입니다.
 *
 * ## 동작/계약
 * - 동작은 [flowRangeOf](`Int`, `Int`)와 동일합니다.
 * - `count <= 0`이면 빈 Flow를 반환합니다.
 * - 새 cold Flow를 반환합니다.
 *
 * ```kotlin
 * val out = flowRangeInt(0, 3).toList()
 * // out == [0, 1, 2]
 * ```
 * @param start 시작 값입니다.
 * @param count 방출할 요소 개수입니다.
 * @throws IllegalArgumentException 마지막 값이 자료형의 최댓값을 넘으면 생성 시 발생합니다.
 */
fun flowRangeInt(start: Int, count: Int): Flow<Int> = flowRangeOf(start, count)

/**
 * [flowRangeOf] Long 오버로드의 별칭입니다.
 *
 * ## 동작/계약
 * - 동작은 [flowRangeOf](`Long`, `Int`)와 동일합니다.
 * - `count <= 0`이면 빈 Flow를 반환합니다.
 * - 새 cold Flow를 반환합니다.
 *
 * ```kotlin
 * val out = flowRangeLong(0L, 3).toList()
 * // out == [0L, 1L, 2L]
 * ```
 * @param start 시작 값입니다.
 * @param count 방출할 요소 개수입니다.
 * @throws IllegalArgumentException 마지막 값이 자료형의 최댓값을 넘으면 생성 시 발생합니다.
 */
fun flowRangeLong(start: Long, count: Int): Flow<Long> = flowRangeOf(start, count)

/**
 * [CharProgression]을 순차 방출하는 Flow로 변환합니다.
 *
 * ## 동작/계약
 * - progression 순서를 그대로 유지해 값을 방출합니다.
 * - 수신 progression을 변경하지 않고 새 cold Flow를 반환합니다.
 * - progression 크기에 비례해 순회 비용이 발생합니다.
 *
 * ```kotlin
 * val out = ('a'..'c').asFlow().toList()
 * // out == ['a', 'b', 'c']
 * ```
 */
fun CharProgression.asFlow(): Flow<Char> = flow {
    for (item in this@asFlow) {
        emit(item)
    }
}

/**
 * [IntProgression]을 순차 방출하는 Flow로 변환합니다.
 *
 * ## 동작/계약
 * - progression 순서를 그대로 유지해 값을 방출합니다.
 * - 수신 progression을 변경하지 않고 새 cold Flow를 반환합니다.
 * - progression 크기에 비례해 순회 비용이 발생합니다.
 *
 * ```kotlin
 * val out = (0..2).asFlow().toList()
 * // out == [0, 1, 2]
 * ```
 */
fun IntProgression.asFlow(): Flow<Int> = flow {
    for (item in this@asFlow) {
        emit(item)
    }
}

/**
 * [LongProgression]을 순차 방출하는 Flow로 변환합니다.
 *
 * ## 동작/계약
 * - progression 순서를 그대로 유지해 값을 방출합니다.
 * - 수신 progression을 변경하지 않고 새 cold Flow를 반환합니다.
 * - progression 크기에 비례해 순회 비용이 발생합니다.
 *
 * ```kotlin
 * val out = (0L..2L).asFlow().toList()
 * // out == [0L, 1L, 2L]
 * ```
 */
fun LongProgression.asFlow(): Flow<Long> = flow {
    for (item in this@asFlow) {
        emit(item)
    }
}
