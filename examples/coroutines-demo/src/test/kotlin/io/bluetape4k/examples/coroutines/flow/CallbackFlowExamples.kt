package io.bluetape4k.examples.coroutines.flow

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.coroutines.assertResult
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeIn
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.codec.Base58
import io.bluetape4k.concurrent.await
import io.bluetape4k.coroutines.flow.extensions.log
import io.bluetape4k.coroutines.support.log
import io.bluetape4k.junit5.awaitility.untilSuspending
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.logging.debug
import io.bluetape4k.support.toUtf8Bytes
import io.bluetape4k.testcontainers.mq.KafkaServer
import io.bluetape4k.utils.ShutdownQueue
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.apache.kafka.clients.producer.Callback
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.clients.producer.RecordMetadata
import org.apache.kafka.common.header.internals.RecordHeaders
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.testcontainers.utility.DockerImageName
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.seconds

class CallbackFlowExamples {

    companion object: KLoggingChannel() {
        private const val DIAGNOSTICS_DIRECTORY_PROPERTY = "bluetape4k.testcontainers.diagnostics.dir"
        private const val MAX_RAW_LOG_BYTES = 2_000_000
        private const val MAX_DOCKER_INSPECT_OUTPUT_BYTES = 4_096
        private val KAFKA_IMAGE_REF = DockerImageName.parse(KafkaServer.IMAGE + ":" + KafkaServer.TAG).toString()
    }

    /**
     * Kafka Producer callback을 `callbackFlow`로 변환하고 backpressure·취소·정리 경계를 검증하는 예제다.
     */
    data class Message(val id: Long, val body: String)
    data class Result(val id: Long)

    interface ProduceApi {
        suspend fun produce(message: Message, callback: suspend (Result) -> Unit)
    }

    private class FakeProductApi: ProduceApi {
        override suspend fun produce(message: Message, callback: suspend (Result) -> Unit) {
            delay(100.microseconds)
            val result = Result(message.id)
            log.debug { "Create result. module=callback-flow, recordCount=1, failureKind=none" }
            callback(result)
        }
    }

    // Kafka Producing 에 쓸 수 있다
    private fun flowFrom(api: ProduceApi, message: Flow<Message>) =
        callbackFlow {
            val callback = { result: Result ->
                channel.trySend(result)
                Unit
            }

            message
                .onEach { message -> api.produce(message, callback) }
                .onCompletion { channel.close() }
                .collect()
        }

    /**
     * kotlinx.coroutines는 suspend 경계에서 호출자 stack을 복원하려고 예외를 복사할 수 있다.
     * 이 형태만 unwrap하고 임의의 same-type cause는 원래 identity와 진단 정보를 유지한다.
     */
    private fun Throwable.unwrapRecoveredCoroutineCause(): Throwable {
        val nested = cause ?: return this
        val recoveredAtCoroutineBoundary = stackTrace.any { it.className == "_COROUTINE._BOUNDARY._" }
        if (!recoveredAtCoroutineBoundary || nested.javaClass != javaClass || nested.message != message) {
            return this
        }
        suppressed.forEach { suppressedCause ->
            if (suppressedCause !== nested && nested.suppressed.none { it === suppressedCause }) {
                nested.addSuppressed(suppressedCause)
            }
        }
        return nested
    }

    private fun producerResults(
        records: Flow<ProducerRecord<String, String>>,
        producerFactory: () -> Producer<String, String>,
        channelCapacity: Int = 16,
        maxInFlight: Int = 16,
        beforeRegister: (() -> Unit)? = null,
    ): Flow<RecordMetadata> {
        require(channelCapacity in 1..16) { "channelCapacity must be between 1 and 16" }
        require(maxInFlight in 1..16) { "maxInFlight must be between 1 and 16" }

        return callbackFlow {
            var producer: Producer<String, String>? = null

            class DownstreamCancellation(val cause: CancellationException)

            val terminalState = AtomicReference<Any?>(null)
            val permits = Semaphore(maxInFlight)
            val callbackFlowJob = currentCoroutineContext()[Job]

            fun isDownstreamCancelled(): Boolean = terminalState.get() is DownstreamCancellation

            fun terminalCause(): Throwable? = when (val terminal = terminalState.get()) {
                is DownstreamCancellation -> terminal.cause
                is Throwable -> terminal
                else         -> null
            }

            class SendState {
                val future = AtomicReference<Future<RecordMetadata>?>(null)
                val completed = AtomicBoolean()
            }

            val inFlight = ConcurrentHashMap.newKeySet<SendState>()
            val sendRegistrationClosed = AtomicBoolean()
            val sendsDrained = CompletableDeferred<Unit>()
            val upstreamJobRef = AtomicReference<Job?>()

            fun completeDrainIfReady() {
                if (sendRegistrationClosed.get() && inFlight.isEmpty()) {
                    sendsDrained.complete(Unit)
                }
            }

            fun cancelState(state: SendState) {
                state.future.get()?.cancel(false)
                if (state.completed.compareAndSet(false, true)) {
                    inFlight.remove(state)
                    permits.release()
                    completeDrainIfReady()
                }
            }

            fun cancelInFlight() {
                inFlight.toList().forEach(::cancelState)
            }

            fun failOnce(cause: Throwable) {
                if (terminalState.compareAndSet(null, cause)) {
                    cancelInFlight()
                    upstreamJobRef.get()?.cancel(CancellationException("producer terminal failure", cause))
                    close(cause)
                } else {
                    log.debug { "late Kafka callback ignored; failureKind=${cause::class.simpleName}" }
                }
            }

            fun complete(state: SendState, metadata: RecordMetadata?, cause: Exception?) {
                if (!state.completed.compareAndSet(false, true)) return
                try {
                    if (cause != null) {
                        failOnce(cause.unwrapRecoveredCoroutineCause())
                    } else if (metadata != null) {
                        val result = trySend(metadata)
                        if (result.isFailure && !result.isClosed && !isDownstreamCancelled()) {
                            failOnce(IllegalStateException("callback buffer is full"))
                        }
                    } else {
                        failOnce(IllegalStateException("Kafka callback returned neither metadata nor failure"))
                    }
                } finally {
                    inFlight.remove(state)
                    permits.release()
                    completeDrainIfReady()
                }
            }

            fun callbackFor(state: SendState): Callback = Callback { metadata, cause ->
                complete(state, metadata, cause)
            }

            val upstreamJob = launch(context = Dispatchers.IO, start = CoroutineStart.LAZY) {
                try {
                    val activeProducer = producerFactory()
                    producer = activeProducer
                    records.collect { record ->
                        permits.acquire()
                        val state = SendState()
                        beforeRegister?.invoke()
                        if (terminalCause() != null || isDownstreamCancelled()) {
                            cancelState(state)
                            currentCoroutineContext().ensureActive()
                            return@collect
                        }
                        inFlight += state
                        if (terminalCause() != null || isDownstreamCancelled()) {
                            cancelState(state)
                            currentCoroutineContext().ensureActive()
                            return@collect
                        }
                        try {
                            val future = activeProducer.send(record, callbackFor(state))
                            state.future.set(future)
                            if (terminalCause() != null || isDownstreamCancelled()) {
                                cancelState(state)
                            }
                        } catch (cause: CancellationException) {
                            cancelState(state)
                            if (!isDownstreamCancelled()) failOnce(cause.unwrapRecoveredCoroutineCause())
                            throw cause
                        } catch (cause: Throwable) {
                            cancelState(state)
                            failOnce(cause.unwrapRecoveredCoroutineCause())
                            throw cause
                        }
                        currentCoroutineContext().ensureActive()
                    }
                } catch (cause: CancellationException) {
                    if (!isDownstreamCancelled()) failOnce(cause.unwrapRecoveredCoroutineCause())
                    throw cause
                } catch (cause: Throwable) {
                    failOnce(cause.unwrapRecoveredCoroutineCause())
                    throw cause
                } finally {
                    sendRegistrationClosed.set(true)
                    completeDrainIfReady()
                    producer?.let { activeProducer ->
                        withContext(NonCancellable + Dispatchers.IO) {
                            var cleanupFailure: Throwable? = null
                            var cleanupCancellation: CancellationException? = null
                            try {
                                withTimeout(10.seconds) {
                                    sendsDrained.await()
                                    runInterruptible { activeProducer.flush() }
                                }
                            } catch (cause: TimeoutCancellationException) {
                                cleanupFailure = cause.unwrapRecoveredCoroutineCause()
                                cancelInFlight()
                                if (!isDownstreamCancelled()) failOnce(cause.unwrapRecoveredCoroutineCause())
                            } catch (cause: CancellationException) {
                                cleanupFailure = cause.unwrapRecoveredCoroutineCause()
                                cleanupCancellation = cause.unwrapRecoveredCoroutineCause() as? CancellationException
                                cancelInFlight()
                                if (!isDownstreamCancelled()) failOnce(cause.unwrapRecoveredCoroutineCause())
                            } catch (cause: Throwable) {
                                cleanupFailure = cause.unwrapRecoveredCoroutineCause()
                                cancelInFlight()
                                if (!isDownstreamCancelled()) failOnce(cause.unwrapRecoveredCoroutineCause())
                            }

                            var closeFailure: Throwable? = null
                            var closeCancellation: CancellationException? = null
                            try {
                                withTimeout(5.seconds) {
                                    runInterruptible { activeProducer.close(Duration.ofSeconds(5)) }
                                }
                            } catch (cause: CancellationException) {
                                closeFailure = cause.unwrapRecoveredCoroutineCause()
                                closeCancellation = cause.unwrapRecoveredCoroutineCause() as? CancellationException
                            } catch (cause: Throwable) {
                                closeFailure = cause.unwrapRecoveredCoroutineCause()
                            }

                            val first = terminalCause()
                            if (first != null && cleanupFailure != null && first !== cleanupFailure) {
                                first.addSuppressed(cleanupFailure)
                            }
                            if (first != null && closeFailure != null && first !== closeFailure) {
                                first.addSuppressed(closeFailure)
                            }
                            if (first == null && closeFailure != null && !isDownstreamCancelled()) {
                                failOnce(closeFailure)
                            }
                            if (terminalCause() == null && !isDownstreamCancelled()) close()
                            if (cleanupCancellation != null && terminalCause() == null) {
                                throw cleanupCancellation
                            }
                            if (closeCancellation != null && terminalCause() == null) {
                                throw closeCancellation
                            }
                        }
                    }
                }
            }.log("upstreamJob")

            upstreamJobRef.set(upstreamJob)
            upstreamJob.start()
            awaitClose {
                val cancellation = callbackFlowJob
                    ?.takeIf { it.isCancelled }
                    ?.getCancellationException()
                    ?: CancellationException("collector cancelled")
                terminalState.compareAndSet(null, DownstreamCancellation(cancellation))
                cancelInFlight()
                upstreamJob.cancel(cancellation)
            }
        }
            .buffer(channelCapacity, onBufferOverflow = BufferOverflow.SUSPEND)
            .catch { cause ->
                throw cause.unwrapRecoveredCoroutineCause()
            }
    }

    @Test
    fun `callback failure preserves first cause and closes producer once`() = runSuspendIO {
        val failure = IllegalStateException("callback failure")
        val producer = TrackingProducer(callbackError = failure)

        val error = assertFailsWith<IllegalStateException> {
            producerResults(flowOf(record("failure")), { producer.producer }).toList()
        }

        error.assertIdentityOrDirectCause(failure)
        producer.closeCount.get() shouldBeEqualTo 1
        producer.callbackCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `same type callback wrapper without coroutine boundary preserves wrapper identity`() = runSuspendIO {
        val original = IllegalStateException("callback root")
        val wrapper = IllegalStateException("callback wrapper", original)
        val producer = TrackingProducer(callbackError = wrapper)

        val error = assertFailsWith<IllegalStateException> {
            producerResults(flowOf(record("wrapper")), { producer.producer }).toList()
        }

        error.assertIdentityOrDirectCause(wrapper)
        error.cause?.let { it.cause ?: it } shouldBeSameInstanceAs original
        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `backpressure fails without dropping callback and closes producer once`() = runSuspendIO {
        val producer = TrackingProducer(holdCallbacks = true)
        val collectorGate = CompletableDeferred<Unit>()
        val firstItemReceived = CompletableDeferred<Unit>()
        supervisorScope {
            val collection = async {
                var received = 0
                producerResults(
                    records = flowOf(
                        record("one"),
                        record("two"),
                        record("three")
                    ),
                    producerFactory = { producer.producer },
                    channelCapacity = 1,
                    maxInFlight = 2,
                ).collect {
                    val index = received
                    received += 1
                    if (index == 0) {
                        firstItemReceived.complete(Unit)
                        collectorGate.await()
                    }
                }
            }

            withTimeout(5.seconds) { producer.twoSendsStarted.await() }
            producer.pendingSends.distinct().size shouldBeEqualTo 2
            producer.fireCallback()
            withTimeout(5.seconds) { firstItemReceived.await() }
            withTimeout(5.seconds) { producer.allSendsStarted.await() }
            producer.pendingSends.distinct().size shouldBeEqualTo 3
            producer.fireCallback()
            producer.fireCallback()
            collectorGate.complete(Unit)
            val error = assertFailsWith<IllegalStateException> {
                withTimeout(10.seconds) { collection.await() }
            }

            error.message shouldBeEqualTo "callback buffer is full"
            producer.closeCount.get() shouldBeEqualTo 1
            producer.callbackCount.get() shouldBeEqualTo 3
        }
    }

    @Test
    fun `in-flight permit is released after callback`() = runSuspendIO {
        val producer = TrackingProducer()

        producerResults(
            records = flowOf(record("permit-one"), record("permit-two")),
            producerFactory = { producer.producer },
            channelCapacity = 2,
            maxInFlight = 1,
        ).toList()

        producer.callbackCount.get() shouldBeEqualTo 2
    }

    @Test
    fun `collector cancellation rethrows CancellationException and closes producer once`() = runSuspendIO {
        val producer = TrackingProducer(holdCallbacks = true)
        val task = async {
            producerResults(flowOf(record("cancel")), { producer.producer }).toList()
        }

        withTimeout(5.seconds) { producer.sendStarted.await() }
        task.cancel()
        await.atMost(Duration.ofSeconds(5)) untilSuspending { producer.cancelledPendingSends() > 0 }
        val cancellation = assertFailsWith<CancellationException> { task.await() }

        producer.closeCount.get() shouldBeEqualTo 1
        producer.pendingSend.isCancelled.shouldBeTrue()
        producer.cancelledPendingSends() shouldBeEqualTo 1

        producer.fireLateCallback()
        producer.callbackCount.get() shouldBeEqualTo 0
        producer.lateCallbackCount.get() shouldBeEqualTo 1

        val afterLate = assertFailsWith<CancellationException> { task.await() }
        afterLate shouldBeInstanceOf cancellation::class
        afterLate.message shouldBeEqualTo cancellation.message
    }

    @Test
    fun `collector cancellation wins over a concurrent callback failure`() = runSuspendIO {
        val callbackFailure = IllegalStateException("late callback failure")
        val callbackStarted = CountDownLatch(1)
        val callbackGate = CountDownLatch(1)
        val producer = TrackingProducer(
            callbackError = callbackFailure,
            holdCallbacks = true,
            callbackStarted = callbackStarted,
            callbackGate = callbackGate,
        )
        val task = async {
            producerResults(flowOf(record("concurrent-cancel")), { producer.producer }).toList()
        }

        withTimeout(5.seconds) { producer.sendStarted.await() }
        val callback = async(Dispatchers.IO) { producer.fireCallback() }
        callbackStarted.await(5.seconds).shouldBeTrue()
        task.cancel()

        await atMost 5.seconds untilSuspending {
            producer.closeCount.get() > 0
        }

        callbackGate.countDown()
        callback.await()

        assertFailsWith<CancellationException> {
            task.await()
        }
        producer.closeCount.get() shouldBeEqualTo 1
        producer.callbackCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `collector cancellation cancels every in-flight send`() = runSuspendIO {
        val producer = TrackingProducer(holdCallbacks = true)
        val task = async {
            producerResults(
                records = flowOf(record("cancel-one"), record("cancel-two")),
                producerFactory = { producer.producer },
                maxInFlight = 2,
            ).toList()
        }.log("task")

        withTimeout(5.seconds) { producer.twoSendsStarted.await() }
        task.cancel()

        await atMost 5.seconds untilSuspending { producer.cancelledPendingSends() >= 2 }

        assertFailsWith<CancellationException> { task.await() }
        producer.closeCount.get() shouldBeEqualTo 1
        producer.cancelledPendingSends() shouldBeEqualTo 2
    }

    @Test
    fun `collector cancellation during registration handoff releases the send state`() = runSuspendIO {
        val producer = TrackingProducer(holdCallbacks = true)
        val registrationStarted = CountDownLatch(1)
        val releaseRegistration = CountDownLatch(1)
        val task = async {
            producerResults(
                records = flowOf(record("cancel-registration")),
                producerFactory = { producer.producer },
                beforeRegister = {
                    registrationStarted.countDown()
                    releaseRegistration.await(5.seconds)
                },
            ).toList()
        }.log("task")

        registrationStarted.await(5.seconds).shouldBeTrue()
        task.cancel()
        releaseRegistration.countDown()

        assertFailsWith<CancellationException> {
            task.await()
        }

        await atMost 5.seconds untilSuspending {
            producer.closeCount.get() > 0
        }

        producer.closeCount.get() shouldBeEqualTo 1
        producer.sendCount.get() shouldBeEqualTo producer.cancelledPendingSends()
        producer.pendingSends.all { it.isCancelled }.shouldBeTrue()
    }

    @Test
    fun `collector cancellation keeps its outcome when close fails`() = runSuspendIO {
        val closeFailure = IllegalStateException("close after cancellation")
        val producer = TrackingProducer(holdCallbacks = true, closeError = closeFailure)
        val cancellation = CancellationException("collector cancellation")
        val task = async {
            producerResults(flowOf(record("cancel-close-failure")), { producer.producer }).toList()
        }

        withTimeout(5.seconds) { producer.sendStarted.await() }
        task.cancel(cancellation)

        val observed = assertFailsWith<CancellationException> { task.await() }

        producer.closeCount.get() shouldBeEqualTo 1
        observed.message shouldBeEqualTo cancellation.message

        val cancellationCleanup = sequenceOf(observed, observed.cause)
            .filterNotNull()
            .flatMap { it.suppressed.asSequence() }
        cancellationCleanup.single().cause shouldBeSameInstanceAs closeFailure
    }

    @Test
    fun `cancellation immediately after producer creation closes it once`() = runSuspendIO {
        val producer = TrackingProducer(holdCallbacks = true)
        val factoryStarted = CompletableDeferred<Unit>()
        val task = async {
            producerResults(
                flowOf(record("immediate-cancel")),
                {
                    factoryStarted.complete(Unit)
                    producer.producer
                },
            ).toList()
        }.log("task")

        withTimeout(5.seconds) { factoryStarted.await() }
        task.cancel()

        assertFailsWith<CancellationException> { task.await() }

        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `factory and synchronous send failures are terminal causes`() = runSuspendIO {
        val factoryFailure = IllegalArgumentException("factory failure")
        val factoryError = assertFailsWith<IllegalArgumentException> {
            producerResults(
                flowOf(record("factory")), { throw factoryFailure }
            ).toList()
        }
        factoryError.assertIdentityOrDirectCause(factoryFailure)

        val sendFailure = IllegalStateException("send failure")
        val sendProducer = TrackingProducer(sendError = sendFailure)

        val sendError = assertFailsWith<IllegalStateException> {
            producerResults(flowOf(record("send")), { sendProducer.producer }).toList()
        }

        sendError.assertIdentityOrDirectCause(sendFailure)
        sendProducer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `malformed callback without metadata or failure is terminal`() = runSuspendIO {
        val producer = TrackingProducer(callbackWithoutMetadata = true)

        val error = assertFailsWith<IllegalStateException> {
            producerResults(
                flowOf(
                    record("malformed-callback")
                ), { producer.producer }
            ).toList()
        }

        error.message shouldBeEqualTo "Kafka callback returned neither metadata nor failure"
        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `producer factory is invoked once for each collection`() = runSuspendIO {
        val producer = TrackingProducer()
        val factoryCalls = AtomicInteger()

        producerResults(
            records = flowOf(record("factory-once"), record("factory-twice")),
            producerFactory = {
                factoryCalls.incrementAndGet()
                producer.producer
            },
        ).toList()

        factoryCalls.get() shouldBeEqualTo 1
        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `empty registration flushes and closes producer once`() = runSuspendIO {
        val producer = TrackingProducer()

        producerResults(emptyFlow(), { producer.producer }).toList()

        producer.sendCount.get() shouldBeEqualTo 0
        producer.flushCount.get() shouldBeEqualTo 1
        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `normal completion drains callbacks flushes and closes once`() = runSuspendIO {
        val producer = TrackingProducer()

        producerResults(
            flowOf(record("normal")), { producer.producer }
        ).toList()

        producer.flushCount.get() shouldBeEqualTo 1
        producer.closeCount.get() shouldBeEqualTo 1
        producer.callbackCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `mixed synchronous and asynchronous callbacks drain before close`() = runSuspendIO {
        val producer = TrackingProducer(heldSendIndexes = setOf(2))
        val collection = async {
            producerResults(
                flowOf(record("sync"), record("async")),
                { producer.producer },
            ).toList()
        }.log("collection")

        withTimeout(5.seconds) { producer.twoSendsStarted.await() }
        producer.flushCount.get() shouldBeEqualTo 0
        producer.closeCount.get() shouldBeEqualTo 0

        producer.fireCallback()
        collection.await()

        producer.callbackCount.get() shouldBeEqualTo 2
        producer.flushCount.get() shouldBeEqualTo 1
        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `flush failure becomes the terminal cause after callback drain`() = runSuspendIO {
        val flushFailure = IllegalStateException("flush failure")
        val producer = TrackingProducer(flushError = flushFailure)

        val error = assertFailsWith<IllegalStateException> {
            producerResults(
                flowOf(record("flush-failure")), { producer.producer }
            ).toList()
        }

        error.assertIdentityOrDirectCause(flushFailure)
        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `upstream exception remains primary and cleanup failure is suppressed`() = runSuspendIO {
        val upstreamFailure = IllegalArgumentException("upstream failure")
        val closeFailure = IllegalStateException("close failure")
        val producer = TrackingProducer(closeError = closeFailure)

        val error = assertFailsWith<IllegalArgumentException> {
            producerResults(
                flow {
                    emit(record("before-upstream-failure"))
                    throw upstreamFailure
                },
                { producer.producer },
            ).toList()
        }

        error.assertIdentityOrDirectCause(upstreamFailure)
        upstreamFailure.suppressed.single().cause shouldBeSameInstanceAs closeFailure
        producer.closeCount.get() shouldBeEqualTo 1
    }

    @Test
    fun `channel and in flight bounds reject invalid values`() = runSuspendIO {
        assertFailsWith<IllegalArgumentException> {
            producerResults(
                flowOf(record("invalid-capacity")),
                { TrackingProducer().producer },
                channelCapacity = 0,
            ).toList()
        }

        assertFailsWith<IllegalArgumentException> {
            producerResults(
                flowOf(record("invalid-in-flight")),
                { TrackingProducer().producer },
                maxInFlight = 17,
            ).toList()
        }
    }

    @Test
    fun `callback drain timeout cancels pending sends and preserves timeout cause`() = runSuspendIO(20.seconds) {
        val producer = TrackingProducer(holdCallbacks = true)

        val error = assertFailsWith<TimeoutCancellationException> {
            producerResults(
                flowOf(record("timeout")), { producer.producer }
            ).toList()
        }

        error.shouldBeInstanceOf<TimeoutCancellationException>()
        producer.closeCount.get() shouldBeEqualTo 1
        producer.pendingSend.isCancelled.shouldBeTrue()
        producer.cancelledPendingSends() shouldBeEqualTo 1
    }

    @Test
    fun `failure diagnostics export a bounded pre-cleanup broker log`(@TempDir tempDir: Path) {
        val containerId = "a".repeat(12)
        val imageDigest =
            "confluentinc/cp-kafka@sha256:bea85690affc276519dfc3c6bc21062d586b3ecd91867b21899782e113228cfc"

        writeKafkaFailureDiagnostics(
            containerId = containerId,
            logs = "x".repeat(2_100_000).toUtf8Bytes(),
            outputDirectory = tempDir,
            name = "callback-flow-kafka",
            image = KAFKA_IMAGE_REF,
            imageId = "sha256:${"b".repeat(64)}",
            imageDigest = imageDigest,
            created = "2026-08-30T00:00:00Z",
        )

        val rawLog = tempDir.resolve("$containerId.log")
        val metadata = tempDir.resolve("$containerId.metadata")

        Files.exists(rawLog).shouldBeTrue()
        Files.size(rawLog) shouldBeEqualTo 2_000_000L
        Files.readString(metadata).let { receipt ->
            log.debug { "receipt=$receipt" }
            receipt shouldContain "id=$containerId"
            receipt shouldContain "image=$imageDigest"
            receipt shouldContain "image_id=sha256:${"b".repeat(64)}"
            receipt shouldContain "image_digest=$imageDigest"
            receipt shouldContain "created=2026-08-30T00:00:00Z"
        }
    }

    @Test
    fun `Kafka image inspect output resolves only an immutable repository digest`() {
        val digest =
            "confluentinc/cp-kafka@sha256:bea85690affc276519dfc3c6bc21062d586b3ecd91867b21899782e113228cfc"

        parseKafkaImageDigest("confluentinc/cp-kafka:7.5.16\n$digest\n") shouldBeEqualTo digest

        assertFailsWith<IllegalArgumentException> {
            parseKafkaImageDigest("confluentinc/cp-kafka:7.5.16\n")
        }
        assertFailsWith<IllegalArgumentException> {
            parseKafkaImageDigest("$digest\nconfluentinc/cp-kafka@sha256:${"c".repeat(64)}\n")
        }
    }

    @Test
    fun `real Kafka producer callbacks become metadata flow`(@TempDir tempDir: Path) = runSuspendIO {
        val topic = "epic-1422-callback-${Base58.randomString(8)}"
        val records = (0 until 8).map { index ->
            ProducerRecord(topic, "key-$index", "value-$index")
        }

        val broker: KafkaServer = KafkaServer(DockerImageName.parse(KAFKA_IMAGE_REF))
            .apply(ShutdownQueue::register)

        try {
            broker.start()
            ShutdownQueue.register(broker)
            val consumer = KafkaServer.Launcher.createStringConsumer(broker)
            try {
                consumer.subscribe(listOf(topic))
                val metadata = producerResults(
                    records = records.asFlow(),
                    producerFactory = { KafkaServer.Launcher.createStringProducer(broker) },
                ).toList()

                metadata shouldHaveSize records.size

                val polled = withTimeout(10.seconds) {
                    buildList {
                        while (size < records.size) {
                            addAll(consumer.poll(Duration.ofMillis(250)).toList())
                        }
                    }
                }
                polled shouldHaveSize records.size

                val diagnosticsDirectory = configuredDiagnosticsDirectory() ?: tempDir
                writeKafkaFailureDiagnostics(broker, diagnosticsDirectory)

                val containerId = broker.containerId
                val receipt = Files.readString(diagnosticsDirectory.resolve("$containerId.metadata"))

                receipt shouldContain "id=$containerId"
                receipt shouldContain "image_id=${broker.containerInfo.imageId}"
                receipt shouldContain "created=${broker.containerInfo.created}"
                val image = receipt.lineSequence().first { it.startsWith("image=") }.substringAfter('=')
                val imageDigest = receipt.lineSequence().first { it.startsWith("image_digest=") }.substringAfter('=')
                image.startsWith("confluentinc/cp-kafka@sha256:").shouldBeTrue()
                image shouldBeEqualTo imageDigest

                Files.size(diagnosticsDirectory.resolve("$containerId.log")).shouldBeIn(1..MAX_RAW_LOG_BYTES.toLong())
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    withTimeout(5.seconds) {
                        runInterruptible { consumer.close(Duration.ofSeconds(5)) }
                    }
                }
            }
        } catch (failure: Throwable) {
            try {
                val outputDirectory = configuredDiagnosticsDirectory()
                if (outputDirectory != null && broker.isRunning) {
                    withContext(NonCancellable) {
                        writeKafkaFailureDiagnostics(broker, outputDirectory)
                    }
                }
            } catch (diagnosticFailure: Exception) {
                failure.addSuppressed(diagnosticFailure)
            }
            throw failure
        }
    }

    private fun configuredDiagnosticsDirectory(): Path? =
        System.getProperty(DIAGNOSTICS_DIRECTORY_PROPERTY)
            ?.takeIf { it.isNotBlank() }
            ?.let(Path::of)

    private suspend fun readBoundedKafkaLogs(containerId: String): ByteArray = withTimeout(10.seconds) {
        runInterruptible(Dispatchers.IO) {
            val process = ProcessBuilder("docker", "logs", "--tail", "200", containerId)
                .redirectErrorStream(true)
                .start()
            try {
                val output = process.inputStream.use { it.readNBytes(MAX_RAW_LOG_BYTES + 1) }
                val truncated = output.size > MAX_RAW_LOG_BYTES
                if (truncated) {
                    process.destroyForcibly()
                }
                val exitCode = process.waitFor()
                check(truncated || exitCode == 0) { "docker logs failed" }
                output.copyOf(minOf(output.size, MAX_RAW_LOG_BYTES))
            } finally {
                if (process.isAlive) {
                    process.destroyForcibly()
                }
            }
        }
    }

    private suspend fun readBoundedKafkaImageDigest(imageId: String): String = withTimeout(10.seconds) {
        require(imageId.matches(Regex("sha256:[0-9a-fA-F]{64}"))) { "Invalid image ID" }
        val output = runInterruptible(Dispatchers.IO) {
            val process = ProcessBuilder(
                "docker",
                "image",
                "inspect",
                "--format",
                "{{range .RepoDigests}}{{println .}}{{end}}",
                imageId,
            ).redirectErrorStream(true).start()
            try {
                val bytes = process.inputStream.use { it.readNBytes(MAX_DOCKER_INSPECT_OUTPUT_BYTES + 1) }
                val truncated = bytes.size > MAX_DOCKER_INSPECT_OUTPUT_BYTES
                if (truncated) process.destroyForcibly()
                val exitCode = process.waitFor()
                check(!truncated && exitCode == 0) { "docker image inspect failed" }
                bytes.toString(Charsets.UTF_8)
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        }
        parseKafkaImageDigest(output)
    }

    private fun parseKafkaImageDigest(output: String): String {
        val repoDigestPattern = Regex("(?:docker\\.io/)?confluentinc/cp-kafka@sha256:[0-9a-fA-F]{64}")
        val repoDigests = output.lineSequence()
            .map(String::trim)
            .filter(repoDigestPattern::matches)
            .map { it.removePrefix("docker.io/").lowercase() }
            .distinct()
            .toList()
        require(repoDigests.size == 1) { "Expected one immutable Kafka repository digest" }
        return repoDigests.single()
    }

    private suspend fun writeKafkaFailureDiagnostics(broker: KafkaServer, outputDirectory: Path) {
        val info = broker.containerInfo
        writeKafkaFailureDiagnostics(
            containerId = broker.containerId,
            logs = readBoundedKafkaLogs(broker.containerId),
            outputDirectory = outputDirectory,
            name = info.name.orEmpty().removePrefix("/"),
            image = broker.dockerImageName,
            imageId = info.imageId,
            imageDigest = readBoundedKafkaImageDigest(info.imageId),
            created = info.created,
        )
    }

    private fun writeKafkaFailureDiagnostics(
        containerId: String,
        logs: ByteArray,
        outputDirectory: Path,
        name: String,
        image: String,
        imageId: String,
        imageDigest: String,
        created: String,
    ) {
        require(containerId.matches(Regex("[0-9a-fA-F]{12,64}"))) { "Invalid container ID" }
        require(name.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,127}"))) { "Invalid container name" }
        require(image == KAFKA_IMAGE_REF) { "Unexpected Kafka image" }
        require(imageId.matches(Regex("sha256:[0-9a-fA-F]{64}"))) { "Invalid image ID" }
        require(imageDigest.matches(Regex("confluentinc/cp-kafka@sha256:[0-9a-f]{64}"))) {
            "Invalid Kafka image digest"
        }
        require(created.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9:.+-]+Z?"))) { "Invalid created time" }

        Files.createDirectories(outputDirectory)
        val logTarget = outputDirectory.resolve("$containerId.log")
        val metadataTarget = outputDirectory.resolve("$containerId.metadata")
        val temporarySuffix = ".${ProcessHandle.current().pid()}.${System.nanoTime()}.tmp"
        val logTemporary = outputDirectory.resolve("$containerId.log$temporarySuffix")
        val metadataTemporary = outputDirectory.resolve("$containerId.metadata$temporarySuffix")
        val metadata = """
            id=$containerId
            name=$name
            image=$imageDigest
            image_id=$imageId
            image_digest=$imageDigest
            created=$created
        """.trimIndent() + "\n"
        require(!Files.exists(logTarget) && !Files.exists(metadataTarget)) {
            "Diagnostics already exist for container ID"
        }
        var logCommitted = false
        var metadataCommitted = false
        try {
            Files.write(
                logTemporary,
                logs.copyOf(minOf(logs.size, MAX_RAW_LOG_BYTES)),
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE,
            )
            Files.writeString(
                metadataTemporary,
                metadata,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE,
            )
            Files.move(logTemporary, logTarget, StandardCopyOption.ATOMIC_MOVE)
            logCommitted = true
            Files.move(metadataTemporary, metadataTarget, StandardCopyOption.ATOMIC_MOVE)
            metadataCommitted = true
        } catch (failure: Exception) {
            Files.deleteIfExists(logTemporary)
            Files.deleteIfExists(metadataTemporary)
            if (logCommitted) Files.deleteIfExists(logTarget)
            if (metadataCommitted) Files.deleteIfExists(metadataTarget)
            throw failure
        }
    }

    private fun record(value: String): ProducerRecord<String, String> {
        val topic = "epic-1422-${Base58.randomString(8)}"
        val key = "key"
        val headerName = "x-epic-1422"
        val headerValue = "example"

        require(topic.length <= 128)
        require(key.length <= 128)
        require(value.toUtf8Bytes().size <= 1024)
        require(headerName.toUtf8Bytes().size <= 256)
        require(headerValue.toUtf8Bytes().size <= 256)

        val headers = RecordHeaders().add(headerName, headerValue.toUtf8Bytes())
        return ProducerRecord(topic, null, null, key, value, headers)
    }

    private fun Throwable.assertIdentityOrDirectCause(expected: Throwable) {
        if (this !== expected) {
            cause shouldBeSameInstanceAs expected
        }
    }

    private class TrackingProducer(
        private val callbackError: Exception? = null,
        private val sendError: Exception? = null,
        private val flushError: Exception? = null,
        val closeError: Exception? = null,
        private val callbackWithoutMetadata: Boolean = false,
        private val holdCallbacks: Boolean = false,
        private val heldSendIndexes: Set<Int> = emptySet(),
        private val callbackStarted: CountDownLatch? = null,
        private val callbackGate: CountDownLatch? = null,
    ) {
        val producer: Producer<String, String> = mockk(relaxed = true)
        val callbackCount = AtomicInteger()
        val closeCount = AtomicInteger()
        val flushCount = AtomicInteger()
        val lateCallbackCount = AtomicInteger()
        val sendStarted = CompletableDeferred<Unit>()
        val twoSendsStarted = CompletableDeferred<Unit>()
        val allSendsStarted = CompletableDeferred<Unit>()
        val sendCount = AtomicInteger()

        data class Pending(val callback: Callback, val future: CompletableFuture<RecordMetadata>)

        val pendingCallbacks = ConcurrentLinkedQueue<Pending>()
        val pendingSends = ConcurrentLinkedQueue<CompletableFuture<RecordMetadata>>()
        val pendingSend: CompletableFuture<RecordMetadata>
            get() = pendingSends.peek() ?: error("no pending Kafka send")
        private val closed = AtomicBoolean()
        private val metadata = mockk<RecordMetadata>(relaxed = true)

        init {
            every {
                producer.send(any<ProducerRecord<String, String>>(), any())
            } answers {
                if (sendError != null) throw sendError
                val callback = secondArg<Callback>()
                val index = sendCount.incrementAndGet()
                val hold = holdCallbacks || index in heldSendIndexes
                val resultFuture = if (hold) {
                    val future = CompletableFuture<RecordMetadata>()
                    pendingSends += future
                    pendingCallbacks += Pending(callback, future)
                    sendStarted.complete(Unit)
                    future
                } else {
                    callbackCount.incrementAndGet()
                    callback.onCompletion(if (callbackWithoutMetadata) null else metadata, callbackError)
                    sendStarted.complete(Unit)
                    CompletableFuture.completedFuture(metadata)
                }
                when (index) {
                    2 -> twoSendsStarted.complete(Unit)
                    3 -> allSendsStarted.complete(Unit)
                }
                resultFuture
            }
            every { producer.flush() } answers {
                flushCount.incrementAndGet()
                flushError?.let { throw it }
            }
            every { producer.close(any<Duration>()) } answers {
                closeCount.incrementAndGet()
                closed.set(true)
                closeError?.let { throw it }
            }
        }

        fun fireLateCallback() {
            pendingCallbacks.poll()?.let { pending ->
                if (closed.get()) lateCallbackCount.incrementAndGet()
                pending.callback.onCompletion(metadata, null)
                pending.future.complete(metadata)
            }
        }

        fun fireCallback() {
            pendingCallbacks.poll()?.let { pending ->
                callbackCount.incrementAndGet()
                callbackStarted?.countDown()
                callbackGate?.await(5.seconds)
                pending.callback.onCompletion(metadata, callbackError)
                pending.future.complete(metadata)
            }
        }

        fun cancelledPendingSends(): Int = pendingSends.count { it.isCancelled }
    }

    @Test
    fun `get messages by callback flow`() = runTest {
        val api = FakeProductApi()

        val messages = List(3) {
            val i = it + 1
            Message(i.toLong(), "Message $i")
        }.asFlow().log("M")

        val results = flowFrom(api, messages).log("results")

        results
            .map { it.id }
            .assertResult(1, 2, 3)
    }
}
