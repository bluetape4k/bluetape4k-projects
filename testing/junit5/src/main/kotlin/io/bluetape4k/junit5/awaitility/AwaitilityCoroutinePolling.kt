@file:Suppress("MatchingDeclarationName")

package io.bluetape4k.junit5.awaitility

import kotlinx.coroutines.CancellationException
import org.awaitility.core.ConditionTimeoutException
import org.awaitility.core.ExceptionIgnorer
import org.awaitility.core.FailFastCondition
import org.awaitility.core.TerminalFailureException
import java.time.Duration

// Awaitility가 무시하도록 설정한 예외만 재시도한다. 취소는 설정과 관계없이 전파한다.
@Suppress("TooGenericExceptionCaught")
internal inline fun ExceptionIgnorer.evaluatePoll(block: () -> Boolean): Result<Boolean> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    if (!shouldIgnoreException(e)) throw e
    Result.failure(e)
}

internal fun Duration.toNanosSafely(): Long = runCatching { toNanos() }.getOrElse { Long.MAX_VALUE }

internal fun conditionTimeoutException(timeout: Duration, cause: Throwable?): ConditionTimeoutException {
    val message = "Condition was not fulfilled within $timeout."
    val rootCause = cause.unwrapConditionTimeout()
    return if (rootCause != null) ConditionTimeoutException(message, rootCause) else ConditionTimeoutException(message)
}

internal fun minimumWaitTimeoutException(elapsedNanos: Long, minimumWait: Duration): ConditionTimeoutException {
    val elapsed = Duration.ofNanos(elapsedNanos.coerceAtLeast(1L))
    return ConditionTimeoutException(
        "Condition was evaluated in $elapsed which is earlier than expected minimum timeout $minimumWait",
    )
}

@Suppress("TooGenericExceptionCaught")
internal fun evaluateFailFastCondition(failFastCondition: FailFastCondition?) {
    when (failFastCondition) {
        null                                           -> return
        is FailFastCondition.CallableFailFastCondition -> {
            if (failFastCondition.failFastCondition.call() == true) {
                throw TerminalFailureException(failFastCondition.failFastFailureReason)
            }
        }

        is FailFastCondition.CallableFailFastCondition.FailFastAssertion -> {
            try {
                failFastCondition.failFastAssertion.run()
            } catch (e: Throwable) {
                throw TerminalFailureException(failFastCondition.failFastFailureReason ?: e.message, e)
            }
        }

        else                                           -> unsupportedFailFastCondition(
            failFastCondition
        )
    }
}

private fun unsupportedFailFastCondition(failFastCondition: FailFastCondition): Nothing =
    throw IllegalStateException(
        "Unsupported Awaitility fail-fast condition: ${failFastCondition::class.java.name}",
    )

private tailrec fun Throwable?.unwrapConditionTimeout(): Throwable? = when (this) {
    is ConditionTimeoutException -> cause.unwrapConditionTimeout()
    else                         -> this
}
