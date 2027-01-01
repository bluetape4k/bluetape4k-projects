package io.bluetape4k.logging.coroutines

import io.bluetape4k.logging.toMdcValues
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.slf4j.MDCContext
import kotlinx.coroutines.withContext
import org.slf4j.MDC

/**
 * 코루틴 컨텍스트에서 단일 MDC 키-값을 적용한 뒤 블록을 실행합니다.
 *
 * ## 동작/계약
 * - 내부적으로 `mapOf(pair)` 오버로드에 위임합니다.
 * - `restorePrevious`는 MDC 복원 전략에 동일하게 전달됩니다.
 *
 * ```kotlin
 * withCoroutineLoggingContext("traceId" to "t-1") {
 *   // MDC에 traceId=t-1 적용된 상태로 실행
 * }
 * ```
 *
 * @param pair MDC에 적용할 키-값입니다.
 * @param restorePrevious 기존 MDC 값을 복원할지 여부입니다.
 * @param block MDC가 적용된 코루틴 블록입니다.
 */
suspend inline fun <T> withCoroutineLoggingContext(
    pair: Pair<String, Any?>,
    restorePrevious: Boolean = true,
    crossinline block: suspend CoroutineScope.() -> T,
): T =
    withCoroutineLoggingContext(mapOf(pair), restorePrevious) { block(this) }

/**
 * 코루틴 컨텍스트에서 여러 MDC 키-값을 적용한 뒤 블록을 실행합니다.
 *
 * ## 동작/계약
 * - `null`을 무시하고 같은 키의 마지막 유효 값을 적용합니다.
 *
 * ```kotlin
 * withCoroutineLoggingContext("traceId" to "t-1", "userId" to "u-42") {
 *   // MDC에 traceId, userId 적용된 상태로 실행
 * }
 * ```
 *
 * @param pairs MDC에 적용할 키-값 목록입니다.
 * @param restorePrevious 기존 MDC 값을 복원할지 여부입니다.
 * @param block MDC가 적용된 코루틴 블록입니다.
 */
suspend inline fun <T> withCoroutineLoggingContext(
    vararg pairs: Pair<String, Any?>,
    restorePrevious: Boolean = true,
    crossinline block: suspend CoroutineScope.() -> T,
): T =
    withCoroutineLoggingContext(pairs.filter { it.second != null }.toMap(), restorePrevious, block)

/**
 * 코루틴 컨텍스트에서 MDC를 적용한 뒤 블록을 실행합니다.
 *
 * ## 동작/계약
 * - 호출자의 MDC와 변환을 마친 값을 합쳐 코루틴 재개 및 자식 실행에 전달합니다.
 * - 종료 시 호출자의 MDC를 복원합니다. 복원을 끄면 현재 스레드에서 적용한 키를 제거합니다.
 * - 상위 MDCContext가 있으면 이후 재개 시 해당 스냅샷이 다시 적용됩니다.
 *
 * ```kotlin
 * withCoroutineLoggingContext(mapOf("traceId" to "t-1")) {
 *   // MDCContext와 함께 실행
 * }
 * ```
 *
 * @param map MDC에 적용할 키-값 맵입니다.
 * @param restorePrevious 기존 MDC 값을 복원할지 여부입니다.
 * @param block MDC가 적용된 코루틴 블록입니다.
 */
suspend inline fun <T> withCoroutineLoggingContext(
    map: Map<String, Any?>,
    restorePrevious: Boolean = true,
    crossinline block: suspend CoroutineScope.() -> T,
): T {
    val values = map.toMdcValues()
    val context = MDC.getCopyOfContextMap().orEmpty() + values
    return try {
        withContext(MDCContext(context)) { block() }
    } finally {
        if (!restorePrevious) {
            values.keys.forEach { MDC.remove(it) }
        }
    }
}
