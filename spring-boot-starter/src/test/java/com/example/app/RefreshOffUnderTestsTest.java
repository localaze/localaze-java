package com.example.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.example.app.localaze.Localaze;
import dev.sharpy.localaze.server.LocalazeRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** LZ-116: under Spring's test support a suite never calls Localaze, though the service configures a key. */
@SpringBootTest(classes = SampleApp.class, properties = {
        "localaze.api-key=configured-in-application-properties", "localaze.base-url=http://127.0.0.1:1"})
class RefreshOffUnderTestsTest {

    @Autowired
    LocalazeRuntime runtime;

    @Autowired
    Localaze localaze;

    @Test
    void refreshIsOffAndTheBuiltInTextRenders() {
        assertFalse(runtime.config().refresh());
        assertFalse(runtime.status().refreshing());
        assertEquals("Cixis", localaze.authSignOut());
    }
}
