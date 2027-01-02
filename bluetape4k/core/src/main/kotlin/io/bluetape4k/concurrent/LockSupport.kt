package io.bluetape4k.concurrent

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.Lock
import kotlin.time.TimeSource
import kotlin.time.toKotlinDuration


/**
 * 작업이 성공하고 [CountDownLatch]가 열리면 결과를 반환합니다.
 * 작업이 실패하면 래치가 열리기를 기다리지 않고 [java.util.concurrent.ExecutionException]을 던집니다.
 *
 * ```kotlin
 * val result = withLatch {
 *    // do something
 *    countDown()
 *    42
 * }
 * result shouldBeEqualTo 42
 * ```
 * @param count 대기할 CountDownLatch의 count
 * @param operation [@kotlin.ExtensionFunctionType] Function1<CountDownLatch, T>
 * @return T
 */
inline fun <T> withLatch(count: Int = 1, crossinline operation: CountDownLatch.() -> T): T {
    val latch = CountDownLatch(count)
    val result = futureOf { operation(latch) }.get()
    latch.await()
    return result
}

/**
 * 작업이 성공하고 [CountDownLatch]가 열리면 결과를 반환합니다.
 * 작업이 실패하면 래치가 열리기를 기다리지 않고 [java.util.concurrent.ExecutionException]을 던집니다.
 *
 * ```kotlin
 * val result = withLatch(timeout = 5.seconds) {
 *    // do something
 *    countDown()
 *    42
 * }
 * result shouldBeEqualTo 42
 * ```
 *
 * @param count 대기할 CountDownLatch의 count
 * @param timeout 작업 완료와 래치 개방을 합친 전체 대기 시간
 * @throws TimeoutException 제한 시간을 넘긴 경우. 이미 시작한 작업의 중단은 보장하지 않습니다.
 * @param operation [@kotlin.ExtensionFunctionType] Function1<CountDownLatch, T>
 * @return T
 */
inline fun <T> withLatch(
    count: Int = 1,
    timeout: kotlin.time.Duration,
    crossinline operation: CountDownLatch.() -> T,
): T {
    val latch = CountDownLatch(count)
    val start = TimeSource.Monotonic.markNow()
    val result = futureOf { operation(latch) }
    val value = try {
        result.get(timeout - start.elapsedNow())
    } catch (e: TimeoutException) {
        result.cancel(true)
        throw e
    }
    if (!latch.await(timeout - start.elapsedNow())) throw TimeoutException("operation is timeout")
    return value
}


/**
 * 작업이 성공하고 [CountDownLatch]가 열리면 결과를 반환합니다.
 * 작업이 실패하면 래치가 열리기를 기다리지 않고 [java.util.concurrent.ExecutionException]을 던집니다.
 *
 * ```kotlin
 * val result = withLatch(timeout = java.time.Duration.ofSeconds(5)) {
 *    // do something
 *    countDown()
 *    42
 * }
 * result shouldBeEqualTo 42
 * ```
 *
 * @param count 대기할 CountDownLatch의 count
 * @param timeout 작업 완료와 래치 개방을 합친 전체 대기 시간
 * @throws TimeoutException 제한 시간을 넘긴 경우. 이미 시작한 작업의 중단은 보장하지 않습니다.
 * @param operation [@kotlin.ExtensionFunctionType] Function1<CountDownLatch, T>
 * @return T
 */
inline fun <T> withLatch(
    count: Int = 1,
    timeout: java.time.Duration,
    crossinline operation: CountDownLatch.() -> T,
): T = withLatch(count, timeout.toKotlinDuration(), operation)

fun Lock.tryLock(timeout: kotlin.time.Duration): Boolean =
    tryLock(timeout.inWholeNanoseconds, TimeUnit.NANOSECONDS)

fun Lock.tryLock(timeout: java.time.Duration): Boolean =
    tryLock(TimeUnit.NANOSECONDS.convert(timeout), TimeUnit.NANOSECONDS)
