package io.bluetape4k.csv

import io.bluetape4k.logging.KLogging
import io.bluetape4k.support.requireEquals
import io.bluetape4k.support.requireNotEmpty
import io.bluetape4k.support.requirePositiveNumber
import java.io.Serializable

/**
 * 자체 구현 CSV 파서/라이터 설정 데이터 클래스입니다.
 *
 * 내부 [CsvLexer] 및 [DelimitedWriter]에 전달되는 불변 설정입니다.
 *
 * ## 빈 값(null) 처리 정책
 * - [emptyValueAsNull]`=true`: 인용 없는 빈 필드(`,,`) → `null` 로 변환합니다.
 * - [emptyQuotedAsNull]`=false`(기본): 인용 빈 필드(`""`) → `""` 빈 문자열로 보존합니다.
 * - [emptyQuotedAsNull]`=true`: 인용 빈 필드(`""`) → `null` 로 추가 변환합니다.
 * - Writer: `null` → 인용 없는 빈 필드 출력, `""` → `""` 인용 출력.
 *
 * ## 기본 사용 예
 * ```kotlin
 * val settings = CsvSettings()
 * // settings.delimiter == ','
 * // settings.lineSeparator == "\r\n"  (RFC 4180 표준)
 *
 * val tabSettings = CsvSettings.DEFAULT_TSV_READER
 * // tabSettings.delimiter == '\t'
 * ```
 *
 * @param delimiter 필드 구분 문자. 기본값은 쉼표(`,`).
 * @param quote 필드를 감싸는 인용 문자. 기본값은 큰따옴표(`"`).
 * @param quoteEscape 인용 문자 이스케이프 방식. V1은 RFC 4180 doubled-quote만 지원하므로 [quote]와 동일해야 합니다.
 * @param lineSeparator 레코드 구분자. RFC 4180 표준에 따라 기본값은 `"\r\n"`.
 * @param trimValues `true`이면 각 필드의 앞뒤 공백을 제거합니다. **reader 전용**; writer에서는 무시됩니다.
 * @param skipEmptyLines `true`이면 빈 줄을 건너뜁니다.
 * @param emptyValueAsNull `true`이면 인용 없는 빈 필드(`,,`)를 `null`로 변환합니다.
 * @param emptyQuotedAsNull `true`이면 인용 빈 필드(`""`)도 `null`로 변환합니다. 기본값은 `false`.
 * @param detectBom `true`이면 입력 스트림 앞의 BOM(Byte Order Mark)을 자동으로 감지·제거합니다.
 * @param maxCharsPerColumn 컬럼 하나에 허용되는 최대 문자 수. 기본값은 [MAX_CHARS_PER_COLUMN].
 * @param maxColumns 레코드당 최대 컬럼 수. 기본값은 512.
 * @param bufferSize 내부 읽기 버퍼 크기(바이트). 기본값은 8192.
 * @param headerValidation 헤더 이름 검사 정책입니다. null이면 검사하지 않습니다.
 * @param strictRowWidth `true`이면 헤더를 읽은 뒤 각 데이터 레코드의 컬럼 수가 헤더와 같은지 검증합니다. 기본값은 `false`.
 */
data class CsvSettings(
    /** 필드 구분 문자. 기본값: 쉼표(`,`). */
    val delimiter: Char = ',',
    /** 필드를 감싸는 인용 문자. 기본값: 큰따옴표(`"`). */
    val quote: Char = '"',
    /**
     * 인용 문자 이스케이프 방식.
     * V1은 RFC 4180 doubled-quote 이스케이프만 지원하므로 [quote]와 동일해야 합니다.
     * 임의 이스케이프 문자 지원은 V2 이후 예정입니다.
     */
    val quoteEscape: Char = '"',
    /** 레코드 구분자. RFC 4180 표준: `"\r\n"`. */
    val lineSeparator: String = "\r\n",
    /**
     * 각 필드의 앞뒤 공백 제거 여부.
     * **reader 전용** — writer에서는 무시됩니다.
     */
    val trimValues: Boolean = false,
    /** `true`이면 빈 줄을 건너뜁니다. */
    val skipEmptyLines: Boolean = true,
    /**
     * 인용 없는 빈 필드(`,,`)를 `null`로 변환할지 여부.
     * `true`이면 `null`, `false`이면 빈 문자열(`""`)로 처리합니다.
     */
    val emptyValueAsNull: Boolean = true,
    /**
     * 인용 빈 필드(`""`)를 `null`로 변환할지 여부.
     * `true`이면 추가로 `null`로 변환합니다. 기본값은 `false`(빈 문자열 보존).
     */
    val emptyQuotedAsNull: Boolean = false,
    /** `true`이면 입력 스트림 앞의 BOM을 자동으로 감지·제거합니다. */
    val detectBom: Boolean = true,
    /** 컬럼 하나에 허용되는 최대 문자 수. 기본값: [MAX_CHARS_PER_COLUMN]. */
    val maxCharsPerColumn: Int = MAX_CHARS_PER_COLUMN,
    /** 레코드당 최대 컬럼 수. 기본값: 512. */
    val maxColumns: Int = 512,
    /** 내부 읽기 버퍼 크기(바이트). 기본값: 8192. */
    val bufferSize: Int = 8192,
    /** 헤더와 데이터 레코드의 컬럼 수 일치 여부를 검증할지 여부. reader 전용이며 기본값은 `false`. */
    val strictRowWidth: Boolean = false,
    /** 헤더 이름 검사 정책. 설정하면 skipHeaders=true가 필요합니다. */
    val headerValidation: CsvHeaderValidation? = null,
): Serializable {

    /** 기존에 컴파일된 Kotlin 호출의 기본 인자 마스크를 유지합니다. */
    constructor(
        delimiter: Char = ',',
        quote: Char = '"',
        quoteEscape: Char = '"',
        lineSeparator: String = "\r\n",
        trimValues: Boolean = false,
        skipEmptyLines: Boolean = true,
        emptyValueAsNull: Boolean = true,
        emptyQuotedAsNull: Boolean = false,
        detectBom: Boolean = true,
        maxCharsPerColumn: Int = MAX_CHARS_PER_COLUMN,
        maxColumns: Int = 512,
        bufferSize: Int = 8192,
        strictRowWidth: Boolean = false,
    ): this(
        delimiter, quote, quoteEscape, lineSeparator, trimValues, skipEmptyLines,
        emptyValueAsNull, emptyQuotedAsNull, detectBom, maxCharsPerColumn,
        maxColumns, bufferSize, strictRowWidth, null,
    )

    /** 기존 바이너리가 설정을 복사해도 새 정책을 유지합니다. */
    fun copy(
        delimiter: Char = this.delimiter,
        quote: Char = this.quote,
        quoteEscape: Char = this.quoteEscape,
        lineSeparator: String = this.lineSeparator,
        trimValues: Boolean = this.trimValues,
        skipEmptyLines: Boolean = this.skipEmptyLines,
        emptyValueAsNull: Boolean = this.emptyValueAsNull,
        emptyQuotedAsNull: Boolean = this.emptyQuotedAsNull,
        detectBom: Boolean = this.detectBom,
        maxCharsPerColumn: Int = this.maxCharsPerColumn,
        maxColumns: Int = this.maxColumns,
        bufferSize: Int = this.bufferSize,
        strictRowWidth: Boolean = this.strictRowWidth,
    ): CsvSettings = CsvSettings(
        delimiter, quote, quoteEscape, lineSeparator, trimValues, skipEmptyLines,
        emptyValueAsNull, emptyQuotedAsNull, detectBom, maxCharsPerColumn,
        maxColumns, bufferSize, strictRowWidth, headerValidation,
    )

    companion object: KLogging() {
        private const val serialVersionUID = 1L

        /** 기본 CSV 설정 (delimiter=`,`, quote=`"`, lineSeparator=`"\r\n"`). */
        @JvmField
        val DEFAULT = CsvSettings()
    }

    init {
        require(delimiter != quote) {
            "delimiter($delimiter)와 quote($quote)는 달라야 합니다"
        }
        quoteEscape.requireEquals(quote) {
            "V1은 RFC 4180 doubled-quote 이스케이프만 지원합니다. " +
                    "quoteEscape는 quote와 동일해야 합니다. " +
                    "임의 이스케이프 문자는 V2 이후 지원 예정입니다"
        }
        maxCharsPerColumn.requirePositiveNumber { "maxCharsPerColumn($maxCharsPerColumn)은 양수여야 합니다" }
        maxColumns.requirePositiveNumber { "maxColumns($maxColumns)은 양수여야 합니다" }
        bufferSize.requirePositiveNumber { "bufferSize($bufferSize)은 양수여야 합니다" }
        lineSeparator.requireNotEmpty { "lineSeparator는 비어 있을 수 없습니다" }
    }
}
