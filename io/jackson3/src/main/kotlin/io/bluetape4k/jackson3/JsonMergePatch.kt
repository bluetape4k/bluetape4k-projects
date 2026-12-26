package io.bluetape4k.jackson3

import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.JsonNodeFactory
import tools.jackson.databind.node.ObjectNode

/**
 * [RFC 7396](https://www.rfc-editor.org/rfc/rfc7396.html)에 따라 [patch]를 적용한 새 JSON 트리를 반환합니다.
 *
 * 객체에서 생략한 필드는 유지하고 값이 JSON null인 필드는 삭제합니다.
 * 대상이 객체가 아니면 빈 객체에 객체 패치를 적용합니다.
 * 배열, 스칼라, 루트의 JSON null은 대상 전체를 교체합니다.
 * 결과의 객체나 배열을 수정해도 두 입력은 바뀌지 않습니다.
 *
 * ```kotlin
 * val mapper = Jackson.defaultJsonMapper
 * val profile = mapper.readTree("""{"name":"Kim","phone":"123"}""")
 * val patch = mapper.readTree("""{"phone":null}""")
 * val updated = profile.applyMergePatch(patch)
 * check(updated == mapper.readTree("""{"name":"Kim"}"""))
 * ```
 */
fun JsonNode.applyMergePatch(patch: JsonNode): JsonNode {
    if (patch !is ObjectNode) return patch.deepCopy()

    val result = (this as? ObjectNode)?.deepCopy() ?: JsonNodeFactory.instance.objectNode()
    result.mergeObjectPatch(patch)
    return result
}

private fun ObjectNode.mergeObjectPatch(patch: ObjectNode) {
    for ((name, value) in patch.properties()) {
        when {
            value.isNull -> remove(name)
            value is ObjectNode -> {
                val child = get(name) as? ObjectNode ?: putObject(name)
                child.mergeObjectPatch(value)
            }
            else -> set(name, value.deepCopy())
        }
    }
}
