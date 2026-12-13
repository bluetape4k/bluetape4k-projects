package io.bluetape4k.csv.coroutines

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.csv.CsvSettings
import io.bluetape4k.csv.internal.ParseException
import io.bluetape4k.logging.coroutines.KLoggingChannel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class SuspendCsvRecordReaderTest: AbstractSuspendRecordReaderTest() {

    companion object: KLoggingChannel()

    override val reader = SuspendCsvRecordReader()

    override val productTypePath: String = "csv/product_type.csv"
    override val extraWordsPath: String = "csv/extra_words.csv"

    @Test
    fun `strictRowWidth applies to suspend reader`() = runBlocking {
        val reader = SuspendCsvRecordReader(CsvSettings(strictRowWidth = true))

        val exception = runCatching {
            reader.read("name,age\nAlice".byteInputStream(), skipHeaders = true).toList()
        }.exceptionOrNull() as ParseException

        exception.rowNumber shouldBeEqualTo 1L
        exception.expectedColumns shouldBeEqualTo 2
        exception.actualColumns shouldBeEqualTo 1
        Unit
    }

}
