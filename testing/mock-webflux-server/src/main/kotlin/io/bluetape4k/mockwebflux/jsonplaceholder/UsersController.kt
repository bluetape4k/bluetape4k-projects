package io.bluetape4k.mockwebflux.jsonplaceholder

import io.bluetape4k.logging.KLogging
import io.bluetape4k.mockwebflux.jsonplaceholder.model.UserRecord
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * jsonplaceholder `/jsonplaceholder/users` CRUD 엔드포인트 (WebFlux suspend).
 *
 * 사용자 목록 조회, 개별 조회, 생성, 수정, 삭제 기능을 Coroutines 기반 suspend 함수로 제공한다.
 *
 * ```kotlin
 * // baseUrl == "http://localhost:9999"
 * val client = WebClient.create("http://localhost:9999")
 * // 목록 조회
 * val users = client.get().uri("/jsonplaceholder/users")
 *     .retrieve().awaitBody<List<Map<String, Any>>>()
 * // 단건 조회
 * val user = client.get().uri("/jsonplaceholder/users/1")
 *     .retrieve().awaitBody<Map<String, Any>>()
 * // 생성
 * val created = client.post().uri("/jsonplaceholder/users")
 *     .bodyValue(mapOf("name" to "Alice", "email" to "alice@example.com"))
 *     .retrieve().awaitBody<Map<String, Any>>()
 * ```
 *
 * @param service jsonplaceholder 인메모리 데이터 서비스
 */
@RestController
@RequestMapping("/jsonplaceholder/users")
class UsersController(private val service: JsonplaceholderService) {
    companion object: KLogging()

    /**
     * 모든 사용자 목록을 반환한다.
     *
     * @return 사용자 목록
     */
    @GetMapping
    suspend fun list(): List<UserRecord> = service.users.all()

    /**
     * ID로 단일 사용자를 조회한다.
     *
     * @param id 사용자 ID
     * @return 해당 사용자
     * @throws NoSuchElementException 사용자가 없을 경우
     */
    @GetMapping("/{id}")
    suspend fun getById(@PathVariable id: Long): UserRecord =
        service.users.find(id) ?: throw NoSuchElementException("User $id not found")

    /**
     * 새 사용자를 생성한다.
     *
     * @param user 생성할 사용자 데이터
     * @return 생성된 사용자 (ID 할당됨)
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun create(@RequestBody user: UserRecord): UserRecord = service.users.add(user)

    /**
     * 사용자 정보 전체를 교체한다.
     *
     * @param id 수정할 사용자 ID
     * @param user 새 사용자 데이터
     * @return 수정된 사용자
     * @throws NoSuchElementException 사용자가 없을 경우
     */
    @PutMapping("/{id}")
    suspend fun update(@PathVariable id: Long, @RequestBody user: UserRecord): UserRecord =
        service.users.update(id, user) ?: throw NoSuchElementException("User $id not found")

    /**
     * 사용자 정보 일부를 수정한다.
     *
     * @param id 수정할 사용자 ID
     * @param patch 변경할 필드와 값. 생략한 필드는 유지합니다.
     * @return 수정된 사용자
     * @throws NoSuchElementException 사용자가 없을 경우
     */
    @PatchMapping("/{id}")
    suspend fun patch(@PathVariable id: Long, @RequestBody patch: Map<String, Any?>): UserRecord =
        service.users.updateIfPresent(id) { current ->
            current.copy(
                name = patch.stringField("name", current.name),
                username = patch.stringField("username", current.username),
                email = patch.stringField("email", current.email),
                phone = patch.stringField("phone", current.phone),
                website = patch.stringField("website", current.website),
            )
        } ?: throw NoSuchElementException("User $id not found")

    /**
     * 사용자를 삭제한다.
     *
     * @param id 삭제할 사용자 ID
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun delete(@PathVariable id: Long) {
        service.users.delete(id)
    }
}
