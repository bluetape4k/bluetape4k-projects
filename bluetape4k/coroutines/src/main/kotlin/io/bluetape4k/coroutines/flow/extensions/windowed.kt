package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.support.requireGe
import io.bluetape4k.support.requireGt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * 고정 크기/간격으로 이동하는 윈도우 리스트를 생성합니다.
 *
 * ## 동작/계약
 * - `size > 0`, `step > 0`, `size >= step`을 검증하며 위반 시 예외가 발생합니다.
 * - 윈도우가 가득 차면 방출 후 `step`만큼 앞부분을 버리고 다음 윈도우를 만듭니다.
 * - `partialWindow=true`면 마지막 불완전 윈도우도 추가 방출합니다.
 *   단, `step < size`이면 남은 요소들이 `step` 간격으로 여러 개의 부분 윈도우로 방출될 수 있습니다.
 *   예) `size=3, step=1`, 잔여 요소=[4,5] → `[4,5]`, `[5]` 두 개 방출.
 * - 첫 원소가 도착하면 버퍼를 만들고 입력에 맞춰 확장합니다.
 * - 각 윈도우는 독립된 `ArrayList`로 방출하며 이후에 변경하지 않습니다.
 *
 * ```kotlin
 * val result = flowOf(1, 2, 3, 4).windowed(size = 3, step = 2, partialWindow = true).toList()
 * // result == [[1, 2, 3], [3, 4]]
 * ```
 *
 * @param size 윈도우 크기입니다. 0 이하면 예외가 발생합니다.
 * @param step 윈도우 이동 간격입니다. 0 이하면 예외가 발생하며 `size`보다 클 수 없습니다.
 * @param partialWindow 마지막 불완전 윈도우 방출 여부입니다.
 */
fun <T> Flow<T>.windowed(size: Int, step: Int = 1, partialWindow: Boolean = false): Flow<List<T>> =
    windowedInternal(size, step, partialWindow)

/**
 * [windowed] 결과를 `Flow<T>` 윈도우로 변환해 방출합니다.
 *
 * ## 동작/계약
 * - 윈도우 생성 규칙은 [windowed]와 동일합니다.
 * - 각 리스트 윈도우를 `asFlow()`로 감싼 새 Flow를 방출합니다.
 * - 윈도우 수만큼 추가 Flow 객체가 생성됩니다.
 *
 * ```kotlin
 * val windows = flowOf(1, 2, 3).windowedFlow(size = 2, step = 1, partialWindow = false)
 * // windows는 [1,2], [2,3] 두 개의 Flow를 방출
 * ```
 *
 * @param size 윈도우 크기입니다.
 * @param step 윈도우 이동 간격입니다.
 * @param partialWindow 마지막 불완전 윈도우 방출 여부입니다.
 */
fun <T> Flow<T>.windowedFlow(size: Int, step: Int, partialWindow: Boolean = false): Flow<Flow<T>> =
    windowedInternal(size, step, partialWindow).map { it.asFlow() }

private const val MAX_INITIAL_WINDOW_CAPACITY = 1024

private fun <T> Flow<T>.windowedInternal(
    size: Int,
    step: Int = 1,
    partialWindow: Boolean = false,
): Flow<List<T>> = flow {
    size.requireGt(0, "size")
    step.requireGt(0, "step")
    size.requireGe(step, "step")

    var elements: ArrayList<T>? = null
    this@windowedInternal.collect { element ->
        val previous = elements
        // 다음 원소가 도착해야 방출한 창을 복사한다. 짧은 입력은 크기 전체를 미리 할당하지 않는다.
        val window = when {
            previous == null      -> ArrayList<T>(minOf(size, MAX_INITIAL_WINDOW_CAPACITY))
            previous.size == size -> previous.copyWindow(step, size)
            else                  -> previous
        }
        window.add(element)
        elements = window
        if (window.size == size) emit(window)
    }

    if (partialWindow) {
        val last = elements ?: return@flow
        if (last.size < size) emit(last)
        for (start in step until last.size step step) {
            emit(last.copyWindow(start, last.size - start))
        }
    }
}

private fun <T> List<T>.copyWindow(start: Int, capacity: Int): ArrayList<T> {
    val window = ArrayList<T>(capacity)
    for (index in start until size) {
        window.add(this[index])
    }
    return window
}
