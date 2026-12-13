# Module bluetape4k-r2dbc

[English](./README.md) | 한국어

R2DBC (Reactive Relational Database Connectivity) 환경에서 코루틴과 Flow를 활용한 반응형 데이터 접근을 지원하는 라이브러리입니다.

## 특징

- **Kotlin Coroutines/Flow 지원**: R2DBC의 Reactive 스트림을 Kotlin Flow로 변환
- **DatabaseClient 확장**: 파라미터 바인딩, SQL 실행 보조 함수
- **Query Builder**: 동적 쿼리 구성을 위한 간편한 빌더
- **Transaction 지원**: R2DBC 트랜잭션 관리
- **Spring Boot Auto Configuration**: Spring 환경 자동 구성

## 아키텍처 다이어그램

### 확장 함수 API 개요

![Extension Function API Overview diagram](../../docs/images/readme-diagrams/data-r2dbc-diagram-01.png)

### 주요 API 클래스 구조

![Core API Class Structure diagram](../../docs/images/readme-diagrams/data-r2dbc-diagram-02.png)

### R2DBC 쿼리 실행 흐름

![R2DBC Query Execution Flow diagram](../../docs/images/readme-diagrams/data-r2dbc-sequence-01.png)

### JDBC vs R2DBC 비교

![JDBC vs R2DBC Comparison diagram](../../docs/images/readme-diagrams/data-r2dbc-diagram-03.png)

## 의존성 추가

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-r2dbc:${version}")
}
```

## 주요 기능

### 1. R2DBC 커넥션 풀 튜닝

`R2dbcPoolConfig`는 고처리량 프리셋과 부하 환경에서 중요한 r2dbc-pool 옵션을 제공합니다. 풀 크기, 워밍업 커넥션 수, 커넥션 획득 대기 큐, 획득 타임아웃, 생성 타임아웃, 검증 타임아웃, 검증 깊이, 선택적 검증 쿼리, 풀 이름, JMX 등록을 직접 설정할 수 있습니다.

```kotlin
import io.bluetape4k.r2dbc.pool.R2dbcPoolConfig
import io.bluetape4k.r2dbc.pool.r2dbcConnectionPool
import java.time.Duration

val pool = r2dbcConnectionPool("r2dbc:postgresql://user:secret@localhost:5432/app") {
    val preset = R2dbcPoolConfig.highThroughput(
        maxSize = 128,
        poolName = "app-r2dbc",
    )

    maxSize = preset.maxSize
    initialSize = preset.initialSize
    minIdle = preset.minIdle
    acquireRetry = preset.acquireRetry
    maxPendingAcquire = preset.maxPendingAcquire
    maxAcquireTime = Duration.ofSeconds(3)
    maxCreateConnectionTime = preset.maxCreateConnectionTime
    maxValidationTime = preset.maxValidationTime
    validationDepth = preset.validationDepth
    validationQuery = null // 커넥션 획득마다 추가 SQL 왕복을 만들지 않음
    poolName = preset.poolName
}
```

`maxSize`는 DB 서버의 전체 커넥션 한도와 애플리케이션 인스턴스 수를 함께 고려해 정하세요. 지연 시간에 민감한 서비스에서는 `maxAcquireTime`과
`maxPendingAcquire`를 제한해 과부하 시 무제한 대기 목록이 쌓이지 않게 하는 것이 좋습니다.

풀 benchmark는 다음 task로 실행합니다.

```bash
./gradlew :bluetape4k-r2dbc:benchmarkPoolConfigBenchmark
./gradlew :bluetape4k-r2dbc:benchmarkH2PoolAcquireBenchmark
./gradlew :bluetape4k-r2dbc:benchmarkPostgresPoolAcquireBenchmark
./gradlew :bluetape4k-r2dbc:benchmarkMysql8PoolAcquireBenchmark
./gradlew :bluetape4k-r2dbc:benchmarkH2PoolContentionBenchmark
```

PostgreSQL과 MySQL benchmark는 Testcontainers 기반 DB를 사용하므로 순차로 실행하세요. 각 acquire task는 다음 validation mode를 명시적으로 측정합니다.

- `local`: `ValidationDepth.LOCAL`, validation query 없음.
- `sql`: `ValidationDepth.LOCAL`, `validationQuery = "SELECT 1"`.

모든 acquire benchmark method에는 `30s` JMH iteration timeout이 적용됩니다. 생성된 Gradle task에도 `5m` task timeout을 적용하므로 interrupt를 무시하는 JMH worker가 automation을 무기한 막을 수 없습니다. Trial lifecycle log에는 validation mode, pool 설정, acquired/failed count가 기록됩니다.

아래 로컬 측정 결과는 2026-07-19에 `8` JMH threads, `1` warmup iteration,
`3` measurement iterations로 측정했습니다. 처리량은 높을수록 좋습니다. 짧은 `1s` 측정 구간 때문에 특히 `0 ms` 결과의 오차 구간이 넓으므로, 이 수치는 관측된 validation 비용을 설명하는 기준선이며 profile 순위가 아닙니다.

| DB                          | 점유 시간 | Validation | 기본 ops/s | 고처리량 ops/s |
|-----------------------------|----------:|------------|-----------:|---------------:|
| H2                          |      0 ms | local      |    110,992 |         93,080 |
| H2                          |      0 ms | sql        |    101,184 |         86,400 |
| H2                          |      1 ms | local      |      6,899 |          6,962 |
| H2                          |      1 ms | sql        |      6,911 |          6,895 |
| H2                          |      5 ms | local      |      1,417 |          1,442 |
| H2                          |      5 ms | sql        |      1,430 |          1,428 |
| PostgreSQL 18 Testcontainer |      0 ms | local      |    113,743 |        114,217 |
| PostgreSQL 18 Testcontainer |      0 ms | sql        |     16,970 |         16,780 |
| PostgreSQL 18 Testcontainer |      1 ms | local      |      6,312 |          6,875 |
| PostgreSQL 18 Testcontainer |      1 ms | sql        |      3,981 |          4,229 |
| PostgreSQL 18 Testcontainer |      5 ms | local      |      1,438 |          1,426 |
| PostgreSQL 18 Testcontainer |      5 ms | sql        |      1,048 |          1,052 |
| MySQL 8.4 Testcontainer     |      0 ms | local      |     17,132 |         16,176 |
| MySQL 8.4 Testcontainer     |      0 ms | sql        |      8,385 |          8,010 |
| MySQL 8.4 Testcontainer     |      1 ms | local      |      3,952 |          3,470 |
| MySQL 8.4 Testcontainer     |      1 ms | sql        |      4,075 |          3,899 |
| MySQL 8.4 Testcontainer     |      5 ms | local      |      1,084 |          1,044 |
| MySQL 8.4 Testcontainer     |      5 ms | sql        |        913 |            925 |

contention benchmark는 `64` JMH threads에서 동시성보다 작은 `maxSize`를 사용합니다. 기본 profile은 이 benchmark에서 무제한 pending queue를 사용하고, high-throughput profile은 제한된 pending acquire와
`250 ms` acquire timeout을 사용해 과부하를 빠른 거부로 드러냅니다. JMH score는 초당 operation 수이므로 acquired/failed trial count와 함께 읽어야 합니다.

| 점유 시간 | maxSize |  기본 ops/s | 기본 acquired/failed | 고처리량 ops/s | 고처리량 acquired/failed |
|-----------|--------:|------------:|---------------------:|---------------:|-------------------------:|
| 10 ms     |       4 |   360 ops/s |            1,885 / 0 |   38,342 ops/s |          1,508 / 150,669 |
| 10 ms     |       8 |   733 ops/s |            3,321 / 0 |   21,530 ops/s |           3,043 / 82,978 |
| 10 ms     |      16 | 1,476 ops/s |            6,173 / 0 |    1,477 ops/s |                6,195 / 0 |
| 50 ms     |       4 |    76 ops/s |              796 / 0 |   37,763 ops/s |            386 / 150,891 |
| 50 ms     |       8 |   155 ops/s |            1,092 / 0 |   20,810 ops/s |             775 / 82,893 |
| 50 ms     |      16 |   313 ops/s |            1,676 / 0 |      310 ops/s |                1,676 / 0 |

![R2DBC Pool Contention Throughput chart](../../docs/images/readme-charts/data-r2dbc-pool-contention-throughput-chart-01.png)

#### 실측 기반 튜닝 가이드

- 순수 acquire/close 경로 (`0 ms` 점유)는 같은 드라이버 안에서 `local`과 `sql`을 비교하세요. 이번 측정 결과에서는 PostgreSQL과 MySQL에서 SQL validation 비용이 분명했지만, H2는 오차 구간이 넓어 순위를 판단할 수 없습니다.
- 요청이 SQL 또는 트랜잭션 실행 동안 커넥션을 점유하는 서버 워크로드라면 `R2dbcPoolConfig.highThroughput()`을 사용하세요. 점유 시간이 늘수록 connection occupancy가 validation과 profile 차이를 지배할 수 있으므로, 노이즈가 큰 microbenchmark 순위보다 bounded queue와 warmup 동작이 더 중요합니다.
- 동시 요청 수가 풀 크기를 넘고 DB가 추가 세션을 감당할 수 있을 때만 `maxSize`를 늘리세요. `64`개 경쟁 thread에서는 커넥션 슬롯이 병목이라 처리량이 기본 profile의 무제한 queue 경로에서 `maxSize`에 거의 선형으로 반응했습니다.
- failure count가 큰 high-throughput contention 행은 성공 SQL 처리량이 아니라 과부하 신호로 해석하세요. 제한된 pending queue는 backpressure를 빠르게 드러냅니다. DB가 추가 작업을 감당할 수 있을 때만 `maxSize`, pending queue, acquire timeout 예산을 늘리고, 그렇지 않으면 traffic shed나 hold time 감소를 우선하세요.
- 긴 쿼리와 트랜잭션은 유효 처리량 상한을 대략 `maxSize / connection hold time`으로 낮춥니다. contention benchmark에서 같은 `maxSize`일 때 점유 시간이
  `10 ms`에서 `50 ms`로 늘면 처리량도 약 `5x` 낮아졌습니다.
- `maxSize`는 DB 기준으로 먼저 산정하세요:
  `floor((DB max_connections - 운영/복제 예약 커넥션 수) / 애플리케이션 인스턴스 수)`. 이후 부하 테스트에서 DB p95/p99 latency가 상승하면 낮춥니다.
- `initialSize`와 `minIdle`은 항상 `maxSize` 이하로 유지하세요. high-throughput 프리셋은
  `min(maxSize, max(availableProcessors * 2, 16))` 커넥션을 워밍업해 첫 트래픽 스파이크에서 전체 할당 비용을 피합니다.
- 사용자-facing 서비스에서는 `maxPendingAcquire`를 제한하세요. 프리셋은
  `maxSize * 4`를 사용해 짧은 burst는 흡수하되, 과부하를 숨기고 tail latency를 키우는 무제한 backlog를 피합니다.
- `maxPendingAcquire`가 너무 작으면 풀과 pending queue가 찼을 때 r2dbc-pool이 추가 획득을 거부합니다. 이는 fail-fast 과부하 제어에 유용하지만, 애플리케이션 acquire 실패/timeout 지표와 함께 운영해야 합니다.
- `maxAcquireTime`은 유한한 값으로 두세요. API 서비스는 `2-3s`를 시작점으로 삼고, 실패보다 대기가 나은 배치 작업은 더 길게 둘 수 있습니다.
- 운영 드라이버가 로컬 검증을 지원한다면 `ValidationDepth.LOCAL`과 `validationQuery = null`을 우선하세요. 배포 환경에서 `SELECT 1`이 명시적으로 필요할 때는 benchmark의 `sql` mode를 사용하세요. SQL 검증은 커넥션 획득마다 DB 왕복을 추가합니다.
- 위 수치는 로컬 기준선이지 보편적 한계값이 아닙니다. 쿼리 latency, 트랜잭션 시간, 인스턴스 수, DB 커넥션 한도가 바뀌면 DB별 pool acquire benchmark를 다시 실행하세요.

### Tenant connection registry

tenant registry는 조회 대상과 lifecycle ownership을 분리해 제공합니다.

- `TenantConnectionFactoryRegistry<K>`는 caller-owned registry입니다.
  `Map<K, ConnectionFactory>`의 생성 시점 복사본만 보관하고, 값이
  `ConnectionPool`이어도 종료하지 않습니다.
- `TenantConnectionPoolRegistry<K>`는 registry-owned registry입니다.
  `Map<K, ConnectionPool>`을 보관하고 `AutoCloseable`을 구현합니다.
  `close()`는 동일 pool instance를 최대 한 번만 `dispose`합니다.

두 registry 모두 `configuredKeys`, `get(key)`, `asRoutingMap()`을 제공하며, 구성되지 않은 key를 조회하면 `NoSuchElementException`으로 즉시 실패합니다. adapter의 key 형식이 다르면 `asRoutingMap(keyMapper)`에 key mapper를 전달할 수 있습니다.

```kotlin
data class TenantKey(val id: String)

val factories = TenantConnectionFactoryRegistry(
    mapOf(TenantKey("tenant-a") to tenantAFactory, TenantKey("tenant-b") to tenantBFactory),
)
val routes: Map<String, ConnectionFactory> = factories.asRoutingMap { tenant -> tenant.id }

val pools = TenantConnectionPoolRegistry(
    mapOf("tenant-a" to tenantAPool, "tenant-b" to tenantBPool),
)
try {
    val factory: ConnectionFactory = pools["tenant-a"]
} finally {
    pools.close()
}
```

pool 생성, tenant parsing, request context, 인증·인가, transaction, framework lifecycle callback은 caller의 책임입니다. pool 하나의 종료가 실패해도 나머지 pool 정리를 계속하며, 첫 실패를 다시 던지고 이후 실패는 suppressed exception으로 연결합니다. `close()` 시작 후 조회는 `IllegalStateException`으로 실패하며, lifecycle adapter는 진행 중인 조회와 종료를 직렬화해야 합니다. `close()`는 동기 API이므로 event-loop가 아닌 blocking lifecycle executor에서 실행하거나 coroutine에서는
`closeSuspending()`을 사용하세요. suspending 경로는 non-cancellable 경계에서 cleanup을 마친 뒤 caller cancellation을 다시 전파합니다. concurrent `close()`는 JVM monitor 대신
`ReentrantLock`으로 첫 종료 완료까지 직렬화되며 같은 실패를 관찰합니다. 동적
`register`/`unregister`는 이 정적 registry API의 범위가 아닙니다. JVM `Error`는 복구 가능한 종료 실패로 집계하지 않고 즉시 전파합니다. `close()` 전에 얻은 routing map도 종료 후에는 disposed pool을 가리킬 수 있으므로 함께 폐기해야 합니다.

#### Dynamic tenant connection registry

`DynamicTenantConnectionPoolRegistry<K>`는 실행 중 tenant pool을 onboarding·교체·해제해야 하는 trusted control plane용 opt-in API입니다. 위의 static registry와 분리된 새 API이므로 기존 `TenantConnectionPoolRegistry`의 동작과 ABI는 바뀌지 않습니다. `register`, `replace`, `unregister`는 불변 route 표를 교체하고, `acquire`는 raw `ConnectionPool`이 아닌 delegating `ConnectionFactory`만 노출하는 lease를 반환합니다.

```kotlin
suspend fun routeTenant(
    registry: DynamicTenantConnectionPoolRegistry<String>,
    canonicalTenant: String,
    pool: ConnectionPool,
) {
    // 이 호출 전에 trusted control plane이 canonicalization,
    // authentication, authorization, readiness, isolation을 검증합니다.
    registry.register(canonicalTenant, TenantConnectionPoolEntry.owned(pool))

    val lease = registry.acquire(canonicalTenant)
    try {
        lease.connectionFactory.create()
    } finally {
        lease.close()
    }

    val replacement = TenantConnectionPoolEntry.owned(newPoolFor(canonicalTenant))
    val retirement = registry.replace(canonicalTenant, replacement)
    retirement.await()
    registry.unregister(canonicalTenant)?.await()
    registry.closeSuspending()
}
```

`owned(pool)`은 route와 해당 generation의 모든 lease가 drain된 뒤 registry가 pool을 dispose하도록 ownership을 넘깁니다. `borrowed(pool)`은 caller가 lifecycle을 계속 소유합니다. lease는 항상 닫아야 합니다. suspend callback이면 `withPool`을 사용하고, `Publisher`나 callback 밖으로 이어지는 비동기 작업이면 explicit lease를 작업 완료까지 보관하세요. unknown key는 `NoSuchElementException`, stale expected generation은 `ConcurrentModificationException`, `close()` 시작 뒤 mutation은 `IllegalStateException`으로 실패합니다. close timeout은 caller의 대기 시간만 제한하며, 열린 lease가 닫힌 뒤 shared cleanup을 계속하는 `CLOSING` 상태를 유지합니다.

pool identity alias는 기본적으로 거부됩니다. trusted control plane이 모든 alias가 같은 isolation domain에 속함을 먼저 증명한 경우에만 허용하세요.

```kotlin
val sameIsolationDomain = verifyTenantIsolation(tenantA, tenantB)
val limits = DynamicTenantConnectionPoolRegistryLimits(allowSharedPool = sameIsolationDomain)
val registry = DynamicTenantConnectionPoolRegistry(
    initialEntries = mapOf(
        tenantA to TenantConnectionPoolEntry.owned(sharedPool),
        tenantB to TenantConnectionPoolEntry.owned(sharedPool),
    ),
    limits = limits,
)
```

dynamic onboarding을 사용할 수 없거나 rollback이 필요하면 먼저 별도로 준비한 static registry로 새 요청을 라우팅한 뒤 dynamic registry를 drain·close하세요. 이미 dispose된 old pool을 다시 등록하지 말고 새 pool을 만들거나 static fallback을 유지해야 합니다. dynamic API는 caller가 dispatcher를 선택하거나 pool을 직접 dispose할 capability를 노출하지 않습니다.

### 2. DatabaseClient SQL 실행

```kotlin
import io.bluetape4k.r2dbc.support.*
import kotlinx.coroutines.flow.toList

// SELECT 쿼리 실행
val users = databaseClient
    .sql("SELECT * FROM users WHERE active = :active")
    .bind("active", true)
    .fetch()
    .flow { row, _ ->
        User(
            id = row.get("id") as Int,
            name = row.get("name") as String,
            email = row.get("email") as String
        )
    }
    .toList()

// 단일 결과 조회
val user = databaseClient
    .sql("SELECT * FROM users WHERE id = :id")
    .bind("id", 1)
    .fetch()
    .awaitSingle { row, _ ->
        User(
            id = row.get("id") as Int,
            name = row.get("name") as String
        )
    }

// 결과를 Map으로 조회
val userMap = databaseClient
    .sql("SELECT * FROM users WHERE id = :id")
    .bind("id", 1)
    .fetch()
    .awaitSingleAsMap()
```

### 3. 파라미터 바인딩

```kotlin
// Map으로 파라미터 바인딩
val parameters = mapOf(
    "username" to "john",
    "active" to true
)

val users = databaseClient
    .sql("SELECT * FROM users WHERE username = :username AND active = :active")
    .bindMap(parameters)
    .fetch()
    .flow { row, _ -> /* mapping */ }

// Map 기반 null 바인딩은 DB 타입을 명시해야 합니다.
val nullableParameters = mapOf(
    "description" to typedNullParameter<String>()
)

// 인덱스 기반 파라미터 바인딩은 Spring R2DBC의 0-based 인덱스를 사용합니다.
val indexedParams = mapOf(
    0 to "john",
    1 to true
)

val users = databaseClient
    .sql("SELECT * FROM users WHERE username = ? AND active = ?")
    .bindIndexedMap(indexedParams)
    .fetch()
    .flow { row, _ -> /* mapping */ }
```

### 4. CRUD 연산

```kotlin
// INSERT 및 생성된 키 반환
val generatedId = databaseClient
    .sqlInsert("INSERT INTO users (name, email) VALUES (:name, :email)")
    .bind("name", "John Doe")
    .bind("email", "john@example.com")
    .fetch()
    .awaitGeneratedKey()

// UPDATE
val affectedRows = databaseClient
    .sqlUpdate("UPDATE users SET name = :name WHERE id = :id")
    .bind("name", "Jane Doe")
    .bind("id", 1)
    .fetch()
    .awaitRowsUpdated()

// DELETE
val deletedRows = databaseClient
    .sqlDelete("DELETE FROM users WHERE id = :id")
    .bind("id", 1)
    .fetch()
    .awaitRowsUpdated()
```

### 5. Flow 및 코루틴 지원

```kotlin
import kotlinx.coroutines.flow.*

// Flow로 결과 수집
val userFlow: Flow<User> = databaseClient
    .sql("SELECT * FROM users")
    .fetch()
    .flow { row, metadata ->
        User(
            id = row.get("id") as Int,
            name = row.get("name") as String
        )
    }

// Flow 변환
val names = userFlow
    .map { it.name }
    .filter { it.startsWith("A") }
    .toList()

// 리스트로 수집
val users = databaseClient
    .sql("SELECT * FROM users")
    .fetch()
    .awaitList { row, _ -> /* mapping */ }
```

### 6. 트랜잭션 관리

```kotlin
import io.bluetape4k.r2dbc.support.withTransactionSuspend

// 트랜잭션 내에서 실행
databaseClient.withTransactionSuspend { tx ->
    // 트랜잭션 내에서 여러 작업 수행
    databaseClient
        .sql("INSERT INTO accounts (user_id, balance) VALUES (:userId, :balance)")
        .bind("userId", 1)
        .bind("balance", 1000)
        .fetch()
        .awaitRowsUpdated()

    databaseClient
        .sql("INSERT INTO logs (message) VALUES (:message)")
        .bind("message", "Account created")
        .fetch()
        .awaitRowsUpdated()

    "success"
}
```

### 7. Query Builder

```kotlin
import io.bluetape4k.r2dbc.query.QueryBuilder

// 동적 쿼리 구성
val query = QueryBuilder().build {
    select("SELECT * FROM users")
    parameter("active", true)
    whereGroup("and") {
        where("username LIKE :pattern")
        where("created_at > :date")
    }
    orderBy("created_at DESC")
    limit(10)
}

// 쿼리 실행
val users = databaseClient
    .sql(query.sql)
    .bindMap(query.parameters)
    .fetch()
    .flow { row, _ -> /* mapping */ }
```

### 8. R2dbcClient 사용

```kotlin
import io.bluetape4k.r2dbc.R2dbcClient
import io.bluetape4k.r2dbc.core.execute

// R2dbcClient로 쿼리 실행
val r2dbcClient: R2dbcClient = TODO() // 주입

val users = r2dbcClient
    .execute<User>("SELECT * FROM users WHERE active = :active")
    .bind("active", true)
    .fetch()
    .flow()

// Query 객체로 실행
val query = QueryBuilder().build { /* ... */ }
val results = r2dbcClient.execute<User>(query).fetch()
```

### 9. 카운트 및 존재 여부 확인

```kotlin
// 카운트
val count = databaseClient
    .sql("SELECT COUNT(*) FROM users WHERE active = :active")
    .bind("active", true)
    .fetch()
    .awaitCount()

// 존재 여부
val exists = databaseClient
    .sql("SELECT 1 FROM users WHERE id = :id")
    .bind("id", 1)
    .fetch()
    .awaitExists()
```

### 10. Spring Boot Auto Configuration

```yaml
# application.yml
spring:
  r2dbc:
    url: r2dbc:postgresql://localhost:5432/mydb
    username: user
    password: pass
```

```kotlin
// R2dbcClient 자동 주입
@Service
class UserService(
    private val r2dbcClient: R2dbcClient
) {
    suspend fun findAll(): Flow<User> {
        return r2dbcClient
            .execute<User>("SELECT * FROM users")
            .fetch()
            .flow()
    }
}
```

## 테스트 지원

```kotlin
import io.bluetape4k.r2dbc.AbstractR2dbcTest
import org.springframework.boot.test.autoconfigure.data.r2dbc.DataR2dbcTest

@DataR2dbcTest
class UserRepositoryTest: AbstractR2dbcTest() {

    @Test
    fun `사용자 조회 테스트`() = runSuspendIO {
        val user = client.databaseClient
            .sql("SELECT * FROM users WHERE username = :username")
            .bind("username", "jsmith")
            .fetch()
            .awaitSingle { row, _ ->
                User(
                    id = row.get("user_id") as Int,
                    username = row.get("username") as String
                )
            }

        user.username shouldBeEqualTo "jsmith"
    }
}
```

## ConnectionFactory 레지스트리

`R2dbcConnectionFactoryRegistry`는 tenant와 `ConnectionFactory`의 불변 기준표를 제공합니다. 등록되지 않은 key를 조회하면
`NoSuchElementException`으로 즉시 실패하지만 configured key 집합은 노출하지 않습니다. `routingMap`은 매핑 결과가 중복될 때 실패합니다.

```kotlin
import io.bluetape4k.r2dbc.pool.R2dbcConnectionFactoryRegistry
import io.r2dbc.spi.ConnectionFactory

val borrowed = R2dbcConnectionFactoryRegistry.borrowed(
    mapOf(
        "primary" to primaryFactory,
        "reporting" to reportingFactory,
    ),
)

val primary: ConnectionFactory = borrowed["primary"]
val routes: Map<String, ConnectionFactory> = borrowed.routingMap { it.lowercase() }

// borrowed resource의 소유권은 caller에 있으며 registry는 종료하지 않습니다.
borrowed.close().block()

// registry가 resource를 종료해야 할 때만 owned entry를 사용합니다.
val owned = R2dbcConnectionFactoryRegistry.owned(mapOf("primary" to pooledFactory))
owned.close().block() // 비동기 종료 오류를 관찰합니다.
owned.dispose() // lifecycle callback용 fire-and-forget adapter입니다.
```

custom 비동기 종료 동작이 필요한 factory는
`R2dbcConnectionFactoryEntry.owned(factory, closeAction)`을 사용합니다. 레지스트리는 factory identity가 같은 alias를 한 번만 종료합니다. `keys`는 생성 시점 기준표를 유지하고, close 이후에는 lookup과 map 접근을 거부합니다.

## 참고 자료

- [R2DBC 공식 문서](https://r2dbc.io/)
- [Spring Data R2DBC](https://docs.spring.io/spring-data/r2dbc/docs/current/reference/html/)
- [Kotlin Coroutines](https://kotlinlang.org/docs/coroutines-overview.html)
- [Kotlin Flow](https://kotlinlang.org/docs/flow.html)

## 라이선스

MIT License

## 실패와 생명주기 계약

PostgreSQL JSON 변환 실패 로그는 원문 payload와 예외 상세를 제외합니다. 호출자에게 전달하는 ConversionFailedException은 source와 원래 Jackson cause를 유지하므로 민감한 입력이 포함된 예외를 그대로 로깅하지 않아야 합니다.
