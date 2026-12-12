package io.bluetape4k.openfga

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.AppenderBase
import dev.openfga.sdk.api.OpenFgaApi
import dev.openfga.sdk.api.client.ApiResponse
import dev.openfga.sdk.api.configuration.ConfigurationOverride
import dev.openfga.sdk.api.model.BatchCheckItem
import dev.openfga.sdk.api.model.BatchCheckRequest
import dev.openfga.sdk.api.model.BatchCheckResponse
import dev.openfga.sdk.api.model.BatchCheckSingleResult
import dev.openfga.sdk.api.model.CheckError
import dev.openfga.sdk.api.model.CheckRequest
import dev.openfga.sdk.api.model.CheckRequestTupleKey
import dev.openfga.sdk.api.model.CheckResponse
import dev.openfga.sdk.api.model.ConsistencyPreference
import dev.openfga.sdk.api.model.ContextualTupleKeys
import dev.openfga.sdk.api.model.ListObjectsRequest
import dev.openfga.sdk.api.model.ListObjectsResponse
import dev.openfga.sdk.api.model.ReadRequest
import dev.openfga.sdk.api.model.ReadRequestTupleKey
import dev.openfga.sdk.api.model.ReadResponse
import dev.openfga.sdk.api.model.Tuple
import dev.openfga.sdk.api.model.TupleKey
import dev.openfga.sdk.api.model.TupleKeyWithoutCondition
import dev.openfga.sdk.api.model.WriteRequest
import dev.openfga.sdk.api.model.WriteRequestDeletes
import dev.openfga.sdk.api.model.WriteRequestWrites
import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.assertions.shouldNotBeNull
import io.bluetape4k.assertions.shouldNotContain
import io.bluetape4k.concurrent.completableFutureOf
import io.bluetape4k.io.serializer.BinarySerializers
import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.logging.debug
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.io.Serializable
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

class OpenFgaCoroutinesTest {

    companion object: KLoggingChannel()

    private val api = mockk<OpenFgaApi>()

    @BeforeEach
    fun beforeEach() {
        clearMocks(api)
    }

    @Suppress("DEPRECATION")
    @Test
    fun `공개 요청 값 객체는 직렬화 roundtrip을 지원한다`() {
        val values = listOf(
            OpenFgaScope("store", "model"),
            openFgaTuple("user:anne", "reader", "document:budget"),
        )

        values.forEach { value ->
            val bytes = BinarySerializers.Jdk.serialize(value)

            val restored = BinarySerializers.Jdk.deserialize<Serializable>(bytes)
            restored shouldBeEqualTo value
        }
    }

    @Test
    fun `공개 요청 값 객체는 Fory 직렬화 roundtrip을 지원한다`() {
        val values = listOf(
            OpenFgaScope("store", "model"),
            openFgaTuple("user:anne", "reader", "document:budget"),
        )
        values.forEach { value ->
            val bytes = BinarySerializers.FastFory.serialize(value)
            val restored = BinarySerializers.FastFory.deserialize<Serializable>(bytes)

            restored shouldBeEqualTo value
        }
    }

    @Test
    fun `scope와 tuple builder는 공백 입력을 거부한다`() {
        assertFailsWith<IllegalArgumentException> {
            OpenFgaScope(" ")
        }
        assertFailsWith<IllegalArgumentException> {
            OpenFgaScope("store", " ")
        }
        assertFailsWith<IllegalArgumentException> {
            openFgaTuple("user:anne", " ", "document:budget")
        }
        assertFailsWith<IllegalArgumentException> {
            openFgaTuple(" ", "reader", "document:budget")
        }
    }

    @Test
    fun `checkSuspending은 명시한 store와 authorization model을 request에 고정하고 allow를 보존한다`() = runTest {
        val scope = OpenFgaScope("store-a", "model-a")
        val request = CheckRequest().tupleKey(
            CheckRequestTupleKey()
                .user("user:anne")
                .relation("reader")
                ._object("document:budget")
        )
        val bodySlot = slot<CheckRequest>()
        val response = ApiResponse(
            200,
            emptyMap(),
            "",
            CheckResponse().allowed(true)
        )

        every {
            api.check(
                "store-a",
                capture(bodySlot),
                any<ConfigurationOverride>()
            )
        } returns completableFutureOf(response)

        val actual = api.checkSuspending(scope, request)
        log.debug { "api response=$actual" }

        actual.data.allowed.shouldBeTrue()
        bodySlot.captured.authorizationModelId shouldBeEqualTo "model-a"
        bodySlot.captured.tupleKey.user shouldBeEqualTo "user:anne"

        verify(exactly = 1) { api.check("store-a", any(), any<ConfigurationOverride>()) }
    }

    @Test
    fun `checkSuspending은 서로 다른 scope를 격리하고 request 옵션을 모두 보존한다`() = runTest {
        val captured = mutableListOf<Pair<String, CheckRequest>>()
        val response = ApiResponse(
            200,
            emptyMap(),
            "",
            CheckResponse().allowed(true)
        )

        every {
            api.check(any(), any(), any<ConfigurationOverride>())
        } answers {
            captured += firstArg<String>() to secondArg<CheckRequest>()
            completableFutureOf(response)
        }

        val firstContextual = ContextualTupleKeys()
            .addTupleKeysItem(
                TupleKey().user("user:first").relation("reader")._object("document:first"),
            )
        val firstContext = mapOf("tenant" to "first")
        val firstRequest = CheckRequest(true)
            .tupleKey(CheckRequestTupleKey().user("user:first").relation("reader")._object("document:first"))
            .contextualTuples(firstContextual)
            .context(firstContext)
            .consistency(ConsistencyPreference.HIGHER_CONSISTENCY)
            .authorizationModelId("caller-model")

        val secondRequest = CheckRequest(false)
            .tupleKey(CheckRequestTupleKey().user("user:second").relation("reader")._object("document:second"))
            .context(mapOf("tenant" to "second"))
            .consistency(ConsistencyPreference.MINIMIZE_LATENCY)

        val firstScope = OpenFgaScope("store-first", "model-first")
        val secondScope = OpenFgaScope("store-second", "model-second")

        api.checkSuspending(firstScope, firstRequest)
        api.checkSuspending(secondScope, secondRequest)

        log.debug { "captured=$captured" }

        captured.map { it.first } shouldBeEqualTo listOf("store-first", "store-second")

        captured[0].second.authorizationModelId shouldBeEqualTo "model-first"
        captured[0].second.trace.shouldBeTrue()
        captured[0].second.contextualTuples shouldBeEqualTo firstContextual
        captured[0].second.context shouldBeEqualTo firstContext
        captured[0].second.consistency shouldBeEqualTo ConsistencyPreference.HIGHER_CONSISTENCY

        captured[1].second.authorizationModelId shouldBeEqualTo "model-second"
        captured[1].second.trace.shouldBeFalse()
        captured[1].second.context shouldBeEqualTo mapOf("tenant" to "second")
        captured[1].second.consistency shouldBeEqualTo ConsistencyPreference.MINIMIZE_LATENCY

        firstRequest.authorizationModelId shouldBeEqualTo "caller-model"
        secondRequest.authorizationModelId.shouldBeNull()
    }

    @Test
    fun `checkSuspending은 호출자가 전달한 configuration override를 그대로 사용한다`() = runTest {
        val override = ConfigurationOverride().readTimeout(Duration.ofSeconds(2))
        val response = ApiResponse(
            200,
            emptyMap(),
            "",
            CheckResponse().allowed(false)
        )

        every {
            api.check("store", any(), refEq(override))
        } returns completableFutureOf(response)

        val scope = OpenFgaScope("store", "model")
        api.checkSuspending(scope, CheckRequest(), override)

        verify(exactly = 1) {
            api.check("store", any(), refEq(override))
        }
    }

    @Test
    fun `checkSuspending은 원격 오류를 권한 허용으로 바꾸지 않는다`() = runTest {
        val failure = IllegalStateException("remote failure")

        every {
            api.check(any(), any(), any<ConfigurationOverride>())
        } returns CompletableFuture.failedFuture(failure)

        val actual = assertFailsWith<IllegalStateException> {
            val scope = OpenFgaScope("store", "model")
            api.checkSuspending(scope, CheckRequest())
        }

        actual shouldBeEqualTo failure
    }

    @Test
    fun `listObjectsSuspending은 scope와 request 옵션을 보존하고 object 결과를 반환한다`() = runTest {
        val scope = OpenFgaScope("store-list", "model-list")
        val contextualTuples = ContextualTupleKeys()
            .addTupleKeysItem(
                TupleKey().user("user:anne").relation("reader")._object("document:roadmap"),
            )
        val request = ListObjectsRequest()
            .authorizationModelId("caller-model")
            .type("document")
            .relation("reader")
            .user("user:anne")
            .contextualTuples(contextualTuples)
            .context(mapOf("tenant" to "acme"))
            .consistency(ConsistencyPreference.HIGHER_CONSISTENCY)
        val override = ConfigurationOverride().readTimeout(Duration.ofSeconds(2))
        val captured = slot<ListObjectsRequest>()
        val response = ApiResponse(
            200,
            emptyMap(),
            "",
            ListObjectsResponse().objects(listOf("document:budget", "document:roadmap")),
        )

        every {
            api.listObjects("store-list", capture(captured), refEq(override))
        } returns completableFutureOf(response)

        val actual = api.listObjectsSuspending(scope, request, override)

        actual.data.objects shouldBeEqualTo listOf("document:budget", "document:roadmap")
        captured.captured.authorizationModelId shouldBeEqualTo "model-list"
        captured.captured.type shouldBeEqualTo "document"
        captured.captured.relation shouldBeEqualTo "reader"
        captured.captured.user shouldBeEqualTo "user:anne"
        captured.captured.contextualTuples shouldBeEqualTo contextualTuples
        captured.captured.context shouldBeEqualTo mapOf("tenant" to "acme")
        captured.captured.consistency shouldBeEqualTo ConsistencyPreference.HIGHER_CONSISTENCY
        request.authorizationModelId shouldBeEqualTo "caller-model"

        verify(exactly = 1) {
            api.listObjects("store-list", any(), refEq(override))
        }
    }

    @Test
    fun `listObjectsSuspending의 pending future 취소는 SDK future 취소로 전파된다`() = runTest {
        val future = CompletableFuture<ApiResponse<ListObjectsResponse>>()

        every {
            api.listObjects(any(), any(), any<ConfigurationOverride>())
        } returns future

        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            api.listObjectsSuspending(
                OpenFgaScope("store-list", "model-list"),
                ListObjectsRequest().type("document").relation("reader").user("user:anne"),
            )
        }
        job.cancelAndJoin()

        future.isCancelled.shouldBeTrue()
        verify(exactly = 1) {
            api.listObjects(any(), any(), any<ConfigurationOverride>())
        }
    }

    @Test
    fun `listObjectsSuspending은 원격 오류를 그대로 전파한다`() = runTest {
        val failure = IllegalStateException("list objects failed")

        every {
            api.listObjects(any(), any(), any<ConfigurationOverride>())
        } returns CompletableFuture.failedFuture(failure)

        val actual = assertFailsWith<IllegalStateException> {
            api.listObjectsSuspending(
                OpenFgaScope("store-list", "model-list"),
                ListObjectsRequest().type("document").relation("reader").user("user:anne"),
            )
        }

        actual shouldBeEqualTo failure
    }

    @Test
    fun `batchCheckSuspending은 항목별 허용과 오류를 모두 보존한다`() = runTest {
        val itemError = BatchCheckSingleResult().error(CheckError().message("tuple rejected"))
        val response = ApiResponse(
            200,
            emptyMap(),
            "",
            BatchCheckResponse()
                .putResultItem("allowed", BatchCheckSingleResult().allowed(true))
                .putResultItem("rejected", itemError),
        )

        every {
            api.batchCheck(any(), any(), any<ConfigurationOverride>())
        } returns completableFutureOf(response)

        val request = BatchCheckRequest()
            .addChecksItem(
                BatchCheckItem()
                    .tupleKey(CheckRequestTupleKey().user("user:anne").relation("reader")._object("document:budget"))
                    .correlationId("allowed"),
            )
            .addChecksItem(
                BatchCheckItem()
                    .tupleKey(CheckRequestTupleKey().user("user:bob").relation("reader")._object("document:budget"))
                    .correlationId("rejected"),
            )
        val actual = api.batchCheckSuspending(
            OpenFgaScope("store", "model"),
            request,
        )
        log.debug { "actual=$actual" }

        val result = actual.data.result.shouldNotBeNull()
        result.forEach { (key, value) ->
            log.debug { "key=$key, result=$value" }
        }
        result["allowed"]?.allowed.shouldBeTrue()
        result["rejected"]?.error?.message shouldBeEqualTo "tuple rejected"
    }

    @Test
    fun `batchCheckSuspending은 빈 batch를 원격 호출 전에 거부한다`() = runTest {
        assertFailsWith<IllegalArgumentException> {
            api.batchCheckSuspending(OpenFgaScope("store", "model"), BatchCheckRequest())
        }

        verify(exactly = 0) {
            api.batchCheck(any(), any(), any<ConfigurationOverride>())
        }
    }

    @Test
    fun `readSuspending은 read filter와 consistency를 보존하고 page 옵션만 복사해 덮어쓴다`() = runTest {
        val request = ReadRequest()
            .tupleKey(ReadRequestTupleKey().user("user:anne").relation("reader")._object("document:budget"))
            .consistency(ConsistencyPreference.HIGHER_CONSISTENCY)

        val captured = slot<ReadRequest>()

        every {
            api.read("store-read", capture(captured), any<ConfigurationOverride>())
        } returns
                completableFutureOf(readResponse(emptyList(), ""))

        api.readSuspending(
            OpenFgaScope("store-read"),
            request,
            pageSize = 7,
            continuationToken = "cursor-2",
        )

        val copiedTuple = captured.captured.tupleKey.shouldNotBeNull()

        log.debug { "copiedTuple=$copiedTuple" }
        copiedTuple.user shouldBeEqualTo "user:anne"
        copiedTuple.relation shouldBeEqualTo "reader"
        copiedTuple.getObject() shouldBeEqualTo "document:budget"

        log.debug { "captured.captured=${captured.captured}" }
        captured.captured.pageSize shouldBeEqualTo 7
        captured.captured.continuationToken shouldBeEqualTo "cursor-2"
        captured.captured.consistency shouldBeEqualTo ConsistencyPreference.HIGHER_CONSISTENCY

        log.debug { "request=$request" }
        request.pageSize.shouldBeNull()
        request.continuationToken.shouldBeNull()
    }

    @Test
    fun `readTuplesFlow는 수집할 때만 요청하고 page를 순차적으로 읽는다`() = runTest {
        val requests = mutableListOf<ReadRequest>()

        every {
            api.read(any(), any(), any<ConfigurationOverride>())
        } answers {
            val request = secondArg<ReadRequest>()
            requests += request
            val tuple = Tuple().key(
                TupleKey().user("user:anne").relation("reader")._object("document:${requests.size}"),
            )
            completableFutureOf(
                readResponse(listOf(tuple), if (requests.size == 1) "page-2" else ""),
            )
        }

        val scope = OpenFgaScope("store", "model")
        val flow = api.readTuplesFlow(scope, ReadRequest(), pageSize = 1)

        verify(exactly = 0) { api.read(any(), any(), any<ConfigurationOverride>()) }

        val tuples = flow.toList()

        tuples.forEach { log.debug { "tuple=$it" } }
        tuples shouldHaveSize 2

        requests.forEach { log.debug { "request=$it" } }
        requests shouldHaveSize 2
        requests[0].pageSize shouldBeEqualTo 1
        requests[0].continuationToken.shouldBeNull()
        requests[1].continuationToken shouldBeEqualTo "page-2"
    }

    @Test
    fun `readTuplesFlow 로그는 tuple과 continuation token을 노출하지 않고 안전한 page metadata를 남긴다`() = runTest {
        val tupleCount = 73
        val tupleSecret = "tuple-log-secret"
        val continuationSecret = "continuation-log-secret"
        val tuple = Tuple().key(
            TupleKey().user(tupleSecret).relation("reader")._object("document:$tupleSecret"),
        )

        every {
            api.read(any(), any(), any<ConfigurationOverride>())
        } returns completableFutureOf(readResponse(List(tupleCount) { tuple }, continuationSecret))

        withRootLogCapture(
            level = Level.DEBUG,
            expectedEvent = { event ->
                event.level == Level.DEBUG &&
                    event.formattedMessage.contains("OpenFGA read page=1 tupleCount=$tupleCount ")
            },
        ) { appender ->
            api.readTuplesFlow(OpenFgaScope("store", "model"), pageSize = 1)
                .take(1)
                .toList()

            appender.awaitExpectedEvent()
            val events = appender.events.toList()
            val messages = events.joinToString("\n") { it.formattedMessage }
            val debugMessages = events
                .filter { it.level == Level.DEBUG }
                .joinToString("\n") { it.formattedMessage }
            messages shouldNotContain tupleSecret
            messages shouldNotContain continuationSecret
            debugMessages shouldContain "tupleCount=$tupleCount"
            debugMessages shouldContain "continuationTokenPresent=true"
        }
    }

    @Test
    fun `readTuplesFlow는 take로 중단하면 다음 page를 요청하지 않는다`() = runTest {
        every {
            api.read(any(), any(), any<ConfigurationOverride>())
        } returns
                completableFutureOf(
                    readResponse(
                        listOf(
                            Tuple().key(TupleKey().user("user:anne").relation("reader")._object("document:budget")),
                        ),
                        "next",
                    ),
                )

        api.readTuplesFlow(OpenFgaScope("store", "model"), pageSize = 1)
            .take(1)
            .toList()

        verify(exactly = 1) { api.read(any(), any(), any<ConfigurationOverride>()) }
    }

    @Suppress("UnusedFlow")
    @Test
    fun `readTuplesFlow는 page 크기와 page 상한을 검증한다`() {
        assertFailsWith<IllegalArgumentException> {
            api.readTuplesFlow(OpenFgaScope("store"), pageSize = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            api.readTuplesFlow(OpenFgaScope("store"), maxPages = 0)
        }
    }

    @Test
    fun `readTuplesFlow는 같은 continuation token 반복을 거부한다`() = runTest {
        every {
            api.read(any(), any(), any<ConfigurationOverride>())
        } returns
                completableFutureOf(readResponse(emptyList(), "same"))

        assertFailsWith<IllegalStateException> {
            api.readTuplesFlow(OpenFgaScope("store"), pageSize = 1, maxPages = 3).toList()
        }
    }

    @Test
    fun `readTuplesFlow는 장주기 cursor를 maxPages에서 중단한다`() = runTest {
        every {
            api.read(any(), any(), any<ConfigurationOverride>())
        } answers {
            val token = secondArg<ReadRequest>().continuationToken
            val next = when (token) {
                null -> "a"
                "a" -> "b"
                else -> "a"
            }
            completableFutureOf(readResponse(emptyList(), next))
        }

        assertFailsWith<IllegalStateException> {
            api.readTuplesFlow(OpenFgaScope("store"), pageSize = 1, maxPages = 3).toList()
        }

        verify(exactly = 3) { api.read(any(), any(), any<ConfigurationOverride>()) }
    }

    @Test
    fun `future 취소는 SDK future 취소로 전파된다`() = runTest {
        val future = CompletableFuture<ApiResponse<CheckResponse>>()

        every {
            api.check(any(), any(), any<ConfigurationOverride>())
        } returns future

        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            api.checkSuspending(OpenFgaScope("store", "model"), CheckRequest())
        }
        job.cancelAndJoin()

        future.isCancelled.shouldBeTrue()
    }

    @Test
    fun `OpenFGA 실패 로그는 exception 원문과 cause를 남기지 않고 원래 예외를 전파한다`() = runTest {
        val beforeFailureDrainTupleCount = 89
        val afterFailureDrainTupleCount = 97
        val exceptionSecret = "exception-log-secret"
        val causeSecret = "cause-log-secret"
        val suppressedSecret = "suppressed-log-secret"
        val cause = IllegalArgumentException(causeSecret)
            .apply { addSuppressed(IllegalStateException(suppressedSecret)) }
        val failure = IllegalStateException(exceptionSecret, cause)
        val tuple = Tuple().key(
            TupleKey().user("user:reader").relation("reader")._object("document:budget"),
        )

        every {
            api.read(any(), any(), any<ConfigurationOverride>())
        } answers {
            val tupleCount = checkNotNull(secondArg<ReadRequest>().pageSize)
            completableFutureOf(readResponse(List(tupleCount) { tuple }, ""))
        }
        every {
            api.write(any(), any(), any<ConfigurationOverride>())
        } returns CompletableFuture.failedFuture(failure)

        // 이전 테스트의 같은 operation/status 로그를 비워서 뒤의 WARN이 현재 호출에 속함을 보장합니다.
        withRootLogCapture(
            level = Level.DEBUG,
            expectedEvent = { event ->
                event.level == Level.DEBUG &&
                    event.formattedMessage.contains("tupleCount=$beforeFailureDrainTupleCount ")
            },
        ) { appender ->
            api.readTuplesFlow(
                OpenFgaScope("store", "model"),
                pageSize = beforeFailureDrainTupleCount,
            ).take(1).toList()

            appender.awaitExpectedEvent()
        }

        withRootLogCapture(
            level = Level.DEBUG,
            expectedEvent = { event ->
                event.level == Level.DEBUG &&
                    event.formattedMessage.contains("tupleCount=$afterFailureDrainTupleCount ")
            },
        ) { appender ->
            val actual = assertFailsWith<IllegalStateException> {
                api.writeSuspending(OpenFgaScope("store", "model"), WriteRequest())
            }

            actual shouldBeEqualTo failure

            api.readTuplesFlow(
                OpenFgaScope("store", "model"),
                pageSize = afterFailureDrainTupleCount,
            ).take(1).toList()

            appender.awaitExpectedEvent()
            val warnEvents = appender.events.filter { it.level == Level.WARN }
            warnEvents.shouldHaveSize(1)
            val warnEvent = warnEvents.single()
            warnEvent.formattedMessage shouldContain "operation=write"
            warnEvent.formattedMessage shouldContain "status=failure"
            warnEvent.throwableProxy.shouldBeNull()
            warnEvent.formattedMessage shouldNotContain exceptionSecret
            warnEvent.formattedMessage shouldNotContain causeSecret
            warnEvent.formattedMessage shouldNotContain suppressedSecret
        }
    }

    @Test
    fun `readTuplesFlow의 pending page 취소는 SDK future 취소로 전파된다`() = runTest {
        val future = CompletableFuture<ApiResponse<ReadResponse>>()

        every {
            api.read(any(), any(), any<ConfigurationOverride>())
        } returns future

        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            api.readTuplesFlow(OpenFgaScope("store"), pageSize = 1).toList()
        }
        job.cancelAndJoin()

        future.isCancelled.shouldBeTrue()

        verify(exactly = 1) {
            api.read(any(), any(), any<ConfigurationOverride>())
        }
    }

    @Test
    fun `writeSuspending은 model scope와 write delete 옵션을 보존하고 원본 request를 변경하지 않는다`() = runTest {
        val request = WriteRequest()
            .authorizationModelId("caller-model")
            .writes(
                WriteRequestWrites()
                    .onDuplicate(WriteRequestWrites.OnDuplicateEnum.IGNORE)
                    .addTupleKeysItem(TupleKey().user("user:anne").relation("reader")._object("document:budget")),
            )
            .deletes(
                WriteRequestDeletes()
                    .onMissing(WriteRequestDeletes.OnMissingEnum.IGNORE)
                    .addTupleKeysItem(
                        TupleKeyWithoutCondition()
                            .user("user:anne")
                            .relation("reader")
                            ._object("document:old"),
                    ),
            )
        val captured = slot<WriteRequest>()
        val response = ApiResponse<Any>(200, emptyMap(), "", Any())

        every {
            api.write("store-a", capture(captured), any<ConfigurationOverride>())
        } returns completableFutureOf(response)

        api.writeSuspending(OpenFgaScope("store-a", "model-a"), request)

        log.debug { "captured.captured=${captured.captured}" }
        captured.captured.authorizationModelId shouldBeEqualTo "model-a"
        captured.captured.writes?.onDuplicate shouldBeEqualTo WriteRequestWrites.OnDuplicateEnum.IGNORE
        captured.captured.deletes?.onMissing shouldBeEqualTo WriteRequestDeletes.OnMissingEnum.IGNORE

        log.debug { "request=$request" }
        request.authorizationModelId shouldBeEqualTo "caller-model"
        request.writes?.onDuplicate shouldBeEqualTo WriteRequestWrites.OnDuplicateEnum.IGNORE
        request.deletes?.onMissing shouldBeEqualTo WriteRequestDeletes.OnMissingEnum.IGNORE
    }

    @Test
    fun `writeSuspending은 writes와 deletes 합계가 서버 기본 상한을 넘으면 거부한다`() = runTest {
        val request = WriteRequest()
            .writes(WriteRequestWrites().tupleKeys(List(60) { TupleKey() }))
            .deletes(
                WriteRequestDeletes()
                    .tupleKeys(
                        List(41) { TupleKeyWithoutCondition() },
                    ),
            )

        assertFailsWith<IllegalArgumentException> {
            api.writeSuspending(OpenFgaScope("store", "model"), request)
        }

        verify(exactly = 0) {
            api.write(any(), any(), any<ConfigurationOverride>())
        }
    }

    private fun readResponse(tuples: List<Tuple>, continuationToken: String): ApiResponse<ReadResponse> =
        ApiResponse(
            200,
            emptyMap(),
            "",
            ReadResponse().tuples(tuples).continuationToken(continuationToken)
        )

    private suspend fun withRootLogCapture(
        level: Level,
        expectedEvent: (ILoggingEvent) -> Boolean,
        block: suspend (AwaitingLogAppender) -> Unit,
    ) {
        val rootLogger = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
        val previousLevel = rootLogger.level
        val appender = AwaitingLogAppender(expectedEvent).apply {
            context = rootLogger.loggerContext
            start()
        }
        rootLogger.level = level
        rootLogger.addAppender(appender)

        try {
            block(appender)
        } finally {
            rootLogger.detachAppender(appender)
            appender.stop()
            rootLogger.level = previousLevel
        }
    }

    private class AwaitingLogAppender(
        private val expectedEvent: (ILoggingEvent) -> Boolean,
    ): AppenderBase<ILoggingEvent>() {
        val events = CopyOnWriteArrayList<ILoggingEvent>()
        private val expectedEventDelivered = CountDownLatch(1)

        override fun append(eventObject: ILoggingEvent) {
            events += eventObject
            if (expectedEvent(eventObject)) {
                expectedEventDelivered.countDown()
            }
        }

        fun awaitExpectedEvent() {
            expectedEventDelivered.await(2, TimeUnit.SECONDS).shouldBeTrue()
        }
    }
}
