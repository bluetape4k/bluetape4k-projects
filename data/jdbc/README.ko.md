# Module bluetape4k-jdbc

[English](./README.md) | 한국어

JDBC (Java Database Connectivity) 사용 시 반복 코드를 줄이는 Kotlin 확장 라이브러리입니다. Connection 처리, Statement 실행, ResultSet 매핑, 트랜잭션 블록을 간결하게 만들면서도 JDBC의 기본 동작은 그대로 유지합니다.

## 특징

- **타입 안전한 ResultSet 처리**: Nullable 확장 함수 제공
- **간결한 Connection 관리**: `use` 패턴과 DSL 지원
- **트랜잭션 지원**: 선언적 트랜잭션 관리
- **배치 처리**: 대량 데이터 삽입 지원
- **객체 매핑**: ResultSet을 객체로 쉽게 변환

## 아키텍처 다이어그램

### 확장 함수 API 개요

![Extension Function API Overview diagram](../../docs/images/readme-diagrams/data-jdbc-diagram-01.png)

### 주요 API 구조

![Core API Structure diagram](../../docs/images/readme-diagrams/data-jdbc-diagram-02.png)

### JDBC 쿼리 실행 흐름

![JDBC Query Execution Flow diagram](../../docs/images/readme-diagrams/data-jdbc-sequence-01.png)

## 의존성 추가

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-jdbc:${version}")
    // 사용하는 데이터베이스 드라이버 추가 (예: H2, MySQL, PostgreSQL 등)
    implementation("com.h2database:h2:${h2Version}")
}
```

## 주요 기능

### 1. DataSource/Connection 관리

DataSource에서 Connection을 획득하고 작업을 수행합니다.

```kotlin
import io.bluetape4k.jdbc.sql.*
import javax.sql.DataSource

// DataSource 생성 (예: HikariCP, Apache DBCP 등)
val dataSource: DataSource = createDataSource()

// Connection 획득 및 사용
dataSource.withConnect { conn ->
    // Connection 사용
    val result = conn.runQuery("SELECT * FROM users") { rs ->
        // ResultSet 처리
    }
}
```

#### 갱신형 비밀번호 DataSource

`RefreshingJdbcPasswordDataSource`는 물리 JDBC 연결마다 비밀번호가 달라질 수 있는 환경을 위한 작은 `DriverManager` 기반 `DataSource`입니다. 예를 들어 클라우드에서 생성하는 데이터베이스 토큰을 사용할 때, 인자 없는
`getConnection()` 호출마다 비밀번호 provider를 호출한 뒤
`DriverManager.getConnection(url, properties)`에 위임합니다.

```kotlin
import io.bluetape4k.jdbc.datasource.JdbcPasswordProvider
import io.bluetape4k.jdbc.datasource.RefreshingJdbcPasswordDataSource
import io.bluetape4k.jdbc.datasource.RefreshingJdbcPasswordDataSourceConfig

val refreshingDataSource = RefreshingJdbcPasswordDataSource(
    config = RefreshingJdbcPasswordDataSourceConfig(
        url = "jdbc:postgresql://localhost:5432/app",
        driverClassName = "org.postgresql.Driver",
        username = "app_user",
        dataSourceProperties = mapOf("sslmode" to "require"),
    ),
    passwordProvider = JdbcPasswordProvider {
        currentDatabaseToken()
    },
)

refreshingDataSource.connection.use { connection ->
    connection.prepareStatement("SELECT 1").use { statement ->
        statement.executeQuery().use { rs ->
            rs.next()
        }
    }
}
```

Hikari로 감쌀 때는 내부 `dataSource`만 설정합니다. 이 갱신 경로에서는 Hikari의 `jdbcUrl`, `username`, `password`, `credentialsProvider`,
`dataSourceClassName`을 함께 설정하지 마세요. 이런 설정은 인자 없는
`getConnection()` 계약을 우회할 수 있습니다.

```kotlin
import com.zaxxer.hikari.HikariDataSource

val pooled = HikariDataSource().apply {
    dataSource = refreshingDataSource
    maximumPoolSize = 10
}
```

중요 동작:

- `getConnection(username, password)`는 거부됩니다. 호출자가 넘긴 인증 정보는 갱신 계약을 우회하기 때문입니다.
- `getLogWriter`, `setLogWriter`, `getLoginTimeout`, `setLoginTimeout`은 인스턴스별 상태가 아니라 프로세스 전역 `DriverManager` 상태를 사용합니다.
- 이 helper는 connection pool, 예약 refresh 서비스, async password provider, 범용 정적 credential helper, 호출자 credential override 경로가 아닙니다.
- `dataSourceProperties`에는 벤더 driver 옵션을 넣을 수 있지만, 비밀 값이 들어간 항목은 진단 메시지에 안전하지 않습니다. `user`와
  `password` 항목은 항상 설정된 username과 현재 provider password로 덮어씁니다.

### 2. Statement 실행

간편한 Statement 생성과 실행:

```kotlin
// Statement 생성 및 사용
dataSource.withStatement { stmt ->
    val rs = stmt.executeQuery("SELECT * FROM users")
    // ResultSet 처리
}

// Connection에서 직접 사용
dataSource.connection.use { conn ->
    conn.withStatement { stmt ->
        stmt.executeUpdate("INSERT INTO users (name) VALUES ('Alice')")
    }
}
```

### 3. ResultSet 처리

타입 안전한 ResultSet 조회:

```kotlin
dataSource.runQuery("SELECT * FROM users") { rs ->
    val users = mutableListOf<User>()
    while (rs.next()) {
        users.add(
            User(
                id = rs.getLongOrNull("id"),
                name = rs.getStringOrNull("name"),
                age = rs.getIntOrNull("age")
            )
        )
    }
    users
}

// 컬럼명으로 접근
val name: String? = rs.getStringOrNull("name")
val age: Int? = rs.getIntOrNull("age")

// 인덱스로 접근
val firstColumn: String? = rs.getStringOrNull(1)
```

### 4. 인덱스/레이블 기반 조회 연산자

편리한 연산자 오버로딩:

```kotlin
dataSource.runQuery("SELECT id, name FROM users") { rs ->
    while (rs.next()) {
        val id = rs["id"] as? Long    // 레이블로 접근
        val name = rs[2] as? String   // 인덱스로 접근 (1부터 시작)
        println("User: $id - $name")
    }
}
```

### 5. 객체 매핑

ResultSet을 객체로 쉽게 변환:

```kotlin
data class User(val id: Int, val name: String, val email: String)

// 첫 번째 행 매핑
val user = dataSource.runQuery("SELECT * FROM users WHERE id = 1") { rs ->
    rs.mapFirst { row ->
        User(row.getInt("id"), row.getString("name"), row.getString("email"))
    }
}

// 단일 행 매핑 (결과가 0개 또는 2개 이상이면 예외)
val singleUser = dataSource.runQuery("SELECT * FROM users WHERE id = 1") { rs ->
    rs.mapSingle { row ->
        User(row.getInt("id"), row.getString("name"), row.getString("email"))
    }
}

// 리스트로 변환
val users = dataSource.runQuery("SELECT * FROM users") { rs ->
    rs.toList { row ->
        User(row.getInt("id"), row.getString("name"), row.getString("email"))
    }
}

// Set으로 변환
val uniqueNames = dataSource.runQuery("SELECT name FROM users") { rs ->
    rs.toSet { it.getString("name") }
}

// Map으로 변환
val userMap = dataSource.runQuery("SELECT * FROM users") { rs ->
    rs.toMap(
        keyMapper = { it.getInt("id") },
        valueMapper = { User(it.getInt("id"), it.getString("name"), it.getString("email")) }
    )
}

// 그룹화
val usersByStatus = dataSource.runQuery("SELECT * FROM users") { rs ->
    rs.groupBy(
        keyMapper = { it.getString("status") },
        valueMapper = { User(it.getInt("id"), it.getString("name"), it.getString("email")) }
    )
}
```

### 6. ResultSet 순회

Iterator 및 Sequence 지원:

```kotlin
// Iterator 사용
val rs = statement.executeQuery("SELECT * FROM users")
for (row in rs) {
    println(row.getString("name"))
}

// Sequence 사용
val users = dataSource.runQuery("SELECT * FROM users") { rs ->
    rs.sequence { row ->
        User(row.getInt("id"), row.getString("name"), row.getString("email"))
    }.toList()
}

// forEach 사용
dataSource.runQuery("SELECT * FROM users") { rs ->
    rs.forEach { row ->
        println("User: ${row.getString("name")}")
    }
}

// forEachIndexed 사용
dataSource.runQuery("SELECT * FROM users") { rs ->
    rs.forEachIndexed { index, row ->
        println("$index: ${row.getString("name")}")
    }
}
```

### 7. PreparedStatement 지원

PreparedStatement 생성 및 파라미터 바인딩:

```kotlin
// 파라미터가 있는 쿼리 실행
dataSource.withConnect { conn ->
    conn.executeQuery(
        "SELECT * FROM users WHERE age > ? AND status = ?",
        18, "active"
    ) { rs ->
        // ResultSet 처리
    }
}

// 업데이트 실행
val affectedRows = dataSource.withConnect { conn ->
    conn.executeUpdate(
        "UPDATE users SET name = ? WHERE id = ?",
        "New Name", 123
    )
}

// 생성된 키 반환
val generatedId = dataSource.withConnect { conn ->
    conn.executeUpdateWithGeneratedKeys(
        "INSERT INTO users (name, email) VALUES (?, ?)",
        "John Doe", "john@example.com"
    ) { rs ->
        if (rs.next()) rs.getLong(1) else null
    }
}

// DSL 스타일
dataSource.withConnect { conn ->
    conn.preparedStatement("SELECT * FROM users WHERE id = ?") { stmt ->
        stmt.setLong(1, userId)
        stmt.executeQuery().use { rs ->
            // ResultSet 처리
        }
    }
}
```

### 8. 배치 처리

대량 데이터 삽입:

```kotlin
// 배치 INSERT
val paramsList = listOf(
    listOf("User1", "user1@example.com"),
    listOf("User2", "user2@example.com"),
    listOf("User3", "user3@example.com")
)

val results = dataSource.withConnect { conn ->
    conn.executeBatch(
        "INSERT INTO users (name, email) VALUES (?, ?)",
        paramsList,
        batchSize = 100
    )
}

// 대량 배치 (Long 반환)
val largeResults = dataSource.withConnect { conn ->
    conn.executeLargeBatch(
        "INSERT INTO users (name, email) VALUES (?, ?)",
        paramsList,
        batchSize = 1000
    )
}

// DataSource에서 직접 실행
val batchResults = dataSource.executeBatch(
    "INSERT INTO users (name, email) VALUES (?, ?)",
    paramsList
)
```

### 9. 트랜잭션 관리

`DataSource.withTransaction`은 직접 빌린 연결의 작업을 커밋하거나 롤백합니다.
`Connection.withTransaction`은 `autoCommit=false`이면 기존 트랜잭션에 참여합니다.
성공하면 Savepoint만 해제하고 실패하면 해당 지점까지만 롤백합니다. 최종 커밋과
롤백은 호출자 책임입니다. 기본 격리 수준은 `READ_COMMITTED`이므로 기존 수준이
다르면 `conn.withTransaction(conn.transactionIsolation) { ... }`로 명시하세요.
격리 수준이 다르거나 Savepoint를 만들 수 없으면 블록 실행 전에 실패합니다.
중첩 `withReadOnlyTransaction`은 이미 읽기 전용인 연결에서만 사용할 수 있습니다.

```kotlin
// 기본 트랜잭션
dataSource.withTransaction { conn ->
    conn.executeUpdate("INSERT INTO accounts (user_id, balance) VALUES (?, ?)", 1, 1000)
    conn.executeUpdate("INSERT INTO logs (message) VALUES (?)", "Account created")
    // 자동으로 커밋됨
}

// 읽기 전용 트랜잭션
dataSource.withReadOnlyTransaction { conn ->
    conn.runQuery("SELECT * FROM users") { rs ->
        // 읽기 작업만 수행
    }
}

// 격리 수준 지정
dataSource.withTransaction(Connection.TRANSACTION_SERIALIZABLE) { conn ->
    conn.runQuery("SELECT * FROM accounts WHERE id = 1 FOR UPDATE") { rs ->
        // 직렬화 가능한 격리 수준으로 조회
    }
}

// 자동 커밋 연결에서 직접 사용
dataSource.connection.use { conn ->
    conn.withTransaction { connection ->
        connection.executeUpdate("INSERT INTO users (name) VALUES (?)", "Alice")
        connection.executeUpdate("INSERT INTO users (name) VALUES (?)", "Bob")
        // 자동으로 커밋
    }
}

// 롤백 예시
try {
    dataSource.withTransaction { conn ->
        conn.executeUpdate("INSERT INTO users (name) VALUES (?)", "Temp User")
        throw RuntimeException("Something went wrong")
        // 예외 발생 시 자동 롤백
    }
} catch (e: Exception) {
    // 롤백됨
}
```

### 10. Connection 속성 임시 변경

Connection의 속성을 임시로 변경하여 작업:

```kotlin
dataSource.connection.use { conn ->
    // Auto-commit 임시 변경
    conn.withAutoCommit(false) { connection ->
        // auto-commit이 비활성화된 상태에서 작업
    }

    // 읽기 전용 모드
    conn.withReadOnly { connection ->
        // 읽기 전용 모드에서 작업
    }

    // 격리 수준 임시 변경
    conn.withIsolationLevel(Connection.TRANSACTION_READ_UNCOMMITTED) { connection ->
        // 지정된 격리 수준에서 작업
    }

    // Holdability 임시 변경
    conn.withHoldability(ResultSet.CLOSE_CURSORS_AT_COMMIT) { connection ->
        // 지정된 holdability로 작업
    }
}
```

### 11. 토큰 기반 컬럼 접근

토큰 기반 타입 안전한 값 조회:

```kotlin
dataSource.runQuery("SELECT * FROM users") { rs ->
    rs.extract {
        User(
            id = long["id"]!!,
            name = string["name"]!!,
            age = int["age"],
            createdAt = timestamp["created_at"],
            active = boolean["is_active"] ?: false
        )
    }
}
```

### 12. 단일 값 조회

집계 쿼리 등에서 단일 값 조회:

```kotlin
// Int 조회
val count = dataSource.runQuery("SELECT COUNT(*) FROM users") { rs ->
    rs.singleInt()
}

// Long 조회
val maxId = dataSource.runQuery("SELECT MAX(id) FROM users") { rs ->
    rs.singleLong()
}

// Double 조회
val avgAge = dataSource.runQuery("SELECT AVG(age) FROM users") { rs ->
    rs.singleDouble()
}

// String 조회
val name = dataSource.runQuery("SELECT name FROM users WHERE id = 1") { rs ->
    rs.singleString()
}

// BigDecimal 조회
val totalAmount = dataSource.runQuery("SELECT SUM(amount) FROM orders") { rs ->
    rs.singleBigDecimal()
}
```

### 13. ResultSet 메타데이터

```kotlin
dataSource.runQuery("SELECT * FROM users") { rs ->
    // 컬럼명 목록
    val columns = rs.columnNames
    println(columns) // ["id", "name", "email", ...]

    // 컬럼 레이블(별칭) 목록
    val labels = rs.columnLabels

    // 컬럼 수
    val columnCount = rs.columnCount
}
```

### 14. 필터링 및 검색

```kotlin
dataSource.runQuery("SELECT * FROM users") { rs ->
    // all: 모든 행이 조건 만족
    val allAdults = rs.all { it.getInt("age") >= 18 }

    // any: 하나라도 조건 만족
    val hasAdmin = rs.any { it.getString("role") == "admin" }

    // none: 조건 만족하는 행 없음
    val noInactive = rs.none { it.getString("status") == "inactive" }

    // filterMap: 조건에 맞는 행만 매핑
    val adultUsers = rs.filterMap(
        predicate = { it.getInt("age") >= 18 },
        mapper = { User(it.getInt("id"), it.getString("name"), it.getString("email")) }
    )

    // firstOrNull: 조건 만족하는 첫 행
    val firstAdmin = rs.firstOrNull(
        predicate = { it.getString("role") == "admin" },
        mapper = { User(it.getInt("id"), it.getString("name"), it.getString("email")) }
    )
}
```

### 15. 유틸리티 함수

```kotlin
// 커서를 이동시키는 비어 있음 확인
dataSource.runQuery("SELECT * FROM users WHERE 1=0") { rs ->
    rs.isEmptyByMovingCursor() // true; ResultSet.next()를 한 번 호출합니다.
}

dataSource.runQuery("SELECT * FROM users ORDER BY id") { rs ->
    if (rs.isNotEmptyByMovingCursor()) {
        // 커서는 이미 첫 번째 row에 위치합니다.
        val firstId = rs.getInt("id")
    }
}

// count
dataSource.runQuery("SELECT * FROM users") { rs ->
    val total = rs.count()
    val adults = rs.count { it.getInt("age") >= 18 }
}
```

## 테스트

이 모듈은 H2 데이터베이스를 사용한 테스트를 포함합니다.

```kotlin
class MyJdbcTest : AbstractJdbcTest() {
    @Test
    fun `사용자 조회 테스트`() {
        val user = dataSource.executeQuery(
            "SELECT * FROM users WHERE name = ?",
            "Alice"
        ) { rs ->
            rs.mapFirst { row ->
                User(row.getInt("id"), row.getString("name"), row.getString("email"))
            }
        }

        user.shouldNotBeNull()
        user.name shouldBeEqualTo "Alice"
    }
}
```

## 참고 자료

- [JDBC 공식 문서](https://docs.oracle.com/javase/tutorial/jdbc/)
- [Kotlin `use` 함수](https://kotlinlang.org/api/latest/jvm/stdlib/kotlin.io/use.html)
- [HikariCP](https://github.com/brettwooldridge/HikariCP) - 고성능 JDBC 커넥션 풀

## 라이선스

MIT License

## 실패와 생명주기 계약

password provider 실패는 원문 예외 체인을 제외한 안전한 SQLException으로 전달합니다. null password는 설정한 메시지를 유지하며 JDBC driver 연결 오류의 동작은 유지합니다.
