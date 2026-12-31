package io.bluetape4k.mockwebflux.jsonplaceholder

import io.bluetape4k.logging.KLogging
import io.bluetape4k.mockwebflux.jsonplaceholder.model.PostRecord
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * jsonplaceholder `/jsonplaceholder/posts` CRUD 엔드포인트 (WebFlux suspend).
 *
 * 게시글 목록 조회, 개별 조회, 생성, 수정, 삭제 기능을 Coroutines 기반 suspend 함수로 제공한다.
 * `userId` 쿼리 파라미터로 특정 사용자의 게시글만 필터링할 수 있다.
 *
 * ```kotlin
 * // baseUrl == "http://localhost:9999"
 * val client = WebClient.create("http://localhost:9999")
 * // 목록 조회
 * val posts = client.get().uri("/jsonplaceholder/posts")
 *     .retrieve().awaitBody<List<Map<String, Any>>>()
 * // userId 필터링
 * val userPosts = client.get().uri("/jsonplaceholder/posts?userId=1")
 *     .retrieve().awaitBody<List<Map<String, Any>>>()
 * // 단건 조회
 * val post = client.get().uri("/jsonplaceholder/posts/1")
 *     .retrieve().awaitBody<Map<String, Any>>()
 * // 생성
 * val created = client.post().uri("/jsonplaceholder/posts")
 *     .bodyValue(mapOf("userId" to 1, "title" to "title", "body" to "body"))
 *     .retrieve().awaitBody<Map<String, Any>>()
 * ```
 *
 * @param service jsonplaceholder 인메모리 데이터 서비스
 */
@RestController
@RequestMapping("/jsonplaceholder/posts")
class PostsController(private val service: JsonplaceholderService) {
    companion object: KLogging()

    /**
     * 게시글 목록을 반환한다. `userId`가 지정되면 해당 사용자의 게시글만 반환한다.
     *
     * @param userId 필터링할 사용자 ID (선택)
     * @return 게시글 목록
     */
    @GetMapping
    suspend fun list(@RequestParam(required = false) userId: Long?): List<PostRecord> =
        if (userId != null) service.posts.filter { it.userId == userId }
        else service.posts.all()

    /**
     * ID로 단일 게시글을 조회한다.
     *
     * @param id 게시글 ID
     * @return 해당 게시글
     * @throws NoSuchElementException 게시글이 없을 경우
     */
    @GetMapping("/{id}")
    suspend fun getById(@PathVariable id: Long): PostRecord =
        service.posts.find(id) ?: throw NoSuchElementException("Post $id not found")

    /**
     * 새 게시글을 생성한다.
     *
     * @param post 생성할 게시글 데이터
     * @return 생성된 게시글 (ID 할당됨)
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun create(@RequestBody post: PostRecord): PostRecord = service.posts.add(post)

    /**
     * 게시글 전체를 교체한다.
     *
     * @param id 수정할 게시글 ID
     * @param post 새 게시글 데이터
     * @return 수정된 게시글
     * @throws NoSuchElementException 게시글이 없을 경우
     */
    @PutMapping("/{id}")
    suspend fun update(@PathVariable id: Long, @RequestBody post: PostRecord): PostRecord =
        service.posts.update(id, post) ?: throw NoSuchElementException("Post $id not found")

    /**
     * 게시글 일부를 수정한다.
     *
     * @param id 수정할 게시글 ID
     * @param patch 변경할 필드와 값. 생략한 필드는 유지합니다.
     * @return 수정된 게시글
     * @throws NoSuchElementException 게시글이 없을 경우
     */
    @PatchMapping("/{id}")
    suspend fun patch(@PathVariable id: Long, @RequestBody patch: Map<String, Any?>): PostRecord =
        service.posts.updateIfPresent(id) { current ->
            current.copy(
                userId = patch.longField("userId", current.userId),
                title = patch.stringField("title", current.title),
                body = patch.stringField("body", current.body),
            )
        } ?: throw NoSuchElementException("Post $id not found")

    /**
     * 게시글을 삭제하고 빈 객체를 반환한다.
     *
     * jsonplaceholder.typicode.com 호환 동작: 삭제 시 `{}` 를 반환한다.
     *
     * @param id 삭제할 게시글 ID
     * @return 빈 맵 (`{}`)
     */
    @DeleteMapping("/{id}")
    suspend fun delete(@PathVariable id: Long): Map<String, Any> {
        service.posts.delete(id)
        return emptyMap()
    }
}
