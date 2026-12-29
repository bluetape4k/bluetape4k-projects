package io.bluetape4k.vertx.resilience4j

import io.github.resilience4j.bulkhead.Bulkhead
import io.github.resilience4j.bulkhead.BulkheadFullException
import io.vertx.core.Future

/**
 * Vert.x [Future]를 [Bulkhead]로 decorate 하여 실행합니다.
 *
 * ```kotlin
 * val bulkhead = Bulkhead.ofDefaults("test")
 * val future = bulkhead.executeVertxFuture { service.returnHelloWorld() }
 * // future.result() == "Hello World"
 * ```
 *
 * 이벤트 루프에서 대기 시간이 설정된 경우 허가는 워커에서 요청하고 공급자는 원래 컨텍스트에서 실행합니다.
 *
 * @param supplier Vert.x [Future]를 생성하는 함수
 * @return [Future] 객체
 */
inline fun <T> Bulkhead.executeVertxFuture(
    crossinline supplier: () -> Future<T>,
): Future<T> {
    return decorateVertxFuture(supplier).invoke()
}

/**
 * Vert.x [Future]를 [Bulkhead]로 decorate 합니다.
 *
 * ```kotlin
 * val bulkhead = Bulkhead.ofDefaults("test")
 * val decorated = bulkhead.decorateVertxFuture { service.returnHelloWorld() }
 * val future = decorated.invoke()
 * // future.result() == "Hello World"
 * ```
 *
 * 이벤트 루프에서 대기 시간이 설정된 경우 허가는 워커에서 요청하고 공급자는 원래 컨텍스트에서 실행합니다.
 *
 * @param supplier Vert.x [Future]를 생성하는 함수
 * @return [supplier] 를 [Bulkhead]로 decorate 한 함수
 */
inline fun <T> Bulkhead.decorateVertxFuture(
    crossinline supplier: () -> Future<T>,
): () -> Future<T> = {
    withVertxPermission(
        canWait = !bulkheadConfig.maxWaitDuration.isZero,
        acquire = {
            if (!tryAcquirePermission()) {
                throw BulkheadFullException.createBulkheadFullException(this@decorateVertxFuture)
            }
        },
    ) {
        val future = try {
            supplier.invoke()
        } catch (failure: Throwable) {
            onComplete()
            if (failure !is Exception) throw failure
            return@withVertxPermission Future.failedFuture(failure)
        }
        future.onComplete { ar ->
            onComplete()
            if (ar.succeeded()) {
                Future.succeededFuture(ar.result())
            } else {
                Future.failedFuture(ar.cause())
            }
        }
    }
}
