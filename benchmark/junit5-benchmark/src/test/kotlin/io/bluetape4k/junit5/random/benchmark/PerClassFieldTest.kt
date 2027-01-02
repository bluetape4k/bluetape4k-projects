package io.bluetape4k.junit5.random.benchmark

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.junit5.random.RandomValue
import org.junit.jupiter.api.Test
import org.junit.platform.engine.discovery.DiscoverySelectors.selectClass
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
import org.junit.platform.launcher.core.LauncherFactory
import org.junit.platform.launcher.listeners.SummaryGeneratingListener
import java.lang.reflect.Modifier

class PerClassFieldTest {

    @Test
    fun `필드 갱신 대상에는 인스턴스 RandomValue 필드가 하나 있다`() {
        val fields = PerClassFieldFixture::class.java.declaredFields.filter {
            it.isAnnotationPresent(RandomValue::class.java)
        }
        fields shouldHaveSize 1
        Modifier.isStatic(fields.single().modifiers).shouldBeFalse()
    }

    @Test
    fun `고정 seed로 같은 인스턴스에서 두 번 주입하고 원래 필드를 복원한다`() {
        val listener = SummaryGeneratingListener()
        val request = LauncherDiscoveryRequestBuilder.request()
            .selectors(selectClass(PerClassFieldFixture::class.java))
            .build()
        LauncherFactory.create().execute(request, listener)

        listener.summary.totalFailureCount shouldBeEqualTo 0L
        listener.summary.testsSucceededCount shouldBeEqualTo 2L
    }
}
