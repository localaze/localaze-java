package com.example.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content

@SpringBootTest
@AutoConfigureMockMvc
class ServiceApplicationTest(@Autowired val mvc: MockMvc, @Autowired val digest: InboxDigest) {

    @Test
    fun `Accept-Language decides for a guest`() {
        mvc.perform(get("/api/v1/home").header("Accept-Language", "ru-RU,ru;q=0.9"))
            .andExpect(content().string("Добро пожаловать, Guest\nУ вас 0 сообщений\nВыход"))
    }

    @Test
    fun `a stored language comes before Accept-Language`() {
        mvc.perform(get("/api/v1/home").header("X-User", "ayan").header("Accept-Language", "ru-RU"))
            .andExpect(content().string("Xos geldiniz, Ayan\n3 mesaj\nCixis"))
        mvc.perform(get("/api/v1/home").header("X-User", "ivan"))
            .andExpect(content().string("Добро пожаловать, Ivan\nУ вас 21 сообщение\nВыход"))
    }

    @Test
    fun `the job names each user's language`() {
        assertEquals(listOf("ayan: 3 mesaj", "ivan: У вас 21 сообщение", "sam: 1 mesaj"), digest.lines())
    }
}
