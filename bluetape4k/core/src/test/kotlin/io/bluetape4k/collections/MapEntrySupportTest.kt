package io.bluetape4k.collections

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test
import java.util.*

class MapEntrySupportTest {

    companion object: KLogging()

    @Test
    fun `pair to map entry`() {
        val entry = ("k" to 1).toMapEntry()
        entry.key shouldBeEqualTo "k"
        entry.value shouldBeEqualTo 1
    }

    @Test
    fun `map entry to pair`() {
        val entry = AbstractMap.SimpleEntry("k", 1)
        entry.toPair() shouldBeEqualTo ("k" to 1)
    }
}
