package io.bluetape4k.junit5.random.benchmark

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldContain
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.platform.launcher.core.LauncherFactory

class BenchmarkExecutionTest {

    private val launcher = LauncherFactory.create()

    @Test
    fun `일반 시나리오는 한 번 필드 갱신은 두 번 성공해야 한다`() {
        listOf(
            StringParameterFixture::class.java,
            RecordParameterFixture::class.java,
            List2ParameterFixture::class.java,
            List10ParameterFixture::class.java,
            PerMethodFixture::class.java,
            PerClassFixture::class.java,
        ).forEach { launcher.executeFixture(it) shouldBeEqualTo 1L }
        launcher.executeFixture(PerClassFieldFixture::class.java, 2) shouldBeEqualTo 2L
    }

    @Test
    fun `발견된 테스트가 없으면 거부한다`() {
        verifyRejected(EmptyFixture::class.java, "found=0")
    }

    @Test
    fun `비활성화된 테스트는 건너뜀으로 진단한다`() {
        verifyRejected(DisabledFixture::class.java, "skipped=1")
    }

    @Test
    fun `가정이 충족되지 않으면 중단으로 진단한다`() {
        verifyRejected(AbortedFixture::class.java, "aborted=1")
    }

    @Test
    fun `실패 건수를 표시한다`() {
        verifyRejected(FailingFixture::class.java, "failed=1")
    }

    @Test
    fun `모두 성공해도 실행 횟수가 다르면 거부한다`() {
        verifyRejected(PerClassFieldFixture::class.java, "succeeded=2")
    }

    private fun verifyRejected(type: Class<*>, detail: String) {
        val failure = assertFailsWith<IllegalStateException> { launcher.executeFixture(type) }
        failure.message shouldContain type.name
        failure.message shouldContain detail
    }

    class EmptyFixture

    class DisabledFixture {
        @Disabled
        @Test
        fun disabled() = Unit
    }

    class AbortedFixture {
        @Test
        fun aborted() = assumeTrue(false)
    }

    class FailingFixture {
        @Test
        fun failing() {
            error("fixture failure")
        }
    }
}
