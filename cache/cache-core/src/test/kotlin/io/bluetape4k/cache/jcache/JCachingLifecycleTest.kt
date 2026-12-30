package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeSameInstanceAs
import io.bluetape4k.cache.cache2k.defaultCache2kManager
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import javax.cache.CacheManager
import kotlin.time.Duration.Companion.seconds
import org.junit.jupiter.api.Test

class JCachingLifecycleTest {

    @Test
    fun `Cache2k 매니저는 종료 후 동시 호출에서 한 번만 재생성된다`() {
        val original = defaultCache2kManager
        verifyRecreation { JCaching.Cache2k.cacheManager }
        original.isClosed.shouldBeTrue()
        defaultCache2kManager.isClosed.shouldBeFalse()
    }

    @Test
    fun `Caffeine 매니저는 종료 후 동시 호출에서 한 번만 재생성된다`() {
        verifyRecreation { JCaching.Caffeine.cacheManager }
    }

    @Test
    fun `Ehcache 매니저는 종료 후 동시 호출에서 한 번만 재생성된다`() {
        verifyRecreation { JCaching.EhCache.cacheManager }
    }

    private fun verifyRecreation(manager: () -> CacheManager) {
        val previous = manager()
        previous shouldBeSameInstanceAs manager()
        previous.close()

        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(8)
        try {
            val futures = List(8) {
                executor.submit<CacheManager> {
                    start.await(5.seconds).shouldBeTrue()
                    manager()
                }
            }
            start.countDown()
            val recreated = futures.map { it.get(5.seconds) }
            recreated.forEach { it.isClosed.shouldBeFalse() }
            recreated.drop(1).forEach { it shouldBeSameInstanceAs recreated.first() }
            recreated.first() shouldNotBeSameInstanceAs previous
        } finally {
            executor.shutdownNow()
        }
    }
}
