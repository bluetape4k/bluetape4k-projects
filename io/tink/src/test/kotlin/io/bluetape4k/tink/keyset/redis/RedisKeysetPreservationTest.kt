package io.bluetape4k.tink.keyset.redis

import com.google.crypto.tink.aead.AesGcmKeyManager
import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.codec.Base58
import io.bluetape4k.testcontainers.storage.RedisServer
import io.bluetape4k.tink.AbstractTinkTest
import io.bluetape4k.tink.keyset.VersionedKeysetStore
import io.lettuce.core.codec.StringCodec
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.Duration

class RedisKeysetPreservationTest: AbstractTinkTest() {

    enum class Operation {
        CURRENT, ROTATE, ROTATE_IF_DUE;

        fun runOn(store: VersionedKeysetStore) = when (this) {
            CURRENT       -> store.current()
            ROTATE        -> store.rotate()
            ROTATE_IF_DUE -> store.rotateIfDue(Duration.ofDays(1))
        }
    }

    companion object {
        private val redis by lazy { RedisServer.Launcher.redis }
        private val redisson by lazy { RedisServer.Launcher.RedissonLib.getRedisson(redis.url) }
    }

    private val template = AesGcmKeyManager.aes256GcmTemplate()

    @ParameterizedTest
    @EnumSource(Operation::class)
    fun `Lettuce는 빈 저장소에서만 초기화하고 불일치 시 이력을 보존한다`(operation: Operation) {
        val client = RedisServer.Launcher.LettuceLib.getRedisClient(redis.url)
        client.connect(StringCodec.UTF8).use { connection ->
            val commands = connection.sync()
            val name = "tink:test:" + Base58.randomString(12)
            val store = LettuceVersionedKeysetStore(connection, name, template)
            val active = "$name:active"
            val keys = "$name:keysets"
            val times = "$name:created-at"
            try {
                verifyPreservation(
                    operation, store,
                    setActive = { if (it == null) commands.del(active) else commands.set(active, it) },
                    removeTime = { commands.hdel(times, it) },
                    removeKey = { commands.hdel(keys, it) },
                    snapshot = { Triple(commands.get(active), commands.hgetall(keys), commands.hgetall(times)) },
                )
            } finally {
                commands.del(active, keys, times)
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Operation::class)
    fun `Redisson은 빈 저장소에서만 초기화하고 불일치 시 이력을 보존한다`(operation: Operation) {
        val client = redisson
        val name = "tink:test:" + Base58.randomString(12)
        val store = RedissonVersionedKeysetStore(client, name, template)
        val active = client.getBucket<String>("$name:active")
        val keys = client.getMap<String, String>("$name:keysets")
        val times = client.getMap<String, String>("$name:created-at")
        try {
            verifyPreservation(
                operation, store,
                setActive = { if (it == null) active.delete() else active.set(it) },
                removeTime = { times.remove(it) },
                removeKey = { keys.remove(it) },
                snapshot = { Triple(active.get(), keys.readAllMap(), times.readAllMap()) },
            )
        } finally {
            active.delete()
            keys.delete()
            times.delete()
        }
    }

    private fun verifyPreservation(
        operation: Operation,
        store: VersionedKeysetStore,
        setActive: (String?) -> Unit,
        removeTime: (String) -> Unit,
        removeKey: (String) -> Unit,
        snapshot: () -> Triple<String?, Map<String, String>, Map<String, String>>,
    ) {
        fun expectUnchanged() {
            val before = snapshot()
            assertFailsWith<IllegalStateException> { operation.runOn(store) }
            // 실패 메시지에 키 자료를 출력하지 않는다.
            (snapshot() == before).shouldBeTrue()
        }

        setActive("broken")
        expectUnchanged()
        setActive(null)
        operation.runOn(store).version shouldBeEqualTo 1L
        for (invalid in listOf("broken", null, "0", "-1", "01", "9223372036854775808", "3")) {
            setActive(invalid)
            expectUnchanged()
        }
        setActive("1")
        store.rotate().version shouldBeEqualTo 2L
        setActive("1")
        expectUnchanged()
        removeKey("2")
        expectUnchanged()
        removeTime("2")
        removeTime("1")
        expectUnchanged()
        setActive(null)
        expectUnchanged()
        removeKey("1")
        store.current()
        removeKey("1")
        expectUnchanged()
        setActive(null)
        expectUnchanged()
    }
}
