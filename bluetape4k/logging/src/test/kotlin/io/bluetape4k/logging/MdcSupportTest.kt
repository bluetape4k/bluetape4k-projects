package io.bluetape4k.logging

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeNullOrEmpty
import io.bluetape4k.assertions.shouldBeTrue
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
class MdcSupportTest {
    companion object: KLogging()

    @AfterEach
    fun cleanupMdc() {
        MDC.remove("traceId")
        MDC.remove("spanId")
    }

    @Test
    fun `withMDCConterxt in traceId`() {
        log.debug { "Before operation - no traceId" }

        withLoggingContext("traceId" to 100, "spanId" to 200) {
            // MDC.put("traceId", "200")
            log.debug { "Inside with MDCContext" }

            withLoggingContext("traceId" to "200", "spanId" to 300) {
                // MDC.put("traceId", "200")
                log.debug { "Nested with MDCContext" }
                MDC.get("traceId") shouldBeEqualTo "200"
                MDC.get("spanId") shouldBeEqualTo "300"
            }

            MDC.get("traceId") shouldBeEqualTo "100"
            MDC.get("spanId") shouldBeEqualTo "200"
        }
        MDC.get("traceId").shouldBeNullOrEmpty()
        log.debug { "After operation - no traceId" }
    }

    @Test
    fun `nested MDCConterxt restore previous value`() {
        log.debug { "Before operation - no traceId" }
        withLoggingContext("traceId" to "outer", "spanId" to 123) {
            log.debug { "Inside with MDCContext" }

            withLoggingContext("traceId" to "nested", "spanId" to 456) {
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
    }

    @Test
    fun `exception이 발생해도 이전 MDC 값은 복원된다`() {
        MDC.put("traceId", "origin")

        assertFailsWith<IllegalStateException> {
            withLoggingContext("traceId" to "inner") {
                MDC.get("traceId") shouldBeEqualTo "inner"
                error("boom")
            }
        }

        MDC.get("traceId") shouldBeEqualTo "origin"
    }

    @Test
    fun `restorePrevious가 false면 key를 제거한다`() {
        MDC.put("traceId", "origin")

        withLoggingContext("traceId" to "inner", restorePrevious = false) {
            MDC.get("traceId") shouldBeEqualTo "inner"
        }

        MDC.get("traceId").shouldBeNullOrEmpty()
    }

    @Test
    fun `null 값을 가진 pair는 MDC를 건드리지 않는다`() {
        withLoggingContext("traceId" to null) {
            MDC.get("traceId").shouldBeNullOrEmpty()
        }
    }

    @Test
    fun `null 값이 포함된 vararg pairs는 null 항목을 제외하고 적용한다`() {
        withLoggingContext("traceId" to "100", "spanId" to null) {
            MDC.get("traceId") shouldBeEqualTo "100"
            MDC.get("spanId").shouldBeNullOrEmpty()
        }
        MDC.get("traceId").shouldBeNullOrEmpty()
    }

    @Test
    fun `빈 map이면 MDC를 변경하지 않고 블록을 실행한다`() {
        MDC.put("traceId", "origin")
        var executed = false
        withLoggingContext(emptyMap<String, Any?>()) {
            executed = true
            MDC.get("traceId") shouldBeEqualTo "origin"
        }
        executed.shouldBeTrue()
        MDC.get("traceId") shouldBeEqualTo "origin"
    }

    @Test
    fun `withLoggingContext map 오버로드는 블록 반환값을 전달한다`() {
        val result =
            withLoggingContext(mapOf("traceId" to "42")) {
                MDC.get("traceId")
            }
        result shouldBeEqualTo "42"
        MDC.get("traceId").shouldBeNullOrEmpty()
    }

    @Test
    fun `중복 키는 null을 무시하고 마지막 유효 값을 적용한다`() {
        MDC.put("traceId", "outer")
        MDC.put("spanId", "keep")
        withLoggingContext("traceId" to "first", "traceId" to "last", "traceId" to null, "spanId" to null) {
            MDC.get("traceId") shouldBeEqualTo "last"
            MDC.get("spanId") shouldBeEqualTo "keep"
        }
        MDC.get("traceId") shouldBeEqualTo "outer"
        withLoggingContext("traceId" to null, "traceId" to "inner", "spanId" to null, restorePrevious = false) {
            MDC.get("traceId") shouldBeEqualTo "inner"
        }
        MDC.get("traceId").shouldBeNull()
        MDC.get("spanId") shouldBeEqualTo "keep"
    }

    @Test
    fun `값 변환이 실패하면 복원 정책과 관계없이 기존 MDC를 유지한다`() {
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
                    withLoggingContext(values, restore) { error("unexpected block") }
                }
                failure.message shouldBeEqualTo "conversion"
                MDC.getCopyOfContextMap() shouldBeEqualTo before
            }
        }
    }

    @Test
    fun `블록 예외가 발생해도 적용한 키만 복원하거나 제거한다`() {
        MDC.put("spanId", "keep")
        for (restore in listOf(true, false)) {
            MDC.put("traceId", "outer")
            val failure = assertFailsWith<IllegalStateException> {
                withLoggingContext(mapOf("traceId" to 1), restore) {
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
    fun `블록에서 입력 맵을 바꿔도 처음 적용한 키만 정리한다`() {
        for (restore in listOf(true, false)) {
            for (size in 1..2) {
                MDC.put("traceId", "outer")
                val input = mutableMapOf("traceId" to "inner")
                if (size == 2) input["spanId"] = "span"
                withLoggingContext(input, restore) {
                    input.clear()
                    MDC.get("traceId") shouldBeEqualTo "inner"
                }
                if (restore) MDC.get("traceId") shouldBeEqualTo "outer" else MDC.get("traceId").shouldBeNull()
                MDC.get("spanId").shouldBeNull()
            }
        }
    }

    @Test
    fun `중복 키에서 덮어쓴 값은 문자열로 변환하지 않는다`() {
        val unused = object {
            override fun toString(): String = error("unused")
        }
        withLoggingContext("traceId" to unused, "traceId" to "last", "traceId" to null) {
            MDC.get("traceId") shouldBeEqualTo "last"
        }
        MDC.get("traceId").shouldBeNull()
    }
}
