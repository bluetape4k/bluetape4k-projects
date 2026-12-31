package io.bluetape4k.micrometer.instrument.retrofit2

import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import okhttp3.Request
import org.apache.commons.lang3.time.StopWatch
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

/**
 * 메트릭 수집이 가능한 Retrofit Call 래퍼 클래스입니다.
 *
 * 원본 Call을 감싸서 실행 시간과 결과를 메트릭으로 수집합니다.
 * 동기([execute]) 및 비동기([enqueue]) 실행 모두를 지원합니다.
 *
 * @param T 응답 본문의 타입
 * @param wrappedCall 원본 Retrofit Call
 * @param metrics 메트릭 수집기
 */
class MeasuredCall<T: Any> internal constructor(
    private val wrappedCall: Call<T>,
    private val metrics: RetrofitCallMetricsCollector,
): Call<T> by wrappedCall {
    companion object: KLogging()

    /**
     * Synchronously send the request and return its response.
     *
     * @throws [okio.IOException] if a problem occurred talking to the server.
     * @throws [RuntimeException] (and subclasses) if an unexpected error occurs creating the request or
     * decoding the response.
     */
    override fun execute(): Response<T> {
        log.debug { "Execute call ... wrappedCall=$wrappedCall" }

        val stopwatch = StopWatch.createStarted()
        val request = measuredRequest(stopwatch, async = false) { throw it }
        try {
            val response = wrappedCall.execute()
            metrics.measureRequestDuration(stopwatch.duration, request, response, false)
            return response
        } catch (e: Throwable) {
            metrics.measureRequestException(stopwatch.duration, request, e, false)
            throw e
        }
    }

    /**
     * Asynchronously send the request and notify `callback` of its response or if an error
     * occurred talking to the server, creating the request, or processing the response.
     */
    override fun enqueue(callback: Callback<T>) {
        log.debug { "Enqueue call ... wrappedCall=$wrappedCall" }
        val stopwatch = StopWatch.createStarted()
        val request = measuredRequest(stopwatch, async = true) { error ->
            callback.onFailure(wrappedCall, error)
            return
        }
        wrappedCall.enqueue(measuredCallback(request, callback, stopwatch))
    }

    private inline fun measuredRequest(
        stopwatch: StopWatch,
        async: Boolean,
        onFailure: (Exception) -> Nothing,
    ): Request = try {
        wrappedCall.request()
    } catch (error: Exception) {
        // 요청이 생성되지 않았으므로 HTTP 메서드는 알 수 없다. 계측 실패가 원인을 가리지 않게 한다.
        try {
            metrics.recordFailure(stopwatch.duration, "UNKNOWN", error, async)
        } catch (recordingError: Exception) {
            if (recordingError !== error) error.addSuppressed(recordingError)
        }
        onFailure(error)
    }

    /**
     * Retrofit 재시도/재사용 시에도 계측 래퍼가 유지되도록 clone 결과를 다시 감쌉니다.
     */
    override fun clone(): Call<T> = MeasuredCall(wrappedCall.clone(), metrics)

    private fun measuredCallback(
        request: Request,
        callback: Callback<T>,
        stopwatch: StopWatch,
    ): Callback<T> =
        object: Callback<T> {
            override fun onResponse(
                call: Call<T>,
                response: Response<T>,
            ) {
                metrics.measureRequestDuration(stopwatch.duration, request, response, true)
                callback.onResponse(call, response)
            }

            override fun onFailure(
                call: Call<T>,
                error: Throwable,
            ) {
                metrics.measureRequestException(stopwatch.duration, request, error, true)
                callback.onFailure(call, error)
            }
        }
}
