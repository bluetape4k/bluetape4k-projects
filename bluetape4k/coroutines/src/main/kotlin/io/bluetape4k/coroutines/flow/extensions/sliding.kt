package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.support.requireGt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * 한 칸씩 이동하는 슬라이딩 윈도우를 생성합니다.
 *
 * ## 동작/계약
 * - 내부적으로 `windowed(size, step = 1, partialWindow)`에 위임합니다.
 * - `size` 검증/예외 규칙은 `windowed` 구현을 따릅니다.
 * - 각 윈도우는 `List`로 할당되어 방출됩니다.
 *
 * ```kotlin
 * val result = flowOf(1, 2, 3).sliding(2).toList()
 * // result == [[1, 2], [2, 3], [3]]
 * ```
 *
 * @param size 윈도우 크기입니다.
 * @param partialWindow 마지막 불완전 윈도우 방출 여부입니다.
 */
fun <T> Flow<T>.sliding(size: Int, partialWindow: Boolean = true): Flow<List<T>> =
    windowed(size, 1, partialWindow)

/**
 * 고정 크기 버퍼를 유지하며 매 요소마다 현재 버퍼 스냅샷을 방출합니다.
 *
 * ## 동작/계약
 * - `size.requireGt(1, "size")`를 검증하며 1 이하면 예외가 발생합니다.
 * - 버퍼가 가득 차면 가장 오래된 요소를 제거하고 새 요소를 추가합니다.
 * - 수집 종료 후 버퍼를 한 칸씩 비우며 남은 창을 추가 방출합니다.
 *
 * ```kotlin
 * val result = flowOf(1, 2, 3).bufferedSliding(2).toList()
 * // result == [[1], [1, 2], [2, 3], [3]]
 * ```
 *
 * @param size 내부 버퍼 크기입니다. 1 이하면 예외가 발생합니다.
 */
fun <T> Flow<T>.bufferedSliding(size: Int): Flow<List<T>> = flow {
    size.requireGt(1, "size")
    var window = SlidingSnapshot<T>()
    this@bufferedSliding.collect { element ->
        window = window.append(element, size)
        emit(window)
    }

    while (window.size > 1) {
        window = window.dropFirst()
        emit(window)
    }
}

/** 방출한 배열을 읽기 전용으로 유지하고 다음 창을 만들 때 필요한 구간만 한 번 복사한다. */
private class SlidingSnapshot<T>(
    private val values: Array<Any?> = emptyArray(),
): AbstractList<T>(), RandomAccess {
    override val size: Int get() = values.size

    @Suppress("UNCHECKED_CAST")
    override fun get(index: Int): T = values[index] as T

    fun append(value: T, capacity: Int): SlidingSnapshot<T> {
        val start = if (size == capacity) 1 else 0
        // copyOfRange는 끝 인덱스가 배열 길이보다 크면 마지막 칸을 null로 채운다.
        val next = java.util.Arrays.copyOfRange(values, start, size + 1)
        next[next.lastIndex] = value
        return SlidingSnapshot(next)
    }

    fun dropFirst(): SlidingSnapshot<T> = SlidingSnapshot(values.copyOfRange(1, size))
}
