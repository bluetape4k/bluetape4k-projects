package io.bluetape4k.cache.jcache

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.cache.RedisServers
import io.bluetape4k.codec.Base58
import io.bluetape4k.codec.encodeBase62
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.logging.coroutines.KLoggingChannel
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import org.junit.jupiter.api.Test
import java.util.*
import javax.cache.configuration.MutableConfiguration

class RedissonSuspendJCacheTest: AbstractSuspendJCacheTest() {

    companion object: KLoggingChannel()

    override val suspendJCache: SuspendJCache<String, Any> = RedissonSuspendJCache(
        "redis-suspend-cache-" + UUID.randomUUID().encodeBase62(),
        RedisServers.redisson,
        MutableConfiguration()
    )

    @Test
    fun `putAllFlow는 동시 쓰기 상한을 넘는 입력을 모두 저장한 뒤 반환한다`() = runSuspendIO {
        val entries = (1..129).associate { "flow-$it" to "value-$it" }
        suspendJCache.putAllFlow(entries.toList().asFlow())
        suspendJCache.getAll(entries.keys).toList().associate { it.key to it.value } shouldBeEqualTo entries
    }

    @Test
    fun `close releases wrapper but keeps Redisson JCache data`() = runSuspendIO {
        val cacheName = "redis-suspend-cache-close-" + Base58.randomString(8)
        val configuration = MutableConfiguration<String, String>().apply {
            setTypes(String::class.java, String::class.java)
        }

        val cache = RedissonSuspendJCache(cacheName, RedisServers.redisson, configuration)
        cache.put("close-key", "close-value")
        cache.close()

        val reopened = RedissonSuspendJCache(cacheName, RedisServers.redisson, configuration)
        try {
            // close()는 resource lifecycle 계약이며 저장된 cache entry 삭제는 clear()가 담당한다.
            reopened.get("close-key") shouldBeEqualTo "close-value"
        } finally {
            reopened.clear()
        }
    }

    @Test
    fun `typed lookup surfaces an existing cache type mismatch`() = runSuspendIO {
        val cacheName = "redis-suspend-cache-type-mismatch-" + Base58.randomString(8)
        val stringConfiguration = MutableConfiguration<String, String>().apply {
            setTypes(String::class.java, String::class.java)
        }
        val intConfiguration = MutableConfiguration<Int, Int>().apply {
            setTypes(Int::class.java, Int::class.java)
        }

        val stringCache = RedissonSuspendJCache(cacheName, RedisServers.redisson, stringConfiguration)
        try {
            val error = assertFailsWith<Exception> {
                RedissonSuspendJCache(cacheName, RedisServers.redisson, intConfiguration)
            }
            error::class.java.name shouldBeEqualTo "java.lang.ClassCastException"
        } finally {
            stringCache.clear()
            stringCache.close()
        }
    }
}
