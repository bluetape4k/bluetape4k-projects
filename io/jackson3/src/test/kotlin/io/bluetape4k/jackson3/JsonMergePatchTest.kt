package io.bluetape4k.jackson3

import io.bluetape4k.assertions.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tools.jackson.databind.node.ObjectNode

class JsonMergePatchTest {

    private val mapper = Jackson.defaultJsonMapper

    // https://www.rfc-editor.org/rfc/rfc7396.html#appendix-A
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "{\"a\":\"b\"} | {\"a\":\"c\"} | {\"a\":\"c\"}",
            "{\"a\":\"b\"} | {\"b\":\"c\"} | {\"a\":\"b\",\"b\":\"c\"}",
            "{\"a\":\"b\"} | {\"a\":null} | {}",
            "{\"a\":\"b\",\"b\":\"c\"} | {\"a\":null} | {\"b\":\"c\"}",
            "{\"a\":[\"b\"]} | {\"a\":\"c\"} | {\"a\":\"c\"}",
            "{\"a\":\"c\"} | {\"a\":[\"b\"]} | {\"a\":[\"b\"]}",
            "{\"a\":{\"b\":\"c\"}} | {\"a\":{\"b\":\"d\",\"c\":null}} | {\"a\":{\"b\":\"d\"}}",
            "{\"a\":[{\"b\":\"c\"}]} | {\"a\":[1]} | {\"a\":[1]}",
            "[\"a\",\"b\"] | [\"c\",\"d\"] | [\"c\",\"d\"]",
            "{\"a\":\"b\"} | [\"c\"] | [\"c\"]",
            "{\"a\":\"foo\"} | null | null",
            "{\"a\":\"foo\"} | \"bar\" | \"bar\"",
            "{\"e\":null} | {\"a\":1} | {\"e\":null,\"a\":1}",
            "[1,2] | {\"a\":\"b\",\"c\":null} | {\"a\":\"b\"}",
            "{} | {\"a\":{\"bb\":{\"ccc\":null}}} | {\"a\":{\"bb\":{}}}",
        ],
    )
    fun `RFC 7396 부록 A의 병합 결과와 일치한다`(target: String, patch: String, expected: String) {
        val original = mapper.readTree(target)
        val changes = mapper.readTree(patch)

        original.applyMergePatch(changes) shouldBeEqualTo mapper.readTree(expected)
        original shouldBeEqualTo mapper.readTree(target)
        changes shouldBeEqualTo mapper.readTree(patch)
    }

    @Test
    fun `결과에서 기존 필드와 패치의 중첩 객체를 수정해도 두 입력은 보존된다`() {
        val target = """{"profile":{"name":"Kim","settings":{"dark":true},"old":1}}"""
        val patch = """{"profile":{"old":null,"tags":[{"id":1}],"address":{"city":"Seoul"}}}"""
        val original = mapper.readTree(target)
        val changes = mapper.readTree(patch)

        val result = original.applyMergePatch(changes)
        result shouldBeEqualTo mapper.readTree(
            """{"profile":{"name":"Kim","settings":{"dark":true},"tags":[{"id":1}],"address":{"city":"Seoul"}}}"""
        )
        (result.at("/profile/settings") as ObjectNode).put("dark", false)
        (result.at("/profile/tags/0") as ObjectNode).put("id", 2)
        (result.at("/profile/address") as ObjectNode).put("city", "Busan")

        original shouldBeEqualTo mapper.readTree(target)
        changes shouldBeEqualTo mapper.readTree(patch)
    }

    @Test
    fun `루트를 대체한 배열 안의 객체도 패치와 공유하지 않는다`() {
        val patch = mapper.readTree("""[{"name":null}]""")
        val result = mapper.readTree("null").applyMergePatch(patch)
        (result.at("/0") as ObjectNode).put("name", "Kim")
        patch shouldBeEqualTo mapper.readTree("""[{"name":null}]""")
    }
}
