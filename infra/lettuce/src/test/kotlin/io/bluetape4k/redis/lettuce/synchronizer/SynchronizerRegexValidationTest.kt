package io.bluetape4k.redis.lettuce.synchronizer

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.redis.lettuce.synchronizer.internal.deriveLatchKeys
import io.bluetape4k.redis.lettuce.synchronizer.internal.deriveSemaphoreKeys
import io.lettuce.core.codec.StringCodec
import org.junit.jupiter.api.Test

class SynchronizerRegexValidationTest {

    @Test
    fun `namespace는 콜론과 허용 문자의 최대 길이를 보존한다`() {
        val namespace = "n:" + "a".repeat(126)
        namespace.length shouldBeEqualTo 128

        SemaphoreConfig(namespace = namespace, hashTag = "slot").namespace shouldBeEqualTo namespace
        LatchConfig(namespace = namespace, hashTag = "slot").namespace shouldBeEqualTo namespace

        listOf("", "a".repeat(129), "has space", ":prefix", "bad{slot}").forEach { invalid ->
            assertFailsWith<IllegalArgumentException> { SemaphoreConfig(namespace = invalid) }
            assertFailsWith<IllegalArgumentException> { LatchConfig(namespace = invalid) }
        }
    }

    @Test
    fun `name과 hashTag의 경계 및 키 생성 규칙을 유지한다`() {
        val name = "n" + "-._".repeat(42) + "1"
        val hashTag = "slot-1._".repeat(16)
        val config = SemaphoreConfig(namespace = "orders:v1", hashTag = hashTag)
        val keys = deriveSemaphoreKeys(name, config, StringCodec.UTF8)

        keys.available shouldBeEqualTo "orders:v1:{$hashTag}:semaphore:$name:available"
        deriveLatchKeys(name, LatchConfig(namespace = "orders:v1", hashTag = hashTag), StringCodec.UTF8)
            .count shouldBeEqualTo "orders:v1:{$hashTag}:latch:$name:count"

        listOf(
            "",
            "-starts-with-dash",
            "contains space",
            "contains:colon",
            "contains/{brace}",
            "a".repeat(129),
        ).forEach { invalid ->
            assertFailsWith<IllegalArgumentException> {
                deriveSemaphoreKeys(invalid, SemaphoreConfig(), StringCodec.UTF8)
            }
            assertFailsWith<IllegalArgumentException> {
                deriveSemaphoreKeys("valid", SemaphoreConfig(hashTag = invalid), StringCodec.UTF8)
            }
        }
    }
}
