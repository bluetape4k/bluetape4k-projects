package io.bluetape4k.hibernate.cache.lettuce

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeNull
import io.bluetape4k.javatimes.hours
import io.bluetape4k.javatimes.millis
import io.bluetape4k.javatimes.minutes
import io.bluetape4k.javatimes.seconds
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import org.junit.jupiter.api.Test
import java.time.Duration

/**
 * [LettuceNearCacheProperties] 파싱 및 빌드 로직 단위 테스트.
 *
 * Redis 연결 없이 순수 설정 파싱 / 검증 동작을 확인한다.
 */
class LettuceNearCachePropertiesTest {

    companion object: KLogging()

    @Test
    fun `default로 끝나는 Region도 개별 TTL을 유지한다`() {
        val props = LettuceNearCacheProperties.from(
            mapOf(
                "hibernate.cache.lettuce.redis_ttl.default" to "120s",
                "hibernate.cache.lettuce.redis_ttl.app.default" to "5s",
                "hibernate.cache.lettuce.redis_ttl.app.other" to "6s",
            )
        )

        props.redisTtlDefault shouldBeEqualTo 120.seconds()
        props.regionTtls shouldBeEqualTo mapOf("app.default" to 5.seconds(), "app.other" to 6.seconds())
        props.buildNearCacheConfig("app.default").redisTtl shouldBeEqualTo 5.seconds()
        props.buildNearCacheConfig("app.other").redisTtl shouldBeEqualTo 6.seconds()
        props.buildNearCacheConfig("app.missing").redisTtl shouldBeEqualTo 120.seconds()
        props.buildNearCacheConfig("default-update-timestamps-region").redisTtl.shouldBeNull()
    }

    @Test
    fun `기본값으로 생성 시 모든 필드가 합리적인 초기값을 가진다`() {
        val props = LettuceNearCacheProperties()

        props.redisUri shouldBeEqualTo "redis://localhost:6379"
        props.codec shouldBeEqualTo "lz4fory"
        props.localMaxSize shouldBeEqualTo 10_000L
        props.localExpireAfterWrite shouldBeEqualTo 30.minutes()
        props.redisTtlDefault shouldBeEqualTo 120.seconds()
        props.useResp3.shouldBeTrue()
        props.recordLocalStats.shouldBeFalse()
        props.regionTtls.shouldBeEmpty()
    }

    @Test
    fun `duration 단위 ms 파싱 - 밀리초`() {
        val props = LettuceNearCacheProperties.from(
            mapOf("hibernate.cache.lettuce.redis_ttl.default" to "500ms")
        )

        log.debug { "props.redisTtlDefault: ${props.redisTtlDefault}" }
        props.redisTtlDefault shouldBeEqualTo 500.millis()
    }

    @Test
    fun `duration 단위 s 파싱 - 초`() {
        val props = LettuceNearCacheProperties.from(
            mapOf("hibernate.cache.lettuce.redis_ttl.default" to "90s")
        )

        log.debug { "props.redisTtlDefault: ${props.redisTtlDefault}" }
        props.redisTtlDefault shouldBeEqualTo 90.seconds()
    }

    @Test
    fun `duration 단위 m 파싱 - 분`() {
        val props = LettuceNearCacheProperties.from(
            mapOf("hibernate.cache.lettuce.local.expire_after_write" to "15m")
        )

        log.debug { "props.localExpireAfterWrite: ${props.localExpireAfterWrite}" }
        props.localExpireAfterWrite shouldBeEqualTo 15.minutes()
    }

    @Test
    fun `duration 단위 h 파싱 - 시간`() {
        val props = LettuceNearCacheProperties.from(
            mapOf("hibernate.cache.lettuce.local.expire_after_write" to "2h")
        )

        log.debug { "props.localExpireAfterWrite: ${props.localExpireAfterWrite}" }
        props.localExpireAfterWrite shouldBeEqualTo 2.hours()
    }

    @Test
    fun `duration 단위 미지정 시 초로 파싱된다`() {
        val props = LettuceNearCacheProperties.from(
            mapOf("hibernate.cache.lettuce.redis_ttl.default" to "300")
        )

        log.debug { "props.redisTtlDefault: ${props.redisTtlDefault}" }
        props.redisTtlDefault shouldBeEqualTo 300.seconds()
    }

    @Test
    fun `region별 TTL이 기본 TTL보다 우선 적용된다`() {
        val props = LettuceNearCacheProperties.from(
            mapOf(
                "hibernate.cache.lettuce.redis_ttl.default" to "60s",
                "hibernate.cache.lettuce.redis_ttl.mySpecialRegion" to "600s",
            )
        )
        log.debug { "props.redisTtlDefault: ${props.redisTtlDefault}" }

        val generalConfig = props.buildNearCacheConfig("someOtherRegion")
        val specialConfig = props.buildNearCacheConfig("mySpecialRegion")

        log.debug { "generalConfig.redisTtl: ${generalConfig.redisTtl}" }
        log.debug { "specialConfig.redisTtl: ${specialConfig.redisTtl}" }

        generalConfig.redisTtl shouldBeEqualTo 60.seconds()
        specialConfig.redisTtl shouldBeEqualTo 600.seconds()
    }

    @Test
    fun `timestamps region의 TTL은 항상 null이다`() {
        val props = LettuceNearCacheProperties.from(
            mapOf("hibernate.cache.lettuce.redis_ttl.default" to "120s")
        )
        log.debug { "props.redisTtlDefault: ${props.redisTtlDefault}" }

        val tsConfig = props.buildNearCacheConfig(
            org.hibernate.cache.spi.RegionFactory.DEFAULT_UPDATE_TIMESTAMPS_REGION_UNQUALIFIED_NAME
        )

        log.debug { "tsConfig.redisTtl: ${tsConfig.redisTtl}" }
        tsConfig.redisTtl.shouldBeNull()
    }

    @Test
    fun `buildNearCacheConfig에서 cacheName이 regionName과 일치한다`() {
        val props = LettuceNearCacheProperties()
        val regionName = "io.bluetape4k.example.MyEntity"

        val config = props.buildNearCacheConfig(regionName)

        log.debug { "config.cacheName: ${config.cacheName}" }
        config.cacheName shouldBeEqualTo regionName
    }

    @Test
    fun `redis_ttl_default가 null인 경우 TTL 없이 영속 저장된다`() {
        // from()에서 default가 Duration이므로, 직접 생성으로 테스트
        val props = LettuceNearCacheProperties(redisTtlDefault = null)
        val config = props.buildNearCacheConfig("anyRegion")

        log.debug { "config.redisTtl: ${config.redisTtl}" }
        config.redisTtl.shouldBeNull()
    }

    @Test
    fun `지원되는 모든 20가지 codec에 대해 createCodec이 성공한다`() {
        val codecs = listOf(
            "jdk", "kryo", "fory", "fastfory",
            "gzipjdk", "gzipkryo", "gzipfory", "gzipfastfory",
            "lz4jdk", "lz4kryo", "lz4fory", "lz4fastfory",
            "snappyjdk", "snappykryo", "snappyfory", "snappyfastfory",
            "zstdjdk", "zstdkryo", "zstdfory", "zstdfastfory",
        )

        codecs.forEach { codecName ->
            val props = LettuceNearCacheProperties(codec = codecName)
            props.createCodec().shouldNotBeNull()
            log.debug { "props.codec: ${props.codec}" }
        }
    }

    @Test
    fun `FastFory codec 5종은 설정 이름으로 생성해 값을 직렬화 왕복한다`() {
        val codecs = listOf(
            "default",
            "fastfory",
            "gzipfastfory",
            "lz4fastfory",
            "snappyfastfory",
            "zstdfastfory",
        )
        val original = mapOf(
            "region" to "Customer",
            "id" to 42L,
        )

        codecs.forEach { codecName ->
            val codec = LettuceNearCacheProperties(codec = codecName).createCodec()
            log.debug { "codec: $codec" }
            codec.decodeValue(codec.encodeValue(original)) shouldBeEqualTo original
        }
    }

    @Test
    fun `codec 이름이 대소문자를 구분하지 않는다`() {
        val propsUpper = LettuceNearCacheProperties.from(
            mapOf("hibernate.cache.lettuce.codec" to "LZ4FASTFORY")
        )

        log.debug { "propsUpper.codec: ${propsUpper.codec}" }
        propsUpper.createCodec().shouldNotBeNull()
    }

    @Test
    fun `잘못된 boolean 설정은 즉시 실패한다`() {
        assertFailsWith<IllegalArgumentException> {
            LettuceNearCacheProperties.from(
                mapOf("hibernate.cache.lettuce.use_resp3" to "yes")
            )
        }
    }

    @Test
    fun `음수 local max size는 즉시 실패한다`() {
        assertFailsWith<IllegalArgumentException> {
            LettuceNearCacheProperties.from(
                mapOf("hibernate.cache.lettuce.local.max_size" to "-1")
            )
        }
    }

    @Test
    fun `음수 duration은 즉시 실패한다`() {
        assertFailsWith<IllegalArgumentException> {
            LettuceNearCacheProperties(
                redisTtlDefault = Duration.ofSeconds(-1)
            )
        }
    }

    @Test
    fun `빈 redisUri는 즉시 실패한다`() {
        assertFailsWith<IllegalArgumentException> {
            LettuceNearCacheProperties(redisUri = "")
        }
    }
}
