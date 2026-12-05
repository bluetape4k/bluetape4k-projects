package io.bluetape4k.codec

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.junit5.concurrency.MultithreadingTester
import io.bluetape4k.junit5.concurrency.StructuredTaskScopeTester
import io.bluetape4k.junit5.coroutines.SuspendedJobTester
import io.bluetape4k.junit5.coroutines.runSuspendDefault
import io.bluetape4k.junit5.faker.Fakers
import io.bluetape4k.junit5.random.RandomizedTest
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.utils.Runtimex
import net.datafaker.Faker
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledForJreRange
import org.junit.jupiter.api.condition.JRE
import java.util.*

@RandomizedTest
class Base58Test {

    companion object: KLogging() {
        private const val REPEAT_SIZE = 10
        private val faker = Fakers.faker
        private val fakerKr = Faker(Locale.KOREAN)
    }

    @RepeatedTest(REPEAT_SIZE)
    fun `Base58 랜덤 문자열을 생성하면 고유한 문자열을 생성한다`() {
        val size = 1000
        val strs = List(size) { Base58.randomString(12) }
        strs.distinct() shouldHaveSize size
    }

    @RepeatedTest(REPEAT_SIZE)
    fun `짧은 문자열을 Base58로 인코딩 후 디코딩하면 원래 값과 같아야 한다`() {
        val expected: String = faker.lorem().sentence()

        val encoded: String = Base58.encode(expected)
        val decoded: String = Base58.decodeAsString(encoded)

        log.debug { "encoded:$encoded, decoded:$decoded" }
        decoded shouldBeEqualTo expected
    }

    @RepeatedTest(REPEAT_SIZE)
    fun `긴 문자열을 Base58로 인코딩, 디코딩하면 원본과 같다`() {
        val expected = faker.lorem().paragraph()

        val encoded = Base58.encode(expected)
        val decoded = Base58.decodeAsString(encoded)

        log.debug { "encoded:$encoded, decoded:$decoded" }
        decoded shouldBeEqualTo expected
    }


    @RepeatedTest(REPEAT_SIZE)
    fun `한국어 짧은 문장을 Base58로 인코딩, 디코딩하면 원본과 같다`() {
        val expected = fakerKr.lorem().sentence()

        val encoded = Base58.encode(expected)
        val decoded = Base58.decodeAsString(encoded)

        log.debug { "encoded:$encoded, decoded:$decoded" }
        decoded shouldBeEqualTo expected
    }

    @RepeatedTest(REPEAT_SIZE)
    fun `한국어를 긴 문장을 Base58로 인코딩, 디코딩하면 원본과 같다`() {
        val expected = fakerKr.lorem().paragraph()

        val encoded = Base58.encode(expected)
        val decoded = Base58.decodeAsString(encoded)

        log.debug { "encoded:$encoded, decoded:$decoded" }
        decoded shouldBeEqualTo expected
    }

    @RepeatedTest(REPEAT_SIZE)
    fun `UUID 를 Base58로 인코딩, 디코딩하면 원본과 같다`() {
        val uuid = UUID.randomUUID()
        val encoded = Base58.encode(uuid.toString())
        val decoded = Base58.decodeAsString(encoded)
        UUID.fromString(decoded) shouldBeEqualTo uuid
    }

    @Test
    fun `잘못된 Base58 문자열은 예외를 던진다`() {
        assertFailsWith<IllegalArgumentException> {
            Base58.decode("0OIl")
        }
    }

    @Test
    fun `빈 문자열은 Base58 디코딩 시 예외를 던진다`() {
        assertFailsWith<IllegalArgumentException> {
            Base58.decode("")
        }

        assertFailsWith<IllegalArgumentException> {
            Base58.decode(" \t ")
        }
    }

    @Test
    fun `Base58 알파벳은 공개 mutable 상태로 노출하지 않는다`() {
        Base58::class.java.methods.any { it.name == "getALPHABET" }.shouldBeFalse()
    }

    @Test
    fun `멀티 스레드 환경에서 Base58 인코딩, 디코딩하기`() {
        MultithreadingTester()
            .workers(Runtimex.availableProcessors * 2)
            .rounds(4)
            .add {
                val expected = fakerKr.lorem().paragraph()
                val encoded = Base58.encode(expected)
                val decoded = Base58.decodeAsString(encoded)
                decoded shouldBeEqualTo expected
            }
            .run()
    }

    @EnabledForJreRange(min = JRE.JAVA_21)
    @Test
    fun `Virtual Threads 환경에서 Base58 인코딩, 디코딩하기`() {
        StructuredTaskScopeTester()
            .rounds(8 * Runtimex.availableProcessors)
            .add {
                val expected = fakerKr.lorem().paragraph()
                val encoded = Base58.encode(expected)
                val decoded = Base58.decodeAsString(encoded)
                decoded shouldBeEqualTo expected
            }
            .run()
    }

    @Test
    fun `코루틴 환경에서 Base58 인코딩, 디코딩하기`() = runSuspendDefault {
        SuspendedJobTester()
            .workers(Runtimex.availableProcessors * 2)
            .rounds(8 * Runtimex.availableProcessors)
            .add {
                val expected = fakerKr.lorem().paragraph()
                val encoded = Base58.encode(expected)
                val decoded = Base58.decodeAsString(encoded)
                decoded shouldBeEqualTo expected
            }
            .run()
    }
}
