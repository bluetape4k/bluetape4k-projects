package io.bluetape4k.kafka.spring.core

import io.bluetape4k.assertions.coInvoking
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.clients.producer.RecordMetadata
import org.apache.kafka.common.Cluster
import org.apache.kafka.common.serialization.StringSerializer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.kafka.core.KafkaOperations
import java.util.concurrent.Future

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class KafkaFlowFlushTest {

    private val operations = mockk<KafkaOperations<String, String>>(relaxUnitFun = true)

    @Test
    fun `정상 전송은 병렬 전송과 명시적 요청에서만 flush한다`() = runTest {
        MockProducer(Cluster.empty(), true, null, StringSerializer(), StringSerializer()).use { producer ->
            every { operations.execute<Future<RecordMetadata>>(any()) } answers {
                firstArg<KafkaOperations.ProducerCallback<String, String, Future<RecordMetadata>>>().doInKafka(producer)
            }
            val records = flowOf(ProducerRecord("topic", "key", "value"))
            operations.sendAndForget(records)
            verify(exactly = 0) { operations.flush() }
            operations.sendAndForget(records, needFlush = true)
            verify(exactly = 1) { operations.flush() }
            operations.sendFlowAsParallel(records)
            verify(exactly = 2) { operations.flush() }
        }
    }

    @Test
    fun `실패하면 flush 없이 최초 예외를 유지한다`() = runTest {
        verifyOriginalCause(SendFailure("upstream"))
    }

    @Test
    fun `취소하면 flush 없이 최초 취소를 유지한다`() = runTest {
        verifyOriginalCause(SendCancellation("cancelled"))
    }

    // 코루틴 스택 복구가 예외를 복제하지 않도록 전송 정보를 가진 예외로 동일성을 검증한다.
    private class SendFailure(val topic: String): RuntimeException(topic)
    private class SendCancellation(val topic: String): CancellationException(topic)

    private suspend inline fun <reified T: Throwable> verifyOriginalCause(cause: T) {
        every { operations.flush() } throws IllegalStateException("unexpected flush")
        val records = flow<ProducerRecord<String, String>> { throw cause }
        val failure = coInvoking { operations.sendAndForget(records, needFlush = true) } shouldThrow T::class
        failure shouldBeSameInstanceAs cause
        (coInvoking { operations.sendFlowAsParallel(records) } shouldThrow T::class) shouldBeSameInstanceAs cause
        verify(exactly = 0) { operations.flush() }
    }
}
