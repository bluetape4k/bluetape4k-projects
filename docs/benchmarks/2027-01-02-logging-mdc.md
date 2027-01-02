# Logging MDC 할당량과 처리량 비교 (#2171, #2172)

기준 커밋 `949c90187`과 변경한 Logging 모듈을 각각 빌드하고 아래 호출 코드를 각 버전에 맞춰 다시 컴파일했다.
Oracle GraalVM 25.0.5.1, Kotlin 2.5.0(JVM 21 대상), SLF4J 2.0.20, Logback 1.5.34에서 단일 스레드로 측정했다.
JVM 3개에서 조건별로 30만 회 예열 후 3만 회씩 7번 실행했다. 표는 총 21개 표본의 지표별 중앙값이다.
할당량은 ThreadMXBean의 현재 스레드 할당 바이트 차이로, 처리량은 초당 백만 회로 표시한다.

- 이름의 숫자는 입력 키 수, true와 false는 `restorePrevious` 값이다. 각 조건 시작 시 작업 스레드에 8키를 넣었다. false에서는 첫 호출 이후 적용한 키가 제거된 상태로 반복한다.
- 입력 생성은 제외하고 vararg의 펼침 연산은 포함했다. 캡처는 해당 키 수의 MDC에서 실행하고, 적용은 미리 캡처한 맵으로 전체 교체와 복원을 측정했다.
- 8키 복원 모드에서 Map과 vararg의 할당량은 각각 약 82%, 47% 줄었다. 8키 캡처는 약 56%, 적용은 약 35% 줄었다.
- 빈 스냅샷 적용은 할당량이 줄어도 처리량이 12.7% 낮았다. 빈 Map은 예열 길이에 따라 처리량 차이의 방향도 바뀌었다. 짧은 호출은 JIT 최적화와 측정 순서에 민감하며 0 B는 이 실행에서 관찰한 값이다. 실제 로그 출력이나 다른 MDC 구현의 성능은 측정하지 않았다.

| 조건 | B/회 전 → 후 | 백만 회/초 전 → 후 | 처리량 변화 |
|---|---:|---:|---:|
| map-0-true | 0 → 0 | 48.81 → 49.76 | +1.9% |
| vararg-0-true | 16 → 16 | 40.10 → 40.73 | +1.6% |
| map-0-false | 0 → 0 | 50.15 → 217.85 | +334.4% |
| vararg-0-false | 16 → 16 | 39.68 → 40.19 | +1.3% |
| capture-0 | 96 → 80 | 45.49 → 54.58 | +20.0% |
| apply-0 | 1432 → 1368 | 4.83 → 4.22 | -12.7% |
| map-1-true | 512 → 0 | 11.25 → 29.25 | +159.9% |
| vararg-1-true | 664 → 24 | 10.93 → 26.18 | +139.5% |
| map-1-false | 448 → 32 | 15.73 → 27.60 | +75.5% |
| vararg-1-false | 568 → 56 | 12.89 → 30.43 | +136.1% |
| capture-1 | 384 → 192 | 17.25 → 31.55 | +83.0% |
| apply-1 | 1912 → 1528 | 4.14 → 4.81 | +16.0% |
| map-8-true | 592 → 104 | 3.58 → 4.76 | +33.1% |
| vararg-8-true | 1208 → 640 | 2.92 → 3.48 | +19.2% |
| map-8-false | 784 → 360 | 4.35 → 7.02 | +61.4% |
| vararg-8-false | 1400 → 896 | 3.15 → 4.43 | +40.7% |
| capture-8 | 1080 → 472 | 7.19 → 19.10 | +165.5% |
| apply-8 | 2752 → 1776 | 2.77 → 4.70 | +69.3% |

## 재현 코드

각 버전의 Logging 클래스와 위 라이브러리 및 Kotlin 표준 라이브러리를 CP에 지정한다.
아래 코드를 MdcMeasure.kt에 저장하고 실행한다.

```sh
kotlinc -jvm-target 21 -classpath "$CP" MdcMeasure.kt -d measure.jar
for i in 1 2 3; do
    java -Xms512m -Xmx512m -cp "measure.jar:$CP" MdcMeasureKt > "sample-$i.txt"
done
```

```kotlin
import io.bluetape4k.logging.*
import org.slf4j.MDC
import java.lang.management.ManagementFactory

private val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
private val id = Thread.currentThread().threadId()
@Volatile private var sink: Any? = null

private fun measure(name: String, op: () -> Any?) {
    repeat(300000) { sink = op() }
    repeat(7) {
        val before = bean.getThreadAllocatedBytes(id)
        val start = System.nanoTime()
        repeat(30000) { sink = op() }
        val elapsed = System.nanoTime() - start
        val bytes = bean.getThreadAllocatedBytes(id) - before
        println("$name ${bytes / 30000.0} ${3e7 / elapsed}")
    }
}

fun main() {
    check(bean.isThreadAllocatedMemoryEnabled)
    println(MDC.getMDCAdapter().javaClass.name)
    val base = (0..7).associate { "k$it" to "outer" }
    for (n in listOf(0, 1, 8)) {
        val values = (0 until n).associate { "k$it" to "inner" }
        val pairs = values.toList().toTypedArray()
        for (restore in listOf(true, false)) {
            MDC.setContextMap(base)
            measure("map-$n-$restore") { withLoggingContext(values, restore) { MDC.get("k0") } }
            MDC.setContextMap(base)
            measure("vararg-$n-$restore") { withLoggingContext(*pairs, restorePrevious = restore) { MDC.get("k0") } }
        }
        MDC.setContextMap(values)
        measure("capture-$n") { captureMdcContext() }
        val snapshot = captureMdcContext()
        MDC.setContextMap(base)
        measure("apply-$n") { withMdcContext(snapshot) { MDC.get("k0") } }
    }
}
```
