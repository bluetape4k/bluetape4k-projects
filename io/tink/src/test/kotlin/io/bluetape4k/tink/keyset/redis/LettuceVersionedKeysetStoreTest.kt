package io.bluetape4k.tink.keyset.redis

import com.google.crypto.tink.aead.AesGcmKeyManager
import com.google.crypto.tink.daead.AesSivKeyManager
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeEqualTo
import io.bluetape4k.codec.Base58
import io.bluetape4k.javatimes.days
import io.bluetape4k.junit5.concurrency.MultithreadingTester
import io.bluetape4k.junit5.time.MutableClock
import io.bluetape4k.logging.KLogging
import io.bluetape4k.testcontainers.storage.RedisServer
import io.bluetape4k.tink.AbstractTinkTest
import io.bluetape4k.tink.aead.TinkAeads
import io.bluetape4k.tink.keyset.VersionedTinkDaead
import io.lettuce.core.RedisClient
import io.lettuce.core.SetArgs
import io.lettuce.core.codec.StringCodec
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

class LettuceVersionedKeysetStoreTest: AbstractTinkTest() {

    companion object: KLogging() {
        private val redis by lazy { RedisServer.Launcher.redis }
        private val client: RedisClient by lazy { RedisServer.Launcher.LettuceLib.getRedisClient(redis.url) }
        private fun randomName(): String = "tink:keyring:${Base58.randomString(8)}"
    }

    @Test
    fun `store initializes active keyset and reuses it across instances`() {
        val keyring = randomName()
        val connection = client.connect(StringCodec.UTF8)
        val store1 = LettuceVersionedKeysetStore(connection, keyring, AesGcmKeyManager.aes256GcmTemplate())
        val store2 = LettuceVersionedKeysetStore(connection, keyring, AesGcmKeyManager.aes256GcmTemplate())

        store1.current().version shouldBeEqualTo 1L
        store2.current().version shouldBeEqualTo 1L
    }

    @RepeatedTest(REPEAT_SIZE)
    fun `versioned aead decrypts ciphertext encrypted before rotation`() {
        val keyring = randomName()
        val connection = client.connect(StringCodec.UTF8)
        val store = LettuceVersionedKeysetStore(connection, keyring, AesGcmKeyManager.aes256GcmTemplate())
        val aead = TinkAeads.versioned(store)

        val beforeText = faker.lorem().paragraph()
        val afterText = faker.lorem().paragraph()

        val beforeRotation = aead.encrypt(beforeText)
        val rotated = aead.rotate()
        val afterRotation = aead.encrypt(afterText)

        rotated.version shouldBeEqualTo 2L
        aead.decrypt(beforeRotation) shouldBeEqualTo beforeText
        aead.decrypt(afterRotation) shouldBeEqualTo afterText
    }

    @Test
    fun `rotateIfDue returns current key when period not elapsed`() {
        val keyring = randomName()
        val connection = client.connect(StringCodec.UTF8)
        val store = LettuceVersionedKeysetStore(connection, keyring, AesGcmKeyManager.aes256GcmTemplate())

        val current = store.current()
        val result = store.rotateIfDue(1.days())

        result.version shouldBeEqualTo current.version
    }

    @RepeatedTest(REPEAT_SIZE)
    fun `versioned deterministic aead keeps old ciphertext decryptable after rotation`() {
        val keyring = randomName()
        val connection = client.connect(StringCodec.UTF8)
        val store = LettuceVersionedKeysetStore(connection, keyring, AesSivKeyManager.aes256SivTemplate())
        val daead = VersionedTinkDaead(store)

        val plaintext = faker.lorem().paragraph()

        val ct1 = daead.encryptDeterministically(plaintext)
        val ct2 = daead.encryptDeterministically(plaintext)
        ct1 shouldBeEqualTo ct2

        store.rotate()

        daead.decryptDeterministically(ct1) shouldBeEqualTo plaintext
        val ct3 = daead.encryptDeterministically(plaintext)

        ct3 shouldNotBeEqualTo ct1
    }

    @Test
    fun `lock release deletes only when token matches`() {
        val connection = client.connect(StringCodec.UTF8)
        val commands = connection.sync()
        val lockKey = "${randomName()}:lock"

        commands.set(lockKey, "owner-1")
        LettuceVersionedKeysetStore.releaseLockIfOwned(commands, lockKey, "owner-1").shouldBeTrue()
        commands.get(lockKey).shouldBeNull()

        commands.set(lockKey, "owner-2")
        LettuceVersionedKeysetStore.releaseLockIfOwned(commands, lockKey, "stale-owner").shouldBeFalse()
        commands.get(lockKey) shouldBeEqualTo "owner-2"
    }

    @Test
    fun `활성화 직전에 생성 시각이 등록되면 두 이력과 활성 버전을 변경하지 않는다`() {
        client.connect(StringCodec.UTF8).use { connection ->
            val commands = connection.sync()
            val name = randomName()
            try {
                commands.set("$name:lock", "owner", SetArgs().px(30_000))
                commands.set("$name:active", "1")
                commands.hset("$name:created-at", "2", "123")
                LettuceVersionedKeysetStore.persistActivatedIfOwned(
                    commands = commands,
                    lockKey = "$name:lock",
                    keysetsKey = "$name:keysets",
                    createdAtKey = "$name:created-at",
                    activeVersionKey = "$name:active",
                    token = "owner",
                    lockTtlMillis = 30_000L,
                    version = "2",
                    keysetJson = "candidate",
                    createdAtEpochMillis = "456",
                ).shouldBeFalse()
                commands.hget("$name:keysets", "2").shouldBeNull()
                commands.hget("$name:created-at", "2") shouldBeEqualTo "123"
                commands.get("$name:active") shouldBeEqualTo "1"
            } finally {
                commands.del("$name:lock", "$name:active", "$name:keysets", "$name:created-at")
            }
        }
    }

    @Test
    fun `activation write requires live lock token`() {
        val connection = client.connect(StringCodec.UTF8)
        val commands = connection.sync()
        val keyring = randomName()
        val lockKey = "$keyring:lock"
        val keysetsKey = "$keyring:keysets"
        val createdAtKey = "$keyring:created-at"
        val activeVersionKey = "$keyring:active"

        commands.set(lockKey, "owner-1", SetArgs().px(1))
        Thread.sleep(10)

        LettuceVersionedKeysetStore.persistActivatedIfOwned(
            commands = commands,
            lockKey = lockKey,
            keysetsKey = keysetsKey,
            createdAtKey = createdAtKey,
            activeVersionKey = activeVersionKey,
            token = "owner-1",
            lockTtlMillis = 30_000L,
            version = "2",
            keysetJson = "stale-keyset",
            createdAtEpochMillis = "123",
        ).shouldBeFalse()

        commands.hget(keysetsKey, "2").shouldBeNull()
        commands.hget(createdAtKey, "2").shouldBeNull()
        commands.get(activeVersionKey).shouldBeNull()

        commands.set(lockKey, "owner-2", SetArgs().px(30_000))
        LettuceVersionedKeysetStore.persistActivatedIfOwned(
            commands = commands,
            lockKey = lockKey,
            keysetsKey = keysetsKey,
            createdAtKey = createdAtKey,
            activeVersionKey = activeVersionKey,
            token = "owner-2",
            lockTtlMillis = 30_000L,
            version = "2",
            keysetJson = "live-keyset",
            createdAtEpochMillis = "456",
        ).shouldBeTrue()

        commands.hget(keysetsKey, "2") shouldBeEqualTo "live-keyset"
        commands.hget(createdAtKey, "2") shouldBeEqualTo "456"
        commands.get(activeVersionKey) shouldBeEqualTo "2"
    }

    @Test
    fun `MultithreadingTester - concurrent rotateIfDue performs a single rotation`() {
        val keyring = randomName()
        val connection = client.connect(StringCodec.UTF8)
        val clock = MutableClock(Instant.now())
        val store = LettuceVersionedKeysetStore(
            connection = connection,
            keyringName = keyring,
            keyTemplate = AesGcmKeyManager.aes256GcmTemplate(),
            clock = clock
        )

        store.current().version shouldBeEqualTo 1L
        clock.advance(2.days())

        // 모든 worker가 같은 due window에서 rotateIfDue를 호출해도 active version은 한 번만 증가해야 한다.
        MultithreadingTester()
            .workers(8)
            .rounds(4)
            .add {
                store.rotateIfDue(1.days())
            }
            .run()

        store.current().version shouldBeEqualTo 2L
    }
}
