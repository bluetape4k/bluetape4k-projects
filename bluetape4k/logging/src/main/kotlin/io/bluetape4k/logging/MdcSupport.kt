package io.bluetape4k.logging

import org.slf4j.MDC
import java.util.*

/**
 * 단일 키-값을 MDC에 적용한 범위 안에서 블록을 실행합니다.
 *
 * ## 동작/계약
 * - 값이 `null`이면 MDC를 건드리지 않고 블록만 실행합니다.
 * - `restorePrevious=true`면 기존 값을 복원하고, `false`면 스코프 종료 시 키를 제거합니다.
 * - 내부적으로 `MDC.putCloseable(...).use { ... }`를 사용해 범위 적용합니다.
 *
 * ```kotlin
 * withLoggingContext("traceId" to "t-1") {
 *   // MDC["traceId"] == "t-1"
 * }
 * ```
 *
 * @param pair MDC에 적용할 키-값입니다.
 * @param restorePrevious 이전 값을 복원할지 여부입니다.
 * @param block MDC가 적용된 상태에서 실행할 코드입니다.
 */
inline fun <T> withLoggingContext(
    pair: Pair<String, Any?>,
    restorePrevious: Boolean = true,
    block: () -> T,
): T = when {
    pair.second == null -> block()
    !restorePrevious -> MDC.putCloseable(pair.first, pair.second.toString()).use { block() }
    else             -> {
        val prevValue = MDC.get(pair.first)
        try {
            MDC.putCloseable(pair.first, pair.second.toString()).use { block() }
        } finally {
            prevValue?.let { MDC.put(pair.first, it) }
        }
    }
}

/**
 * 여러 키-값을 MDC에 적용한 범위 안에서 블록을 실행합니다.
 *
 * ## 동작/계약
 * - `null`을 무시하고 같은 키의 마지막 유효 값을 적용합니다.
 * - 중복 키를 먼저 정리한 후 마지막 유효 값만 문자열로 변환합니다.
 *
 * ```kotlin
 * withLoggingContext("traceId" to "t-1", "userId" to 10L) {
 *   // 두 키가 MDC에 적용됨
 * }
 * ```
 *
 * @param pairs MDC에 적용할 키-값 목록입니다.
 * @param restorePrevious 이전 값을 복원할지 여부입니다.
 * @param block MDC가 적용된 상태에서 실행할 코드입니다.
 */
inline fun <T> withLoggingContext(
    vararg pairs: Pair<String, Any?>,
    restorePrevious: Boolean = true,
    block: () -> T,
): T = when (pairs.size) {
    0 -> block()
    1 -> withMdcValue(pairs[0].first, pairs[0].second, restorePrevious, block)
    else -> {
        val values = LinkedHashMap<String, Any>()
        for ((key, value) in pairs) {
            if (value != null) values[key] = value
        }
        withLoggingContext(values, restorePrevious, block)
    }
}

/**
 * 맵 형태 MDC 값을 적용한 범위 안에서 블록을 실행합니다.
 *
 * ## 동작/계약
 * - `null` 값 항목은 적용하지 않습니다. 모든 값의 문자열 변환을 마친 뒤 MDC를 변경합니다.
 * - 블록 종료 시 각 키를 이전 값으로 복원하거나 제거합니다.
 * - 한 키의 복원이 실패해도 나머지 키를 계속 정리합니다.
 *
 * ```kotlin
 * withLoggingContext(mapOf("traceId" to "t-1")) {
 *   // MDC["traceId"] == "t-1"
 * }
 * ```
 *
 * @param map MDC에 적용할 키-값 맵입니다.
 * @param restorePrevious 이전 값을 복원할지 여부입니다.
 * @param block MDC가 적용된 상태에서 실행할 코드입니다.
 */
inline fun <T> withLoggingContext(
    map: Map<String, Any?>,
    restorePrevious: Boolean = true,
    block: () -> T,
): T = when (map.size) {
    0 -> block()
    1 -> {
        val (key, value) = map.entries.first()
        withMdcValue(key, value, restorePrevious, block)
    }
    else -> {
        val entries = applyMdcValues(map, restorePrevious)
        try {
            block()
        } finally {
            restoreMdcValues(entries)
        }
    }
}

@PublishedApi
internal fun Map<String, Any?>.toMdcValues(): Map<String, String> = buildMap {
    this@toMdcValues.forEach { (key, value) ->
        if (value != null) put(key, value.toString())
    }
}

private fun immutableMdcCopy(context: Map<String, String>): Map<String, String> =
    Collections.unmodifiableMap(LinkedHashMap(context))

/**
 * 현재 thread의 MDC 전체를 caller와 분리된 읽기 전용 MDC map으로 복사합니다.
 *
 * MDC에는 정제된 비밀이 아닌 식별자만 넣으세요. 이 함수는 raw token, header, payload를
 * 검증하거나 가리지 않고 그대로 복사합니다. 비용은 MDC 항목 수에 비례하므로
 * context는 작은 low-cardinality 식별자 집합으로 유지하세요.
 */
fun captureMdcContext(): Map<String, String> =
    MDC.getCopyOfContextMap()?.let(::immutableMdcCopy) ?: emptyMap()

private fun replaceMdcContext(context: Map<String, String>) {
    if (context.isEmpty()) {
        MDC.clear()
    } else {
        MDC.setContextMap(context)
    }
}

/**
 * 전체 MDC를 [context]로 대체한 범위에서 [block]을 실행합니다.
 *
 * 전달 map은 적용 전에 다시 복사합니다. 빈 map은 범위 안의 MDC를 clear하며, 정상 반환과
 * 예외 모두 범위 진입 전 전체 MDC를 복원합니다. 빈 map을 no-op으로 처리하고 key별로
 * 병합하는 [withLoggingContext]와는 다른 전체 대체 계약입니다.
 *
 * @param context 범위 안에서 사용할 전체 MDC map
 * @param block MDC가 대체된 상태에서 실행할 코드
 */
fun <T> withMdcContext(context: Map<String, String>, block: () -> T): T =
    withMdcSnapshot(immutableMdcCopy(context), block)

/** MDC에서 직접 복사해 외부에 노출하지 않은 스냅샷을 적용한다. */
internal inline fun <T> withMdcSnapshot(context: Map<String, String>, block: () -> T): T {
    val previous = MDC.getCopyOfContextMap().orEmpty()
    return try {
        replaceMdcContext(context)
        block()
    } finally {
        replaceMdcContext(previous)
    }
}
