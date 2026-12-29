package io.bluetape4k.vertx.sqlclient.templates

import io.vertx.sqlclient.templates.TupleMapper
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass
import kotlin.reflect.KProperty1
import kotlin.reflect.full.memberProperties

private val recordPropertyCache = ConcurrentHashMap<KClass<*>, List<KProperty1<Any, *>>>()

@Suppress("UNCHECKED_CAST")
private fun propertiesOf(recordType: KClass<*>): List<KProperty1<Any, *>> =
    recordPropertyCache.computeIfAbsent(recordType) {
        it.memberProperties.map { property -> property as KProperty1<Any, *> }
    }

private fun KProperty1<Any, *>.readValue(record: Any): Any? =
    try {
        get(record)
    } catch (failure: InvocationTargetException) {
        throw failure.targetException ?: failure
    }

private fun recordToParameterMap(record: Any): Map<String, Any?> {
    val properties = propertiesOf(record::class)
    return properties.associate { property ->
        property.name to property.readValue(record)
    }
}

/**
 * Vert.x SQL Client Templates 사용 시, 레코드의 프로퍼티를 SQL 파라미터 맵으로 매핑하는 [TupleMapper]를 생성합니다.
 *
 * 실제 null 값은 유지하며 getter가 던진 예외는 호출자에게 전파합니다.
 * 성능 최적화를 위해 레코드 타입별 리플렉션 결과([kotlin.reflect.KProperty])를 캐시합니다.
 *
 * ```kotlin
 * val result = SqlTemplate
 *     .forQuery(pool, "INSERT INTO users VALUES (#{id}, #{firstName}, #{lastName})")
 *     .mapFrom(tupleMapperOfRecord<User>())
 *     .execute(user)
 *     .coAwait()
 * // result.rowCount() == 1
 * ```
 *
 * @param T 레코드 타입
 * @return SQL Template `mapFrom`에 전달할 [TupleMapper]
 */
fun <T: Any> tupleMapperOfRecord(): TupleMapper<T> =
    TupleMapper.mapper { record: T -> recordToParameterMap(record) }

/**
 * 레코드 목록을 SQL Template `execute`에 전달 가능한 파라미터 맵으로 변환합니다.
 *
 * ```kotlin
 * val record1 = PersonRecord(100, "Joe", "Jones", Date(), true, "Developer", 1)
 * val record2 = PersonRecord(101, "Sarah", "Smith", Date(), true, "Architect", 2)
 *
 * val insertProvider = insertMultiple(listOf(record1, record2)) {
 *      into(person)
 *      map(person.id) toProperty PersonRecord::id.name
 *      map(person.firstName) toProperty PersonRecord::firstName.name
 *      map(person.lastName) toProperty PersonRecord::lastName.name
 * }.render(VERTX_SQL_CLIENT_RENDERING_STRATEGY)
 *
 * val result = SqlTemplate.forUpdate(sqlClient, insertProvider.insertStatement)
 *      .execute(insertProvider.records.toParameters())
 *      .coAwait()
 * // result.rowCount() == 2
 * ```
 *
 * 각 레코드의 프로퍼티 이름 뒤에 레코드 인덱스를 붙여 키를 만듭니다.
 * 예를 들어 0번 행의 `id1`과 10번 행의 `id`는 모두 `id10`이 됩니다.
 * 이 경우 값을 덮어쓰지 않고 SQL 실행 전에 변환을 중단합니다.
 * 실제 null 값은 유지하며 getter가 던진 예외는 호출자에게 전파합니다.
 *
 * @param T 레코드 타입
 * @return 레코드 순서대로 구성한 SQL Template 실행 파라미터 맵
 * @throws IllegalArgumentException 서로 다른 프로퍼티와 행 번호가 같은 키를 생성하는 경우
 */
fun <T: Any> List<T>.toParameters(): Map<String, Any?> = buildMap {
    this@toParameters.forEachIndexed { index, record ->
        propertiesOf(record::class).forEach { property ->
            val key = "${property.name}$index"
            require(!containsKey(key)) { "중복된 SQL 파라미터 키 '$key' (행 인덱스 $index)" }
            put(key, property.readValue(record))
        }
    }
}
