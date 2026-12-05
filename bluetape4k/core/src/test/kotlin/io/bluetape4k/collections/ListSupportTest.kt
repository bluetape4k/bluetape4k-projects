package io.bluetape4k.collections

import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test

class ListSupportTest {

    companion object: KLogging()

    @Test
    fun `int list by range`() {
        intRangeOf(1, 10) shouldBeEqualTo List(10) { it + 1 }
        intRangeOf(1, 0).shouldBeEmpty()
    }

    @Test
    fun `intRangeOf make int list`() {
        intRangeOf(1..10) shouldBeEqualTo List(10) { it + 1 }
        intRangeOf(1 until 10) shouldBeEqualTo List(9) { it + 1 }
    }

    @Test
    fun `long list by range`() {
        longRangeOf(1, 10) shouldBeEqualTo List(10) { it + 1L }
        longRangeOf(1, 0).shouldBeEmpty()
    }

    @Test
    fun `longRangeOf make int list`() {
        longRangeOf(1L..10) shouldBeEqualTo List(10) { it + 1L }
        longRangeOf(1L until 10) shouldBeEqualTo List(9) { it + 1L }
    }
}
