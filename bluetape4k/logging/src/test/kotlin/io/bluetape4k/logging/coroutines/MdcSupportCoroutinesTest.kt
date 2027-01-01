package io.bluetape4k.logging.coroutines

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeNullOrEmpty
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.slf4j.MDC

/**
 * logback log pattern 을 다음과 같이 `traceId=%X{traceId}` 를 추가해야 MDC `traceId` 가 로그애 출력됩니다.
 *
 * ```
 * %d{HH:mm:ss.SSS} %highlight(%-5level)[traceId=%X{traceId}][%.24thread] %logger{36}:%line: %msg%n%throwable
 * ```
 */
class MdcSupportCoroutinesTest {

    companion object: KLogging()

    @AfterEach
    fun cleanupMdc() {
        MDC.remove("traceId")
        MDC.remove("spanId")
    }

    @Test
    fun `withMDCConterxt in traceId`() = runTest {
        log.debug { "Before operation - no traceId" }
        withCoroutineLoggingContext("traceId" to "100", "spanId" to "200") {
            log.debug { "Inside with MDCContext" }
            withCoroutineLoggingContext("traceId" to "200", "spanId" to "300") {
                // MDC.put("traceId", "200")
                log.debug { "Nested with MDCContext" }
                MDC.get("traceId") shouldBeEqualTo "200"
                MDC.get("spanId") shouldBeEqualTo "300"
            }
            log.debug { "Inside with MDCContext" }
            MDC.get("traceId") shouldBeEqualTo "100"
            MDC.get("spanId") shouldBeEqualTo "200"
        }
        log.debug { "After operation - no traceId" }
        MDC.get("traceId").shouldBeNullOrEmpty()
        MDC.get("spanId").shouldBeNullOrEmpty()
    }

    @Test
    fun `nested MDCConterxt restore previous value`() = runTest {
        log.debug { "Before operation - no traceId" }
        withCoroutineLoggingContext("traceId" to "outer", "spanId" to "123") {
            log.debug { "Inside with MDCContext" }
            withCoroutineLoggingContext("traceId" to "nested", "spanId" to "456") {
                MDC.put("traceId", "nested")
                log.debug { "Nested with MDCContext" }
                MDC.get("traceId") shouldBeEqualTo "nested"
                MDC.get("spanId") shouldBeEqualTo "456"
            }
            log.debug { "Inside with MDCContext" }
            MDC.get("traceId") shouldBeEqualTo "outer"
            MDC.get("spanId") shouldBeEqualTo "123"
        }
        log.debug { "After operation - no traceId" }
        MDC.get("traceId").shouldBeNullOrEmpty()
        MDC.get("spanId").shouldBeNullOrEmpty()
    }

    @Test
    fun `pair overload는 단일 key를 설정한다`() = runTest {
        withCoroutineLoggingContext("traceId" to "pair-100") {
            MDC.get("traceId") shouldBeEqualTo "pair-100"
        }
        MDC.get("traceId").shouldBeNullOrEmpty()
    }

    @Test
    fun `withCoroutineLoggingContext는 MDC 값을 설정하고 복원한다`() = runTest {
        MDC.put("traceId", "origin")
        MDC.put("spanId", "span")

        withCoroutineLoggingContext("traceId" to "inner") {
            MDC.get("traceId") shouldBeEqualTo "inner"
        }

        MDC.get("traceId") shouldBeEqualTo "origin"
        MDC.get("spanId") shouldBeEqualTo "span"
    }

    @Test
    fun `restorePrevious가 false일 때 withContext 이전 값은 유지되지 않는다`() = runTest {
        MDC.put("traceId", "origin")
        MDC.put("spanId", "spanId")

        withCoroutineLoggingContext("traceId" to "inner", restorePrevious = false) {
            MDC.get("traceId") shouldBeEqualTo "inner"
        }

        // MDCContext가 코루틴 진입 전 상태를 복원하므로 origin이 유지됩니다.
        MDC.get("traceId").shouldBeNull()
        MDC.get("spanId") shouldBeEqualTo "spanId"
    }

    @Test
    fun `예외가 발생해도 코루틴 MDC는 복원된다`() = runTest {
        assertFailsWith<IllegalStateException> {
            withCoroutineLoggingContext("traceId" to "inner") {
                MDC.get("traceId") shouldBeEqualTo "inner"
                error("boom")
            }
        }
        MDC.get("traceId").shouldBeNullOrEmpty()
    }

    @Test
    fun `중복 키는 null을 무시하고 마지막 유효 값을 적용한다`() = runTest {
        MDC.put("traceId", "outer")
        MDC.put("spanId", "keep")
        withCoroutineLoggingContext("traceId" to "first", "traceId" to "last", "traceId" to null, "spanId" to null) {
            MDC.get("traceId") shouldBeEqualTo "last"
            MDC.get("spanId") shouldBeEqualTo "keep"
        }
        MDC.get("traceId") shouldBeEqualTo "outer"
        withCoroutineLoggingContext(
            "traceId" to null, "traceId" to "inner", "spanId" to null,
            restorePrevious = false,
        ) {
            MDC.get("traceId") shouldBeEqualTo "inner"
        }
        MDC.get("traceId").shouldBeNull()
        MDC.get("spanId") shouldBeEqualTo "keep"
    }

    @Test
    fun `값 변환이 실패하면 복원 정책과 관계없이 기존 MDC를 유지한다`() = runTest {
        val invalid = object {
            override fun toString(): String = error("conversion")
        }
        val before = mapOf("traceId" to "outer", "spanId" to "keep")
        MDC.setContextMap(before)
        for (restore in listOf(true, false)) {
            val inputs = listOf(
                mapOf("new" to invalid, "spanId" to 2),
                mapOf("traceId" to 1, "new" to invalid, "spanId" to 2),
            )
            for (values in inputs) {
                val failure = assertFailsWith<IllegalStateException> {
                    withCoroutineLoggingContext(values, restore) { error("unexpected block") }
                }
                failure.message shouldBeEqualTo "conversion"
                MDC.getCopyOfContextMap() shouldBeEqualTo before
            }
        }
    }

    @Test
    fun `블록 예외가 발생해도 적용한 키만 복원하거나 제거한다`() = runTest {
        MDC.put("spanId", "keep")
        for (restore in listOf(true, false)) {
            MDC.put("traceId", "outer")
            val failure = assertFailsWith<IllegalStateException> {
                withCoroutineLoggingContext(mapOf("traceId" to 1), restore) {
                    MDC.get("traceId") shouldBeEqualTo "1"
                    error("block")
                }
            }
            failure.message shouldBeEqualTo "block"
            if (restore) MDC.get("traceId") shouldBeEqualTo "outer" else MDC.get("traceId").shouldBeNull()
            MDC.get("spanId") shouldBeEqualTo "keep"
        }
    }

    @Test
    fun `추가한 MDC와 기존 MDC가 중단과 자식 코루틴 및 중첩 범위를 따라간다`() = runTest {
        MDC.put("spanId", "keep")
        for (restore in listOf(true, false)) {
            MDC.put("traceId", "outer")
            withCoroutineLoggingContext("traceId" to "inner", restorePrevious = restore) {
                delay(1)
                MDC.get("traceId") shouldBeEqualTo "inner"
                withContext(Dispatchers.Default) {
                    async { MDC.getCopyOfContextMap() }.await() shouldBeEqualTo
                        mapOf("traceId" to "inner", "spanId" to "keep")
                }
                withCoroutineLoggingContext("traceId" to "nested") {
                    yield()
                    MDC.get("traceId") shouldBeEqualTo "nested"
                }
                MDC.get("traceId") shouldBeEqualTo "inner"
            }
            if (restore) MDC.get("traceId") shouldBeEqualTo "outer" else MDC.get("traceId").shouldBeNull()
            MDC.get("spanId") shouldBeEqualTo "keep"
        }
    }

    @Test
    fun `중단 후 실패하거나 취소되어도 복원 정책을 따른다`() = runTest {
        MDC.put("traceId", "outer")
        assertFailsWith<IllegalStateException> {
            withCoroutineLoggingContext("traceId" to "inner") {
                yield()
                MDC.get("traceId") shouldBeEqualTo "inner"
                error("failure")
            }
        }
        MDC.get("traceId") shouldBeEqualTo "outer"
        for (restore in listOf(true, false)) {
            MDC.put("traceId", "outer")
            withTimeoutOrNull<Unit>(10) {
                withCoroutineLoggingContext("traceId" to "inner", restorePrevious = restore) {
                    try {
                        awaitCancellation()
                    } finally {
                        MDC.get("traceId") shouldBeEqualTo "inner"
                    }
                }
            }.shouldBeNull()
            if (restore) MDC.get("traceId") shouldBeEqualTo "outer" else MDC.get("traceId").shouldBeNull()
        }
    }
}
