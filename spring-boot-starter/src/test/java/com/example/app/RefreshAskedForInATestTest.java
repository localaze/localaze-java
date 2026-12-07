package com.example.app;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sharpy.localaze.server.LocalazeRuntime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** LZ-116: a test that asks for refresh gets it. */
@SpringBootTest(classes = SampleApp.class, properties = {
        "localaze.api-key=k", "localaze.base-url=http://127.0.0.1:1", "localaze.refresh=true",
        "localaze.refresh-interval=1h"})
class RefreshAskedForInATestTest {

    @Autowired
    LocalazeRuntime runtime;

    @Test
    void refreshRuns() {
        assertTrue(runtime.config().refresh());
        assertTrue(runtime.status().refreshing());
    }
}
