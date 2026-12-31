package io.bluetape4k.micrometer.instrument.retrofit2

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldHaveSize
import io.micrometer.core.instrument.Tag
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.junit.jupiter.api.Test
import java.time.Duration

class RetrofitTimerCacheTest {

    @Test
    fun `태그 값의 구분자는 경계를 바꾸지 않고 순서만 다른 태그는 같은 Timer에 기록한다`() {
        val registry = SimpleMeterRegistry()
        try {
            val recorder = MicrometerRetrofitMetricsRecorder(registry)
            val single = listOf(Tag.of("a", "b\u0001c=d"))
            val pair = listOf(Tag.of("a", "b"), Tag.of("c", "d"))
            val name = MicrometerRetrofitMetricsRecorder.METRICS_KEY

            recorder.recordTiming(single, Duration.ofMillis(1))
            recorder.recordTiming(pair, Duration.ofMillis(2))

            registry.find(name).timers() shouldHaveSize 2
            registry.get(name).tags(single).timer().count() shouldBeEqualTo 1L
            registry.get(name).tags(pair).timer().count() shouldBeEqualTo 1L

            recorder.recordTiming(pair.reversed(), Duration.ofMillis(3))
            registry.get(name).tags(pair).timer().count() shouldBeEqualTo 2L
            registry.find(name).timers() shouldHaveSize 2
        } finally {
            registry.close()
        }
    }
}
