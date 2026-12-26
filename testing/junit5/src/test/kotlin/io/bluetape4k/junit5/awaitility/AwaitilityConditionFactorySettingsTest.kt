package io.bluetape4k.junit5.awaitility

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.junit5.coroutines.runSuspendIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.awaitility.kotlin.await
import org.junit.jupiter.api.Test
import java.time.Duration

class AwaitilityConditionFactorySettingsTest {

    @Test
    fun `settings stay local to each factory across alternating and parallel reads`() = runSuspendIO {
        val short = await.atMost(Duration.ofSeconds(1)).pollDelay(Duration.ZERO)
            .ignoreException(IllegalArgumentException::class.java)
        val long = await.atMost(Duration.ofSeconds(5)).pollDelay(Duration.ofMillis(50))

        fun verifyPair() {
            val first = short.readAwaitilityConditionSettings()
            val second = long.readAwaitilityConditionSettings()
            first.maxWaitTime shouldBeEqualTo Duration.ofSeconds(1)
            second.maxWaitTime shouldBeEqualTo Duration.ofSeconds(5)
            first.pollDelay shouldBeEqualTo Duration.ZERO
            second.pollDelay shouldBeEqualTo Duration.ofMillis(50)
            first.exceptionIgnorer.shouldIgnoreException(IllegalArgumentException()) shouldBeEqualTo true
            second.exceptionIgnorer.shouldIgnoreException(IllegalArgumentException()) shouldBeEqualTo false
            second.failFastCondition shouldBeEqualTo null
        }

        repeat(2) { verifyPair() }
        coroutineScope {
            repeat(8) {
                launch(Dispatchers.Default) { repeat(100) { verifyPair() } }
            }
        }
    }

    private open class Parent(val primary: String = "parent")

    private class Child(val alias: String = "child", val optional: String? = null): Parent()

    @Test
    fun `field lookup respects hierarchy then candidate order`() {
        val lookup = AwaitilityFieldLookup(Child::class.java)
        val child = Child()
        lookup.resolve("primary", "alias").readRequired<String>(child) shouldBeEqualTo "child"
        lookup.resolve("primary").readRequired<String>(child) shouldBeEqualTo "parent"
        lookup.resolve("optional", "alias").readNullable<String>(child) shouldBeEqualTo null
    }

    @Test
    fun `missing incompatible and inaccessible fields fail explicitly`() {
        val lookup = AwaitilityFieldLookup(Child::class.java)
        val child = Child()
        assertFailsWith<IllegalStateException> {
            lookup.resolve("absent")
        }.message shouldContain "none of absent"
        assertFailsWith<IllegalStateException> {
            lookup.resolve("optional").readRequired<String>(child)
        }.message shouldContain "incompatible type null"
        assertFailsWith<IllegalStateException> {
            lookup.resolve("alias").readNullable<Duration>(child)
        }.message shouldContain "incompatible type java.lang.String"
        val inaccessible = Child::class.java.getDeclaredField("alias")
        val failure = assertFailsWith<IllegalStateException> {
            inaccessible.readRequired<String>(child)
        }
        failure.message shouldContain "Cannot access Awaitility ConditionFactory field alias"
        (failure.cause is IllegalAccessException) shouldBeEqualTo true
    }
}
