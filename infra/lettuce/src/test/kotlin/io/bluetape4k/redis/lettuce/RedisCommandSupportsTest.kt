package io.bluetape4k.redis.lettuce

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.junit5.concurrency.StructuredTaskScopeTester
import io.bluetape4k.logging.KLogging
import io.lettuce.core.RedisClient
import io.lettuce.core.RedisConnectionException
import io.lettuce.core.api.StatefulRedisConnection
import io.lettuce.core.api.sync.RedisCommands
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class RedisCommandSupportsTest: AbstractLettuceTest() {

    companion object: KLogging()

    @AfterEach
    fun teardown() {
        RedisCommandSupports.clearCache()
    }

    @Test
    fun `supports - 기본 명령어 GET은 항상 지원`() {
        RedisCommandSupports.supports(client, "GET").shouldBeTrue()
    }

    @Test
    fun `supports - 알 수 없는 명령은 미지원으로 응답한다`() {
        RedisCommandSupports.supports(client, "NONEXISTENTCMD12345").shouldBeFalse()
    }

    @Test
    fun `supports - 동시 조회 시 미지원 응답도 한 번만 조회하고 연결을 닫는다`() {
        val redis = mockk<RedisClient>()
        val connection = mockk<StatefulRedisConnection<String, String>>()
        every { redis.connect() } returns connection
        every { connection.sync().commandInfo("UNKNOWN") } returns emptyList()
        every { connection.close() } just runs

        StructuredTaskScopeTester().rounds(16).add {
            RedisCommandSupports.supports(redis, "unknown").shouldBeFalse()
        }.run()

        verify(exactly = 1) { redis.connect() }
        verify(exactly = 1) { connection.close() }
    }

    @Test
    fun `supports - 연결 실패는 전파한다`() {
        val redis = mockk<RedisClient>()
        every { redis.connect() } throws RedisConnectionException("연결 실패")
        assertFailsWith<RedisConnectionException> { RedisCommandSupports.supports(redis, "GET") }
    }

    @Test
    fun `supports - 일시적인 명령 조회 실패 후 복구되면 성공 결과만 캐시한다`() {
        val redis = mockk<RedisClient>()
        val connection = mockk<StatefulRedisConnection<String, String>>()
        val commands = mockk<RedisCommands<String, String>>()
        every { redis.connect() } returns connection
        every { connection.sync() } returns commands
        every { connection.close() } just runs
        every { commands.commandInfo("GET") } throws IllegalStateException("조회 실패") andThen listOf("GET")

        RedisCommandSupports.supports(redis, "GET").shouldBeFalse()
        RedisCommandSupports.supports(redis, "get").shouldBeTrue()
        RedisCommandSupports.supports(redis, "GET").shouldBeTrue()
        verify(exactly = 2) { commands.commandInfo("GET") }
        verify(exactly = 2) { connection.close() }
    }

    @Test
    fun `supports - 대소문자 무관하게 동작`() {
        val upper = RedisCommandSupports.supports(client, "HSET")
        val lower = RedisCommandSupports.supports(client, "hset")
        upper shouldBeEqualTo lower
    }

    @Test
    fun `supportsHSetEx - Redis 서버 버전에 따라 결과 반환`() {
        // 결과에 관계없이 예외 없이 완료되어야 함
        val result = runCatching { RedisCommandSupports.supportsHSetEx(client) }
        result.isSuccess.shouldBeTrue()
    }

    @Test
    fun `supportsLMPop - Redis 7+에서 지원`() {
        val result = runCatching { RedisCommandSupports.supportsLMPop(client) }
        result.isSuccess.shouldBeTrue()
    }

    @Test
    fun `supportsWaitAof - Redis 7_2+에서 지원`() {
        val result = runCatching { RedisCommandSupports.supportsWaitAof(client) }
        result.isSuccess.shouldBeTrue()
    }

    @Test
    fun `clearCache - 캐시를 초기화한다`() {
        RedisCommandSupports.supports(client, "GET")
        RedisCommandSupports.clearCache()
        RedisCommandSupports.supports(client, "GET").shouldBeTrue()
    }
}
