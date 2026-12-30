package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldHaveSize
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.redisson.jcache.JCache
import org.redisson.misc.CompletableFutureWrapper
import java.util.concurrent.CompletableFuture

@OptIn(ExperimentalCoroutinesApi::class)
class RedissonFlowWriteTest {

    private fun cache(write: (Int, Int) -> CompletableFuture<Void>): RedissonSuspendJCache<Int, Int> {
        val delegate = mockk<JCache<Int, Int>>()
        every { delegate.putAsync(any(), any()) } answers {
            CompletableFutureWrapper(write(firstArg(), secondArg()))
        }
        return RedissonSuspendJCache(delegate)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 1, 63, 64, 65])
    fun `경계 크기에서 중복 키도 입력마다 한 번 저장한다`(size: Int) = runTest {
        val writes = mutableListOf<Pair<Int, Int>>()
        val cache = cache { key, value ->
            writes.add(key to value)
            CompletableFuture.completedFuture(null)
        }
        val entries = List(size) { 1 to it }
        cache.putAllFlow(entries.asFlow())
        writes shouldBeEqualTo entries
    }

    @Test
    fun `미완료 요청이 64개면 멈추고 하나가 끝나면 다음 쓰기를 시작한다`() = runTest {
        val pending = mutableListOf<CompletableFuture<Void>>()
        val cache = cache { _, _ -> CompletableFuture<Void>().also(pending::add) }
        val job = launch { cache.putAllFlow(List(66) { it to it }.asFlow()) }
        try {
            runCurrent()
            pending shouldHaveSize 64
            pending.last().complete(null)
            runCurrent()
            pending shouldHaveSize 65
            job.isCompleted.shouldBeFalse()
        } finally {
            job.cancelAndJoin()
        }
        pending shouldHaveSize 65
        pending.count { it.isCancelled } shouldBeEqualTo 64
    }

    @Test
    fun `개별 쓰기 실패를 호출자에게 전달한다`() = runTest {
        val pending = CompletableFuture<Void>()
        val started = mutableListOf<Int>()
        val cache = cache { key, _ ->
            started.add(key)
            if (key == 1) pending else CompletableFuture.failedFuture(IllegalStateException("write"))
        }
        val thrown = assertFailsWith<IllegalStateException> {
            cache.putAllFlow(flowOf(1 to 1, 2 to 2, 3 to 3))
        }
        thrown.message shouldBeEqualTo "write"
        started shouldBeEqualTo listOf(1, 2)
        pending.isCancelled.shouldBeTrue()
    }

    @Test
    fun `원격 요청 취소를 정상 완료로 처리하지 않는다`() = runTest {
        val cache = cache { _, _ -> CompletableFuture<Void>().apply { cancel(false) } }
        assertFailsWith<CancellationException> { cache.putAllFlow(flowOf(1 to 1)) }
    }

    @Test
    fun `상류 예외는 진행 중인 요청을 취소하고 원인을 전달한다`() = runTest {
        val pending = CompletableFuture<Void>()
        val cache = cache { _, _ -> pending }
        val thrown = assertFailsWith<IllegalArgumentException> {
            cache.putAllFlow(flow {
                emit(1 to 1)
                throw IllegalArgumentException("upstream")
            })
        }
        thrown.message shouldBeEqualTo "upstream"
        pending.isCancelled.shouldBeTrue()
    }
}
