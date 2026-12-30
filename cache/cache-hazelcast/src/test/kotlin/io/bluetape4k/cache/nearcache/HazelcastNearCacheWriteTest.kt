package io.bluetape4k.cache.nearcache

import com.hazelcast.core.EntryEvent
import com.hazelcast.core.HazelcastInstance
import com.hazelcast.map.IMap
import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeZero
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.UUID
import java.util.concurrent.CompletableFuture

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class HazelcastNearCacheWriteTest {

    private val map = mockk<IMap<String, String>>(relaxed = true)
    private val instance = mockk<HazelcastInstance> {
        every { getMap<String, String>(any()) } returns map
    }
    private val failure = IllegalStateException("write failed")
    private val batch = mapOf("existing" to "changed", "missing" to "new")
    private val stored = mutableMapOf("existing" to "old")

    init {
        every { map.get(any<String>()) } answers { stored[firstArg<String>()] }
        every { map.getAsync(any()) } answers { CompletableFuture.completedFuture(stored[firstArg<String>()]) }
    }

    @Test
    fun `단건 저장이 실패하면 미저장 값을 노출하지 않는다`() {
        every { map.set("missing", "new") } throws failure
        HazelcastNearCache<String>(instance).use { cache ->
            val thrown = assertFailsWith<IllegalStateException> { cache.put("missing", "new") }
            thrown.message shouldBeEqualTo failure.message
            cache.get("missing").shouldBeNull()
        }
    }

    @Test
    fun `비동기 저장 실패와 취소를 전파하고 이전 로컬 값을 무효화한다`() = runSuspendIO {
        every { map.setAsync("missing", "new") } returns CompletableFuture.failedFuture(failure)
        val cancelled = CancellationException("cancel")
        every { map.setAsync("existing", "changed") } answers {
            stored["existing"] = "changed"
            CompletableFuture.failedFuture(cancelled)
        }
        val cache = HazelcastSuspendNearCache<String>(instance)
        try {
            val thrown = assertFailsWith<IllegalStateException> { cache.put("missing", "new") }
            thrown.message shouldBeEqualTo failure.message
            cache.get("missing").shouldBeNull()
            cache.get("existing") shouldBeEqualTo "old"
            assertFailsWith<CancellationException> { cache.put("existing", "changed") }
            cache.localCacheSize().shouldBeZero()
            cache.get("existing") shouldBeEqualTo "changed"
        } finally {
            cache.close()
        }
    }

    @Test
    fun `쓰기 성공 후 원격 변경 이벤트가 로컬 값을 무효화한다`() {
        val listener = slot<HazelcastEntryEventListener<String>>()
        every { map.addEntryListener(capture(listener), true) } returns UUID.randomUUID()
        every { map.set("existing", "new") } answers { stored["existing"] = "new" }
        val update = mockk<EntryEvent<String, String>> {
            every { key } returns "existing"
            every { member.localMember() } returns false
        }
        HazelcastNearCache<String>(instance).use { cache ->
            cache.put("existing", "new")
            stored["existing"] shouldBeEqualTo "new"
            cache.get("existing") shouldBeEqualTo "new"
            stored["existing"] = "remote"
            listener.captured.entryUpdated(update)
            cache.localCacheSize().shouldBeZero()
            cache.get("existing") shouldBeEqualTo "remote"
        }
    }

    private fun failBatch(partial: Boolean) {
        every { map.putAll(batch) } answers {
            if (partial) stored["existing"] = "changed"
            throw failure
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `일괄 실패 시 부분 반영 여부와 무관하게 후면에서 다시 읽는다`(partial: Boolean) {
        failBatch(partial)
        HazelcastNearCache<String>(instance).use { cache ->
            cache.get("existing") shouldBeEqualTo "old"
            val thrown = assertFailsWith<IllegalStateException> { cache.putAll(batch) }
            thrown.message shouldBeEqualTo failure.message
            cache.get("existing") shouldBeEqualTo stored["existing"]
            cache.get("missing").shouldBeNull()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `suspend 일괄 실패 이후에도 후면에 저장된 값만 노출한다`(partial: Boolean) = runSuspendIO {
        failBatch(partial)
        val cache = HazelcastSuspendNearCache<String>(instance)
        try {
            cache.get("existing") shouldBeEqualTo "old"
            val thrown = assertFailsWith<IllegalStateException> { cache.putAll(batch) }
            thrown.message shouldBeEqualTo failure.message
            cache.get("existing") shouldBeEqualTo stored["existing"]
            cache.get("missing").shouldBeNull()
        } finally {
            cache.close()
        }
    }
}
