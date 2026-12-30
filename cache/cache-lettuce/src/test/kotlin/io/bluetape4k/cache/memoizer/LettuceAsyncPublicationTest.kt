package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.concurrent.get
import io.bluetape4k.redis.lettuce.map.LettuceMap
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.CompletableFuture
import java.util.concurrent.FutureTask
import kotlin.time.Duration.Companion.seconds
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.until
import org.junit.jupiter.api.Test

class LettuceAsyncPublicationTest {

    @Test
    fun `진행 중인 쓰기와 삭제가 끝난 뒤 새 조회를 시작한다`() {
        val map = mockk<LettuceMap<Int>>()
        val writing = CompletableFuture<Boolean>()
        val deleting = CompletableFuture<Long>()
        every { map.mapKey } returns "memo"
        every { map.getAsync("1") } returns CompletableFuture.completedFuture<Int?>(null) andThen
                CompletableFuture.completedFuture<Int?>(20)
        every { map.putIfAbsentAsync("1", 10) } returns writing
        every { map.clearAsync() } returns deleting
        val memo = LettuceAsyncMemoizer<Int, Int>(map) { CompletableFuture.completedFuture(10) }

        val first = memo(1)
        val clearing = FutureTask { memo.clear() }
        val thread = Thread.startVirtualThread(clearing)
        try {
            await atMost 5.seconds until { thread.state == Thread.State.WAITING || clearing.isDone }
            clearing.isDone.shouldBeFalse()
            verify(exactly = 0) { map.clearAsync() }
            writing.complete(true)
            first.get(5.seconds) shouldBeEqualTo 10
            verify(exactly = 1) { map.clearAsync() }
            val next = memo(1)
            next.isDone.shouldBeFalse()
            verify(exactly = 1) { map.getAsync("1") }
            deleting.complete(1L)
            clearing.get(5.seconds)
            next.get(5.seconds) shouldBeEqualTo 20
        } finally {
            writing.complete(true)
            deleting.complete(1L)
        }
    }
}
