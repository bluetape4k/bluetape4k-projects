package io.bluetape4k.redis.lettuce.filter

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.codec.Base58
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.redis.lettuce.AbstractLettuceTest
import io.bluetape4k.redis.lettuce.LettuceClients
import io.bluetape4k.redis.lettuce.LettuceTestUtils
import io.lettuce.core.codec.StringCodec
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class LettuceSuspendCuckooFilterTest: AbstractLettuceTest() {

    companion object: KLoggingChannel() {
        private val connection by lazy {
            LettuceClients.connect(LettuceTestUtils.client, StringCodec.UTF8)
        }
    }

    private lateinit var cuckooFilter: LettuceSuspendCuckooFilter

    @BeforeEach
    fun setup() = runSuspendIO {
        cuckooFilter = LettuceSuspendCuckooFilter(
            connection,
            "scf-${randomName()}",
            CuckooFilterOptions(capacity = 1000L, bucketSize = 4),
        )
        cuckooFilter.tryInit()
    }

    @Test
    fun `insert - contains true`() = runSuspendIO {
        val element = Base58.randomString(16)
        cuckooFilter.insert(element).shouldBeTrue()
        cuckooFilter.contains(element).shouldBeTrue()
    }

    @Test
    fun `contains - 없는 원소 false`() = runSuspendIO {
        val element = Base58.randomString(16)
        cuckooFilter.contains(element).shouldBeFalse()
    }

    @Test
    fun `delete - 삭제 후 false`() = runSuspendIO {
        val element = Base58.randomString(16)
        cuckooFilter.insert(element).shouldBeTrue()
        cuckooFilter.delete(element).shouldBeTrue()
        cuckooFilter.contains(element).shouldBeFalse()
    }

    @Test
    fun `delete - 없는 원소 삭제 시 false`() = runSuspendIO {
        val element = Base58.randomString(16)
        cuckooFilter.delete(element).shouldBeFalse()
    }

    @Test
    fun `tryInit - 이미 초기화된 경우 false`() = runSuspendIO {
        cuckooFilter.tryInit().shouldBeFalse()
    }

    @Test
    fun `tryInit - 다른 파라미터로 재초기화 시 예외`() = runSuspendIO {
        val other = LettuceSuspendCuckooFilter(
            connection,
            cuckooFilter.filterName,
            CuckooFilterOptions(capacity = 2048L, bucketSize = 8),
        )
        assertFailsWith<IllegalStateException> {
            other.tryInit()
        }
    }

    @Test
    fun `동기와 suspend 필터는 Long 경계에서도 같은 버킷 수를 계산한다`() {
        listOf(
            Triple(1L, 1, 1L),
            Triple(4L, 4, 1L),
            Triple(5L, 4, 2L),
            Triple(8L, 8, 1L),
            Triple(9L, 8, 2L),
            Triple(Long.MAX_VALUE, 1, Long.MAX_VALUE),
            Triple(Long.MAX_VALUE, 4, 1L shl 61),
            Triple(Long.MAX_VALUE, 8, 1L shl 60),
        ).forEach { (capacity, bucketSize, expected) ->
            val options = CuckooFilterOptions(capacity, bucketSize)
            val name = randomName()
            LettuceCuckooFilter(connection, name, options).numBuckets shouldBeEqualTo expected
            LettuceSuspendCuckooFilter(connection, name, options).numBuckets shouldBeEqualTo expected
        }
    }

    @Test
    fun `기존 올림 계산으로 저장한 메타데이터를 두 구현이 그대로 사용한다`() = runSuspendIO {
        val name = randomName()
        val options = CuckooFilterOptions(capacity = 9, bucketSize = 4)
        val metadata = mapOf("capacity" to "9", "bucketSize" to "4", "numBuckets" to "3", "count" to "1")
        val commands = connection.sync()
        val key = "$name:config"
        commands.hset(key, metadata)
        try {
            LettuceCuckooFilter(connection, name, options).tryInit().shouldBeFalse()
            LettuceSuspendCuckooFilter(connection, name, options).tryInit().shouldBeFalse()
            commands.hgetall(key) shouldBeEqualTo metadata
        } finally {
            commands.del(key)
        }
    }
}
