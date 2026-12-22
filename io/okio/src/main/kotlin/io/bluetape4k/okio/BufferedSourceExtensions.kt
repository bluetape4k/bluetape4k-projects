package io.bluetape4k.okio

import io.bluetape4k.support.requireZeroOrPositiveNumber
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import okio.BufferedSource
import java.io.IOException

/**
 * [BufferedSource]에서 UTF-8 텍스트를 한 줄씩 읽는 [Sequence]를 반환합니다.
 * 스트림이 소진되면 시퀀스가 종료됩니다.
 *
 * ```kotlin
 * val source = bufferOf("line1\nline2\nline3")
 * val lines = source.readUtf8Lines().toList()
 * // lines == listOf("line1", "line2", "line3")
 * ```
 */
fun BufferedSource.readUtf8Lines(): Sequence<String> = sequence {
    while (true) {
        val line = readUtf8Line() ?: break
        yield(line)
    }
}

/**
 * [BufferedSource]에서 UTF-8 텍스트를 한 줄씩 읽는 [Flow]를 반환합니다.
 * 스트림이 소진되면 Flow가 완료됩니다.
 *
 * ```kotlin
 * val source = bufferOf("line1\nline2\nline3")
 * val lines = source.readUtf8LinesAsFlow().toList()
 * // lines == listOf("line1", "line2", "line3")
 * ```
 */
fun BufferedSource.readUtf8LinesAsFlow(): Flow<String> = flow {
    while (true) {
        val line = readUtf8Line() ?: break
        emit(line)
    }
}

/**
 * 한 줄의 UTF-8 본문을 [maxLineBytes]바이트까지 허용합니다. LF와 CRLF는 제외하고 단독 CR은 셉니다.
 * 마지막 줄은 개행 없이 끝나도 됩니다. 0은 빈 줄만 허용합니다.
 *
 * 초과한 줄은 소비하지 않으며 소스를 닫지 않습니다. 하위 소스에서 미리 읽은 데이터는
 * 이 [BufferedSource]에 남으므로 같은 인스턴스에서 다시 읽을 수 있습니다.
 *
 * @throws IllegalArgumentException [maxLineBytes]가 음수인 경우 호출 시 발생합니다.
 * @throws IOException 순회 중 본문이 상한을 초과하거나 읽기에 실패한 경우
 */
fun BufferedSource.readUtf8Lines(maxLineBytes: Long): Sequence<String> {
    maxLineBytes.requireZeroOrPositiveNumber("maxLineBytes")
    return sequence {
        while (true) {
            val line = readBoundedUtf8Line(maxLineBytes) ?: break
            yield(line)
        }
    }
}

/**
 * [readUtf8Lines]와 동일한 바이트 제한을 적용합니다. 소스는 호출자가 닫습니다.
 * 한도를 초과하면 해당 줄을 소비하거나 방출하지 않습니다.
 *
 * @throws IllegalArgumentException [maxLineBytes]가 음수인 경우 호출 시 발생합니다.
 * @throws IOException 수집 중 본문이 상한을 초과하거나 읽기에 실패한 경우
 */
fun BufferedSource.readUtf8LinesAsFlow(maxLineBytes: Long): Flow<String> =
    readUtf8Lines(maxLineBytes).asFlow()

private fun BufferedSource.readBoundedUtf8Line(limit: Long): String? {
    if (limit == Long.MAX_VALUE) return readUtf8Line()

    val end = limit + 1
    val newline = indexOf('\n'.code.toByte(), 0L, end)
    if (newline == -1L && buffer.size > limit) {
        // 상한 바로 뒤의 CR만 다음 바이트가 LF인지 확인해야 합니다.
        val crlf = buffer[limit] == '\r'.code.toByte() &&
                end < Long.MAX_VALUE && request(end + 1) && buffer[end] == '\n'.code.toByte()
        if (!crlf) throw IOException("UTF-8 line exceeds maxLineBytes=$limit")
    }
    return buffer.readUtf8Line()
}
