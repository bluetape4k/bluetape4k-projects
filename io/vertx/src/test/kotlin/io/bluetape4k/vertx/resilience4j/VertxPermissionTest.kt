package io.bluetape4k.vertx.resilience4j

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.github.resilience4j.bulkhead.Bulkhead
import io.github.resilience4j.bulkhead.BulkheadFullException
import io.github.resilience4j.kotlin.bulkhead.BulkheadConfig
import io.github.resilience4j.kotlin.ratelimiter.RateLimiterConfig
import io.github.resilience4j.ratelimiter.RateLimiter
import io.github.resilience4j.ratelimiter.RequestNotPermitted
import io.vertx.core.Context
import io.vertx.core.Future
import io.vertx.core.Promise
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

    private fun bulkhead() = Bulkhead.of("event-loop", BulkheadConfig {
        maxConcurrentCalls(1)
        maxWaitDuration(Duration.ofMillis(250))
    })

    @Test
    fun `Bulkhead 포화 시 이벤트 루프가 진행되고 시간 초과 후 허가를 추가하지 않는다`(
        vertx: Vertx, test: VertxTestContext,
    ) {
        val bulkhead = bulkhead()
        bulkhead.tryAcquirePermission().shouldBeTrue()
        val context = vertx.orCreateContext
        context.runOnContext {
            var progressed = false
            var calls = 0
            context.runOnContext { progressed = true }
            bulkhead.executeVertxFuture { Future.succeededFuture(++calls) }.onComplete { result ->
                test.verify {
                    progressed.shouldBeTrue()
                    (result.cause() is BulkheadFullException).shouldBeTrue()
                    calls shouldBeEqualTo 0
                    bulkhead.metrics.availableConcurrentCalls shouldBeEqualTo 0
                    bulkhead.onComplete()
                    test.completeNow()
                }
            }
        }
    }

    @Test
    fun `Bulkhead 대기 중 같은 컨텍스트에서 반환한 허가로 공급자를 실행한다`(
        vertx: Vertx, test: VertxTestContext,
    ) {
        val bulkhead = bulkhead()
        bulkhead.tryAcquirePermission().shouldBeTrue()
        val context = vertx.orCreateContext
        context.runOnContext {
            var calls = 0
            val result = bulkhead.executeVertxFuture {
                Vertx.currentContext() shouldBeSameInstanceAs context
                Context.isOnEventLoopThread().shouldBeTrue()
                Future.succeededFuture(++calls)
            }
            context.runOnContext { bulkhead.onComplete() }
            result.onComplete(test.succeeding { value ->
                test.verify {
                    value shouldBeEqualTo 1
                    calls shouldBeEqualTo 1
                    bulkhead.metrics.availableConcurrentCalls shouldBeEqualTo 1
                    test.completeNow()
                }
            })
        }
    }

    @Test
    fun `Bulkhead는 동기 예외와 비동기 실패마다 허가를 정확히 한 번 반환한다`() {
        val bulkhead = bulkhead()
        var finished = 0
        bulkhead.eventPublisher.onCallFinished { finished++ }
        val failure = IllegalStateException("실패")
        bulkhead.executeVertxFuture<Int> { throw failure }.cause() shouldBeSameInstanceAs failure
        finished shouldBeEqualTo 1
        bulkhead.metrics.availableConcurrentCalls shouldBeEqualTo 1

        val promise = Promise.promise<Int>()
        val result = bulkhead.executeVertxFuture { promise.future() }
        bulkhead.metrics.availableConcurrentCalls shouldBeEqualTo 0
        promise.fail(failure)
        result.cause() shouldBeSameInstanceAs failure
        finished shouldBeEqualTo 2
        bulkhead.metrics.availableConcurrentCalls shouldBeEqualTo 1
    }

    @Test
    fun `대기 없는 RateLimiter는 공급자의 결과와 실패 원인을 보존한다`() {
        val limiter = RateLimiter.of("direct", RateLimiterConfig {
            limitForPeriod(3)
            timeoutDuration(Duration.ZERO)
        })
        val success = Future.succeededFuture(42)
        limiter.executeVertxFuture { success } shouldBeSameInstanceAs success
        val failure = IllegalStateException("실패")
        val failed = Future.failedFuture<Int>(failure)
        limiter.executeVertxFuture { failed } shouldBeSameInstanceAs failed
        limiter.executeVertxFuture<Int> { throw failure }.cause() shouldBeSameInstanceAs failure
    }
}
