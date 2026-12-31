package io.bluetape4k.kafka.spring.core

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.junit.jupiter.api.Test
import reactor.core.publisher.Flux
import reactor.kafka.receiver.KafkaReceiver
import reactor.kafka.receiver.ReceiverRecord
import reactor.kafka.sender.TransactionManager
import java.util.concurrent.atomic.AtomicInteger

class ConsumerSubscriptionTest {

    @Test
    fun `종료는 활성 구독만 해제하고 외부 수집 범위와 부모 작업을 유지한다`() = runTest {
        val receiver = mockk<KafkaReceiver<String, String>>(
            relaxUnitFun = true,
            moreInterfaces = arrayOf(AutoCloseable::class),
        )
        val manager = mockk<TransactionManager>()
        val manual = SubscriptionProbe<ReceiverRecord<String, String>>()
        val auto = SubscriptionProbe<ConsumerRecord<String, String>>()
        val batch = SubscriptionProbe<ConsumerRecord<String, String>>()
        val outer = SubscriptionProbe<Flux<ConsumerRecord<String, String>>>()
        every { receiver.receive() } returns manual.flux
        every { receiver.receiveAutoAck() } returns Flux.just(auto.flux)
        every { receiver.receiveExactlyOnce(manager) } returns Flux.just(batch.flux).concatWith(outer.flux)

        val template = SuspendKafkaConsumerTemplate(receiver)
        val records = template.receive()
        val manualJob = launch { records.collect() }
        val autoJob = launch { template.receiveAutoAck().collect() }
        val transactionJob = launch { template.receiveExactlyOnce(manager).collect { it.collect() } }
        try {
            val probes = listOf(manual, auto, batch, outer)
            probes.forEach { it.started.await() }
            template.close()
            template.destroy()
            probes.forEach { it.cancellations.get() shouldBeEqualTo 1 }
            listOf(manualJob, autoJob, transactionJob).forEach {
                it.join()
                it.isCompleted.shouldBeTrue()
            }
            isActive.shouldBeTrue()
            records.firstOrNull().shouldBeNull()
            template.receiveAutoAck().firstOrNull().shouldBeNull()
            template.receiveExactlyOnce(manager).firstOrNull().shouldBeNull()
            probes.forEach { it.subscriptions.get() shouldBeEqualTo 1 }
            verify(exactly = 1) { (receiver as AutoCloseable).close() }
        } finally {
            template.close()
            manualJob.cancelAndJoin()
            autoJob.cancelAndJoin()
            transactionJob.cancelAndJoin()
        }
    }

    @Test
    fun `종료 전에 받은 트랜잭션 배치도 종료 후에는 구독하지 않는다`() = runTest {
        val receiver = mockk<KafkaReceiver<String, String>>()
        val manager = mockk<TransactionManager>()
        val probe = SubscriptionProbe<ConsumerRecord<String, String>>()
        every { receiver.receiveExactlyOnce(manager) } returns Flux.just(probe.flux)
        val template = SuspendKafkaConsumerTemplate(receiver)

        val batch = template.receiveExactlyOnce(manager).first()
        template.destroy()

        batch.firstOrNull().shouldBeNull()
        probe.subscriptions.get() shouldBeEqualTo 0
    }

    private class SubscriptionProbe<T: Any> {
        val started = CompletableDeferred<Unit>()
        val subscriptions = AtomicInteger()
        val cancellations = AtomicInteger()
        val flux: Flux<T> = Flux.never<T>()
            .doOnSubscribe {
                subscriptions.incrementAndGet()
                started.complete(Unit)
            }
            .doOnCancel { cancellations.incrementAndGet() }
    }
}
