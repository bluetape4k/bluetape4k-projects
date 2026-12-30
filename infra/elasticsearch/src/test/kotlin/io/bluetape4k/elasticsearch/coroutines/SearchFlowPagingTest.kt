package io.bluetape4k.elasticsearch.coroutines

import co.elastic.clients.elasticsearch.ElasticsearchAsyncClient
import co.elastic.clients.elasticsearch._types.FieldValue
import co.elastic.clients.elasticsearch.core.ClosePointInTimeRequest
import co.elastic.clients.elasticsearch.core.ClosePointInTimeResponse
import co.elastic.clients.elasticsearch.core.OpenPointInTimeRequest
import co.elastic.clients.elasticsearch.core.OpenPointInTimeResponse
import co.elastic.clients.elasticsearch.core.SearchRequest
import co.elastic.clients.elasticsearch.core.SearchResponse
import co.elastic.clients.elasticsearch.core.search.Hit
import co.elastic.clients.json.JsonData
import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture.completedFuture

class SearchFlowPagingTest {

    private fun page(
        pitId: String?,
        vararg rows: Long,
        sortKeys: (Long) -> List<FieldValue> = { listOf(FieldValue.of("group"), FieldValue.of(it)) },
    ): SearchResponse<String> {
        val hits = rows.map { row ->
            Hit.Builder<String>().index("docs").id(row.toString()).source("doc-$row")
                .sort(sortKeys(row)).build()
        }
        return SearchResponse.Builder<String>()
            .took(1).timedOut(false)
            .shards { it.total(1).successful(1).failed(0) }
            .hits { it.hits(hits) }
            .apply { if (pitId != null) pitId(pitId) }
            .build()
    }

    private class SearchStub(vararg pages: SearchResponse<String>) {
        val requests = mutableListOf<SearchRequest>()
        val closed = mutableListOf<String>()
        private val client = mockk<ElasticsearchAsyncClient>()

        init {
            every { client.openPointInTime(any<OpenPointInTimeRequest>()) } returns
                    completedFuture(
                        OpenPointInTimeResponse.Builder().id("A")
                            .shards { it.total(1).successful(1).failed(0) }.build()
                    )
            every { client.search(any<SearchRequest>(), String::class.java) } answers {
                requests.add(firstArg())
                completedFuture(pages[requests.lastIndex])
            }
            every { client.closePointInTime(any<ClosePointInTimeRequest>()) } answers {
                closed.add(firstArg<ClosePointInTimeRequest>().id())
                completedFuture(ClosePointInTimeResponse.Builder().succeeded(true).numFreed(1).build())
            }
        }

        fun documents() = client.searchAsFlow<String>("docs")
    }

    @Test
    fun `응답 ID를 다음 조회에 사용하고 생략되면 유지하며 빈 페이지의 ID를 해제한다`() = runTest {
        val stub = SearchStub(page("B", 1), page(null, 2), page("C"))
        stub.documents().toList() shouldBeEqualTo listOf("doc-1", "doc-2")
        stub.requests.map { it.pit()!!.id() } shouldBeEqualTo listOf("A", "B", "B")
        stub.requests.map { it.searchAfter().lastOrNull()?.longValue() } shouldBeEqualTo listOf(null, 1L, 2L)
        stub.closed shouldBeEqualTo listOf("C")
    }

    @Test
    fun `첫 값만 수집해도 첫 응답의 ID를 한 번 해제한다`() = runTest {
        val stub = SearchStub(page("B", 1, 2))
        stub.documents().take(1).toList() shouldBeEqualTo listOf("doc-1")
        stub.requests.size shouldBeEqualTo 1
        stub.closed shouldBeEqualTo listOf("B")
    }

    @Test
    fun `수집 실패 시 마지막 응답의 ID를 해제하고 실패를 전파한다`() = runTest {
        val stub = SearchStub(page("B", 1), page("C", 2))
        val failure = assertFailsWith<IllegalArgumentException> {
            stub.documents().collect { if (it == "doc-2") throw IllegalArgumentException("수집 실패") }
        }
        failure.message shouldBeEqualTo "수집 실패"
        stub.requests.size shouldBeEqualTo 2
        stub.closed shouldBeEqualTo listOf("C")
    }

    @Test
    fun `수집 도중 취소해도 새 ID를 한 번 해제한다`() = runTest {
        val stub = SearchStub(page("B", 1))
        val received = CompletableDeferred<String>()
        val job = launch {
            stub.documents().collect {
                received.complete(it)
                awaitCancellation()
            }
        }
        received.await() shouldBeEqualTo "doc-1"
        job.cancelAndJoin()
        stub.requests.size shouldBeEqualTo 1
        stub.closed shouldBeEqualTo listOf("B")
    }

    @Test
    fun `정렬 값이 같은 별도 객체를 받으면 정체된 페이지 전체를 발행 전에 거부한다`() = runTest {
        val stub = SearchStub(page("B", 1, 2), page("C", 1, 2), page("D"))
        val documents = mutableListOf<String>()
        val failure = assertFailsWith<IllegalStateException> { stub.documents().toList(documents) }
        check(failure.message.orEmpty().contains("search_after"))
        documents shouldBeEqualTo listOf("doc-1", "doc-2")
        stub.requests.size shouldBeEqualTo 2
        stub.closed shouldBeEqualTo listOf("C")
    }

    @Test
    fun `복합 키의 null과 JSON 값도 객체가 아닌 내용으로 비교한다`() = runTest {
        fun repeated(id: String) = page(id, 1) {
            listOf(FieldValue.NULL, FieldValue.of(JsonData.fromJson("[1,2]")))
        }
        val stub = SearchStub(repeated("B"), repeated("C"), page("D"))
        val documents = mutableListOf<String>()
        assertFailsWith<IllegalStateException> { stub.documents().toList(documents) }
        documents shouldBeEqualTo listOf("doc-1")
        stub.requests.size shouldBeEqualTo 2
        stub.closed shouldBeEqualTo listOf("C")
    }

    @Test
    fun `정렬 키가 없으면 현재 페이지를 전달하고 추가 조회 없이 종료한다`() = runTest {
        val stub = SearchStub(page("B", 1) { emptyList() })
        stub.documents().toList() shouldBeEqualTo listOf("doc-1")
        stub.requests.size shouldBeEqualTo 1
        stub.closed shouldBeEqualTo listOf("B")
    }
}
