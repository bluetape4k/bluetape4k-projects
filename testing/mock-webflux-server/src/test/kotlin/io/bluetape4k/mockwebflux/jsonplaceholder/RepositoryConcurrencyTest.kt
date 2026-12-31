package io.bluetape4k.mockwebflux.jsonplaceholder

import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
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
}
