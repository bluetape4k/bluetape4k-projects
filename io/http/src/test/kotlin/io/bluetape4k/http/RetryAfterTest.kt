package io.bluetape4k.http

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.http.hc5.http.retryAfterOrNull
import io.bluetape4k.http.jdk.retryAfterOrNull
import io.bluetape4k.http.okhttp3.retryAfterOrNull
import io.bluetape4k.logging.KLogging
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.apache.hc.core5.http.ContentType
import org.apache.hc.core5.http.io.entity.InputStreamEntity
import org.apache.hc.core5.http.message.BasicClassicHttpResponse
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.net.http.HttpHeaders
import java.net.http.HttpResponse
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class RetryAfterTest {

    companion object: KLogging()

    private val clock = Clock.fixed(Instant.parse("1994-11-06T08:49:27Z"), ZoneId.of("Asia/Seoul"))
    private val date = "Sun, 06 Nov 1994 08:49:37 GMT"

    @Test
    fun `세 날짜 형식과 정수 초는 같은 대기 시간을 반환한다`() {
        for (value in listOf("10", " 0010\t", date, "Sunday, 06-Nov-94 08:49:37 GMT", "Sun Nov  6 08:49:37 1994")) {
            parseRetryAfterOrNull(value, clock) shouldBeEqualTo Duration.ofSeconds(10)
        }
        parseRetryAfterOrNull("0", clock) shouldBeEqualTo Duration.ZERO
        parseRetryAfterOrNull("Sun, 06 Nov 1994 08:49:26 GMT", clock) shouldBeEqualTo Duration.ZERO
        parseRetryAfterOrNull(Long.MAX_VALUE.toString(), clock) shouldBeEqualTo Duration.ofSeconds(Long.MAX_VALUE)
    }

    @Test
    fun `두 자리 연도는 50년을 초과할 때만 이전 세기로 해석한다`() {
        val limit = Instant.parse("2044-11-06T08:49:27Z")
        val expected = Duration.between(clock.instant(), limit)
        parseRetryAfterOrNull("Sunday, 06-Nov-44 08:49:27 GMT", clock) shouldBeEqualTo expected
        parseRetryAfterOrNull("Monday, 06-Nov-44 08:49:28 GMT", clock) shouldBeEqualTo Duration.ZERO
        parseRetryAfterOrNull("Sunday, 06-Nov-44 08:49:28 GMT", clock).shouldBeNull()
    }

    @Test
    fun `잘못된 형식과 범위 초과는 무시한다`() {
        listOf(null, "", " ", "-1", "+1", "1.5", "１", "1, 2", "1\n", "9223372036854775808",
               "Mon, 06 Nov 1994 08:49:37 GMT", "Thu, 31 Feb 1994 08:49:37 GMT", "not a date")
            .forEach { parseRetryAfterOrNull(it, clock).shouldBeNull() }
    }

    @Test
    fun `세 클라이언트는 헤더가 하나일 때만 파싱하고 본문을 그대로 둔다`() {
        for (values in listOf(listOf("10"), listOf(date), emptyList(), listOf("-1"), listOf("1", "2"))) {
            val expected = values.singleOrNull()?.let { parseRetryAfterOrNull(it, clock) }
            val headers = if (values.isEmpty()) emptyMap() else mapOf("retry-after" to values)
            val jdk = object: HttpResponse<String> {
                override fun headers(): HttpHeaders = HttpHeaders.of(headers) { _, _ -> true }
                override fun statusCode() = 429
                override fun body() = error("본문 접근")
                override fun request() = error("요청 접근")
                override fun previousResponse() = error("이전 응답 접근")
                override fun sslSession() = error("세션 접근")
                override fun uri() = error("URI 접근")
                override fun version() = error("버전 접근")
            }
            jdk.retryAfterOrNull(clock) shouldBeEqualTo expected

            Response.Builder().request(Request.Builder().url("https://example.org/").build())
                .protocol(Protocol.HTTP_1_1).code(503).message("Unavailable")
                .apply { values.forEach { addHeader("retry-after", it) } }
                .body("ok".toResponseBody()).build().use { response ->
                    response.retryAfterOrNull(clock) shouldBeEqualTo expected
                    response.body.string() shouldBeEqualTo "ok"
                }

            val stream = object: ByteArrayInputStream("ok".toByteArray()) {
                var closed = false
                override fun close() { closed = true }
            }
            BasicClassicHttpResponse(429).use { response ->
                values.forEach { response.addHeader("retry-after", it) }
                response.entity = InputStreamEntity(stream, ContentType.TEXT_PLAIN)
                response.retryAfterOrNull(clock) shouldBeEqualTo expected
                stream.closed shouldBeEqualTo false
                stream.available() shouldBeEqualTo 2
            }
        }
    }
}
