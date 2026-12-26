package io.bluetape4k.kafka.spring.core

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.runTest
import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.common.TopicPartition
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import reactor.core.publisher.Mono
import reactor.core.publisher.Sinks
import reactor.kafka.receiver.KafkaReceiver
import java.util.function.Function

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class ConsumerLagTest {

    private val receiver = mockk<KafkaReceiver<String, String>>(
        moreInterfaces = arrayOf(AutoCloseable::class),
        relaxUnitFun = true,
    )
    private val consumer = mockk<Consumer<String, String>>()
    private val first = TopicPartition("orders", 0)
    private val second = TopicPartition("orders", 1)

    private fun template(): SuspendKafkaConsumerTemplate<String, String> {
        every { receiver.doOnConsumer<Any>(any()) } answers {
            val callback = firstArg<Function<Consumer<String, String>, Any>>()
            Mono.fromCallable { callback.apply(consumer) }
        }
        return SuspendKafkaConsumerTemplate(receiver)
    }

    @Test
    fun `두 번의 일괄 조회로 미커밋과 지연 0을 구분하고 합계를 계산한다`() = runTest {
        val third = TopicPartition("orders", 2)
        val fourth = TopicPartition("orders", 3)
        val keys = linkedSetOf(second, first, third, fourth)
        val input = keys.toMutableSet()
        every { consumer.committed(keys) } answers {
            input.clear()
            mapOf(
                first to OffsetAndMetadata(100),
                third to OffsetAndMetadata(5),
                fourth to OffsetAndMetadata(2),
            )
        }
        every { consumer.endOffsets(keys.toList()) } returns
            mapOf(first to 120L, second to 80L, third to 5L, fourth to 7L)

        val result = template().use { it.consumerLag(input) }
        result.partitions.keys.toList() shouldBeEqualTo keys.toList()
        result.partitions.getValue(first) shouldBeEqualTo PartitionLag(120, 100)
        result.partitions.getValue(first).lag shouldBeEqualTo 20L
        result.partitions.getValue(second) shouldBeEqualTo PartitionLag(80, null)
        result.partitions.getValue(second).lag shouldBeEqualTo null
        result.partitions.getValue(third).lag shouldBeEqualTo 0L
        result.uncommittedPartitions shouldBeEqualTo setOf(second)
        result.totalLag shouldBeEqualTo 25L
        assertFailsWith<UnsupportedOperationException> { (result.partitions as MutableMap).clear() }
        assertFailsWith<UnsupportedOperationException> { (result.uncommittedPartitions as MutableSet).clear() }
        verify(exactly = 1) { consumer.committed(keys) }
        verify(exactly = 1) { consumer.endOffsets(keys.toList()) }
        confirmVerified(consumer)
    }

    @Test
    fun `커밋 값이 null이면 합계에서 제외한다`() = runTest {
        @Suppress("UNCHECKED_CAST")
        val commits = mapOf(first to null) as Map<TopicPartition, OffsetAndMetadata>
        every { consumer.committed(any<Set<TopicPartition>>()) } returns commits
        every { consumer.endOffsets(any()) } returns mapOf(first to 15L)
        val result = template().use { it.consumerLag(setOf(first)) }
        result.totalLag shouldBeEqualTo 0L
        result.uncommittedPartitions shouldBeEqualTo setOf(first)
        result.partitions.getValue(first).lag shouldBeEqualTo null
    }

    @Test
    fun `빈 입력은 조회를 생략한다`() = runTest {
        val result = template().use { it.consumerLag(emptySet()) }
        result.partitions.size shouldBeEqualTo 0
        result.totalLag shouldBeEqualTo 0L
        verify(exactly = 0) { receiver.doOnConsumer<Any>(any()) }
    }

    @Test
    fun `끝을 초과한 커밋은 원본을 보존하고 지연만 0으로 제한한다`() = runTest {
        every { consumer.committed(any<Set<TopicPartition>>()) } returns mapOf(first to OffsetAndMetadata(125))
        every { consumer.endOffsets(any()) } returns mapOf(first to 120L)
        val result = template().use { it.consumerLag(setOf(first)) }
        result.partitions.getValue(first) shouldBeEqualTo PartitionLag(120, 125)
        result.partitions.getValue(first).lag shouldBeEqualTo 0L
        result.totalLag shouldBeEqualTo 0L
    }

    @Test
    fun `끝 오프셋 누락이나 산술 범위 초과를 숨기지 않는다`() = runTest {
        every { consumer.committed(any<Set<TopicPartition>>()) } returns
            mapOf(first to OffsetAndMetadata(0), second to OffsetAndMetadata(0))
        every { consumer.endOffsets(any()) } returns emptyMap()
        template().use { template ->
            assertFailsWith<IllegalStateException> { template.consumerLag(setOf(first)) }
            every { consumer.endOffsets(any()) } returns mapOf(first to Long.MAX_VALUE, second to 1L)
            assertFailsWith<ArithmeticException> { template.consumerLag(setOf(first, second)) }
        }
        assertFailsWith<ArithmeticException> { PartitionLag(Long.MAX_VALUE, -1) }
    }

    @Test
    fun `첫 조회 실패 시 끝 오프셋을 조회하지 않는다`() = runTest {
        val failure = IllegalArgumentException("committed")
        every { consumer.committed(any<Set<TopicPartition>>()) } throws failure
        template().use { template ->
            val thrown = assertFailsWith<IllegalArgumentException> { template.consumerLag(setOf(first)) }
            thrown.message shouldBeEqualTo failure.message
        }
        verify(exactly = 0) { consumer.endOffsets(any()) }
    }

    @Test
    fun `수신기 종료로 두 번째 조회가 실패하면 부분 결과를 반환하지 않는다`() = runTest {
        val failure = IllegalStateException("receiver closed")
        every { consumer.committed(any<Set<TopicPartition>>()) } returns emptyMap()
        every { consumer.endOffsets(any()) } throws failure
        template().use { template ->
            val thrown = assertFailsWith<IllegalStateException> { template.consumerLag(setOf(first)) }
            thrown.message shouldBeEqualTo failure.message
        }
    }

    @Test
    fun `첫 조회 중 취소하면 구독을 해제하고 다음 조회를 생략한다`() = runTest {
        val subscribed = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        every { receiver.doOnConsumer<Any>(any()) } returns Mono.never<Any>()
            .doOnSubscribe { subscribed.complete(Unit) }
            .doOnCancel { cancelled.complete(Unit) }

        SuspendKafkaConsumerTemplate(receiver).use { template ->
            val job = launch { template.consumerLag(setOf(first)) }
            subscribed.await()
            job.cancelAndJoin()
            cancelled.isCompleted shouldBeEqualTo true
            verify(exactly = 1) { receiver.doOnConsumer<Any>(any()) }
        }
    }

    @Test
    fun `생성자에 전달한 맵이 바뀌어도 합계와 상세가 일치한다`() {
        val source = mutableMapOf(first to PartitionLag(120, 100))
        val result = ConsumerLag(source)
        source.clear()
        result.partitions.getValue(first).lag shouldBeEqualTo result.totalLag
    }

    @Test
    fun `첫 응답이 도착한 뒤 재개 전에 취소하면 다음 조회를 시작하지 않는다`() = runTest {
        val response = Sinks.one<Any>()
        every { receiver.doOnConsumer<Any>(any()) } returns response.asMono()
        SuspendKafkaConsumerTemplate(receiver).use { template ->
            val job = launch { template.consumerLag(setOf(first)) }
            yield()
            response.tryEmitValue(emptyMap<TopicPartition, OffsetAndMetadata>()).orThrow()
            job.cancelAndJoin()
            verify(exactly = 1) { receiver.doOnConsumer<Any>(any()) }
        }
    }

    @Test
    fun `두 번째 응답을 기다리는 중 템플릿을 닫으면 수신기 오류가 전달된다`() = runTest {
        val response = Sinks.one<Any>()
        val waiting = CompletableDeferred<Unit>()
        every { receiver.doOnConsumer<Any>(any()) } returns
            Mono.just<Any>(emptyMap<TopicPartition, OffsetAndMetadata>()) andThen
            response.asMono().doOnSubscribe { waiting.complete(Unit) }
        every { (receiver as AutoCloseable).close() } answers {
            response.tryEmitError(IllegalStateException("closed")).orThrow()
        }
        val template = SuspendKafkaConsumerTemplate(receiver)
        val job = launch {
            val thrown = assertFailsWith<IllegalStateException> { template.consumerLag(setOf(first)) }
            thrown.message shouldBeEqualTo "closed"
        }
        waiting.await()
        template.close()
        job.join()
    }
}
