package io.bluetape4k.benchmark.serializer

import io.bluetape4k.assertions.shouldBeGreaterThan
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test

class KafkaCodecBenchmarkSupportTest {

    companion object: KLogging()

    @Test
    fun `fixture validates equivalent Kafka codec paths`() {
        val fixture = KafkaCodecBenchmarkFixture()
        fixture.validate()
        fixture.wireSize shouldBeGreaterThan 0
    }
}
