package io.bluetape4k.concurrent

import io.bluetape4k.utils.ShutdownQueue
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * [Future] 인스턴스를 [CompletionStage] 로 변환합니다.
 *
 * ```kotlin
 * val future: Future<Long> = Executors.newSingleThreadExecutor().submit { 42L }
 * val stage: CompletionStage<Long> = future.asCompletionStage()
 * ```
 *
 * 원본이 이미 [CompletionStage]이면 그대로 반환합니다. 그 외에는 완료된 입력만 호출 스레드에서
 * 읽고 미완료 입력은 가상 스레드에서 기다립니다. [Future.get]의 런타임 예외는 결과에 전달합니다.
 *
 * @return [CompletionStage] 인스턴스
 */
@Suppress("UNCHECKED_CAST")
fun <T> Future<T>.asCompletionStage(): CompletionStage<T> = when (this@asCompletionStage) {
    is CompletionStage<*> -> this@asCompletionStage as CompletionStage<T>
    else -> FutureToCompletableFutureWrapper(this)
}

/**
 * [Future] 인스턴스를 [CompletableFuture] 로 변환합니다.
 *
 * ```kotlin
 * val future: Future<Long> = Executors.newSingleThreadExecutor().submit { 42L }
 * val completableFuture: CompletableFuture<Long> = future.asCompletableFuture()
 * ```
 *
 * 원본이 이미 [CompletableFuture]이면 그대로 반환합니다. 그 외에는 완료된 입력만 호출 스레드에서
 * 읽고 미완료 입력은 가상 스레드에서 기다립니다. [Future.get]의 런타임 예외는 결과에 전달합니다.
 *
 * @return [CompletableFuture] 인스턴스
 */
fun <T> Future<T>.asCompletableFuture(): CompletableFuture<T> = when (this@asCompletableFuture) {
    is CompletableFuture<*> -> this@asCompletableFuture as CompletableFuture<T>
    else -> FutureToCompletableFutureWrapper(this)
}

/**
 * [Future]를 [CompletableFuture]로 감싸는 내부 adapter입니다.
 *
 * 완료된 입력은 호출 스레드에서 결과를 읽습니다. 미완료 입력만 공유 가상 스레드 실행기에서
 * 기다립니다. [cancel]은 원본 [Future]로 전파되며 대기 작업이 있으면 함께 취소합니다.
 *
 * @property wrapped 완료 상태와 취소 요청을 위임받는 원본 [Future]입니다.
 */
private class FutureToCompletableFutureWrapper<T>(private val wrapped: Future<T>): CompletableFuture<T>() {
    private val watcher: Future<*>? = if (wrapped.isDone) {
        completeFromSource()
        null
    } else {
        FutureWrapperExecutor.submit(::completeFromSource)
    }

    // 사용자 구현의 get()이 던지는 모든 런타임 예외를 변환 결과에 전달해야 한다.
    @Suppress("TooGenericExceptionCaught")
    private fun completeFromSource() {
        try {
            complete(wrapped.get())
        } catch (_: CancellationException) {
            super.cancel(true)
        } catch (e: ExecutionException) {
            completeExceptionally(e.cause ?: e)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            completeExceptionally(e)
        } catch (e: RuntimeException) {
            completeExceptionally(e)
        }
    }

    override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
        val cancelled = super.cancel(mayInterruptIfRunning)
        if (cancelled) {
            wrapped.cancel(mayInterruptIfRunning)
            watcher?.cancel(true)
        }
        return cancelled
    }
}

private object FutureWrapperExecutor {
    private val executor: ExecutorService = Executors.newThreadPerTaskExecutor(
        Thread.ofVirtual().name("future-wrapper-", 0).factory()
    )

    init {
        ShutdownQueue.register(executor)
    }

    fun submit(task: Runnable): Future<*> =
        executor.submit(task)
}
