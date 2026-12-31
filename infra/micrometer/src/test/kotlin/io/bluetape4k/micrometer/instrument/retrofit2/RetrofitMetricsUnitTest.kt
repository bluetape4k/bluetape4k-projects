package io.bluetape4k.micrometer.instrument.retrofit2

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.micrometer.AbstractMicrometerTest
import io.micrometer.core.instrument.Tag
import okhttp3.Request
import okio.Timeout
import org.junit.jupiter.api.Test
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

class RetrofitMetricsUnitTest: AbstractMicrometerTest() {

    companion object: KLogging()

    @Test
    fun `measureRequestException should record consistent failure tags`() {
        val recorder = CapturingMetricsRecorder()
        val collector = RetrofitCallMetricsCollector("https://example.com", "/posts", recorder)

        collector.measureRequestException(
            Duration.ofMillis(12),
            getRequest("https://example.com/posts"),
            IOException("boom"),
            async = true,
        )

        recorder.lastTags.forEach { (key, value) ->
            log.debug { "lastTag key=$key value=$value" }
        }

        recorder.lastTags shouldBeEqualTo mapOf(
            "method" to "GET",
            "coroutines" to "true",
            "outcome" to Outcome.UNKNOWN.name,
            "status_code" to "IO_ERROR",
            "exception" to "IOException",
            "base_url" to "https://example.com",
            "uri" to "/posts",
        )
    }

    @Test
    fun `clone should preserve measured instrumentation`() {
        val recorder = CapturingMetricsRecorder()
        val collector = RetrofitCallMetricsCollector("https://example.com", "/posts/{id}", recorder)
        val cloneCount = AtomicInteger()
        val measured = MeasuredCall(
            FakeCall(
                request = getRequest("https://example.com/posts/1"),
                response = Response.success("ok"),
                cloneCount = cloneCount,
            ),
            collector,
        )

        val cloned = measured.clone()
        cloned.shouldBeInstanceOf<MeasuredCall<*>>()

        cloned.execute().body() shouldBeEqualTo "ok"
        cloneCount.get() shouldBeEqualTo 1

        recorder.lastTags.forEach { (key, value) ->
            log.debug { "lastTag key=$key value=$value" }
        }

        recorder.lastTags shouldBeEqualTo mapOf(
            "method" to "GET",
            "coroutines" to "false",
            "outcome" to Outcome.SUCCESS.name,
            "status_code" to "200",
            "base_url" to "https://example.com",
            "uri" to "/posts/{id}",
        )
    }

    @Test
    fun `요청 생성 실패를 한 번 기록하고 원본 예외를 던진다`() {
        val failure = IllegalArgumentException("request")
        val recorder = CapturingMetricsRecorder()
        val call = failingCall(failure, recorder)

        assertFailsWith<IllegalArgumentException> { call.execute() } shouldBeSameInstanceAs failure
        recorder.verifyFailure(async = false)
    }

    @Test
    fun `요청 생성 실패를 한 번 기록하고 onFailure로 한 번 전달한다`() {
        val failure = IllegalArgumentException("request")
        val recorder = CapturingMetricsRecorder()
        val measured = failingCall(failure, recorder)
        val errors = mutableListOf<Throwable>()

        measured.enqueue(object: Callback<String> {
            override fun onResponse(call: Call<String>, response: Response<String>) = error("unexpected response")

            override fun onFailure(call: Call<String>, t: Throwable) {
                errors.add(t)
            }
        })

        errors.single() shouldBeSameInstanceAs failure
        recorder.verifyFailure(async = true)
    }

    @Test
    fun `기록 실패가 요청 생성 예외를 가리지 않는다`() {
        val failure = IllegalArgumentException("request")
        val recordingError = IllegalStateException("recorder")
        val measured = failingCall(failure) { _, _ -> throw recordingError }

        assertFailsWith<IllegalArgumentException> { measured.execute() } shouldBeSameInstanceAs failure
        failure.suppressed.single() shouldBeSameInstanceAs recordingError
    }

    private fun failingCall(failure: Throwable, recorder: MetricsRecorder): MeasuredCall<String> {
        val delegate = FakeCall(getRequest("https://example.com"), Response.success("ok"), AtomicInteger())
        val call = object: Call<String> by delegate {
            override fun request(): Request = throw failure
            override fun execute(): Response<String> = error("unexpected execute")
            override fun enqueue(callback: Callback<String>) = error("unexpected enqueue")
        }
        return MeasuredCall(call, RetrofitCallMetricsCollector("https://example.com", "/posts", recorder))
    }

    private fun CapturingMetricsRecorder.verifyFailure(async: Boolean) {
        count shouldBeEqualTo 1
        lastTags shouldBeEqualTo mapOf(
            "method" to "UNKNOWN",
            "coroutines" to async.toString(),
            "outcome" to Outcome.UNKNOWN.name,
            "status_code" to "IO_ERROR",
            "exception" to "IllegalArgumentException",
            "base_url" to "https://example.com",
            "uri" to "/posts",
        )
    }

    private fun getRequest(url: String): Request = Request.Builder().url(url).get().build()

    private class CapturingMetricsRecorder: MetricsRecorder {
        var count = 0
            private set
        var lastTags: Map<String, String> = emptyMap()
            private set

        override fun recordTiming(
            tags: Iterable<Tag>,
            duration: Duration,
        ) {
            count++
            lastTags = tags.associate { it.key to it.value }
        }
    }

    private class FakeCall<T: Any>(
        private val request: Request,
        private val response: Response<T>,
        private val cloneCount: AtomicInteger,
    ): Call<T> {
        override fun execute(): Response<T> = response

        override fun enqueue(callback: Callback<T>) {
            callback.onResponse(this, response)
        }

        override fun isExecuted(): Boolean = false

        override fun cancel() = Unit

        override fun isCanceled(): Boolean = false

        override fun clone(): Call<T> {
            cloneCount.incrementAndGet()
            return FakeCall(request, response, cloneCount)
        }

        override fun request(): Request = request

        override fun timeout(): Timeout = Timeout.NONE
    }
}
