package com.example.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

/** A controller test, as teams write them: the slice brings Localaze in, with refresh off. Boot 3's slice. */
@WebMvcTest(SampleApp.Greetings.class)
class ControllerSliceTest {

    @Autowired
    MockMvc mvc;

    @Test
    void theGeneratedTypeIsInTheSlice() throws Exception {
        mvc.perform(get("/sign-out").header("Accept-Language", "ru")).andExpect(content().string("Выход"));
        mvc.perform(get("/locale").header("Accept-Language", "ru")).andExpect(content().string("ru Выход"));
    }
}
