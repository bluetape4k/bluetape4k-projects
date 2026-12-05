package io.bluetape4k.concurrent.virtualthread

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledForJreRange
import org.junit.jupiter.api.condition.JRE

@EnabledForJreRange(min = JRE.JAVA_21)
class CompletableFutureSupportTest {

    companion object: KLogging()

    @Test
    fun `virtualFutureOf returns non-null result`() {
        val future = virtualFutureOf {
            Thread.sleep(100)
            42
        }
        future.get() shouldBeEqualTo 42
    }

    @Test
    fun `virtualFutureOf returns string result`() {
        val future = virtualFutureOf {
            "hello"
        }
        future.get() shouldBeEqualTo "hello"
    }

    @Test
    fun `virtualFutureOf runs block on virtual thread`() {
        val future = virtualFutureOf {
            Thread.currentThread().isVirtual
        }
        future.get().shouldBeTrue()
    }

    @Test
    fun `virtualFutureOfNullable returns non-null result`() {
        val future = virtualFutureOfNullable {
            Thread.sleep(100)
            42
        }
        future.get() shouldBeEqualTo 42
    }

    @Test
    fun `virtualFutureOfNullable returns null result`() {
        val future = virtualFutureOfNullable<Int> {
            Thread.sleep(100)
            null
        }
        future.get().shouldBeNull()
    }

    @Test
    fun `virtualFutureOfNullable with string returns null`() {
        val future = virtualFutureOfNullable<String> {
            null
        }
        future.get().shouldBeNull()
    }

    @Test
    fun `virtualFutureOfNullable runs block on virtual thread`() {
        val future = virtualFutureOfNullable {
            Thread.currentThread().isVirtual
        }
        future.get().shouldBeTrue()
    }

    @Test
    fun `virtualFutureOfNullable with string returns value`() {
        val future = virtualFutureOfNullable {
            "hello"
        }
        future.get() shouldBeEqualTo "hello"
    }
}
