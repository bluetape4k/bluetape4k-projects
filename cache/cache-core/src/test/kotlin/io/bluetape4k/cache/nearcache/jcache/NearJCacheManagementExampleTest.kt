package io.bluetape4k.cache.nearcache.jcache

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.nearcache.jcache.management.NearJCacheConfigurationMXBean
import io.bluetape4k.cache.nearcache.jcache.management.NearJCacheTierStatisticsMXBean
import io.bluetape4k.cache.nearcache.jcache.management.registerMBeans
import org.junit.jupiter.api.Test
import java.util.UUID
import javax.cache.configuration.MutableConfiguration
import javax.management.JMX
import javax.management.MBeanServerFactory

class NearJCacheManagementExampleTest {

    @Test
    fun `문서의 management 예제는 실제 Caffeine cache와 JMX proxy로 실행된다`() {
        val manager = NearJCacheConfig.CaffeineCacheManagerFactory.create()
        val suffix = UUID.randomUUID().toString()
        val configuration = MutableConfiguration<String, String>()
            .setTypes(String::class.java, String::class.java)
            .setStatisticsEnabled(true)
            .setManagementEnabled(true)
            .setStoreByValue(false)
        val front = manager.createCache("front-$suffix", configuration)
        val back = manager.createCache("back-$suffix", configuration)
        val nearCache = NearJCache(
            frontCache = front,
            backCache = back,
            config = NearJCacheConfig(frontCacheConfiguration = configuration),
            clearAuthority = NearJCacheClearAuthority.EXCLUSIVE_BACK_CACHE,
        )
        val server = MBeanServerFactory.newMBeanServer()
        val registration = nearCache.registerMBeans(server, "docs-manager", "docs-cache-$suffix")

        try {
            val names = registration.activeObjectNames.associateBy { it.getKeyProperty("type") }
            val management = JMX.newMXBeanProxy(
                server,
                names.getValue("NearJCacheConfiguration"),
                NearJCacheConfigurationMXBean::class.java,
            )
            val statistics = JMX.newMXBeanProxy(
                server,
                names.getValue("NearJCacheStatistics"),
                NearJCacheTierStatisticsMXBean::class.java,
            )

            nearCache.put("42", "Ada")
            nearCache.get("42") shouldBeEqualTo "Ada"
            statistics.getStatisticsScope() shouldBeEqualTo "NEAR_JCACHE_WRAPPER_V1"
            statistics.getSupportedOperations().contains("getAndPut").shouldBeTrue()
            management.isStatisticsEnabled.shouldBeTrue()
            management.getClearAuthority() shouldBeEqualTo "EXCLUSIVE_BACK_CACHE"

            statistics.clear()
            nearCache.get("42") shouldBeEqualTo "Ada"
            nearCache.clear()
            nearCache.get("42").shouldBeNull()
        } finally {
            nearCache.close()
            if (!back.isClosed) back.close()
            manager.isClosed.shouldBeFalse()
        }
    }
}
