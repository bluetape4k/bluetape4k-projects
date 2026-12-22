package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.support.requireZeroOrPositiveNumber
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.associateByTo

/**
 * [keySelector]로 얻은 키가 모두 고유한지 확인하며 유한한 Flow를 입력 순서대로 수집합니다.
 * 키와 값이 모두 같아도 두 번째 키에서 수집을 중단합니다. `null`도 하나의 키로 취급합니다.
 *
 * ```kotlin
 * val byLength = flowOf("a", "bb").associateByUnique { it.length }
 * // {1=a, 2=bb}
 * ```
 *
 * @throws IllegalArgumentException 중복 키가 발생한 경우
 */
suspend fun <T, K> Flow<T>.associateByUnique(keySelector: suspend (T) -> K): Map<K, T> {
    val result = linkedMapOf<K, T>()
    return associateByTo(result) { element ->
        val key = keySelector(element)
        require(key !in result) { "Duplicate key in associateByUnique" }
        key
    }
}

/**
 * 각 원소의 키와 값을 한 번씩 계산하고 같은 키의 값을 수신 순서대로 병합합니다.
 * 첫 값은 그대로 저장합니다. 이후에는 누적값이 `null`이어도 [merge]에 누적값과 새 값을 차례로 전달합니다.
 * 결과는 키가 처음 등장한 순서를 유지하며 Flow가 정상 종료될 때 반환됩니다.
 *
 * ```kotlin
 * val totals = flowOf("A" to 2, "A" to 3)
 *     .associateByMerging({ it.first }, { it.second }) { sum, amount -> sum + amount }
 * // {A=5}
 * ```
 */
suspend fun <T, K, V> Flow<T>.associateByMerging(
    keySelector: suspend (T) -> K,
    valueTransform: suspend (T) -> V,
    merge: suspend (previous: V, current: V) -> V,
): Map<K, V> {
    val result = linkedMapOf<K, V>()
    collect { element ->
        val key = keySelector(element)
        val value = valueTransform(element)
        result[key] = if (key in result) merge(result.getValue(key), value) else value
    }
    return result
}

/**
 * 고유 키를 최대 [maxKeys]개까지 수집합니다. 같은 키는 처음 등장한 위치에서 마지막 값으로 갱신합니다.
 * 상한에 도달해도 기존 키를 갱신할 수 있으므로 같은 키가 무한히 반복되면 수집이 끝나지 않습니다.
 *
 * ```kotlin
 * val latest = flowOf("A" to 1, "B" to 2, "A" to 3).toMapBounded(maxKeys = 2)
 * // {A=3, B=2}
 * ```
 *
 * @throws IllegalArgumentException [maxKeys]가 음수인 경우
 * @throws IllegalStateException 새 키를 추가하면 상한을 초과하는 경우
 */
suspend fun <K, V> Flow<Pair<K, V>>.toMapBounded(maxKeys: Int): Map<K, V> {
    maxKeys.requireZeroOrPositiveNumber("maxKeys")
    val result = linkedMapOf<K, V>()
    return associateByTo(result, { (key, _) ->
        check(result.size < maxKeys || key in result) { "Flow exceeds maxKeys=$maxKeys" }
        key
    }, { it.second })
}
