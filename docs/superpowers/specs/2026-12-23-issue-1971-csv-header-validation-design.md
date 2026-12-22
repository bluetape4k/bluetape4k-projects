# CSV 헤더를 데이터 처리 전에 검증하기

[이슈 #1971](https://github.com/bluetape4k/bluetape4k-projects/issues/1971)에서 다루는 고객 파일은 열 수가 맞아도 email 대신 name이 반복될 수 있다. 기존 strictRowWidth는 너비만 검사하며 HeaderIndex는 첫 열을 선택한다.

## 계약

CsvSettings와 V2 CsvReaderConfig의 headerValidation 기본값은 null이다. CsvHeaderValidation은 required와 allowed 이름 집합, rejectDuplicates 플래그를 받는다. required는 기본 공집합이고 allowed가 null이면 제한하지 않는다. 명시한 허용 목록에는 필수 이름도 포함해야 한다. 위반하면 정책 생성 시 IllegalArgumentException이 발생한다. 중복 거부 기본값은 false다. 설정 시 이름을 복사한다.

검증을 켜고 skipHeaders=false로 읽으면 IllegalArgumentException이 발생한다. 이후 규칙은 검증을 켜고 skipHeaders=true인 경우에만 적용한다. 빈 줄만 있거나 헤더가 없으면 ParseException이 발생한다. 헤더만 있는 정상 파일은 데이터 0건으로 끝난다. 두 파서는 첫 데이터 행을 파싱하기 전에 한 번만 검사한다. 파서가 처리한 이름을 대소문자 구분해 비교하며 순서와 선택 열은 자유다. 왼쪽부터 중복과 미등록 이름을 확인한 뒤 누락을 확인한다. ParseException에는 종류와 이름, 알 수 있는 경우 1부터 시작하는 열 번호를 담는다. 위치가 없으면 -1이다. 진단은 이름의 앞 80자까지 표시하고 ISO 제어 문자를 ?로 바꾸며 데이터 값은 출력하지 않는다.

## 경계와 검증

첫 데이터 행에서 검사하면 헤더만 있는 입력을 놓친다. 각 리더에 검사를 복제하면 Okio와 Reader 경로가 달라질 수 있어 공통 검증을 사용한다. 리소스가 use 범위에 있을 때 검증해 오류 시 입력을 닫는다. V1 TSV와 쓰기 경로는 변경하지 않는다. V2 TSV는 공통 파서를 따른다.

기존 생성자와 copy의 JVM 호출을 보존한다. 별도 마이그레이션은 없다. 동기·suspend·Flow에서 잘못된 헤더의 전달 건수가 0이고 기존 중복 처리와 strictRowWidth가 유지되며 변경 전 컴파일한 호출자가 실행되면 요구사항을 충족한다.
