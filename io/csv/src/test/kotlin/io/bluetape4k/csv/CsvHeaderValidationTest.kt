package io.bluetape4k.csv

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.csv.coroutines.SuspendCsvRecordReader
import io.bluetape4k.csv.internal.ParseException
import io.bluetape4k.csv.v2.csvReader
import io.bluetape4k.csv.v2.tsvReader
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.logging.KLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

class CsvHeaderValidationTest {

    companion object: KLogging()

    private val policy = CsvHeaderValidation(
        required = setOf("id", "name"),
        allowed = setOf("id", "name", "email"),
        rejectDuplicates = true,
    )
    private val settings = CsvSettings(strictRowWidth = true, headerValidation = policy)
    private val reader = CsvRecordReader(settings)

    private class Input(text: String): ByteArrayInputStream(text.toByteArray()) {
        var closed = false
        override fun close() {
            closed = true
            super.close()
        }
    }

    @Test
    fun `헤더 오류는 첫 데이터 전달 전에 세 읽기 경로의 입력을 닫는다`() = runSuspendIO {
        val cases = listOf(
            Triple("id,email", "누락", -1),
            Triple("id,name,name", "중복", 3),
            Triple("id,name,extra", "미등록", 3),
            Triple("", "헤더", -1),
        )
        for ((header, reason, column) in cases) {
            val text = if (header.isEmpty()) "" else "$header\n1,secret,3"
            val sync = Input(text)
            val async = Input(text)
            val flow = Input(text)
            var delivered = 0
            val errors = listOf(
                assertFailsWith<ParseException> {
                    reader.read(sync, skipHeaders = true) { delivered++ }.toList()
                },
                assertFailsWith<ParseException> {
                    SuspendCsvRecordReader(settings).read(async, skipHeaders = true) { delivered++ }.toList()
                },
                assertFailsWith<ParseException> {
                    csvReader { headerValidation = policy }.read(flow, skipHeaders = true).collect { delivered++ }
                },
            )
            delivered shouldBeEqualTo 0
            listOf(sync, async, flow).all { it.closed } shouldBeEqualTo true
            errors.forEach {
                it.columnNumber shouldBeEqualTo column
                it.message!!.contains(reason) shouldBeEqualTo true
                it.message!!.contains("secret") shouldBeEqualTo false
                if (header.isNotEmpty()) {
                    it.message!!.contains(if (reason == "미등록") "extra" else "name") shouldBeEqualTo true
                }
            }
        }
    }

    @Test
    fun `순서와 선택 열은 자유롭고 너비 검증은 유지된다`() {
        reader.read("email,name,id\na,Alice,1".byteInputStream()).single().getString("name") shouldBeEqualTo "Alice"
        reader.read("name,id".byteInputStream()).count() shouldBeEqualTo 0
        assertFailsWith<ParseException> {
            reader.read("name,id\nAlice".byteInputStream()).toList()
        }.expectedColumns shouldBeEqualTo 2
        assertFailsWith<ParseException> { reader.read("id".byteInputStream()).toList() }
        assertFailsWith<ParseException> { reader.read("\n\n".byteInputStream()).toList() }
    }

    @Test
    fun `헤더 없는 모드와 모순된 정책은 거부한다`() {
        assertFailsWith<IllegalArgumentException> {
            reader.read("1,Alice".byteInputStream(), skipHeaders = false).toList()
        }
        assertFailsWith<IllegalArgumentException> {
            CsvHeaderValidation(required = setOf("id"), allowed = emptySet())
        }
    }

    @Test
    fun `기본값과 필수 이름만 지정한 경우 첫 중복 열을 사용한다`() {
        val names = mutableSetOf("id")
        val configured = CsvSettings(headerValidation = CsvHeaderValidation(required = names))
        names.add("email")
        for (config in listOf(CsvSettings.DEFAULT, configured.copy())) {
            val row = CsvRecordReader(config).read("id,id,other\n1,2,3".byteInputStream()).single()
            row.getString("id") shouldBeEqualTo "1"
        }
    }

    @Test
    fun `진단에서 긴 이름과 제어 문자를 제한한다`() {
        val name = "a\tb\u2028\u2029\u202ec" + "x".repeat(73) + "hidden"
        val error = assertFailsWith<ParseException> {
            reader.read("id,name,$name".byteInputStream()).toList()
        }
        error.message!!.contains("a?b???c") shouldBeEqualTo true
        error.message!!.contains("hidden") shouldBeEqualTo false
    }

    @Test
    fun `V2 TSV도 검사하고 취소를 전파한다`() = runSuspendIO {
        assertFailsWith<ParseException> {
            tsvReader { headerValidation = policy }.read("id\tid\n1\t2".byteInputStream(), skipHeaders = true).toList()
        }
        val input = Input("id,name\n1,Alice")
        assertFailsWith<CancellationException> {
            SuspendCsvRecordReader(settings).read(input, skipHeaders = true) {
                throw CancellationException("stop")
            }.toList()
        }
        input.closed shouldBeEqualTo true
    }
}
