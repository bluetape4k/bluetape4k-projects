package io.bluetape4k.mockwebflux.jsonplaceholder

import io.bluetape4k.mockwebflux.AbstractMockWebfluxServerTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType

class PatchFieldsContractTest: AbstractMockWebfluxServerTest() {

    @BeforeEach
    fun resetFixtures() {
        client.post().uri("/admin/reset").header("X-Admin-Token", "dev-only-token")
            .exchange().expectStatus().isOk
    }

    @Test
    fun `PATCH posts preserves omitted fields`() {
        client.patch().uri("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"title\":\"patched\"}").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.id").isEqualTo(1).jsonPath("$.userId").isEqualTo(1)
            .jsonPath("$.title").isEqualTo("patched")
            .jsonPath("$.body").isEqualTo("Post body content for post 1.")
    }

    @Test
    fun `PATCH comments preserves omitted fields`() {
        client.patch().uri("/jsonplaceholder/comments/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"body\":\"patched\"}").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.postId").isEqualTo(1).jsonPath("$.name").isEqualTo("Comment 1")
            .jsonPath("$.email").isEqualTo("user1@example.com").jsonPath("$.body").isEqualTo("patched")
    }

    @Test
    fun `PATCH albums preserves omitted fields`() {
        client.patch().uri("/jsonplaceholder/albums/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"title\":\"patched\"}").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.userId").isEqualTo(1).jsonPath("$.title").isEqualTo("patched")
    }

    @Test
    fun `PATCH photos preserves omitted fields`() {
        client.patch().uri("/jsonplaceholder/photos/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"title\":\"patched\"}").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.albumId").isEqualTo(1).jsonPath("$.url")
            .isEqualTo("https://placehold.co/600x400").jsonPath("$.thumbnailUrl")
            .isEqualTo("https://placehold.co/150x150").jsonPath("$.title").isEqualTo("patched")
    }

    @Test
    fun `PATCH todos preserves omitted fields`() {
        client.patch().uri("/jsonplaceholder/todos/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"title\":\"patched\"}").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.userId").isEqualTo(1).jsonPath("$.completed").isEqualTo(false)
            .jsonPath("$.title").isEqualTo("patched")
    }

    @Test
    fun `PATCH users preserves omitted fields`() {
        client.patch().uri("/jsonplaceholder/users/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"name\":\"patched\"}").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.name").isEqualTo("patched").jsonPath("$.username").isEqualTo("Bret")
            .jsonPath("$.email").isEqualTo("Sincere@april.biz").jsonPath("$.phone")
            .isEqualTo("1-770-736-0988").jsonPath("$.website").isEqualTo("hildegard.org")
    }

    @Test
    fun `PATCH accepts an explicit default value`() {
        client.patch().uri("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"title\":\"\"}").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.title").isEqualTo("")
            .jsonPath("$.body").isEqualTo("Post body content for post 1.")
    }

    @Test
    fun `PATCH는 경로 ID와 명시된 기본값을 적용한다`() {
        val path = "/jsonplaceholder/todos/1"
        client.patch().uri(path).contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""{"completed":true}""").exchange().expectStatus().isOk
        client.patch().uri(path).contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""{"id":99,"userId":0,"completed":false}""").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.id").isEqualTo(1).jsonPath("$.userId").isEqualTo(0)
            .jsonPath("$.completed").isEqualTo(false)
    }

    @Test
    fun `PATCH 오류와 PUT 전체 교체를 구분한다`() {
        client.patch().uri("/jsonplaceholder/posts/999999").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{}").exchange().expectStatus().isNotFound
        client.patch().uri("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""{"title":null}""").exchange().expectStatus().isBadRequest
        client.put().uri("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""{"title":"new"}""").exchange().expectStatus().isOk
            .expectBody().jsonPath("$.body").isEqualTo("")
    }
}
