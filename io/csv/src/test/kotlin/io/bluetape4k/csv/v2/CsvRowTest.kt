package io.bluetape4k.csv.v2

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeNull
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.logging.KLogging
import kotlinx.coroutines.flow.toList
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.math.BigDecimal

class CsvRowTest {

    companion object: KLogging()

    private fun row(
        vararg values: String?,
        headers: List<String>? = null,
        rowNumber: Long = 1L,
    ) = CsvRow(values.toList(), headers, rowNumber)

    @Test
    fun `named lookup keeps the first duplicate and distinguishes case null and empty values`() = runSuspendIO {
        val input = "id,id,ID,flag,absent,empty,last\n42,99,3.5,true,,\"\"\n1,2"
        val rows = csvReader().read(input.byteInputStream(), skipHeaders = true).toList()
        val first = rows.first()
        first.headers shouldBeEqualTo listOf("id", "id", "ID", "flag", "absent", "empty", "last")
        first.getInt("id") shouldBeEqualTo 42
        first.getLong("id") shouldBeEqualTo 42L
        first.getDouble("ID") shouldBeEqualTo 3.5
        first.getFloat("ID") shouldBeEqualTo 3.5f
        first.getBigDecimal("ID") shouldBeEqualTo BigDecimal("3.5")
        first.getBoolean("flag").shouldBeTrue()
        first.getString("Id").shouldBeNull()
        first.getString("absent").shouldBeNull()
        first.getString("empty") shouldBeEqualTo ""
        first.getString("last").shouldBeNull()
        rows.last().getInt("id") shouldBeEqualTo 1
        rows.last().getString("ID").shouldBeNull()
        row("42").getString("id").shouldBeNull()
    }

    @Test
    fun `direct construction and copy observe changes to supplied headers`() = runSuspendIO {
        val parsed = csvReader().read("id,name\n1,A".byteInputStream(), skipHeaders = true).toList().single()
        val headers = mutableListOf("id", "name")
        val direct = CsvRow(listOf("1", "A"), headers, 1L)
        val copied = parsed.copy(headers = headers)
        parsed shouldBeEqualTo direct
        parsed.hashCode() shouldBeEqualTo direct.hashCode()
        headers.reverse()
        copied.getString("id") shouldBeEqualTo "A"
        direct.getString("id") shouldBeEqualTo "A"
        parsed.copy(values = listOf("2", "B")).getInt("id") shouldBeEqualTo 2
        parsed.getString("id") shouldBeEqualTo "1"
    }

    @Test
    fun `serialized rows retain header order and first duplicate lookup`() = runSuspendIO {
        val parsed = csvReader().read("id,id\n1,2".byteInputStream(), skipHeaders = true).toList().single()
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(parsed) }
        val restored = ObjectInputStream(bytes.toByteArray().inputStream()).use { it.readObject() as CsvRow }
        restored shouldBeEqualTo parsed
        restored.getInt("id") shouldBeEqualTo 1
    }

    @Test
    fun `getString by index`() {
        val r = row("Alice", "30", null)
        r.getString(0) shouldBeEqualTo "Alice"
        r.getString(1) shouldBeEqualTo "30"
        r.getString(2).shouldBeNull()
        r.getString(99).shouldBeNull()
    }

    @Test
    fun `getString by name`() {
        val r = row("Alice", "30", headers = listOf("name", "age"))
        r.getString("name") shouldBeEqualTo "Alice"
        r.getString("age") shouldBeEqualTo "30"
        r.getString("unknown").shouldBeNull()
    }

    @Test
    fun `getInt and getLong`() {
        val r = row("42", "1000000000000")
        r.getIntOrNull(0) shouldBeEqualTo 42
        r.getLongOrNull(1) shouldBeEqualTo 1_000_000_000_000L
        r.getInt(0) shouldBeEqualTo 42
        r.getLong(1) shouldBeEqualTo 1_000_000_000_000L
    }

    @Test
    fun `getDouble and getFloat`() {
        val r = row("3.14", "2.72")
        r.getDoubleOrNull(0) shouldBeEqualTo 3.14
        r.getFloatOrNull(1)!!.toDouble() shouldBeEqualTo 2.72f.toDouble()
    }

    @Test
    fun `getBoolean`() {
        val r = row("true", "false", "TRUE")
        r.getBoolean(0).shouldBeTrue()
        r.getBoolean(1).shouldBeFalse()
        r.getBoolean(2).shouldBeTrue()
    }

    @Test
    fun `null field returns null`() {
        val r = row(null, "value")
        r.getString(0).shouldBeNull()
        r.getIntOrNull(0).shouldBeNull()
    }

    @Test
    fun `size - record size`() {
        val r = row("a", "b", "c")
        r.size shouldBeEqualTo 3
    }

    @Test
    fun `rowNumber - record row number`() {
        val r = row("x", rowNumber = 7L)
        r.rowNumber shouldBeEqualTo 7L
    }

    @Test
    fun `data class copy`() {
        val r = row("Alice", "30")
        val copied = r.copy(rowNumber = 99L)
        copied.rowNumber shouldBeEqualTo 99L
        copied.values shouldBeEqualTo r.values
    }

    @Test
    fun `headers null when skipHeaders=false`() {
        val r = row("Alice", "30", headers = null)
        r.headers.shouldBeNull()
        r.getString("name").shouldBeNull()
    }

    @Test
    fun `getBigDecimalOrNull - get BigDecimal or Null`() {
        val r = row("123456789.99")
        r.getBigDecimalOrNull(0).shouldNotBeNull()
        r.getBigDecimalOrNull(0)?.toPlainString() shouldBeEqualTo "123456789.99"
    }

    @Test
    fun `getInt with default falls back on null and invalid`() {
        val r = row(null, "not-a-number", "7", headers = listOf("a", "b", "c"))
        r.getInt(0, default = -1) shouldBeEqualTo -1
        r.getInt(1, default = -1) shouldBeEqualTo -1
        r.getInt(2, default = -1) shouldBeEqualTo 7
        r.getInt("a", default = 99) shouldBeEqualTo 99
        r.getInt("c", default = 99) shouldBeEqualTo 7
    }

    @Test
    fun `getLong with default falls back on null and invalid`() {
        val r = row(null, "xx", "1234567890", headers = listOf("a", "b", "c"))
        r.getLong(0, default = -1L) shouldBeEqualTo -1L
        r.getLong(1, default = -1L) shouldBeEqualTo -1L
        r.getLong("c", default = 0L) shouldBeEqualTo 1_234_567_890L
    }

    @Test
    fun `getDouble with default falls back on null and invalid`() {
        val r = row(null, "NaN-ish", "2.5", headers = listOf("a", "b", "c"))
        r.getDouble(0, default = 1.0) shouldBeEqualTo 1.0
        r.getDouble(1, default = 1.0) shouldBeEqualTo 1.0
        r.getDouble("c", default = 0.0) shouldBeEqualTo 2.5
    }

    @Test
    fun `getFloat with default falls back on null and invalid`() {
        val r = row(null, "not-float", "0.5", headers = listOf("a", "b", "c"))
        r.getFloat(0, default = 1f) shouldBeEqualTo 1f
        r.getFloat(1, default = 1f) shouldBeEqualTo 1f
        r.getFloat(2, default = 0f) shouldBeEqualTo 0.5f
        r.getFloat("c", default = 9f) shouldBeEqualTo 0.5f
        r.getFloat("a", default = 9f) shouldBeEqualTo 9f
    }

    @Test
    fun `getBigDecimal with default falls back on null and invalid`() {
        val r = row(null, "not-decimal", "100.25", headers = listOf("a", "b", "c"))
        r.getBigDecimal(0, default = BigDecimal.ONE) shouldBeEqualTo BigDecimal.ONE
        r.getBigDecimal(1, default = BigDecimal.ONE) shouldBeEqualTo BigDecimal.ONE
        r.getBigDecimal(2, default = BigDecimal.ZERO).toPlainString() shouldBeEqualTo "100.25"
        r.getBigDecimal("c", default = BigDecimal.ZERO).toPlainString() shouldBeEqualTo "100.25"
        r.getBigDecimal("a", default = BigDecimal.TEN) shouldBeEqualTo BigDecimal.TEN
    }

    @Test
    fun `getBoolean with default by name`() {
        val r = row("true", null, "invalid", headers = listOf("a", "b", "c"))
        r.getBoolean("a", default = false).shouldBeTrue()
        r.getBoolean("b", default = true).shouldBeTrue()
        r.getBoolean("c", default = true).shouldBeFalse()
    }
}
