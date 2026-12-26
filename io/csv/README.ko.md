# Module bluetape4k-csv

[English](./README.md) | 한국어

## 개요

`bluetape4k-csv`는 RFC 4180을 준수하는 자체 구현 엔진을 사용하는 Kotlin 네이티브 CSV/TSV 파싱 라이브러리입니다.

CSV와 TSV 포맷의 읽기/쓰기를 위한 `RecordReader`/`RecordWriter` 인터페이스를 제공하며, Kotlin Coroutines 기반의 비동기 버전 (`SuspendRecordReader`/`SuspendRecordWriter`)도 지원합니다.

v1.5.0부터 내부 엔진이 univocity-parsers에서 자체 구현 상태 기계로 교체되었습니다. 마이그레이션 방법은 [MIGRATION.md](./MIGRATION.md)를 참조하세요.

## 아키텍처

### 클래스 구조

![CSV/TSV 클래스 구조 다이어그램](../../docs/images/readme-diagrams/io-csv-diagram-01.png)

### CSV/TSV 처리 흐름

![CSV/TSV 처리 흐름 다이어그램](../../docs/images/readme-diagrams/io-csv-diagram-02.png)

## 주요 기능

### 동기 vs 비동기 API 비교

| 기능      | 동기 (Sequence)   | 비동기 (Flow)            |
|-----------|-------------------|--------------------------|
| CSV 읽기  | `CsvRecordReader` | `SuspendCsvRecordReader` |
| CSV 쓰기  | `CsvRecordWriter` | `SuspendCsvRecordWriter` |
| TSV 읽기  | `TsvRecordReader` | `SuspendTsvRecordReader` |
| TSV 쓰기  | `TsvRecordWriter` | `SuspendTsvRecordWriter` |
| 반환 타입 | `Sequence<T>`     | `Flow<T>`                |
| 쓰기 함수 | 일반 함수         | `suspend` 함수           |

### 설정 옵션

| 설정                | CSV 기본값 | TSV 기본값 | 설명                              |
|---------------------|------------|------------|-----------------------------------|
| `delimiter`         | `,`        | `\t` 고정  | 필드 구분 문자                    |
| `quote`             | `"`        | N/A        | 인용 문자 (CSV 전용)              |
| `lineSeparator`     | `\r\n`     | `\n`       | 레코드 구분자                     |
| `trimValues`        | `false`    | `false`    | 앞뒤 공백 제거 여부 (reader 전용) |
| `emptyValueAsNull`  | `true`     | `true`     | 인용 없는 빈 필드 → `null`        |
| `maxCharsPerColumn` | 100,000    | 100,000    | 컬럼당 최대 문자 수               |
| `headerValidation` | `null` | V2: `null` | 첫 데이터 행 전에 헤더 이름 검증 |
| `strictRowWidth`    | `false`    | V2: `false` | 헤더와 데이터 행의 컬럼 수 일치 검증 (reader 전용, V1 TSV 제외) |

### null vs 빈 문자열

- `null` → 쓰기 시 인용 없는 빈 필드; `emptyValueAsNull=true`이면 읽을 때 `null`로 복원
- `""` (빈 문자열) → 쓰기 시 `""` 인용 출력; 읽을 때 `""` (빈 문자열)로 복원

### UTF-8 Writer Fast Path

`FlowCsvWriter.writeFile(..., encoding = Charsets.UTF_8, ...)`는 파일 출력 시 내부적으로 Okio `BufferedSink` fast path를 사용합니다. UTF-8이 아닌 인코딩은 기존 `Writer` fallback 경로를 유지합니다.

벤치마크 명령:

```bash
./gradlew :bluetape4k-csv:testBenchmark
```

처리량 단위는 `ops/s`이며, 높을수록 좋습니다.

| Workload |  Writer baseline |      Okio writer | Speedup |
|----------|-----------------:|-----------------:|--------:|
| small    | 11,741.418 ops/s | 16,355.656 ops/s |   1.39x |
| medium   |    676.110 ops/s |  2,068.696 ops/s |   3.06x |
| large    |     83.802 ops/s |    272.157 ops/s |   3.25x |

## 사용 예제

### CSV 읽기

```kotlin
import io.bluetape4k.csv.CsvRecordReader

val reader = CsvRecordReader()
val items: Sequence<Item> = reader.read(inputStream, Charsets.UTF_8, skipHeaders = true) { record ->
    Item(record.getString("name"), record.getIntOrNull("age") ?: 0)
}
```

### 커스텀 설정

```kotlin
import io.bluetape4k.csv.CsvSettings
import io.bluetape4k.csv.CsvRecordReader

val settings = CsvSettings(
    delimiter = ';',
    trimValues = true,
    emptyValueAsNull = false,
    maxCharsPerColumn = 500_000,
    strictRowWidth = true,
)
val reader = CsvRecordReader(settings)
```

`strictRowWidth = true`는 `skipHeaders = true`일 때 헤더와 각 데이터 행의 컬럼 수가
다르면 `ParseException`을 발생시킵니다. 오류에는 논리 데이터 레코드 번호와 기대/실제
컬럼 수가 포함됩니다. 기본값 `false`에서는 ragged CSV를 그대로 읽으며,
`maxColumns` 자원 상한과는 별개의 정책입니다.
V2 `tsvReader`는 공통 CSV lexer를 사용하므로 이 옵션을 지원하지만, V1
`TsvRecordReader`에는 적용되지 않습니다.

### 헤더 이름과 행 너비 함께 검증

열 순서는 자유이며 email은 선택 열입니다. 이름은 대소문자를 구분합니다.
allowed를 생략하면 추가 이름을 허용하며, 지정하면 필수 이름도 포함해야 합니다.
기본 정책은 null이며 중복 이름이 있으면 첫 열을 사용합니다.

```kotlin
import io.bluetape4k.csv.CsvHeaderValidation
import io.bluetape4k.csv.CsvRecordReader
import io.bluetape4k.csv.CsvSettings
import io.bluetape4k.csv.v2.csvReader

val policy = CsvHeaderValidation(
    required = setOf("id", "name"),
    allowed = setOf("id", "name", "email"),
    rejectDuplicates = true,
)
val settings = CsvSettings(headerValidation = policy, strictRowWidth = true)
val input = "name,id\nAlice,1".byteInputStream()
val row = CsvRecordReader(settings).read(input, skipHeaders = true).single()
check(row.getString("name") == "Alice")

val flowReader = csvReader {
    headerValidation = policy
    strictRowWidth = true
}
```

정책을 설정하면 `skipHeaders = false`는 `IllegalArgumentException`을 일으킵니다.
빈 입력, 필수 이름 누락, 거부한 중복, 미등록 이름은 첫 데이터 전달 전에
`ParseException`을 일으킵니다. 열 번호는 1부터 시작하며 위치가 없으면 -1입니다.
정상 헤더만 있으면 0건을 반환합니다. 동기·suspend CSV와 V2 CSV/TSV에 적용됩니다.

### CSV 쓰기

```kotlin
import io.bluetape4k.csv.CsvRecordWriter

val writer = CsvRecordWriter(outputWriter)
writer.writeHeaders("name", "age")
writer.writeRow(listOf("Alice", 20))
writer.writeRow(listOf("Bob", 30))
writer.close()
```

### TSV 읽기/쓰기

```kotlin
import io.bluetape4k.csv.TsvRecordReader
import io.bluetape4k.csv.TsvRecordWriter

// 읽기
val reader = TsvRecordReader()
val records = reader.read(inputStream)

// 쓰기
val writer = TsvRecordWriter(outputWriter)
writer.writeHeaders("name", "age")
writer.writeRow(listOf("Alice", 20))
writer.close()
```

### File/InputStream 확장 함수

```kotlin
import io.bluetape4k.csv.readAsCsvRecords
import io.bluetape4k.csv.readAsTsvRecords
import io.bluetape4k.csv.writeCsvRecords
import io.bluetape4k.csv.writeTsvRecords

// File에서 직접 읽기
val csvRecords = File("data.csv").readAsCsvRecords()
val tsvRecords = File("data.tsv").readAsTsvRecords()

// File에서 transform으로 읽기
val items = File("data.csv").readAsCsvRecords(skipHeader = true) { record ->
    Item(record.getString("name"), record.getIntOrNull("age") ?: 0)
}

// File에 직접 쓰기
File("output.csv").writeCsvRecords(
    headers = listOf("name", "age"),
    rows = listOf(listOf("Alice", 20), listOf("Bob", 30))
)

// File에 엔티티를 변환하여 쓰기
File("output.csv").writeCsvRecords(
    headers = listOf("name", "age"),
    entities = people,
) { person -> listOf(person.name, person.age) }
```

### Coroutines 비동기 읽기

```kotlin
import io.bluetape4k.csv.coroutines.SuspendCsvRecordReader

val reader = SuspendCsvRecordReader()
val items: Flow<Item> = reader.read(inputStream, Charsets.UTF_8, skipHeaders = true) { record ->
    Item(record.getString("name"), record.getIntOrNull("age") ?: 0)
}

items.collect { item -> println(item) }
```

### Coroutines 비동기 쓰기

```kotlin
import io.bluetape4k.csv.coroutines.SuspendCsvRecordWriter

val writer = SuspendCsvRecordWriter(outputWriter)
writer.writeHeaders("name", "age")
writer.writeRow(listOf("Alice", 20))

// Flow를 통한 대량 쓰기
val dataFlow: Flow<List<Any>> = flowOf(listOf("Bob", 30), listOf("Charlie", 25))
writer.writeAll(dataFlow)
writer.close()
```

## V2 API (Flow 기반 DSL)

v1.5.0부터 `io.bluetape4k.csv.v2` 패키지에 상위 수준 V2 API가 제공됩니다.

### V1 vs V2 비교

| 기능          | V1 (Sequence/suspend)                    | V2 (Flow DSL)                                           |
|---------------|------------------------------------------|---------------------------------------------------------|
| 리더 타입     | `CsvRecordReader`                        | `FlowCsvReader` (DSL)                                   |
| 라이터 타입   | `CsvRecordWriter`                        | `FlowCsvWriter` (DSL)                                   |
| 레코드 타입   | `Record` (인터페이스)                    | `CsvRow` (data class)                                   |
| 설정          | `CsvSettings` (data class)               | `CsvReaderConfig` / `CsvWriterConfig` (mutable builder) |
| 취소 협력     | `ensureActive()`와 interruptible 행 쓰기 | `channelFlow + ensureActive()`                          |
| quoteAll 지원 | 없음                                     | `CsvWriterConfig.quoteAll = true`                       |

### V2 읽기

```kotlin
import io.bluetape4k.csv.v2.csvReader
import io.bluetape4k.csv.v2.tsvReader

// CSV
val reader = csvReader {
    trimValues = true
    emptyValueAsNull = false
}
reader.read(inputStream, skipHeaders = true).collect { row ->
    val name = row.getString("name")
    val age = row.getInt("age")
}

// TSV (delimiter는 항상 '\t'로 강제)
tsvReader().read(inputStream, skipHeaders = true).collect { row -> ... }

// 대용량 파일 스트리밍
reader.readFile(Path.of("data.csv"), skipHeaders = true).collect { row -> ... }
```

### V2 쓰기

```kotlin
import io.bluetape4k.csv.v2.csvWriter
import io.bluetape4k.csv.v2.tsvWriter

// 모든 필드 인용 출력
val writer = csvWriter(outputWriter) { quoteAll = true }
writer.writeHeaders(listOf("name", "age"))
writer.writeRow(listOf("Alice", 30))
writer.writeAll(dataFlow)
writer.close()

// TSV
tsvWriter(outputWriter).use { w ->
    w.writeRow(listOf("a", "b", "c"))
}
```

### V1 ↔ V2 변환

```kotlin
import io.bluetape4k.csv.v2.toCsvRow

// V1 Record → V2 CsvRow (public)
val csvRow: CsvRow = record.toCsvRow()
val name = csvRow.getString("name")
val age = csvRow.getInt("age", default = 0)
```

## 모듈 구조

```
io.bluetape4k.csv
├── CsvSettings.kt                    # CSV 파서/라이터 설정
├── TsvSettings.kt                    # TSV 파서/라이터 설정
├── CvsParserDefaults.kt              # 공통 상수 (MAX_CHARS_PER_COLUMN)
├── Record.kt                         # 공개 레코드 인터페이스
├── RecordReader.kt                   # 읽기 인터페이스 (Sequence 기반)
├── RecordWriter.kt                   # 쓰기 인터페이스
├── CsvRecordReader.kt                # CSV 읽기 구현체
├── CsvRecordWriter.kt                # CSV 쓰기 구현체
├── TsvRecordReader.kt                # TSV 읽기 구현체
├── TsvRecordWriter.kt                # TSV 쓰기 구현체
├── RecordReaderSupport.kt            # File/InputStream 읽기 확장 함수
├── RecordWriterSupport.kt            # File 쓰기 확장 함수
├── internal/                         # 내부 엔진 (공개 API 아님)
│   ├── CsvLexer.kt                   # RFC 4180 CSV 상태 기계 렉서
│   ├── TsvLexer.kt                   # TSV 상태 기계 렉서 (백슬래시 이스케이프)
│   ├── DelimitedWriter.kt            # 핵심 구분자 필드 라이터
│   ├── CsvLineWriter.kt              # CSV 전용 라이터
│   ├── TsvLineWriter.kt              # TSV 전용 라이터
│   ├── ArrayRecord.kt                # Record 구현체
│   └── RecordFactory.kt              # Record 생성 헬퍼
├── coroutines/                       # Coroutines 비동기 지원
│   ├── SuspendRecordReader.kt        # 비동기 읽기 인터페이스 (Flow 기반)
│   ├── SuspendRecordWriter.kt        # 비동기 쓰기 인터페이스
│   ├── SuspendCsvRecordReader.kt     # 비동기 CSV 읽기 (channelFlow + ensureActive)
│   ├── SuspendCsvRecordWriter.kt     # 비동기 CSV 쓰기 (Mutex 동시성 보호)
│   ├── SuspendTsvRecordReader.kt     # 비동기 TSV 읽기 (channelFlow + ensureActive)
│   ├── SuspendTsvRecordWriter.kt     # 비동기 TSV 쓰기 (Mutex 동시성 보호)
│   └── SuspendRecordReaderSupport.kt # 비동기 File/InputStream 확장 함수
└── v2/                               # V2 Flow 기반 DSL API
    ├── CsvRow.kt                     # 불변 data class 행 (Serializable)
    ├── CsvReaderConfig.kt            # csvReader/tsvReader 용 mutable builder
    ├── CsvWriterConfig.kt            # csvWriter/tsvWriter 용 mutable builder
    ├── FlowCsvReader.kt              # Flow 반환 리더 인터페이스 + 팩토리
    ├── FlowCsvReaderImpl.kt          # channelFlow + ensureActive + flowOn(IO)
    ├── FlowCsvWriter.kt              # Closeable 라이터 인터페이스 + 팩토리
    ├── FlowCsvWriterImpl.kt          # Mutex 동시성 보호 + close() 시 flush
    └── CsvExtensions.kt              # Record ↔ CsvRow 변환
```

## 의존성

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-csv:${bluetape4kVersion}")

    // Coroutines 비동기 API 사용 시
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
}
```

## v1.4.x에서 마이그레이션

univocity-parsers 타입을 직접 사용했다면 [MIGRATION.md](./MIGRATION.md)를 참조하세요.

## 참고

- [CSV (RFC 4180)](https://datatracker.ietf.org/doc/html/rfc4180)
