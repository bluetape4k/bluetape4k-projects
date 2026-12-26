package io.bluetape4k.csv.v2

import io.bluetape4k.csv.internal.CsvLexer
import io.bluetape4k.csv.internal.HeaderIndex
import io.bluetape4k.logging.KLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import java.io.FileInputStream
import java.io.InputStream
import java.io.Serializable
import java.nio.charset.Charset
import java.nio.file.Path

internal class FlowCsvReaderImpl(
    override val config: CsvReaderConfig,
): FlowCsvReader {

    companion object: KLogging()

    override fun read(
        input: InputStream,
        encoding: Charset,
        skipHeaders: Boolean,
    ): Flow<CsvRow> = channelFlow {
        sendRows(input, encoding, skipHeaders)
    }.flowOn(Dispatchers.IO)

    override fun readFile(
        path: Path,
        encoding: Charset,
        skipHeaders: Boolean,
    ): Flow<CsvRow> = channelFlow {
        FileInputStream(path.toFile()).use { sendRows(it, encoding, skipHeaders) }
    }.flowOn(Dispatchers.IO)

    private suspend fun ProducerScope<CsvRow>.sendRows(
        input: InputStream,
        encoding: Charset,
        skipHeaders: Boolean,
    ) {
        CsvLexer(input.reader(encoding), config.toCsvSettings(), skipHeaders).use { lexer ->
            val headers = lexer.headerNames()?.let { IndexedHeaders(it, checkNotNull(lexer.headerIndex())) }
            while (true) {
                ensureActive()
                val values = lexer.nextValuesOrNull() ?: break
                send(CsvRow(values, headers, lexer.rowNumber))
            }
        }
    }
}

// 원래 순서와 중복은 배열에 보존하고 이름 조회만 파서의 첫 번째 위치 인덱스를 사용한다.
private class IndexedHeaders(
    private val names: Array<String>,
    private val index: HeaderIndex,
): AbstractList<String>(), RandomAccess, Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }

    override val size: Int get() = names.size

    override fun get(index: Int): String = names[index]

    override fun indexOf(element: String): Int = index.indexOf(element) ?: -1

    // 이전 버전도 읽을 수 있도록 내부 인덱스 대신 일반 목록을 직렬화한다.
    private fun writeReplace(): Any = names.toList()
}
