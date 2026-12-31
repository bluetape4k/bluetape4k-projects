package io.bluetape4k.spring.core.io.buffer

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.reactive.awaitSingle
import kotlinx.coroutines.reactive.collect
import kotlinx.coroutines.reactor.ReactorContext
import org.reactivestreams.Publisher
import org.reactivestreams.Subscription
import org.springframework.core.io.Resource
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferFactory
import org.springframework.core.io.buffer.DataBufferUtils
import reactor.core.publisher.BaseSubscriber
import reactor.core.publisher.Flux
import reactor.util.context.Context
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.AsynchronousFileChannel
import java.nio.channels.ReadableByteChannel
import java.nio.channels.WritableByteChannel
import java.nio.file.OpenOption
import java.nio.file.Path

// Spring 쓰기 연산자가 먼저 기록하고 발행 대기 중인 버퍼도 취소 시 반환한다.
private fun Flux<DataBuffer>.asWriteFlow(): Flow<DataBuffer> =
    doOnDiscard(DataBuffer::class.java) { it.release() }.asBufferFlow()

// 다음 버퍼는 소비자가 이전 버퍼 처리를 끝낸 뒤 요청한다.
// 수집이 취소되면 채널에 남거나 취소와 경합한 버퍼만 해제한다.
private fun Flux<out DataBuffer>.asBufferFlow(): Flow<DataBuffer> = flow {
    val coroutineContext = currentCoroutineContext()
    val context = coroutineContext[ReactorContext]?.context ?: Context.empty()
    val buffers = Channel<DataBuffer>(1, onUndeliveredElement = { it.release() })
    val subscriber = object: BaseSubscriber<DataBuffer>() {
        override fun currentContext(): Context = context

        override fun hookOnSubscribe(subscription: Subscription) = request(1)

        override fun hookOnNext(value: DataBuffer) {
            if (buffers.trySend(value).isFailure) value.release()
        }

        override fun hookOnError(throwable: Throwable) {
            buffers.close(throwable)
        }

        override fun hookOnComplete() {
            buffers.close()
        }
    }

    try {
        subscribe(subscriber)
        for (buffer in buffers) {
            // 동기 요청에서 취소되면 채널의 즉시 수신은 중단 없이 성공할 수 있다.
            if (!coroutineContext.isActive) {
                buffer.release()
                coroutineContext.ensureActive()
            }
            emit(buffer)
            coroutineContext.ensureActive()
            subscriber.request(1)
        }
    } finally {
        subscriber.cancel()
        buffers.cancel()
    }
}

/**
 * [InputStream]을 [DataBuffer] 스트림으로 읽습니다.
 *
 * ## 동작/계약
 * - [DataBufferUtils.readInputStream]을 사용해 입력 스트림을 읽습니다.
 * - 반환 [Flow]를 수집할 때 실제 읽기가 수행됩니다.
 * - 전달받은 버퍼는 소비자가 해제합니다. 미전달 버퍼는 수집 취소 시 해제합니다.
 *
 * ```kotlin
 * val flow = inputStream.readAsDataBuffers(bufferFactory)
 * // flow.toList().isNotEmpty() == true
 * ```
 */
fun InputStream.readAsDataBuffers(
    bufferFactory: DataBufferFactory,
    bufferSize: Int = DEFAULT_BUFFER_SIZE,
): Flow<DataBuffer> =
    DataBufferUtils.readInputStream({ this }, bufferFactory, bufferSize).asBufferFlow()

/**
 * [ReadableByteChannel]을 [DataBuffer] 스트림으로 읽습니다.
 *
 * ## 동작/계약
 * - [DataBufferUtils.readByteChannel] 호출을 [Flow]로 변환해 반환합니다.
 * - [bufferSize] 크기 단위로 채널을 읽습니다.
 *
 * ```kotlin
 * val flow = channel.readAsDataBuffer(bufferFactory)
 * // flow.toList().isNotEmpty() == true
 * ```
 */
fun ReadableByteChannel.readAsDataBuffer(
    bufferFactory: DataBufferFactory,
    bufferSize: Int = DEFAULT_BUFFER_SIZE,
): Flow<DataBuffer> =
    DataBufferUtils.readByteChannel({ this }, bufferFactory, bufferSize).asBufferFlow()

/**
 * [AsynchronousFileChannel]을 [DataBuffer] 스트림으로 읽습니다.
 *
 * ## 동작/계약
 * - [position]부터 비동기 파일 채널을 읽습니다.
 * - [DataBufferUtils.readAsynchronousFileChannel] 결과를 [Flow]로 변환합니다.
 *
 * ```kotlin
 * val flow = asyncChannel.readAsDataBuffer(bufferFactory, position = 0)
 * // flow.toList().isNotEmpty() == true
 * ```
 */
fun AsynchronousFileChannel.readAsDataBuffer(
    bufferFactory: DataBufferFactory,
    position: Long = 0L,
    bufferSize: Int = DEFAULT_BUFFER_SIZE,
): Flow<DataBuffer> =
    DataBufferUtils
        .readAsynchronousFileChannel({ this }, position, bufferFactory, bufferSize)
        .asBufferFlow()

/**
 * [Path] 파일을 [DataBuffer] 스트림으로 읽습니다.
 *
 * ## 동작/계약
 * - 경로의 파일 내용을 [bufferSize] 단위 [DataBuffer]로 읽습니다.
 * - 반환 [Flow]는 수집 시 읽기 작업을 시작합니다.
 *
 * ```kotlin
 * val flow = path.readAsDataBuffer(bufferFactory)
 * // flow.toList().isNotEmpty() == true
 * ```
 */
fun Path.readAsDataBuffer(
    bufferFactory: DataBufferFactory,
    bufferSize: Int = DEFAULT_BUFFER_SIZE,
): Flow<DataBuffer> =
    DataBufferUtils.read(this, bufferFactory, bufferSize).asBufferFlow()

/**
 * [Resource]를 [DataBuffer] 스트림으로 읽습니다.
 *
 * ## 동작/계약
 * - [position]부터 리소스 내용을 읽습니다.
 * - [DataBufferUtils.read] 결과를 [Flow]로 변환해 반환합니다.
 *
 * ```kotlin
 * val flow = resource.readAsDataBuffer(bufferFactory)
 * // flow.toList().isNotEmpty() == true
 * ```
 */
fun Resource.readAsDataBuffer(
    bufferFactory: DataBufferFactory,
    position: Long = 0L,
    bufferSize: Int = DEFAULT_BUFFER_SIZE,
): Flow<DataBuffer> =
    DataBufferUtils.read(this, position, bufferFactory, bufferSize).asBufferFlow()

/**
 * [DataBuffer] 퍼블리셔를 [OutputStream]으로 씁니다.
 *
 * ## 동작/계약
 * - 반환 [Flow]를 수집할 때 쓰기 작업이 시작됩니다.
 * - 대상 [OutputStream]을 자동으로 닫지 않습니다.
 *
 * ```kotlin
 * publisher.write(outputStream).collect { it.release() }
 * // outputStream.toByteArray() == content
 * ```
 */
@Suppress("UNCHECKED_CAST")
@JvmName("writeDataBufferToOutputStream")
fun Publisher<out DataBuffer>.write(outputStream: OutputStream): Flow<DataBuffer> =
    DataBufferUtils.write(this as Publisher<DataBuffer>, outputStream).asWriteFlow()

/**
 * [DataBuffer] 퍼블리셔를 [WritableByteChannel]로 씁니다.
 *
 * ## 동작/계약
 * - 반환 [Flow]를 수집할 때 쓰기 작업이 시작됩니다.
 * - 대상 채널을 자동으로 닫지 않습니다.
 *
 * ```kotlin
 * val flow = publisher.write(channel)
 * // flow.collect { it.release() }
 * ```
 */
@Suppress("UNCHECKED_CAST")
@JvmName("writeDataBufferToWritableByteChannel")
fun Publisher<out DataBuffer>.write(channel: WritableByteChannel): Flow<DataBuffer> =
    DataBufferUtils.write(this as Publisher<DataBuffer>, channel).asWriteFlow()

/**
 * [DataBuffer] 퍼블리셔를 [AsynchronousFileChannel]에 씁니다.
 *
 * ## 동작/계약
 * - [position]부터 파일 채널에 버퍼를 기록합니다.
 * - 반환 [Flow]를 수집할 때 쓰기 작업이 수행됩니다.
 *
 * ```kotlin
 * val flow = publisher.write(asyncChannel, position = 0)
 * // flow.collect { it.release() }
 * ```
 */
@JvmName("writeDataBufferToAsynchronousFileChannel")
fun Publisher<out DataBuffer>.write(
    channel: AsynchronousFileChannel,
    position: Long = 0,
): Flow<DataBuffer> = DataBufferUtils.write(this, channel, position).asWriteFlow()

/**
 * [DataBuffer] 퍼블리셔를 [Path] 파일에 기록합니다.
 *
 * ## 동작/계약
 * - [DataBufferUtils.write] 완료를 `awaitSingle()`로 대기합니다.
 * - 반환값이 없는 suspend 함수이며 완료 시 파일 쓰기가 끝난 상태입니다.
 *
 * ```kotlin
 * publisher.write(destination)
 * // destination 파일에 데이터가 기록됨
 * ```
 */
@Suppress("UNCHECKED_CAST")
@JvmName("writeDataBufferToPath")
suspend fun Publisher<out DataBuffer>.write(
    destination: Path,
    vararg options: OpenOption,
) {
    DataBufferUtils.write(this as Publisher<DataBuffer>, destination, *options).collect { }
}

/**
 * 총 바이트 수가 [maxByteCount]에 도달할 때까지 버퍼를 전달합니다.
 *
 * ## 동작/계약
 * - 누적 `readableByteCount()`가 [maxByteCount]에 도달하면 이후 데이터 전달을 중단합니다.
 * - 테스트에서 `"abcdefg"` 입력과 `3` 제한으로 `abc`만 반환됩니다.
 *
 * ```kotlin
 * val bytes = publisher.takeUntilByteCount(3)
 * // bytes.toList() == listOf('a', 'b', 'c')
 * ```
 */
fun Publisher<out DataBuffer>.takeUntilByteCount(maxByteCount: Long): Flow<DataBuffer> =
    DataBufferUtils.takeUntilByteCount(this, maxByteCount).asBufferFlow()

/**
 * 총 바이트 수가 [maxByteCount]에 도달할 때까지 버퍼를 건너뜁니다.
 *
 * ## 동작/계약
 * - 누적 `readableByteCount()`가 [maxByteCount]에 도달할 때까지 데이터를 스킵합니다.
 * - 테스트에서 `"abcdefg"` 입력과 `3` 제한으로 `defg`가 남습니다.
 *
 * ```kotlin
 * val result = publisher.skipUntilByteCount(3)
 * // result.toList() 는 "defg" 구간만 포함
 * ```
 */
fun Publisher<out DataBuffer>.skipUntilByteCount(maxByteCount: Long): Flow<DataBuffer> =
    DataBufferUtils.skipUntilByteCount(this, maxByteCount).asBufferFlow()

/**
 * 풀링 버퍼인 경우 참조 카운트를 증가시켜 버퍼를 유지합니다.
 *
 * ## 동작/계약
 * - [DataBufferUtils.retain] 결과를 그대로 반환합니다.
 * - 반환 타입은 수신 객체와 동일한 제네릭 타입 [T]입니다.
 *
 * ```kotlin
 * val retained = dataBuffer.retain()
 * // retained === dataBuffer
 * ```
 */
fun <T: DataBuffer> T.retain(): T = DataBufferUtils.retain(this)

/**
 * 풀링 버퍼의 유출 추적용 힌트를 연결합니다.
 *
 * ## 동작/계약
 * - [DataBufferUtils.touch]를 호출해 힌트를 연결합니다.
 * - 반환 타입은 수신 객체와 동일한 제네릭 타입 [T]입니다.
 *
 * ```kotlin
 * val touched = dataBuffer.touch("response-1")
 * // touched === dataBuffer
 * ```
 */
fun <T: DataBuffer> T.touch(hint: Any): T = DataBufferUtils.touch(this, hint)

/**
 * 풀링된 [DataBuffer]를 해제합니다.
 *
 * ## 동작/계약
 * - 해제에 성공하면 `true`, 해제할 필요가 없으면 `false`를 반환합니다.
 * - 테스트에서 `DefaultDataBuffer`는 `false`, Netty 풀 버퍼는 `true`를 반환합니다.
 *
 * ```kotlin
 * val released = dataBuffer.release()
 * // released == true || released == false
 * ```
 */
fun DataBuffer.release(): Boolean = DataBufferUtils.release(this)

/**
 * [DataBuffer] 퍼블리셔를 하나의 [DataBuffer]로 결합합니다.
 *
 * ## 동작/계약
 * - [maxByteCount]가 `-1`이면 제한 없이 결합합니다.
 * - Mono와 Flux 모두 한도를 초과하면 DataBufferLimitException이 발생합니다.
 * - 입력이 비어 있으면 [NoSuchElementException]이 발생합니다.
 * - 테스트에서 `"abc"`와 `"def"` 버퍼를 결합하면 `"abcdef"`가 됩니다.
 *
 * ```kotlin
 * val joined = publisher.join()
 * // joined.readableByteCount() == 6
 * ```
 */
suspend fun Publisher<out DataBuffer>.join(maxByteCount: Int = -1): DataBuffer =
    DataBufferUtils.join(Flux.from(this), maxByteCount).awaitSingle()
