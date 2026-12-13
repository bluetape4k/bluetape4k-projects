# CSV 헤더 행 폭 선택 검증 계획

- 상태: PR 준비 완료
- 관련 이슈: [#1951](https://github.com/bluetape4k/bluetape4k-projects/issues/1951)
- 대상 모듈: `io/csv`

## 목표

헤더를 사용해 고정 스키마를 읽는 CSV 소비자가 짧거나 긴 데이터 행을 조용히
받지 않도록 opt-in `strictRowWidth` 정책을 제공한다. 기본값은 `false`로
유지해 ragged CSV를 허용하는 기존 소비자를 깨뜨리지 않는다.

## 구현 경계

- `CsvSettings`와 V2 `CsvReaderConfig`에 동일한 `strictRowWidth` 옵션을 둔다.
- `CsvLexer`와 UTF-8 `OkioCsvLexer`가 헤더 이후 완성한 논리 레코드의 필드 수를
  비교한다. 따라서 동기, suspend, Flow reader가 같은 검사를 사용한다.
- 검사는 `maxColumns` 상한과 분리하고, `ParseException`에 데이터 레코드 번호와
  기대/실제 컬럼 수를 기록한다.
- `skipHeaders = false`이거나 옵션이 꺼져 있으면 기존 동작을 유지한다.
- V2 `tsvReader`는 공통 CSV lexer 경로에서 옵션을 사용할 수 있지만, V1
  `TsvRecordReader`/`TsvSettings`는 이번 CSV 이슈의 범위 밖으로 유지한다.

## 검증 항목

- 짧은 행과 긴 행을 거부한다.
- 인용된 trailing empty field를 정상적인 컬럼으로 센다.
- 여러 물리 줄을 사용하는 quoted record를 하나의 논리 레코드로 세고 번호를
  유지한다.
- 동기(Reader/Okio fast path), suspend, Flow 경로를 각각 검증한다.
- 기존 lenient 기본값과 `maxColumns` 오류를 회귀 검증한다.

## 위험과 후속 검토

새 옵션은 `CsvSettings`의 reader 전용 설정이며 공개 data-class 생성자에 trailing
인자를 추가한다. 전체 인자를 직접 호출하는 Java 소비자는 재컴파일이 필요하므로
CHANGELOG에 기록한다. 원격 CI와 exact-head 병합 검토는 PR 생성 후 수행한다.
