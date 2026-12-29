package io.bluetape4k.vertx.resilience4j

import io.vertx.core.Context
import io.vertx.core.Future
import io.vertx.core.Vertx

/** 이벤트 루프에서 대기할 수 있는 허가 획득만 워커에 맡기고 공급자는 원래 컨텍스트에서 실행한다. */
@PublishedApi
internal inline fun <T> withVertxPermission(
    canWait: Boolean,
    crossinline acquire: () -> Unit,
    crossinline supplier: () -> Future<T>,
): Future<T> {
    val context = if (canWait && Context.isOnEventLoopThread()) Vertx.currentContext() else null
    return if (context != null) {
        context.executeBlocking({ acquire() }, false).compose { _: Unit? -> supplier() }
    } else {
        try {
            acquire()
        } catch (failure: Exception) {
            return Future.failedFuture(failure)
        }
        supplier()
    }
}
