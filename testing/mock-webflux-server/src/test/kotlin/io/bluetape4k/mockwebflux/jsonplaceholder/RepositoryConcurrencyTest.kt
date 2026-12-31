package io.bluetape4k.mockwebflux.jsonplaceholder

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContainSame
import io.bluetape4k.assertions.shouldContentEqual
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RepositoryConcurrencyTest {

    @Test
    fun `갱신 값을 준비하는 동안 삭제된 항목은 복원하지 않는다`() {
        val preparing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val repo = InMemoryRepository<Long>({ it }) { _, id ->
            preparing.countDown()
            resume.await(10, TimeUnit.SECONDS).shouldBeTrue()
            id
        }
        repo.loadAll(listOf(7L))
        Executors.newSingleThreadExecutor().use { executor ->
            val result = executor.submit<Long?> { repo.update(7L, 8L) }
            try {
                preparing.await(10, TimeUnit.SECONDS).shouldBeTrue()
                repo.delete(7L).shouldBeTrue()
            } finally {
                resume.countDown()
            }
            result.get(10, TimeUnit.SECONDS).shouldBeNull()
            repo.find(7L).shouldBeNull()
            repo.update(7L, 9L).shouldBeNull()
        }
    }

    @Test
    fun `재적재 중에는 기존 목록을 읽고 대기 중인 추가는 새 ID를 사용한다`() {
        val loading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val adding = CountDownLatch(1)
        val repo = InMemoryRepository<Long>({ id ->
            if (id == 20L) {
                loading.countDown()
                resume.await(10, TimeUnit.SECONDS).shouldBeTrue()
            }
            id
        }) { _, id -> id }
        repo.loadAll(listOf(1L))
        Executors.newFixedThreadPool(2).use { executor ->
            val reload = executor.submit { repo.loadAll(listOf(10L, 20L)) }
            try {
                loading.await(10, TimeUnit.SECONDS).shouldBeTrue()
                repo.all() shouldContentEqual listOf(1L)
                repo.find(1L) shouldBeEqualTo 1L
                val added = executor.submit<Long> {
                    adding.countDown()
                    repo.add(0L)
                }
                adding.await(10, TimeUnit.SECONDS).shouldBeTrue()
                resume.countDown()
                reload.get(10, TimeUnit.SECONDS)
                added.get(10, TimeUnit.SECONDS) shouldBeEqualTo 21L
                repo.all() shouldContainSame listOf(10L, 20L, 21L)
            } finally {
                resume.countDown()
            }
        }
    }

    @Test
    fun `재적재 실패 시 기존 데이터와 다음 ID를 유지한다`() {
        val repo = InMemoryRepository<Long>({ id ->
            require(id > 0)
            id
        }) { _, id -> id }
        repo.loadAll(listOf(5L))
        assertFailsWith<IllegalArgumentException> { repo.loadAll(listOf(10L, -1L)) }
        repo.all() shouldContentEqual listOf(5L)
        repo.add(0L) shouldBeEqualTo 6L
    }
}
