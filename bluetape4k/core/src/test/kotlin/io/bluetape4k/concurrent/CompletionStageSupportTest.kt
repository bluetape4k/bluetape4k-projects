package io.bluetape4k.concurrent

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException

/**
 * [CompletionStage] 확장 함수를 테스트합니다.
 */
class CompletionStageSupportTest {

    private val success: CompletionStage<Int> = completableFutureOf(42)
    private val failed: CompletionStage<Int> = failedCompletableFutureOf(RuntimeException("error"))

    @Test
    fun `getException - 실패 시 예외 반환, 성공 시 IllegalStateException`() {
        val ex = failed.getException()
        ex.shouldBeInstanceOf<RuntimeException>()

        assertFailsWith<IllegalStateException> {
            success.getException()
        }
    }

    @Test
    fun `getExceptionOrNull - 상태별 예외 반환`() {
        val ex = failed.getExceptionOrNull()
        ex.shouldBeInstanceOf<RuntimeException>()

        success.getExceptionOrNull().shouldBeNull()
        CompletableFuture<Int>().getExceptionOrNull().shouldBeNull()

        val cancelledEx = CompletableFuture<Int>().apply {
            cancel(true)
        }.getExceptionOrNull()
        cancelledEx.shouldBeInstanceOf<CancellationException>()
    }

    @Test
    fun `sequence - CompletionStage 리스트를 단일 결과로 변환`() {
        val stages: List<CompletionStage<Int>> = listOf(
            CompletableFuture.completedFuture(1),
            CompletableFuture.completedFuture(2),
            CompletableFuture.completedFuture(3),
        )
        stages.sequence().toCompletableFuture().get() shouldBeEqualTo listOf(1, 2, 3)
    }

    @Test
    fun `sequence - 결과 future 가 취소되면 source stage 를 취소한다`() {
        val stages = listOf(
            CompletableFuture<Int>(),
            CompletableFuture<Int>(),
            CompletableFuture<Int>(),
        )

        val sequenced = stages.sequence()

        sequenced.cancel(true).shouldBeTrue()
        stages.forEach { stage ->
            stage.isCancelled.shouldBeTrue()
        }
    }

    @Test
    fun `firstCompleted 와 firstSucceeded`() {
        val failedFirst = failedCompletableFutureOf<Int>(IllegalStateException("boom"))
        val pending = CompletableFuture<Int>()
        val result = listOf<CompletionStage<Int>>(failedFirst, pending).firstCompleted()

        assertFailsWith<ExecutionException> {
            result.get()
        }.cause.shouldBeInstanceOf<IllegalStateException>()

        pending.isCancelled.shouldBeTrue()

        val failedStage = failedCompletableFutureOf<Int>(IllegalStateException("boom"))
        val successStage = completableFutureOf(42)
        val pending2 = CompletableFuture<Int>()
        listOf<CompletionStage<Int>>(failedStage, successStage, pending2).firstSucceeded().get() shouldBeEqualTo 42
        pending2.isCancelled.shouldBeTrue()
    }

    @Test
    fun `flatten 과 dereference 는 동일하게 중첩을 풀어낸다`() {
        completableFutureOf(completableFutureOf(42))
            .flatten().toCompletableFuture().get() shouldBeEqualTo 42

        completableFutureOf(completableFutureOf(99))
            .dereference().toCompletableFuture().get() shouldBeEqualTo 99
    }

    @Test
    fun `map flatMap and mapResult transform completion stages`() {
        success.map { it + 1 }.toCompletableFuture().get() shouldBeEqualTo 43
        assertFailsWith<ExecutionException> {
            failed.map { it + 1 }.toCompletableFuture().get()
        }.cause shouldBeInstanceOf RuntimeException::class

        success.flatMap { CompletableFuture.completedFuture(it + 1) }
            .toCompletableFuture().get() shouldBeEqualTo 43

        assertFailsWith<ExecutionException> {
            failed.flatMap { CompletableFuture.completedFuture(it + 1) }.toCompletableFuture().get()
        }.cause shouldBeInstanceOf RuntimeException::class

        success.mapResult { value, error -> error == null && value == 42 }
            .toCompletableFuture().get().shouldBeTrue()

        failed.mapResult { value, error -> value == null && error is RuntimeException }
            .toCompletableFuture().get().shouldBeTrue()
    }

    @Test
    fun `combineOf - 2개부터 6개까지 CompletionStage 결합`() {
        val a = CompletableFuture.completedFuture(1)
        val b = CompletableFuture.completedFuture("hello")
        val c = CompletableFuture.completedFuture(true)
        val d = CompletableFuture.completedFuture(3.14)
        val e = CompletableFuture.completedFuture(100L)
        val f = CompletableFuture.completedFuture('A')

        combineOf(a, b) { x, y -> "$x-$y" }.toCompletableFuture().get() shouldBeEqualTo "1-hello"
        combineOf(a, b, c) { x, y, z -> "$x-$y-$z" }.toCompletableFuture().get() shouldBeEqualTo "1-hello-true"
        combineOf(a, b, c, d) { x, y, z, w -> "$x-$y-$z-$w" }.toCompletableFuture()
            .get() shouldBeEqualTo "1-hello-true-3.14"

        combineOf(a, b, c, d, e) { v1, v2, v3, v4, v5 ->
            "$v1-$v2-$v3-$v4-$v5"
        }.toCompletableFuture().get() shouldBeEqualTo "1-hello-true-3.14-100"

        combineOf(a, b, c, d, e, f) { v1, v2, v3, v4, v5, v6 ->
            "$v1-$v2-$v3-$v4-$v5-$v6"
        }.toCompletableFuture().get() shouldBeEqualTo "1-hello-true-3.14-100-A"
    }
}
