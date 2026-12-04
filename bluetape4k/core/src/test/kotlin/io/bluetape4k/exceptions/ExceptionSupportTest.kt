package io.bluetape4k.exceptions

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test

class ExceptionSupportTest {

    companion object: KLogging()

    @Test
    fun `BluetapeException should keep message and cause`() {
        val cause = IllegalArgumentException("cause")
        val exception = BluetapeException("message", cause)

        exception.message shouldBeEqualTo "message"
        exception.cause.shouldBeInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun `NotSupportedException should extend BluetapeException`() {
        val exception = NotSupportedException("not supported")

        exception.shouldBeInstanceOf<BluetapeException>()
        exception.message shouldBeEqualTo "not supported"
    }
}
