package io.bluetape4k.redis.lettuce.synchronizer

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.concurrent.get
import io.bluetape4k.redis.lettuce.coordination.internal.CoordinationDeadline
import io.bluetape4k.redis.lettuce.coordination.internal.CoordinationRuntime
import io.bluetape4k.redis.lettuce.coordination.internal.CoordinationScheduledHandle
import io.bluetape4k.redis.lettuce.coordination.internal.CoordinationScheduler
import io.bluetape4k.redis.lettuce.coordination.internal.MonotonicTicker
import io.bluetape4k.redis.lettuce.synchronizer.internal.SynchronizerAsyncPoller
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class SynchronizerAsyncPollerTest {

    private var now = Duration.ZERO
    private val ticker = MonotonicTicker { now.inWholeNanoseconds }
    private val scheduler = object: CoordinationScheduler {
        override val isShutdown = false
        override fun shutdown() = Unit
        override fun schedule(delay: Duration, task: () -> Unit) = CoordinationScheduledHandle { true }
    }
    private val runtime = CoordinationRuntime(ticker, scheduler)
    private val poller = SynchronizerAsyncPoller(runtime.registerObject("deadline"))

    @AfterEach
    fun close() = poller.close()

    private fun poll(attempt: () -> CompletableFuture<String>) = poller.poll(
        deadline = CoordinationDeadline.after(100.milliseconds, ticker),
        interval = java.time.Duration.ofMillis(400),
        closedResult = "closed",
        capacityResult = "capacity",
        timedOutResult = "timeout",
        shouldRetry = { it == "retry" },
        attempt = attempt,
    )

    @Test
    fun `남은 시간만 대기하고 기한이 되면 재시도 없이 종료한다`() {
        var attempts = 0
        val result = poll { CompletableFuture.completedFuture(if (++attempts == 1) "retry" else "success") }
        runtime.drainDue()
        now = 99.milliseconds
        runtime.drainDue()
        result.isDone.shouldBeFalse()
        now = 100.milliseconds
        runtime.drainDue()
        result.get(1.seconds) shouldBeEqualTo "timeout"
        attempts shouldBeEqualTo 1
        runtime.activeTasks shouldBeEqualTo 0
    }

    @Test
    fun `기한 전에 시작한 요청의 성공 결과를 보존한다`() {
        val response = CompletableFuture<String>()
        val result = poll { response }
        runtime.drainDue()
        now = 200.milliseconds
        response.complete("success")
        result.get(1.seconds) shouldBeEqualTo "success"
        runtime.activeTasks shouldBeEqualTo 0
    }

    @Test
    fun `취소와 종료는 각각 대기 중인 예약을 제거한다`() {
        val cancelled = poll { CompletableFuture.completedFuture("retry") }
        val closed = poll { CompletableFuture.completedFuture("retry") }
        runtime.drainDue()
        runtime.activeTasks shouldBeEqualTo 2
        cancelled.cancel(false).shouldBeTrue()
        runtime.activeTasks shouldBeEqualTo 1
        poller.close()
        closed.get(1.seconds) shouldBeEqualTo "closed"
        runtime.activeTasks shouldBeEqualTo 0
    }
}
