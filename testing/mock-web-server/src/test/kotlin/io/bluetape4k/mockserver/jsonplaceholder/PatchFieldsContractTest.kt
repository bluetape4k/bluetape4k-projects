package io.bluetape4k.mockserver.jsonplaceholder

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class PatchFieldsContractTest: AbstractJsonplaceholderContractTest() {

    @BeforeEach
    fun resetFixtures() {
        mockMvc.perform(post("/admin/reset").header("X-Admin-Token", "dev-only-token"))
            .andExpect(status().isOk)
    }

    @Test
    fun `PATCH posts preserves omitted fields`() {
        mockMvc.perform(patch("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"patched\"}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.userId").value(1))
            .andExpect(jsonPath("$.title").value("patched"))
            .andExpect(jsonPath("$.body").value("Post body content for post 1."))
    }

    @Test
    fun `PATCH comments preserves omitted fields`() {
        mockMvc.perform(patch("/jsonplaceholder/comments/1").contentType(MediaType.APPLICATION_JSON)
            .content("{\"body\":\"patched\"}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.postId").value(1))
            .andExpect(jsonPath("$.name").value("Comment 1"))
            .andExpect(jsonPath("$.email").value("user1@example.com"))
            .andExpect(jsonPath("$.body").value("patched"))
    }

    @Test
    fun `PATCH albums preserves omitted fields`() {
        mockMvc.perform(patch("/jsonplaceholder/albums/1").contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"patched\"}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.userId").value(1))
            .andExpect(jsonPath("$.title").value("patched"))
    }

    @Test
    fun `PATCH photos preserves omitted fields`() {
        mockMvc.perform(patch("/jsonplaceholder/photos/1").contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"patched\"}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.albumId").value(1))
            .andExpect(jsonPath("$.url").value("https://placehold.co/600x400"))
            .andExpect(jsonPath("$.thumbnailUrl").value("https://placehold.co/150x150"))
            .andExpect(jsonPath("$.title").value("patched"))
    }

    @Test
    fun `PATCH todos preserves omitted fields`() {
        mockMvc.perform(patch("/jsonplaceholder/todos/1").contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"patched\"}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.userId").value(1))
            .andExpect(jsonPath("$.completed").value(false))
            .andExpect(jsonPath("$.title").value("patched"))
    }

    @Test
    fun `PATCH users preserves omitted fields`() {
        mockMvc.perform(patch("/jsonplaceholder/users/1").contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"patched\"}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value("patched"))
            .andExpect(jsonPath("$.username").value("Bret"))
            .andExpect(jsonPath("$.email").value("Sincere@april.biz"))
            .andExpect(jsonPath("$.phone").value("1-770-736-0988"))
            .andExpect(jsonPath("$.website").value("hildegard.org"))
    }

    @Test
    fun `PATCH accepts an explicit default value`() {
        mockMvc.perform(patch("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"\"}"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.title").value(""))
            .andExpect(jsonPath("$.body").value("Post body content for post 1."))
    }

    @Test
    fun `PATCH는 경로 ID와 명시된 기본값을 적용한다`() {
        val path = "/jsonplaceholder/todos/1"
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content("""{"completed":true}"""))
            .andExpect(status().isOk)
        mockMvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON)
            .content("""{"id":99,"userId":0,"completed":false}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.userId").value(0))
            .andExpect(jsonPath("$.completed").value(false))
    }

    @Test
    fun `PATCH 오류와 PUT 전체 교체를 구분한다`() {
        mockMvc.perform(patch("/jsonplaceholder/posts/999999").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isNotFound)
        mockMvc.perform(patch("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .content("""{"title":null}"""))
            .andExpect(status().isBadRequest)
        mockMvc.perform(put("/jsonplaceholder/posts/1").contentType(MediaType.APPLICATION_JSON)
            .content("""{"title":"new"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.body").value(""))
    }
}
