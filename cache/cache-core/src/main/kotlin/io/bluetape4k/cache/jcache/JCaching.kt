package io.bluetape4k.cache.jcache

import com.github.benmanes.caffeine.jcache.spi.CaffeineCachingProvider
import io.bluetape4k.logging.KLogging
import org.cache2k.jcache.provider.JCacheProvider
import org.ehcache.jsr107.EhcacheCachingProvider
import javax.cache.CacheManager
import javax.cache.configuration.Configuration
import kotlin.concurrent.withLock

/**
 * 공급자별로 열린 [CacheManager]를 공유한다. 개별 캐시 사용이 끝날 때 매니저를 닫지 않는다.
 * 애플리케이션이 공유 매니저를 종료하면 다음 조회에서 공급자로부터 열린 매니저를 다시 얻는다.
 */
object JCaching: KLogging() {

    private class ReopenableCacheManager(
        private val factory: () -> CacheManager,
    ) {
        @Volatile
        private var current: CacheManager? = null

        fun get(): CacheManager {
            current?.takeUnless { it.isClosed }?.let { return it }
            return jcacheLock.withLock {
                current?.takeUnless { it.isClosed } ?: factory().also { current = it }
            }
        }
    }

    /**
     * [Cache2k](https://cache2k.org/) 를 사용하는 [javax.cache.Cache]`<K, V>`를 제공합니다.
     */
    object Cache2k {
        private val manager = ReopenableCacheManager { jcacheManager<JCacheProvider>() }

        /**
         * Cache2K 에서 제공하는 [CacheManager]
         */
        val cacheManager: CacheManager
            get() = manager.get()

        /**
         * [CacheManager] 에서 [JCache]`<K, V>` 를 생성하거나 가져옵니다.
         *
         * ```kotlin
         * val cache = JCaching.Cache2k.getOrCreate<String, Int>("myCache")
         * cache.put("hello", 5)
         * val value = cache.get("hello")
         * // value == 5
         * ```
         *
         * @param name 캐시 이름
         * @param configuration 캐시 설정
         */
        inline fun <reified K, reified V> getOrCreate(
            name: String,
            configuration: Configuration<K, V> = getDefaultJCacheConfiguration(),
        ): JCache<K, V> =
            cacheManager.getOrCreate(name, configuration)
    }

    /**
     * [Caffeine](https://github.com/ben-manes/caffeine) 를 사용하는 [javax.cache.Cache]`<K, V>`를 제공합니다.
     */
    object Caffeine {
        private val manager = ReopenableCacheManager { jcacheManager<CaffeineCachingProvider>() }

        /**
         * Caffeine 에서 제공하는 [CacheManager]
         */
        val cacheManager: CacheManager
            get() = manager.get()

        /**
         * [CacheManager] 에서 [JCache]`<K, V>` 를 생성하거나 가져옵니다.
         *
         * ```kotlin
         * val cache = JCaching.Caffeine.getOrCreate<String, String>("default") {
         *    this.withExpiryPolicy(TouchedExpiryPolicy(Duration.ONE_MINUTE))
         *    this.withValueSerializer(StringSerializer())
         *    this.withKeySerializer(StringSerializer())
         * }
         * ```
         *
         * @param name 캐시 이름
         * @param configuration 캐시 설정
         */
        inline fun <reified K, reified V> getOrCreate(
            name: String,
            configuration: Configuration<K, V> = getDefaultJCacheConfiguration(),
        ): JCache<K, V> =
            cacheManager.getOrCreate(name, configuration)
    }

    /**
     * [Ehcache](https://www.ehcache.org/) 를 사용하는 [javax.cache.Cache]`<K, V>`를 제공합니다.
     */
    object EhCache {

        private val manager = ReopenableCacheManager { jcacheManager<EhcacheCachingProvider>() }

        /**
         * Ehcache 에서 제공하는 [CacheManager]
         */
        val cacheManager: CacheManager
            get() = manager.get()

        /**
         * [CacheManager] 에서 [JCache]`<K, V>` 를 생성하거나 가져옵니다.
         *
         * ```kotlin
         * val cache = JCaching.EhCache.getOrCreate<String, Int>("myCache")
         * cache.put("hello", 5)
         * val value = cache.get("hello")
         * // value == 5
         * ```
         *
         * @param name 캐시 이름
         * @param configuration 캐시 설정
         */
        inline fun <reified K, reified V> getOrCreate(
            name: String,
            configuration: Configuration<K, V> = getDefaultJCacheConfiguration(),
        ): JCache<K, V> =
            cacheManager.getOrCreate(name, configuration)
    }

}
