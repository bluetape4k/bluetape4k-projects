# JDK 25에서 joinUntil의 먼 기한과 타이머 수명 관리

- #2458에서 failFast, firstSuccess, supervised 모두 즉시 완료되는 작업도 Instant.MAX를 넘기면 Duration.toNanos()에서 ArithmeticException이 발생했다. 만료 여부를 먼저 확인하고 TimeUnit.NANOSECONDS.convert로 변환하면 표현 범위를 초과할 때 Long.MAX_VALUE로 제한된다.
- #2463에서 데몬 스레드는 공유하되 인터럽트 대상과 만료 여부는 호출마다 분리했다. cancel(false)는 이미 실행 중인 작업을 멈추지 않으므로 인터럽트 전송과 타이머 해제를 호출별 ReentrantLock과 Kotlin withLock으로 직렬화한다. 취소된 작업은 대기열에서 바로 제거한다.
- JDK 25에서 withAll로 즉시 완료되는 작업을 fork하고 30초 뒤를 기한으로 joinUntil을 호출했다. 10회 예열 후 50회씩 3번 ThreadMXBean.totalStartedThreadCount 증가량을 비교했다. 변경 전 50·50·50개, 변경 후 0·0·0개였다. JVM 전체의 플랫폼 스레드 생성 수를 측정했으며 동시 만료 지연은 측정하지 않았다.
