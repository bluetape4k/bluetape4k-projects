# CSV 설정 호환성을 Kotlin과 Java에서 따로 확인하기

[#1971](https://github.com/bluetape4k/bluetape4k-projects/issues/1971)에서 CsvSettings에 선택형 정책을 추가하면 주 생성자와 copy의 JVM 인자 목록이 바뀐다. 기존 바이트코드는 기본 인자 마스크를 받는 진입점도 사용한다.

처음에는 호환 생성자와 copy에 DeprecationLevel.HIDDEN을 붙였다. 기존 Kotlin 호출 프로그램이 실행되고 javap에 이전 시그니처도 남았지만, Java 소스를 다시 컴파일하니 javac가 13개 인자의 생성자를 찾지 못했다. 설계 리뷰에서 바이너리 호환성만 확인하면 놓칠 수 있는 문제였다.

호환 경로를 공개한 뒤 기존 Kotlin 프로그램 실행과 Java 생성자·copy 호출 컴파일이 모두 통과했다. 이전 copy 호출에서 새 정책도 보존한다. 다음에 공개 데이터 클래스의 인자를 추가할 때도 변경 전 컴파일한 Kotlin 호출자, 기존 Java 소스 재컴파일, 변경 후 설정 복사 동작을 함께 확인한다.
