package com.example.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ServiceApplicationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    InboxDigest digest;

    @Test
    void acceptLanguageDecidesForAGuest() throws Exception {
        mvc.perform(get("/api/v1/home").header("Accept-Language", "ru-RU,ru;q=0.9"))
                .andExpect(content().string("Добро пожаловать, Guest\nУ вас 0 сообщений\nВыход"));
    }

    // #region test
    @Test
    void aStoredLanguageComesBeforeAcceptLanguage() throws Exception {
        mvc.perform(get("/api/v1/home").header("X-User", "ayan").header("Accept-Language", "ru-RU"))
                .andExpect(content().string("Xos geldiniz, Ayan\n3 mesaj\nCixis"));
        mvc.perform(get("/api/v1/home").header("X-User", "ivan"))
                .andExpect(content().string("Добро пожаловать, Ivan\nУ вас 21 сообщение\nВыход"));
    }
    // #endregion test

    @Test
    void theJobNamesEachUsersLanguage() {
        assertEquals(List.of("ayan: 3 mesaj", "ivan: У вас 21 сообщение", "sam: 1 mesaj"), digest.lines());
    }
}
