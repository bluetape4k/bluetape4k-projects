package io.bluetape4k.tink.keyset.redis

import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import io.bluetape4k.concurrent.tryLock
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.support.requireNotBlank
import io.bluetape4k.tink.keyset.VersionedKeysetHandle
import io.bluetape4k.tink.keyset.VersionedKeysetStore
import io.bluetape4k.tink.keyset.keysetHandleOf
import io.bluetape4k.tink.keyset.toJsonKeyset
import io.bluetape4k.tink.registerTink
import org.redisson.api.RedissonClient
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

/**
 * `RedissonClient`를 직접 사용한 Redis 기반 versioned Tink keyset 저장소입니다.
 *
 * 저장되는 keyset JSON은 Tink key material을 포함합니다. 운영 환경에서는 Redis 접근 제어, 전송/저장 구간 암호화,
 * 백업 보호, KMS/HSM 기반 envelope 보호 같은 별도 key-management 통제를 적용하세요.
 */
class RedissonVersionedKeysetStore(
    private val redisson: RedissonClient,
    keyringName: String,
    private val keyTemplate: KeyTemplate,
    private val clock: Clock = Clock.systemUTC(),
): VersionedKeysetStore {

    companion object: KLogging()

    private val keyringName = keyringName.requireNotBlank("keyringName")
    private val activeVersionBucket = redisson.getBucket<String>("$keyringName:active")
    private val keysetsMap = redisson.getMap<String, String>("$keyringName:keysets")
    private val createdAtMap = redisson.getMap<String, String>("$keyringName:created-at")
    private val lock = redisson.getLock("$keyringName:lock")

    init {
        registerTink()
    }

    override fun current(): VersionedKeysetHandle =
        readActive(locked = false) ?: withLock {
            readActive(locked = true) ?: createAndActivate(1L)
        }

    private fun readActive(locked: Boolean): VersionedKeysetHandle? =
        readActiveKeyset(
            rawVersion = activeVersionBucket.get(),
            locked = locked,
            hasHistory = { keysetsMap.size > 0 || createdAtMap.size > 0 },
            hasVersion = { keysetsMap.containsKey(it) || createdAtMap.containsKey(it) },
        )

    override fun find(version: Long): VersionedKeysetHandle? {
        val keysetJson = keysetsMap[version.toString()] ?: return null
        val createdAtEpochMillis = createdAtMap[version.toString()]?.toLongOrNull() ?: return null
        return VersionedKeysetHandle(
            version = version,
            createdAt = Instant.ofEpochMilli(createdAtEpochMillis),
            keysetHandle = keysetHandleOf(keysetJson),
        )
    }

    override fun rotate(): VersionedKeysetHandle =
        withLock {
            val version = readActive(locked = true)?.version ?: 0L
            createAndActivate(Math.incrementExact(version))
        }

    override fun rotateIfDue(rotationPeriod: Duration): VersionedKeysetHandle {
        require(rotationPeriod > Duration.ZERO) { "rotationPeriod must be positive." }
        return withLock {
            val current = readActive(locked = true) ?: return@withLock createAndActivate(1L)
            if (Duration.between(current.createdAt, Instant.now(clock)) >= rotationPeriod) {
                createAndActivate(Math.incrementExact(current.version))
            } else {
                current
            }
        }
    }

    private fun createAndActivate(version: Long): VersionedKeysetHandle {
        val keyset = VersionedKeysetHandle(
            version = version,
            createdAt = Instant.now(clock),
            keysetHandle = KeysetHandle.generateNew(keyTemplate.toParameters(), RegistryConfiguration.get()),
        )
        check(lock.isHeldByCurrentThread) { "Lost lock ownership for keyring=$keyringName" }
        val field = version.toString()
        check(keysetsMap.fastPutIfAbsent(field, keyset.keysetHandle.toJsonKeyset())) { "이미 저장된 Keyset입니다." }
        check(createdAtMap.fastPutIfAbsent(field, keyset.createdAt.toEpochMilli().toString())) { "이미 저장된 생성 시각입니다." }
        activeVersionBucket.set(field)
        log.debug { "Keyset 활성 버전 변경 완료. version=$version" }
        return keyset
    }

    private inline fun <T> withLock(action: () -> T): T {
        check(lock.tryLock(5.seconds)) { "Failed to acquire lock for keyring=$keyringName" }

        return withObservedCleanup(
            action = { action() },
            cleanup = {
                check(lock.isHeldByCurrentThread) { "Lock ownership was lost for keyring=$keyringName" }
                lock.unlock()
            },
        )
    }
}
