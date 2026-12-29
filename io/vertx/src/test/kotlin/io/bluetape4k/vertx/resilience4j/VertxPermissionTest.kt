package io.bluetape4k.vertx.resilience4j

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.github.resilience4j.kotlin.ratelimiter.RateLimiterConfig
import io.github.resilience4j.ratelimiter.RateLimiter
import io.github.resilience4j.ratelimiter.RequestNotPermitted
import io.vertx.core.Context
import io.vertx.core.Future
import io.vertx.core.Vertx
import io.vertx.junit5.VertxTestContext
import org.junit.jupiter.api.Test
import java.time.Duration

class VertxPermissionTest: AbstractVertxFutureTest() {

    private fun limiter() = RateLimiter.of("event-loop", RateLimiterConfig {
        limitForPeriod(1)
        limitRefreshPeriod(Duration.ofMinutes(1))
        timeoutDuration(Duration.ofMillis(250))
    })

    @Test
    fun `RateLimiter 대기 중 같은 이벤트 루프가 진행되고 거부되면 공급자를 호출하지 않는다`(
        vertx: Vertx, test: VertxTestContext,
    ) {
        val limiter = limiter()
        limiter.acquirePermission().shouldBeTrue()
        val context = vertx.orCreateContext
        context.runOnContext {
            var progressed = false
            var calls = 0
            context.runOnContext { progressed = true }
            limiter.executeVertxFuture { Future.succeededFuture(++calls) }.onComplete { result ->
                test.verify {
                    progressed.shouldBeTrue()
                    (result.cause() is RequestNotPermitted).shouldBeTrue()
                    calls shouldBeEqualTo 0
                    Vertx.currentContext() shouldBeSameInstanceAs context
                    test.completeNow()
                }
            }
        }
    }

    @Test
    fun `RateLimiter 허용 시 원래 이벤트 루프에서 공급자를 한 번 호출한다`(
        vertx: Vertx, test: VertxTestContext,
    ) {
        val context = vertx.orCreateContext
        context.runOnContext {
            var calls = 0
            limiter().executeVertxFuture {
                Vertx.currentContext() shouldBeSameInstanceAs context
                Context.isOnEventLoopThread().shouldBeTrue()
                Future.succeededFuture(++calls)
            }.onComplete(test.succeeding { value ->
                test.verify {
                    value shouldBeEqualTo 1
                    calls shouldBeEqualTo 1
                    test.completeNow()
                }
            })
        }
    }
}
