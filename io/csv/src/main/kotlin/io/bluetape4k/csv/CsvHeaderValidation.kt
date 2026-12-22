package io.bluetape4k.csv

import io.bluetape4k.csv.internal.HeaderIndex
import io.bluetape4k.csv.internal.ParseException
import java.io.Serializable

/**
 * 첫 데이터 행을 읽기 전에 CSV 헤더 이름을 대소문자를 구분해 검사합니다.
 * 설정한 집합은 생성 시 복사합니다. 읽을 때는 `skipHeaders = true`가 필요합니다.
 *
 * @param required 순서와 무관하게 반드시 있어야 하는 이름
 * @param allowed 필수 이름을 포함한 전체 허용 목록. null이면 제한하지 않습니다.
 * @param rejectDuplicates 같은 이름이 두 번 이상 등장하면 거부합니다.
 * @throws IllegalArgumentException 허용 목록에 필수 이름이 빠진 경우
 */
class CsvHeaderValidation(
    required: Set<String> = emptySet(),
    allowed: Set<String>? = null,
    private val rejectDuplicates: Boolean = false,
): Serializable {

    private val required = required.toSet()
    private val allowed = allowed?.toSet()

    init {
        require(this.allowed == null || this.allowed.containsAll(this.required)) {
            "허용 헤더 목록에 필수 헤더가 모두 포함되어야 합니다"
        }
    }

    /** 이미 구성한 첫 열 인덱스를 사용해 중복과 누락을 확인합니다. */
    internal fun validate(skipHeaders: Boolean, headers: Array<String>?, index: HeaderIndex?) {
        require(skipHeaders) { "헤더 검증에는 skipHeaders=true가 필요합니다" }
        if (headers == null || index == null) {
            throw ParseException("CSV 헤더가 없습니다", rowNumber = 1, columnNumber = -1)
        }
        headers.forEachIndexed { field, name ->
            if (rejectDuplicates && index.indexOf(name) != field) {
                invalid("중복", name, field)
            }
            if (allowed != null && name !in allowed) {
                invalid("미등록", name, field)
            }
        }
        required.firstOrNull { index.indexOf(it) == null }?.let { invalid("필수 이름 누락", it) }
    }

    private fun invalid(reason: String, name: String, field: Int = -1): Nothing {
        val display = name.take(80).replace(unsafeCharacters, "?")
        throw ParseException(
            message = "CSV 헤더 $reason '$display'",
            rowNumber = 1,
            columnNumber = if (field < 0) -1 else field + 1,
            fieldIndex = field,
        )
    }

    private companion object {
        private const val serialVersionUID = 1L
        private val unsafeCharacters = Regex("""[\p{Cc}\p{Cf}\p{Zl}\p{Zp}\p{Cs}]""")
    }
}
